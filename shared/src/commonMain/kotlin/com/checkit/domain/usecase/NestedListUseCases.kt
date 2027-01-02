package com.checkit.domain.usecase

import com.checkit.data.CheckItRepository
import com.checkit.domain.MetricItem
import com.checkit.domain.nested.NestedBlockKind
import com.checkit.domain.nested.NestedDocument
import com.checkit.domain.nested.NestedDocumentTree
import com.checkit.domain.nested.NestedFontFamily
import com.checkit.domain.nested.NestedGuideStyle
import com.checkit.domain.nested.NestedItemMove
import com.checkit.domain.nested.NestedItemStyle
import com.checkit.domain.nested.NestedListItem
import com.checkit.domain.nested.NestedItemNode
import com.checkit.domain.nested.NestedNumberingStyle
import com.checkit.domain.nested.NestedPastedItem
import com.checkit.domain.nested.NestedSortOrder
import com.checkit.domain.nested.NestedSubtreeClip
import com.checkit.domain.TagItem
import com.checkit.domain.nested.NestedTextSize
import com.checkit.domain.nested.NestedTextStyle
import com.checkit.domain.nested.NestedColorToken
import com.checkit.domain.nested.NestedBorderShape
import com.checkit.domain.nested.NestedBorderStyle
import com.checkit.domain.nested.NestedBorderWidth
import com.checkit.domain.nested.NestedCalloutStyle
import com.checkit.domain.nested.NestedCalloutLayout
import com.checkit.domain.nested.MetricRollupPolicy
import com.checkit.domain.nested.captureNestedSubtree
import com.checkit.domain.nested.earliestDateEpochDay
import com.checkit.domain.nested.planNestedItemDuplicate
import com.checkit.domain.nested.planNestedItemsDuplicate
import com.checkit.domain.nested.sortNestedChildren
import com.checkit.domain.nested.indentNestedItems
import com.checkit.domain.nested.outdentNestedItems
import com.checkit.domain.nested.moveNestedItemsBy
import com.checkit.domain.nested.moveNestedItemsToEdge
import com.checkit.domain.nested.moveNestedItemsUnder
import com.checkit.domain.nested.normalizeNestedSelectionIds
import com.checkit.domain.nested.planNestedPastedItems
import com.checkit.domain.nested.planNestedSubtreePaste
import com.checkit.domain.nested.toNestedItemStyle

import com.checkit.domain.TaskPriority
import kotlinx.datetime.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.time.Clock
import kotlin.uuid.Uuid

class ObserveNestedDocumentsUseCase(
    private val repository: CheckItRepository
) {
    operator fun invoke(): Flow<List<NestedDocument>> =
        repository.observeNestedDocuments()
}

class ObserveNestedTagsUseCase(
    private val repository: CheckItRepository
) {
    operator fun invoke(): Flow<List<TagItem>> = repository.observeTags()
}

class ObserveNestedDocumentTreeUseCase(
    private val repository: CheckItRepository
) {
    operator fun invoke(documentId: String): Flow<NestedDocumentTree> =
        repository.observeNestedDocumentTree(documentId)
}

class AddNestedDocumentUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(title: String): String {
        val trimmed = title.trim()
        require(trimmed.isNotBlank()) { "Document title must not be blank" }
        return repository.addNestedDocument(trimmed)
    }
}

class RenameNestedDocumentUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(documentId: String, title: String) {
        val trimmed = title.trim()
        require(trimmed.isNotBlank()) { "Document title must not be blank" }
        repository.renameNestedDocument(documentId, trimmed)
    }
}

class DeleteNestedDocumentUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(documentId: String) = repository.deleteNestedDocument(documentId)
}

class ReorderNestedDocumentsUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(documentIds: List<String>) = repository.reorderNestedDocuments(documentIds)
}

class AddNestedItemUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(documentId: String, parentId: String?, text: String, position: Int? = null): String {
        val trimmed = text.trim()
        require(trimmed.isNotBlank()) { "Item text must not be blank" }
        return repository.addNestedItem(documentId, parentId, trimmed, position)
    }
}

/**
 * Process-wide, in-memory clipboard for nested subtrees.
 *
 * This intentionally does not touch the platform clipboard: copying a
 * subtree is a structural operation (ids, parents, styles, tags) while the
 * existing "Copy as Markdown" commands already cover plain-text interop.
 * The clip is lost when the process exits.
 */
class NestedSubtreeClipboard {
    private val _clip = MutableStateFlow<NestedSubtreeClip?>(null)
    val clip: StateFlow<NestedSubtreeClip?> = _clip.asStateFlow()

    fun copy(clip: NestedSubtreeClip) {
        _clip.value = clip
    }

    fun clear() {
        _clip.value = null
    }
}

/** Snapshots [itemId]'s subtree into the shared clipboard. */
class CopyNestedSubtreeUseCase(
    private val clipboard: NestedSubtreeClipboard
) {
    operator fun invoke(tree: NestedDocumentTree, itemId: String): NestedSubtreeClip? =
        captureNestedSubtree(tree, itemId)?.also(clipboard::copy)
}

/**
 * Moves [itemId]'s subtree into the shared clipboard: the subtree is
 * snapshotted first, then the source rows are deleted. The clip is committed
 * only when the delete succeeds, so a failed cut leaves the previous clipboard
 * content intact and never pretends the source is gone.
 */
class CutNestedSubtreeUseCase(
    private val repository: CheckItRepository,
    private val clipboard: NestedSubtreeClipboard
) {
    suspend operator fun invoke(tree: NestedDocumentTree, itemId: String): NestedSubtreeClip? {
        val clip = captureNestedSubtree(tree, itemId) ?: return null
        repository.deleteNestedItems(listOf(itemId))
        clipboard.copy(clip)
        return clip
    }
}

/**
 * Inserts the clipboard's subtree as the last child of [parentId], or at the
 * end of the document root when [parentId] is null. Returns the number of
 * inserted rows (0 when the clipboard is empty).
 */
class PasteNestedSubtreeUseCase(
    private val repository: CheckItRepository,
    private val clipboard: NestedSubtreeClipboard
) {
    suspend operator fun invoke(
        documentId: String,
        parentId: String?,
        currentItems: List<NestedListItem>,
        dateOffsetDays: Int = 0
    ): Int = insert(documentId, parentId, currentItems, dateOffsetDays).size

    /** Inserts the clipboard and returns all inserted rows in pre-order. */
    suspend fun insert(
        documentId: String,
        parentId: String?,
        currentItems: List<NestedListItem>,
        dateOffsetDays: Int = 0
    ): List<NestedListItem> {
        val clip = clipboard.clip.value ?: return emptyList()
        val startPosition = currentItems
            .filter { it.parentId == parentId }
            .maxOfOrNull { it.position }
            ?.plus(1)
            ?: 0
        val items = planNestedSubtreePaste(
            clip = clip,
            documentId = documentId,
            parentId = parentId,
            startPosition = startPosition,
            nowMillis = Clock.System.now().toEpochMilliseconds(),
            newId = { Uuid.random().toString() },
            dateOffsetDays = dateOffsetDays
        )
        if (items.isEmpty()) return emptyList()
        repository.addNestedSubtree(documentId, items)
        return items
    }
}

/**
 * Inserts a saved subtree snapshot as the last child of [parentId], or at the
 * document root when [parentId] is null.
 *
 * Template insertion resets execution state and shifts the subtree's earliest
 * date to [targetDateEpochDay], preserving relative date spacing. The inserted
 * rows are ordinary nested items and follow the document's normal sync rules.
 * Returns the inserted rows in pre-order (the first item is the new root).
 */
class InsertNestedSubtreeUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(
        clip: NestedSubtreeClip,
        documentId: String,
        parentId: String?,
        currentItems: List<NestedListItem>,
        targetDateEpochDay: Int
    ): List<NestedListItem> {
        if (clip.isEmpty) return emptyList()
        val anchor = clip.roots.mapNotNull { it.earliestDateEpochDay() }.minOrNull()
        val dateOffsetDays = anchor?.let { targetDateEpochDay - it } ?: 0
        val startPosition = currentItems
            .filter { it.parentId == parentId }
            .maxOfOrNull { it.position }
            ?.plus(1)
            ?: 0
        val items = planNestedSubtreePaste(
            clip = clip,
            documentId = documentId,
            parentId = parentId,
            startPosition = startPosition,
            nowMillis = Clock.System.now().toEpochMilliseconds(),
            newId = { Uuid.random().toString() },
            dateOffsetDays = dateOffsetDays,
            resetExecutionState = true
        )
        if (items.isNotEmpty()) {
            repository.addNestedSubtree(documentId, items)
        }
        return items
    }
}

/**
 * Inserts parsed pasted outline rows (see
 * [com.checkit.domain.nested.parseNestedPastedOutline]) as the last children of
 * [parentId], or at the document root when [parentId] is null. Rows are written
 * in one repository transaction, so a pasted multi-level list arrives as a
 * subtree instead of triggering one tree rebuild per row. Returns the number of
 * inserted rows (0 when [rows] is empty).
 */
class InsertNestedOutlineUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(
        documentId: String,
        parentId: String?,
        rows: List<NestedPastedItem>,
        currentItems: List<NestedListItem>
    ): Int = insert(documentId, parentId, rows, currentItems).size

    /** Inserts parsed rows and returns them in pre-order. */
    suspend fun insert(
        documentId: String,
        parentId: String?,
        rows: List<NestedPastedItem>,
        currentItems: List<NestedListItem>
    ): List<NestedListItem> {
        if (rows.isEmpty()) return emptyList()
        val startPosition = currentItems
            .filter { it.parentId == parentId }
            .maxOfOrNull { it.position }
            ?.plus(1)
            ?: 0
        val items = planNestedPastedItems(
            documentId = documentId,
            parentId = parentId,
            rows = rows,
            startPosition = startPosition,
            nowMillis = Clock.System.now().toEpochMilliseconds(),
            newId = { Uuid.random().toString() }
        )
        if (items.isEmpty()) return emptyList()
        repository.addNestedSubtree(documentId, items)
        return items
    }
}

/**
 * Process-wide, in-memory clipboard for one row's visual style. Kept separate
 * from [NestedSubtreeClipboard] (structure/content) and the Markdown commands
 * (plain text), so copying a style never disturbs a pending subtree paste.
 * The clip is lost when the process exits.
 */
class NestedStyleClipboard {
    private val _style = MutableStateFlow<NestedItemStyle?>(null)
    val style: StateFlow<NestedItemStyle?> = _style.asStateFlow()

    fun copy(style: NestedItemStyle) {
        _style.value = style
    }

    fun clear() {
        _style.value = null
    }
}

/** Snapshots [item]'s visual style into the shared clipboard. */
class CopyNestedItemStyleUseCase(
    private val clipboard: NestedStyleClipboard
) {
    operator fun invoke(item: NestedListItem): NestedItemStyle =
        item.toNestedItemStyle().also(clipboard::copy)
}

/**
 * Overwrites [itemId]'s visual style in one statement. Passing
 * [NestedItemStyle.Default] removes every visual override.
 */
class ApplyNestedItemStyleUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(itemId: String, style: NestedItemStyle) =
        repository.applyNestedItemStyle(itemId, style)
}

/**
 * Inserts a copy of [itemId] as its next sibling, excluding descendants.
 * Returns the new item id, or null when the source is not in [items].
 */
class DuplicateNestedItemUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(
        items: List<NestedListItem>,
        itemId: String,
        dateOffsetDays: Int = 0,
        clearDates: Boolean = false
    ): String? {
        val duplicate = planNestedItemDuplicate(
            items = items,
            itemId = itemId,
            newId = Uuid.random().toString(),
            nowMillis = Clock.System.now().toEpochMilliseconds(),
            dateOffsetDays = dateOffsetDays,
            clearDates = clearDates
        ) ?: return null
        repository.addNestedSubtree(duplicate.documentId, listOf(duplicate))
        return duplicate.id
    }

    /** Duplicates each selected subtree root as its next sibling in one pass. */
    suspend fun duplicateMany(
        items: List<NestedListItem>,
        itemIds: Collection<String>,
        dateOffsetDays: Int = 0,
        clearDates: Boolean = false,
        documentId: String? = null
    ): List<String> {
        val plan = planNestedItemsDuplicate(
            items = items,
            selectedIds = itemIds.toList(),
            newId = { Uuid.random().toString() },
            nowMillis = Clock.System.now().toEpochMilliseconds(),
            dateOffsetDays = dateOffsetDays,
            clearDates = clearDates
        )
        if (plan.duplicates.isEmpty()) return emptyList()
        if (plan.moves.isNotEmpty()) repository.moveNestedItems(plan.moves)
        repository.addNestedSubtree(
            documentId ?: plan.duplicates.first().documentId,
            plan.duplicates
        )
        return plan.duplicates.map { it.id }
    }
}

class UpdateNestedItemTextUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(itemId: String, text: String) {
        val trimmed = text.trim()
        require(trimmed.isNotBlank()) { "Item text must not be blank" }
        repository.updateNestedItemText(itemId, trimmed)
    }
}

class UpdateNestedItemNoteUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(itemId: String, note: String?) =
        repository.updateNestedItemNote(itemId, note)
}

class UpdateNestedItemLabelUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(itemId: String, label: String?) =
        repository.updateNestedItemLabel(itemId, label)
}

class UpdateNestedItemBlockUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(itemId: String, block: NestedBlockKind) =
        repository.updateNestedItemBlock(itemId, block)
}

class UpdateNestedItemFormattingUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(
        itemId: String,
        textStyle: NestedTextStyle,
        textSize: NestedTextSize,
        fontFamily: NestedFontFamily,
        textColor: NestedColorToken,
        backgroundColor: NestedColorToken
    ) = repository.updateNestedItemFormatting(itemId, textStyle, textSize, fontFamily, textColor, backgroundColor)
}

class UpdateNestedItemBorderUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(
        itemId: String,
        borderShape: NestedBorderShape,
        borderStyle: NestedBorderStyle,
        borderColor: NestedColorToken,
        borderWidth: NestedBorderWidth?
    ) = repository.updateNestedItemBorder(itemId, borderShape, borderStyle, borderColor, borderWidth)
}

class UpdateNestedItemCalloutUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(
        itemId: String,
        callout: NestedCalloutStyle,
        calloutTitle: String?,
        calloutIcon: String?
    ) = repository.updateNestedItemCallout(itemId, callout, calloutTitle, calloutIcon)
}

class UpdateNestedItemCalloutLayoutUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(
        itemId: String,
        layout: NestedCalloutLayout?
    ) = repository.updateNestedItemCalloutLayout(itemId, layout)
}

/**
 * Clears the item's visual overrides so the selected callout preset shows
 * through. The callout style, text style and text color are left untouched.
 */
class ResetNestedItemCalloutToDefaultsUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(itemId: String) =
        repository.resetNestedItemCalloutToDefaults(itemId)
}

class UpdateNestedItemPriorityUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(itemId: String, priority: TaskPriority) =
        repository.updateNestedItemPriority(itemId, priority)
}

class UpdateNestedItemGuideDotUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(itemId: String, guideDot: String?) =
        repository.updateNestedItemGuideDot(itemId, guideDot)
}

class UpdateNestedItemGuideDotColorUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(itemId: String, guideDotColor: NestedColorToken?) =
        repository.updateNestedItemGuideDotColor(itemId, guideDotColor)
}

class UpdateNestedItemGuideStyleUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(itemId: String, guideStyle: NestedGuideStyle) =
        repository.updateNestedItemGuideStyle(itemId, guideStyle)
}

class UpdateNestedItemNumberingStyleUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(itemId: String, numberingStyle: NestedNumberingStyle) =
        repository.updateNestedItemNumberingStyle(itemId, numberingStyle)
}

class UpdateNestedDocumentNumberingStyleUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(documentId: String, numberingStyle: NestedNumberingStyle) =
        repository.updateNestedDocumentNumberingStyle(documentId, numberingStyle)
}

class UpdateNestedItemDateRangeUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(itemId: String, startDate: LocalDate?, endDate: LocalDate?) =
        repository.updateNestedItemDateRange(itemId, startDate, endDate)
}

class UpdateNestedItemTagsUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(itemId: String, tagIds: List<String>) =
        repository.updateNestedItemTags(itemId, tagIds)
}

class UpdateNestedItemMetricSettingsUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(
        itemId: String,
        actualMinutes: Int,
        metricRollupPolicy: MetricRollupPolicy,
        showTrackedMinutes: Boolean
    ) = repository.updateNestedItemMetricSettings(
        itemId, actualMinutes, metricRollupPolicy, showTrackedMinutes
    )

    suspend fun addActualMinutes(itemId: String, deltaMinutes: Int) =
        repository.addNestedItemActualMinutes(itemId, deltaMinutes)
}

class ReplaceNestedManualMetricsUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(itemId: String, metrics: List<MetricItem>) =
        repository.replaceNestedManualMetrics(itemId, metrics)
}

class UpdateNestedItemProgressUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(itemId: String, progressPercent: Int?) =
        repository.updateNestedItemProgress(itemId, progressPercent)
}

class SetNestedItemCheckboxEnabledUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(itemId: String, checkboxEnabled: Boolean) =
        repository.setNestedItemCheckboxEnabled(itemId, checkboxEnabled)
}

class SetNestedItemsCheckedUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(itemIds: List<String>, checked: Boolean) =
        repository.setNestedItemsChecked(itemIds, checked)
}

class ToggleNestedItemCollapsedUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(itemId: String) = repository.toggleNestedItemCollapsed(itemId)
}

/**
 * Resolves the scope roots for expand-all / collapse-all: batch-selected ids
 * win, then the single selected item (when it has children), then the zoomed
 * (focused) item, else empty meaning the whole document (current view).
 */
fun resolveCollapseScopeRoots(
    items: List<NestedListItem>,
    selectedIds: Set<String>,
    selectedItemId: String?,
    focusedItemId: String?
): List<String> {
    val byId = items.associateBy { it.id }
    val selectedRoots = selectedIds.mapNotNull { byId[it]?.id }
    if (selectedRoots.isNotEmpty()) return selectedRoots
    val selected = selectedItemId?.let { byId[it] }
    if (selected != null && items.any { it.parentId == selected.id }) return listOf(selected.id)
    val focused = focusedItemId?.let { byId[it] }
    if (focused != null) return listOf(focused.id)
    return emptyList()
}

/**
 * Collects ids of items with children inside the subtrees rooted at
 * [scopeRootIds] (roots included when they have children), keeping only rows
 * whose collapsed state differs from [collapsed]. Empty [scopeRootIds] means
 * the whole document.
 *
 * Collapse-all keeps the scope roots themselves expanded so the selection /
 * zoomed view stays visible; only their descendants collapse.
 */
