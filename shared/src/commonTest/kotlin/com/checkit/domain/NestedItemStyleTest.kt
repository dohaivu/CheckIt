package com.checkit.domain

import com.checkit.domain.nested.NestedBlockKind
import com.checkit.domain.nested.NestedBorderShape
import com.checkit.domain.nested.NestedBorderStyle
import com.checkit.domain.nested.NestedBorderWidth
import com.checkit.domain.nested.NestedCalloutLayout
import com.checkit.domain.nested.NestedCalloutStyle
import com.checkit.domain.nested.NestedColorToken
import com.checkit.domain.nested.NestedGuideStyle
import com.checkit.domain.nested.NestedItemStyle
import com.checkit.domain.nested.NestedListItem
import com.checkit.domain.nested.NestedTextSize
import com.checkit.domain.nested.NestedTextStyle
import com.checkit.domain.nested.toNestedItemStyle
import com.checkit.domain.usecase.CopyNestedItemStyleUseCase
import com.checkit.domain.usecase.NestedStyleClipboard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Copy/paste/remove style snapshots every visual field and nothing else. */
class NestedItemStyleTest {

    private fun item(
        text: String = "Row",
        note: String? = null,
        label: String? = null,
        checkboxEnabled: Boolean = false,
        checked: Boolean = false
    ) = NestedListItem(
        id = "item-1",
        documentId = "doc-1",
        parentId = null,
        position = 0,
        text = text,
        note = note,
        label = label,
        checkboxEnabled = checkboxEnabled,
        checked = checked,
        block = NestedBlockKind.Paragraph,
        textStyle = NestedTextStyle(bold = true, italic = true),
        textSize = NestedTextSize.Large,
        fontFamily = com.checkit.domain.nested.NestedFontFamily.Hand,
        textColor = NestedColorToken.Green,
        backgroundColor = NestedColorToken.Yellow,
        borderShape = NestedBorderShape.Pill,
        borderStyle = NestedBorderStyle.Dashed,
        borderColor = NestedColorToken.Blue,
        borderWidth = NestedBorderWidth.Thick,
        callout = NestedCalloutStyle.Note,
        calloutTitle = "Heads up",
        calloutIcon = "sym:bell",
        calloutLayout = NestedCalloutLayout.Tab,
        guideDot = "🔥",
        guideDotColor = NestedColorToken.Pink,
        guideStyle = NestedGuideStyle.Dotted,
        createdAtMillis = 0L,
        updatedAtMillis = 0L
    )

    @Test
    fun snapshotCopiesEveryVisualField() {
        val style = item().toNestedItemStyle()

        assertEquals(NestedBlockKind.Paragraph, style.block)
        assertEquals(NestedTextStyle(bold = true, italic = true), style.textStyle)
        assertEquals(NestedTextSize.Large, style.textSize)
        assertEquals(com.checkit.domain.nested.NestedFontFamily.Hand, style.fontFamily)
        assertEquals(NestedColorToken.Green, style.textColor)
        assertEquals(NestedColorToken.Yellow, style.backgroundColor)
        assertEquals(NestedBorderShape.Pill, style.borderShape)
        assertEquals(NestedBorderStyle.Dashed, style.borderStyle)
        assertEquals(NestedColorToken.Blue, style.borderColor)
        assertEquals(NestedBorderWidth.Thick, style.borderWidth)
        assertEquals(NestedCalloutStyle.Note, style.callout)
        assertEquals("Heads up", style.calloutTitle)
        assertEquals("sym:bell", style.calloutIcon)
        assertEquals(NestedCalloutLayout.Tab, style.calloutLayout)
        assertEquals("🔥", style.guideDot)
        assertEquals(NestedColorToken.Pink, style.guideDotColor)
        assertEquals(NestedGuideStyle.Dotted, style.guideStyle)
    }

    @Test
    fun snapshotIgnoresContentAndState() {
        val source = item(text = "Buy milk", note = "2L", label = "errand", checkboxEnabled = true, checked = true)
        val style = source.toNestedItemStyle()

        // Content differs, style is identical, so a paste never leaks content.
        val other = source.copy(text = "Other", note = null, label = null, checkboxEnabled = false, checked = false)
        assertEquals(style, other.toNestedItemStyle())
    }

    @Test
    fun defaultStyleMatchesAnUnformattedRow() {
        val plain = NestedListItem(documentId = "doc-1", position = 0, text = "Plain", createdAtMillis = 0L, updatedAtMillis = 0L)

        assertEquals(NestedItemStyle.Default, plain.toNestedItemStyle())
        assertEquals(NestedBlockKind.Outline, NestedItemStyle.Default.block)
        assertEquals(NestedTextStyle.Normal, NestedItemStyle.Default.textStyle)
        assertEquals(NestedTextSize.Normal, NestedItemStyle.Default.textSize)
        assertEquals(com.checkit.domain.nested.NestedFontFamily.Default, NestedItemStyle.Default.fontFamily)
        assertEquals(NestedColorToken.Default, NestedItemStyle.Default.backgroundColor)
        assertEquals(NestedCalloutStyle.None, NestedItemStyle.Default.callout)
        assertNull(NestedItemStyle.Default.borderWidth)
        assertNull(NestedItemStyle.Default.calloutTitle)
        assertNull(NestedItemStyle.Default.calloutLayout)
        assertNull(NestedItemStyle.Default.guideDot)
        assertNull(NestedItemStyle.Default.guideDotColor)
        assertEquals(NestedGuideStyle.Solid, NestedItemStyle.Default.guideStyle)
    }

    @Test
    fun copyUseCaseSnapshotsIntoClipboard() {
        val clipboard = NestedStyleClipboard()
        assertNull(clipboard.style.value)

        val copied = CopyNestedItemStyleUseCase(clipboard)(item())

        assertEquals(copied, clipboard.style.value)
        assertNotNull(clipboard.style.value)
        assertEquals(NestedCalloutStyle.Note, clipboard.style.value?.callout)
    }
}
