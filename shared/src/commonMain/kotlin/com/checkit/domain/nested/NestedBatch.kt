package com.checkit.domain.nested

import com.checkit.domain.TaskPriority

/**
 * Drops selected ids that are descendants of another selected id. Structural
 * batch operations then act on each selected subtree root exactly once.
 * Preserves document order from [items].
 */
fun normalizeNestedSelectionIds(
    items: List<NestedListItem>,
    selectedIds: List<String>
): List<String> {
    if (selectedIds.isEmpty()) return emptyList()
    val wanted = selectedIds.toSet()
    val byId = items.associateBy { it.id }
    return items.map { it.id }.filter { id ->
        if (id !in wanted) return@filter false
        var parent = byId[id]?.parentId
        val visited = HashSet<String>()
        while (parent != null && visited.add(parent)) {
            if (parent in wanted) return@filter false
            parent = byId[parent]?.parentId
        }
        true
    }
}

/**
 * Moves every contiguous run of selected siblings down by one item in each
 * affected sibling group. Returns empty when nothing can move.
 */
fun moveNestedItemsBy(
    items: List<NestedListItem>,
    selectedIds: List<String>,
    delta: Int
): List<NestedItemMove> {
    if (delta == 0) return emptyList()
    val selected = normalizeNestedSelectionIds(items, selectedIds).toSet()
    if (selected.isEmpty()) return emptyList()
    val byId = items.associateBy { it.id }
    val groups = nestedSiblingGroups(items)
    val parentGroups = items.filter { it.id in selected }.map { it.parentId }.distinct()
    for (parentId in parentGroups) {
        val group = groups[parentId] ?: continue
        val selectedInGroup = group.filter { it in selected }.toSet()
        if (selectedInGroup.isEmpty()) continue
        val runs = mutableListOf<Pair<Int, Int>>()
        var i = 0
        while (i < group.size) {
            if (group[i] in selectedInGroup) {
                val start = i
                while (i + 1 < group.size && group[i + 1] in selectedInGroup) i++
                runs.add(start to i)
            }
            i++
        }
        if (delta < 0) {
            for ((start, end) in runs) {
                if (start <= 0) continue
                val previous = group.removeAt(start - 1)
                group.add(end, previous)
            }
        } else {
            for ((start, end) in runs.asReversed()) {
                if (end >= group.lastIndex) continue
                val next = group.removeAt(end + 1)
                group.add(start, next)
            }
        }
    }
    return nestedMovesFor(items, groups, byId)
}

/** Indents each selected sibling run under the previous sibling of its first item. */
fun indentNestedItems(
    items: List<NestedListItem>,
    selectedIds: List<String>
): List<NestedItemMove> {
    val selected = normalizeNestedSelectionIds(items, selectedIds)
    if (selected.isEmpty()) return emptyList()
    val selectedSet = selected.toSet()
    val byId = items.associateBy { it.id }
    val groups = nestedSiblingGroups(items)
    val parentGroups = selected.map { byId[it]?.parentId }.distinct()
    for (parentId in parentGroups) {
        val group = groups[parentId] ?: continue
        val selectedInGroup = group.filter { it in selectedSet }
        if (selectedInGroup.isEmpty()) continue
        val firstSelected = group.indexOfFirst { it in selectedSet }
        if (firstSelected <= 0) continue
        val newParentId = group[firstSelected - 1]
        group.removeAll { it in selectedSet }
        val target = groups.getOrPut(newParentId) { mutableListOf() }
        target.addAll(selectedInGroup)
    }
    return nestedMovesFor(items, groups, byId)
}

/** Outdents selected items to sit directly after their parent. */
fun outdentNestedItems(
    items: List<NestedListItem>,
    selectedIds: List<String>
): List<NestedItemMove> {
    val selected = normalizeNestedSelectionIds(items, selectedIds)
    if (selected.isEmpty()) return emptyList()
    val selectedSet = selected.toSet()
    val byId = items.associateBy { it.id }
    val groups = nestedSiblingGroups(items)
    val parentGroups = selected.mapNotNull { byId[it]?.parentId }.distinct()
    for (parentId in parentGroups) {
        val parent = byId[parentId] ?: continue
        val group = groups[parentId] ?: continue
        val selectedInGroup = group.filter { it in selectedSet }
        if (selectedInGroup.isEmpty()) continue
        group.removeAll { it in selectedSet }
        val parentGroup = groups[parent.parentId] ?: continue
        val parentIndex = parentGroup.indexOf(parentId)
        if (parentIndex < 0) continue
        parentGroup.addAll(parentIndex + 1, selectedInGroup)
    }
    return nestedMovesFor(items, groups, byId)
}