fun collapsibleIdsInScopes(
    items: List<NestedListItem>,
    scopeRootIds: List<String>,
    collapsed: Boolean
): List<String> {
    if (items.isEmpty()) return emptyList()
    val childrenByParent = items.groupBy { it.parentId }
    if (scopeRootIds.isEmpty()) {
        return items.filter { item ->
            item.collapsed != collapsed && childrenByParent[item.id]?.isNotEmpty() == true
        }.map { it.id }
    }
    val byId = items.associateBy { it.id }
    val roots = scopeRootIds.mapNotNull { byId[it]?.id }.toSet()
    val out = LinkedHashSet<String>()
    val stack = ArrayDeque<String>()
    roots.forEach(stack::addLast)
    val visited = HashSet<String>()
    while (stack.isNotEmpty()) {
        val id = stack.removeLast()
        if (!visited.add(id)) continue
        val item = byId[id] ?: continue
        val children = childrenByParent[id].orEmpty()
        if (children.isNotEmpty()) {
            if (item.collapsed != collapsed && !(collapsed && id in roots)) out.add(id)
            children.forEach { stack.addLast(it.id) }
        }
    }
    return out.toList()
}

/**
 * Relative depths for items within [scopeRootIds] (scope roots are depth 0).
 * Empty scopes mean the whole document, with roots/orphans at depth 0.
 */
private fun relativeDepthsInScopes(
    items: List<NestedListItem>,
    scopeRootIds: List<String>
): Map<String, Int> {
    if (items.isEmpty()) return emptyMap()
    val byId = items.associateBy { it.id }
    val childrenByParent = items.groupBy { it.parentId }
    val depths = LinkedHashMap<String, Int>()
    val queue = ArrayDeque<String>()

    fun drain() {
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            val depth = depths[id] ?: 0
            childrenByParent[id].orEmpty().forEach { child ->
                if (child.id !in depths) {
                    depths[child.id] = depth + 1
                    queue.addLast(child.id)
                }
            }
        }
    }

    if (scopeRootIds.isNotEmpty()) {
        scopeRootIds.forEach { id ->
            if (id in byId && id !in depths) {
                depths[id] = 0
                queue.addLast(id)
            }
        }
        drain()
    } else {
        items.filter { it.parentId == null || it.parentId !in byId }.forEach { item ->
            if (item.id !in depths) {
                depths[item.id] = 0
                queue.addLast(item.id)
            }
        }
        drain()
        // Orphans/cycles not reachable from normal roots still participate.
        for (item in items) {
            if (item.id !in depths) {
                depths[item.id] = 0
                queue.addLast(item.id)
                drain()
            }
        }
    }
    return depths
}

/**
 * Ids whose collapsed state must change for expand/collapse to [level].
 *
 * Levels count from 1 at scope roots. Expand-to-level ensures rows through
 * [level] are visible by expanding non-leaf parents above it (deeper open
 * state is preserved). Collapse-to-level expands ancestors above [level] and
 * collapses non-leaf parents at [level] and deeper.
 */
fun collapsibleIdsInScopesToLevel(
    items: List<NestedListItem>,
    scopeRootIds: List<String>,
    level: Int,
    collapsed: Boolean
): List<String> {
    if (items.isEmpty() || level < 1) return emptyList()
    val depths = relativeDepthsInScopes(items, scopeRootIds)
    if (depths.isEmpty()) return emptyList()
    val childrenByParent = items.groupBy { it.parentId }
    val out = ArrayList<String>()
    for (item in items) {
        val depth = depths[item.id] ?: continue
        if (childrenByParent[item.id].orEmpty().isEmpty()) continue
        val targetCollapsed: Boolean
        if (collapsed) {
            targetCollapsed = depth >= level - 1
        } else {
            if (depth >= level - 1) continue
            targetCollapsed = false
        }
        if (item.collapsed != targetCollapsed) out.add(item.id)
    }
    return out
}

class SetNestedItemsCollapsedUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(
        items: List<NestedListItem>,
        scopeRootIds: List<String>,
        collapsed: Boolean
    ) {
        val ids = collapsibleIdsInScopes(items, scopeRootIds, collapsed)
        if (ids.isEmpty()) return
        repository.setNestedItemsCollapsed(ids, collapsed)
    }

    /** Expands non-leaf parents above [level] without collapsing deeper rows. */
    suspend fun expandToLevel(
        items: List<NestedListItem>,
        scopeRootIds: List<String>,
        level: Int
    ) {
        val ids = collapsibleIdsInScopesToLevel(items, scopeRootIds, level, collapsed = false)
        if (ids.isEmpty()) return
        repository.setNestedItemsCollapsed(ids, false)
    }

    /** Expands ancestors above [level] and collapses levels [level]+. */
    suspend fun collapseToLevel(
        items: List<NestedListItem>,
        scopeRootIds: List<String>,
        level: Int
    ) {
        val ids = collapsibleIdsInScopesToLevel(items, scopeRootIds, level, collapsed = true)
        if (ids.isEmpty()) return
        repository.setNestedItemsCollapsed(ids, true)
    }

    /**
     * Sets exactly [itemIds] without expanding a subtree. Used by search to
     * reveal only the path to a match.
     */
    suspend fun setIds(itemIds: List<String>, collapsed: Boolean) {
        if (itemIds.isEmpty()) return
        repository.setNestedItemsCollapsed(itemIds, collapsed)
    }
}

