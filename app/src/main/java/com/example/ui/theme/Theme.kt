package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

// Reader display and slide direction modes
enum class ReaderMode(val displayName: String, val description: String) {
    STANDARD("Standard (LTR)", "Traditional left-to-right pages progress"),
    MANGA("Manga (RTL)", "Right-to-left page order matching Japanese Manga"),
    WEBTOON("Webtoon Scroll", "Continuous vertical downward page strip layout")
}

// Page turning interaction configurations
enum class PageTurnMode(val displayName: String) {
    BOTH("Swipe & Margin Tap"),
    SWIPE_ONLY("Swipe Only"),
    TAP_ONLY("Margin Tap Only")
}

// Reader feedback progress view styles
enum class ReaderProgressMode(val displayName: String, val description: String) {
    SCRUB_BAR("Scrub Bar", "Analog interactive sliding timeline"),
    THUMBNAILS("Thumbnails", "Traditional preview series strips"),
    STEPS("Buttons", "Normal start-previous-next-last step buttons")
}

// Reader font face styles
enum class ReaderFont(val displayName: String) {
    SANS_SERIF("Sans Serif"),
    SERIF("Classic Serif"),
    MONOSPACE("Developer Mono"),
    CURSIVE("Cursive / Playful"),
    CONDENSED("Condensed Sans"),
    LIGHT("Light Elegant"),
    MEDIUM("Medium Solid"),
    CASUAL("Casual Friendly"),
    SERIF_MONO("Classic Serif Monospace"),
    SLATE_BOLD("Slate Bold"),
    GEORGIA_LIKE("Georgia Book"),
    TIMES_LIKE("Times Roman")
}

// Page transition transition effects
enum class PageTransitionMode(val displayName: String, val description: String) {
    SLIDE("Slide", "Default standard page sliding transition"),
    FADE("Fade", "Smooth cross-fade blending between pages")
}

