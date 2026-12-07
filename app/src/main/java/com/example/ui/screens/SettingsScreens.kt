package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.auth.Account
import com.example.data.db.BlocklistSourceEntity
import com.example.data.db.CustomRuleEntity
import com.example.data.model.AppLanguage
import com.example.data.model.BlockResponseMode
import com.example.data.model.DnsMode
import com.example.data.prefs.SettingsSnapshot
import com.example.ui.components.AccountAvatar
import com.example.ui.components.GlassCard
import com.example.ui.components.hasPro
import com.example.ui.components.entrance
import com.example.ui.components.LanguagePickerDialog
import com.example.ui.components.SectionLabel
import com.example.ui.components.ThemeSwatchRow
import com.example.ui.strings.UiStrings
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralBlocked
import com.example.ui.theme.CyanInfo
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyCardBorder
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavySurface
import com.example.ui.theme.NavySurfaceVariant
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsHomeScreen(
    settings: SettingsSnapshot,
    loadedRulesCount: Int,
    strings: UiStrings,
    account: Account?,
    plan: com.example.plan.PlanUiState,
    isOwner: Boolean,
    onOpenUpgrade: () -> Unit,
    onOpenPro: () -> Unit,
    onOpenOwner: () -> Unit,
    onOpenAccount: () -> Unit,
    onSetLanguage: (AppLanguage) -> Unit,
    onSetTheme: (String) -> Unit,
    onNavigateBlocklist: () -> Unit,
    onNavigateWhitelist: () -> Unit,
    onNavigateDns: () -> Unit,
    onNavigateLogs: () -> Unit,
    onNavigateDiagnostic: () -> Unit,
    onNavigateAbout: () -> Unit
) {
    var showLanguageDialog by remember { mutableStateOf(false) }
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
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = strings.settingsTitle,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )

        // ---- plan (FREE / PRO), PRO features, owner
        GlassCard(
            modifier = Modifier.fillMaxWidth().entrance(0),
            cornerRadius = 26.dp,
            contentPadding = 16.dp
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Paket langganan", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    plan.role?.let { com.example.ui.components.StatusChip(it, com.example.ui.theme.AccentGold) }
                    com.example.ui.components.PlanBadge(if (plan.hasPro()) com.example.plan.PlanType.PRO else com.example.plan.PlanType.FREE)
                }
            }
            if (plan.plan == com.example.plan.PlanType.PRO) {
                Text("Berakhir: ${com.example.ui.components.formatDateTime(plan.proUntilMs)}", color = TextSecondary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.OutlinedButton(onClick = onOpenUpgrade) { Text(if (plan.plan == com.example.plan.PlanType.PRO) "Perpanjang" else "Upgrade ke PRO") }
                androidx.compose.material3.OutlinedButton(onClick = onOpenPro) { Text("Fitur PRO") }
            }
            if (isOwner) {
                androidx.compose.material3.OutlinedButton(onClick = onOpenOwner) { Text(if (plan.role == "OWNER") "Owner Panel" else "Panel Staf") }
            }
        }

        // ---- profile
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("nav_account"),
            cornerRadius = 26.dp,
            onClick = onOpenAccount,
            contentPadding = 16.dp
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AccountAvatar(account = account, size = 56.dp)
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = account?.name ?: strings.t("Guest"),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1
                    )
                    Text(
                        text = account?.email ?: strings.t("Sign in to personalize your experience"),
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        maxLines = 2
                    )
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = TextSecondary)
            }
        }

        // ---- appearance
        SectionLabel(strings.t("Appearance"))
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 24.dp,
            contentPadding = 16.dp
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { showLanguageDialog = true }
                        .testTag("nav_language"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Language, contentDescription = null, tint = EmeraldPrimary, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(strings.languageLabel, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            "${settings.language.flag}  ${settings.language.nativeName}",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = TextSecondary)
                }
                HorizontalDivider(color = NavyCardBorder)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Palette, contentDescription = null, tint = EmeraldPrimary, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(14.dp))
                    Column {
                        Text(strings.t("Color theme"), style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(
                            strings.t("Changes are applied instantly"),
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                }
                ThemeSwatchRow(selectedId = settings.themeId, onSelect = onSetTheme)
            }
        }

        // ---- protection tools
        SectionLabel(strings.t("Protection"))
        SettingsNavRow(
            title = strings.blocklistManager,
            subtitle = strings.t("{0} active domains · Categories & updates", loadedRulesCount),
            icon = Icons.Default.FilterList,
            onClick = onNavigateBlocklist,
            testTag = "nav_blocklist"
        )
        SettingsNavRow(
            title = strings.whitelistManager,
            subtitle = strings.t("Allowed domains (always override blocklists)"),
            icon = Icons.Default.CheckCircle,
            onClick = onNavigateWhitelist,
            testTag = "nav_whitelist"
        )
        SettingsNavRow(
            title = strings.dnsSettings,
            subtitle = "${settings.dnsMode.name} · ${settings.blockResponseMode.name} · CNAME/IP/SNI/QUIC",
            icon = Icons.Default.Dns,
            onClick = onNavigateDns,
            testTag = "nav_dns_settings"
        )

        SectionLabel(strings.t("Tools"))
        SettingsNavRow(
            title = strings.logsTitle,
            subtitle = strings.t("Real-time query feed & quick allow"),
            icon = Icons.Default.ListAlt,
            onClick = onNavigateLogs,
            testTag = "nav_logs"
        )
        SettingsNavRow(
            title = strings.diagnosticTitle,
            subtitle = strings.t("Test VPN, DNS, hardcoded DNS, Private DNS, IPv6"),
            icon = Icons.Default.BugReport,
            onClick = onNavigateDiagnostic,
            testTag = "nav_diagnostic"
        )
        SettingsNavRow(
            title = strings.aboutTitle,
            subtitle = strings.t("Privacy, honest limits, licenses & feature status"),
            icon = Icons.Default.Info,
            onClick = onNavigateAbout,
            testTag = "nav_about"
        )
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun SettingsNavRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    testTag: String
) {
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        cornerRadius = 20.dp,
        onClick = onClick,
        contentPadding = 14.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(EmeraldContainer.copy(alpha = 0.8f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = EmeraldBright, modifier = Modifier.size(22.dp))
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(subtitle, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = TextSecondary)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubScreenScaffoldHeader(
    title: String,
    onBack: () -> Unit
) {
    TopAppBar(
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        navigationIcon = {
            IconButton(onClick = onBack, modifier = Modifier.testTag("back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = androidx.compose.ui.graphics.Color.Transparent,
            titleContentColor = TextPrimary,
            navigationIconContentColor = TextPrimary
        )
    )
}

@Composable
fun BlocklistManagerScreen(
    sources: List<BlocklistSourceEntity>,
    customRules: List<CustomRuleEntity>,
    settings: SettingsSnapshot,
    isUpdating: Boolean,
    updateMessage: String?,
    loadedRulesCount: Int,
    strings: UiStrings,
    onBack: () -> Unit,
    onToggleSource: (String, Boolean) -> Unit,
    onToggleCategory: (Boolean?, Boolean?, Boolean?, Boolean?) -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onUpdateNow: () -> Unit,
    onAddCustomDomain: (String, (Boolean, String) -> Unit) -> Unit,
    onImportText: (String, (Int) -> Unit) -> Unit,
    onDeleteCustomRule: (Long) -> Unit,
    onClearCustomRules: () -> Unit
) {
    var newDomain by remember { mutableStateOf("") }
    var importText by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<String?>(null) }
    val dateFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }

    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenScaffoldHeader(title = strings.blocklistManager, onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = NavySurface),
                    border = BorderStroke(1.dp, NavyCardBorder)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = strings.t("Total Active Domains: {0}", loadedRulesCount),
                            style = MaterialTheme.typography.titleMedium,
                            fontFamily = JetBrainsMono,
                            color = EmeraldBright
                        )
                        Button(
                            onClick = onUpdateNow,
                            enabled = !isUpdating,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary, contentColor = NavyDeep)
                        ) {
                            if (isUpdating) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = NavyDeep)
                            } else {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (isUpdating) strings.updating else strings.updateNow)
                        }
                        if (!updateMessage.isNullOrBlank()) {
                            Text(updateMessage, style = MaterialTheme.typography.labelMedium, color = CyanInfo)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(strings.autoUpdateLabel, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, modifier = Modifier.weight(1f))
                            Switch(checked = settings.autoUpdateBlocklist, onCheckedChange = onToggleAutoUpdate)
                        }
                    }
                }
            }

            // Category Toggles
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = NavySurface),
                    border = BorderStroke(1.dp, NavyCardBorder)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = strings.t("Blocking Categories"),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        CategoryToggleRow("Advertisement", settings.categoryAdsEnabled) { onToggleCategory(it, null, null, null) }
                        CategoryToggleRow("Tracking", settings.categoryTrackingEnabled) { onToggleCategory(null, it, null, null) }
                        CategoryToggleRow("Analytics", settings.categoryAnalyticsEnabled) { onToggleCategory(null, null, it, null) }
                        CategoryToggleRow("Malware", settings.categoryMalwareEnabled) { onToggleCategory(null, null, null, it) }
                    }
                }
            }

            // Blocklist Sources
            items(sources, key = { it.id }) { src ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = NavySurface),
                    border = BorderStroke(1.dp, NavyCardBorder)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(src.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text(
                                    text = "${src.category.name} · ${src.domainCount} domains",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldBright
                                )
                            }
                            Switch(checked = src.enabled, onCheckedChange = { onToggleSource(src.id, it) })
                        }
                        Text(
                            text = "${src.license} · ${src.attribution}",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                        if (src.lastUpdatedEpochMs > 0L) {
                            Text(
                                text = "Updated: ${dateFmt.format(Date(src.lastUpdatedEpochMs))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                        if (!src.lastError.isNullOrBlank()) {
                            Text(
                                text = "Error: ${src.lastError}",
                                style = MaterialTheme.typography.labelSmall,
                                color = CoralBlocked
                            )
                        }
                    }
                }
            }

            // Custom Blocklist Add & Import
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = NavySurface),
                    border = BorderStroke(1.dp, NavyCardBorder)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = strings.t("Custom Blocklist & Import"),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = newDomain,
                                onValueChange = { newDomain = it },
                                placeholder = { Text(strings.addDomainPlaceholder) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    onAddCustomDomain(newDomain) { ok, msg ->
                                        feedback = if (ok) "Added $msg" else msg
                                        if (ok) newDomain = ""
                                    }
                                }
                            ) {
                                Icon(Icons.Default.Add, contentDescription = strings.add)
                            }
                        }
                        OutlinedTextField(
                            value = importText,
                            onValueChange = { importText = it },
                            label = { Text(strings.t("Import list (hosts / ||domain^ / domain)")) },
                            minLines = 3,
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    onImportText(importText) { count ->
                                        feedback = "Imported $count valid domain(s)"
                                        if (count > 0) importText = ""
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(strings.t("Import"))
                            }
                            if (customRules.isNotEmpty()) {
                                OutlinedButton(onClick = onClearCustomRules) {
                                    Text(strings.t("Clear"))
                                }
                            }
                        }
                        feedback?.let {
                            Text(it, style = MaterialTheme.typography.labelMedium, color = CyanInfo)
                        }
                    }
                }
            }

            items(customRules, key = { it.id }) { rule ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = NavySurface),
                    border = BorderStroke(1.dp, NavyCardBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(rule.domain, style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                        IconButton(onClick = { onDeleteCustomRule(rule.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = CoralBlocked)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryToggleRow(title: String, checked: Boolean, onChanged: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
        Switch(checked = checked, onCheckedChange = onChanged)
    }
}

@Composable
fun WhitelistManagerScreen(
    rules: List<CustomRuleEntity>,
    language: AppLanguage,
    strings: UiStrings,
    onBack: () -> Unit,
    onAddDomain: (String, (Boolean, String) -> Unit) -> Unit,
    onDeleteRule: (Long) -> Unit
) {
    var newDomain by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<String?>(null) }

    val filtered = remember(rules, search) {
        rules.filter { search.isBlank() || it.domain.contains(search, ignoreCase = true) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenScaffoldHeader(title = strings.whitelistManager, onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = EmeraldContainer
            ) {
                Text(
                    text = strings.t("Whitelist always overrides all blocklists and filtering layers (DNS, CNAME, IP, SNI, QUIC, DoH)."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = EmeraldBright,
                    modifier = Modifier.padding(12.dp)
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = newDomain,
                    onValueChange = { newDomain = it },
                    placeholder = { Text(strings.addDomainPlaceholder) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("whitelist_add_input")
                )
                Button(
                    onClick = {
                        onAddDomain(newDomain) { ok, msg ->
                            feedback = if (ok) "Whitelisted: $msg" else msg
                            if (ok) newDomain = ""
                        }
                    },
                    modifier = Modifier.testTag("whitelist_add_button")
                ) {
                    Text(strings.add)
                }
            }
            feedback?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = CyanInfo)
            }

            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text(strings.t("Search whitelisted domain...")) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { it.id }) { rule ->
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = NavySurface),
                        border = BorderStroke(1.dp, NavyCardBorder)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(rule.domain, style = MaterialTheme.typography.labelSmall, color = EmeraldBright)
                            IconButton(onClick = { onDeleteRule(rule.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Remove", tint = CoralBlocked)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DnsSettingsScreen(
    settings: SettingsSnapshot,
    dnsTestResult: String?,
    strings: UiStrings,
    onBack: () -> Unit,
    onSave: (DnsMode, String, String, Int, BlockResponseMode, Boolean, Boolean, Boolean, Boolean, Boolean, Boolean, (String) -> Unit) -> Unit,
    onTestConnection: (DnsMode, String, String, Int) -> Unit
) {
    var dnsMode by remember(settings) { mutableStateOf(settings.dnsMode) }
    var primary by remember(settings) { mutableStateOf(settings.customPrimaryDns) }
    var secondary by remember(settings) { mutableStateOf(settings.customSecondaryDns) }
    var timeoutMs by remember(settings) { mutableFloatStateOf(settings.dnsTimeoutMs.toFloat()) }
    var responseMode by remember(settings) { mutableStateOf(settings.blockResponseMode) }
    var blockIpv6 by remember(settings) { mutableStateOf(settings.blockIpv6) }
    var blockDoH by remember(settings) { mutableStateOf(settings.blockDoHBypass) }
    var blockQuic by remember(settings) { mutableStateOf(settings.blockQuic) }
    var cnameUncloak by remember(settings) { mutableStateOf(settings.enableCnameUncloaking) }
    var dynamicIp by remember(settings) { mutableStateOf(settings.enableDynamicIpBlocking) }
    var sniCheck by remember(settings) { mutableStateOf(settings.enableSniInspection) }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        SubScreenScaffoldHeader(title = strings.dnsSettings, onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = NavySurface),
                border = BorderStroke(1.dp, NavyCardBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = strings.t("Upstream DNS Resolver (Port 53 UDP/TCP)"),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = dnsMode == DnsMode.AUTOMATIC,
                            onClick = { dnsMode = DnsMode.AUTOMATIC },
                            shape = SegmentedButtonDefaults.itemShape(0, 2)
                        ) { Text(strings.t("Automatic")) }
                        SegmentedButton(
                            selected = dnsMode == DnsMode.CUSTOM,
                            onClick = { dnsMode = DnsMode.CUSTOM },
                            shape = SegmentedButtonDefaults.itemShape(1, 2)
                        ) { Text(strings.t("Custom")) }
                    }
                    if (dnsMode == DnsMode.CUSTOM) {
                        OutlinedTextField(
                            value = primary,
                            onValueChange = { primary = it },
                            label = { Text("Primary DNS IPv4") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = secondary,
                            onValueChange = { secondary = it },
                            label = { Text("Secondary DNS IPv4") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Text(
                        text = "Timeout: ${timeoutMs.toInt()} ms",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = JetBrainsMono,
                        color = TextSecondary
                    )
                    Slider(
                        value = timeoutMs,
                        onValueChange = { timeoutMs = it },
                        valueRange = 1000f..10000f,
                        steps = 8
                    )
                    OutlinedButton(
                        onClick = { onTestConnection(dnsMode, primary, secondary, timeoutMs.toInt()) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(strings.testDnsConnection)
                    }
                    dnsTestResult?.let {
                        val color = if (it.startsWith("PASS")) EmeraldBright else if (it.startsWith("FAIL")) CoralBlocked else CyanInfo
                        Text(it, style = MaterialTheme.typography.labelSmall, color = color)
                    }
                }
            }

            // DoH / DoT Honest NOT IMPLEMENTED Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = AmberContainer),
                border = BorderStroke(1.dp, AmberWarning.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("DoH / DoT Upstream", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Surface(shape = RoundedCornerShape(6.dp), color = AmberWarning) {
                            Text(
                                text = strings.notImplementedBadge,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = NavyDeep,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = strings.t("Upstream DNS-over-HTTPS (DoH) and DNS-over-TLS (DoT) are NOT IMPLEMENTED. Upstream currently uses UDP/TCP port 53 with protect()."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                }
            }

            // Filtering Layers & Anti-Bypass
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = NavySurface),
                border = BorderStroke(1.dp, NavyCardBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = strings.t("Block Response & Protection Layers"),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = responseMode == BlockResponseMode.NXDOMAIN,
                            onClick = { responseMode = BlockResponseMode.NXDOMAIN },
                            shape = SegmentedButtonDefaults.itemShape(0, 2)
                        ) { Text("NXDOMAIN") }
                        SegmentedButton(
                            selected = responseMode == BlockResponseMode.ZERO_IP,
                            onClick = { responseMode = BlockResponseMode.ZERO_IP },
                            shape = SegmentedButtonDefaults.itemShape(1, 2)
                        ) { Text("0.0.0.0 / ::") }
                    }
                    HorizontalDivider(color = NavyCardBorder)
                    CategoryToggleRow(strings.t("CNAME Uncloaking"), cnameUncloak) { cnameUncloak = it }
                    CategoryToggleRow(strings.t("Dynamic IP Blocking (TTL)"), dynamicIp) { dynamicIp = it }
                    CategoryToggleRow(strings.t("TLS SNI Check (no decryption)"), sniCheck) { sniCheck = it }
                    CategoryToggleRow(strings.t("Block QUIC UDP/443 to blocked targets"), blockQuic) { blockQuic = it }
                    CategoryToggleRow(strings.t("Block Public DoH/DoT Bypass Endpoints"), blockDoH) { blockDoH = it }
                    CategoryToggleRow(strings.t("Explicit IPv6 Blocking (anti-leak)"), blockIpv6) { blockIpv6 = it }
                }
            }

            statusMsg?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = CyanInfo) }

            Button(
                onClick = {
                    var hadErr = false
                    onSave(
                        dnsMode, primary, secondary, timeoutMs.toInt(),
                        responseMode, blockIpv6, blockDoH, blockQuic,
                        cnameUncloak, dynamicIp, sniCheck
                    ) { err ->
                        hadErr = true
                        statusMsg = err
                    }
                    if (!hadErr) {
                        statusMsg = strings.t("DNS settings saved.")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary, contentColor = NavyDeep)
            ) {
                Text(strings.t("Save Settings"))
            }
        }
    }
}
