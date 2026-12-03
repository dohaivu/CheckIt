package com.checkit.domain.nested

import com.checkit.domain.MetricUnit
import com.checkit.domain.TaskPriority
import kotlinx.datetime.LocalDate

/**
 * Filtered outline plus the context metadata views use for quiet rows:
 *
 * - [roots]: the pruned tree, same shape as [filterNestedTree] returns.
 * - [contextIds]: items kept only to hold matches under their ancestors.
 *   They are scaffolding, not work, and views render them muted. Empty when
 *   no positive criterion is active.
 */
class NestedOutlineProjection(
    val roots: List<NestedItemNode>,
    val contextIds: List<String>
)

/**
 * Prunes the tree, keeping only nodes that overlap with [start] to [end]
 * (inclusive) OR have descendants that do. Supports text [query] and [hideChecked] status.
 *
 * Thin wrapper over [filterNestedTreeWithContext] for callers that only need
 * the pruned roots.
 *
 * With [workingOnly], the finder-filtered regions are refined to working
 * items (see [isWorkingItem]) in a second pass — same ancestor/descendant
 * keep semantics as the other positive filters. Two passes (instead of one
 * AND pass) so a query-matching parent with working children, or vice
 * versa, isn't pruned to nothing. Working implies hide-checked: done work
 * is noise in a needs-attention view (All stays for review).
 *
 * @param today when set, [workingOnly] also drops overdue items (an end date
 *   before [today]); overdue work belongs to the Overdue criterion instead.
 * @param minPriority inclusive priority floor (High, Medium+, Low+); null
 *   means any priority.
 * @param todayFocusIds Today Focus roots. In Working mode they stay visible
 *   without their own working criteria; explicit filters still apply.
 * @param todayFocusOnly restricts the outline to [todayFocusIds] subtrees.
 *
 * The wrapper simply drops [NestedOutlineProjection.contextIds].
 */
fun filterNestedTree(
    roots: List<NestedItemNode>,
    start: LocalDate? = null,
    end: LocalDate? = null,
    query: String = "",
    hideChecked: Boolean = false,
    selectedTagIds: Set<String> = emptySet(),
    workingOnly: Boolean = false,
    overdueBefore: LocalDate? = null,
    today: LocalDate? = null,
    minPriority: TaskPriority? = null,
    todayFocusIds: Set<String> = emptySet(),
    todayFocusOnly: Boolean = false
): List<NestedItemNode> =
    filterNestedTreeWithContext(
        roots = roots,
        start = start,
        end = end,
        query = query,
        hideChecked = hideChecked,
        selectedTagIds = selectedTagIds,
        workingOnly = workingOnly,
        overdueBefore = overdueBefore,
        today = today,
        minPriority = minPriority,
        todayFocusIds = todayFocusIds,
        todayFocusOnly = todayFocusOnly
    ).roots

/**
 * [filterNestedTree] plus the ancestor-context metadata described on
 * [NestedOutlineProjection].
 *
 * @param includeNotesInQuery when true, [query] also matches notes; defaults
 *   to false so search narrows by item titles only.
 * @param overdueBefore when set, keeps items whose inclusive end date is
 *   strictly before it. Used by [NestedRollingPreset.Overdue], which cannot be
 *   expressed as an overlapping date window.
 * @param today when set, [workingOnly] also excludes overdue items, so the
 *   Working view only shows work that is still current.
 * @param minPriority inclusive priority floor; null means any priority.
 * @param todayFocusIds Today Focus roots, used for Working inclusion and as
 *   the scope for [todayFocusOnly].
 * @param todayFocusOnly restricts the outline to marked Today Focus subtrees
 *   (plus ancestor context) and still applies the explicit criteria.
 *
 * Iterative on purpose: nested lists have no depth limit, and this walk runs
 * on the UI filtering path. It also avoids copying the tree at all when no
 * criterion is active, so opening the filter bar stays free.
 */
