package com.example.ui.components

import android.graphics.drawable.Drawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.example.auth.Account
import com.example.data.model.AppLanguage
import com.example.data.model.ProtectionStatus
import com.example.ui.strings.UiStrings
import com.example.ui.theme.AccentGold
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralBlocked
import com.example.ui.theme.CoralContainer
import com.example.ui.theme.CyanInfo
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyCardBorder
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavySurface
import com.example.ui.theme.NavySurfaceVariant
import com.example.ui.theme.Palettes
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

// ---------------------------------------------------------------------------------------------
// Backdrop & surfaces
// ---------------------------------------------------------------------------------------------

/** Full-screen deep gradient with two soft colour glows (follows the active palette). */
@Composable
fun AuroraBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val bg = NavyDeep
    val glowA = EmeraldPrimary
    val glowB = AccentGold
    Box(
        modifier = modifier
            .background(bg)
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowA.copy(alpha = 0.26f), Color.Transparent),
                        center = Offset(size.width * 0.05f, size.height * 0.02f),
                        radius = size.width * 1.0f
                    )
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(glowB.copy(alpha = 0.13f), Color.Transparent),
                        center = Offset(size.width * 0.98f, size.height * 0.92f),
                        radius = size.width * 0.95f
                    )
                )
            },
        content = content
    )
}

/** Premium "glass" card: translucent gradient fill with a luminous gradient border. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    accent: Color? = null,
    onClick: (() -> Unit)? = null,
    contentPadding: Dp = 0.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val edge = accent ?: EmeraldPrimary
    val fill = Brush.linearGradient(
        colors = listOf(
            NavySurfaceVariant.copy(alpha = 0.92f),
            NavySurface.copy(alpha = 0.88f)
        )
    )
    val stroke = Brush.linearGradient(
        colors = listOf(edge.copy(alpha = 0.55f), NavyCardBorder.copy(alpha = 0.6f), edge.copy(alpha = 0.18f))
    )
    val clickMod = if (onClick != null) Modifier.bounceClick(onClick = onClick) else Modifier
    Column(
        modifier = modifier
            .then(clickMod)
            .clip(shape)
            .background(fill)
            .border(1.dp, stroke, shape)
            .padding(contentPadding),
        content = content
    )
}

/** Big gradient call-to-action button. */
@Composable
fun GradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    colors: List<Color> = listOf(EmeraldPrimary, AccentGold),
    contentColor: Color = NavyDeep,
    enabled: Boolean = true,
    height: Dp = 56.dp,
    loading: Boolean = false
) {
    val shape = RoundedCornerShape(18.dp)
    val brush = if (enabled) Brush.horizontalGradient(colors)
    else Brush.horizontalGradient(listOf(NavySurfaceVariant, NavySurfaceVariant))
    Box(
        modifier = modifier
            .bounceClick(enabled = enabled && !loading, onClick = onClick)
            .height(height)
            .clip(shape)
            .background(brush),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (loading) {
                androidx.compose.material3.CircularProgressIndicator(
                    color = contentColor, strokeWidth = 2.5.dp, modifier = Modifier.size(20.dp)
                )
            } else if (icon != null) {
                Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(22.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (enabled) contentColor else TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun adShieldFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedBorderColor = EmeraldPrimary,
    unfocusedBorderColor = NavyCardBorder,
    focusedLabelColor = EmeraldBright,
    unfocusedLabelColor = TextSecondary,
    cursorColor = EmeraldBright,
    focusedContainerColor = NavySurface.copy(alpha = 0.6f),
    unfocusedContainerColor = NavySurface.copy(alpha = 0.4f),
    focusedLeadingIconColor = EmeraldBright,
    unfocusedLeadingIconColor = TextSecondary,
    focusedTrailingIconColor = EmeraldBright,
    unfocusedTrailingIconColor = TextSecondary
)

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = EmeraldBright,
        letterSpacing = 1.4.sp,
        modifier = modifier.padding(start = 4.dp, top = 6.dp)
    )
}

/** Circular avatar with gradient background and initials. */
@Composable
fun AccountAvatar(
    account: Account?,
    size: Dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(EmeraldPrimary, AccentGold)))
            .border(1.5.dp, TextPrimary.copy(alpha = 0.25f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = account?.initials ?: "?",
            color = NavyDeep,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.38f).sp
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Language picker (shared by Home, Settings and the sign-in screen)
// ---------------------------------------------------------------------------------------------

@Composable
fun LanguagePickerDialog(
    current: AppLanguage,
    strings: UiStrings,
    onSelect: (AppLanguage) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NavySurface,
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(strings.t("Choose your language"), style = MaterialTheme.typography.titleLarge, color = TextPrimary)
        },
        text = {
            LazyColumn(modifier = Modifier.height(380.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(AppLanguage.values().toList()) { lang ->
                    val selected = lang == current
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) EmeraldContainer else NavySurfaceVariant.copy(alpha = 0.6f))
                            .clickable {
                                onSelect(lang)
                                onDismiss()
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(lang.flag, fontSize = 22.sp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = lang.nativeName,
                            style = MaterialTheme.typography.titleMedium,
                            color = if (selected) TextPrimary else TextSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        if (selected) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = EmeraldBright)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(strings.t("Close"), color = EmeraldBright) }
        }
    )
}

