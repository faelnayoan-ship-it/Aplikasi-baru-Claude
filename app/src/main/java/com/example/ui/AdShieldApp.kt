package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.example.auth.GoogleSignInHelper
import com.example.ui.components.AuroraBackground
import com.example.ui.components.FloatingNavBar
import com.example.ui.components.NavBarItem
import com.example.ui.screens.AccountScreen
import com.example.ui.screens.AuthScreen
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.toRoute
import com.example.ui.screens.OwnerPanelScreen
import com.example.ui.screens.ProFeatureHost
import com.example.ui.screens.ProHubScreen
import com.example.ui.screens.UpgradeScreen
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.model.ProtectionStatus
import com.example.ui.screens.AboutScreen
import com.example.ui.screens.AppsScreen
import com.example.ui.screens.BlocklistManagerScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DiagnosticScreen
import com.example.ui.screens.DnsSettingsScreen
import com.example.ui.screens.SettingsHomeScreen
import com.example.ui.screens.StatsAndLogsScreen
import com.example.ui.screens.WhitelistManagerScreen
import com.example.ui.strings.AppStringsProvider
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavySurface
import com.example.ui.theme.TextSecondary
import com.example.vpn.VpnStateHolder
import kotlinx.serialization.Serializable

@Serializable object RouteDashboard
@Serializable object RouteApps
@Serializable data class RouteStats(val initialTab: Int = 0)
@Serializable object RouteSettings
@Serializable object RouteBlocklist
@Serializable object RouteWhitelist
@Serializable object RouteDnsSettings
@Serializable object RouteDiagnostic
@Serializable object RouteAbout
@Serializable object RouteAccount
@Serializable object RouteUpgrade
@Serializable object RouteProHub
@Serializable data class RouteProFeature(val key: String)
@Serializable object RouteOwner

