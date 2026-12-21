package com.checkit.ui.nested

import com.checkit.ui.components.clampTextToMaxLength
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NestedTextEditorLogicTest {

    @Test
    fun dirtyIgnoresOuterWhitespace() {
        assertFalse(nestedTextIsDirty("hello", "hello"))
        assertFalse(nestedTextIsDirty("  hello\n", "hello  "))
        assertFalse(nestedTextIsDirty("   ", ""))
        assertTrue(nestedTextIsDirty("hello", "hello!"))
        assertTrue(nestedTextIsDirty("new", ""))
    }

    @Test
    fun clampKeepsTextWithinLimit() {
        assertEquals("abc", clampTextToMaxLength("abc", 5))
        assertEquals("abcde", clampTextToMaxLength("abcdef", 5))
    }

    @Test
    fun clampHandlesEmptyAndNonPositiveLimits() {
        assertEquals("", clampTextToMaxLength("abc", 0))
        assertEquals("", clampTextToMaxLength("abc", -1))
        assertEquals("", clampTextToMaxLength("", 5))
    }

    @Test
    fun clampDoesNotSplitSurrogatePair() {
        val text = "a\uD83D\uDE00b"
        assertEquals("a", clampTextToMaxLength(text, 2))
        assertEquals("a\uD83D\uDE00", clampTextToMaxLength(text, 3))
        assertEquals(text, clampTextToMaxLength(text, 4))

        val truncated = clampTextToMaxLength(text, 2)
        assertFalse(truncated.last().isHighSurrogate())
    }

    @Test
    fun charLimitFormattingGroupsThousands() {
        assertEquals("999", formatCharLimit(999))
        assertEquals("5,000", formatCharLimit(5_000))
        assertEquals("1,200", formatCharLimit(1_200))
    }
}
