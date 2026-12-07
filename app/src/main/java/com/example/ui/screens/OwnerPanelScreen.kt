package com.example.ui.screens

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.plan.AdminUser
import com.example.plan.AppConfig
import com.example.plan.AuditEntry
import com.example.plan.BackendRepository
import com.example.plan.OwnerStats
import com.example.plan.PaymentConfig
import com.example.plan.PaymentRecord
import com.example.plan.PlanOption
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientButton
import com.example.ui.components.PlanBadge
import com.example.ui.components.AnimatedCount
import com.example.ui.components.SectionLabel
import com.example.ui.components.ShimmerBlock
import com.example.ui.components.entrance
import com.example.ui.components.SelectChip
import com.example.ui.components.StatusChip
import com.example.ui.components.adShieldFieldColors
import com.example.ui.components.formatDateTime
import com.example.ui.components.paymentStatusColor
import com.example.ui.components.rupiah
import com.example.ui.theme.AccentGold
import com.example.ui.theme.CoralBlocked
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.plan.PlanType
import kotlinx.coroutines.launch

private data class OwnerTab(val title: String, val key: String)

private fun tabsFor(role: String?): List<OwnerTab> = when (role) {
    "OWNER" -> listOf(
        OwnerTab("Dasbor", "dash"), OwnerTab("Pembayaran", "pay"), OwnerTab("Pengguna", "users"),
        OwnerTab("Paket", "plans"), OwnerTab("Staf & Role", "staff"), OwnerTab("Pengaturan", "settings"), OwnerTab("Audit", "audit")
    )
    "ADMIN" -> listOf(OwnerTab("Dasbor", "dash"), OwnerTab("Pembayaran", "pay"), OwnerTab("Pengguna", "users"), OwnerTab("Audit", "audit"))
    "FINANCE" -> listOf(OwnerTab("Pembayaran", "pay"))
    else -> emptyList()
}

/** Asks for a mandatory reason (written to the audit log) before a risky action. */
@Composable
private fun ReasonDialog(title: String, confirmText: String, requireReason: Boolean = true, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var reason by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = reason, onValueChange = { reason = it }, label = { Text("Alasan (masuk catatan audit)") },
                colors = adShieldFieldColors(), modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = { if (!requireReason || reason.isNotBlank()) onConfirm(reason.trim()) }) { Text(confirmText) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
fun OwnerPanelScreen(backend: BackendRepository, role: String?, onBack: () -> Unit) {
    val tabs = tabsFor(role)
    var tabIndex by remember { mutableStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        SubScreenScaffoldHeader(title = if (role == "OWNER") "Owner Panel" else "Panel Staf", onBack = onBack)
        if (tabs.isEmpty()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Akses ditolak. Panel ini hanya untuk Owner dan staf yang diberi role oleh Owner.", color = CoralBlocked)
                Text("Akun saat ini: ${backend.whoAmI()}", color = TextSecondary)
                Text("Untuk Owner: masuk dengan Google memakai ${BackendRepository.OWNER_EMAIL}. Role staf dimuat dari server, jadi pastikan internet aktif.", color = TextSecondary)
            }
            return@Column
        }
        val safeIndex = tabIndex.coerceIn(0, tabs.lastIndex)
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabs.forEachIndexed { i, t -> SelectChip(t.title, safeIndex == i, { tabIndex = i }) }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Peran Anda: $role - ${backend.currentEmail.orEmpty()}", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            when (tabs[safeIndex].key) {
                "dash" -> OwnerDashboardTab(backend)
                "pay" -> OwnerPaymentsTab(backend)
                "users" -> OwnerUsersTab(backend, canLifetime = true)
                "plans" -> OwnerPlansTab(backend)
                "staff" -> OwnerStaffTab(backend)
                "settings" -> OwnerSettingsTab(backend)
                else -> OwnerAuditTab(backend)
            }
        }
    }
}

