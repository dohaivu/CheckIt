package com.checkit.ui.nested

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals

class NestedReadingThemeTest {
    @Test
    fun codesRoundTripForEveryTheme() {
        NestedReadingTheme.entries.forEach { theme ->
            assertEquals(theme, NestedReadingTheme.fromCode(theme.code))
        }
    }

    @Test
    fun unknownOrMissingCodeFallsBackToDefault() {
        assertEquals(NestedReadingTheme.Default, NestedReadingTheme.fromCode("unknown"))
        assertEquals(NestedReadingTheme.Default, NestedReadingTheme.fromCode(""))
    }

    @Test
    fun nonDefaultThemesMatchAppleBooksPageColors() {
        val expected = mapOf(
            NestedReadingTheme.Paper to (Color(0xFFEEEDED) to Color(0xFF201C1C)),
            NestedReadingTheme.Sepia to (Color(0xFFF1E2C9) to Color(0xFF372D24)),
            NestedReadingTheme.White to (Color(0xFFFFFFFF) to Color(0xFF000000)),
            NestedReadingTheme.Gray to (Color(0xFF4A4A4D) to Color(0xFFEBEBF5)),
            NestedReadingTheme.DarkPaper to (Color(0xFF18160C) to Color(0xFFFFF9EB)),
        )

        assertEquals(null, NestedReadingTheme.Default.palette())
        NestedReadingTheme.entries.forEach { theme ->
            if (theme != NestedReadingTheme.Default) {
                val palette = requireNotNull(theme.palette())
                val (canvas, ink) = requireNotNull(expected[theme])
                assertEquals(canvas, palette.canvas, "$theme canvas")
                assertEquals(ink, palette.ink, "$theme ink")
            }
        }
    }

    @Test
    fun grayUsesDarkQuietPaletteAndDarkPaperUsesDarkFocusPalette() {
        assertEquals(true, NestedReadingTheme.Gray.palette()?.isDark)
        assertEquals(true, NestedReadingTheme.DarkPaper.palette()?.isDark)
        listOf(
            NestedReadingTheme.Paper,
            NestedReadingTheme.Sepia,
            NestedReadingTheme.White,
        ).forEach { theme ->
            assertEquals(false, theme.palette()?.isDark, "$theme should stay light")
        }
    }
}
