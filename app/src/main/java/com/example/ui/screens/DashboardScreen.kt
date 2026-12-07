package com.example.ui.screens

import androidx.compose.foundation.background
import com.example.plan.PlanUiState
import com.example.ui.components.PlanStatusCard
import com.example.ui.components.entrance
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.auth.Account
import com.example.data.db.TotalsSummary
import com.example.data.model.AppLanguage
import com.example.data.model.AppRoutingMode
import com.example.data.model.PrivateDnsStatus
import com.example.data.model.ProtectionStatus
import com.example.data.prefs.SettingsSnapshot
import com.example.ui.components.AccountAvatar
import com.example.ui.components.AlertBannerCard
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientButton
import com.example.ui.components.LanguagePickerDialog
import com.example.ui.components.MetricStatCard
import com.example.ui.components.ShieldHeroEmblem
import com.example.ui.components.StatusBadge
import com.example.ui.strings.UiStrings
import com.example.ui.theme.AccentGold
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralBlocked
import com.example.ui.theme.CyanInfo
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyCardBorder
import com.example.ui.theme.NavySurfaceVariant
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.vpn.AdShieldVpnService
import com.example.vpn.VpnRuntimeState

@Composable
fun DashboardScreen(
    vpnState: VpnRuntimeState,
    totals: TotalsSummary,
    settings: SettingsSnapshot,
    installedAppsCount: Int,
    loadedRulesCount: Int,
    uptimeSeconds: Long,
    strings: UiStrings,
    account: Account?,
    plan: PlanUiState,
    appConfig: com.example.plan.AppConfig,
    onOpenUpgrade: () -> Unit,
    onStartProtection: () -> Unit,
    onStopProtection: () -> Unit,
    onOpenAccount: () -> Unit,
    onSetLanguage: (AppLanguage) -> Unit,
    onOpenLogs: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenApps: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenBlocklist: () -> Unit,
    onOpenWhitelist: () -> Unit,
    onOpenDns: () -> Unit
) {
    var showLanguageDialog by remember { mutableStateOf(false) }
    val isProtectionActive = vpnState.status == ProtectionStatus.ON ||
        vpnState.status == ProtectionStatus.CONNECTING ||
        vpnState.status == ProtectionStatus.CONNECTION_ERROR

    val protectedAppsCount = when (settings.appRoutingMode) {
        AppRoutingMode.EXCLUDE_SELECTED -> (installedAppsCount - settings.excludedPackages.size).coerceAtLeast(0)
        AppRoutingMode.INCLUDE_SELECTED -> settings.includedPackages.size
    }

    if (showLanguageDialog) {
        LanguagePickerDialog(
            current = settings.language,
            strings = strings,
            onSelect = onSetLanguage,
            onDismiss = { showLanguageDialog = false }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ---- Header: avatar + greeting + language switch
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onOpenAccount)
                    .testTag("header_account"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AccountAvatar(account = account, size = 48.dp)
                Column {
                    Text(
                        text = strings.t("Welcome back, {0}", account?.name?.substringBefore(' ') ?: strings.t("Guest")),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1
                    )
                    Text(
                        text = strings.t("Next-Gen Ad & Tracker Shield"),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(NavySurfaceVariant.copy(alpha = 0.8f))
                    .border(1.dp, NavyCardBorder, RoundedCornerShape(50))
                    .clickable { showLanguageDialog = true }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("language_toggle_chip"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(settings.language.flag, fontSize = 16.sp)
                Text(
                    text = settings.language.code.uppercase(),
                    fontFamily = JetBrainsMono,
                    fontWeight = FontWeight.Bold,
                    color = EmeraldBright,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }

        // ---- Owner announcement / maintenance
        if (appConfig.maintenance.isNotBlank()) {
            AlertBannerCard(title = "Pemeliharaan", body = appConfig.maintenance, isError = true)
        }
        if (appConfig.announcement.isNotBlank()) {
            AlertBannerCard(title = "Pengumuman", body = appConfig.announcement, isError = false)
        }

        // ---- Plan (FREE / PRO) status
        PlanStatusCard(
            plan = plan,
            protectionOn = vpnState.status == ProtectionStatus.ON,
            strings = strings,
            modifier = Modifier.testTag("plan_status_card").entrance(1),
            onClick = onOpenUpgrade
        )

        // ---- Hero card
        val heroAccent = when (vpnState.status) {
            ProtectionStatus.ON -> EmeraldPrimary
            ProtectionStatus.CONNECTING, ProtectionStatus.UPDATING_BLOCKLIST -> CyanInfo
            ProtectionStatus.CONNECTION_ERROR, ProtectionStatus.PERMISSION_REQUIRED -> CoralBlocked
            ProtectionStatus.OFF -> AccentGold
        }
        GlassCard(
            modifier = Modifier.fillMaxWidth().entrance(2),
            cornerRadius = 32.dp,
            accent = heroAccent,
            contentPadding = 20.dp
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatusBadge(
                    status = vpnState.status,
                    label = strings.statusText(vpnState.status),
                    modifier = Modifier.testTag("protection_status_badge")
                )

                ShieldHeroEmblem(status = vpnState.status)

                if (vpnState.status == ProtectionStatus.ON) {
                    Text(
                        text = strings.t("Ads & trackers are neutralized in real time"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "${strings.activeUptime}: ${formatDuration(uptimeSeconds)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = JetBrainsMono,
                        color = EmeraldBright
                    )
                } else {
                    Text(
                        text = strings.t("Your device is exposed. Activate the shield."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.size(4.dp))

                GradientButton(
                    text = if (isProtectionActive) strings.stopProtection else strings.startProtection,
                    onClick = { if (isProtectionActive) onStopProtection() else onStartProtection() },
                    icon = if (isProtectionActive) Icons.Default.Stop else Icons.Default.PlayArrow,
                    colors = if (isProtectionActive) {
                        listOf(CoralBlocked, Color(0xFFFB7185))
                    } else {
                        listOf(EmeraldPrimary, AccentGold)
                    },
                    contentColor = if (isProtectionActive) TextPrimary else com.example.ui.theme.NavyDeep,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("start_stop_protection_button")
                )
            }
        }

        // ---- Banners
        if (vpnState.privateDnsStatus == PrivateDnsStatus.STRICT ||
            vpnState.privateDnsStatus == PrivateDnsStatus.OPPORTUNISTIC
        ) {
            AlertBannerCard(
                title = strings.privateDnsWarningTitle,
                body = "${strings.privateDnsWarningBody}\n(${vpnState.privateDnsStatus.name}${vpnState.privateDnsHost?.let { ": $it" } ?: ""})",
                isError = vpnState.privateDnsStatus == PrivateDnsStatus.STRICT
            )
        }

        if (vpnState.revokedBySystemOrUser) {
            AlertBannerCard(
                title = strings.statusOff,
                body = strings.revokedNotice,
                isError = false
            )
        }

        if (vpnState.status == ProtectionStatus.CONNECTION_ERROR && !vpnState.lastError.isNullOrBlank()) {
            AlertBannerCard(
                title = strings.statusError,
                body = vpnState.lastError,
                isError = true
            )
        }

        if (settings.appRoutingMode == AppRoutingMode.INCLUDE_SELECTED && settings.includedPackages.isEmpty()) {
            AlertBannerCard(
                title = strings.appManagementTitle,
                body = strings.t("Mode B is active with 0 apps selected. Choose at least 1 app in the Apps tab."),
                isError = false
            )
        }

        // ---- Power features
        com.example.ui.components.SectionLabel(strings.t("Power Features"))
        val features = listOf(
            Triple(strings.navApps, Icons.Default.Apps, EmeraldBright) to onOpenApps,
            Triple(strings.navStats, Icons.Default.QueryStats, CyanInfo) to onOpenStats,
            Triple(strings.blocklistManager, Icons.Default.Block, CoralBlocked) to onOpenBlocklist,
            Triple(strings.whitelistManager, Icons.Default.CheckCircle, AccentGold) to onOpenWhitelist,
            Triple(strings.dnsSettings, Icons.Default.Dns, AmberWarning) to onOpenDns,
            Triple(strings.diagnosticTitle, Icons.Default.BugReport, EmeraldPrimary) to onOpenDiagnostics
        )
        features.chunked(2).forEachIndexed { rowIndex, pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                pair.forEachIndexed { colIndex, (info, action) ->
                    com.example.ui.components.FeatureTile(
                        title = info.first,
                        icon = info.second,
                        tint = info.third,
                        onClick = action,
                        testTag = "feature_tile_${rowIndex * 2 + colIndex}",
                        modifier = Modifier.weight(1f).entrance(3 + rowIndex * 2 + colIndex)
                    )
                }
            }
        }

        // ---- Metrics grid
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MetricStatCard(
                title = strings.requestsChecked,
                value = totals.totalRequests.toString(),
                icon = Icons.Default.QueryStats,
                accentColor = CyanInfo,
                modifier = Modifier.weight(1f)
            )
            MetricStatCard(
                title = strings.adsBlocked,
                value = totals.blockedAds.toString(),
                icon = Icons.Default.Block,
                accentColor = CoralBlocked,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MetricStatCard(
                title = strings.trackersBlocked,
                value = totals.blockedTrackers.toString(),
                icon = Icons.Default.VisibilityOff,
                accentColor = AmberWarning,
                modifier = Modifier.weight(1f)
            )
            MetricStatCard(
                title = strings.protectedApps,
                value = protectedAppsCount.toString(),
                icon = Icons.Default.Apps,
                accentColor = EmeraldBright,
                modifier = Modifier.weight(1f)
            )
        }

        // ---- Telemetry
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 24.dp,
            contentPadding = 18.dp
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Dns,
                        contentDescription = null,
                        tint = EmeraldPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${strings.dnsStatus} & ${strings.vpnStatus}",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }
                HorizontalDivider(color = NavyCardBorder)

                TelemetryRow(
                    label = strings.dnsStatus,
                    value = vpnState.activeUpstreamDns.joinToString(", ").ifEmpty { strings.t("Automatic") } +
                        if (vpnState.lastDnsLatencyMs > 0) " (${vpnState.lastDnsLatencyMs} ms)" else ""
                )
                TelemetryRow(
                    label = "TUN IPv4",
                    value = "${AdShieldVpnService.VPN_IPV4_ADDRESS} -> DNS ${AdShieldVpnService.VPN_IPV4_DNS}"
                )
                TelemetryRow(
                    label = strings.t("IPv6 Status"),
                    value = if (settings.blockIpv6) {
                        strings.t("Explicitly blocked (anti-leak)")
                    } else {
                        strings.t("Not blocked")
                    }
                )
                TelemetryRow(
                    label = strings.t("Active Blocklist Rules"),
                    value = "$loadedRulesCount"
                )
                TelemetryRow(
                    label = strings.t("DNS Cache Hits"),
                    value = "${vpnState.dnsCacheHits}"
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onOpenLogs,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(strings.logsTitle, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onOpenDiagnostics,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(strings.diagnosticTitle, maxLines = 1)
                    }
                }
            }
        }

        // ---- Honest limitation notice
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 20.dp,
            accent = CyanInfo,
            contentPadding = 14.dp
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = CyanInfo,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = strings.honestDisclaimer,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        }
        Spacer(modifier = Modifier.size(8.dp))
    }
}

@Composable
private fun TelemetryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = TextPrimary
        )
    }
}

private fun formatDuration(totalSeconds: Long): String {
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return "%02d:%02d:%02d".format(h, m, s)
}
