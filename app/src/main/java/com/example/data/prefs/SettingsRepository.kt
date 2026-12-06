package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AppLanguage
import com.example.data.model.AppRoutingMode
import com.example.data.model.BlockResponseMode
import com.example.data.model.DnsMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.adShieldDataStore: DataStore<Preferences> by preferencesDataStore(name = "adshield_settings")

data class SettingsSnapshot(
    val blockResponseMode: BlockResponseMode = BlockResponseMode.NXDOMAIN,
    val blockIpv6: Boolean = true,
    val blockDoHBypass: Boolean = true,
    val blockQuic: Boolean = true,
    val enableCnameUncloaking: Boolean = true,
    val enableDynamicIpBlocking: Boolean = true,
    val enableSniInspection: Boolean = true,
    val dnsMode: DnsMode = DnsMode.AUTOMATIC,
    val customPrimaryDns: String = "1.1.1.1",
    val customSecondaryDns: String = "9.9.9.9",
    val dnsTimeoutMs: Int = 3500,
    val autoUpdateBlocklist: Boolean = true,
    val appRoutingMode: AppRoutingMode = AppRoutingMode.EXCLUDE_SELECTED,
    val excludedPackages: Set<String> = emptySet(),
    val includedPackages: Set<String> = emptySet(),
    val language: AppLanguage = AppLanguage.INDONESIAN,
    val themeId: String = "ROYAL_VIOLET",
    val categoryAdsEnabled: Boolean = true,
    val categoryTrackingEnabled: Boolean = true,
    val categoryAnalyticsEnabled: Boolean = true,
    val categoryMalwareEnabled: Boolean = true
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val BLOCK_RESPONSE_MODE = stringPreferencesKey("block_response_mode")
        val BLOCK_IPV6 = booleanPreferencesKey("block_ipv6")
        val BLOCK_DOH_BYPASS = booleanPreferencesKey("block_doh_bypass")
        val BLOCK_QUIC = booleanPreferencesKey("block_quic")
        val CNAME_UNCLOAKING = booleanPreferencesKey("cname_uncloaking")
        val DYNAMIC_IP_BLOCKING = booleanPreferencesKey("dynamic_ip_blocking")
        val SNI_INSPECTION = booleanPreferencesKey("sni_inspection")
        val DNS_MODE = stringPreferencesKey("dns_mode")
        val CUSTOM_PRIMARY_DNS = stringPreferencesKey("custom_primary_dns")
        val CUSTOM_SECONDARY_DNS = stringPreferencesKey("custom_secondary_dns")
        val DNS_TIMEOUT_MS = intPreferencesKey("dns_timeout_ms")
        val AUTO_UPDATE_BLOCKLIST = booleanPreferencesKey("auto_update_blocklist")
        val APP_ROUTING_MODE = stringPreferencesKey("app_routing_mode")
        val EXCLUDED_PACKAGES = stringSetPreferencesKey("excluded_packages")
        val INCLUDED_PACKAGES = stringSetPreferencesKey("included_packages")
        val LANGUAGE = stringPreferencesKey("language")
        val THEME = stringPreferencesKey("theme_id")
        val CAT_ADS = booleanPreferencesKey("cat_ads")
        val CAT_TRACKING = booleanPreferencesKey("cat_tracking")
        val CAT_ANALYTICS = booleanPreferencesKey("cat_analytics")
        val CAT_MALWARE = booleanPreferencesKey("cat_malware")
    }

    val settingsFlow: Flow<SettingsSnapshot> = context.adShieldDataStore.data.map { prefs ->
        SettingsSnapshot(
            blockResponseMode = prefs[Keys.BLOCK_RESPONSE_MODE]
                ?.let { runCatching { BlockResponseMode.valueOf(it) }.getOrNull() }
                ?: BlockResponseMode.NXDOMAIN,
            blockIpv6 = prefs[Keys.BLOCK_IPV6] ?: true,
            blockDoHBypass = prefs[Keys.BLOCK_DOH_BYPASS] ?: true,
            blockQuic = prefs[Keys.BLOCK_QUIC] ?: true,
            enableCnameUncloaking = prefs[Keys.CNAME_UNCLOAKING] ?: true,
            enableDynamicIpBlocking = prefs[Keys.DYNAMIC_IP_BLOCKING] ?: true,
            enableSniInspection = prefs[Keys.SNI_INSPECTION] ?: true,
            dnsMode = prefs[Keys.DNS_MODE]
                ?.let { runCatching { DnsMode.valueOf(it) }.getOrNull() }
                ?: DnsMode.AUTOMATIC,
            customPrimaryDns = prefs[Keys.CUSTOM_PRIMARY_DNS] ?: "1.1.1.1",
            customSecondaryDns = prefs[Keys.CUSTOM_SECONDARY_DNS] ?: "9.9.9.9",
            dnsTimeoutMs = (prefs[Keys.DNS_TIMEOUT_MS] ?: 3500).coerceIn(1000, 10000),
            autoUpdateBlocklist = prefs[Keys.AUTO_UPDATE_BLOCKLIST] ?: true,
            appRoutingMode = prefs[Keys.APP_ROUTING_MODE]
                ?.let { runCatching { AppRoutingMode.valueOf(it) }.getOrNull() }
                ?: AppRoutingMode.EXCLUDE_SELECTED,
            excludedPackages = prefs[Keys.EXCLUDED_PACKAGES] ?: emptySet(),
            includedPackages = prefs[Keys.INCLUDED_PACKAGES] ?: emptySet(),
            language = prefs[Keys.LANGUAGE]
                ?.let { runCatching { AppLanguage.valueOf(it) }.getOrNull() }
                ?: AppLanguage.INDONESIAN,
            themeId = prefs[Keys.THEME] ?: "ROYAL_VIOLET",
            categoryAdsEnabled = prefs[Keys.CAT_ADS] ?: true,
            categoryTrackingEnabled = prefs[Keys.CAT_TRACKING] ?: true,
            categoryAnalyticsEnabled = prefs[Keys.CAT_ANALYTICS] ?: true,
            categoryMalwareEnabled = prefs[Keys.CAT_MALWARE] ?: true
        )
    }

    suspend fun setBlockResponseMode(mode: BlockResponseMode) {
        context.adShieldDataStore.edit { it[Keys.BLOCK_RESPONSE_MODE] = mode.name }
    }

    suspend fun setBlockIpv6(enabled: Boolean) {
        context.adShieldDataStore.edit { it[Keys.BLOCK_IPV6] = enabled }
    }

    suspend fun setBlockDoHBypass(enabled: Boolean) {
        context.adShieldDataStore.edit { it[Keys.BLOCK_DOH_BYPASS] = enabled }
    }

    suspend fun setBlockQuic(enabled: Boolean) {
        context.adShieldDataStore.edit { it[Keys.BLOCK_QUIC] = enabled }
    }

    suspend fun setCnameUncloaking(enabled: Boolean) {
        context.adShieldDataStore.edit { it[Keys.CNAME_UNCLOAKING] = enabled }
    }

    suspend fun setDynamicIpBlocking(enabled: Boolean) {
        context.adShieldDataStore.edit { it[Keys.DYNAMIC_IP_BLOCKING] = enabled }
    }

    suspend fun setSniInspection(enabled: Boolean) {
        context.adShieldDataStore.edit { it[Keys.SNI_INSPECTION] = enabled }
    }

    suspend fun setDnsSettings(mode: DnsMode, primary: String, secondary: String, timeoutMs: Int) {
        context.adShieldDataStore.edit {
            it[Keys.DNS_MODE] = mode.name
            it[Keys.CUSTOM_PRIMARY_DNS] = primary.trim()
            it[Keys.CUSTOM_SECONDARY_DNS] = secondary.trim()
            it[Keys.DNS_TIMEOUT_MS] = timeoutMs.coerceIn(1000, 10000)
        }
    }

    suspend fun setAutoUpdateBlocklist(enabled: Boolean) {
        context.adShieldDataStore.edit { it[Keys.AUTO_UPDATE_BLOCKLIST] = enabled }
    }

    suspend fun setAppRoutingMode(mode: AppRoutingMode) {
        context.adShieldDataStore.edit { it[Keys.APP_ROUTING_MODE] = mode.name }
    }

    suspend fun setExcludedPackages(packages: Set<String>) {
        context.adShieldDataStore.edit { it[Keys.EXCLUDED_PACKAGES] = packages }
    }

    suspend fun setIncludedPackages(packages: Set<String>) {
        context.adShieldDataStore.edit { it[Keys.INCLUDED_PACKAGES] = packages }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.adShieldDataStore.edit { it[Keys.LANGUAGE] = language.name }
    }

    suspend fun setTheme(themeId: String) {
        context.adShieldDataStore.edit { it[Keys.THEME] = themeId }
    }

    suspend fun setCategoryEnabled(
        ads: Boolean? = null,
        tracking: Boolean? = null,
        analytics: Boolean? = null,
        malware: Boolean? = null
    ) {
        context.adShieldDataStore.edit { prefs ->
            ads?.let { prefs[Keys.CAT_ADS] = it }
            tracking?.let { prefs[Keys.CAT_TRACKING] = it }
            analytics?.let { prefs[Keys.CAT_ANALYTICS] = it }
            malware?.let { prefs[Keys.CAT_MALWARE] = it }
        }
    }
}
