package com.checkit.domain

import com.checkit.domain.nested.NestedFontFamily
import kotlin.test.Test
import kotlin.test.assertEquals

class NestedFontFamilyTest {

    @Test
    fun entriesKeepAppendOnlyPickerOrder() {
        assertEquals(
            listOf(
                NestedFontFamily.Default,
                NestedFontFamily.Serif,
                NestedFontFamily.Mono,
                NestedFontFamily.Hand
            ),
            NestedFontFamily.entries
        )
    }

    @Test
    fun persistedNameRoundTripsEveryEntry() {
        NestedFontFamily.entries.forEach { family ->
            assertEquals(family, NestedFontFamily.valueOf(family.name))
            assertEquals(family, NestedFontFamily.fromName(family.name))
        }
    }

    @Test
    fun unknownOrMissingNameFallsBackToDefault() {
        assertEquals(NestedFontFamily.Default, NestedFontFamily.fromName(null))
        assertEquals(NestedFontFamily.Default, NestedFontFamily.fromName(""))
        assertEquals(NestedFontFamily.Default, NestedFontFamily.fromName("monospaced"))
        assertEquals(NestedFontFamily.Default, NestedFontFamily.fromName("Unknown"))
        assertEquals(NestedFontFamily.Default, NestedFontFamily.fromName("serif"))
    }
}
