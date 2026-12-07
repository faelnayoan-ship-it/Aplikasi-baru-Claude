package com.example.ui.components

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.plan.PlanType
import com.example.plan.PlanUiState
import com.example.ui.strings.UiStrings
import com.example.ui.theme.AccentGold
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavySurfaceVariant
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** PRO features are available to PRO accounts and to the owner. */
fun PlanUiState.hasPro(): Boolean = plan == PlanType.PRO || role == "OWNER"

/** FREE (muted) / PRO (gold gradient) badge. */
@Composable
fun PlanBadge(plan: PlanType, modifier: Modifier = Modifier) {
    val isPro = plan == PlanType.PRO
    val shape = RoundedCornerShape(50)
    Text(
        text = if (isPro) "PRO" else "FREE",
        modifier = modifier
            .clip(shape)
            .background(
                if (isPro) Brush.horizontalGradient(listOf(AccentGold, Color(0xFFFFE08A)))
                else Brush.horizontalGradient(listOf(NavySurfaceVariant, NavySurfaceVariant))
            )
            .padding(horizontal = 12.dp, vertical = 4.dp),
        color = if (isPro) NavyDeep else TextSecondary,
        fontFamily = JetBrainsMono,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp
    )
}

private fun clock(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) + 999L) / 1000L
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

/** Plan badge + live countdown (time left, or wait until the next FREE session, or PRO expiry date). */
@Composable
fun PlanStatusCard(
    plan: PlanUiState,
    protectionOn: Boolean,
    strings: UiStrings,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    var nowElapsed by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) {
        while (true) {
            nowElapsed = SystemClock.elapsedRealtime()
            delay(1000L)
        }
    }

    val limit = plan.limitElapsedMs
    val next = plan.nextFreeElapsedMs
    val activeLeft = if (limit != null && limit > nowElapsed) limit - nowElapsed else null
    val waitLeft = if (next != null && next > nowElapsed) next - nowElapsed else null

    val headline: String
    val detail: String
    when {
        plan.signedIn && plan.role == "OWNER" -> {
            headline = strings.t("Owner account")
            detail = strings.t("Unlimited protection, no time limit")
        }
        !plan.signedIn -> {
            headline = strings.t("Sign in required")
            detail = strings.t("Sign in to use FREE or PRO protection.")
        }
        plan.plan == PlanType.PRO -> {
            headline = strings.t("PRO plan active")
            val until = plan.proUntilMs?.let { SimpleDateFormat("dd MMM yyyy HH:mm", Locale.getDefault()).format(Date(it)) } ?: "-"
            detail = strings.t("Unlimited protection until {0}", until)
        }
        protectionOn && activeLeft != null -> {
            headline = strings.t("FREE time left")
            detail = clock(activeLeft)
        }
        waitLeft != null -> {
            headline = strings.t("Next free session in")
            detail = clock(waitLeft)
        }
        else -> {
            headline = strings.t("FREE plan")
            detail = strings.t("1 hour of protection, then a 5 hour wait")
        }
    }

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 24.dp,
        accent = if (plan.plan == PlanType.PRO) AccentGold else EmeraldBright,
        onClick = onClick,
        contentPadding = 16.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                val unlimited = plan.signedIn && (plan.role == "OWNER" || plan.plan == PlanType.PRO)
                val ringProgress = when {
                    unlimited -> 1f
                    protectionOn && activeLeft != null -> activeLeft / 3_600_000f
                    waitLeft != null -> 1f - waitLeft / 18_000_000f
                    else -> 0f
                }
                val ringColor = when {
                    unlimited -> AccentGold
                    waitLeft != null && !(protectionOn && activeLeft != null) -> com.example.ui.theme.AmberWarning
                    else -> EmeraldBright
                }
                val ringText = when {
                    unlimited -> "∞"
                    protectionOn && activeLeft != null -> "${(activeLeft / 60_000L) + 1}m"
                    waitLeft != null -> "${(waitLeft / 3_600_000L) + 1}j"
                    else -> "1j"
                }
                ProgressRing(progress = ringProgress, size = 56.dp, stroke = 5.dp, color = ringColor) {
                    Text(ringText, style = MaterialTheme.typography.labelMedium, fontFamily = JetBrainsMono, color = TextPrimary)
                }
                androidx.compose.foundation.layout.Spacer(Modifier.padding(start = 12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = if (activeLeft != null || waitLeft != null) JetBrainsMono else null,
                        color = TextPrimary
                    )
                }
            }
            if (plan.signedIn) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    plan.role?.let { StatusChip(it, AccentGold) }
                    PlanBadge(plan = if (plan.hasPro()) PlanType.PRO else PlanType.FREE)
                }
            }
        }
    }
}
