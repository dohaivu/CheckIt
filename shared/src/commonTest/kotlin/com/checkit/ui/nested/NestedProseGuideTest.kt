package com.checkit.ui.nested

import com.checkit.domain.nested.NestedBlockKind
import com.checkit.domain.nested.NestedDocument
import com.checkit.domain.nested.NestedDocumentTree
import com.checkit.domain.nested.NestedGuideStyle
import com.checkit.domain.nested.NestedListItem
import com.checkit.domain.nested.buildNestedTree
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Guide visibility rules for Paragraph/Quote blocks in the Compose outline. */
class NestedProseGuideTest {

    private fun item(
        id: String,
        parentId: String? = null,
        position: Int = 0,
        block: NestedBlockKind = NestedBlockKind.Outline
    ) = NestedListItem(
        id = id,
        documentId = "doc-1",
        parentId = parentId,
        position = position,
        text = id,
        block = block,
        guideStyle = NestedGuideStyle.Solid,
        createdAtMillis = 0L,
        updatedAtMillis = 0L
    )

    private fun rowBases(items: List<NestedListItem>): Map<String, NestedRowBase> {
        val roots = buildNestedTree(items)
        val tree = NestedDocumentTree(
            document = NestedDocument("doc-1", "Doc", 0L, 0L),
            rootNodes = roots
        )
        return flattenVisibleNodes(roots).associate { row ->
            row.node.item.id to nestedRowBase(row, tree)
        }
    }

    @Test
    fun outlineParentLineStaysVisibleThroughProseChildren() {
        val rows = rowBases(
            listOf(
                item("parent", position = 0),
                item("outline-child", parentId = "parent", position = 0),
                item("prose-middle", parentId = "parent", position = 1, block = NestedBlockKind.Paragraph),
                item("prose-last", parentId = "parent", position = 2, block = NestedBlockKind.Quote),
            )
        )

        val proseMiddle = rows.getValue("prose-middle")
        assertTrue(0 in proseMiddle.continuingLevels)
        assertTrue(proseMiddle.parentHasGuideDot)

        // Last prose rows have no branch connector, so the row draws the
        // parent's guide itself while the snapshot still reports the dotless
        // parent as valid.
        val proseLast = rows.getValue("prose-last")
        assertFalse(0 in proseLast.continuingLevels)
        assertTrue(proseLast.parentHasGuideDot)
    }

    @Test
    fun dotlessParentContributesNoGuideLineToItsChildren() {
        val rows = rowBases(
            listOf(
                item("root", position = 0),
                item("prose-parent", parentId = "root", position = 0, block = NestedBlockKind.Quote),
                item("child-1", parentId = "prose-parent", position = 0),
                item("child-2", parentId = "prose-parent", position = 1),
            )
        )

        val child = rows.getValue("child-1")
        assertFalse(1 in child.continuingLevels)
        assertFalse(child.parentHasGuideDot)
        assertEquals(1, rows.getValue("prose-parent").depth)
    }
}
