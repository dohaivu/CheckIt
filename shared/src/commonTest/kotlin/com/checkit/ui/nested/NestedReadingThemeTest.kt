package com.checkit.ui.nested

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
}
