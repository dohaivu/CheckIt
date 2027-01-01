package com.checkit.ui.nested

import com.checkit.domain.nested.NestedDocument
import com.checkit.domain.nested.NestedDocumentTree
import com.checkit.domain.nested.NestedHighlighterGeometry
import com.checkit.domain.nested.NestedItemNode
import com.checkit.domain.nested.NestedListItem
import com.checkit.domain.nested.NestedNumberingStyle
import com.checkit.domain.TaskPriority
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The macOS outline projection takes epoch-day window bounds with the shared
 * `Int.MIN_VALUE` sentinel. These tests pin the sentinel mapping and the
 * preset-name lookup so Swift never has to reimplement period arithmetic.
 */
class NestedAppleBridgeProjectionTest {

    private fun item(
        id: String,
        parentId: String? = null,
        start: LocalDate? = null,
        end: LocalDate? = null,
        text: String = id,
        priority: TaskPriority = TaskPriority.None,
        checked: Boolean = false
    ) = NestedListItem(
        id = id,
        documentId = "doc-1",
        parentId = parentId,
        position = 0,
        text = text,
        priority = priority,
        checked = checked,
        startDate = start,
        endDate = end,
        createdAtMillis = 0L,
        updatedAtMillis = 0L
    )

    private fun node(
        id: String,
        parentId: String? = null,
        start: LocalDate? = null,
        end: LocalDate? = null,
        text: String = id,
        priority: TaskPriority = TaskPriority.None,
        checked: Boolean = false,
        children: List<NestedItemNode> = emptyList()
    ) = NestedItemNode(
        item = item(id, parentId, start, end, text, priority, checked),
        children = children
    )

    private fun ids(nodes: List<NestedItemNode>) = nodes.map { it.item.id }

    private val windowStart = LocalDate(2026, 11, 16)
    private val windowEnd = LocalDate(2026, 11, 22)

    @Test
    fun sentinelBoundsKeepTheProjectionDateFree() {
        val roots = listOf(
            node("undated"),
            node("old", start = LocalDate(2020, 1, 1), end = LocalDate(2020, 1, 2))
        )

        val projection = NestedAppleBridge.filterOutlineProjection(
            roots = roots,
            query = "",
            workingOnly = false,
            windowStartEpochDays = Int.MIN_VALUE,
            windowEndEpochDays = Int.MIN_VALUE
        )

        assertEquals(listOf("undated", "old"), ids(projection.roots))
        assertTrue(projection.contextIds.isEmpty())
    }

    @Test
    fun epochDayWindowUsesOpenEndedMatching() {
        val roots = listOf(
            node("inside", start = windowStart, end = windowStart),
            node("start-only", start = LocalDate(2026, 11, 20)),
            node("end-only", end = LocalDate(2026, 11, 17)),
            node("before", start = LocalDate(2026, 11, 1), end = LocalDate(2026, 11, 15)),
            node("undated")
        )

        val projection = NestedAppleBridge.filterOutlineProjection(
            roots = roots,
            query = "",
            workingOnly = false,
            windowStartEpochDays = windowStart.toEpochDays().toInt(),
            windowEndEpochDays = windowEnd.toEpochDays().toInt()
        )

        assertEquals(listOf("inside", "start-only", "end-only"), ids(projection.roots))
    }

    @Test
    fun matchingParentKeepsUndatedDescendantThroughTheBridge() {
        val child = node("child", parentId = "parent")
        val parent = node("parent", start = windowStart, children = listOf(child))

        val projection = NestedAppleBridge.filterOutlineProjection(
            roots = listOf(parent),
            query = "",
            workingOnly = false,
            windowStartEpochDays = windowStart.toEpochDays().toInt(),
            windowEndEpochDays = windowEnd.toEpochDays().toInt()
        )

        assertEquals(listOf("parent"), ids(projection.roots))
        assertEquals(listOf("child"), ids(projection.roots.single().children))
    }

    @Test
    fun halfOpenBridgeWindowLeavesDateFilteringOff() {
        val roots = listOf(node("undated"))
        val projection = NestedAppleBridge.filterOutlineProjection(
            roots = roots,
            query = "",
            workingOnly = false,
            windowStartEpochDays = windowStart.toEpochDays().toInt(),
            windowEndEpochDays = Int.MIN_VALUE
        )

        assertEquals(listOf("undated"), ids(projection.roots))
    }

    @Test
    fun presetNamesResolveToEpochDayWindows() {
        val today = LocalDate(2026, 11, 14)
        val window = assertNotNull(
            NestedAppleBridge.datePresetWindow(
                presetName = "NextWeek",
                todayEpochDays = today.toEpochDays().toInt()
            )
        )

        assertEquals(windowStart.toEpochDays().toInt(), window.startEpochDays)
        assertEquals(windowEnd.toEpochDays().toInt(), window.endEpochDays)
    }

