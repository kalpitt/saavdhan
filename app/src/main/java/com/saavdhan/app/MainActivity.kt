package com.saavdhan.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.saavdhan.app.i18n.LocaleManager
import com.saavdhan.app.system.deeplink.SettingsDeepLinks
import com.saavdhan.app.system.overlay.OverlayCoach
import com.saavdhan.app.system.watchdog.GuardService
import com.saavdhan.app.system.watchdog.ThreatNotifier
import com.saavdhan.app.system.watchdog.Watchdog
import com.saavdhan.app.ui.cleanup.CleanupScreen
import com.saavdhan.app.ui.cleanup.CleanupViewModel
import com.saavdhan.app.ui.detail.AppDetailScreen
import com.saavdhan.app.ui.help.HelpScreen
import com.saavdhan.app.ui.onboarding.LanguageScreen
import com.saavdhan.app.ui.onboarding.WelcomeScreen
import com.saavdhan.app.ui.scan.HomeActions
import com.saavdhan.app.ui.scan.ScanScreen
import com.saavdhan.app.ui.scan.ScanViewModel
import com.saavdhan.app.ui.settings.SettingsScreen
import com.saavdhan.app.ui.theme.SaavdhanTheme

class MainActivity : ComponentActivity() {

    /** The app a tapped warning is about; its page opens as soon as the screens are ready. */
    private var warnedPackage by mutableStateOf<String?>(null)

    private var alertsAskedAt = 0L
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            // After two refusals Android says "no" by itself without showing anything, and the
            // button would look broken. An answer faster than any human means that happened: open
            // the settings page instead.
            val answeredByAndroid = SystemClock.elapsedRealtime() - alertsAskedAt < 400
            if (!granted && answeredByAndroid) openAlertSettings()
        }

    // Apply the chosen language BEFORE any screen is built.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleManager.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge() // also keeps the clock and battery icons readable in light and dark
        // Not on a rebuild (rotation, language change): that would reopen the page after "back".
        if (savedInstanceState == null) warnedPackage = warnedPackageFrom(intent)
        // Schedule the background watchdog + run an immediate new-app scan.
        Watchdog.onAppOpen(this)
        setContent {
            SaavdhanTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    SaavdhanApp(
                        hasChosenLanguage = LocaleManager.hasChosen(this),
                        currentLanguage = LocaleManager.getLanguage(this) ?: LocaleManager.ENGLISH,
                        onChooseLanguage = { language ->
                            LocaleManager.setLanguage(this, language)
                            // Rebuild the activity so the new language takes effect everywhere.
                            recreate()
                        },
                        onTurnOnAlerts = ::turnOnAlerts,
                        warnedPackage = warnedPackage,
                        onWarningOpened = { warnedPackage = null }
                    )
                }
            }
        }
    }

    // A warning tapped while the app is already open arrives here.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        warnedPackageFrom(intent)?.let { warnedPackage = it }
    }

    override fun onResume() {
        super.onResume()
        // Hide any lingering overlay coaching banner when the user returns to the app — the coach
        // is only meant to float over the system Settings screen, never over Saavdhan itself.
        OverlayCoach.hide(this)
    }

    /** Ask for permission where Android allows asking; otherwise go to the page with the switch. */
    private fun turnOnAlerts() {
        val canAsk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (canAsk) {
            alertsAskedAt = SystemClock.elapsedRealtime()
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openAlertSettings()
        }
    }

    private fun openAlertSettings() = SettingsDeepLinks.launch(this, ThreatNotifier.settingsIntents(this))

    companion object {
        private const val EXTRA_WARNED_PACKAGE = "com.saavdhan.app.WARNED_PACKAGE"
        private val PACKAGE_NAME = Regex("[A-Za-z0-9_.]+")

        /** Opens Saavdhan straight on [packageName]'s page. */
        fun openAppIntent(context: Context, packageName: String): Intent =
            Intent(context, MainActivity::class.java).putExtra(EXTRA_WARNED_PACKAGE, packageName)

        /** Any app can start this activity, so accept only something shaped like a package name. */
        private fun warnedPackageFrom(intent: Intent?): String? =
            intent?.getStringExtra(EXTRA_WARNED_PACKAGE)?.takeIf { PACKAGE_NAME.matches(it) }
    }
}