private data class TopNavItem(
    val route: Any,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

@Composable
fun AdShieldApp(
    viewModel: AdShieldViewModel = viewModel()
) {
    val context = LocalContext.current
    val navController = rememberNavController()

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val vpnState by viewModel.vpnState.collectAsStateWithLifecycle()
    val totals by viewModel.totals.collectAsStateWithLifecycle()
    val logs by viewModel.recentLogs.collectAsStateWithLifecycle()
    val topBlocked by viewModel.topBlockedDomains.collectAsStateWithLifecycle()
    val dailyStats by viewModel.dailyStats.collectAsStateWithLifecycle()
    val appStats by viewModel.appTrafficStats.collectAsStateWithLifecycle()
    val sources by viewModel.blocklistSources.collectAsStateWithLifecycle()
    val whitelist by viewModel.whitelistRules.collectAsStateWithLifecycle()
    val customBlocks by viewModel.customBlockRules.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val isScanningApps by viewModel.isScanningApps.collectAsStateWithLifecycle()
    val diagnosticChecks by viewModel.diagnosticChecks.collectAsStateWithLifecycle()
    val isRunningDiagnostics by viewModel.isRunningDiagnostics.collectAsStateWithLifecycle()
    val dnsTestResult by viewModel.dnsTestResult.collectAsStateWithLifecycle()
    val blocklistUpdateMsg by viewModel.blocklistUpdateMessage.collectAsStateWithLifecycle()
    val uptimeSeconds by viewModel.uptimeSeconds.collectAsStateWithLifecycle()

    val strings = AppStringsProvider.get(settings.language)

    val auth by viewModel.authState.collectAsStateWithLifecycle()
    val planState by viewModel.planState.collectAsStateWithLifecycle()
    val appConfig by viewModel.appConfig.collectAsStateWithLifecycle()
    var forceAuth by remember { mutableStateOf(false) }
    LaunchedEffect(auth.currentId, auth.guest) { forceAuth = false }
    LaunchedEffect(Unit) { viewModel.signInRequests.collect { forceAuth = true } }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(settings.language) {
        viewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(AppStringsProvider.get(settings.language).t(msg.en, *msg.args.toTypedArray()))
        }
    }
    // Fallback when no OAuth web client id is configured: let the user pick a Google account that is
    // already signed in on this phone (Android account chooser). No password / token is read.
    val accountChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val email = result.data?.getStringExtra(android.accounts.AccountManager.KEY_ACCOUNT_NAME)
        if (result.resultCode == Activity.RESULT_OK && !email.isNullOrBlank()) {
            val display = email.substringBefore('@').split('.', '_', '-')
                .filter { it.isNotEmpty() }
                .joinToString(" ") { part -> part.replaceFirstChar { c -> c.uppercase() } }
            viewModel.onGoogleResult(GoogleSignInHelper.Outcome.Success(display.ifEmpty { email }, email, null))
        } else {
            viewModel.onGoogleResult(GoogleSignInHelper.Outcome.Cancelled)
        }
    }
    val launchGoogle: () -> Unit = {
        if (GoogleSignInHelper.isConfigured) {
            viewModel.googleSignIn { GoogleSignInHelper.signIn(context) }
        } else {
            val launched = runCatching {
                @Suppress("DEPRECATION")
                val intent = android.accounts.AccountManager.newChooseAccountIntent(
                    null, null, arrayOf("com.google"), false, null, null, null, null
                )
                accountChooserLauncher.launch(intent)
            }
            if (launched.isFailure) {
                viewModel.onGoogleResult(GoogleSignInHelper.Outcome.NotConfigured)
            }
        }
    }
    LaunchedEffect(Unit) { viewModel.googleRequests.collect { launchGoogle() } }
    val authBusy by viewModel.authBusy.collectAsStateWithLifecycle()
    val showAuth = auth.needsAuth || forceAuth

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.startProtection()
        } else {
            VpnStateHolder.setStatus(ProtectionStatus.PERMISSION_REQUIRED, strings.t("VPN permission denied"))
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Proceed with VPN flow regardless of notification permission grant
        val prepareIntent = VpnService.prepare(context)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            viewModel.startProtection()
        }
    }

    val requestStartProtection: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val prepareIntent = VpnService.prepare(context)
            if (prepareIntent != null) {
                vpnPermissionLauncher.launch(prepareIntent)
            } else {
                viewModel.startProtection()
            }
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = navBackStackEntry?.destination

    val topLevelItems = listOf(
        TopNavItem(RouteDashboard, strings.navHome, Icons.Filled.Home, Icons.Outlined.Home, "bottom_nav_home"),
        TopNavItem(RouteApps, strings.navApps, Icons.Filled.Apps, Icons.Outlined.Apps, "bottom_nav_apps"),
        TopNavItem(RouteStats(0), strings.navStats, Icons.Filled.BarChart, Icons.Outlined.BarChart, "bottom_nav_stats"),
        TopNavItem(RouteSettings, strings.navSettings, Icons.Filled.Settings, Icons.Outlined.Settings, "bottom_nav_settings")
    )

    val showTopLevelNav = currentDest?.let { dest ->
        dest.hasRoute<RouteDashboard>() ||
            dest.hasRoute<RouteApps>() ||
            dest.hasRoute<RouteStats>() ||
            dest.hasRoute<RouteSettings>()
    } ?: true

    val navigateTopLevel: (Any) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    AuroraBackground(modifier = Modifier.fillMaxSize()) {
    if (!auth.loaded) {
        // wait for stored account state
    } else if (showAuth) {
        BackHandler(enabled = forceAuth) { forceAuth = false }
        AuthScreen(
            strings = strings,
            language = settings.language,
            savedAccounts = auth.accounts,
            canClose = forceAuth,
            onClose = { forceAuth = false },
            onSetLanguage = { viewModel.setLanguage(it) },
            onLogin = { e, p, onErr -> viewModel.login(e, p, onErr) },
            onRegister = { n, e, p, c, onErr -> viewModel.register(n, e, p, c, onErr) },
            onGoogle = launchGoogle,
            onGuest = { viewModel.continueAsGuest(); forceAuth = false },
            busy = authBusy
        )
    } else
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showTopLevelNav && !useRail) {
                    FloatingNavBar(
                        items = topLevelItems.map { item ->
                            val selected = when (item.route) {
                                is RouteDashboard -> currentDest?.hasRoute<RouteDashboard>() == true
                                is RouteApps -> currentDest?.hasRoute<RouteApps>() == true
                                is RouteStats -> currentDest?.hasRoute<RouteStats>() == true
                                is RouteSettings -> currentDest?.hasRoute<RouteSettings>() == true
                                else -> false
                            }
                            NavBarItem(
                                label = item.label,
                                selectedIcon = item.selectedIcon,
                                unselectedIcon = item.unselectedIcon,
                                selected = selected,
                                testTag = item.testTag,
                                onClick = { navigateTopLevel(item.route) }
                            )
                        }
                    )
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showTopLevelNav && useRail) {
                    NavigationRail(
                        containerColor = Color.Transparent,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        topLevelItems.forEach { item ->
                            val selected = when (item.route) {
                                is RouteDashboard -> currentDest?.hasRoute<RouteDashboard>() == true
                                is RouteApps -> currentDest?.hasRoute<RouteApps>() == true
                                is RouteStats -> currentDest?.hasRoute<RouteStats>() == true
                                is RouteSettings -> currentDest?.hasRoute<RouteSettings>() == true
                                else -> false
                            }
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label, maxLines = 1) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = EmeraldBright,
                                    selectedTextColor = EmeraldBright,
                                    indicatorColor = EmeraldContainer,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary
                                )
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = RouteDashboard,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 760.dp),
                        enterTransition = { fadeIn(tween(240)) + slideInHorizontally(tween(280)) { it / 14 } },
                        exitTransition = { fadeOut(tween(140)) },
                        popEnterTransition = { fadeIn(tween(240)) + slideInHorizontally(tween(280)) { -it / 14 } },
                        popExitTransition = { fadeOut(tween(140)) + slideOutHorizontally(tween(220)) { it / 14 } }
                    ) {
                        composable<RouteDashboard> {
                            DashboardScreen(
                                vpnState = vpnState,
                                totals = totals,
                                settings = settings,
                                installedAppsCount = installedApps.size,
                                loadedRulesCount = viewModel.loadedRuleCount,
                                uptimeSeconds = uptimeSeconds,
                                strings = strings,
                                account = auth.current,
                                plan = planState,
                                appConfig = appConfig,
                                onOpenUpgrade = { navController.navigate(RouteUpgrade) },
                                onStartProtection = requestStartProtection,
                                onStopProtection = { viewModel.stopProtection() },
                                onOpenAccount = { navController.navigate(RouteAccount) },
                                onSetLanguage = { viewModel.setLanguage(it) },
                                onOpenLogs = { navController.navigate(RouteStats(initialTab = 1)) },
                                onOpenDiagnostics = { navController.navigate(RouteDiagnostic) },
                                onOpenApps = { navigateTopLevel(RouteApps) },
                                onOpenStats = { navigateTopLevel(RouteStats(0)) },
                                onOpenBlocklist = { navController.navigate(RouteBlocklist) },
                                onOpenWhitelist = { navController.navigate(RouteWhitelist) },
                                onOpenDns = { navController.navigate(RouteDnsSettings) }
                            )
                        }
                        composable<RouteApps> {
                            AppsScreen(
                                apps = installedApps,
                                isScanning = isScanningApps,
                                settings = settings,
                                strings = strings,
                                onScanAgain = { viewModel.scanAppsOnce() },
                                onSetRoutingMode = { viewModel.setAppRoutingMode(it) },
                                onToggleAppSelected = { pkg, checked -> viewModel.toggleAppSelected(pkg, checked) },
                                onSelectAll = { viewModel.selectAllApps() },
                                onDeselectAll = { viewModel.deselectAllApps() }
                            )
                        }
                        composable<RouteStats> { backStackEntry ->
                            val tab = backStackEntry.arguments?.getInt("initialTab") ?: 0
                            StatsAndLogsScreen(
                                initialSubTab = tab,
                                totals = totals,
                                topBlocked = topBlocked,
                                dailyStats = dailyStats,
                                appStats = appStats,
                                logs = logs,
                                language = settings.language,
                                strings = strings,
                                onAllowDomain = { domain -> viewModel.addWhitelistDomain(domain, "Quick allow from logs") },
                                onResetStats = { viewModel.resetAllStats() }
                            )
                        }
                        composable<RouteSettings> {
                            SettingsHomeScreen(
                                settings = settings,
                                loadedRulesCount = viewModel.loadedRuleCount,
                                strings = strings,
                                account = auth.current,
                                plan = planState,
                                isOwner = planState.role != null,
                                onOpenUpgrade = { navController.navigate(RouteUpgrade) },
                                onOpenPro = { navController.navigate(RouteProHub) },
                                onOpenOwner = { navController.navigate(RouteOwner) },
                                onOpenAccount = { navController.navigate(RouteAccount) },
                                onSetLanguage = { viewModel.setLanguage(it) },
                                onSetTheme = { viewModel.setTheme(it) },
                                onNavigateBlocklist = { navController.navigate(RouteBlocklist) },
                                onNavigateWhitelist = { navController.navigate(RouteWhitelist) },
                                onNavigateDns = { navController.navigate(RouteDnsSettings) },
                                onNavigateLogs = { navController.navigate(RouteStats(initialTab = 1)) },
                                onNavigateDiagnostic = { navController.navigate(RouteDiagnostic) },
                                onNavigateAbout = { navController.navigate(RouteAbout) }
                            )
                        }
                        composable<RouteBlocklist> {
                            BlocklistManagerScreen(
                                sources = sources,
                                customRules = customBlocks,
                                settings = settings,
                                isUpdating = vpnState.status == ProtectionStatus.UPDATING_BLOCKLIST,
                                updateMessage = blocklistUpdateMsg,
                                loadedRulesCount = viewModel.loadedRuleCount,
                                strings = strings,
                                onBack = { navController.popBackStack() },
                                onToggleSource = { id, en -> viewModel.setSourceEnabled(id, en) },
                                onToggleCategory = { a, t, an, m -> viewModel.setCategoryEnabled(a, t, an, m) },
                                onToggleAutoUpdate = { viewModel.setAutoUpdateBlocklist(it) },
                                onUpdateNow = { viewModel.updateBlocklistsNow() },
                                onAddCustomDomain = { d, cb -> viewModel.addCustomBlockDomain(d, cb) },
                                onImportText = { txt, cb -> viewModel.importCustomBlocklist(txt, cb) },
                                onDeleteCustomRule = { viewModel.removeCustomBlockDomain(it) },
                                onClearCustomRules = { viewModel.clearCustomBlocklist() }
                            )
                        }
                        composable<RouteWhitelist> {
                            WhitelistManagerScreen(
                                rules = whitelist,
                                language = settings.language,
                                strings = strings,
                                onBack = { navController.popBackStack() },
                                onAddDomain = { d, cb -> viewModel.addWhitelistDomain(d, "", cb) },
                                onDeleteRule = { viewModel.removeWhitelistDomain(it) }
                            )
                        }
                        composable<RouteDnsSettings> {
                            DnsSettingsScreen(
                                settings = settings,
                                dnsTestResult = dnsTestResult,
                                strings = strings,
                                onBack = { navController.popBackStack() },
                                onSave = { m, p, s, t, r, v6, doh, quic, cname, dynIp, sni, onErr ->
                                    viewModel.saveDnsAndLayerSettings(m, p, s, t, r, v6, doh, quic, cname, dynIp, sni, onErr)
                                },
                                onTestConnection = { m, p, s, t -> viewModel.testDnsConnection(m, p, s, t) }
                            )
                        }
                        composable<RouteDiagnostic> {
                            DiagnosticScreen(
                                checks = diagnosticChecks,
                                isRunning = isRunningDiagnostics,
                                language = settings.language,
                                strings = strings,
                                onBack = { navController.popBackStack() },
                                onRunDiagnostics = { viewModel.runDiagnostics() }
                            )
                        }
                        composable<RouteAccount> {
                            AccountScreen(
                                strings = strings,
                                auth = auth,
                                plan = planState,
                                onBack = { navController.popBackStack() },
                                onAddAccount = { forceAuth = true },
                                onLogout = { viewModel.logout() },
                                onSwitch = { id, pw, onErr -> viewModel.switchAccount(id, pw, onErr) },
                                onDelete = { viewModel.deleteAccount(it) }
                            )
                        }
                        composable<RouteUpgrade> {
                            UpgradeScreen(
                                backend = viewModel.backend,
                                plan = planState,
                                onBack = { navController.popBackStack() },
                                onNeedSignIn = { forceAuth = true }
                            )
                        }
                        composable<RouteProHub> {
                            ProHubScreen(
                                plan = planState,
                                onBack = { navController.popBackStack() },
                                onOpen = { navController.navigate(RouteProFeature(it)) },
                                onUpgrade = { navController.navigate(RouteUpgrade) }
                            )
                        }
                        composable<RouteProFeature> { entry ->
                            val route = entry.toRoute<RouteProFeature>()
                            ProFeatureHost(
                                feature = route.key,
                                plan = planState,
                                logs = logs,
                                appStats = appStats,
                                dailyStats = dailyStats,
                                topBlocked = topBlocked,
                                settings = settings,
                                vpnState = vpnState,
                                loadedRules = viewModel.loadedRuleCount,
                                whitelist = whitelist,
                                customBlocks = customBlocks,
                                onBack = { navController.popBackStack() },
                                onUpgrade = { navController.navigate(RouteUpgrade) },
                                onApplyDns = { p, s2 -> viewModel.applyDns(p, s2) },
                                onDnsAuto = { viewModel.setDnsAutomatic() },
                                onApplyProfile = { a, t, an, m -> viewModel.setCategoryEnabled(a, t, an, m) },
                                onOpenBlocklist = { navController.navigate(RouteBlocklist) },
                                onBlockDomain = { d -> viewModel.addCustomBlockDomain(d) }
                            )
                        }
                        composable<RouteOwner> {
                            OwnerPanelScreen(
                                backend = viewModel.backend,
                                role = planState.role,
                                onBack = { navController.popBackStack() }
                            )
                        }
                        composable<RouteAbout> {
                            AboutScreen(
                                language = settings.language,
                                strings = strings,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }
    }
}
