package com.checkit.domain

import com.checkit.domain.nested.NestedItemNode
import com.checkit.domain.nested.NestedListItem
import com.checkit.domain.nested.buildNestedTree
import com.checkit.domain.nested.buildNestedFocusRows
import com.checkit.domain.nested.flattenFocusRows
import com.checkit.domain.nested.focusSubtrees
import com.checkit.domain.nested.NestedFocusSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FocusSubtreesTest {

    private fun item(
        id: String,
        parentId: String?,
        position: Int = 0,
        priority: TaskPriority = TaskPriority.None,
        checked: Boolean = false,
        collapsed: Boolean = false
    ) = NestedListItem(
        id = id,
        documentId = "doc-1",
        parentId = parentId,
        position = position,
        text = "item $id",
        priority = priority,
        checked = checked,
        collapsed = collapsed,
        createdAtMillis = 0L,
        updatedAtMillis = 0L,
    )

    private fun flatIds(roots: List<NestedItemNode>): List<String> {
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
    fun promotesTopmostHighPriorityWithoutAncestors() {
        val roots = buildNestedTree(
            listOf(
                item("plain", null, 0),
                item("hot", "plain", 0, priority = TaskPriority.High),
                item("other", null, 1),
            )
        )
        assertEquals(listOf("hot"), flatIds(focusSubtrees(roots)))
    }

    @Test
    fun nestedMatchShowsOnceUnderParent() {
        val roots = buildNestedTree(
            listOf(
                item("p1", null, 0, priority = TaskPriority.High),
                item("p2", "p1", 0, priority = TaskPriority.High),
            )
        )
        assertEquals(listOf("p1", "p2"), flatIds(focusSubtrees(roots)))
    }

    @Test
    fun descendantsCappedAtMaxDepth() {
        val roots = buildNestedTree(
            listOf(
                item("hot", null, 0, priority = TaskPriority.High),
                item("c1", "hot", 0),
                item("c2", "c1", 0),
                item("c3", "c2", 0),
            )
        )
        assertEquals(listOf("hot", "c1", "c2"), flatIds(focusSubtrees(roots, maxDepth = 2)))
        assertEquals(listOf("hot", "c1"), flatIds(focusSubtrees(roots, maxDepth = 1)))
    }

    @Test
    fun checkedSubtreesPrunedEntirely() {
        val roots = buildNestedTree(
            listOf(
                item("done", null, 0, priority = TaskPriority.High, checked = true),
                item("child", "done", 0, priority = TaskPriority.High),
                item("open", null, 1, priority = TaskPriority.High),
            )
        )
        assertEquals(listOf("open"), flatIds(focusSubtrees(roots)))
    }

    @Test
    fun collapseIgnored() {
        val roots = buildNestedTree(
            listOf(
                item("hot", null, 0, priority = TaskPriority.High, collapsed = true),
                item("child", "hot", 0),
            )
        )
        assertEquals(listOf("hot", "child"), flatIds(focusSubtrees(roots)))
    }

    @Test
    fun plainTreeYieldsNothing() {
        val roots = buildNestedTree(listOf(item("a", null, 0)))
        assertTrue(focusSubtrees(roots).isEmpty())
    }

    @Test
    fun flattenFocusRowsUsesRelativeDepth() {
        val roots = buildNestedTree(
            listOf(
                item("plain", null, 0),
                item("hot", "plain", 0, priority = TaskPriority.High),
                item("kid", "hot", 0),
            )
        )
        val rows = flattenFocusRows(focusSubtrees(roots))
        assertEquals(listOf("hot" to 0, "kid" to 1), rows.map { it.item.id to it.depth })
        assertEquals(listOf(true, false), rows.map { it.hasChildren })
    }

    @Test
    fun todayFocusSourceShowsSubtreesWithDepth() {
        val roots = buildNestedTree(
            listOf(
                item("plain", null, 0),
                item("marked", "plain", 0),
                item("markedKid", "marked", 0),
                item("markedGrandkid", "markedKid", 0),
                item("done", null, 1, checked = true),
                item("hot", null, 2, priority = TaskPriority.High),
            )
        )

        val rows = buildNestedFocusRows(
            roots = roots,
            maxDepth = 1,
            sources = setOf(NestedFocusSource.TodayFocus),
            todayFocusIds = setOf("marked", "done")
        )

        // The mark is promoted to depth 0 and keeps one descendant level; the
        // checked mark and the high-priority row stay out of a Today focus run.
        assertEquals(listOf("marked" to 0, "markedKid" to 1), rows.map { it.item.id to it.depth })
        assertEquals(listOf(true, false), rows.map { it.hasChildren })
    }

    @Test
    fun todayFocusNestedMarkWithinDepthIsNotDuplicated() {
        val roots = buildNestedTree(
            listOf(
                item("marked", null, 0),
                item("markedKid", "marked", 0),
            )
        )

        val rows = buildNestedFocusRows(
            roots = roots,
            maxDepth = 2,
            sources = setOf(NestedFocusSource.TodayFocus),
            todayFocusIds = setOf("marked", "markedKid")
        )

        assertEquals(listOf("marked" to 0, "markedKid" to 1), rows.map { it.item.id to it.depth })
    }

    @Test
    fun todayFocusMarkBelowDepthPromotesItself() {
        val roots = buildNestedTree(
            listOf(
                item("marked", null, 0),
                item("kid", "marked", 0),
                item("deepMark", "kid", 0),
            )
        )

        val rows = buildNestedFocusRows(
            roots = roots,
            maxDepth = 1,
            sources = setOf(NestedFocusSource.TodayFocus),
            todayFocusIds = setOf("marked", "deepMark")
        )

        // The deep mark is outside the kept window, so it becomes its own root
        // instead of disappearing.
        assertEquals(
            listOf("marked" to 0, "kid" to 1, "deepMark" to 0),
            rows.map { it.item.id to it.depth }
        )
    }

    @Test
    fun bothMergesHighPriorityAndTodayFocusWithoutDuplicates() {
        val roots = buildNestedTree(
            listOf(
                item("hot", null, 0, priority = TaskPriority.High),
                item("hotKid", "hot", 0),
                item("markedOnly", null, 1),
            )
        )

        val rows = buildNestedFocusRows(
            roots = roots,
            maxDepth = 0,
            sources = setOf(NestedFocusSource.HighPriority, NestedFocusSource.TodayFocus),
            todayFocusIds = setOf("hot", "markedOnly")
        )

        // High priority first, then the mark that isn't already listed.
        assertEquals(listOf("hot", "markedOnly"), rows.map { it.item.id })
    }

    @Test
    fun markedRootInsideHighPrioritySubtreeDoesNotOrphanChildren() {
        val roots = buildNestedTree(
            listOf(
                item("hot", null, 0, priority = TaskPriority.High),
                item("markedKid", "hot", 0),
                item("grandkid", "markedKid", 0),
            )
        )

        val rows = buildNestedFocusRows(
            roots = roots,
            maxDepth = 1,
            sources = setOf(NestedFocusSource.HighPriority, NestedFocusSource.TodayFocus),
            todayFocusIds = setOf("markedKid")
        )

        // The high-priority run already shows markedKid at the depth boundary;
        // its Today Focus run would add grandkid under a row we dedupe away,
        // so the whole marked subtree is skipped.
        assertEquals(listOf("hot", "markedKid"), rows.map { it.item.id })
    }

    @Test
    fun noSourcesYieldNothing() {
        val roots = buildNestedTree(
            listOf(
                item("hot", null, 0, priority = TaskPriority.High),
                item("marked", null, 1),
            )
        )

        assertTrue(
            buildNestedFocusRows(
                roots = roots,
                maxDepth = 2,
                sources = emptySet(),
                todayFocusIds = setOf("marked")
            ).isEmpty()
        )
    }

    @Test
    fun highPrioritySourceIgnoresTodayFocusMarks() {
        val roots = buildNestedTree(
            listOf(
                item("hot", null, 0, priority = TaskPriority.High),
                item("marked", null, 1),
            )
        )

        val rows = buildNestedFocusRows(
            roots = roots,
            maxDepth = 1,
            sources = setOf(NestedFocusSource.HighPriority),
            todayFocusIds = setOf("marked")
        )

        assertEquals(listOf("hot"), rows.map { it.item.id })
    }
}