class MoveNestedItemsUseCase(
    private val repository: CheckItRepository
) {
    /**
     * Applies absolute placements (parentId + position) produced by the move
     * helpers below. Works off the caller-supplied item list so indentation
     * and reorder stay pure and testable.
     */
    suspend operator fun invoke(moves: List<NestedItemMove>) =
        repository.moveNestedItems(moves)

    /** Indents [itemId] under its previous sibling. No-op if first in group. */
    fun indent(items: List<NestedListItem>, itemId: String): List<NestedItemMove> =
        indentNestedItems(items, listOf(itemId))

    /** Outdents [itemId] to sit right after its parent. No-op if it has none. */
    fun outdent(items: List<NestedListItem>, itemId: String): List<NestedItemMove> =
        outdentNestedItems(items, listOf(itemId))

    /** Moves [itemId] one slot up within its siblings. No-op if already first. */
    fun moveUp(items: List<NestedListItem>, itemId: String): List<NestedItemMove> =
        moveNestedItemsBy(items, listOf(itemId), -1)

    /** Moves [itemId] one slot down within its siblings. No-op if already last. */
    fun moveDown(items: List<NestedListItem>, itemId: String): List<NestedItemMove> =
        moveNestedItemsBy(items, listOf(itemId), 1)

    fun indentMany(items: List<NestedListItem>, itemIds: Collection<String>): List<NestedItemMove> =
        indentNestedItems(items, itemIds.toList())

    fun outdentMany(items: List<NestedListItem>, itemIds: Collection<String>): List<NestedItemMove> =
        outdentNestedItems(items, itemIds.toList())

    fun moveManyBy(
        items: List<NestedListItem>,
        itemIds: Collection<String>,
        delta: Int
    ): List<NestedItemMove> = moveNestedItemsBy(items, itemIds.toList(), delta)

    fun moveManyToEdge(
        items: List<NestedListItem>,
        itemIds: Collection<String>,
        first: Boolean
    ): List<NestedItemMove> = moveNestedItemsToEdge(items, itemIds.toList(), first)

    fun moveManyUnder(
        items: List<NestedListItem>,
        itemIds: Collection<String>,
        destinationId: String
    ): List<NestedItemMove> = moveNestedItemsUnder(items, itemIds.toList(), destinationId)

    /**
     * Sorts the children of [parentId] by [order] and renormalizes the group
     * to contiguous 0-based positions. Empty when the parent is unknown,
     * childless, or already sorted. Comparators always end with
     * (position, id) so ties keep a stable, deterministic order.
     */
    fun sortChildren(
        items: List<NestedListItem>,
        parentId: String?,
        order: NestedSortOrder
    ): List<NestedItemMove> = sortNestedChildren(items, parentId, order.name)

    /**
     * Moves [itemId] to become the last child of [destinationId]. Empty when
     * either is unknown, the destination sits in the item's own subtree, or
     * the item is already its last child.
     */
    fun moveUnder(
        items: List<NestedListItem>,
        itemId: String,
        destinationId: String
    ): List<NestedItemMove> {
        if (items.none { it.id == destinationId }) return emptyList()
        return moveToPosition(items, itemId, destinationId, siblingsOf(items, destinationId).size)
    }

    /**
     * Places [itemId] as child of [newParentId] at [newIndex]. The index refers
     * to the target group *excluding* the dragged item (so same-parent reorders
     * behave like gap-based drops). Returns moves that renormalize both affected
     * groups; empty if the item does not exist or the drop targets its own subtree.
     */
    fun moveToPosition(
        items: List<NestedListItem>,
        itemId: String,
        newParentId: String?,
        newIndex: Int
    ): List<NestedItemMove> {
        val item = items.firstOrNull { it.id == itemId } ?: return emptyList()
        var cursor: String? = newParentId
        while (cursor != null) {
            if (cursor == itemId) return emptyList()
            cursor = items.firstOrNull { it.id == cursor }?.parentId
        }
        val sourceSiblings = siblingsOf(items, item.parentId).filterNot { it.id == itemId }
        return if (newParentId == item.parentId) {
            val reordered = sourceSiblings.toMutableList().apply {
                add(newIndex.coerceIn(0, size), item)
            }
            renormalizeGroup(reordered, item.parentId)
        } else {
            val targetSiblings = siblingsOf(items, newParentId).toMutableList().apply {
                add(newIndex.coerceIn(0, size), item)
            }
            renormalizeGroup(sourceSiblings, item.parentId) +
                renormalizeGroup(targetSiblings, newParentId)
        }
    }

    /**
     * Emits moves that pin [ordered] to contiguous 0-based positions under
     * [parentId], only for items whose parent or position actually changes.
     */
    private fun renormalizeGroup(ordered: List<NestedListItem>, parentId: String?): List<NestedItemMove> =
        ordered.mapIndexedNotNull { index, item ->
            if (item.parentId != parentId || item.position != index) {
                NestedItemMove(item.id, parentId, index)
            } else null
        }

    private fun siblingsOf(items: List<NestedListItem>, parentId: String?): List<NestedListItem> =
        items.filter { it.parentId == parentId }
            .sortedWith(compareBy<NestedListItem> { it.position }.thenBy { it.id })

    /** Rank for PriorityDesc: High first, None last (matches task sort convention). */
    private fun TaskPriority.sortRank(): Int = when (this) {
        TaskPriority.High -> 0
        TaskPriority.Medium -> 1
        TaskPriority.Low -> 2
        TaskPriority.None -> 3
    }
}

/** Deletes items and all of their descendants (cascade via [CheckItDao.deleteNestedItems]). */
class DeleteNestedItemsUseCase(
    private val repository: CheckItRepository
) {
    suspend operator fun invoke(itemIds: List<String>) = repository.deleteNestedItems(itemIds)

    /** Restores soft-deleted rows and their descendants (structural undo). */
    suspend fun restore(itemIds: List<String>) = repository.restoreNestedItems(itemIds)
}

/** Flattens a node forest back into a list of items (depth-first, pre-order). */
fun flattenNestedItems(nodes: List<NestedItemNode>): List<NestedListItem> =
    buildList {
        val stack = ArrayDeque<NestedItemNode>()
        nodes.asReversed().forEach(stack::addLast)
        while (stack.isNotEmpty()) {
            val node = stack.removeLast()
            add(node.item)
            node.children.asReversed().forEach(stack::addLast)
        }
    }