fun filterNestedTreeWithContext(
    roots: List<NestedItemNode>,
    start: LocalDate? = null,
    end: LocalDate? = null,
    query: String = "",
    hideChecked: Boolean = false,
    selectedTagIds: Set<String> = emptySet(),
    workingOnly: Boolean = false,
    includeNotesInQuery: Boolean = false,
    overdueBefore: LocalDate? = null,
    today: LocalDate? = null,
    minPriority: TaskPriority? = null,
    todayFocusIds: Set<String> = emptySet(),
    todayFocusOnly: Boolean = false
): NestedOutlineProjection {
    val hasPositiveCriteria = (start != null && end != null) ||
        query.isNotBlank() ||
        selectedTagIds.isNotEmpty() ||
        overdueBefore != null ||
        minPriority != null ||
        todayFocusOnly

    // Both passes share the quick-filter clauses so they cannot drift.
    fun runPass(
        passRoots: List<NestedItemNode>,
        passStart: LocalDate?,
        passEnd: LocalDate?,
        passQuery: String,
        passHideChecked: Boolean,
        passTagIds: Set<String>,
        passWorkingOnly: Boolean,
        passOverdueBefore: LocalDate?,
        passToday: LocalDate?
    ): List<FilteredNestedNode> = filterNestedTreePass(
        roots = passRoots,
        start = passStart,
        end = passEnd,
        query = passQuery,
        hideChecked = passHideChecked,
        selectedTagIds = passTagIds,
        workingOnly = passWorkingOnly,
        includeNotesInQuery = includeNotesInQuery,
        overdueBefore = passOverdueBefore,
        today = passToday,
        minPriority = minPriority,
        todayFocusIds = todayFocusIds,
        todayFocusOnly = todayFocusOnly
    )

    val filtered: List<FilteredNestedNode> = when {
        // Working alone: the first pass would copy the whole tree unchanged,
        // and Working already implies hide-checked.
        workingOnly && !hasPositiveCriteria ->
            runPass(roots, null, null, "", true, emptySet(), true, null, today)
        // Nothing narrows the tree: preserve identity so an idle filter bar
        // doesn't deep-copy the outline or invalidate the caller's cache.
        !workingOnly && !hasPositiveCriteria && !hideChecked ->
            return NestedOutlineProjection(roots, emptyList())
        else -> {
            val firstPass = runPass(
                roots, start, end, query, hideChecked, selectedTagIds, false,
                overdueBefore, null
            )
            if (workingOnly) {
                runPass(
                    firstPass.map { it.node }, null, null, "", true, emptySet(), true,
                    null, today
                )
            } else {
                firstPass
            }
        }
    }
    return NestedOutlineProjection(
        roots = filtered.map { it.node },
        contextIds = collectContextIds(filtered)
    )
}

/** A "working" item carries actionable state: priority, due date, an enabled
 * date-based metric, an open checkbox, visible progress, or tracked time.
 * When [today] is given, overdue items (end date before [today]) are not
 * working: they belong to the Overdue criterion instead. */
fun isWorkingItem(item: NestedListItem, today: LocalDate? = null): Boolean {
    if (today != null && item.endDate != null && item.endDate < today) return false
    return item.priority != TaskPriority.None ||
            item.startDate != null || item.endDate != null ||
            item.manualMetrics.any { it.enabled && (it.unit == MetricUnit.Countdown || it.unit == MetricUnit.DueDate) } ||
            (item.checkboxEnabled && !item.checked) ||
            item.progressPercent != null ||
            item.actualMinutes > 0
}

/**
 * True when this row is still an open deadline: an unchecked checklist task or
 * an unfinished date-based metric. Finished work and plain dated notes are not
 * deadlines, so a past range on them must not be painted as a miss.
 */
fun NestedListItem.isOpenDeadlineItem(): Boolean =
    !checked && (
        checkboxEnabled ||
            manualMetrics.any {
                it.enabled && !it.isCompleted &&
                    (it.unit == MetricUnit.Countdown || it.unit == MetricUnit.DueDate)
            }
        )

/** True when an open deadline's inclusive end date has passed. */
fun NestedListItem.hasMissedDeadline(today: LocalDate): Boolean =
    isOpenDeadlineItem() && endDate != null && endDate < today

/** One kept node with the match bookkeeping the context metadata is built from. */
private class FilteredNestedNode(
    val node: NestedItemNode,
    val children: List<FilteredNestedNode>,
    /** Satisfies the filter directly. */
    val matchesSelf: Boolean,
    /** Kept because an ancestor matched, not for a match of its own. */
    val isForced: Boolean
)

