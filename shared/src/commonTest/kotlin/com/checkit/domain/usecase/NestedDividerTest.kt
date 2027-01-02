package com.checkit.domain.usecase

import com.checkit.domain.nested.NestedBlockKind
import com.checkit.domain.nested.NestedBorderShape
import com.checkit.domain.nested.NestedBorderStyle
import com.checkit.domain.nested.NestedBorderWidth
import com.checkit.domain.nested.NestedCalloutStyle
import com.checkit.domain.nested.NestedColorToken
import com.checkit.domain.nested.NestedItemNode
import com.checkit.domain.nested.NestedListItem
import com.checkit.domain.nested.normalizedCallout
import com.checkit.domain.nested.normalizedCollapsed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class NestedDividerTest {

    private fun item(
        id: String = "divider",
        text: String = "",
        block: NestedBlockKind = NestedBlockKind.Divider,
        callout: NestedCalloutStyle = NestedCalloutStyle.None,
        borderStyle: NestedBorderStyle = NestedBorderStyle.None,
        borderColor: NestedColorToken = NestedColorToken.Default,
        borderWidth: NestedBorderWidth? = null
    ) = NestedListItem(
        id = id,
        documentId = "doc-1",
        position = 0,
        text = text,
        block = block,
        callout = callout,
        borderStyle = borderStyle,
        borderColor = borderColor,
        borderWidth = borderWidth,
        collapsed = true,
        createdAtMillis = 0L,
        updatedAtMillis = 0L
    )

    @Test
    fun dividerNormalizationRules() {
        assertEquals(
            NestedCalloutStyle.None,
            NestedBlockKind.Divider.normalizedCallout(NestedCalloutStyle.Warning)
        )
        assertFalse(NestedBlockKind.Divider.normalizedCollapsed(true))
        assertFalse(NestedBlockKind.Divider.normalizedCollapsed(false))
    }

    @Test
    fun dividerVisualsDropCalloutAndWashButKeepLineStyle() {
        val visuals = item(
            callout = NestedCalloutStyle.Warning,
            borderStyle = NestedBorderStyle.Dashed,
            borderColor = NestedColorToken.Red
        ).resolveVisuals()

        assertNull(visuals.calloutSpec)
        assertNull(visuals.layout)
        assertNull(visuals.titlePlacement)
        assertEquals(NestedBorderShape.Rectangle, visuals.shape)
        assertEquals(NestedBorderStyle.Dashed, visuals.borderStyle)
        assertEquals(NestedColorToken.Red, visuals.borderToken)
        assertEquals(NestedColorToken.Default, visuals.bgToken)
        assertEquals(0f, visuals.bgAlpha)
        assertEquals(1f, visuals.borderWidthDp)
    }

    @Test
    fun dividerVisualsRespectBorderWidth() {
        val visuals = item(borderWidth = NestedBorderWidth.Thick).resolveVisuals()
        assertEquals(2f, visuals.borderWidthDp)
    }

    @Test
    fun dividerExportsAsMarkdownRule() {
        assertEquals("---", NestedItemNode(item = item()).toMarkdown())
        assertEquals(
            "---",
            NestedItemNode(item = item(text = "Section label")).toMarkdown()
        )
    }

    @Test
    fun dividersBetweenRowsExportAsHorizontalRules() {
        val nodes = listOf(
            NestedItemNode(item = item(id = "a", text = "First", block = NestedBlockKind.Outline)),
            NestedItemNode(item = item(id = "b")),
            NestedItemNode(item = item(id = "c", text = "Second", block = NestedBlockKind.Outline))
        )
        assertEquals(
            """
            - First
            ---
            - Second
            """.trimIndent(),
            nodes.toMarkdown()
        )
    }
}
