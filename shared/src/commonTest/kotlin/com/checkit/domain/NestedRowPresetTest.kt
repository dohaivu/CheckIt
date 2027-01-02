package com.checkit.domain

import com.checkit.domain.nested.GuideDot
import com.checkit.domain.nested.NestedBlockKind
import com.checkit.domain.nested.NestedBorderShape
import com.checkit.domain.nested.NestedBorderStyle
import com.checkit.domain.nested.NestedBorderWidth
import com.checkit.domain.nested.NestedCalloutStyle
import com.checkit.domain.nested.NestedColorToken
import com.checkit.domain.nested.NestedFontFamily
import com.checkit.domain.nested.NestedGuideStyle
import com.checkit.domain.nested.NestedListItem
import com.checkit.domain.nested.NestedRowPreset
import com.checkit.domain.nested.NestedTextSize
import com.checkit.domain.nested.NestedTextStyle
import com.checkit.domain.nested.applyTo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NestedRowPresetTest {

    private fun item(
        text: String = "Heading",
        guideDot: String? = null
    ) = NestedListItem(
        id = "item-1",
        documentId = "doc-1",
        position = 0,
        text = text,
        note = "note",
        label = "label",
        checkboxEnabled = true,
        checked = true,
        block = NestedBlockKind.Quote,
        textStyle = NestedTextStyle(bold = true, italic = true, underline = true),
        textSize = NestedTextSize.Huge,
        fontFamily = NestedFontFamily.Hand,
        textColor = NestedColorToken.Red,
        backgroundColor = NestedColorToken.Blue,
        borderShape = NestedBorderShape.Pill,
        borderStyle = NestedBorderStyle.Dashed,
        borderColor = NestedColorToken.Green,
        borderWidth = NestedBorderWidth.Thick,
        callout = NestedCalloutStyle.Warning,
        calloutTitle = "Warning",
        calloutIcon = "warning",
        guideDot = guideDot,
        guideDotColor = NestedColorToken.Purple,
        guideStyle = NestedGuideStyle.Dashed,
        createdAtMillis = 1L,
        updatedAtMillis = 2L
    )

    @Test
    fun titlePresetAppliesMatrixAndClearsOtherOverrides() {
        val result = NestedRowPreset.Title.applyTo(item())

        assertEquals(NestedBlockKind.Outline, result.block)
        assertEquals(NestedFontFamily.Serif, result.fontFamily)
        assertEquals(NestedTextSize.Large, result.textSize)
        assertEquals(NestedBorderStyle.Underline, result.borderStyle)
        assertEquals(GuideDot.NoDot, result.guideDot)
        assertEquals(NestedTextStyle.Normal, result.textStyle)
        assertEquals(NestedCalloutStyle.None, result.callout)
        assertNull(result.calloutTitle)
        assertNull(result.calloutIcon)
        assertEquals(NestedColorToken.Default, result.textColor)
        assertEquals(NestedBorderShape.Rounded, result.borderShape)
        assertEquals(NestedColorToken.Default, result.borderColor)
        assertNull(result.borderWidth)
        assertNull(result.guideDotColor)
        assertEquals(NestedGuideStyle.Solid, result.guideStyle)
    }

    @Test
    fun bannerPresetAppliesMatrix() {
        val result = NestedRowPreset.Banner.applyTo(item())

        assertEquals(NestedBlockKind.Outline, result.block)
        assertEquals(NestedFontFamily.Hand, result.fontFamily)
        assertEquals(NestedTextSize.Medium, result.textSize)
        assertEquals(NestedBorderStyle.WashiTape, result.borderStyle)
        assertEquals(GuideDot.NoDot, result.guideDot)
    }

    @Test
    fun highlightPresetKeepsCurrentGuideDot() {
        val result = NestedRowPreset.Highlight.applyTo(item(guideDot = "🔥"))

        assertEquals(NestedBlockKind.Outline, result.block)
        assertEquals(NestedFontFamily.Default, result.fontFamily)
        assertEquals(NestedTextSize.Normal, result.textSize)
        assertEquals(NestedBorderStyle.Highlighter, result.borderStyle)
        assertEquals("🔥", result.guideDot)
        assertEquals(NestedColorToken.Purple, result.guideDotColor)
        assertEquals(NestedGuideStyle.Dashed, result.guideStyle)
    }

    @Test
    fun boxedNotePresetAppliesMatrixAndKeepsCurrentGuideDot() {
        val result = NestedRowPreset.BoxedNote.applyTo(item(guideDot = GuideDot.NoDot))

        assertEquals(NestedBlockKind.Outline, result.block)
        assertEquals(NestedFontFamily.Default, result.fontFamily)
        assertEquals(NestedTextSize.Normal, result.textSize)
        assertEquals(NestedBorderStyle.SketchBox, result.borderStyle)
        assertEquals(GuideDot.NoDot, result.guideDot)
    }

    @Test
    fun logPresetAppliesMatrixAndKeepsCurrentGuideDot() {
        val result = NestedRowPreset.Log.applyTo(item(guideDot = "stamp"))

        assertEquals(NestedBlockKind.Outline, result.block)
        assertEquals(NestedFontFamily.Mono, result.fontFamily)
        assertEquals(NestedTextSize.Small, result.textSize)
        assertEquals(NestedBorderStyle.None, result.borderStyle)
        assertEquals("stamp", result.guideDot)
    }

    @Test
    fun resetClearsVisualOverridesAndHidesDot() {
        val result = NestedRowPreset.Reset.applyTo(item(guideDot = "🔥"))

        assertEquals(NestedBlockKind.Outline, result.block)
        assertEquals(NestedFontFamily.Default, result.fontFamily)
        assertEquals(NestedTextSize.Normal, result.textSize)
        assertEquals(NestedBorderStyle.None, result.borderStyle)
        assertEquals(NestedBorderShape.Rounded, result.borderShape)
        assertEquals(NestedColorToken.Default, result.borderColor)
        assertEquals(NestedTextStyle.Normal, result.textStyle)
        assertEquals(NestedColorToken.Default, result.textColor)
        assertEquals(NestedCalloutStyle.None, result.callout)
        assertEquals(GuideDot.NoDot, result.guideDot)
        assertNull(result.guideDotColor)
        assertEquals(NestedGuideStyle.Solid, result.guideStyle)
    }

    @Test
    fun presetsPreserveContentAndMetadata() {
        val original = item()
        val result = NestedRowPreset.Title.applyTo(original)

        assertEquals(original.id, result.id)
        assertEquals(original.documentId, result.documentId)
        assertEquals(original.text, result.text)
        assertEquals(original.note, result.note)
        assertEquals(original.label, result.label)
        assertEquals(original.checkboxEnabled, result.checkboxEnabled)
        assertEquals(original.checked, result.checked)
        assertEquals(original.createdAtMillis, result.createdAtMillis)
        assertEquals(original.updatedAtMillis, result.updatedAtMillis)
    }

    @Test
    fun fromNameParsesEnumAndDisplayNames() {
        assertEquals(NestedRowPreset.Title, NestedRowPreset.fromName("Title"))
        assertEquals(NestedRowPreset.BoxedNote, NestedRowPreset.fromName("boxednote"))
        assertEquals(NestedRowPreset.BoxedNote, NestedRowPreset.fromName("Boxed Note"))
        assertNull(NestedRowPreset.fromName("unknown"))
        assertNull(NestedRowPreset.fromName(null))
    }
}
