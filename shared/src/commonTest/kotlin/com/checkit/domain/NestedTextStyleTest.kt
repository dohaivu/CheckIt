package com.checkit.domain

import com.checkit.domain.nested.NestedTextStyle
import com.checkit.domain.nested.NestedTextStyleFlag
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NestedTextStyleTest {

    @Test
    fun normalEncodesAsNormal() {
        assertEquals("normal", NestedTextStyle.Normal.encode())
        assertTrue(NestedTextStyle.Normal.isNormal)
        assertEquals(NestedTextStyle.Normal, NestedTextStyle.parse("normal"))
    }

    @Test
    fun encodeUsesCanonicalOrderAndParseRoundTripsEveryCombination() {
        val flags = NestedTextStyleFlag.entries
        for (mask in 0 until (1 shl flags.size)) {
            var style = NestedTextStyle.Normal
            flags.forEachIndexed { index, flag ->
                if (mask and (1 shl index) != 0) style = style.toggled(flag)
            }
            assertEquals(style, NestedTextStyle.parse(style.encode()))
        }

        assertEquals(
            "bold+italic+monospaced+strikethrough+underline",
            NestedTextStyle(
                bold = true,
                italic = true,
                monospaced = true,
                strikethrough = true,
                underline = true
            ).encode()
        )
    }

    @Test
    fun parseCanonicalizesOrderAndIgnoresUnknownTokens() {
        assertEquals(
            NestedTextStyle(bold = true, italic = true),
            NestedTextStyle.parse("italic + bold + unknown")
        )
        assertEquals(NestedTextStyle.Normal, NestedTextStyle.parse(null))
        assertEquals(NestedTextStyle.Normal, NestedTextStyle.parse(""))
    }

    @Test
    fun legacyPascalCaseValuesResetToNormal() {
        listOf(
            "Title",
            "Heading",
            "Subheading",
            "Body",
            "Italic",
            "Caption",
            "Monostyled",
            "Header"
        ).forEach { legacy ->
            assertEquals(NestedTextStyle.Normal, NestedTextStyle.parse(legacy), legacy)
        }
    }

    @Test
    fun togglingFlagsCombinesAndPreservesOthers() {
        val boldItalic = NestedTextStyle.Normal.toggled(NestedTextStyleFlag.Bold).toggled(NestedTextStyleFlag.Italic)
        assertTrue(boldItalic.bold)
        assertTrue(boldItalic.italic)
        assertFalse(boldItalic.monospaced)

        val italicOnly = boldItalic.toggled(NestedTextStyleFlag.Bold)
        assertFalse(italicOnly.bold)
        assertTrue(italicOnly.italic)
    }
}
