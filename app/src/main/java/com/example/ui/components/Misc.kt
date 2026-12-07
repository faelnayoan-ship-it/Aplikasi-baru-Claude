package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavySurfaceVariant
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun rupiah(amount: Long): String =
    "Rp " + NumberFormat.getInstance(Locale("id", "ID")).format(amount)

fun formatDateTime(ms: Long?): String =
    if (ms == null || ms <= 0L) "-" else SimpleDateFormat("dd MMM yyyy HH:mm", Locale("id", "ID")).format(Date(ms))

fun formatDate(ms: Long?): String =
    if (ms == null || ms <= 0L) "-" else SimpleDateFormat("dd MMM yyyy", Locale("id", "ID")).format(Date(ms))

/** Selectable pill used for tabs, filters and option pickers (animated colour + press bounce). */
@Composable
fun SelectChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val bg by androidx.compose.animation.animateColorAsState(
        if (selected) EmeraldPrimary else NavySurfaceVariant, androidx.compose.animation.core.tween(220), label = "chipBg"
    )
    val fg by androidx.compose.animation.animateColorAsState(
        if (selected) NavyDeep else TextPrimary, androidx.compose.animation.core.tween(220), label = "chipFg"
    )
    Text(
        text = text,
        modifier = modifier
            .bounceClick(onClick = onClick)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        color = fg,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp
    )
}

/** Small colored status badge (PENDING / APPROVED / ...). */
@Composable
fun StatusChip(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.18f))
            .padding(horizontal = 10.dp, vertical = 3.dp),
        color = color,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp
    )
}

fun paymentStatusColor(status: String): Color = when (status) {
    "APPROVED" -> Color(0xFF22C55E)
    "REJECTED" -> Color(0xFFF43F5E)
    "EXPIRED" -> Color(0xFF94A3B8)
    else -> Color(0xFFF59E0B)
}

@Composable
fun mutedText(text: String, modifier: Modifier = Modifier) {
    Text(text = text, modifier = modifier, color = TextSecondary, fontSize = 13.sp)
}
