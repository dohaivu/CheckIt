package com.checkit.domain

import com.checkit.domain.nested.nestedItemTextsFromPastedLines
import kotlin.test.Test
import kotlin.test.assertEquals

/** Rules for turning pasted plain text into child item text. */
class NestedPastedLinesTest {

    @Test
    fun splitsTrimmedNonBlankLines() {
        val text = "  Milk  \n\n  Eggs\nBread  \n"

        assertEquals(
            listOf("Milk", "Eggs", "Bread"),
            nestedItemTextsFromPastedLines(text)
        )
    }

    @Test
    fun handlesWindowsAndClassicMacLineEndings() {
        assertEquals(
            listOf("One", "Two", "Three"),
            nestedItemTextsFromPastedLines("One\r\nTwo\rThree")
        )
    }

    @Test
    fun stripsBulletMarkers() {
        val text = "- Milk\n* Eggs\n+ Bread\n• Jam\n‣ Tea"

        assertEquals(
            listOf("Milk", "Eggs", "Bread", "Jam", "Tea"),
            nestedItemTextsFromPastedLines(text)
        )
    }

    @Test
    fun stripsOrderedMarkers() {
        val text = "1. Milk\n2) Eggs\n10. Bread"

        assertEquals(
            listOf("Milk", "Eggs", "Bread"),
            nestedItemTextsFromPastedLines(text)
        )
    }

    @Test
    fun stripsIndentedMarkersAfterTrimming() {
        assertEquals(
            listOf("Nested child"),
            nestedItemTextsFromPastedLines("    - Nested child")
        )
    }

    @Test
    fun keepsTextWhoseMarkerHasNoTrailingSpace() {
        val text = "-foo\n1.5 cups\n2)bar"

        assertEquals(
            listOf("-foo", "1.5 cups", "2)bar"),
            nestedItemTextsFromPastedLines(text)
        )
    }

    @Test
    fun dropsMarkerOnlyLines() {
        assertEquals(
            listOf("Real"),
            nestedItemTextsFromPastedLines("-\n*\n1.\n2)\nReal")
        )
    }

    @Test
    fun blankAndMarkerOnlyInputYieldsNothing() {
        assertEquals(emptyList(), nestedItemTextsFromPastedLines(""))
        assertEquals(emptyList(), nestedItemTextsFromPastedLines(" \n\t\n- \n"))
    }
}
