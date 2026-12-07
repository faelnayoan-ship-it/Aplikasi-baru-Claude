package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.blocklist.BlocklistRepository
import com.example.data.model.AppLanguage
import com.example.diagnostics.CheckOutcome
import com.example.diagnostics.DiagnosticCheckItem
import com.example.ui.strings.UiStrings
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralBlocked
import com.example.ui.theme.CyanInfo
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyCardBorder
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavySurface
import com.example.ui.theme.NavySurfaceVariant
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun DiagnosticScreen(
    checks: List<DiagnosticCheckItem>,
    isRunning: Boolean,
    language: AppLanguage,
    strings: UiStrings,
    onBack: () -> Unit,
    onRunDiagnostics: () -> Unit
) {

    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenScaffoldHeader(title = strings.diagnosticTitle, onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = onRunDiagnostics,
                enabled = !isRunning,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("run_diagnostics_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary, contentColor = NavyDeep)
            ) {
                if (isRunning) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = NavyDeep)
                } else {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(strings.runDiagnostics, fontWeight = FontWeight.Bold)
            }

            checks.forEach { item ->
                val (badgeText, badgeColor) = when (item.outcome) {
                    CheckOutcome.NOT_RUN -> "NOT RUN" to TextSecondary
                    CheckOutcome.PASS -> "PASS" to EmeraldBright
                    CheckOutcome.WARN -> "WARN" to AmberWarning
                    CheckOutcome.FAIL -> "FAIL" to CoralBlocked
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = NavySurface),
                    border = BorderStroke(1.dp, NavyCardBorder)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = strings.t(item.titleEn),
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = NavySurfaceVariant,
                                border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.55f))
                            ) {
                                Text(
                                    text = badgeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = badgeColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Text(
                            text = item.detail,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            // Real Device Manual Testing Guide & Leaked Ad Report Template
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = NavySurface),
                border = BorderStroke(1.dp, NavyCardBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = strings.t("Real Android Device Testing Guide"),
                        style = MaterialTheme.typography.titleMedium,
                        color = CyanInfo
                    )
                    HorizontalDivider(color = NavyCardBorder)
                    Text(
                        text = strings.t("1. Disable Android Private DNS first.\n2. Tap START PROTECTION and grant VPN permission.\n3. Browser Test: open an ad-supported news site (third-party ad slots should fail while page content loads).\n4. Ad-Supported Game: play a round; AdMob/UnityAds/AppLovin banners/interstitials should fail to load.\n5. News & Streaming Apps: verify articles and downloads continue normally.\n6. Network Switch Test: toggle Wi-Fi to Mobile Data and confirm automatic recovery."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    HorizontalDivider(color = NavyCardBorder)
                    Text(
                        text = strings.t("Leaked Ad Report Format"),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "App: <name & package>\nScreen/Action: <where ad appeared>\nObserved Domain(s) in Protection Logs: <domain>\nPrivate DNS Status: <OFF/ON>\nNetwork: <Wi-Fi/Cellular>",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = JetBrainsMono,
                        color = EmeraldBright
                    )
                }
            }
        }
    }
}

@Composable
fun AboutScreen(
    language: AppLanguage,
    strings: UiStrings,
    onBack: () -> Unit
) {

    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenScaffoldHeader(title = strings.aboutTitle, onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            InfoSectionCard(
                title = "ADSHIELD (FREE & PRO)",
                body = strings.t("ADSHIELD is a VpnService-based system-wide ad and tracker blocker. All DNS filtering runs on your device. An account (Firebase) is used only for your FREE/PRO plan: email, name, plan and quota times are stored on the server. Your browsing history and domains never leave the device. There are no in-app ads.")
            )

            InfoSectionCard(
                title = strings.t("Privacy & Security"),
                body = strings.t("• No TLS/HTTPS interception and no Root CA installation.\n• Never reads message bodies, passwords, or encrypted app payloads.\n• Inspects only local DNS, CNAME, destination IP, and TLS ClientHello SNI.")
            )

            InfoSectionCard(
                title = strings.t("Honest Limitations"),
                body = strings.t("• First-party ads (served from the same domain as primary content, e.g. YouTube video ads) cannot be blocked without HTTPS interception.\n• DNS filtering does not guarantee 100% of all ads are blocked.\n• Some apps may break if required endpoints are blocked; use 'Allow this domain' in Protection Logs to whitelist quickly.")
            )

            InfoSectionCard(
                title = strings.t("NOT IMPLEMENTED Features"),
                body = strings.t("• Upstream DNS-over-HTTPS (DoH) & DNS-over-TLS (DoT): NOT IMPLEMENTED (upstream currently uses UDP/TCP port 53).\n• Full IPv6 upstream forwarding: NOT IMPLEMENTED — instead, IPv6 is explicitly blocked by default to prevent leaks and force IPv4 filtering.")
            )

            InfoSectionCard(
                title = strings.t("Min SDK Rationale (API 24)"),
                body = "minSdk = 24 (Android 7.0) dipilih karena kompatibel dengan Room 2.7, WorkManager 2.10, DataStore 1.1, Jetpack Compose, serta VpnService addDisallowedApplication/addAllowedApplication (API 21+). Fitur sistem yang lebih baru seperti Private DNS detection (API 28+), ConnectivityManager.getConnectionOwnerUid (API 29+), dan <queries> package visibility (API 30+) dijaga dengan pemeriksaan Build.VERSION.SDK_INT."
            )

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = NavySurface),
                border = BorderStroke(1.dp, NavyCardBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = strings.t("Blocklist Licenses & Attributions"),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    HorizontalDivider(color = NavyCardBorder)
                    BlocklistRepository.defaultSources().forEach { src ->
                        Text(
                            text = "${src.name}\n${src.license} — ${src.attribution}",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoSectionCard(title: String, body: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = NavySurface),
        border = BorderStroke(1.dp, NavyCardBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = EmeraldBright)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        }
    }
}
