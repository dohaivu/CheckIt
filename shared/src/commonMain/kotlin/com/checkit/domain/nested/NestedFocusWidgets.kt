package com.checkit.domain.nested

import com.checkit.domain.TaskPriority

/**
 * Promotes topmost actionable high-priority items to roots for glanceable
 * widgets: unchecked P1 items with no matched ancestor. Descendants are kept
 * (any priority) down to [maxDepth] levels below each promoted root;
 * checked subtrees are pruned entirely and collapse is ignored. Pure.
 */
fun focusSubtrees(roots: List<NestedItemNode>, maxDepth: Int = 2): List<NestedItemNode> {
    val out = mutableListOf<NestedItemNode>()
    fun collect(node: NestedItemNode, ancestorMatched: Boolean, depthBelow: Int): NestedItemNode? {
        if (node.item.checked) return null
        val matches = !ancestorMatched && node.item.priority == TaskPriority.High
        if (!ancestorMatched && !matches) {
            node.children.forEach { collect(it, ancestorMatched = false, depthBelow = 0)?.let(out::add) }
            return null
        }
        if (ancestorMatched && depthBelow > maxDepth) return null
        val nextDepth = if (matches) 1 else depthBelow + 1
        val keptChildren = node.children.mapNotNull { collect(it, ancestorMatched = true, depthBelow = nextDepth) }
        return node.copy(children = keptChildren)
    }
    roots.forEach { collect(it, ancestorMatched = false, depthBelow = 0)?.let(out::add) }
    return out
}

/** One flattened focus row: the item, its depth below the promoted root, and whether it has children. */
data class FocusRow(
    val item: NestedListItem,
    val depth: Int,
    val hasChildren: Boolean
)

/** Which rows a Nested Lists focus widget/menu shows. */
enum class NestedFocusSource(val key: String, val label: String) {
    HighPriority("high_priority", "High priority"),
    TodayFocus("today_focus", "Today focus");

    companion object {
        /** Existing widgets default to high priority when nothing is stored. */
        val Default: Set<NestedFocusSource> = setOf(HighPriority)

        fun fromKey(key: String?): NestedFocusSource? =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) }

        fun setFromKeys(keys: Iterable<String>?): Set<NestedFocusSource> =
            keys?.mapNotNull(::fromKey)?.toSet() ?: Default
    }
}

/**
 * Rows for the focus widget/menu. [sources] selects the independent sections:
 * high-priority subtrees and Today Focus subtrees, both capped at [maxDepth].
 * When both are on, high-priority rows come first; a Today Focus subtree whose
 * root is already shown is omitted so its children cannot be orphaned.
 * Checked rows stay hidden in every mode.
 */
fun buildNestedFocusRows(
    roots: List<NestedItemNode>,
    maxDepth: Int,
    sources: Set<NestedFocusSource>,
    todayFocusIds: Set<String>
): List<FocusRow> {
    if (sources.isEmpty()) return emptyList()
    val priorityRows = if (NestedFocusSource.HighPriority in sources) {
        flattenFocusRows(focusSubtrees(roots, maxDepth))
    } else {
        emptyList()
    }
    val todayRows = if (NestedFocusSource.TodayFocus in sources) {
        flattenFocusRows(todayFocusSubtrees(roots, todayFocusIds, maxDepth))
    } else {
        emptyList()
    }
    if (todayRows.isEmpty()) return priorityRows
    if (priorityRows.isEmpty()) return todayRows
    val priorityIds = priorityRows.mapTo(HashSet(priorityRows.size)) { it.item.id }
    // A mark already shown inside a high-priority subtree would be deduped,
    // orphaning the rest of its Today Focus subtree. Skip that whole subtree;
    // marks outside the high-priority rows are added in full.
    val extras = ArrayList<FocusRow>()
    var skipSubtree = false
    for (row in todayRows) {
        if (row.depth == 0) skipSubtree = row.item.id in priorityIds
        if (!skipSubtree) extras += row
    }
    if (extras.isEmpty()) return priorityRows
    val seen = HashSet<String>(priorityIds)
    val extraRows = extras.filter { seen.add(it.item.id) }
    return priorityRows + extraRows
}

/**
 * Promotes Today Focus marks to roots, keeping descendants down to [maxDepth]
 * levels below each root and pruning checked subtrees (otherwise identical to
 * [focusSubtrees]). A mark already shown inside an accepted root's depth
 * window is not duplicated; a mark below that window is promoted on its own so
 * deep marks cannot get lost.
 */
fun todayFocusSubtrees(
    roots: List<NestedItemNode>,
    itemIds: Set<String>,
    maxDepth: Int = 2
): List<NestedItemNode> {
    if (itemIds.isEmpty()) return emptyList()
    val out = mutableListOf<NestedItemNode>()

    fun keep(node: NestedItemNode, levelsLeft: Int): NestedItemNode? {
        if (node.item.checked) return null
        val children = if (levelsLeft > 0) {
            node.children.mapNotNull { keep(it, levelsLeft - 1) }
        } else {
            emptyList()
        }
        return node.copy(children = children)
    }

    fun visit(node: NestedItemNode, acceptedDepth: Int?) {
        if (node.item.checked) return
        if (acceptedDepth != null) {
            if (acceptedDepth < maxDepth) {
                // Inside a retained window; a nested mark is already shown.
                node.children.forEach { visit(it, acceptedDepth + 1) }
            } else {
                // Below the retained window: look for marks that can promote.
                node.children.forEach { visit(it, null) }
            }
            return
        }
        if (node.item.id in itemIds) {
            keep(node, maxDepth)?.let(out::add)
            node.children.forEach { visit(it, 1) }
        } else {
            node.children.forEach { visit(it, null) }
        }
    }

    roots.forEach { visit(it, null) }
    return out
}

/** Flattens kept subtrees to rows with depth relative to each root. */
fun flattenFocusRows(roots: List<NestedItemNode>): List<FocusRow> =
    buildList {
        val stack = ArrayDeque<Pair<NestedItemNode, Int>>()
        roots.asReversed().forEach { stack.addLast(it to 0) }
        while (stack.isNotEmpty()) {
            val (node, depth) = stack.removeLast()
            add(FocusRow(node.item, depth, node.children.isNotEmpty()))
            node.children.asReversed().forEach { stack.addLast(it to depth + 1) }
        }
    }