    @Test
    fun nextMonthPresetResolvesThroughTheBridge() {
        val today = LocalDate(2026, 11, 14)
        val window = assertNotNull(
            NestedAppleBridge.datePresetWindow(
                presetName = "NextMonth",
                todayEpochDays = today.toEpochDays().toInt()
            )
        )

        assertEquals(LocalDate(2026, 12, 1).toEpochDays().toInt(), window.startEpochDays)
        assertEquals(LocalDate(2026, 12, 31).toEpochDays().toInt(), window.endEpochDays)
    }

    @Test
    fun unknownPresetNameReturnsNull() {
        assertNull(
            NestedAppleBridge.datePresetWindow(
                presetName = "LastSevenDays",
                todayEpochDays = 0
            )
        )
    }

    @Test
    fun orderedStartAfterEndClearsTheEndThroughTheBridge() {
        val range = NestedAppleBridge.orderedRangeForStart(
            startEpochDays = windowEnd.toEpochDays().toInt(),
            endEpochDays = windowStart.toEpochDays().toInt()
        )

        assertEquals(windowEnd.toEpochDays().toInt(), range.startEpochDays)
        assertEquals(Int.MIN_VALUE, range.endEpochDays)
    }

    @Test
    fun orderedStartEqualEndKeepsBothSides() {
        val range = NestedAppleBridge.orderedRangeForStart(
            startEpochDays = windowStart.toEpochDays().toInt(),
            endEpochDays = windowStart.toEpochDays().toInt()
        )

        assertEquals(windowStart.toEpochDays().toInt(), range.startEpochDays)
        assertEquals(windowStart.toEpochDays().toInt(), range.endEpochDays)
    }

    @Test
    fun orderedEndBeforeStartClearsTheStartThroughTheBridge() {
        val range = NestedAppleBridge.orderedRangeForEnd(
            startEpochDays = windowEnd.toEpochDays().toInt(),
            endEpochDays = windowStart.toEpochDays().toInt()
        )

        assertEquals(Int.MIN_VALUE, range.startEpochDays)
        assertEquals(windowStart.toEpochDays().toInt(), range.endEpochDays)
    }

    @Test
    fun orderedRangeKeepsUnsetSidesAsSentinel() {
        val startOnly = NestedAppleBridge.orderedRangeForEnd(
            startEpochDays = windowStart.toEpochDays().toInt(),
            endEpochDays = Int.MIN_VALUE
        )
        assertEquals(windowStart.toEpochDays().toInt(), startOnly.startEpochDays)
        assertEquals(Int.MIN_VALUE, startOnly.endEpochDays)

        val endOnly = NestedAppleBridge.orderedRangeForStart(
            startEpochDays = Int.MIN_VALUE,
            endEpochDays = windowEnd.toEpochDays().toInt()
        )
        assertEquals(Int.MIN_VALUE, endOnly.startEpochDays)
        assertEquals(windowEnd.toEpochDays().toInt(), endOnly.endEpochDays)
    }

    @Test
    fun overdueRollingPresetHasNoWindowAndFiltersByDeadline() {
        val today = LocalDate(2026, 11, 16)
        assertNull(
            NestedAppleBridge.rollingWindow(
                presetName = "Overdue",
                todayEpochDays = today.toEpochDays().toInt()
            )
        )

        val roots = listOf(
            node("past", end = LocalDate(2026, 11, 15)),
            node("today", end = today),
            node("future", end = LocalDate(2026, 11, 17)),
            node("ongoing", start = LocalDate(2026, 11, 1), end = LocalDate(2026, 12, 1)),
            node("startOnly", start = LocalDate(2026, 11, 1)),
            node("undated")
        )
        val projection = NestedAppleBridge.filterOutlineProjection(
            roots = roots,
            overdueBeforeEpochDays = today.toEpochDays().toInt()
        )

        assertEquals(listOf("past"), ids(projection.roots))
    }

    @Test
    fun workingProjectionExcludesOverdueItemsWhenTodayIsGiven() {
        val today = LocalDate(2026, 11, 16)
        val roots = listOf(
            node("overdue", end = LocalDate(2026, 11, 15)),
            node("dueToday", end = today),
            node("future", end = LocalDate(2026, 11, 17)),
            node("startOnly", start = LocalDate(2026, 11, 1)),
            node("undated")
        )
        val filtered = NestedAppleBridge.filterOutlineProjection(
            roots = roots,
            workingOnly = true,
            todayEpochDays = today.toEpochDays().toInt()
        )

        assertEquals(listOf("dueToday", "future", "startOnly"), ids(filtered.roots))
    }

    @Test
    fun workingProjectionWithoutTodayKeepsOverdueItems() {
        val today = LocalDate(2026, 11, 16)
        val roots = listOf(
            node("overdue", end = LocalDate(2026, 11, 15)),
            node("dueToday", end = today)
        )
        val filtered = NestedAppleBridge.filterOutlineProjection(
            roots = roots,
            workingOnly = true
        )

        assertEquals(listOf("overdue", "dueToday"), ids(filtered.roots))
    }

