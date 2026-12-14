package com.wick.data

import com.wick.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

const val USDC_MINT = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
const val SOL_MINT = "So11111111111111111111111111111111111111112"

@Serializable
data class Token(
    val mint: String, val symbol: String = "", val name: String = "", val logo: String? = null,
    val price: Double = 0.0, val change24h: Double = 0.0, val marketCap: Double? = null, val volume24h: Double? = null,
    val ageHours: Double? = null, val spark: List<Double> = emptyList(),
    val liquidity: Double? = null, val holders: Double? = null, val fdv: Double? = null, val pool: String? = null,
)

@Serializable data class Band(val id: String, val name: String, val range: String, val tokens: List<Token> = emptyList())
@Serializable data class Bands(val updatedAt: String = "", val bands: List<Band> = emptyList())
@Serializable data class Check(
    val score: Double? = null, val mintAuthority: String? = null, val freezeAuthority: String? = null,
    val launch: String? = null, val top10Pct: Double? = null,
    val liquidity: Double? = null, val ageHours: Double? = null, val buys24h: Double? = null, val sells24h: Double? = null,
    val clear: Int = 0, val total: Int = 0,
)
@Serializable data class Trade(val side: String = "buy", val usd: Double = 0.0, val ts: Double = 0.0)
@Serializable data class TokenDetail(val token: Token, val check: Check = Check(), val trades: List<Trade> = emptyList())
@Serializable data class Ohlcv(val tf: String = "", val candles: List<List<Double>> = emptyList())
@Serializable data class TokenList(val tokens: List<Token> = emptyList())
@Serializable data class Holding(
    val mint: String, val symbol: String = "", val name: String = "", val logo: String? = null,
    val amount: Double = 0.0, val price: Double = 0.0, val usd: Double = 0.0, val change24h: Double = 0.0,
)
@Serializable data class Amount(val amount: Double = 0.0, val usd: Double = 0.0)
@Serializable data class WalletInfo(val totalUsd: Double = 0.0, val sol: Amount = Amount(), val usdc: Amount = Amount(), val holdings: List<Holding> = emptyList())
@Serializable data class Quote(
    val inAmount: String, val outAmount: String, val inDecimals: Int = 6, val outDecimals: Int = 6,
    val priceImpactPct: Double = 0.0, val route: String = "Jupiter", val raw: JsonElement,
) {
    val inUi: Double get() = inAmount.toDouble() / Math.pow(10.0, inDecimals.toDouble())
    val outUi: Double get() = outAmount.toDouble() / Math.pow(10.0, outDecimals.toDouble())
}
@Serializable data class SwapTx(val transaction: String)
@Serializable data class TxStatus(val status: String = "pending")
/** The sign in message the server issues; the wallet adds the address and signs it. */
@Serializable data class SignInOffer(
    val chainId: String, val domain: String, val uri: String, val statement: String, val version: String,
    val nonce: String, val issuedAt: String, val expirationTime: String,
)
/** What the server found once it checked the signature: a Seeker Genesis Token and a .skr name, if any. */
@Serializable data class Verified(val address: String = "", val verified: Boolean = false, val seeker: Boolean = false, val skr: String? = null, val session: String? = null)
@Serializable data class SeekerInfo(val seeker: Boolean = false, val skr: String? = null)
@Serializable data class Spot(val price: Double = 0.0, val change24h: Double = 0.0)
@Serializable data class Spots(val prices: Map<String, Spot> = emptyMap())
@Serializable data class AskAnswer(val title: String = "", val text: String = "", val tokens: List<Token> = emptyList(), val source: String = "Coingecko", val followups: List<String> = emptyList())