/** Sorts the children of [parentId] by [orderName] (`NestedSortOrder` name). */
fun sortNestedChildren(
    items: List<NestedListItem>,
    parentId: String?,
    orderName: String
): List<NestedItemMove> {
    val order = runCatching { NestedSortOrder.valueOf(orderName) }.getOrNull() ?: return emptyList()
    val siblings = items.filter { it.parentId == parentId }
        .sortedWith(compareBy<NestedListItem> { it.position }.thenBy { it.id })
    if (siblings.size < 2) return emptyList()
    val comparator = when (order) {
        NestedSortOrder.NameAsc -> compareBy<NestedListItem> { it.text.lowercase() }
        NestedSortOrder.AddedDesc -> compareByDescending<NestedListItem> { it.createdAtMillis }
        NestedSortOrder.CompletedDesc -> compareByDescending<NestedListItem> { it.completedAtMillis ?: Long.MIN_VALUE }
        NestedSortOrder.UncheckedFirst -> compareBy<NestedListItem> { it.checked }
        NestedSortOrder.PriorityDesc -> compareBy<NestedListItem> { it.priority.sortRank() }
    }.thenBy { it.position }.thenBy { it.id }
    val ordered = siblings.sortedWith(comparator)
    return ordered.mapIndexedNotNull { index, item ->
        if (item.position != index) NestedItemMove(item.id, parentId, index) else null
    }
}

private fun TaskPriority.sortRank(): Int = when (this) {
    TaskPriority.High -> 0
    TaskPriority.Medium -> 1
    TaskPriority.Low -> 2
    TaskPriority.None -> 3
}

/** Moves selected roots to the start or end of their sibling group as a block. */
fun moveNestedItemsToEdge(
    items: List<NestedListItem>,
    selectedIds: List<String>,
    first: Boolean
): List<NestedItemMove> {
    val selected = normalizeNestedSelectionIds(items, selectedIds).toSet()
    if (selected.isEmpty()) return emptyList()
    val byId = items.associateBy { it.id }
    val groups = nestedSiblingGroups(items)
    val parentGroups = items.filter { it.id in selected }.map { it.parentId }.distinct()
    for (parentId in parentGroups) {
        val group = groups[parentId] ?: continue
        val selectedInGroup = group.filter { it in selected }
        if (selectedInGroup.isEmpty()) continue
        val remaining = group.filterNot { it in selected }
        val reordered = if (first) selectedInGroup + remaining else remaining + selectedInGroup
        groups[parentId] = reordered.toMutableList()
    }
    return nestedMovesFor(items, groups, byId)
}

/** Moves all selected roots under [destinationId], preserving their order. */
fun moveNestedItemsUnder(
    items: List<NestedListItem>,
    selectedIds: List<String>,
    destinationId: String
): List<NestedItemMove> {
    val selected = normalizeNestedSelectionIds(items, selectedIds)
    if (selected.isEmpty()) return emptyList()
    val byId = items.associateBy { it.id }
    byId[destinationId] ?: return emptyList()
    if (destinationId in selected) return emptyList()
    if (selected.any { ancestorChainContains(byId, destinationId, it) }) return emptyList()
    val groups = nestedSiblingGroups(items)
    val selectedSet = selected.toSet()
    for (group in groups.values) group.removeAll { it in selectedSet }
    val target = groups.getOrPut(destinationId) { mutableListOf() }
    target.addAll(selected)
    return nestedMovesFor(items, groups, byId)
}

/**
 * Moves selected roots to [newParentId] at [newIndex] (gap index excluding
 * the moved rows). Returns empty on cycles or when nothing changes.
 */
