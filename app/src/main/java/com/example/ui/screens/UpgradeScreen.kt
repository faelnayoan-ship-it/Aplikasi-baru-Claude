package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.plan.BackendRepository
import com.example.plan.PaymentConfig
import com.example.plan.PaymentRecord
import com.example.plan.PlanOption
import com.example.plan.PlanType
import com.example.plan.PlanUiState
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientButton
import com.example.ui.components.PlanBadge
import com.example.ui.components.hasPro
import com.example.ui.components.SectionLabel
import com.example.ui.components.ShimmerBlock
import com.example.ui.components.entrance
import com.example.ui.components.SelectChip
import com.example.ui.components.StatusChip
import com.example.ui.components.formatDate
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** Subscription info card: plan badge + start / end date. Used on Account and Upgrade screens. */
@Composable
fun PlanInfoCard(plan: PlanUiState, modifier: Modifier = Modifier) {
    GlassCard(modifier = modifier.fillMaxWidth(), cornerRadius = 24.dp, accent = if (plan.plan == PlanType.PRO) AccentGold else EmeraldBright, contentPadding = 16.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Paket Anda", style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.Bold)
            PlanBadge(if (plan.hasPro()) PlanType.PRO else PlanType.FREE)
        }
        if (plan.role == "OWNER") {
            Text("Akun Owner: akses penuh tanpa batas waktu.", color = TextPrimary, fontWeight = FontWeight.SemiBold)
        } else if (plan.plan == PlanType.PRO) {
            Text("Mulai: ${formatDate(plan.proStartMs)}", color = TextSecondary)
            Text("Berakhir: ${formatDateTime(plan.proUntilMs)}", color = TextPrimary, fontWeight = FontWeight.SemiBold)
            Text("Setelah berakhir akun kembali ke FREE. Statistik dan pengaturan tetap aman.", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
        } else {
            Text("FREE: 1 jam perlindungan, lalu tunggu 5 jam. Upgrade ke PRO untuk perlindungan tanpa batas waktu.", color = TextSecondary)
        }
    }
}

private suspend fun encodeProof(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    var sample = 1
    while (maxOf(opts.outWidth, opts.outHeight) / sample > 1600) sample *= 2
    val bmp = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: return@withContext null
    val scale = 1280f / maxOf(bmp.width, bmp.height)
    val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
    var quality = 75
    var encoded: String
    do {
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        encoded = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        quality -= 10
    } while (encoded.length > 480_000 && quality >= 25)
    if (encoded.length > 650_000) null else encoded
}