// ---- paying a local QR code with USDC, through Gaian
/** What a payment code says: who is paid, in which country and currency, and the amount when the code fixes one. */
@Serializable data class PayCode(
    val country: String = "", val currency: String = "", val rate: Double = 0.0, val provider: String = "",
    val bank: String? = null, val name: String? = null, val account: String = "", val amount: Double? = null,
    /** What one USDC fetches on the open market in this currency, from Coingecko, to set beside Gaian's rate. */
    val market: Double? = null,
    /** The national scheme the code belongs to (VietQR, PromptPay, QRIS, QR Ph) and the city it names, if any. */
    val scheme: String? = null, val city: String? = null,
)
/** Where the payer stands with Gaian's identity check. [url] opens its hosted flow while the check is not done. */
@Serializable data class PayIdentity(val status: String = "", val market: String? = null, val url: String? = null)
/** A price that binds for two minutes, or the identity check that has to pass first. */
@Serializable data class PayQuote(
    val quoteId: String? = null, val fiat: Double = 0.0, val currency: String = "", val usdc: Double = 0.0,
    val rate: Double = 0.0, val feeUsd: Double = 0.0, val identity: PayIdentity? = null,
)
/** The order behind a quote: the unsigned USDC transfer the wallet signs and sends. */
@Serializable data class PayOrder(val orderId: String, val transaction: String, val usdc: Double = 0.0)
@Serializable data class PayVerify(val verified: String = "pending", val message: String? = null)
@Serializable data class PayStatus(val status: String = "unknown", val done: Boolean = false)

/** The server no longer knows this wallet: sign in again. */
class SignedOut : IOException("Sign in to pay")
/** The server answered, and the answer was no. Trying again would not change it. */
class Refused(message: String) : IOException(message)

/** The Wick API: Coingecko market data, Solana balances and Jupiter routes behind one small server. */
object Api {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false }
    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    private val base = BuildConfig.API_BASE.trimEnd('/')
    private val jsonType = "application/json".toMediaType()
    /** Handed out by the server when the wallet signed in. Paying needs it. */
    @Volatile var session: String? = null

    private suspend fun raw(path: String, body: JsonObject? = null): String = withContext(Dispatchers.IO) {
        val pay = path.startsWith("/v1/pay/")
        val req = Request.Builder().url(base + path).apply {
            if (body != null) post(body.toString().toRequestBody(jsonType))
            if (pay) session?.let { header("Authorization", "Bearer $it") }
        }.build()
        try {
            http.newCall(req).execute().use { r ->
                val text = r.body?.string().orEmpty()
                if (pay && r.code == 401) throw SignedOut()
                if (!r.isSuccessful) {
                    val msg = runCatching { json.parseToJsonElement(text).jsonObject["error"]?.jsonPrimitive?.content }.getOrNull()
                    throw Refused(msg ?: "Server said ${r.code}")
                }
                text
            }
        } catch (e: SignedOut) {
            throw e
        } catch (e: Refused) {
            throw e
        } catch (e: IOException) {
            throw IOException(if (e.message?.startsWith("Server") == true || e.message?.contains(' ') == true) e.message else "No connection", e)
        }
    }

    suspend fun bands(): Bands = json.decodeFromString(raw("/v1/bands"))
    suspend fun token(mint: String): TokenDetail = json.decodeFromString(raw("/v1/token/$mint"))
    suspend fun ohlcv(mint: String, tf: String): Ohlcv = json.decodeFromString(raw("/v1/token/$mint/ohlcv?tf=$tf"))
    suspend fun search(q: String): TokenList = json.decodeFromString(raw("/v1/search?q=" + java.net.URLEncoder.encode(q, "UTF-8")))
    suspend fun trending(): TokenList = json.decodeFromString(raw("/v1/trending"))
    suspend fun wallet(pubkey: String): WalletInfo = json.decodeFromString(raw("/v1/wallet/$pubkey"))
    /** amount is the human amount of the input token; the server turns it into raw units. */
    suspend fun quote(inMint: String, outMint: String, amount: Double, slippageBps: Int = 100): Quote =
        json.decodeFromString(raw("/v1/quote?in=$inMint&out=$outMint&amountUi=${java.math.BigDecimal(amount).setScale(9, java.math.RoundingMode.DOWN).toPlainString()}&slippageBps=$slippageBps"))
    suspend fun swap(quote: Quote, userPublicKey: String): SwapTx =
        json.decodeFromString(raw("/v1/swap", buildJsonObject { put("quote", quote.raw); put("userPublicKey", userPublicKey) }))
    suspend fun txStatus(sig: String): TxStatus = json.decodeFromString(raw("/v1/tx/$sig"))
    suspend fun signInOffer(): SignInOffer = json.decodeFromString(raw("/v1/siws/nonce", buildJsonObject { }))
    suspend fun signInVerify(address: String, nonce: String, signature: String, signedMessage: String): Verified =
        json.decodeFromString(raw("/v1/siws/verify", buildJsonObject { put("address", address); put("nonce", nonce); put("signature", signature); put("signedMessage", signedMessage) }))
    suspend fun seeker(pubkey: String): SeekerInfo = json.decodeFromString(raw("/v1/seeker/$pubkey"))
    /** Spot prices for up to 60 mints in one call: what alerts and the widget poll. */
    suspend fun prices(mints: Collection<String>): Spots = json.decodeFromString(raw("/v1/prices?mints=" + mints.joinToString(",")))
    suspend fun skr(): Token = json.decodeFromString(raw("/v1/skr"))
    suspend fun payParse(qr: String): PayCode = json.decodeFromString(raw("/v1/pay/parse", buildJsonObject { put("qr", qr) }))
    /** [amount] is in the currency of the code. */
    suspend fun payQuote(qr: String, amount: Double): PayQuote = json.decodeFromString(raw("/v1/pay/quote", buildJsonObject { put("qr", qr); put("amount", amount) }))
    suspend fun payOrder(quoteId: String): PayOrder = json.decodeFromString(raw("/v1/pay/order", buildJsonObject { put("quoteId", quoteId) }))
    suspend fun payVerify(orderId: String, signature: String): PayVerify = json.decodeFromString(raw("/v1/pay/order/$orderId/verify", buildJsonObject { put("signature", signature) }))
    suspend fun payStatus(orderId: String): PayStatus = json.decodeFromString(raw("/v1/pay/order/$orderId"))
    suspend fun ask(question: String, wallet: String?): AskAnswer =
        json.decodeFromString(raw("/v1/ask", buildJsonObject { put("question", question); if (wallet != null) put("wallet", wallet) }))
}