// Fully integrated responsive Material color themes
enum class ComicTheme(
    val displayName: String,
    val background: Color,
    val surface: Color,
    val container: Color,
    val primary: Color,
    val secondary: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val isDark: Boolean
) {
    MINIMAL_DARK(
        displayName = "Clean Minimalism (Dark)",
        background = Color(0xFF121212),
        surface = Color(0xFF1C1B1F),
        container = Color(0xFF2B2930),
        primary = Color(0xFFD0BCFF),
        secondary = Color(0xFFCAC4D0),
        textPrimary = Color(0xFFFFFFFF),
        textSecondary = Color(0xFFCAC4D0),
        isDark = true
    ),
    MINIMAL_LIGHT(
        displayName = "E-Ink (Light)",
        background = Color(0xFFFBFBF9),
        surface = Color(0xFFF3F3EF),
        container = Color(0xFFE5E5DF),
        primary = Color(0xFF6750A4),
        secondary = Color(0xFF625B71),
        textPrimary = Color(0xFF1C1B1F),
        textSecondary = Color(0xFF49454F),
        isDark = false
    ),
    AMOLED_BLACK(
        displayName = "Amoled Black 🌌",
        background = Color(0xFF000000),
        surface = Color(0xFF111111),
        container = Color(0xFF222222),
        primary = Color(0xFFD0BCFF),
        secondary = Color(0xFFB5A4DB),
        textPrimary = Color(0xFFFFFFFF),
        textSecondary = Color(0xFF918A99),
        isDark = true
    ),
    MIDNIGHT_VIOLET(
        displayName = "Midnight Violet 🔮",
        background = Color(0xFF0B0914),
        surface = Color(0xFF161224),
        container = Color(0xFF221F3B),
        primary = Color(0xFFD5C3FF),
        secondary = Color(0xFFA197C4),
        textPrimary = Color(0xFFEDE8FF),
        textSecondary = Color(0xFF8B83A8),
        isDark = true
    ),
    CYBERPUNK_GREEN(
        displayName = "Matrix Green 👽",
        background = Color(0xFF020704),
        surface = Color(0xFF07140B),
        container = Color(0xFF0D2514),
        primary = Color(0xFF39FF14),
        secondary = Color(0xFF00E5FF),
        textPrimary = Color(0xFFD9FFD6),
        textSecondary = Color(0xFF63A06B),
        isDark = true
    ),
    CUTE_PAWS(
        displayName = "Cute Animals 🐾",
        background = Color(0xFFFFFDF5),
        surface = Color(0xFFFFF5E1),
        container = Color(0xFFFFEAC1),
        primary = Color(0xFFFF8A8A),
        secondary = Color(0xFFFFB74D),
        textPrimary = Color(0xFF5D4037),
        textSecondary = Color(0xFF8D6E63),
        isDark = false
    ),
    RETRO_ARCADE(
        displayName = "Retro Arcade 🕹️",
        background = Color(0xFF0F051D),
        surface = Color(0xFF1C003D),
        container = Color(0xFF320070),
        primary = Color(0xFFFF007F),
        secondary = Color(0xFF00F0FF),
        textPrimary = Color(0xFFFFFFFF),
        textSecondary = Color(0xFFB599FF),
        isDark = true
    ),
    FOREST_DUSK(
        displayName = "Forest Dusk 🌲",
        background = Color(0xFF0D1410),
        surface = Color(0xFF17241D),
        container = Color(0xFF23362B),
        primary = Color(0xFF4CAF50),
        secondary = Color(0xFF81C784),
        textPrimary = Color(0xFFE8F5E9),
        textSecondary = Color(0xFF9E9E9E),
        isDark = true
    ),
    SOLARIZE_DARK(
        displayName = "Solarized Dark ☀️",
        background = Color(0xFF002B36),
        surface = Color(0xFF073642),
        container = Color(0xFF586E75),
        primary = Color(0xFF268BD2),
        secondary = Color(0xFF2AA198),
        textPrimary = Color(0xFF93A1A1),
        textSecondary = Color(0xFF586E75),
        isDark = true
    ),
    SOLARIZE_LIGHT(
        displayName = "Solarized Light 💡",
        background = Color(0xFFFDF6E3),
        surface = Color(0xFFEEE8D5),
        container = Color(0xFF93A1A1),
        primary = Color(0xFFB58900),
        secondary = Color(0xFF859900),
        textPrimary = Color(0xFF586E75),
        textSecondary = Color(0xFF93A1A1),
        isDark = false
    ),
    COZY_COFFEE(
        displayName = "Cozy Espresso ☕",
        background = Color(0xFF2B2019),
        surface = Color(0xFF3D2D24),
        container = Color(0xFF523D32),
        primary = Color(0xFFD7CCC8),
        secondary = Color(0xFFBCAAA4),
        textPrimary = Color(0xFFEFEBE9),
        textSecondary = Color(0xFF8D6E63),
        isDark = true
    ),
    SAKURA_BLOSSOM(
        displayName = "Sakura Blossom 🌸",
        background = Color(0xFFFFF5F7),
        surface = Color(0xFFFFE4E8),
        container = Color(0xFFFFC0CB),
        primary = Color(0xFFE91E63),
        secondary = Color(0xFFF48FB1),
        textPrimary = Color(0xFF4A148C),
        textSecondary = Color(0xFF880E4F),
        isDark = false
    ),
    OCEAN_DEPTHS(
        displayName = "Ocean Depths 🐙",
        background = Color(0xFF000F1A),
        surface = Color(0xFF001F33),
        container = Color(0xFF003355),
        primary = Color(0xFF00E5FF),
        secondary = Color(0xFF00B0FF),
        textPrimary = Color(0xFFE0F7FA),
        textSecondary = Color(0xFF4DD0E1),
        isDark = true
    ),
    TOXIC_WASTE(
        displayName = "Toxic Waste ☣️",
        background = Color(0xFF151815),
        surface = Color(0xFF222822),
        container = Color(0xFF333C33),
        primary = Color(0xFF7FFF00),
        secondary = Color(0xFFADFF2F),
        textPrimary = Color(0xFFE5FFE5),
        textSecondary = Color(0xFF709070),
        isDark = true
    ),
    ROYAL_GOLD(
        displayName = "Royal Velvet 👑",
        background = Color(0xFF1E0A2D),
        surface = Color(0xFF301047),
        container = Color(0xFF4A1E6C),
        primary = Color(0xFFFFD700),
        secondary = Color(0xFFFFDF70),
        textPrimary = Color(0xFFF3E5F5),
        textSecondary = Color(0xFFB39DDB),
        isDark = true
    ),
    MONOCHROME_SLATE(
        displayName = "Monochrome Slate 🏁",
        background = Color(0xFFF1F1F3),
        surface = Color(0xFFDEDFE4),
        container = Color(0xFFC4C5CA),
        primary = Color(0xFF2D3139),
        secondary = Color(0xFF4D5360),
        textPrimary = Color(0xFF1B1D21),
        textSecondary = Color(0xFF676E7E),
        isDark = false
    )
}

val LocalThemeColors = staticCompositionLocalOf { ComicTheme.MINIMAL_DARK }
val LocalThemeFont = staticCompositionLocalOf { ReaderFont.SANS_SERIF }

@Composable
fun MyApplicationTheme(
    theme: ComicTheme = ComicTheme.MINIMAL_DARK,
    font: ReaderFont = ReaderFont.SANS_SERIF,
    content: @Composable () -> Unit,
) {
    val m3ColorScheme = if (theme.isDark) {
        darkColorScheme(
            primary = theme.primary,
            secondary = theme.secondary,
            background = theme.background,
            surface = theme.surface,
            surfaceVariant = theme.container,
            onBackground = theme.textPrimary,
            onSurface = theme.textPrimary,
            onSurfaceVariant = theme.textSecondary
        )
    } else {
        lightColorScheme(
            primary = theme.primary,
            secondary = theme.secondary,
            background = theme.background,
            surface = theme.surface,
            surfaceVariant = theme.container,
            onBackground = theme.textPrimary,
            onSurface = theme.textPrimary,
            onSurfaceVariant = theme.textSecondary
        )
    }

    CompositionLocalProvider(
        LocalThemeColors provides theme,
        LocalThemeFont provides font
    ) {
        MaterialTheme(
            colorScheme = m3ColorScheme,
            typography = getCustomTypography(font),
            content = content
        )
    }
}

