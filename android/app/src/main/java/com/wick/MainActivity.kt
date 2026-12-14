package com.wick

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import com.wick.data.Token
import com.wick.screens.ActivityScreen
import com.wick.screens.AmountScreen
import com.wick.screens.AskScreen
import com.wick.screens.DoneScreen
import com.wick.screens.FailScreen
import com.wick.screens.MarketsScreen
import com.wick.screens.PaidScreen
import com.wick.screens.PayScreen
import com.wick.screens.ReceiptScreen
import com.wick.screens.ReceiveScreen
import com.wick.screens.ScanScreen
import com.wick.screens.SearchScreen
import com.wick.screens.TokenScreen
import com.wick.screens.WalletScreen
import com.wick.screens.WelcomeScreen
import com.wick.ui.theme.WickTheme

/** The activity wallet calls launch from. */
val LocalHost = staticCompositionLocalOf<ComponentActivity> { error("no activity") }

/** Where the app can go. Routes are plain strings; a token travels as its mint. */
class Nav(private val c: NavHostController, private val activity: ComponentActivity) {
    fun go(route: String) { c.navigate(route) { launchSingleTop = true } }
    fun token(t: Token) = go("token/${t.mint}")
    fun back() { if (!c.popBackStack()) tab("markets") }
    /** Switches between the tabs without stacking them. Markets is always the root. */
    fun tab(key: String) {
        if (key == "markets") { if (!c.popBackStack("markets", false)) home() }
        else c.navigate(key) { popUpTo("markets") { inclusive = false }; launchSingleTop = true }
    }
    /** Leaves a finished flow (welcome, a trade) for a tab, dropping what led there. */
    fun home(key: String = "markets") {
        c.navigate("markets") { popUpTo(c.graph.id) { inclusive = true }; launchSingleTop = true }
        if (key != "markets") c.navigate(key) { launchSingleTop = true }
    }
    /** Swaps the screen on top for another, so back skips it. */
    fun replace(route: String) { val top = c.currentBackStackEntry?.destination?.route; c.navigate(route) { if (top != null) popUpTo(top) { inclusive = true } } }
    fun share(text: String) { activity.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) }
    fun open(url: String) { runCatching { activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
}

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private var controller: NavHostController? = null
    /** A link that arrived before the screens were up: a notification tapped after the system had dropped the process. */
    private var pendingLink: Intent? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        // Debug builds can open any address read only, to check screens against real holdings.
        if (BuildConfig.DEBUG) intent.getStringExtra("watch")?.let { viewModel.watch(it) }
        if (BuildConfig.DEBUG) intent.getStringExtra("alert")?.let { viewModel.debugAlert(it) }

        setContent {
            WickTheme {
                val vm = viewModel
                val nc = rememberNavController().also { controller = it }
                val nav = remember(nc) { Nav(nc, this) }
                CompositionLocalProvider(LocalHost provides this) {
                    NavHost(
                        nc, startDestination = if (vm.wallet == null && !vm.skippedWelcome) "welcome" else "markets",
                        enterTransition = { fadeIn(tween(180)) }, exitTransition = { fadeOut(tween(120)) },
                        popEnterTransition = { EnterTransition.None }, popExitTransition = { ExitTransition.None },
                    ) {
                        composable("welcome") { WelcomeScreen(vm, nav) }
                        composable("markets") { MarketsScreen(vm, nav) }
                        composable("search") { SearchScreen(vm, nav) }
                        composable("scan") { ScanScreen(vm, nav) }
                        composable("ask") { AskScreen(vm, nav) }
                        composable("wallet") { WalletScreen(vm, nav) }
                        composable("activity") { ActivityScreen(vm, nav) }
                        composable("receive") { ReceiveScreen(vm, nav) }
                        // A price alert, the widget and a scanned code all land here through wick://token/<mint>.
                        composable(
                            "token/{mint}?check={check}",
                            arguments = listOf(navArgument("check") { type = NavType.StringType; defaultValue = "0" }),
                            deepLinks = listOf(navDeepLink { uriPattern = "wick://token/{mint}" }),
                        ) { e -> TokenScreen(vm, nav, e.arguments?.getString("mint").orEmpty(), openCheck = e.arguments?.getString("check") == "1") }
                        composable("buy/{mint}", deepLinks = listOf(navDeepLink { uriPattern = "wick://buy/{mint}" })) { e -> AmountScreen(vm, nav, e.arguments?.getString("mint").orEmpty(), sell = false) }
                        composable("sell/{mint}") { e -> AmountScreen(vm, nav, e.arguments?.getString("mint").orEmpty(), sell = true) }
                        composable("pay") { PayScreen(vm, nav) }
                        composable("paid/{id}") { e -> PaidScreen(vm, nav, e.arguments?.getString("id").orEmpty()) }
                        composable("done") { DoneScreen(vm, nav) }
                        composable("fail") { FailScreen(vm, nav) }
                        composable("receipt/{sig}") { e -> ReceiptScreen(vm, nav, e.arguments?.getString("sig").orEmpty()) }
                    }
                }
                // The screens above were restored as the person left them; a link that was waiting is followed now.
                LaunchedEffect(nc) { pendingLink?.let { pendingLink = null; nc.handleDeepLink(it) } }
                // Seeker Connect draws its own progress and error cards over whatever screen is up.
                SeekerConnectDialogs(vm.dialogs)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // When Android rebuilds the activity from its saved state it hands the new link over before anything is drawn.
        val c = controller
        if (c == null) pendingLink = intent else c.handleDeepLink(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.resumed()
    }
}
