package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.data.db.AppTrafficStatEntity
import com.example.data.db.DailyStatEntity
import com.example.data.db.DomainBlockCount
import com.example.data.db.ProtectionLogEntity
import com.example.data.db.TotalsSummary
import com.example.data.model.AppLanguage
import com.example.data.model.FilterAction
import com.example.data.model.FilterLayer
import com.example.ui.components.MetricStatCard
import com.example.ui.strings.UiStrings
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralBlocked
import com.example.ui.theme.CyanInfo
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyCardBorder
import com.example.ui.theme.NavySurface
import com.example.ui.theme.NavySurfaceVariant
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material.icons.filled.VisibilityOff
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StatsAndLogsScreen(
    initialSubTab: Int,
    totals: TotalsSummary,
    topBlocked: List<DomainBlockCount>,
    dailyStats: List<DailyStatEntity>,
    appStats: List<AppTrafficStatEntity>,
    logs: List<ProtectionLogEntity>,
    language: AppLanguage,
    strings: UiStrings,
    onAllowDomain: (String) -> Unit,
    onResetStats: () -> Unit
) {
    var selectedSubTab by remember(initialSubTab) { mutableIntStateOf(initialSubTab) }
    var showResetDialog by remember { mutableStateOf(false) }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text(strings.resetConfirmTitle) },
            text = { Text(strings.resetConfirmBody) },
            confirmButton = {
                Button(
                    onClick = {
                        onResetStats()
                        showResetDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CoralBlocked)
                ) {
                    Text(strings.confirm)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text(strings.cancel)
                }
            }
        )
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
                modifier = Modifier.testTag("tab_statistics")
            ) {
                Text(strings.statisticsTitle, maxLines = 1)
            }
            SegmentedButton(
                selected = selectedSubTab == 1,
                onClick = { selectedSubTab = 1 },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                modifier = Modifier.testTag("tab_protection_logs")
            ) {
                Text(strings.logsTitle, maxLines = 1)
            }
        }

        if (selectedSubTab == 0) {
            StatisticsContent(
                totals = totals,
                topBlocked = topBlocked,
                dailyStats = dailyStats,
                appStats = appStats,
                strings = strings,
                onRequestReset = { showResetDialog = true }
            )
        } else {
            ProtectionLogsContent(
                logs = logs,
                strings = strings,
                onAllowDomain = onAllowDomain
            )
        }
    }
}

