package com.checkit.ui.nested

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NestedNotePreviewOptionsTest {

    @Test
    fun optionsCoverNoneUnlimitedAndLineCounts() {
        assertTrue(NestedNotePreviewNone in NestedNotePreviewOptions)
        assertTrue(NestedNotePreviewUnlimited in NestedNotePreviewOptions)
        assertTrue(2 in NestedNotePreviewOptions)
        // None leads, unlimited trails: the menu reads as a scale.
        assertEquals(NestedNotePreviewNone, NestedNotePreviewOptions.first())
        assertEquals(NestedNotePreviewUnlimited, NestedNotePreviewOptions.last())
    }

    @Test
    fun fullLabelsDistinguishTheTwoSpecials() {
        assertEquals("None", nestedNotePreviewLabel(NestedNotePreviewNone))
        assertEquals("Unlimited", nestedNotePreviewLabel(NestedNotePreviewUnlimited))
        assertEquals("1 line", nestedNotePreviewLabel(1))
        assertEquals("3 lines", nestedNotePreviewLabel(3))
    }

    @Test
    fun compactLabelsFitChipsAndTheBar() {
        assertEquals("None", nestedNotePreviewCompactLabel(NestedNotePreviewNone))
        assertEquals("∞", nestedNotePreviewCompactLabel(NestedNotePreviewUnlimited))
        assertEquals("7", nestedNotePreviewCompactLabel(7))
    }

    @Test
    fun unlimitedIsTheOnlyUnboundedCap() {
        assertEquals(Int.MAX_VALUE, nestedNotePreviewMaxLines(NestedNotePreviewUnlimited))
        assertEquals(1, nestedNotePreviewMaxLines(1))
        assertEquals(20, nestedNotePreviewMaxLines(20))
    }
}
