package com.example.ui.screens

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.db.AppTrafficStatEntity
import com.example.data.db.CustomRuleEntity
import com.example.data.db.DailyStatEntity
import com.example.data.db.DomainBlockCount
import com.example.data.db.ProtectionLogEntity
import com.example.data.model.DnsMode
import com.example.data.model.FilterAction
import com.example.data.model.PrivateDnsStatus
import com.example.data.model.ProtectionStatus
import com.example.data.prefs.SettingsSnapshot
import com.example.plan.PlanType
import com.example.plan.PlanUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientButton
import com.example.ui.components.SectionLabel
import com.example.ui.components.hasPro
import com.example.ui.components.SelectChip
import com.example.ui.components.StatusChip
import com.example.ui.theme.AccentGold
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralBlocked
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.vpn.VpnRuntimeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ProFeatureInfo(val key: String, val title: String, val desc: String)

val PRO_FEATURES = listOf(
    ProFeatureInfo("monitor", "Live Network Monitor", "Domain yang diamati secara langsung: diblokir atau diizinkan, waktu, dan aplikasi sumber."),
    ProFeatureInfo("intel", "Advanced App Intelligence", "Analisis domain per aplikasi, indikasi iklan dan tracker, dengan tingkat keyakinan."),
    ProFeatureInfo("dns", "Smart DNS Optimizer", "Uji latency resolver dan rekomendasi berdasarkan hasil pengukuran nyata."),
    ProFeatureInfo("analytics", "Advanced Analytics", "Grafik harian, mingguan, bulanan, statistik per aplikasi, dan domain teratas."),
    ProFeatureInfo("profiles", "Smart Protection Profiles", "Gaming, Browsing, Social Media, dan Custom."),
    ProFeatureInfo("health", "Advanced Health Monitor", "Pemeriksaan VPN, DNS, blocklist, koneksi, Private DNS, dan IPv6."),
    ProFeatureInfo("learn", "Auto Learning", "Saran domain yang mungkin tracker. Tidak pernah memblokir otomatis.")
)

private fun clockTime(ms: Long) = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(ms))

