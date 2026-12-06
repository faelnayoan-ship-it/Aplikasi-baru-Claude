package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/**
 * A complete colour palette for the app. Names of the old constants (Navy*, Emerald*) are kept as
 * aliases below so that every screen picks up the active palette automatically.
 */
@Immutable
data class AdShieldPalette(
    val id: String,
    val displayName: String,
    val bgDeep: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val border: Color,
    val primary: Color,
    val bright: Color,
    val container: Color,
    val onContainer: Color,
    val accent: Color
)

object Palettes {
    val RoyalViolet = AdShieldPalette(
        id = "ROYAL_VIOLET", displayName = "Royal Violet",
        bgDeep = Color(0xFF0B0716), surface = Color(0xFF150F2A), surfaceVariant = Color(0xFF1F1740),
        border = Color(0xFF33285F), primary = Color(0xFF8B5CF6), bright = Color(0xFFC4B5FD),
        container = Color(0xFF3B1F7A), onContainer = Color(0xFFEDE9FE), accent = Color(0xFFF5C26B)
    )
    val EmeraldNight = AdShieldPalette(
        id = "EMERALD_NIGHT", displayName = "Emerald Night",
        bgDeep = Color(0xFF070D1F), surface = Color(0xFF0F1833), surfaceVariant = Color(0xFF162246),
        border = Color(0xFF233361), primary = Color(0xFF10B981), bright = Color(0xFF34D399),
        container = Color(0xFF064E3B), onContainer = Color(0xFFA7F3D0), accent = Color(0xFF38BDF8)
    )
    val OceanBlue = AdShieldPalette(
        id = "OCEAN_BLUE", displayName = "Ocean Blue",
        bgDeep = Color(0xFF06101F), surface = Color(0xFF0C1B33), surfaceVariant = Color(0xFF12274A),
        border = Color(0xFF1E3A66), primary = Color(0xFF3B82F6), bright = Color(0xFF93C5FD),
        container = Color(0xFF123A78), onContainer = Color(0xFFDBEAFE), accent = Color(0xFF22D3EE)
    )
    val SunsetGold = AdShieldPalette(
        id = "SUNSET_GOLD", displayName = "Sunset Gold",
        bgDeep = Color(0xFF120C06), surface = Color(0xFF1D140A), surfaceVariant = Color(0xFF2A1D0F),
        border = Color(0xFF4A3418), primary = Color(0xFFF59E0B), bright = Color(0xFFFCD34D),
        container = Color(0xFF5B3A06), onContainer = Color(0xFFFEF3C7), accent = Color(0xFFFB7185)
    )
    val RoseQuartz = AdShieldPalette(
        id = "ROSE_QUARTZ", displayName = "Rose Quartz",
        bgDeep = Color(0xFF14060D), surface = Color(0xFF200B16), surfaceVariant = Color(0xFF2E1122),
        border = Color(0xFF4F1D3A), primary = Color(0xFFEC4899), bright = Color(0xFFF9A8D4),
        container = Color(0xFF6B1B45), onContainer = Color(0xFFFCE7F3), accent = Color(0xFFFBBF24)
    )
    val NeonCyan = AdShieldPalette(
        id = "NEON_CYAN", displayName = "Neon Cyan",
        bgDeep = Color(0xFF04141A), surface = Color(0xFF082229), surfaceVariant = Color(0xFF0D323C),
        border = Color(0xFF14505E), primary = Color(0xFF06B6D4), bright = Color(0xFF67E8F9),
        container = Color(0xFF0E4B57), onContainer = Color(0xFFCFFAFE), accent = Color(0xFFA3E635)
    )

    val all: List<AdShieldPalette> = listOf(RoyalViolet, EmeraldNight, OceanBlue, SunsetGold, RoseQuartz, NeonCyan)

    fun byId(id: String?): AdShieldPalette = all.firstOrNull { it.id == id } ?: RoyalViolet
}

/** Global, observable holder of the active palette. Reading it inside composition subscribes to changes. */
object ThemeState {
    var palette: AdShieldPalette by mutableStateOf(Palettes.RoyalViolet)
}

// ---- Dynamic aliases (keep old names so existing screens keep compiling) ----
val NavyDeep: Color get() = ThemeState.palette.bgDeep
val NavySurface: Color get() = ThemeState.palette.surface
val NavySurfaceVariant: Color get() = ThemeState.palette.surfaceVariant
val NavyCardBorder: Color get() = ThemeState.palette.border

val EmeraldPrimary: Color get() = ThemeState.palette.primary
val EmeraldBright: Color get() = ThemeState.palette.bright
val EmeraldContainer: Color get() = ThemeState.palette.container
val EmeraldOnContainer: Color get() = ThemeState.palette.onContainer
val AccentGold: Color get() = ThemeState.palette.accent

// ---- Semantic colours (palette independent) ----
val CyanInfo = Color(0xFF38BDF8)
val AmberWarning = Color(0xFFF59E0B)
val AmberContainer = Color(0xFF451A03)
val CoralBlocked = Color(0xFFF43F5E)
val CoralContainer = Color(0xFF4C0519)

val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFFA5B0C5)
val TextMuted = Color(0xFF6B7690)
