package com.wick

import android.app.Application
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.funkatronics.encoders.Base58
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.SeekerConnectPresenter
import com.solanamobile.seekerconnect.SeekerSignInPayload
import com.solanamobile.seekerconnect.WalletAvailability
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import com.wick.data.Alert
import com.wick.data.Alerts
import com.wick.data.Api
import com.wick.data.AskAnswer
import com.wick.data.Bands
import com.wick.data.PayCode
import com.wick.data.PayQuote
import com.wick.data.SignedOut
import com.wick.data.Quote
import com.wick.data.Token
import com.wick.data.USDC_MINT
import com.wick.data.WalletInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One swap this phone sent, kept on the device for Activity and receipts. */
@Serializable
data class TradeRecord(
    val sig: String, val sell: Boolean, val mint: String, val symbol: String, val logo: String? = null,
    val tokens: Double, val usd: Double, val price: Double, val route: String, val ts: Long,
    /** pending until Solana confirms it; failed if it reverted on chain. */
    val status: String = "confirmed",
)

/** One payment to a local QR code, kept on the device for Activity. */
@Serializable
data class PayRecord(
    val orderId: String, val sig: String, val name: String? = null, val account: String = "", val country: String = "",
    val fiat: Double, val currency: String, val usdc: Double, val ts: Long,
    /**
     * sent: the wallet sent the USDC. received: Gaian saw it arrive and is paying the account.
     * paid: the money reached the account. failed: the payment did not go through. dropped: Solana never showed the transfer.
     */
    val status: String = "sent",
)

/** A payment code the camera read, with what it says. */
data class PayTarget(val qr: String, val code: PayCode)

/** What the person is about to trade: set on the trade screen when the slide completes, read by the result screens. */
data class Draft(val token: Token, val sell: Boolean, val usd: Double, val tokens: Double, val percent: Int = 0)

data class ChatItem(val question: String, val answer: AskAnswer? = null, val error: String? = null)