@Composable
fun ProHubScreen(plan: PlanUiState, onBack: () -> Unit, onOpen: (String) -> Unit, onUpgrade: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        SubScreenScaffoldHeader(title = "Fitur PRO", onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val isPro = plan.hasPro()
            if (!isPro) {
                GlassCard(Modifier.fillMaxWidth(), cornerRadius = 22.dp, accent = AccentGold, contentPadding = 16.dp) {
                    Text("Fitur lanjutan khusus PRO. Perlindungan dasar tetap tersedia untuk semua pengguna.", color = TextPrimary)
                    GradientButton(text = "Upgrade ke PRO", onClick = onUpgrade, colors = listOf(EmeraldPrimary, AccentGold), contentColor = NavyDeep, modifier = Modifier.fillMaxWidth())
                }
            }
            PRO_FEATURES.forEach { f ->
                GlassCard(Modifier.fillMaxWidth(), cornerRadius = 20.dp, onClick = { onOpen(f.key) }, contentPadding = 14.dp) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(f.title, color = TextPrimary, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        StatusChip(if (isPro) "AKTIF" else "PRO", if (isPro) EmeraldBright else AccentGold)
                    }
                    Text(f.desc, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
fun ProFeatureHost(
    feature: String,
    plan: PlanUiState,
    logs: List<ProtectionLogEntity>,
    appStats: List<AppTrafficStatEntity>,
    dailyStats: List<DailyStatEntity>,
    topBlocked: List<DomainBlockCount>,
    settings: SettingsSnapshot,
    vpnState: VpnRuntimeState,
    loadedRules: Int,
    whitelist: List<CustomRuleEntity>,
    customBlocks: List<CustomRuleEntity>,
    onBack: () -> Unit,
    onUpgrade: () -> Unit,
    onApplyDns: (String, String) -> Unit,
    onDnsAuto: () -> Unit,
    onApplyProfile: (Boolean, Boolean, Boolean, Boolean) -> Unit,
    onOpenBlocklist: () -> Unit,
    onBlockDomain: (String) -> Unit
) {
    val info = PRO_FEATURES.firstOrNull { it.key == feature }
    Column(Modifier.fillMaxSize()) {
        SubScreenScaffoldHeader(title = info?.title ?: "Fitur PRO", onBack = onBack)
        if (!plan.hasPro()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Fitur ini khusus PRO.", color = TextPrimary, fontWeight = FontWeight.Bold)
                Text(info?.desc.orEmpty(), color = TextSecondary)
                GradientButton(text = "Upgrade ke PRO", onClick = onUpgrade, colors = listOf(EmeraldPrimary, AccentGold), contentColor = NavyDeep, modifier = Modifier.fillMaxWidth())
            }
            return@Column
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (feature) {
                "monitor" -> LiveMonitor(logs)
                "intel" -> AppIntel(appStats)
                "dns" -> DnsOptimizer(settings, onApplyDns, onDnsAuto)
                "analytics" -> Analytics(dailyStats, appStats, topBlocked)
                "profiles" -> Profiles(settings, onApplyProfile, onOpenBlocklist)
                "health" -> Health(vpnState, settings, loadedRules)
                "learn" -> AutoLearn(logs, whitelist, customBlocks, onBlockDomain)
            }
        }
    }
}

// ------------------------------------------------------------------ 1. Live Network Monitor
@Composable
private fun LiveMonitor(logs: List<ProtectionLogEntity>) {
    var filter by remember { mutableStateOf("SEMUA") }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("SEMUA", "DIBLOKIR", "DIIZINKAN").forEach { SelectChip(it, filter == it, { filter = it }) }
    }
    val shown = logs.filter {
        when (filter) {
            "DIBLOKIR" -> it.action == FilterAction.BLOCKED
            "DIIZINKAN" -> it.action == FilterAction.ALLOWED
            else -> true
        }
    }.take(150)
    Text("Menampilkan ${shown.size} permintaan DNS terbaru. Daftar diperbarui otomatis saat perlindungan aktif.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
    if (shown.isEmpty()) Text("Belum ada data. Aktifkan perlindungan dan gunakan internet.", color = TextSecondary)
    shown.forEach { l ->
        GlassCard(Modifier.fillMaxWidth(), cornerRadius = 14.dp, contentPadding = 10.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(l.domain, color = TextPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1)
                StatusChip(if (l.action == FilterAction.BLOCKED) "BLOCKED" else "ALLOWED", if (l.action == FilterAction.BLOCKED) CoralBlocked else EmeraldBright)
            }
            val app = if (l.packageName.isNullOrBlank()) "Aplikasi tidak diketahui" else l.appName.ifBlank { l.packageName }
            Text("${clockTime(l.timestampMs)} - $app", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
    }
}

// ------------------------------------------------------------------ 2. Advanced App Intelligence
@Composable
private fun AppIntel(stats: List<AppTrafficStatEntity>) {
    Text("Indikasi dihitung dari domain yang benar-benar terlihat dan cocok dengan daftar iklan/tracker. Ini bukan penilaian bahwa sebuah aplikasi berbahaya.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
    val list = stats.filter { it.totalRequests > 0 }.sortedByDescending { it.totalRequests }
    if (list.isEmpty()) Text("Belum ada data aplikasi. Gunakan internet dengan perlindungan aktif.", color = TextSecondary)
    list.forEach { a ->
        val flagged = a.blockedAds + a.blockedTrackers
        val pct = if (a.totalRequests > 0) flagged * 100 / a.totalRequests else 0
        val (conf, confColor) = when {
            a.totalRequests < 20 -> "Rendah" to AmberWarning
            a.totalRequests < 100 -> "Sedang" to AccentGold
            else -> "Tinggi" to EmeraldBright
        }
        var open by remember { mutableStateOf(false) }
        GlassCard(Modifier.fillMaxWidth(), cornerRadius = 18.dp, onClick = { open = !open }, contentPadding = 12.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(a.appName.ifBlank { a.packageName }, color = TextPrimary, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
                StatusChip("Keyakinan $conf", confColor)
            }
            Text("${a.totalRequests} permintaan - ${a.blockedRequests} diblokir", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            Text("Indikasi iklan/tracker: $pct% (iklan ${a.blockedAds}, tracker ${a.blockedTrackers})", color = TextPrimary)
            if (open) {
                val ads = a.observedAdDomainsCsv.split(',').filter { it.isNotBlank() }.take(8)
                val trk = a.observedTrackerDomainsCsv.split(',').filter { it.isNotBlank() }.take(8)
                if (ads.isNotEmpty()) Text("Domain iklan: ${ads.joinToString(", ")}", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                if (trk.isNotEmpty()) Text("Domain tracker: ${trk.joinToString(", ")}", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                if (ads.isEmpty() && trk.isEmpty()) Text("Tidak ada domain iklan/tracker yang tercatat.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

// ------------------------------------------------------------------ 3. Smart DNS Optimizer
private data class Resolver(val name: String, val ip: String)
private data class ResolverResult(val resolver: Resolver, val medianMs: Long?, val ok: Int)

private val RESOLVERS = listOf(
    Resolver("Cloudflare", "1.1.1.1"),
    Resolver("Google", "8.8.8.8"),
    Resolver("Quad9", "9.9.9.9"),
    Resolver("AdGuard DNS", "94.140.14.14"),
    Resolver("OpenDNS", "208.67.222.222")
)

private fun buildDnsQuery(name: String): ByteArray {
    val out = ByteArrayOutputStream()
    out.write(byteArrayOf(0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
    name.split('.').forEach { out.write(it.length); out.write(it.toByteArray()) }
    out.write(0)
    out.write(byteArrayOf(0x00, 0x01, 0x00, 0x01))
    return out.toByteArray()
}

/** One real UDP DNS query; returns round-trip ms, or null on timeout / error response. */
internal suspend fun probeDns(ip: String): Long? = withContext(Dispatchers.IO) {
    runCatching {
        DatagramSocket().use { s ->
            s.soTimeout = 2000
            val q = buildDnsQuery("example.com")
            val t0 = System.nanoTime()
            s.send(DatagramPacket(q, q.size, InetAddress.getByName(ip), 53))
            val buf = ByteArray(512)
            val p = DatagramPacket(buf, buf.size)
            s.receive(p)
            val ms = (System.nanoTime() - t0) / 1_000_000L
            if (p.length >= 12 && (buf[3].toInt() and 0x0F) == 0) ms else null
        }
    }.getOrNull()
}

@Composable
private fun DnsOptimizer(settings: SettingsSnapshot, onApply: (String, String) -> Unit, onAuto: () -> Unit) {
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<ResolverResult>>(emptyList()) }
    var info by remember { mutableStateOf<String?>(null) }

    Text(
        "DNS sekarang: " + if (settings.dnsMode == DnsMode.CUSTOM) "Kustom (${settings.customPrimaryDns}, ${settings.customSecondaryDns})" else "Otomatis (mengikuti jaringan)",
        color = TextPrimary
    )
    GradientButton(
        text = if (running) "Menguji..." else "Uji latency resolver",
        onClick = {
            if (running) return@GradientButton
            running = true; info = null; results = emptyList()
            scope.launch {
                val out = RESOLVERS.map { r ->
                    val times = (1..3).mapNotNull { probeDns(r.ip) }.sorted()
                    ResolverResult(r, times.getOrNull(times.size / 2), times.size)
                }
                results = out.sortedWith(compareBy({ it.medianMs == null }, { it.medianMs ?: Long.MAX_VALUE }))
                running = false
            }
        },
        colors = listOf(EmeraldPrimary, AccentGold), contentColor = NavyDeep, modifier = Modifier.fillMaxWidth()
    )
    val good = results.filter { it.medianMs != null }
    if (good.size >= 2) {
        Text("Rekomendasi (hasil pengukuran): utama ${good[0].resolver.name}, cadangan ${good[1].resolver.name}", color = EmeraldBright, fontWeight = FontWeight.Bold)
        GradientButton(
            text = "Terapkan rekomendasi",
            onClick = { onApply(good[0].resolver.ip, good[1].resolver.ip); info = "DNS diubah ke ${good[0].resolver.name} + ${good[1].resolver.name}." },
            colors = listOf(EmeraldPrimary, AccentGold), contentColor = NavyDeep, modifier = Modifier.fillMaxWidth()
        )
    }
    results.forEach { r ->
        GlassCard(Modifier.fillMaxWidth(), cornerRadius = 16.dp, contentPadding = 12.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${r.resolver.name} (${r.resolver.ip})", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                    Text(if (r.medianMs != null) "${r.medianMs} ms (${r.ok}/3 berhasil)" else "Tidak merespons", color = if (r.medianMs != null) TextSecondary else CoralBlocked, style = MaterialTheme.typography.bodySmall)
                }
                if (r.medianMs != null && good.size >= 2) {
                    val fallback = good.firstOrNull { it.resolver.ip != r.resolver.ip }?.resolver?.ip ?: "9.9.9.9"
                    OutlinedButton(onClick = { onApply(r.resolver.ip, fallback); info = "Utama: ${r.resolver.name}, cadangan: $fallback." }) { Text("Pakai") }
                }
            }
        }
    }
    OutlinedButton(onClick = { onAuto(); info = "Kembali ke DNS otomatis." }) { Text("Kembali ke DNS otomatis") }
    info?.let { Text(it, color = AccentGold) }
    Text("Pengujian memakai satu kueri DNS UDP nyata ke tiap resolver (3 kali). Hasil bergantung pada jaringan Anda saat ini.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
}

// ------------------------------------------------------------------ 4. Advanced Analytics
private data class Bucket(val label: String, val blocked: Long, val allowed: Long)

@Composable
private fun Analytics(daily: List<DailyStatEntity>, apps: List<AppTrafficStatEntity>, top: List<DomainBlockCount>) {
    var range by remember { mutableStateOf("Harian") }
    val keyFmt = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US) }
    val byDay = remember(daily) { daily.associateBy { it.dateKey } }
    val buckets: List<Bucket> = remember(daily, range) {
        val cal = java.util.Calendar.getInstance()
        when (range) {
            "Harian" -> (6 downTo 0).map { back ->
                val c = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, -back) }
                val d = byDay[keyFmt.format(c.time)]
                Bucket(SimpleDateFormat("dd/MM", Locale.US).format(c.time), d?.blockedRequests ?: 0L, d?.allowedRequests ?: 0L)
            }
            "Mingguan" -> (7 downTo 0).map { w ->
                var b = 0L; var a = 0L
                for (i in 0..6) {
                    val c = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, -(w * 7 + i)) }
                    val d = byDay[keyFmt.format(c.time)]; b += d?.blockedRequests ?: 0L; a += d?.allowedRequests ?: 0L
                }
                val start = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, -(w * 7 + 6)) }
                Bucket(SimpleDateFormat("dd/MM", Locale.US).format(start.time), b, a)
            }
            else -> (5 downTo 0).map { m ->
                val c = java.util.Calendar.getInstance().apply { add(java.util.Calendar.MONTH, -m) }
                val prefix = SimpleDateFormat("yyyy-MM", Locale.US).format(c.time)
                val rows = daily.filter { it.dateKey.startsWith(prefix) }
                Bucket(SimpleDateFormat("MMM", Locale.US).format(c.time), rows.sumOf { it.blockedRequests }, rows.sumOf { it.allowedRequests })
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Harian", "Mingguan", "Bulanan").forEach { SelectChip(it, range == it, { range = it }) }
    }
    val totalBlocked = buckets.sumOf { it.blocked }
    val totalAllowed = buckets.sumOf { it.allowed }
    val total = totalBlocked + totalAllowed
    GlassCard(Modifier.fillMaxWidth(), cornerRadius = 20.dp, contentPadding = 14.dp) {
        Text("Diblokir vs diizinkan ($range)", color = TextPrimary, fontWeight = FontWeight.Bold)
        val maxV = (buckets.maxOfOrNull { maxOf(it.blocked, it.allowed) } ?: 0L).coerceAtLeast(1L)
        Canvas(Modifier.fillMaxWidth().height(140.dp)) {
            val groupW = size.width / buckets.size
            val barW = groupW * 0.3f
            buckets.forEachIndexed { i, b ->
                val x0 = i * groupW + groupW * 0.15f
                val hB = size.height * (b.blocked.toFloat() / maxV)
                val hA = size.height * (b.allowed.toFloat() / maxV)
                drawRect(Color(0xFFF43F5E), Offset(x0, size.height - hB), Size(barW, hB))
                drawRect(Color(0xFF22C55E), Offset(x0 + barW + 4f, size.height - hA), Size(barW, hA))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            buckets.forEach { Text(it.label, color = TextSecondary, style = MaterialTheme.typography.labelSmall) }
        }
        Text("Merah = diblokir, hijau = diizinkan", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
        val pct = if (total > 0) totalBlocked * 100 / total else 0
        Text("Total $total permintaan - diblokir $totalBlocked ($pct%) - diizinkan $totalAllowed", color = TextPrimary)
    }
    SectionLabel("Domain paling sering diblokir")
    if (top.isEmpty()) Text("Belum ada data.", color = TextSecondary)
    top.take(10).forEach { Text("${it.domain} - ${it.count}x", color = TextPrimary) }
    SectionLabel("Statistik per aplikasi")
    val topApps = apps.filter { it.totalRequests > 0 }.sortedByDescending { it.blockedRequests }.take(15)
    if (topApps.isEmpty()) Text("Belum ada data.", color = TextSecondary)
    topApps.forEach { a ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(a.appName.ifBlank { a.packageName }, color = TextPrimary, modifier = Modifier.weight(1f), maxLines = 1)
            Text("${a.blockedRequests}/${a.totalRequests} diblokir", color = TextSecondary)
        }
    }
}

// ------------------------------------------------------------------ 5. Smart Protection Profiles
private data class Profile(val name: String, val desc: String, val ads: Boolean, val tracking: Boolean, val analytics: Boolean, val malware: Boolean)

private val PROFILES = listOf(
    Profile("Gaming", "Blokir iklan dan malware. Tracker dan analytics dibiarkan agar game dan layanan login tidak bermasalah.", true, false, false, true),
    Profile("Browsing", "Perlindungan penuh: iklan, tracker, analytics, dan malware.", true, true, true, true),
    Profile("Social Media", "Blokir iklan, tracker, dan malware. Analytics dibiarkan agar fitur aplikasi sosial tetap normal.", true, true, false, true)
)

@Composable
private fun Profiles(settings: SettingsSnapshot, onApply: (Boolean, Boolean, Boolean, Boolean) -> Unit, onCustom: () -> Unit) {
    val active = PROFILES.firstOrNull {
        it.ads == settings.categoryAdsEnabled && it.tracking == settings.categoryTrackingEnabled &&
            it.analytics == settings.categoryAnalyticsEnabled && it.malware == settings.categoryMalwareEnabled
    }?.name ?: "Custom"
    Text("Profil aktif: $active", color = EmeraldBright, fontWeight = FontWeight.Bold)
    PROFILES.forEach { p ->
        GlassCard(Modifier.fillMaxWidth(), cornerRadius = 18.dp, accent = if (active == p.name) EmeraldPrimary else null, contentPadding = 14.dp) {
            Text(p.name, color = TextPrimary, fontWeight = FontWeight.Bold)
            Text(p.desc, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            Text("Iklan ${if (p.ads) "ON" else "OFF"} - Tracker ${if (p.tracking) "ON" else "OFF"} - Analytics ${if (p.analytics) "ON" else "OFF"} - Malware ${if (p.malware) "ON" else "OFF"}", color = TextPrimary, style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { onApply(p.ads, p.tracking, p.analytics, p.malware) }) { Text(if (active == p.name) "Sedang dipakai" else "Terapkan") }
        }
    }
    GlassCard(Modifier.fillMaxWidth(), cornerRadius = 18.dp, accent = if (active == "Custom") EmeraldPrimary else null, contentPadding = 14.dp) {
        Text("Custom", color = TextPrimary, fontWeight = FontWeight.Bold)
        Text("Atur sendiri kategori dan sumber blocklist.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = onCustom) { Text("Buka pengaturan blocklist") }
    }
}

// ------------------------------------------------------------------ 6. Advanced Health Monitor
private data class Check(val title: String, val ok: Boolean, val detail: String)

@Composable
private fun Health(vpn: VpnRuntimeState, settings: SettingsSnapshot, loadedRules: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var dnsMs by remember { mutableStateOf<Long?>(null) }
    var dnsDone by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }
    val testIp = if (settings.dnsMode == DnsMode.CUSTOM) settings.customPrimaryDns else "1.1.1.1"

    LaunchedEffect(reload) {
        dnsDone = false
        dnsMs = probeDns(testIp)
        dnsDone = true
    }
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val caps = cm.getNetworkCapabilities(cm.activeNetwork)
    val online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

    val checks = listOf(
        Check("VPN", vpn.status == ProtectionStatus.ON, if (vpn.status == ProtectionStatus.ON) "Perlindungan aktif." else "Perlindungan tidak aktif (${vpn.status})."),
        Check("DNS", dnsDone && dnsMs != null, if (!dnsDone) "Menguji $testIp..." else if (dnsMs != null) "Resolver $testIp merespons dalam $dnsMs ms." else "Resolver $testIp tidak merespons."),
        Check("Blocklist", loadedRules > 0, if (loadedRules > 0) "$loadedRules aturan dimuat." else "Tidak ada aturan yang dimuat."),
        Check("Koneksi internet", online, if (online) "Jaringan aktif dan tervalidasi." else "Tidak ada koneksi internet yang tervalidasi."),
        Check("Konflik Private DNS", vpn.privateDnsStatus == PrivateDnsStatus.OFF || vpn.privateDnsStatus == PrivateDnsStatus.UNKNOWN,
            if (vpn.privateDnsStatus == PrivateDnsStatus.STRICT || vpn.privateDnsStatus == PrivateDnsStatus.OPPORTUNISTIC) "Private DNS aktif dan dapat melewati filter. Matikan di Pengaturan Android." else "Tidak ada konflik terdeteksi."),
        Check("Kebocoran IPv6", settings.blockIpv6, if (settings.blockIpv6) "IPv6 diblokir sehingga tidak lewat jalur tanpa filter." else "IPv6 tidak diblokir. Lalu lintas IPv6 dapat melewati filter DNS."),
        Check("DoH bypass", settings.blockDoHBypass, if (settings.blockDoHBypass) "Pemblokiran DoH aktif." else "DoH tidak diblokir. Aplikasi dapat melewati filter."),
        Check("QUIC", settings.blockQuic, if (settings.blockQuic) "QUIC diblokir sehingga kembali ke jalur yang difilter." else "QUIC tidak diblokir.")
    )
    val okCount = checks.count { it.ok }
    GlassCard(Modifier.fillMaxWidth(), cornerRadius = 20.dp, accent = if (okCount == checks.size) EmeraldPrimary else AmberWarning, contentPadding = 14.dp) {
        Text("Skor kesehatan: $okCount / ${checks.size}", color = TextPrimary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Hanya kebocoran yang dapat dideteksi dari dalam aplikasi yang diperiksa.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
    }
    checks.forEach { c ->
        GlassCard(Modifier.fillMaxWidth(), cornerRadius = 16.dp, contentPadding = 12.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(c.title, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                StatusChip(if (c.ok) "OK" else "PERLU DICEK", if (c.ok) EmeraldBright else AmberWarning)
            }
            Text(c.detail, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
    }
    OutlinedButton(onClick = { reload++ }) { Text("Periksa ulang") }
}

// ------------------------------------------------------------------ 7. Auto Learning
private val TRACKER_WORDS = listOf(
    "analytics", "track", "telemetry", "metrics", "beacon", "pixel", "adserv", "adsystem", "doubleclick",
    "adjust", "appsflyer", "crashlytics", "stats", "collect", "event", "log", "sdk-", "ads."
)

private data class Suggestion(val domain: String, val count: Int, val apps: List<String>, val word: String, val confidence: Int)

@Composable
private fun AutoLearn(logs: List<ProtectionLogEntity>, whitelist: List<CustomRuleEntity>, blocks: List<CustomRuleEntity>, onBlock: (String) -> Unit) {
    var dismissed by remember { mutableStateOf(setOf<String>()) }
    val skip = remember(whitelist, blocks) { (whitelist.map { it.domain.lowercase() } + blocks.map { it.domain.lowercase() }).toSet() }
    val suggestions = remember(logs, skip) {
        logs.filter { it.action == FilterAction.ALLOWED }
            .groupBy { it.domain.lowercase() }
            .mapNotNull { (domain, rows) ->
                if (domain in skip || rows.size < 2) return@mapNotNull null
                val word = TRACKER_WORDS.firstOrNull { domain.contains(it) } ?: return@mapNotNull null
                val apps = rows.map { it.appName.ifBlank { it.packageName ?: "?" } }.distinct().take(3)
                val conf = (35 + minOf(rows.size, 10) * 5 + if (word.length >= 6) 10 else 0).coerceAtMost(85)
                Suggestion(domain, rows.size, apps, word, conf)
            }
            .sortedByDescending { it.confidence * 1000 + it.count }
            .take(30)
    }
    Text("Domain yang sering muncul, belum diblokir, dan namanya mirip tracker. Ini hanya saran: tidak ada domain yang diblokir otomatis, dan Anda yang memutuskan.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
    val shown = suggestions.filter { it.domain !in dismissed }
    if (shown.isEmpty()) Text("Belum ada saran. Gunakan internet dengan perlindungan aktif beberapa saat.", color = TextSecondary)
    shown.forEach { s ->
        GlassCard(Modifier.fillMaxWidth(), cornerRadius = 18.dp, contentPadding = 12.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(s.domain, color = TextPrimary, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                StatusChip("${s.confidence}%", if (s.confidence >= 65) AccentGold else AmberWarning)
            }
            Text("Nama domain mengandung \"${s.word}\". Muncul ${s.count} kali dari: ${s.apps.joinToString(", ")}. Belum terverifikasi.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onBlock(s.domain); dismissed = dismissed + s.domain }) { Text("Blokir") }
                OutlinedButton(onClick = { dismissed = dismissed + s.domain }) { Text("Abaikan") }
            }
        }
    }
}