/** Iterative post-order frame for [filterNestedTreePass]. */
private class FilterFrame(
    val node: NestedItemNode,
    val forceKeep: Boolean,
    val matchesSelf: Boolean,
    val shouldForceKeepDescendants: Boolean,
    /** Inside a force-included (Today Focus) subtree. */
    val inFocusSubtree: Boolean = false
) {
    var expanded = false
}

/**
 * One filter pass over [roots]. Keeps matches, everything below a match, and
 * the ancestors needed to reach them; returns the kept roots in sibling order.
 *
 * [todayFocusIds] are Today Focus roots. With [todayFocusOnly] false they
 * bypass only the Working criterion (explicit priority/search/date/tag
 * filters still apply), their whole subtree is kept, and checked pruning is
 * bypassed along the path to them. With [todayFocusOnly] true the outline is
 * restricted to those roots: only a marked root that also satisfies the
 * explicit criteria matches, while the focus path and subtree still bypass
 * checked pruning (an explicit Today Focus filter is stronger than Working's
 * implicit Hide Checked).
 */
private fun filterNestedTreePass(
    roots: List<NestedItemNode>,
    start: LocalDate?,
    end: LocalDate?,
    query: String,
    hideChecked: Boolean,
    selectedTagIds: Set<String>,
    workingOnly: Boolean,
    includeNotesInQuery: Boolean,
    overdueBefore: LocalDate?,
    today: LocalDate?,
    minPriority: TaskPriority? = null,
    todayFocusIds: Set<String> = emptySet(),
    todayFocusOnly: Boolean = false
): List<FilteredNestedNode> {
    if (roots.isEmpty()) return emptyList()
    val results = HashMap<String, FilteredNestedNode>(roots.size * 2)
    val stack = ArrayDeque<FilterFrame>()
    val focusPathIds = focusAncestorIdsOf(roots, todayFocusIds)

    fun push(node: NestedItemNode, forceKeep: Boolean, inFocusSubtree: Boolean) {
        val isFocusRoot = node.item.id in todayFocusIds
        val focusBranch = inFocusSubtree || isFocusRoot
        val keepChecked = focusBranch || node.item.id in focusPathIds
        // Hide Checked prunes checked rows except on the Today Focus
        // path/subtree: an explicit focus scope wins over Working's implicit
        // hide-checked, and the editor shows marked checked rows too.
        if (hideChecked && node.item.checked && !keepChecked) return
        val criteriaMatch = matchesNestedFilter(
            node.item, start, end, query, selectedTagIds, includeNotesInQuery,
            overdueBefore, minPriority
        )
        val workingMatch = !workingOnly || isWorkingItem(node.item, today)
        // Today Focus force-inclusion only bypasses the Working criterion:
        // explicit quick filters (priority, search, date, tags) still apply to
        // the marked roots. The same holds when Today Focus is the filter
        // itself, so focus items stay visible in Working mode even when they
        // carry no working criteria.
        val matchesSelf = when {
            todayFocusOnly -> isFocusRoot && criteriaMatch
            isFocusRoot -> criteriaMatch
            else -> criteriaMatch && workingMatch
        }
        stack.addLast(
            FilterFrame(
                node = node,
                forceKeep = forceKeep,
                matchesSelf = matchesSelf,
                shouldForceKeepDescendants = forceKeep || matchesSelf,
                inFocusSubtree = focusBranch
            )
        )
    }

    roots.asReversed().forEach { push(it, forceKeep = false, inFocusSubtree = false) }
    while (stack.isNotEmpty()) {
        val frame = stack.last()
        if (!frame.expanded) {
            frame.expanded = true
            frame.node.children.asReversed().forEach { child ->
                push(child, frame.shouldForceKeepDescendants, frame.inFocusSubtree)
            }
            continue
        }
        stack.removeLast()
        val keptChildren = frame.node.children.mapNotNull { results[it.item.id] }
        // Keep the node if an ancestor matched, it matched itself, or it has
        // a kept descendant (ancestor context).
        if (!frame.shouldForceKeepDescendants && keptChildren.isEmpty()) continue
        results[frame.node.item.id] = FilteredNestedNode(
            node = frame.node.copy(children = keptChildren.map { it.node }),
            children = keptChildren,
            matchesSelf = frame.matchesSelf,
            isForced = frame.forceKeep
        )
    }
    return roots.mapNotNull { results[it.item.id] }
}

