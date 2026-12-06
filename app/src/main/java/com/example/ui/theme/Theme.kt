package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.data.model.AppLanguage
import com.example.ui.strings.AppStringsProvider
import com.example.ui.strings.LocalStrings

val AdShieldShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

private fun schemeFor(p: AdShieldPalette) = darkColorScheme(
    primary = p.primary,
    onPrimary = p.bgDeep,
    primaryContainer = p.container,
    onPrimaryContainer = p.onContainer,
    secondary = p.accent,
    onSecondary = p.bgDeep,
    secondaryContainer = p.surfaceVariant,
    onSecondaryContainer = TextPrimary,
    tertiary = AmberWarning,
    onTertiary = p.bgDeep,
    background = p.bgDeep,
    onBackground = TextPrimary,
    surface = p.surface,
    onSurface = TextPrimary,
    surfaceVariant = p.surfaceVariant,
    onSurfaceVariant = TextSecondary,
    outline = p.border,
    error = CoralBlocked,
    onError = TextPrimary,
    errorContainer = CoralContainer,
    onErrorContainer = TextPrimary
)

@Composable
fun AdShieldTheme(
    paletteId: String,
    language: AppLanguage,
    content: @Composable () -> Unit
) {
    val palette = Palettes.byId(paletteId)
    // Publish the palette before any child reads it.
    remember(palette) {
        ThemeState.palette = palette
        palette
    }
    val strings = remember(language) { AppStringsProvider.get(language) }
    CompositionLocalProvider(
        LocalLayoutDirection provides if (language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        LocalStrings provides strings
    ) {
        MaterialTheme(
            colorScheme = schemeFor(palette),
            typography = Typography,
            shapes = AdShieldShapes,
            content = content
        )
    }
}