// ---- number formats shared by every screen
private const val SUBSCRIPT = "₀₁₂₃₄₅₆₇₈₉"

/** Prices keep three significant digits. Very small ones fold their zeros into a subscript count: $0.0₅123. */
fun fmtPrice(p: Double): String {
    if (p <= 0 || p.isNaN()) return "$0"
    if (p >= 100) return "$" + String.format("%,.2f", p)
    if (p >= 1) return "$" + String.format("%.2f", p)
    if (p >= 0.01) return "$" + String.format("%.4f", p)
    val plain = java.math.BigDecimal(p).round(java.math.MathContext(3)).toPlainString()
    val zeros = plain.removePrefix("0.").takeWhile { it == '0' }.length
    if (zeros < 4) return "$$plain"
    return "$0.0" + zeros.toString().map { SUBSCRIPT[it - '0'] }.joinToString("") + plain.removePrefix("0.").drop(zeros)
}
fun fmtCap(n: Double?): String = when {
    n == null -> "n/a"
    n >= 1e9 -> "$" + String.format("%.1fB", n / 1e9)
    n >= 1e6 -> "$" + String.format(if (n >= 1e8) "%.0fM" else "%.1fM", n / 1e6)
    n >= 1e3 -> "$" + String.format("%.0fK", n / 1e3)
    else -> "$" + String.format("%.0f", n)
}
fun fmtPct(c: Double): String = (if (c >= 0) "+" else "-") + (if (Math.abs(c) >= 100) String.format("%,.0f", Math.abs(c)) else String.format("%.2f", Math.abs(c))) + "%"
fun fmtUsd(v: Double): String = "$" + String.format("%,.2f", v)
fun fmtAmount(v: Double): String = when {
    v >= 1e9 -> String.format("%.2fB", v / 1e9)
    v >= 1e6 -> String.format("%.2fM", v / 1e6)
    v >= 100 -> String.format("%,.0f", v)
    v >= 1 -> String.format("%,.2f", v)
    else -> String.format("%.4f", v)
}
/** An amount in a local currency. Whole numbers for the ones that have no cents in daily use. */
fun fmtFiat(v: Double, currency: String): String = String.format(if (currency in WHOLE || v >= 10_000 || v == Math.floor(v)) "%,.0f" else "%,.2f", v)
/** Currencies typed and shown without decimals. */
val WHOLE = setOf("VND", "IDR", "COP", "ARS", "CLP", "PYG", "KRW", "JPY")
fun fmtAge(h: Double?): String? = when {
    h == null -> null
    h < 1 -> "New"
    h < 48 -> "${h.toInt()}h old"
    h < 24 * 60 -> "${(h / 24).toInt()}d old"
    else -> "${(h / 24 / 365).toInt().coerceAtLeast(1)}y old"
}
fun shortKey(k: String): String = if (k.length > 10) k.take(4) + "…" + k.takeLast(4) else k