@Composable
private fun StatisticsContent(
    totals: TotalsSummary,
    topBlocked: List<DomainBlockCount>,
    dailyStats: List<DailyStatEntity>,
    appStats: List<AppTrafficStatEntity>,
    strings: UiStrings,
    onRequestReset: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MetricStatCard(
                title = strings.totalRequests,
                value = totals.totalRequests.toString(),
                icon = Icons.Default.QueryStats,
                accentColor = CyanInfo,
                modifier = Modifier.weight(1f)
            )
            MetricStatCard(
                title = strings.blocked,
                value = totals.blockedRequests.toString(),
                icon = Icons.Default.Block,
                accentColor = CoralBlocked,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MetricStatCard(
                title = strings.allowed,
                value = totals.allowedRequests.toString(),
                icon = Icons.Default.CheckCircle,
                accentColor = EmeraldBright,
                modifier = Modifier.weight(1f)
            )
            MetricStatCard(
                title = "${strings.adsBlocked} / ${strings.trackersBlocked}",
                value = "${totals.blockedAds} / ${totals.blockedTrackers}",
                icon = Icons.Default.VisibilityOff,
                accentColor = AmberWarning,
                modifier = Modifier.weight(1f)
            )
        }

        // Top Blocked Domains
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = NavySurface),
            border = BorderStroke(1.dp, NavyCardBorder)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = strings.topBlockedDomains,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                HorizontalDivider(color = NavyCardBorder)
                if (topBlocked.isEmpty()) {
                    Text(
                        text = strings.t("No domains blocked yet."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                } else {
                    val maxCount = topBlocked.maxOf { it.count }.coerceAtLeast(1L)
                    topBlocked.forEach { item ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = item.domain,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = item.count.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CoralBlocked
                                )
                            }
                            LinearProgressIndicator(
                                progress = { (item.count.toFloat() / maxCount.toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp),
                                color = CoralBlocked,
                                trackColor = NavySurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Daily Stats
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = NavySurface),
            border = BorderStroke(1.dp, NavyCardBorder)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = strings.dailyStats,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                HorizontalDivider(color = NavyCardBorder)
                if (dailyStats.isEmpty()) {
                    Text(
                        text = strings.t("No daily statistics recorded yet."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                } else {
                    dailyStats.forEach { d ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(d.dateKey, style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                            Text(
                                text = "Total ${d.totalRequests} | Ads ${d.blockedAds} | Trk ${d.blockedTrackers}",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldBright
                            )
                        }
                    }
                }
            }
        }

        // Per-App Stats (attributed only)
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = NavySurface),
            border = BorderStroke(1.dp, NavyCardBorder)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = strings.perAppStats,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Text(
                    text = strings.perAppNote,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary
                )
                HorizontalDivider(color = NavyCardBorder)
                if (appStats.isEmpty()) {
                    Text(
                        text = strings.t("No verified per-app traffic recorded yet."),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                } else {
                    appStats.take(20).forEach { app ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.appName, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                                Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            }
                            Text(
                                text = "${app.blockedRequests}/${app.totalRequests}",
                                style = MaterialTheme.typography.labelSmall,
                                color = CoralBlocked
                            )
                        }
                    }
                }
            }
        }

        OutlinedButton(
            onClick = onRequestReset,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("reset_stats_button"),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, CoralBlocked.copy(alpha = 0.6f))
        ) {
            Icon(Icons.Default.DeleteForever, contentDescription = null, tint = CoralBlocked)
            Spacer(modifier = Modifier.width(8.dp))
            Text(strings.resetStatistics, color = CoralBlocked)
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun ProtectionLogsContent(
    logs: List<ProtectionLogEntity>,
    strings: UiStrings,
    onAllowDomain: (String) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var actionFilter by remember { mutableStateOf<FilterAction?>(null) }
    var layerFilter by remember { mutableStateOf<FilterLayer?>(null) }
    var whitelistedToastDomain by remember { mutableStateOf<String?>(null) }

    val timeFormatter = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    val filtered = remember(logs, search, actionFilter, layerFilter) {
        logs.filter { log ->
            val matchQuery = search.isBlank() ||
                log.domain.contains(search, ignoreCase = true) ||
                log.appName.contains(search, ignoreCase = true)
            val matchAction = actionFilter == null || log.action == actionFilter
            val matchLayer = layerFilter == null || log.layer == layerFilter
            matchQuery && matchAction && matchLayer
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text(strings.t("Search domain or app...")) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FilterChip(
                    selected = actionFilter == null,
                    onClick = { actionFilter = null },
                    label = { Text(strings.t("All")) }
                )
            }
            item {
                FilterChip(
                    selected = actionFilter == FilterAction.BLOCKED,
                    onClick = { actionFilter = FilterAction.BLOCKED },
                    label = { Text(strings.blocked) }
                )
            }
            item {
                FilterChip(
                    selected = actionFilter == FilterAction.ALLOWED,
                    onClick = { actionFilter = FilterAction.ALLOWED },
                    label = { Text(strings.allowed) }
                )
            }
            FilterLayer.entries.forEach { layer ->
                item {
                    FilterChip(
                        selected = layerFilter == layer,
                        onClick = { layerFilter = if (layerFilter == layer) null else layer },
                        label = { Text(layer.name) }
                    )
                }
            }
        }

        whitelistedToastDomain?.let { dom ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = EmeraldContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = strings.t("Added to Whitelist: {0}", dom),
                    style = MaterialTheme.typography.labelMedium,
                    color = EmeraldBright,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = strings.t("No filtering logs recorded yet."),
                    color = TextSecondary
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(filtered, key = { it.id }) { log ->
                    val isBlocked = log.action == FilterAction.BLOCKED
                    val accent = if (isBlocked) CoralBlocked else EmeraldBright
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = NavySurface),
                        border = BorderStroke(1.dp, NavyCardBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = log.domain,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontFamily = JetBrainsMono,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = NavySurfaceVariant,
                                    border = BorderStroke(1.dp, accent.copy(alpha = 0.5f))
                                ) {
                                    Text(
                                        text = "${log.action.name} · ${log.layer.name}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = accent,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${timeFormatter.format(Date(log.timestampMs))} · ${log.appName}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSecondary
                                )
                                Text(
                                    text = log.category.name + if (log.latencyMs > 0) " · ${log.latencyMs}ms" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                            if (log.responseDetail.isNotBlank()) {
                                Text(
                                    text = log.responseDetail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CyanInfo
                                )
                            }
                            if (isBlocked) {
                                OutlinedButton(
                                    onClick = {
                                        onAllowDomain(log.domain)
                                        whitelistedToastDomain = log.domain
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.align(Alignment.End)
                                ) {
                                    Text(
                                        text = strings.allowThisDomain,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = EmeraldBright
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