/** Row of colour swatches for choosing the colour theme. */
@Composable
fun ThemeSwatchRow(
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Palettes.all.forEach { palette ->
            val selected = palette.id == selectedId
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(palette.primary, palette.accent)))
                        .border(
                            width = if (selected) 3.dp else 1.dp,
                            color = if (selected) TextPrimary else palette.border,
                            shape = CircleShape
                        )
                        .clickable { onSelect(palette.id) },
                    contentAlignment = Alignment.Center
                ) {
                    if (selected) {
                        Icon(Icons.Default.Check, contentDescription = palette.displayName, tint = palette.bgDeep)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Hero emblem
// ---------------------------------------------------------------------------------------------

@Composable
fun ShieldHeroEmblem(
    status: ProtectionStatus,
    modifier: Modifier = Modifier
) {
    val isActive = status == ProtectionStatus.ON
    val isBusy = status == ProtectionStatus.CONNECTING || status == ProtectionStatus.UPDATING_BLOCKLIST
    val accentColor = when (status) {
        ProtectionStatus.ON -> EmeraldPrimary
        ProtectionStatus.CONNECTING, ProtectionStatus.UPDATING_BLOCKLIST -> CyanInfo
        ProtectionStatus.CONNECTION_ERROR, ProtectionStatus.PERMISSION_REQUIRED -> CoralBlocked
        ProtectionStatus.OFF -> TextMuted
    }
    val brightColor = if (isActive) EmeraldBright else accentColor
    val secondColor = if (isActive) AccentGold else accentColor
    val surfaceVariant = NavySurfaceVariant

    val infinite = rememberInfiniteTransition(label = "hero")
    val ripple by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(2600, easing = LinearEasing)),
        label = "ripple"
    )
    val spin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(animation = tween(if (isBusy) 1200 else 7000, easing = LinearEasing)),
        label = "spin"
    )
    val breathe by infinite.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathe"
    )

    Box(
        modifier = modifier.size(210.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f
            val center = Offset(cx, cy)

            // Soft halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = if (isActive) 0.34f else 0.14f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = w * 0.5f
                ),
                radius = w * 0.5f,
                center = center
            )

            // Expanding ripple rings while protection is on
            if (isActive) {
                for (i in 0..1) {
                    val t = (ripple + i * 0.5f) % 1f
                    drawCircle(
                        color = brightColor.copy(alpha = (1f - t) * 0.45f),
                        radius = w * (0.30f + 0.20f * t),
                        center = center,
                        style = Stroke(width = 3f)
                    )
                }
            }

            // Static dashed outer ring + rotating sweep arc
            drawCircle(
                color = accentColor.copy(alpha = 0.22f),
                radius = w * 0.43f,
                center = center,
                style = Stroke(width = 2f)
            )
            rotate(degrees = spin, pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(Color.Transparent, secondColor.copy(alpha = 0.95f), Color.Transparent),
                        center = center
                    ),
                    startAngle = 0f,
                    sweepAngle = if (isActive || isBusy) 120f else 40f,
                    useCenter = false,
                    topLeft = Offset(cx - w * 0.43f, cy - w * 0.43f),
                    size = Size(w * 0.86f, w * 0.86f),
                    style = Stroke(width = 6f, cap = StrokeCap.Round)
                )
            }

            // Shield
            val k = if (isActive) breathe else 1f
            val sw = w * 0.62f * k
            val sh = h * 0.66f * k
            val left = cx - sw / 2f
            val top = cy - sh / 2f
            val shieldPath = Path().apply {
                moveTo(cx, top)
                lineTo(left + sw, top + sh * 0.16f)
                lineTo(left + sw * 0.96f, top + sh * 0.52f)
                cubicTo(left + sw * 0.92f, top + sh * 0.80f, cx, top + sh, cx, top + sh)
                cubicTo(cx, top + sh, left + sw * 0.08f, top + sh * 0.80f, left + sw * 0.04f, top + sh * 0.52f)
                lineTo(left, top + sh * 0.16f)
                close()
            }
            drawPath(
                path = shieldPath,
                brush = Brush.verticalGradient(
                    colors = listOf(accentColor.copy(alpha = 0.55f), surfaceVariant),
                    startY = top,
                    endY = top + sh
                )
            )
            drawPath(
                path = shieldPath,
                brush = Brush.linearGradient(
                    colors = listOf(brightColor, secondColor),
                    start = Offset(left, top),
                    end = Offset(left + sw, top + sh)
                ),
                style = Stroke(width = 7f, join = StrokeJoin.Round)
            )

            // Inner mark
            if (isActive) {
                val check = Path().apply {
                    moveTo(cx - sw * 0.20f, cy + sh * 0.01f)
                    lineTo(cx - sw * 0.04f, cy + sh * 0.14f)
                    lineTo(cx + sw * 0.22f, cy - sh * 0.13f)
                }
                drawPath(
                    path = check,
                    color = TextPrimary,
                    style = Stroke(width = 11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            } else if (status == ProtectionStatus.CONNECTION_ERROR || status == ProtectionStatus.PERMISSION_REQUIRED) {
                drawLine(
                    color = CoralBlocked,
                    start = Offset(cx, cy - sh * 0.18f),
                    end = Offset(cx, cy + sh * 0.04f),
                    strokeWidth = 11f,
                    cap = StrokeCap.Round
                )
                drawCircle(color = CoralBlocked, radius = 7f, center = Offset(cx, cy + sh * 0.17f))
            } else {
                drawCircle(
                    color = accentColor,
                    radius = sw * 0.10f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 7f)
                )
            }
        }
    }
}

