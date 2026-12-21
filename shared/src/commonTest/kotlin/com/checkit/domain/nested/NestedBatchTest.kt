package com.checkit.domain.nested

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class NestedBatchTest {
    private fun item(
        id: String,
        parentId: String? = null,
        position: Int = 0
    ) = NestedListItem(
        id = id,
        documentId = "doc",
        parentId = parentId,
        position = position,
        text = id,
        createdAtMillis = 0L,
        updatedAtMillis = 0L
    )

    private fun applyMoves(
        items: List<NestedListItem>,
        moves: List<NestedItemMove>
    ): Map<String, NestedListItem> {
        val byId = items.associateBy { it.id }.toMutableMap()
        for (move in moves) {
            val current = byId[move.itemId] ?: continue
            byId[move.itemId] = current.copy(parentId = move.parentId, position = move.position)
        }
        return byId
    }

    @Test
    fun normalizeDropsSelectedDescendants() {
        val items = listOf(
            item("a", null, 0),
            item("b", "a", 0),
            item("c", "b", 0),
            item("d", null, 1)
        )

        assertEquals(
            listOf("a", "d"),
            normalizeNestedSelectionIds(items, listOf("a", "b", "d"))
        )
    }

    @Test
    fun indentManyMovesSelectedBlockUnderPreviousSibling() {
        val items = listOf(
            item("a", null, 0),
            item("b", null, 1),
            item("c", null, 2),
            item("d", null, 3)
        )

        val moves = indentNestedItems(items, listOf("b", "c"))
        val result = applyMoves(items, moves)

        assertEquals("a", result.getValue("b").parentId)
        assertEquals(0, result.getValue("b").position)
        assertEquals("a", result.getValue("c").parentId)
        assertEquals(1, result.getValue("c").position)
        assertEquals(1, result.getValue("d").position)
    }

    @Test
    fun outdentManyMovesSelectedChildrenAfterParent() {
        val items = listOf(
            item("p", null, 0),
            item("a", "p", 0),
            item("b", "p", 1),
            item("c", "p", 2)
        )

        val moves = outdentNestedItems(items, listOf("a", "b"))
        val result = applyMoves(items, moves)

        assertEquals(null, result.getValue("a").parentId)
        assertEquals(1, result.getValue("a").position)
        assertEquals(null, result.getValue("b").parentId)
        assertEquals(2, result.getValue("b").position)
        assertEquals(null, result.getValue("p").parentId)
        assertEquals(0, result.getValue("p").position)
        assertEquals("p", result.getValue("c").parentId)
        assertEquals(0, result.getValue("c").position)
    }

    @Test
    fun moveManySwapsSelectedRunsOneStep() {
        val items = listOf(
            item("a", null, 0),
            item("b", null, 1),
            item("c", null, 2),
            item("d", null, 3)
        )

        val up = applyMoves(items, moveNestedItemsBy(items, listOf("b", "c"), -1))
        assertEquals(listOf("b", "c", "a", "d"), up.values.sortedBy { it.position }.map { it.id })

        val down = applyMoves(items, moveNestedItemsBy(items, listOf("b", "c"), 1))
        assertEquals(listOf("a", "d", "b", "c"), down.values.sortedBy { it.position }.map { it.id })
    }

    @Test
    fun moveUnderMovesAllSelectedRootsInOrder() {
        val items = listOf(
            item("dest", null, 0),
            item("a", null, 1),
            item("b", null, 2)
        )

        val result = applyMoves(
            items,
            moveNestedItemsUnder(items, listOf("a", "b"), "dest")
        )

        assertEquals("dest", result.getValue("a").parentId)
        assertEquals(0, result.getValue("a").position)
        assertEquals("dest", result.getValue("b").parentId)
        assertEquals(1, result.getValue("b").position)
    }

    @Test
    fun duplicateManyPlansContiguousPositions() {
        val items = listOf(
            item("a", null, 0),
            item("b", null, 1),
            item("c", null, 2)
        )
        var next = 0
        val plan = planNestedItemsDuplicate(
            items = items,
            selectedIds = listOf("a", "c"),
            newId = { "dup-${next++}" },
            nowMillis = 10L
        )
        val moved = applyMoves(items, plan.moves).toMutableMap()
        for (duplicate in plan.duplicates) moved[duplicate.id] = duplicate
        assertEquals(
            listOf("a", "dup-0", "b", "c", "dup-1"),
            moved.values.sortedBy { it.position }.map { it.id }
        )
    }

    @Test
    fun captureNestedSubtreesKeepsDisplayOrderAndDropsDescendants() {
        val root = NestedItemNode(
            item = item("root", null, 0),
            children = listOf(
                NestedItemNode(item = item("child", "root", 0))
            )
        )
        val other = NestedItemNode(item = item("other", null, 1))
        val tree = NestedDocumentTree(
            document = NestedDocument(
                id = "doc",
                title = "Doc",
                createdAtMillis = 0L,
                updatedAtMillis = 0L
            ),
            rootNodes = listOf(root, other)
        )

        val clip = assertNotNull(captureNestedSubtrees(tree, listOf("other", "child", "root")))
        assertEquals(listOf("root", "other"), clip.roots.map { it.item.id })
        assertTrue(clip.itemCount == 3)
    }
}