/** Ancestors of [focusIds] within [roots], used to bypass Hide Checked. */
private fun focusAncestorIdsOf(
    roots: List<NestedItemNode>,
    focusIds: Set<String>
): Set<String> {
    if (focusIds.isEmpty()) return emptySet()
    val parentById = HashMap<String, String?>(roots.size)
    val stack = ArrayDeque<NestedItemNode>()
    roots.forEach(stack::addLast)
    while (stack.isNotEmpty()) {
        val node = stack.removeLast()
        parentById[node.item.id] = node.item.parentId
        node.children.forEach(stack::addLast)
    }
    val ancestors = HashSet<String>()
    for (id in focusIds) {
        var cursor = parentById[id]
        while (true) {
            val parent = cursor?.takeIf { it.isNotEmpty() } ?: break
            if (!ancestors.add(parent)) break
            cursor = parentById[parent]
        }
    }
    return ancestors
}

/**
 * True when [item] satisfies every active explicit criterion (date window,
 * overdue, text, tags, priority floor). The Working check is applied by
 * [filterNestedTreePass] separately so Today Focus force-inclusion can bypass
 * that one criterion without bypassing the explicit filters.
 */
private fun matchesNestedFilter(
    item: NestedListItem,
    start: LocalDate?,
    end: LocalDate?,
    query: String,
    selectedTagIds: Set<String>,
    includeNotesInQuery: Boolean,
    overdueBefore: LocalDate?,
    minPriority: TaskPriority?
): Boolean {
    if (start != null && end != null) {
        if (!matchesNestedDateWindow(item.startDate, item.endDate, start, end)) return false
    }
    // Overdue looks at the deadline only: an inclusive end date before
    // [overdueBefore]. Ongoing and future work must not match.
    if (overdueBefore != null) {
        val endDate = item.endDate ?: return false
        if (endDate >= overdueBefore) return false
    }
    if (query.isNotBlank()) {
        val titleMatches = item.text.contains(query, ignoreCase = true)
        val noteMatches = includeNotesInQuery &&
            item.note?.contains(query, ignoreCase = true) == true
        if (!titleMatches && !noteMatches) return false
    }
    if (selectedTagIds.isNotEmpty() && item.tags.none { it.id in selectedTagIds }) return false
    // Threshold is inclusive: High keeps only High, Medium+ keeps Medium and
    // High, Low+ keeps Low and above. None (ordinal 0) is below every filter.
    if (minPriority != null && item.priority.ordinal < minPriority.ordinal) return false
    return true
}

/**
 * True when a node's optional date range intersects the closed filter window.
 *
 * An item bound missing means that side is open-ended: a start-only node lives
 * from that day onward and an end-only node lives up to that day, so both now
 * participate in date filters instead of being excluded. A node with no dates
 * at all never matches a date window. Boundaries are inclusive because the
 * window is a calendar period (`FocusPeriod.endInclusive`).
 *
 * Descendants are not evaluated here: [filterNestedTreePass] force-keeps the
 * whole subtree of a match, which is what keeps undated children visible.
 */
internal fun matchesNestedDateWindow(
    itemStart: LocalDate?,
    itemEnd: LocalDate?,
    windowStart: LocalDate,
    windowEnd: LocalDate
): Boolean = when {
    itemStart == null && itemEnd == null -> false
    itemStart == null -> itemEnd!! >= windowStart
    itemEnd == null -> itemStart <= windowEnd
    else -> itemStart <= windowEnd && itemEnd >= windowStart
}

/** Pre-order so ids read top-down, matching the outline itself. */
private fun collectContextIds(roots: List<FilteredNestedNode>): List<String> {
    val contextIds = ArrayList<String>()
    val stack = ArrayDeque<FilteredNestedNode>()
    roots.asReversed().forEach(stack::addLast)
    while (stack.isNotEmpty()) {
        val result = stack.removeLast()
        // Kept only because a descendant matched: ancestor scaffolding.
        if (!result.matchesSelf && !result.isForced) contextIds.add(result.node.item.id)
        result.children.asReversed().forEach(stack::addLast)
    }
    return contextIds
}