    @Test
    fun rollingPresetNamesResolveToEpochDayWindows() {
        val today = LocalDate(2026, 11, 14)
        val window = assertNotNull(
            NestedAppleBridge.rollingWindow(
                presetName = "Last7Days",
                todayEpochDays = today.toEpochDays().toInt()
            )
        )

        assertEquals(LocalDate(2026, 11, 8).toEpochDays().toInt(), window.startEpochDays)
        assertEquals(today.toEpochDays().toInt(), window.endEpochDays)
        assertNull(
            NestedAppleBridge.rollingWindow(
                presetName = "ThisWeek",
                todayEpochDays = today.toEpochDays().toInt()
            )
        )
    }

    @Test
    fun nestedFocusRowsPromoteHighPrioritySubtreesWithinDepth() {
        val roots = listOf(
            node("plain", children = listOf(node("plain-child", priority = TaskPriority.High))),
            node(
                "high",
                priority = TaskPriority.High,
                children = listOf(
                    node("child", children = listOf(node("grandchild"))),
                    node("done", checked = true)
                )
            )
        )

        val rows = NestedAppleBridge.nestedFocusRows(
            roots = roots,
            maxDepth = 1,
            todayFocusIds = emptyList(),
            sourceKeys = listOf("high_priority")
        )

        // Only promoted branches are kept; a plain root's high-priority child
        // is promoted on its own, and checked rows are dropped.
        assertEquals(listOf("plain-child", "high", "child"), rows.map { it.item.id })
        assertEquals(listOf(0, 0, 1), rows.map { it.depth })
        assertEquals(listOf(false, true, false), rows.map { it.hasChildren })
    }

    @Test
    fun filterOutlineProjectionKeepsMarkedTodayFocusSubtree() {
        val roots = listOf(
            node(
                "root",
                children = listOf(
                    node("focus", parentId = "root", children = listOf(node("child", parentId = "focus"))),
                    node("other", parentId = "root")
                )
            )
        )

        val projection = NestedAppleBridge.filterOutlineProjection(
            roots = roots,
            todayFocusIds = listOf("focus"),
            todayFocusOnly = true
        )

        val root = projection.roots.single()
        assertEquals("root", root.item.id)
        assertEquals(listOf("focus"), root.children.map { it.item.id })
        assertEquals(listOf("child"), root.children.single().children.map { it.item.id })
        assertEquals(listOf("root"), projection.contextIds)
    }

    @Test
    fun workingTodayFocusKeepsCheckedMarkedRows() {
        val roots = listOf(node("focus", checked = true))

        val projection = NestedAppleBridge.filterOutlineProjection(
            roots = roots,
            workingOnly = true,
            todayFocusIds = listOf("focus"),
            todayFocusOnly = true
        )

        // Working + Today Focus must not silently drop a marked checked row:
        // the explicit focus scope wins over Working's implicit Hide Checked.
        assertEquals(listOf("focus"), projection.roots.map { it.item.id })
    }

    @Test
    fun rowDataForBatchesSummaryVisualsAndNumbering() {
        val rootItem = NestedListItem(
            id = "root",
            documentId = "doc-1",
            position = 0,
            text = "Root",
            numberingStyle = NestedNumberingStyle.Legal,
            createdAtMillis = 0L,
            updatedAtMillis = 0L
        )
        val childItem = NestedListItem(
            id = "child",
            documentId = "doc-1",
            parentId = "root",
            position = 0,
            text = "Child",
            checkboxEnabled = true,
            checked = true,
            actualMinutes = 5,
            createdAtMillis = 0L,
            updatedAtMillis = 0L
        )
        val childNode = NestedItemNode(item = childItem, ordinal = 2)
        val rootNode = NestedItemNode(item = rootItem, children = listOf(childNode), ordinal = 1)
        val tree = NestedDocumentTree(
            document = NestedDocument(
                id = "doc-1",
                title = "Doc",
                createdAtMillis = 0L,
                updatedAtMillis = 0L
            ),
            rootNodes = listOf(rootNode)
        )

        val rows = nestedRowDataFor(tree, listOf("child", "root"))

        assertEquals(2, rows.size)
        assertEquals("1.2", rows[0].numberText)
        assertEquals("0|0|5", rows[0].summaryRenderKey)
        assertEquals(
            NestedHighlighterGeometry.seedFor("child"),
            rows[0].highlighterSeed
        )
        assertNull(rows[1].numberText)
        assertEquals(1, rows[1].summary.doneTaskCount)
        assertEquals(1, rows[1].summary.totalTaskCount)
        assertEquals(5, rows[1].summary.trackedMinutes)
        assertEquals(
            NestedHighlighterGeometry.seedFor("root"),
            rows[1].highlighterSeed
        )
    }
}
