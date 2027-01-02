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
 * theme; the other options use Apple Books-inspired reading colors and
 * override the app color scheme inside the nested editor.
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

    fun displayName(): String = when (this) {
        Default -> "Default"
        Paper -> "Paper"
        Sepia -> "Sepia"
        White -> "White"
        Gray -> "Gray"
        DarkPaper -> "Dark paper"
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

internal data class NestedReadingPalette(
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

internal fun NestedReadingTheme.palette(): NestedReadingPalette? = when (this) {
    NestedReadingTheme.Default -> null
    // Apple Books Paper (light): neutral page, warm-black ink.
    NestedReadingTheme.Paper -> NestedReadingPalette(
        canvas = Color(0xFFEEEDED),
        surfaceVariant = Color(0xFFE3E1E1),
        ink = Color(0xFF201C1C),
        mutedInk = Color(0xFF6D6969),
        outline = Color(0xFFCFCCCC),
        primary = Color(0xFF3F6485),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD9E4ED),
        onPrimaryContainer = Color(0xFF1B3245),
        isDark = false,
    )
    // Apple Books Calm (light): warm beige.
    NestedReadingTheme.Sepia -> NestedReadingPalette(
        canvas = Color(0xFFF1E2C9),
        surfaceVariant = Color(0xFFE5D3B5),
        ink = Color(0xFF372D24),
        mutedInk = Color(0xFF6F6252),
        outline = Color(0xFFCCBEA8),
        primary = Color(0xFF85542A),
        onPrimary = Color(0xFFFFF8F0),
        primaryContainer = Color(0xFFDFC8A3),
        onPrimaryContainer = Color(0xFF362613),
        isDark = false,
    )
    // Apple Books Original (light): clean white with black ink.
    NestedReadingTheme.White -> NestedReadingPalette(
        canvas = Color(0xFFFFFFFF),
        surfaceVariant = Color(0xFFF0F0F0),
        ink = Color(0xFF000000),
        mutedInk = Color(0xFF5F5F5F),
        outline = Color(0xFFDADADA),
        primary = Color(0xFF3A5F85),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD9E6F2),
        onPrimaryContainer = Color(0xFF1E344A),
        isDark = false,
    )
    // Apple Books Quiet: dark gray page with soft light ink.
    NestedReadingTheme.Gray -> NestedReadingPalette(
        canvas = Color(0xFF4A4A4D),
        surfaceVariant = Color(0xFF555559),
        ink = Color(0xFFEBEBF5),
        mutedInk = Color(0xFFBCBCC6),
        outline = Color(0xFF6A6A6F),
        primary = Color(0xFF9CC1EA),
        onPrimary = Color(0xFF132233),
        primaryContainer = Color(0xFF31485C),
        onPrimaryContainer = Color(0xFFD7E7F7),
        isDark = true,
    )
    // Apple Books Focus (dark): warm near-black paper.
    NestedReadingTheme.DarkPaper -> NestedReadingPalette(
        canvas = Color(0xFF18160C),
        surfaceVariant = Color(0xFF2A2618),
        ink = Color(0xFFFFF9EB),
        mutedInk = Color(0xFFB5B0A2),
        outline = Color(0xFF464339),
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
