package com.checkit.domain

import com.checkit.domain.nested.NestedItemNode
import com.checkit.domain.nested.NestedListItem
import com.checkit.domain.nested.buildNestedTree
import com.checkit.domain.nested.filterNestedTreeWithContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Focus-only and priority-threshold quick filters, including combinations. */
class NestedQuickFilterTest {

    private fun item(
        id: String,
        parentId: String? = null,
        position: Int = 0,
        priority: TaskPriority = TaskPriority.None,
        checked: Boolean = false
    ) = NestedListItem(
        id = id,
        documentId = "doc-1",
        parentId = parentId,
        position = position,
        text = "item $id",
        priority = priority,
        checked = checked,
        createdAtMillis = 0L,
        updatedAtMillis = 0L
    )

    private fun ids(roots: List<NestedItemNode>): List<String> {
        val out = mutableListOf<String>()
        val stack = ArrayDeque<NestedItemNode>()
        roots.asReversed().forEach(stack::addLast)
        while (stack.isNotEmpty()) {
            val node = stack.removeLast()
            out += node.item.id
            node.children.asReversed().forEach(stack::addLast)
        }
        return out
    }

    @Test
    fun focusOnlyKeepsMarkedSubtreeAndAncestorContext() {
        val roots = buildNestedTree(
            listOf(
                item("root"),
                item("focus", parentId = "root"),
                item("focusChild", parentId = "focus"),
                item("other", parentId = "root", position = 1),
            )
        )

        val projection = filterNestedTreeWithContext(
            roots = roots,
            todayFocusIds = setOf("focus"),
            todayFocusOnly = true
        )

        assertEquals(listOf("root", "focus", "focusChild"), ids(projection.roots))
        assertEquals(setOf("root"), projection.contextIds.toSet())
    }

    @Test
    fun focusOnlyWithNoMarksYieldsNothing() {
        val roots = buildNestedTree(listOf(item("root"), item("other", position = 1)))

        assertTrue(
            filterNestedTreeWithContext(roots = roots, todayFocusOnly = true).roots.isEmpty()
        )
    }

    @Test
    fun focusOnlyKeepsCheckedMarks() {
        val roots = buildNestedTree(
            listOf(
                item("focus", checked = true),
                item("child", parentId = "focus"),
            )
        )

        val projection = filterNestedTreeWithContext(
            roots = roots,
            hideChecked = true,
            todayFocusIds = setOf("focus"),
            todayFocusOnly = true
        )

        // An explicit Today Focus scope wins over Working's implicit
        // Hide Checked: the marked checked subtree stays visible.
        assertEquals(listOf("focus", "child"), ids(projection.roots))
    }

    @Test
    fun priorityThresholdKeepsMatchesAndTheirDescendants() {
        val roots = buildNestedTree(
            listOf(
                item("high", priority = TaskPriority.High),
                item("highChild", parentId = "high"),
                item("medium", priority = TaskPriority.Medium, position = 1),
                item("low", priority = TaskPriority.Low, position = 2),
                item("none", position = 3),
            )
        )

        val high = filterNestedTreeWithContext(roots = roots, minPriority = TaskPriority.High)
        assertEquals(listOf("high", "highChild"), ids(high.roots))

        val medium = filterNestedTreeWithContext(roots = roots, minPriority = TaskPriority.Medium)
        assertEquals(listOf("high", "highChild", "medium"), ids(medium.roots))

        val low = filterNestedTreeWithContext(roots = roots, minPriority = TaskPriority.Low)
        assertEquals(listOf("high", "highChild", "medium", "low"), ids(low.roots))
    }

    @Test
    fun focusOnlyAndPriorityIntersectAtTheRoots() {
        val roots = buildNestedTree(
            listOf(
                item("root"),
                item("focusHigh", parentId = "root", priority = TaskPriority.High),
                item("highChild", parentId = "focusHigh"),
                item("focusLow", parentId = "root", position = 1, priority = TaskPriority.Low),
                item("lowChild", parentId = "focusLow"),
            )
        )

        val projection = filterNestedTreeWithContext(
            roots = roots,
            minPriority = TaskPriority.High,
            todayFocusIds = setOf("focusHigh", "focusLow"),
            todayFocusOnly = true
        )

        // Only the high-priority mark survives; its descendants stay as
        // context, and the low-priority mark's whole branch is pruned.
        assertEquals(listOf("root", "focusHigh", "highChild"), ids(projection.roots))
        assertEquals(setOf("root"), projection.contextIds.toSet())
    }

    @Test
    fun priorityFilterDoesNotForceIncludeLowPriorityFocusRoots() {
        val roots = buildNestedTree(
            listOf(
                item("focusLow", priority = TaskPriority.Low),
                item("lowChild", parentId = "focusLow"),
                item("high", priority = TaskPriority.High, position = 1),
            )
        )

        val projection = filterNestedTreeWithContext(
            roots = roots,
            minPriority = TaskPriority.High,
            todayFocusIds = setOf("focusLow")
        )

        // Force-inclusion only bypasses the Working criterion, not an explicit
        // priority filter: the low-priority marked subtree stays out.
        assertEquals(listOf("high"), ids(projection.roots))
    }

    @Test
    fun priorityFilterKeepsMatchingFocusRootsAndTheirSubtrees() {
        val roots = buildNestedTree(
            listOf(
                item("focusHigh", priority = TaskPriority.High),
                item("lowChild", parentId = "focusHigh"),
            )
        )

        val projection = filterNestedTreeWithContext(
            roots = roots,
            minPriority = TaskPriority.High,
            todayFocusIds = setOf("focusHigh")
        )

        assertEquals(listOf("focusHigh", "lowChild"), ids(projection.roots))
    }

    @Test
    fun todayFocusFilterShowsNonWorkingMarksInWorkingMode() {
        val roots = buildNestedTree(
            listOf(
                item("root"),
                item("focus", parentId = "root"),
                item("focusChild", parentId = "focus"),
                item("hot", parentId = "root", position = 1, priority = TaskPriority.High),
            )
        )

        val projection = filterNestedTreeWithContext(
            roots = roots,
            workingOnly = true,
            todayFocusIds = setOf("focus"),
            todayFocusOnly = true
        )

        // Focus acts as a scope: marked items stay visible in Working mode
        // even without priority/dates/checkbox/progress.
        assertEquals(listOf("root", "focus", "focusChild"), ids(projection.roots))
        assertEquals(setOf("root"), projection.contextIds.toSet())
    }

    @Test
    fun todayFocusFilterStillAppliesPriorityInWorkingMode() {
        val roots = buildNestedTree(
            listOf(
                item("focusLow", priority = TaskPriority.Low),
                item("focusHigh", priority = TaskPriority.High, position = 1),
            )
        )

        val projection = filterNestedTreeWithContext(
            roots = roots,
            workingOnly = true,
            minPriority = TaskPriority.High,
            todayFocusIds = setOf("focusLow", "focusHigh"),
            todayFocusOnly = true
        )

        assertEquals(listOf("focusHigh"), ids(projection.roots))
    }

    @Test
    fun workingAndPriorityDoNotForceIncludeLowPriorityFocusRoots() {
        val roots = buildNestedTree(
            listOf(
                item("focusLow", priority = TaskPriority.Low),
                item("high", priority = TaskPriority.High, position = 1),
            )
        )

        val projection = filterNestedTreeWithContext(
            roots = roots,
            workingOnly = true,
            minPriority = TaskPriority.High,
            todayFocusIds = setOf("focusLow")
        )

        assertEquals(listOf("high"), ids(projection.roots))
    }
}
