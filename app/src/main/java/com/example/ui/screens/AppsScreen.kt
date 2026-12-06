package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.apps.InstalledAppInfo
import com.example.data.model.AppFilterTab
import com.example.data.model.AppLanguage
import com.example.data.model.AppRoutingMode
import com.example.data.model.AppScanLabel
import com.example.data.prefs.SettingsSnapshot
import com.example.ui.components.AppDrawableIcon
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
fun AppsScreen(
    apps: List<InstalledAppInfo>,
    isScanning: Boolean,
    settings: SettingsSnapshot,
    strings: UiStrings,
    onScanAgain: () -> Unit,
    onSetRoutingMode: (AppRoutingMode) -> Unit,
    onToggleAppSelected: (String, Boolean) -> Unit,
    onSelectAll: () -> Unit,
    onDeselectAll: () -> Unit
) {
    var selectedSubTab by remember { mutableIntStateOf(0) } // 0 = Scanner, 1 = App Management
    var searchQuery by remember { mutableStateOf("") }
    var filterTab by remember { mutableStateOf(AppFilterTab.ALL) }

    val filteredApps = remember(apps, searchQuery, filterTab, settings) {
        apps.filter { app ->
            val matchesQuery = searchQuery.isBlank() ||
                app.appName.contains(searchQuery, ignoreCase = true) ||
                app.packageName.contains(searchQuery, ignoreCase = true)

            val isProtected = when (settings.appRoutingMode) {
                AppRoutingMode.EXCLUDE_SELECTED -> app.packageName !in settings.excludedPackages
                AppRoutingMode.INCLUDE_SELECTED -> app.packageName in settings.includedPackages
            }

            val matchesFilter = when (filterTab) {
                AppFilterTab.ALL -> true
                AppFilterTab.POSSIBLE_AD_SUPPORTED ->
                    app.scanLabel == AppScanLabel.POSSIBLE_AD_DOMAINS ||
                        app.scanLabel == AppScanLabel.POSSIBLE_TRACKERS
                AppFilterTab.SELECTED -> isProtected
                AppFilterTab.SYSTEM -> app.isSystemApp
            }
            matchesQuery && matchesFilter
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = selectedSubTab == 0,
                onClick = { selectedSubTab = 0 },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                modifier = Modifier.testTag("tab_app_scanner")
            ) {
                Text(strings.appScannerTitle, maxLines = 1)
            }
            SegmentedButton(
                selected = selectedSubTab == 1,
                onClick = { selectedSubTab = 1 },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                modifier = Modifier.testTag("tab_app_management")
            ) {
                Text(strings.appManagementTitle, maxLines = 1)
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text(strings.searchPlaceholder) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("apps_search_input")
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FilterChip(
                    selected = filterTab == AppFilterTab.ALL,
                    onClick = { filterTab = AppFilterTab.ALL },
                    label = { Text(strings.filterAllApps) }
                )
            }
            item {
                FilterChip(
                    selected = filterTab == AppFilterTab.POSSIBLE_AD_SUPPORTED,
                    onClick = { filterTab = AppFilterTab.POSSIBLE_AD_SUPPORTED },
                    label = { Text(strings.filterPossibleAds) }
                )
            }
            item {
                FilterChip(
                    selected = filterTab == AppFilterTab.SELECTED,
                    onClick = { filterTab = AppFilterTab.SELECTED },
                    label = { Text(strings.filterSelectedApps) }
                )
            }
            item {
                FilterChip(
                    selected = filterTab == AppFilterTab.SYSTEM,
                    onClick = { filterTab = AppFilterTab.SYSTEM },
                    label = { Text(strings.filterSystemApps) }
                )
            }
        }

        if (selectedSubTab == 0) {
            // App Scanner Header Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.t("Detected from observed domains only ({0} apps)", filteredApps.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = onScanAgain,
                    enabled = !isScanning,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldPrimary,
                        contentColor = NavyDeep
                    ),
                    modifier = Modifier.testTag("scan_again_button")
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = NavyDeep
                        )
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isScanning) strings.scanning else strings.scanAgain)
                }
            }
        } else {
            // App Management Mode A / Mode B Controls
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = NavySurface),
                border = BorderStroke(1.dp, NavyCardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = settings.appRoutingMode == AppRoutingMode.EXCLUDE_SELECTED,
                            onClick = { onSetRoutingMode(AppRoutingMode.EXCLUDE_SELECTED) },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                        ) {
                            Text("Mode A", maxLines = 1)
                        }
                        SegmentedButton(
                            selected = settings.appRoutingMode == AppRoutingMode.INCLUDE_SELECTED,
                            onClick = { onSetRoutingMode(AppRoutingMode.INCLUDE_SELECTED) },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                        ) {
                            Text("Mode B", maxLines = 1)
                        }
                    }
                    Text(
                        text = if (settings.appRoutingMode == AppRoutingMode.EXCLUDE_SELECTED) {
                            strings.routingModeA
                        } else {
                            strings.routingModeB
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldBright
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = CyanInfo,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = strings.routingScopeNotice,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onSelectAll,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(strings.selectAll)
                        }
                        OutlinedButton(
                            onClick = onDeselectAll,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(strings.deselectAll)
                        }
                    }
                }
            }
        }

        if (filteredApps.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isScanning) strings.scanning else strings.t("No matching apps found"),
                    color = TextSecondary
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(filteredApps, key = { it.packageName }) { app ->
                    if (selectedSubTab == 0) {
                        ScannerAppCard(
                            app = app,
                            labelText = strings.scanLabelText(app.scanLabel),
                            strings = strings
                        )
                    } else {
                        val isChecked = when (settings.appRoutingMode) {
                            AppRoutingMode.EXCLUDE_SELECTED -> app.packageName !in settings.excludedPackages
                            AppRoutingMode.INCLUDE_SELECTED -> app.packageName in settings.includedPackages
                        }
                        ManagementAppCard(
                            app = app,
                            checked = isChecked,
                            onToggle = { onToggleAppSelected(app.packageName, !isChecked) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScannerAppCard(
    app: InstalledAppInfo,
    labelText: String,
    strings: UiStrings
) {
    var expanded by remember { mutableStateOf(false) }
    val badgeColor = when (app.scanLabel) {
        AppScanLabel.POSSIBLE_AD_DOMAINS -> CoralBlocked
        AppScanLabel.POSSIBLE_TRACKERS -> AmberWarning
        AppScanLabel.NO_KNOWN_AD_DOMAINS_DETECTED -> EmeraldBright
        AppScanLabel.NOT_ENOUGH_DATA -> TextSecondary
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = NavySurface),
        border = BorderStroke(1.dp, NavyCardBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppDrawableIcon(drawable = app.icon, contentDescription = app.appName)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = app.appName,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = app.packageName,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = NavySurfaceVariant,
                    border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = labelText,
                        style = MaterialTheme.typography.labelMedium,
                        color = badgeColor,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Text(
                    text = strings.t("Req: {0} | Blocked: {1}", app.totalRequests, app.blockedRequests),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
            if (expanded) {
                val domains = (app.observedAdDomains + app.observedTrackerDomains).distinct()
                Text(
                    text = if (domains.isEmpty()) {
                        strings.t("No ad or tracker domains have been observed in this app's traffic yet.")
                    } else {
                        strings.t("Observed: {0}", domains.joinToString(", "))
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanInfo
                )
            }
        }
    }
}

@Composable
private fun ManagementAppCard(
    app: InstalledAppInfo,
    checked: Boolean,
    onToggle: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = NavySurface),
        border = BorderStroke(1.dp, if (checked) EmeraldPrimary.copy(alpha = 0.4f) else NavyCardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppDrawableIcon(drawable = app.icon, contentDescription = app.appName)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = app.appName,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Checkbox(
                checked = checked,
                onCheckedChange = { onToggle() }
            )
        }
    }
}