fun moveNestedItemsToPosition(
    items: List<NestedListItem>,
    selectedIds: List<String>,
    newParentId: String?,
    newIndex: Int
): List<NestedItemMove> {
    val selected = normalizeNestedSelectionIds(items, selectedIds)
    if (selected.isEmpty()) return emptyList()
    val byId = items.associateBy { it.id }
    if (newParentId != null) {
        if (newParentId in selected || selected.any { ancestorChainContains(byId, newParentId, it) }) {
            return emptyList()
        }
    }
    val groups = nestedSiblingGroups(items)
    val selectedSet = selected.toSet()
    for (group in groups.values) group.removeAll { it in selectedSet }
    val target = groups.getOrPut(newParentId) { mutableListOf() }
    val index = newIndex.coerceIn(0, target.size)
    target.addAll(index, selected)
    return nestedMovesFor(items, groups, byId)
}

data class NestedDuplicatePlan(
    val moves: List<NestedItemMove>,
    val duplicates: List<NestedListItem>
)

/**
 * Plans [selectedIds] as next-sibling copies (excluding descendants), keeping
 * sibling positions contiguous. Existing siblings are moved by [moves];
 * inserts are ready for `addNestedSubtree`.
 */
fun planNestedItemsDuplicate(
    items: List<NestedListItem>,
    selectedIds: List<String>,
    newId: () -> String,
    nowMillis: Long,
    dateOffsetDays: Int = 0,
    clearDates: Boolean = false
): NestedDuplicatePlan {
    val selected = normalizeNestedSelectionIds(items, selectedIds).toSet()
    if (selected.isEmpty()) return NestedDuplicatePlan(emptyList(), emptyList())
    val byId = items.associateBy { it.id }
    val groups = nestedSiblingGroups(items)
    val finalGroups = LinkedHashMap<String?, MutableList<String>>()
    val duplicates = mutableListOf<NestedListItem>()
    for ((parentId, group) in groups) {
        val newOrder = mutableListOf<String>()
        for (id in group) {
            newOrder.add(id)
            if (id !in selected) continue
            val duplicate = planNestedItemDuplicate(
                items = items,
                itemId = id,
                newId = newId(),
                nowMillis = nowMillis,
                dateOffsetDays = dateOffsetDays,
                clearDates = clearDates
            ) ?: continue
            duplicates.add(duplicate.copy(parentId = parentId))
            newOrder.add(duplicate.id)
        }
        finalGroups[parentId] = newOrder
    }
    val moves = nestedMovesFor(items, finalGroups, byId)
    val positionedDuplicates = duplicates.map { duplicate ->
        val group = finalGroups[duplicate.parentId]
        val index = group?.indexOf(duplicate.id) ?: duplicate.position
        duplicate.copy(position = index)
    }
    return NestedDuplicatePlan(moves, positionedDuplicates)
}

/** Multi-root clip preserving tree display order and removing selected descendants. */
fun captureNestedSubtrees(
    tree: NestedDocumentTree,
    itemIds: List<String>
): NestedSubtreeClip? {
    val ids = normalizeNestedSelectionIds(tree.flatItems, itemIds)
    if (ids.isEmpty()) return null
    val roots = ids.mapNotNull { tree.nodeById[it] }
    if (roots.isEmpty()) return null
    return NestedSubtreeClip(roots = roots, sourceDocumentId = tree.document.id)
}

private fun ancestorChainContains(
    byId: Map<String, NestedListItem>,
    startId: String?,
    ancestorId: String
): Boolean {
    var cursor = startId
    val visited = HashSet<String>()
    while (cursor != null && visited.add(cursor)) {
        if (cursor == ancestorId) return true
        cursor = byId[cursor]?.parentId
    }
    return false
}

private fun nestedSiblingGroups(
    items: List<NestedListItem>
): MutableMap<String?, MutableList<String>> {
    val groups = LinkedHashMap<String?, MutableList<String>>()
    items.groupBy { it.parentId }.forEach { (parentId, siblings) ->
        groups[parentId] = siblings
            .sortedWith(compareBy<NestedListItem> { it.position }.thenBy { it.id })
            .map { it.id }
            .toMutableList()
    }
    return groups
}

private fun nestedMovesFor(
    items: List<NestedListItem>,
    groups: Map<String?, List<String>>,
    byId: Map<String, NestedListItem>
): List<NestedItemMove> {
    val moves = mutableListOf<NestedItemMove>()
    for ((parentId, ids) in groups) {
        ids.forEachIndexed { index, id ->
            val item = byId[id] ?: return@forEachIndexed
            if (item.parentId != parentId || item.position != index) {
                moves.add(NestedItemMove(itemId = id, parentId = parentId, position = index))
            }
        }
    }
    return moves
}