@Composable
fun StatusBadge(
    status: ProtectionStatus,
    label: String,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = when (status) {
        ProtectionStatus.ON -> EmeraldContainer to EmeraldBright
        ProtectionStatus.CONNECTING, ProtectionStatus.UPDATING_BLOCKLIST -> NavySurfaceVariant to CyanInfo
        ProtectionStatus.CONNECTION_ERROR, ProtectionStatus.PERMISSION_REQUIRED -> CoralContainer to CoralBlocked
        ProtectionStatus.OFF -> NavySurfaceVariant to TextSecondary
    }
    val infinite = rememberInfiniteTransition(label = "dot")
    val dotAlpha by infinite.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "dot_alpha"
    )
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(fg.copy(alpha = if (status == ProtectionStatus.OFF) 1f else dotAlpha))
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = fg
            )
        }
    }
}

@Composable
fun MetricStatCard(
    title: String,
    value: String,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        cornerRadius = 22.dp,
        accent = accentColor,
        contentPadding = 16.dp
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(accentColor.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        val numeric = value.toLongOrNull()
        if (numeric != null) {
            AnimatedCount(
                value = numeric,
                style = MaterialTheme.typography.headlineMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                color = TextPrimary
            )
        } else {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                fontFamily = JetBrainsMono,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                maxLines = 1
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun AlertBannerCard(
    title: String,
    body: String,
    isError: Boolean = false,
    modifier: Modifier = Modifier
) {
    val bg = if (isError) CoralContainer else AmberContainer
    val accent = if (isError) CoralBlocked else AmberWarning
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(bg.copy(alpha = 0.9f))
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Default.Warning,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = accent
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary
            )
        }
    }
}

@Composable
fun AppDrawableIcon(
    drawable: Drawable?,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    val bitmap = remember(drawable) {
        runCatching { drawable?.toBitmap(width = 96, height = 96)?.asImageBitmap() }.getOrNull()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = contentDescription,
            modifier = modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
        )
    } else {
        Surface(
            modifier = modifier.size(40.dp),
            shape = RoundedCornerShape(10.dp),
            color = NavySurfaceVariant
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Android,
                    contentDescription = contentDescription,
                    tint = EmeraldPrimary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}
