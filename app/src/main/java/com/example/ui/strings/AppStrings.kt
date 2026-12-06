package com.example.ui.strings

import androidx.compose.runtime.staticCompositionLocalOf
import com.example.data.model.AppLanguage
import com.example.data.model.AppScanLabel
import com.example.data.model.ProtectionStatus

/**
 * Runtime translator. English text is the lookup key; every language has its own table
 * (see Tr*.kt). A missing key falls back to the English source text, so the UI never breaks.
 */
class UiStrings(val language: AppLanguage) {

    private val table: Map<String, String> = when (language) {
        AppLanguage.ENGLISH -> emptyMap()
        AppLanguage.INDONESIAN -> TrIndonesian.map
        AppLanguage.JAVANESE -> TrJavanese.map
        AppLanguage.SPANISH -> TrSpanish.map
        AppLanguage.FRENCH -> TrFrench.map
        AppLanguage.PORTUGUESE -> TrPortuguese.map
        AppLanguage.ARABIC -> TrArabic.map
        AppLanguage.HINDI -> TrHindi.map
        AppLanguage.CHINESE -> TrChinese.map
        AppLanguage.JAPANESE -> TrJapanese.map
        AppLanguage.KOREAN -> TrKorean.map
    }

    /** Translate an English source string. */
    fun t(en: String): String = table[en] ?: en

    /** Translate and substitute {0}, {1}... placeholders. */
    fun t(en: String, vararg args: Any?): String {
        var result = t(en)
        args.forEachIndexed { index, arg -> result = result.replace("{" + index + "}", arg.toString()) }
        return result
    }

    val navHome: String get() = t("Home")
    val navApps: String get() = t("Apps")
    val navStats: String get() = t("Statistics")
    val navSettings: String get() = t("Settings")
    val startProtection: String get() = t("ACTIVATE SHIELD")
    val stopProtection: String get() = t("DEACTIVATE SHIELD")
    val statusOff: String get() = t("Shield Offline")
    val statusConnecting: String get() = t("Arming Shield...")
    val statusOn: String get() = t("Shield Active")
    val statusUpdating: String get() = t("Syncing Threat Database...")
    val statusError: String get() = t("Connection Error")
    val statusPermissionRequired: String get() = t("Permission Required")
    val requestsChecked: String get() = t("Scanned Requests")
    val adsBlocked: String get() = t("Ads Neutralized")
    val trackersBlocked: String get() = t("Trackers Neutralized")
    val protectedApps: String get() = t("Shielded Apps")
    val dnsStatus: String get() = t("DNS Status")
    val vpnStatus: String get() = t("VPN Status")
    val activeUptime: String get() = t("Active Uptime")
    val privateDnsWarningTitle: String get() = t("Android Private DNS Active (Bypass Detected)")
    val privateDnsWarningBody: String get() = t("Private DNS bypasses local port-53 filtering, so protection is incomplete. Disable it in Android Settings > Network & Internet > Private DNS > Off.")
    val revokedNotice: String get() = t("VPN was disabled from Android Settings or revoked by another VPN app.")
    val honestDisclaimer: String get() = t("Local DNS filtering does not perform HTTPS/TLS interception and cannot guarantee all ads (including first-party ads like YouTube) are blocked.")
    val appScannerTitle: String get() = t("App Scanner")
    val appManagementTitle: String get() = t("App Management")
    val scanAgain: String get() = t("SCAN AGAIN")
    val scanning: String get() = t("Scanning...")
    val filterAllApps: String get() = t("All")
    val filterPossibleAds: String get() = t("Ad-Supported")
    val filterSelectedApps: String get() = t("Selected")
    val filterSystemApps: String get() = t("System")
    val routingModeA: String get() = t("Mode A: Protect all apps except excluded")
    val routingModeB: String get() = t("Mode B: Protect only selected apps")
    val routingScopeNotice: String get() = t("Apps outside the selected routing scope bypass ADSHIELD filtering.")
    val selectAll: String get() = t("Select All")
    val deselectAll: String get() = t("Deselect All")
    val searchPlaceholder: String get() = t("Search app name or package...")
    val statisticsTitle: String get() = t("Statistics")
    val logsTitle: String get() = t("Protection Logs")
    val resetStatistics: String get() = t("Reset Statistics")
    val resetConfirmTitle: String get() = t("Reset All Statistics & Logs?")
    val resetConfirmBody: String get() = t("All local filtering counters and protection logs will be permanently deleted.")
    val confirm: String get() = t("Reset")
    val cancel: String get() = t("Cancel")
    val allowThisDomain: String get() = t("Allow this domain")
    val totalRequests: String get() = t("Total DNS Requests")
    val blocked: String get() = t("Blocked")
    val allowed: String get() = t("Allowed")
    val topBlockedDomains: String get() = t("Most Frequently Blocked Domains")
    val dailyStats: String get() = t("Daily Statistics")
    val perAppStats: String get() = t("Per-App Statistics")
    val perAppNote: String get() = t("Shown only when Android 10+ UID attribution is accurate. Unattributed connections are recorded as Unknown.")
    val settingsTitle: String get() = t("Settings")
    val blocklistManager: String get() = t("Blocklist Manager")
    val whitelistManager: String get() = t("Whitelist Manager")
    val dnsSettings: String get() = t("DNS & Layer Settings")
    val diagnosticTitle: String get() = t("Live Diagnostics")
    val aboutTitle: String get() = t("About ADSHIELD")
    val languageLabel: String get() = t("Language")
    val updateNow: String get() = t("Update Now")
    val updating: String get() = t("Updating...")
    val autoUpdateLabel: String get() = t("Periodic Auto-Update (WorkManager 24h)")
    val addDomainPlaceholder: String get() = t("e.g. ads.example.com")
    val add: String get() = t("Add")
    val testDnsConnection: String get() = t("Test DNS Connection")
    val runDiagnostics: String get() = t("RUN DIAGNOSTICS")
    val notImplementedBadge: String get() = t("NOT IMPLEMENTED")

    fun statusText(status: ProtectionStatus): String = when (status) {
        ProtectionStatus.OFF -> statusOff
        ProtectionStatus.CONNECTING -> statusConnecting
        ProtectionStatus.ON -> statusOn
        ProtectionStatus.UPDATING_BLOCKLIST -> statusUpdating
        ProtectionStatus.CONNECTION_ERROR -> statusError
        ProtectionStatus.PERMISSION_REQUIRED -> statusPermissionRequired
    }

    fun scanLabelText(label: AppScanLabel): String = when (label) {
        AppScanLabel.POSSIBLE_AD_DOMAINS -> t("Possible Ad Domains")
        AppScanLabel.POSSIBLE_TRACKERS -> t("Possible Trackers")
        AppScanLabel.NO_KNOWN_AD_DOMAINS_DETECTED -> t("No Known Ad Domains Detected")
        AppScanLabel.NOT_ENOUGH_DATA -> t("Not Enough Data")
    }
}

object AppStringsProvider {
    private val cache = HashMap<AppLanguage, UiStrings>()
    fun get(language: AppLanguage): UiStrings = synchronized(cache) { cache.getOrPut(language) { UiStrings(language) } }
}

val LocalStrings = staticCompositionLocalOf { AppStringsProvider.get(AppLanguage.INDONESIAN) }