private object Routes {
    const val ONBOARDING = "onboarding"
    const val WELCOME = "welcome"
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val HELP = "help"
    const val DETAIL = "detail/{pkg}"
    fun detail(packageName: String) = "detail/$packageName"
    const val CLEANUP = "cleanup/{pkg}"
    fun cleanup(packageName: String) = "cleanup/$packageName"
}

@Composable
fun SaavdhanApp(
    hasChosenLanguage: Boolean,
    currentLanguage: String,
    onChooseLanguage: (String) -> Unit,
    onTurnOnAlerts: () -> Unit,
    warnedPackage: String?,
    onWarningOpened: () -> Unit
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    // One shared scan view-model so Home and Detail see the same results.
    val scanViewModel: ScanViewModel = viewModel()
    val afterLanguage = if (LocaleManager.wasWelcomed(context)) Routes.HOME else Routes.WELCOME

    // Picking a language recreates the activity, and Navigation then restores the back stack it
    // saved BEFORE the pick — which still points at onboarding, overriding startDestination. So
    // once a language exists, steer any restored onboarding entry onwards (and drop onboarding
    // from the stack so the back button exits the app rather than reopening it).
    LaunchedEffect(hasChosenLanguage) {
        if (hasChosenLanguage && navController.currentDestination?.route == Routes.ONBOARDING) {
            navController.navigate(afterLanguage) {
                popUpTo(Routes.ONBOARDING) { inclusive = true }
            }
        }
    }

    // A tapped warning goes straight to the dangerous app, with Home underneath for "back".
    LaunchedEffect(warnedPackage) {
        if (warnedPackage != null && hasChosenLanguage) {
            navController.navigate(Routes.detail(warnedPackage)) {
                popUpTo(Routes.HOME)
                launchSingleTop = true
            }
            onWarningOpened()
        }
    }

    fun goHome() {
        if (!navController.popBackStack(Routes.HOME, inclusive = false)) navController.navigate(Routes.HOME)
    }

    NavHost(
        navController = navController,
        startDestination = if (hasChosenLanguage) afterLanguage else Routes.ONBOARDING
    ) {
        composable(Routes.ONBOARDING) {
            LanguageScreen(onChosen = onChooseLanguage)
        }
        composable(Routes.WELCOME) {
            WelcomeScreen(
                alertsAllowed = ThreatNotifier.alertsAllowed(context),
                onTurnOnAlerts = onTurnOnAlerts,
                onContinue = {
                    LocaleManager.setWelcomed(context)
                    GuardService.ensureRunning(context)
                    navController.navigate(Routes.HOME) {
                        popUpTo(Routes.WELCOME) { inclusive = true }
                    }
                }
            )
        }
        composable(Routes.HOME) {
            ScanScreen(
                viewModel = scanViewModel,
                actions = HomeActions(
                    onAppClick = { pkg -> navController.navigate(Routes.detail(pkg)) },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onOpenHelp = { navController.navigate(Routes.HELP) },
                    onTurnOnAlerts = onTurnOnAlerts
                )
            )
        }
        composable(
            route = Routes.DETAIL,
            arguments = listOf(navArgument("pkg") { type = NavType.StringType })
        ) { backStackEntry ->
            val pkg = backStackEntry.arguments?.getString("pkg").orEmpty()
            AppDetailScreen(
                viewModel = scanViewModel,
                packageName = pkg,
                onBack = { goHome() },
                onStartCleanup = { navController.navigate(Routes.cleanup(pkg)) },
                onOpenHelp = { navController.navigate(Routes.HELP) }
            )
        }
        composable(
            route = Routes.CLEANUP,
            arguments = listOf(navArgument("pkg") { type = NavType.StringType })
        ) { backStackEntry ->
            val pkg = backStackEntry.arguments?.getString("pkg").orEmpty()
            // A fresh CleanupViewModel per cleanup, scoped to this nav entry.
            val cleanupViewModel: CleanupViewModel = viewModel()
            CleanupScreen(
                viewModel = cleanupViewModel,
                packageName = pkg,
                otherThreatsRemain = scanViewModel.hasOtherThreats(pkg),
                onBack = { navController.popBackStack() },
                onFinish = { goHome() },
                onOpenHelp = { navController.navigate(Routes.HELP) }
            )
        }
        composable(Routes.HELP) {
            HelpScreen(onBack = { navController.popBackStack() }, onCheckPhone = { goHome() })
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                currentLanguage = currentLanguage,
                onChooseLanguage = onChooseLanguage,
                onTurnOnAlerts = onTurnOnAlerts,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
