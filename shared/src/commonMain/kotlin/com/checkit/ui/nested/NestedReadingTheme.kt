package com.checkit.ui.nested

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color

/**
 * Reading palette for the nested outline workspace. `Default` follows the app
 * theme; every other option provides its own paper-like light palette and
 * overrides dark mode inside the nested editor.
 */
enum class NestedReadingTheme {
    Default,
    Paper,
    Sepia,
    White,
    Gray,
    DarkPaper;

    val code: String
        get() = when (this) {
            Default -> "default"
            Paper -> "paper"
            Sepia -> "sepia"
            White -> "white"
            Gray -> "gray"
            DarkPaper -> "dark_paper"
        }

    companion object {
        fun fromCode(code: String): NestedReadingTheme = when (code) {
            "paper" -> Paper
            "sepia" -> Sepia
            "white" -> White
            "gray" -> Gray
            "dark_paper" -> DarkPaper
            else -> Default
        }
    }
}

private data class NestedReadingPalette(
    val canvas: Color,
    val surfaceVariant: Color,
    val ink: Color,
    val mutedInk: Color,
    val outline: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val isDark: Boolean,
)

private fun NestedReadingTheme.palette(): NestedReadingPalette? = when (this) {
    NestedReadingTheme.Default -> null
    NestedReadingTheme.Paper -> NestedReadingPalette(
        canvas = Color(0xFFF7F3EA),
        surfaceVariant = Color(0xFFEFE8DA),
        ink = Color(0xFF2E2A26),
        mutedInk = Color(0xFF6F665B),
        outline = Color(0xFFD6CCBB),
        primary = Color(0xFF8A5A2B),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFEAD9C0),
        onPrimaryContainer = Color(0xFF3A2A18),
        isDark = false,
    )
    NestedReadingTheme.Sepia -> NestedReadingPalette(
        canvas = Color(0xFFF0E4CE),
        surfaceVariant = Color(0xFFE4D4B7),
        ink = Color(0xFF3A2E20),
        mutedInk = Color(0xFF705F48),
        outline = Color(0xFFCBB897),
        primary = Color(0xFF85542A),
        onPrimary = Color(0xFFFFF8F0),
        primaryContainer = Color(0xFFE0C9A4),
        onPrimaryContainer = Color(0xFF382814),
        isDark = false,
    )
    NestedReadingTheme.White -> NestedReadingPalette(
        canvas = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFF0F0F0),
        ink = Color(0xFF1D1D1D),
        mutedInk = Color(0xFF5F5F5F),
        outline = Color(0xFFDADADA),
        primary = Color(0xFF3A5F85),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD9E6F2),
        onPrimaryContainer = Color(0xFF1E344A),
        isDark = false,
    )
    NestedReadingTheme.Gray -> NestedReadingPalette(
        canvas = Color(0xFFECEFF1),
        surfaceVariant = Color(0xFFE0E5E9),
        ink = Color(0xFF20262B),
        mutedInk = Color(0xFF5B656E),
        outline = Color(0xFFC8D0D6),
        primary = Color(0xFF3B5F7C),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD6E2EC),
        onPrimaryContainer = Color(0xFF1C3040),
        isDark = false,
    )
    NestedReadingTheme.DarkPaper -> NestedReadingPalette(
        canvas = Color(0xFF1E1B17),
        surfaceVariant = Color(0xFF2C2721),
        ink = Color(0xFFE8E1D5),
        mutedInk = Color(0xFFB3A896),
        outline = Color(0xFF4A4238),
        primary = Color(0xFFD9A86C),
        onPrimary = Color(0xFF2A1C0C),
        primaryContainer = Color(0xFF4A3824),
        onPrimaryContainer = Color(0xFFF4E2CA),
        isDark = true,
    )
}

private fun NestedReadingPalette.toColorScheme(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = primary,
        onSecondary = onPrimary,
        secondaryContainer = primaryContainer,
        onSecondaryContainer = onPrimaryContainer,
        tertiary = primary,
        onTertiary = onPrimary,
        background = canvas,
        onBackground = ink,
        surface = canvas,
        onSurface = ink,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = mutedInk,
        outline = outline,
        outlineVariant = outline,
        surfaceTint = primary,
        surfaceContainerLow = canvas,
        surfaceContainer = canvas,
        surfaceContainerHigh = surfaceVariant,
    )
}

/** Applies the selected nested reading palette while keeping the rest of the app untouched. */
@Composable
internal fun ProvideNestedReadingTheme(
    theme: NestedReadingTheme,
    content: @Composable () -> Unit,
) {
    val palette = theme.palette()
    if (palette == null) {
        content()
        return
    }
    val scheme = remember(theme) { palette.toColorScheme() }
    MaterialTheme(colorScheme = scheme, content = content)
}