// ---------------------------------------------------------------------------- dashboard
@Composable
private fun OwnerDashboardTab(backend: BackendRepository) {
    var stats by remember { mutableStateOf<OwnerStats?>(null) }
    var audit by remember { mutableStateOf<List<AuditEntry>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(reload) {
        error = null
        try { stats = backend.stats(); audit = backend.recentAudit(10) } catch (e: Exception) { error = backend.friendly(e) }
    }
    error?.let { Text(it, color = CoralBlocked) }
    val s = stats
    if (s == null && error == null) { ShimmerBlock(height = 80.dp); ShimmerBlock(height = 80.dp); ShimmerBlock(height = 80.dp) }
    if (s != null) {
        val items = listOf(
            "Total pengguna" to s.totalUsers.toString(),
            "Pengguna FREE" to s.freeUsers.toString(),
            "Pengguna PRO" to s.proUsers.toString(),
            "Aktif 24 jam" to s.activeUsers24h.toString(),
            "Pengguna baru (7 hari)" to s.newUsers7d.toString(),
            "Total transaksi" to s.totalPayments.toString(),
            "Menunggu verifikasi" to s.pendingPayments.toString(),
            "Pendapatan (disetujui)" to rupiah(s.revenueApproved),
            "PRO hampir habis (7 hari)" to s.expiringSoon.toString()
        )
        items.chunked(2).forEachIndexed { rowIdx, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEachIndexed { colIdx, (label, value) ->
                    GlassCard(Modifier.weight(1f).entrance(rowIdx * 2 + colIdx), cornerRadius = 20.dp, contentPadding = 14.dp) {
                        Text(label, color = TextSecondary, style = MaterialTheme.typography.labelMedium)
                        val numeric = value.toLongOrNull()
                        if (numeric != null) {
                            AnimatedCount(numeric, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = TextPrimary)
                        } else {
                            Text(value, color = TextPrimary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (row.size == 1) Row(Modifier.weight(1f)) {}
            }
        }
    }
    SectionLabel("Aktivitas Owner terbaru")
    if (audit.isEmpty()) Text("Belum ada aktivitas.", color = TextSecondary)
    audit.forEach { AuditRow(it) }
    OutlinedButton(onClick = { reload++ }) { Text("Muat ulang") }
}

@Composable
private fun AuditRow(a: AuditEntry) {
    GlassCard(Modifier.fillMaxWidth(), cornerRadius = 16.dp, contentPadding = 12.dp) {
        Text("${a.action} - ${a.target}", color = TextPrimary, fontWeight = FontWeight.SemiBold)
        if (a.reason.isNotBlank()) Text("Alasan: ${a.reason}", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
        Text("${a.actor} - ${formatDateTime(a.atMs)}", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
    }
}

// ---------------------------------------------------------------------------- payments
@Composable
private fun OwnerPaymentsTab(backend: BackendRepository) {
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf("PENDING") }
    var query by remember { mutableStateOf("") }
    var items by remember { mutableStateOf<List<PaymentRecord>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    var rejectTarget by remember { mutableStateOf<PaymentRecord?>(null) }
    var approveTarget by remember { mutableStateOf<PaymentRecord?>(null) }
    var proofFor by remember { mutableStateOf<String?>(null) }
    var proofBitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }

    LaunchedEffect(reload) {
        error = null
        try { items = backend.recentPayments(300) } catch (e: Exception) { error = backend.friendly(e) }
    }
    LaunchedEffect(proofFor) {
        proofBitmap = null
        val id = proofFor ?: return@LaunchedEffect
        try {
            val b64 = backend.loadProof(id)
            if (b64 != null) {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                proofBitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }
        } catch (e: Exception) { info = backend.friendly(e) }
    }

    rejectTarget?.let { t ->
        ReasonDialog("Tolak pembayaran", "Tolak", onConfirm = { reason ->
            rejectTarget = null
            scope.launch {
                try { backend.rejectPayment(t, reason); info = "Ditolak."; reload++ } catch (e: Exception) { info = backend.friendly(e) }
            }
        }, onDismiss = { rejectTarget = null })
    }
    approveTarget?.let { t ->
        AlertDialog(
            onDismissRequest = { approveTarget = null },
            title = { Text("Setujui pembayaran?") },
            text = { Text("${t.email}\nPRO ${t.days} hari - ${rupiah(t.amount)}\nPastikan uang sudah masuk. PRO langsung aktif.") },
            confirmButton = {
                TextButton(onClick = {
                    approveTarget = null
                    scope.launch {
                        try { backend.approvePayment(t); info = "Disetujui. PRO aktif."; reload++ } catch (e: Exception) { info = backend.friendly(e) }
                    }
                }) { Text("Setujui") }
            },
            dismissButton = { TextButton(onClick = { approveTarget = null }) { Text("Batal") } }
        )
    }

    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("PENDING", "APPROVED", "REJECTED", "EXPIRED", "SEMUA").forEach { f -> SelectChip(f, filter == f, { filter = f }) }
    }
    OutlinedTextField(
        value = query, onValueChange = { query = it }, label = { Text("Cari email atau ID transaksi") },
        singleLine = true, colors = adShieldFieldColors(), modifier = Modifier.fillMaxWidth()
    )
    error?.let { Text(it, color = CoralBlocked) }
    info?.let { Text(it, color = AccentGold) }

    val shown = items.filter { (filter == "SEMUA" || it.status == filter) && (query.isBlank() || it.email.contains(query, true) || it.id.contains(query, true)) }
    if (shown.isEmpty()) Text("Tidak ada transaksi.", color = TextSecondary)
    shown.forEach { p ->
        GlassCard(Modifier.fillMaxWidth(), cornerRadius = 20.dp, contentPadding = 14.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(p.email, color = TextPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                StatusChip(p.status, paymentStatusColor(p.status))
            }
            Text("PRO ${p.days} hari - ${rupiah(p.amount)} - ${p.method}", color = TextPrimary)
            Text("ID: ${p.id}", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            Text("Dikirim: ${formatDateTime(p.createdAtMs)}", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            if (p.status != "PENDING") Text("Diproses: ${formatDateTime(p.reviewedAtMs)} oleh ${p.reviewedBy ?: "-"}", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            if (!p.reason.isNullOrBlank()) Text("Alasan: ${p.reason}", color = CoralBlocked, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { proofFor = if (proofFor == p.id) null else p.id }) { Text(if (proofFor == p.id) "Tutup bukti" else "Lihat bukti") }
                if (p.status == "PENDING") {
                    OutlinedButton(onClick = { approveTarget = p }) { Text("Setujui") }
                    OutlinedButton(onClick = { rejectTarget = p }) { Text("Tolak") }
                }
            }
            if (proofFor == p.id) {
                val bmp = proofBitmap
                if (bmp == null) Text("Memuat bukti...", color = TextSecondary)
                else Image(bmp, contentDescription = "Bukti pembayaran", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp))
            }
        }
    }
    OutlinedButton(onClick = { reload++ }) { Text("Muat ulang") }
}

// ---------------------------------------------------------------------------- users
@Composable
private fun OwnerUsersTab(backend: BackendRepository, canLifetime: Boolean) {
    val scope = rememberCoroutineScope()
    var users by remember { mutableStateOf<List<AdminUser>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    var selected by remember { mutableStateOf<AdminUser?>(null) }
    var pending by remember { mutableStateOf<Pair<String, AdminUser>?>(null) }
    var days by remember { mutableStateOf("30") }
    var history by remember { mutableStateOf<List<PaymentRecord>>(emptyList()) }

    LaunchedEffect(reload) {
        error = null
        try { users = backend.listUsers(300) } catch (e: Exception) { error = backend.friendly(e) }
    }
    LaunchedEffect(selected?.uid) {
        history = emptyList()
        val u = selected ?: return@LaunchedEffect
        try { history = backend.recentPayments(300).filter { it.uid == u.uid } } catch (_: Exception) {}
    }

    pending?.let { (action, u) ->
        ReasonDialog(
            title = when (action) {
                "GRANT" -> "Beri / perpanjang PRO ${days.toIntOrNull() ?: 0} hari"
                "LIFETIME" -> "Beri PRO selamanya"
                "FREE" -> "Kembalikan ke FREE"
                "SUSPEND" -> "Tangguhkan akun"
                else -> "Aktifkan kembali akun"
            },
            confirmText = "Ya, lanjutkan",
            onConfirm = { reason ->
                pending = null
                scope.launch {
                    try {
                        when (action) {
                            "GRANT" -> backend.grantPro(u, (days.toIntOrNull() ?: 0).coerceIn(1, 3650), reason)
                            "LIFETIME" -> backend.grantPro(u, 0, reason, lifetime = true)
                            "FREE" -> backend.revertToFree(u, reason)
                            "SUSPEND" -> backend.setSuspended(u, true, reason)
                            else -> backend.setSuspended(u, false, reason)
                        }
                        info = "Berhasil."; selected = null; reload++
                    } catch (e: Exception) { info = backend.friendly(e) }
                }
            },
            onDismiss = { pending = null }
        )
    }

    OutlinedTextField(
        value = query, onValueChange = { query = it }, label = { Text("Cari email atau nama") },
        singleLine = true, colors = adShieldFieldColors(), modifier = Modifier.fillMaxWidth()
    )
    error?.let { Text(it, color = CoralBlocked) }
    info?.let { Text(it, color = AccentGold) }

    val sel = selected
    if (sel != null) {
        GlassCard(Modifier.fillMaxWidth(), cornerRadius = 22.dp, accent = EmeraldPrimary, contentPadding = 16.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(sel.email, color = TextPrimary, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                PlanBadge(if (sel.isProNow()) PlanType.PRO else PlanType.FREE)
            }
            Text("Nama: ${sel.name}", color = TextSecondary)
            Text("Status: ${sel.status}", color = if (sel.status == "SUSPENDED") CoralBlocked else TextSecondary)
            Text("Bergabung: ${formatDateTime(sel.createdAtMs)}", color = TextSecondary)
            Text("Terakhir aktif: ${formatDateTime(sel.lastSeenMs)}", color = TextSecondary)
            if (sel.isProNow()) Text("PRO: ${formatDateTime(sel.proStartMs)} sampai ${formatDateTime(sel.proUntilMs)}", color = TextPrimary)
            OutlinedTextField(
                value = days, onValueChange = { days = it.filter(Char::isDigit).take(4) }, label = { Text("Jumlah hari PRO") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = adShieldFieldColors(), modifier = Modifier.fillMaxWidth()
            )
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("7", "30", "90", "365").forEach { d -> SelectChip("$d hari", days == d, { days = d }) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canLifetime) OutlinedButton(onClick = { pending = "LIFETIME" to sel }) { Text("PRO selamanya") }
                OutlinedButton(onClick = { pending = "GRANT" to sel }) { Text(if (sel.isProNow()) "Perpanjang PRO" else "Aktifkan PRO") }
                if (sel.isProNow()) OutlinedButton(onClick = { pending = "FREE" to sel }) { Text("Kembali ke FREE") }
                if (sel.status == "SUSPENDED") OutlinedButton(onClick = { pending = "ACTIVE" to sel }) { Text("Aktifkan akun") }
                else OutlinedButton(onClick = { pending = "SUSPEND" to sel }) { Text("Tangguhkan") }
            }
            SectionLabel("Riwayat transaksi")
            if (history.isEmpty()) Text("Tidak ada transaksi.", color = TextSecondary)
            history.forEach { p ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("PRO ${p.days}h - ${rupiah(p.amount)} - ${formatDateTime(p.createdAtMs)}", color = TextSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    StatusChip(p.status, paymentStatusColor(p.status))
                }
            }
            OutlinedButton(onClick = { selected = null }) { Text("Tutup") }
        }
    }

    val shown = users.filter { query.isBlank() || it.email.contains(query, true) || it.name.contains(query, true) }
    Text("${shown.size} pengguna", color = TextSecondary)
    shown.forEach { u ->
        GlassCard(Modifier.fillMaxWidth(), cornerRadius = 18.dp, onClick = { selected = u }, contentPadding = 12.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(u.email, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                    Text(if (u.isProNow()) "PRO sampai ${formatDateTime(u.proUntilMs)}" else "FREE", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
                if (u.status == "SUSPENDED") StatusChip("DITANGGUHKAN", CoralBlocked)
                else PlanBadge(if (u.isProNow()) PlanType.PRO else PlanType.FREE)
            }
        }
    }
    OutlinedButton(onClick = { reload++ }) { Text("Muat ulang") }
}

// ---------------------------------------------------------------------------- plans + payment settings
@Composable
private fun OwnerPlansTab(backend: BackendRepository) {
    val scope = rememberCoroutineScope()
    val dayOptions = listOf(7, 30, 90, 365)
    var prices by remember { mutableStateOf(dayOptions.associateWith { "" }) }
    var enabled by remember { mutableStateOf(dayOptions.associateWith { false }) }
    var cfg by remember { mutableStateOf(PaymentConfig()) }
    var info by remember { mutableStateOf<String?>(null) }
    var ask by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }

    LaunchedEffect(reload) {
        try {
            val loaded = backend.loadPlans().associateBy { it.days }
            prices = dayOptions.associateWith { loaded[it]?.price?.toString() ?: "" }
            enabled = dayOptions.associateWith { loaded[it]?.enabled ?: false }
            cfg = backend.loadPaymentConfig()
        } catch (e: Exception) { info = backend.friendly(e) }
    }

    ask?.let { which ->
        ReasonDialog(if (which == "PLANS") "Simpan harga paket" else "Simpan nomor pembayaran", "Simpan", onConfirm = { reason ->
            ask = null
            scope.launch {
                try {
                    if (which == "PLANS") {
                        backend.savePlans(dayOptions.map { PlanOption(it, prices[it]?.toLongOrNull() ?: 0L, enabled[it] == true && (prices[it]?.toLongOrNull() ?: 0L) > 0L) }, reason)
                    } else backend.savePaymentConfig(cfg, reason)
                    info = "Tersimpan."
                } catch (e: Exception) { info = backend.friendly(e) }
            }
        }, onDismiss = { ask = null })
    }

    SectionLabel("Harga dan durasi paket PRO")
    dayOptions.forEach { d ->
        GlassCard(Modifier.fillMaxWidth(), cornerRadius = 18.dp, contentPadding = 12.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("PRO $d hari", color = TextPrimary, fontWeight = FontWeight.Bold)
                SelectChip(if (enabled[d] == true) "AKTIF" else "NONAKTIF", enabled[d] == true, { enabled = enabled + (d to (enabled[d] != true)) })
            }
            OutlinedTextField(
                value = prices[d].orEmpty(), onValueChange = { prices = prices + (d to it.filter(Char::isDigit).take(9)) },
                label = { Text("Harga (Rupiah)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = adShieldFieldColors(), modifier = Modifier.fillMaxWidth()
            )
        }
    }
    GradientButton(text = "Simpan paket", onClick = { ask = "PLANS" }, colors = listOf(EmeraldPrimary, AccentGold), contentColor = NavyDeep, modifier = Modifier.fillMaxWidth())

    SectionLabel("Nomor pembayaran")
    GlassCard(Modifier.fillMaxWidth(), cornerRadius = 18.dp, contentPadding = 12.dp) {
        OutlinedTextField(value = cfg.danaNumber, onValueChange = { cfg = cfg.copy(danaNumber = it.take(20)) }, label = { Text("Nomor DANA") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), colors = adShieldFieldColors(), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = cfg.danaName, onValueChange = { cfg = cfg.copy(danaName = it.take(60)) }, label = { Text("Nama penerima DANA") }, singleLine = true, colors = adShieldFieldColors(), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = cfg.gopayNumber, onValueChange = { cfg = cfg.copy(gopayNumber = it.take(20)) }, label = { Text("Nomor GoPay") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), colors = adShieldFieldColors(), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = cfg.gopayName, onValueChange = { cfg = cfg.copy(gopayName = it.take(60)) }, label = { Text("Nama penerima GoPay") }, singleLine = true, colors = adShieldFieldColors(), modifier = Modifier.fillMaxWidth())
    }
    GradientButton(text = "Simpan nomor pembayaran", onClick = { ask = "PAYMENT" }, colors = listOf(EmeraldPrimary, AccentGold), contentColor = NavyDeep, modifier = Modifier.fillMaxWidth())
    info?.let { Text(it, color = AccentGold) }
    OutlinedButton(onClick = { reload++ }) { Text("Muat ulang") }
}

// ---------------------------------------------------------------------------- app settings
@Composable
private fun OwnerSettingsTab(backend: BackendRepository) {
    val scope = rememberCoroutineScope()
    var cfg by remember { mutableStateOf(AppConfig()) }
    var info by remember { mutableStateOf<String?>(null) }
    var ask by remember { mutableStateOf(false) }
    var backendStatus by remember { mutableStateOf("Memeriksa...") }

    LaunchedEffect(Unit) {
        try { cfg = backend.loadAppConfig(); backendStatus = "Terhubung (Firestore)" } catch (e: Exception) { backendStatus = "Gagal terhubung: ${backend.friendly(e)}" }
    }
    if (ask) ReasonDialog("Simpan pengaturan aplikasi", "Simpan", requireReason = false, onConfirm = { reason ->
        ask = false
        scope.launch { try { backend.saveAppConfig(cfg, reason.ifBlank { "-" }); info = "Tersimpan." } catch (e: Exception) { info = backend.friendly(e) } }
    }, onDismiss = { ask = false })

    SectionLabel("Pengumuman dan pemeliharaan")
    OutlinedTextField(value = cfg.announcement, onValueChange = { cfg = cfg.copy(announcement = it.take(300)) }, label = { Text("Pengumuman (tampil di Beranda)") }, colors = adShieldFieldColors(), modifier = Modifier.fillMaxWidth())
    OutlinedTextField(value = cfg.maintenance, onValueChange = { cfg = cfg.copy(maintenance = it.take(300)) }, label = { Text("Pesan pemeliharaan (kosongkan jika tidak ada)") }, colors = adShieldFieldColors(), modifier = Modifier.fillMaxWidth())
    GradientButton(text = "Simpan", onClick = { ask = true }, colors = listOf(EmeraldPrimary, AccentGold), contentColor = NavyDeep, modifier = Modifier.fillMaxWidth())
    info?.let { Text(it, color = AccentGold) }
    SectionLabel("Aturan keamanan Firestore")
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    GlassCard(Modifier.fillMaxWidth(), cornerRadius = 18.dp, contentPadding = 12.dp) {
        Text("Jika muncul PERMISSION_DENIED, aturan terbaru belum terpasang di server. Salin, lalu tempel di Firebase Console > Firestore Database > Rules > Publish.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = {
            val text = runCatching { ctx.assets.open("firestore.rules").bufferedReader().use { it.readText() } }.getOrNull()
            if (text != null) { clipboard.setText(androidx.compose.ui.text.AnnotatedString(text)); info = "Aturan disalin (${text.length} karakter). Tempel di Firebase Console." }
            else info = "Gagal membaca aturan dari aplikasi."
        }) { Text("Salin aturan Firestore") }
        Text("Akun: ${backend.whoAmI()}", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
    }
    SectionLabel("Info")
    GlassCard(Modifier.fillMaxWidth(), cornerRadius = 18.dp, contentPadding = 12.dp) {
        Text("Versi aplikasi: ${BuildConfig.VERSION_NAME}", color = TextPrimary)
        Text("Status backend: $backendStatus", color = if (backendStatus.startsWith("Gagal")) CoralBlocked else EmeraldBright)
    }
}

// ---------------------------------------------------------------------------- audit
@Composable
private fun OwnerAuditTab(backend: BackendRepository) {
    var items by remember { mutableStateOf<List<AuditEntry>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(reload) {
        error = null
        try { items = backend.recentAudit(150) } catch (e: Exception) { error = backend.friendly(e) }
    }
    error?.let { Text(it, color = CoralBlocked) }
    if (items.isEmpty() && error == null) Text("Belum ada catatan audit.", color = TextSecondary)
    items.forEach { AuditRow(it) }
    OutlinedButton(onClick = { reload++ }) { Text("Muat ulang") }
}


// ---------------------------------------------------------------------------- staff & roles (owner)
@Composable
private fun OwnerStaffTab(backend: BackendRepository) {
    val scope = rememberCoroutineScope()
    var staff by remember { mutableStateOf<List<com.example.plan.StaffEntry>>(emptyList()) }
    var users by remember { mutableStateOf<List<AdminUser>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var info by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    // uid, email, new role (null = remove)
    var pending by remember { mutableStateOf<Triple<String, String, String?>?>(null) }

    LaunchedEffect(reload) {
        error = null
        try { staff = backend.listStaff(); users = backend.listUsers(300) } catch (e: Exception) { error = backend.friendly(e) }
    }
    pending?.let { (uid, email, role) ->
        ReasonDialog(if (role == null) "Cabut role $email" else "Jadikan $email sebagai $role", "Ya, lanjutkan", onConfirm = { reason ->
            pending = null
            scope.launch {
                try { backend.setStaffRole(uid, email, role, reason); info = "Berhasil."; reload++ } catch (e: Exception) { info = backend.friendly(e) }
            }
        }, onDismiss = { pending = null })
    }

    Text("Role yang tersedia", color = TextPrimary, fontWeight = FontWeight.Bold)
    Text("ADMIN: lihat dasbor dan pengguna, beri atau cabut PRO, tangguhkan akun, setujui atau tolak pembayaran, lihat audit.\nFINANCE: hanya memeriksa dan menyetujui atau menolak pembayaran.\nStaf tidak bisa mengubah harga, nomor pembayaran, atau role, dan tidak bisa memproses pembayaran atau akun miliknya sendiri. Hanya Owner yang bisa memberi role.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
    error?.let { Text(it, color = CoralBlocked) }
    info?.let { Text(it, color = AccentGold) }

    SectionLabel("Staf saat ini")
    if (staff.isEmpty()) Text("Belum ada staf.", color = TextSecondary)
    staff.forEach { st ->
        GlassCard(Modifier.fillMaxWidth(), cornerRadius = 18.dp, contentPadding = 12.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(st.email, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                    Text("Diberi oleh ${st.grantedBy} - ${formatDateTime(st.grantedAtMs)}", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
                StatusChip(st.role, AccentGold)
            }
            OutlinedButton(onClick = { pending = Triple(st.uid, st.email, null) }) { Text("Cabut role") }
        }
    }

    SectionLabel("Beri role ke pengguna")
    OutlinedTextField(
        value = query, onValueChange = { query = it }, label = { Text("Cari email atau nama") },
        singleLine = true, colors = adShieldFieldColors(), modifier = Modifier.fillMaxWidth()
    )
    val staffIds = staff.map { it.uid }.toSet()
    users.filter { it.uid !in staffIds && it.email != BackendRepository.OWNER_EMAIL && (query.isBlank() || it.email.contains(query, true) || it.name.contains(query, true)) }
        .take(40).forEach { u ->
            GlassCard(Modifier.fillMaxWidth(), cornerRadius = 16.dp, contentPadding = 12.dp) {
                Text(u.email, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pending = Triple(u.uid, u.email, "ADMIN") }) { Text("Jadikan ADMIN") }
                    OutlinedButton(onClick = { pending = Triple(u.uid, u.email, "FINANCE") }) { Text("Jadikan FINANCE") }
                }
            }
        }
    OutlinedButton(onClick = { reload++ }) { Text("Muat ulang") }
}