/** How handing a swap to the wallet ended. */
enum class Outcome { Sent, Failed, Declined }

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("wick", 0)
    private val json = Json { ignoreUnknownKeys = true }

    /** Draws the Seeker Connect progress and error cards. */
    val dialogs = SeekerConnectDialogState()

    // A wallet that has dropped an authorization it once gave answers "declined" at once, without asking anyone.
    // That answer gets no card: the stale authorization is forgotten and the request goes out again, see [withWallet].
    private var reusedAt = 0L
    private var silenced = false
    private var reauthorizing = false
    private val cards = object : SeekerConnectPresenter {
        override fun interactionStarted(onCancel: () -> Unit): () -> Unit = dialogs.interactionStarted(onCancel)
        override fun interactionFailed(error: SeekerConnectException) {
            if (reusedAt > 0 && error.code == SeekerConnectException.Code.AUTHORIZATION_DECLINED && System.currentTimeMillis() - reusedAt < 1_500) silenced = true
            else dialogs.interactionFailed(error)
        }
    }

    // The wallet shows this identity when Wick asks to connect. The site serves the
    // Digital Asset Links file that lets a wallet verify the app behind it.
    private val seekerConnect = SeekerConnect(
        SeekerConnectConfig(
            identity = DappIdentity("Wick", BuildConfig.SITE_URL, "favicon.ico"),
            chain = "solana:mainnet",
        ),
        MwaSeekerLink(application),
        SharedPreferencesAuthorizationCache(application),
        cards,
    )

    /**
     * Runs one wallet request. When it went out with an authorization kept from before and the wallet refused it
     * within a moment, nobody was asked: the wallet no longer knows that authorization. It is forgotten and the
     * request is made once more, this time with the wallet's own prompt. [reconnect] is for requests that need an
     * authorization to exist first, like signing a transaction.
     */
    private suspend fun <T> withWallet(host: ComponentActivity, reconnect: Boolean = false, block: suspend () -> T): T {
        reusedAt = if (seekerConnect.authorization.value != null) System.currentTimeMillis() else 0L
        silenced = false
        try { return block() } catch (e: SeekerConnectException) { if (!silenced) throw e } finally { reusedAt = 0L }
        // While the old authorization is dropped and a new one asked for, the screens keep the wallet they had.
        reauthorizing = true
        try {
            runCatching { seekerConnect.disconnect() }
            delay(800) // the wallet is still closing the session it just refused; a request sent now would be lost
            if (reconnect) seekerConnect.connect(host)
            return block()
        } finally {
            reauthorizing = false
            if (!watching) useWallet(seekerConnect.authorization.value?.accounts?.firstOrNull()?.address)
        }
    }

    // ---- wallet
    var wallet by mutableStateOf(prefs.getString("wallet", null)); private set
    var walletInfo by mutableStateOf<WalletInfo?>(null); private set
    var walletBusy by mutableStateOf(false); private set
    var connecting by mutableStateOf(false); private set
    var connectError by mutableStateOf<String?>(null)
    var skippedWelcome by mutableStateOf(prefs.getBoolean("skipped", false)); private set
    fun skipWelcome() { skippedWelcome = true; prefs.edit().putBoolean("skipped", true).apply() }

    /** True once this wallet signed the server's sign in message and the server checked it. */
    var verified by mutableStateOf(false); private set
    /** True when the server found a Seeker Genesis Token in the verified wallet. */
    var seeker by mutableStateOf(false); private set
    /** The wallet's .skr name, when it has one. */
    var skrName by mutableStateOf<String?>(null); private set
    /** The server's word that this wallet signed in. Paying needs it; it is null for a wallet that only connected. */
    var session by mutableStateOf<String?>(null); private set
    /** True on Solana Mobile hardware, where the built in wallet answers. */
    val onSeeker: Boolean = runCatching { seekerConnect.walletAvailability() == WalletAvailability.CERTIFIED }.getOrDefault(false)
    private var watching = false

    // ---- markets
    var bands by mutableStateOf<Bands?>(null); private set
    var bandsError by mutableStateOf<String?>(null); private set
    var band by mutableIntStateOf(2)
    var sort by mutableIntStateOf(0)
    val known = mutableStateMapOf<String, Token>()
    val recent = mutableStateListOf<Token>()
    /** SKR, the Solana Mobile token, kept at hand on Markets. */
    var skr by mutableStateOf<Token?>(null); private set

    // ---- trading
    var draft by mutableStateOf<Draft?>(null)
    var lastTrade by mutableStateOf<TradeRecord?>(null); private set
    var lastError by mutableStateOf<String?>(null); private set
    /** True between the wallet returning a signature and Solana confirming it. */
    var confirming by mutableStateOf(false); private set
    val trades = mutableStateListOf<TradeRecord>()

    // ---- paying
    /** The code the scanner just read. The pay screen takes it from here. */
    var payTarget by mutableStateOf<PayTarget?>(null)
    val pays = mutableStateListOf<PayRecord>()

    // ---- price alerts
    val alerts = mutableStateListOf<Alert>()

    // ---- ask
    val chat = mutableStateListOf<ChatItem>()
    var asking by mutableStateOf(false); private set

    private var bandsJob: Job? = null

    init {
        runCatching { json.decodeFromString<List<TradeRecord>>(prefs.getString("trades", "[]") ?: "[]") }.getOrNull()?.let { trades.addAll(it) }
        runCatching { json.decodeFromString<List<PayRecord>>(prefs.getString("pays", "[]") ?: "[]") }.getOrNull()?.let { pays.addAll(it) }
        alerts.addAll(Alerts.load(application))
        loadBands()
        wallet?.let { readProof(it); refreshWallet() }
        viewModelScope.launch {
            // The cached authorization comes back without opening the wallet.
            val restored = seekerConnect.restore()
            if (restored == null && !watching) useWallet(null)
            seekerConnect.authorization.collect { a -> if (!watching && !reauthorizing) useWallet(a?.accounts?.firstOrNull()?.address) }
        }
        viewModelScope.launch { while (true) { delay(30_000); checkAlerts() } }
    }

    fun remember(t: Token) { known[t.mint] = t }
    fun viewed(t: Token) { recent.removeAll { it.mint == t.mint }; recent.add(0, t); while (recent.size > 3) recent.removeAt(recent.size - 1) }

    fun loadBands() {
        if (bandsJob?.isActive == true) return
        bandsJob = viewModelScope.launch {
            runCatching { Api.bands() }
                .onSuccess { b -> bands = b; bandsError = null; b.bands.forEach { it.tokens.forEach(::remember) } }
                .onFailure { if (bands == null) bandsError = it.message ?: "No connection" }
            attempt { Api.skr() }?.let { skr = it; remember(it) }
        }
    }

    fun refreshWallet() {
        val w = wallet ?: return
        viewModelScope.launch {
            walletBusy = true
            patient { Api.wallet(w) }?.let { if (wallet == w) { walletInfo = it; WickWidget.refresh(getApplication()) } }
            walletBusy = false
        }
    }

    private fun useWallet(address: String?) {
        if (address == wallet) return
        wallet = address
        prefs.edit().putString("wallet", address).apply()
        walletInfo = null; verified = false; seeker = false; skrName = null; session = null; Api.session = null
        if (address != null) { readProof(address); refreshWallet() } else WickWidget.refresh(getApplication())
    }

    /** Restores what the server said about this wallet, then looks its .skr name up again. */
    private fun readProof(address: String) {
        if (prefs.getString("verified", null) == address) { verified = true; seeker = prefs.getBoolean("seeker", false); session = prefs.getString("session", null); Api.session = session }
        skrName = prefs.getString("skr:$address", null)
        viewModelScope.launch {
            val info = patient { Api.seeker(address) } ?: return@launch
            if (wallet == address) { skrName = info.skr; prefs.edit().putString("skr:$address", info.skr).apply() }
        }
    }

    /** Plain connect: the wallet authorizes Wick and shares its address. */
    fun connect(host: ComponentActivity, done: (Boolean) -> Unit = {}) {
        if (connecting) return
        host.lifecycleScope.launch {
            connecting = true; connectError = null
            val ok = try { watching = false; useWallet(withWallet(host) { seekerConnect.connect(host) }.accounts.first().address); true }
            catch (e: SeekerConnectException) { connectError = say(e); false }
            connecting = false
            done(ok)
        }
    }

    /**
     * Sign in with Solana: one wallet prompt that connects and signs a message the server issued.
     * The server checks the signature, then looks for a Seeker Genesis Token and a .skr name.
     * Costs nothing and moves nothing, so it works on an empty wallet.
     */
    fun signIn(host: ComponentActivity, done: (Boolean) -> Unit = {}) {
        if (connecting) return
        host.lifecycleScope.launch {
            connecting = true; connectError = null
            val offer = attempt { Api.signInOffer() }
            val ok = try {
                watching = false
                if (offer == null) useWallet(withWallet(host) { seekerConnect.connect(host) }.accounts.first().address) // server out of reach: connect without the proof
                else {
                    val r = withWallet(host) { seekerConnect.signIn(host, SeekerSignInPayload(
                        domain = offer.domain, statement = offer.statement, uri = offer.uri, version = offer.version,
                        chainId = offer.chainId, nonce = offer.nonce, issuedAt = offer.issuedAt, expirationTime = offer.expirationTime,
                    )) }
                    useWallet(r.address)
                    val v = patient { Api.signInVerify(r.address, offer.nonce, b64(r.signature), b64(r.signedMessage)) }
                    if (v?.verified == true && v.address == r.address) {
                        verified = true; seeker = v.seeker; skrName = v.skr; session = v.session; Api.session = v.session
                        prefs.edit().putString("verified", r.address).putBoolean("seeker", v.seeker).putString("skr:${r.address}", v.skr).putString("session", v.session).apply()
                    } else connectError = "Could not check the signature"
                }
                true
            } catch (e: SeekerConnectException) { connectError = say(e); false }
            connecting = false
            done(ok)
        }
    }

    /** Debug builds can open any address read only, to check screens against real holdings. */
    fun watch(pubkey: String) { watching = true; useWallet(pubkey) }

    fun disconnect() {
        watching = false
        prefs.edit().remove("verified").remove("seeker").remove("session").apply()
        useWallet(null)
        viewModelScope.launch { runCatching { seekerConnect.disconnect() } }
    }

    val usdcBalance: Double get() = walletInfo?.usdc?.amount ?: 0.0
    fun held(mint: String): Double = walletInfo?.holdings?.firstOrNull { it.mint == mint }?.amount ?: 0.0

    /** Quote for a draft: USDC in for a buy, the token in for a sell. */
    suspend fun quoteDraft(d: Draft): Quote =
        if (!d.sell) Api.quote(USDC_MINT, d.token.mint, d.usd) else Api.quote(d.token.mint, USDC_MINT, d.tokens)

    private fun save() { prefs.edit().putString("trades", json.encodeToString(trades.toList())).apply() }

    private fun setStatus(sig: String, status: String) {
        val i = trades.indexOfFirst { it.sig == sig }
        if (i >= 0 && trades[i].status != status) { trades[i] = trades[i].copy(status = status); if (lastTrade?.sig == sig) lastTrade = trades[i]; save() }
    }

    /** Asks Solana where a sent swap stands, and keeps asking for a while if it is still pending. */
    private suspend fun settle(sig: String, tries: Int): String {
        repeat(tries) { n ->
            val st = attempt { Api.txStatus(sig).status } ?: "pending"
            if (st != "pending") { setStatus(sig, st); return st }
            if (n < tries - 1) delay(2_000)
        }
        return "pending"
    }

    /** Looks again at swaps that were still pending when last seen. */
    fun recheck() {
        val open = trades.filter { it.status == "pending" }.map { it.sig }
        if (open.isEmpty()) return
        viewModelScope.launch {
            open.forEach { sig ->
                val st = settle(sig, 1)
                // A swap Solana has not seen three minutes on never will be: its blockhash has expired.
                val rec = trades.firstOrNull { it.sig == sig }
                if (st == "pending" && rec != null && System.currentTimeMillis() - rec.ts > 180_000) setStatus(sig, "dropped")
            }
            refreshWallet()
        }
    }

    /** Builds the swap with Jupiter, hands it to the wallet to sign and send, then waits for Solana to confirm it. */
    fun execute(host: ComponentActivity, d: Draft, q: Quote, done: (Outcome) -> Unit) {
        val w = wallet
        host.lifecycleScope.launch {
            lastError = null
            if (w == null) { lastError = "Connect a wallet first"; done(Outcome.Failed); return@launch }
            val tx = try { Api.swap(q, w) } catch (e: CancellationException) { throw e } catch (e: Exception) { lastError = e.message ?: "Could not build the swap"; done(Outcome.Failed); return@launch }
            val sig = try { withWallet(host, reconnect = true) { seekerConnect.signAndSendTransactions(host, listOf(Base64.decode(tx.transaction, Base64.DEFAULT))).single() } }
            // Seeker Connect has already told the person what went wrong in the wallet, so the trade screen just stays put.
            catch (e: SeekerConnectException) { lastError = say(e); done(Outcome.Declined); return@launch }
            val tokens = if (d.sell) q.inUi else q.outUi
            val usd = if (d.sell) q.outUi else q.inUi
            val rec = TradeRecord(Base58.encodeToString(sig), d.sell, d.token.mint, d.token.symbol, d.token.logo, tokens, usd, if (tokens > 0) usd / tokens else d.token.price, q.route, System.currentTimeMillis(), status = "pending")
            trades.add(0, rec); lastTrade = rec; save()
            confirming = true
            val st = settle(rec.sig, if (BuildConfig.DEBUG) 3 else 20)
            confirming = false
            refreshWallet()
            if (st == "failed") { lastError = "The swap failed on chain"; done(Outcome.Failed) } else done(Outcome.Sent)
        }
    }

    // ---- paying a local QR code with USDC, through Gaian
    /** The server stopped knowing this wallet, so the person signs in again before paying. */
    fun signedOut() { session = null; Api.session = null; prefs.edit().remove("session").apply() }

    /** A binding quote for [amount] of the code's currency, or the identity check Gaian asks for first. */
    suspend fun quotePay(t: PayTarget, amount: Double): PayQuote =
        try { Api.payQuote(t.qr, amount) } catch (e: SignedOut) { signedOut(); throw e }

    private fun savePays() { prefs.edit().putString("pays", json.encodeToString(pays.toList())).apply() }
    private fun setPay(orderId: String, status: String) {
        val i = pays.indexOfFirst { it.orderId == orderId }
        if (i >= 0 && pays[i].status != status) { pays[i] = pays[i].copy(status = status); savePays() }
    }

    /**
     * Turns the quote into an order, hands Gaian's USDC transfer to the wallet to sign and send, and keeps the payment.
     * It says Sent once the wallet has returned a signature. Whether the money reached the account is [followPay]'s to find out.
     */
    fun pay(host: ComponentActivity, t: PayTarget, q: PayQuote, done: (Outcome, String?) -> Unit) {
        val id = q.quoteId
        host.lifecycleScope.launch {
            lastError = null
            if (wallet == null || id == null) { lastError = "Sign in first"; done(Outcome.Failed, null); return@launch }
            val order = try { Api.payOrder(id) }
            catch (e: CancellationException) { throw e }
            catch (e: SignedOut) { signedOut(); lastError = "Sign in to pay"; done(Outcome.Declined, null); return@launch }
            catch (e: Exception) { lastError = e.message ?: "Could not place the payment"; done(Outcome.Failed, null); return@launch }
            val sig = try { withWallet(host, reconnect = true) { seekerConnect.signAndSendTransactions(host, listOf(Base64.decode(order.transaction, Base64.DEFAULT))).single() } }
            catch (e: SeekerConnectException) { lastError = say(e); done(Outcome.Declined, null); return@launch }
            val rec = PayRecord(order.orderId, Base58.encodeToString(sig), t.code.name, t.code.account, t.code.country, q.fiat, q.currency, if (order.usdc > 0) order.usdc else q.usdc, System.currentTimeMillis())
            pays.add(0, rec); savePays()
            done(Outcome.Sent, rec.orderId)
            followPay(rec.orderId, 40)
            refreshWallet()
        }
    }

    /**
     * Follows one payment: first Gaian has to see the transfer on Solana, then its partner pays the account.
     * Only "completed" from Gaian turns it into paid.
     */
    suspend fun followPay(orderId: String, tries: Int) {
        repeat(tries) { n ->
            val rec = pays.firstOrNull { it.orderId == orderId } ?: return
            if (rec.status == "sent") when (attempt { Api.payVerify(orderId, rec.sig) }?.verified) {
                "verified" -> setPay(orderId, "received")
                "failed" -> { setPay(orderId, "failed"); return }
                // Fifteen minutes on and Gaian has still not seen it on Solana: the transfer never landed.
                else -> if (System.currentTimeMillis() - rec.ts > 900_000) { setPay(orderId, "dropped"); return }
            }
            if (pays.firstOrNull { it.orderId == orderId }?.status == "received") when (attempt { Api.payStatus(orderId) }?.status) {
                "completed" -> { setPay(orderId, "paid"); return }
                "failed", "cancelled", "expired" -> { setPay(orderId, "failed"); return }
            }
            if (n < tries - 1) delay(3_000)
        }
    }

    /** Looks again at payments that had not ended when last seen. */
    fun recheckPays() {
        val open = pays.filter { it.status == "sent" || it.status == "received" }.map { it.orderId }
        if (open.isEmpty() || session == null) return
        viewModelScope.launch { open.forEach { followPay(it, 1) } }
    }

    // ---- price alerts
    /** Back in front: pick up alerts the background pass fired, and swaps and payments that were still pending. */
    fun resumed() {
        val stored = Alerts.load(getApplication())
        if (stored != alerts.toList()) { alerts.clear(); alerts.addAll(stored) }
        recheck()
        recheckPays()
        viewModelScope.launch { checkAlerts() }
    }

    fun alertsFor(mint: String): List<Alert> = alerts.filter { it.mint == mint }

    /** Reads the stored list, changes it and shows the result, so a flag the background pass wrote is never overwritten. */
    private fun changeAlerts(change: (List<Alert>) -> List<Alert>) {
        val next = change(Alerts.load(getApplication()))
        Alerts.save(getApplication(), next)
        alerts.clear(); alerts.addAll(next)
    }

    /** [from] is the price the target was picked against. It decides which side the alert waits on. */
    fun addAlert(t: Token, target: Double, from: Double = t.price) {
        if (target <= 0 || from <= 0) return
        val a = Alert(mint = t.mint, symbol = t.symbol, logo = t.logo, target = target, above = target >= from, base = from, ts = System.currentTimeMillis())
        changeAlerts { listOf(a) + it }
        Alerts.schedule(getApplication())
    }

    fun removeAlert(a: Alert) = changeAlerts { list -> list.filterNot { it.mint == a.mint && it.ts == a.ts } }

    /** Called when the person answers the notification prompt, so an alert already reached is shown at once. */
    fun alertsNow() { viewModelScope.launch { checkAlerts() } }

    /** Debug builds only: an alert whose target is already met, to see the notification without waiting for the market. */
    fun debugAlert(mint: String) = viewModelScope.launch {
        val spot = attempt { Api.prices(listOf(mint)).prices[mint]?.price } ?: return@launch
        val t = known[mint] ?: attempt { Api.token(mint).token } ?: return@launch
        changeAlerts { listOf(Alert(mint = mint, symbol = t.symbol, logo = t.logo, target = spot * 0.99, above = true, base = spot * 0.98, ts = System.currentTimeMillis())) + it }
        checkAlerts()
    }

    /** While the app is open alerts are checked every half minute; the background worker covers the rest. */
    private suspend fun checkAlerts() {
        if (alerts.isEmpty()) return
        attempt { Alerts.check(getApplication()) }
        val stored = Alerts.load(getApplication())
        if (stored != alerts.toList()) { alerts.clear(); alerts.addAll(stored) }
    }

    fun ask(question: String) {
        val q = question.trim()
        if (q.isEmpty() || asking) return
        chat.add(ChatItem(q))
        val at = chat.size - 1
        viewModelScope.launch {
            asking = true
            runCatching { Api.ask(q, wallet) }
                .onSuccess { a -> a.tokens.forEach(::remember); chat[at] = ChatItem(q, a) }
                .onFailure { chat[at] = ChatItem(q, error = it.message ?: "No connection") }
            asking = false
        }
    }

    private fun b64(b: ByteArray): String = Base64.encodeToString(b, Base64.NO_WRAP)

    private fun say(e: SeekerConnectException): String = when (e.code) {
        SeekerConnectException.Code.NO_WALLET_FOUND -> "No Solana wallet on this phone"
        SeekerConnectException.Code.AUTHORIZATION_DECLINED, SeekerConnectException.Code.REQUEST_DECLINED -> "You declined in the wallet"
        SeekerConnectException.Code.CANCELLED -> "Cancelled"
        SeekerConnectException.Code.ASSOCIATION_FAILED -> "The wallet did not answer"
        SeekerConnectException.Code.SESSION_CLOSED -> "The wallet closed too early"
        SeekerConnectException.Code.WALLET_ERROR -> "The wallet could not do that"
    }
}

/**
 * For the calls made right after the wallet hands the screen back. Android can still be holding this app's
 * network closed at that moment (a name lookup fails with "Unable to resolve host"), so a failure to reach
 * the server is tried again a few times. An answer from the server, even a refusal, is final.
 */
suspend fun <T> patient(block: suspend () -> T): T? {
    repeat(5) { i ->
        try { return block() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            val unreachable = e is java.io.IOException && e !is com.wick.data.Refused && e !is com.wick.data.SignedOut
            android.util.Log.w("Wick", "call failed (${i + 1}): ${e.javaClass.simpleName}: ${e.message}")
            if (!unreachable || i == 4) return null
            kotlinx.coroutines.delay(400L * (i + 1))
        }
    }
    return null
}

/** Runs a network call and gives null when it fails, without swallowing cancellation. */
suspend fun <T> attempt(block: suspend () -> T): T? =
    try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { android.util.Log.w("Wick", "call failed: ${e.javaClass.simpleName}: ${e.message}"); null }
