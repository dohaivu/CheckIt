package com.checkit.domain

import com.checkit.domain.nested.NestedItemNode
import com.checkit.domain.nested.NestedListItem
import com.checkit.domain.nested.buildNestedTree
import com.checkit.domain.nested.filterNestedTreeWithContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

/** Today Focus ids must survive the Working filter, checked rows included. */
class NestedTodayFocusFilterTest {

    private fun item(
        id: String,
        parentId: String? = null,
        position: Int = 0,
        checked: Boolean = false,
        checkboxEnabled: Boolean = false
    ) = NestedListItem(
        id = id,
        documentId = "doc-1",
        parentId = parentId,
        position = position,
        text = "item $id",
        checkboxEnabled = checkboxEnabled,
        checked = checked,
        createdAtMillis = 0L,
        updatedAtMillis = 0L
    )

    private fun tree(): List<NestedItemNode> = buildNestedTree(
        listOf(
            item("root"),
            item("focus", parentId = "root"),
            item("focusChild", parentId = "focus"),
            item("checkedChild", parentId = "focus", position = 1, checked = true, checkboxEnabled = true),
            item("other", parentId = "root", position = 1)
        )
    )

    private fun ids(roots: List<NestedItemNode>): List<String> {
        val out = mutableListOf<String>()
        val stack = ArrayDeque(roots)
        while (stack.isNotEmpty()) {
            val node = stack.removeLast()
            out += node.item.id
            node.children.asReversed().forEach(stack::addLast)
        }
        return out
    }

    @Test
    fun focusItemWithoutWorkingCriteriaSurvivesAsContextPath() {
        val projection = filterNestedTreeWithContext(
            roots = tree(),
            workingOnly = true,
            today = LocalDate(2026, 1, 1),
            forceIncludeIds = setOf("focus")
        )

        assertEquals(listOf("root", "focus", "focusChild", "checkedChild"), ids(projection.roots))
        // Only the ancestor scaffolding is muted; the focus subtree is content.
        assertEquals(setOf("root"), projection.contextIds.toSet())
    }

    @Test
    fun focusSubtreeKeepsCheckedChildren() {
        val projection = filterNestedTreeWithContext(
            roots = tree(),
            workingOnly = true,
            today = LocalDate(2026, 1, 1),
            forceIncludeIds = setOf("focus")
        )

        assertTrue("checkedChild" in ids(projection.roots))
    }

    @Test
    fun focusRootInsideCheckedAncestorStillAppears() {
        val roots = buildNestedTree(
            listOf(
                item("checkedRoot", checked = true, checkboxEnabled = true),
                item("focus", parentId = "checkedRoot"),
                item("focusChild", parentId = "focus")
            )
        )

        val projection = filterNestedTreeWithContext(
            roots = roots,
            workingOnly = true,
            today = LocalDate(2026, 1, 1),
            forceIncludeIds = setOf("focus")
        )

        assertEquals(listOf("checkedRoot", "focus", "focusChild"), ids(projection.roots))
        assertEquals(setOf("checkedRoot"), projection.contextIds.toSet())
    }

    @Test
    fun unrelatedSiblingStaysOutOfWorkingView() {
        val projection = filterNestedTreeWithContext(
            roots = tree(),
            workingOnly = true,
            today = LocalDate(2026, 1, 1),
            forceIncludeIds = setOf("focus")
        )

        assertTrue("other" !in ids(projection.roots))
    }

    @Test
    fun unknownFocusIdsAreIgnored() {
        val projection = filterNestedTreeWithContext(
            roots = tree(),
            workingOnly = true,
            today = LocalDate(2026, 1, 1),
            forceIncludeIds = setOf("missing")
        )

        assertTrue(projection.roots.isEmpty())
    }

    @Test
    fun focusIsInertWhenWorkingIsOff() {
        val projection = filterNestedTreeWithContext(
            roots = tree(),
            workingOnly = false,
            forceIncludeIds = setOf("focus")
        )

        // No filter is active, so the identity projection is returned.
        assertEquals(listOf("root", "focus", "focusChild", "checkedChild", "other"), ids(projection.roots))
        assertTrue(projection.contextIds.isEmpty())
    }
}
