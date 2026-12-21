package com.checkit.domain.usecase

import com.checkit.data.CheckItRepository
import com.checkit.domain.nested.NestedListItem
import com.checkit.ui.tasks.FakeCheckItRepository
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CollapseAllUseCaseTest {

    private fun item(
        id: String,
        parentId: String?,
        position: Int = 0,
        collapsed: Boolean = false
    ) = NestedListItem(
        id = id,
        documentId = "doc-1",
        parentId = parentId,
        position = position,
        text = "item $id",
        collapsed = collapsed,
        createdAtMillis = 0L,
        updatedAtMillis = 0L,
    )

    private fun tree() = listOf(
        item("root", null, 0),
        item("a", "root", 0),
        item("a1", "a", 0),
        item("b", "root", 1, collapsed = true),
        item("b1", "b", 0),
        item("leaf", null, 1),
    )

    @Test
    fun batchSelectionWinsScope() {
        val scope = resolveCollapseScopeRoots(
            items = tree(),
            selectedIds = setOf("b"),
            selectedItemId = "a",
            focusedItemId = null
        )
        assertEquals(listOf("b"), scope)
    }

    @Test
    fun selectedParentBeatsFocus() {
        val scope = resolveCollapseScopeRoots(
            items = tree(),
            selectedIds = emptySet(),
            selectedItemId = "a",
            focusedItemId = "b"
        )
        assertEquals(listOf("a"), scope)
    }

    @Test
    fun leafSelectionFallsBackToFocus() {
        val scope = resolveCollapseScopeRoots(
            items = tree(),
            selectedIds = emptySet(),
            selectedItemId = "leaf",
            focusedItemId = "b"
        )
        assertEquals(listOf("b"), scope)
    }

    @Test
    fun noSelectionOrFocusMeansWholeDocument() {
        val scope = resolveCollapseScopeRoots(
            items = tree(),
            selectedIds = emptySet(),
            selectedItemId = null,
            focusedItemId = null
        )
        assertTrue(scope.isEmpty())
    }

    @Test
    fun collapseWholeDocCollectsExpandedParentsOnly() {
        val ids = collapsibleIdsInScopes(tree(), emptyList(), collapsed = true)
        assertEquals(setOf("root", "a"), ids.toSet())
    }

    @Test
    fun expandWholeDocCollectsCollapsedParentsOnly() {
        val ids = collapsibleIdsInScopes(tree(), emptyList(), collapsed = false)
        assertEquals(listOf("b"), ids)
    }

    @Test
    fun scopedCollapseExcludesScopeRootItself() {
        val ids = collapsibleIdsInScopes(tree(), listOf("root"), collapsed = true)
        assertEquals(setOf("a"), ids.toSet())
    }

    @Test
    fun scopedExpandStillIncludesScopeRoot() {
        val ids = collapsibleIdsInScopes(tree(), listOf("b"), collapsed = false)
        assertEquals(listOf("b"), ids)
    }

    @Test
    fun leavesNeverIncluded() {
        val ids = collapsibleIdsInScopes(
            listOf(item("lonely", null, collapsed = true)),
            emptyList(),
            collapsed = false
        )
        assertTrue(ids.isEmpty())
    }

    private class RecordingRepo(
        delegate: FakeCheckItRepository = FakeCheckItRepository()
    ) : CheckItRepository by delegate {
        val calls = mutableListOf<Pair<List<String>, Boolean>>()
        override suspend fun setNestedItemsCollapsed(itemIds: List<String>, collapsed: Boolean) {
            calls += itemIds to collapsed
        }
    }

    @Test
    fun useCaseCollapsesOnlyStaleParents() = runTest {
        val repo = RecordingRepo()
        SetNestedItemsCollapsedUseCase(repo)(tree(), listOf("root"), true)
        assertEquals(1, repo.calls.size)
        assertEquals(setOf("a"), repo.calls.single().first.toSet())
        assertEquals(true, repo.calls.single().second)
    }

    @Test
    fun useCaseIsNoopWhenNothingStale() = runTest {
        val repo = RecordingRepo()
        SetNestedItemsCollapsedUseCase(repo)(tree(), listOf("leaf"), true)
        assertTrue(repo.calls.isEmpty())
    }

    @Test
    fun collapseToLevelLimitsVisibleDepthAndExpandsAncestors() {
        val items = tree()
        // Level 1: collapse all non-leaf rows, including expanded root/a.
        val level1 = collapsibleIdsInScopesToLevel(items, emptyList(), 1, collapsed = true)
        assertEquals(setOf("root", "a"), level1.toSet())

        // Level 2: keep roots expanded, collapse non-leaf children.
        val level2 = collapsibleIdsInScopesToLevel(items, emptyList(), 2, collapsed = true)
        assertEquals(listOf("a"), level2)

        // Level 3: expand depth 0..1 parents, collapse depth 2+ parents.
        val level3 = collapsibleIdsInScopesToLevel(items, emptyList(), 3, collapsed = true)
        assertEquals(listOf("b"), level3)
    }

    @Test
    fun expandToLevelOnlyExpandsParentsAboveLevel() {
        val collapsedRootTree = listOf(
            item("root", null, 0, collapsed = true),
            item("a", "root", 0, collapsed = true),
            item("a1", "a", 0, collapsed = true),
            item("a2", "a1", 0)
        )
        // Level 1 is a no-op: roots are already the visible top level.
        assertTrue(
            collapsibleIdsInScopesToLevel(collapsedRootTree, emptyList(), 1, collapsed = false).isEmpty()
        )
        // Level 2 expands only the root (parent above level 2).
        assertEquals(
            listOf("root"),
            collapsibleIdsInScopesToLevel(collapsedRootTree, emptyList(), 2, collapsed = false)
        )
        // Level 3 also expands level-2 parents.
        assertEquals(
            listOf("root", "a"),
            collapsibleIdsInScopesToLevel(collapsedRootTree, emptyList(), 3, collapsed = false)
        )
    }

    @Test
    fun levelOperationsRespectScopeRoots() {
        val items = tree()
        // Scoped to "a": relative root a is level 1, a1 level 2.
        val expand = collapsibleIdsInScopesToLevel(items, listOf("a"), 2, collapsed = false)
        assertTrue(expand.isEmpty())
        val collapse = collapsibleIdsInScopesToLevel(items, listOf("a"), 1, collapsed = true)
        assertEquals(listOf("a"), collapse)
    }

    @Test
    fun setIdsWritesExactlyTheGivenIds() = runTest {
        val repo = RecordingRepo()
        SetNestedItemsCollapsedUseCase(repo).setIds(listOf("a", "b"), false)

        assertEquals(1, repo.calls.size)
        assertEquals(listOf("a", "b"), repo.calls.single().first)
        assertEquals(false, repo.calls.single().second)
    }
}