@Composable
fun UpgradeScreen(
    backend: BackendRepository,
    plan: PlanUiState,
    onBack: () -> Unit,
    onNeedSignIn: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var plans by remember { mutableStateOf<List<PlanOption>>(emptyList()) }
    var payCfg by remember { mutableStateOf(PaymentConfig()) }
    var mine by remember { mutableStateOf<List<PaymentRecord>>(emptyList()) }
    var selectedDays by remember { mutableStateOf<Int?>(null) }
    var method by remember { mutableStateOf("DANA") }
    var proofUri by remember { mutableStateOf<Uri?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) proofUri = uri }

    LaunchedEffect(reload, plan.signedIn) {
        if (!plan.signedIn) { loading = false; return@LaunchedEffect }
        loading = true; error = null
        try {
            plans = backend.loadPlans().filter { it.enabled }
            payCfg = backend.loadPaymentConfig()
            mine = backend.myPayments()
            if (selectedDays == null) selectedDays = plans.firstOrNull()?.days
        } catch (e: Exception) {
            error = backend.friendly(e)
        }
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        SubScreenScaffoldHeader(title = "Upgrade ke PRO", onBack = onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            PlanInfoCard(plan, Modifier.entrance(0))

            if (!plan.signedIn) {
                GlassCard(Modifier.fillMaxWidth(), cornerRadius = 24.dp, contentPadding = 16.dp) {
                    Text("Masuk ke akun dulu untuk membeli PRO.", color = TextPrimary)
                    GradientButton(text = "Masuk / Daftar", onClick = onNeedSignIn, colors = listOf(EmeraldPrimary, AccentGold), contentColor = NavyDeep, modifier = Modifier.fillMaxWidth())
                }
                return@Column
            }

            if (loading) { ShimmerBlock(height = 72.dp); ShimmerBlock(height = 72.dp); ShimmerBlock(height = 72.dp) }
            error?.let { Text(it, color = CoralBlocked) }

            if (!loading && error == null) {
                if (plans.isEmpty()) {
                    Text("Belum ada paket PRO yang dibuka oleh pemilik aplikasi.", color = TextSecondary)
                } else {
                    SectionLabel("1. Pilih paket")
                    plans.forEachIndexed { idx, p ->
                        GlassCard(
                            Modifier.fillMaxWidth().entrance(idx), cornerRadius = 20.dp,
                            accent = if (selectedDays == p.days) EmeraldPrimary else null,
                            onClick = { selectedDays = p.days }, contentPadding = 14.dp
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("PRO ${p.days} hari", color = TextPrimary, fontWeight = FontWeight.Bold)
                                Text(rupiah(p.price), color = AccentGold, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    SectionLabel("2. Pilih metode pembayaran")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectChip("DANA", method == "DANA", { method = "DANA" })
                        SelectChip("GoPay", method == "GOPAY", { method = "GOPAY" })
                    }
                    val number = if (method == "DANA") payCfg.danaNumber else payCfg.gopayNumber
                    val holder = if (method == "DANA") payCfg.danaName else payCfg.gopayName
                    GlassCard(Modifier.fillMaxWidth(), cornerRadius = 20.dp, contentPadding = 14.dp) {
                        if (number.isBlank()) {
                            Text("Nomor pembayaran belum diatur pemilik aplikasi. Coba lagi nanti.", color = CoralBlocked)
                        } else {
                            Text("Transfer ke:", color = TextSecondary)
                            Text(number, color = TextPrimary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            if (holder.isNotBlank()) Text("a.n. $holder", color = TextSecondary)
                            OutlinedButton(onClick = { clipboard.setText(AnnotatedString(number)) }) { Text("Salin nomor") }
                        }
                    }

                    SectionLabel("3. Kirim bukti pembayaran")
                    Text("Bayar di aplikasi ${if (method == "DANA") "DANA" else "GoPay"}, lalu pilih tangkapan layar bukti pembayaran.", color = TextSecondary)
                    OutlinedButton(onClick = { picker.launch("image/*") }) { Text(if (proofUri == null) "Pilih gambar bukti" else "Ganti gambar bukti") }
                    if (proofUri != null) Text("Gambar dipilih.", color = EmeraldBright)

                    val chosen = plans.firstOrNull { it.days == selectedDays }
                    GradientButton(
                        text = if (submitting) "Mengirim..." else "Kirim pembayaran",
                        onClick = {
                            val uri = proofUri
                            if (chosen == null) { info = "Pilih paket dulu."; return@GradientButton }
                            if (number.isBlank()) { info = "Nomor pembayaran belum tersedia."; return@GradientButton }
                            if (uri == null) { info = "Pilih gambar bukti pembayaran dulu."; return@GradientButton }
                            if (submitting) return@GradientButton
                            submitting = true; info = null
                            scope.launch {
                                try {
                                    val b64 = encodeProof(context, uri)
                                    if (b64 == null) {
                                        info = "Gambar tidak dapat dibaca atau terlalu besar."
                                    } else {
                                        backend.submitPayment(chosen.days, chosen.price, method, b64)
                                        info = "Pembayaran terkirim dan menunggu verifikasi pemilik. PRO belum aktif sampai disetujui."
                                        proofUri = null
                                        reload++
                                    }
                                } catch (e: Exception) {
                                    info = "Gagal mengirim: " + backend.friendly(e)
                                }
                                submitting = false
                            }
                        },
                        colors = listOf(EmeraldPrimary, AccentGold),
                        contentColor = NavyDeep,
                        modifier = Modifier.fillMaxWidth()
                    )
                    info?.let { Text(it, color = AccentGold) }
                }

                SectionLabel("Riwayat pembayaran saya")
                if (mine.isEmpty()) Text("Belum ada pembayaran.", color = TextSecondary)
                mine.forEach { p ->
                    GlassCard(Modifier.fillMaxWidth(), cornerRadius = 20.dp, contentPadding = 14.dp) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("PRO ${p.days} hari - ${rupiah(p.amount)}", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                            StatusChip(p.status, paymentStatusColor(p.status))
                        }
                        Text("${p.method} - ${formatDateTime(p.createdAtMs)}", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                        if (p.status == "REJECTED" && !p.reason.isNullOrBlank()) {
                            Text("Alasan penolakan: ${p.reason}", color = CoralBlocked)
                        }
                    }
                }
                OutlinedButton(onClick = { reload++ }) { Text("Muat ulang") }
            }
        }
    }
}
