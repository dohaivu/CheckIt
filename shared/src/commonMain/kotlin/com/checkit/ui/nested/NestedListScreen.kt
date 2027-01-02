package com.checkit.ui.nested

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import checkit.shared.generated.resources.Res
import checkit.shared.generated.resources.cancel
import checkit.shared.generated.resources.nested_batch_delete
import checkit.shared.generated.resources.nested_confirm_delete
import checkit.shared.generated.resources.nested_delete_confirm
import checkit.shared.generated.resources.nested_delete_confirm_multiple
import checkit.shared.generated.resources.nested_edit_note
import checkit.shared.generated.resources.nested_edit_text
import checkit.shared.generated.resources.nested_editor_note_placeholder
import checkit.shared.generated.resources.nested_editor_write_item_text
import com.checkit.domain.nested.NestedItemNode
import com.checkit.domain.nested.NestedMetricSummary
import com.checkit.domain.nested.filterNestedTreeWithContext
import com.checkit.domain.nested.moveDestinations
import com.checkit.domain.nested.overdueBefore
import com.checkit.ui.today
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

private val dragBackgroundShape = RoundedCornerShape(8.dp)

@Composable
internal fun NestedListScreen(
    state: NestedEditorState.Active,
    viewModel: NestedListsViewModel,
    readingTheme: NestedReadingTheme = NestedReadingTheme.Default,
    modifier: Modifier = Modifier,
    onAddToDailyPlan: (title: String, tagIds: List<String>, nestedListItemId: String?) -> Unit = { _, _, _ -> },
    onCopyToTask: (title: String, note: String?, subtaskTexts: List<String>) -> Unit = { _, _, _ -> }
) {
    var detailsItemId by remember { mutableStateOf<String?>(null) }
    var showSortDialog by remember { mutableStateOf(false) }
    var showMoveDialog by remember { mutableStateOf(false) }
    val tree = state.tree
    val focusedNode = state.focusedItem
    val unfilteredRoots = remember(focusedNode, tree.rootNodes) {
        focusedNode?.let { listOf(it) } ?: tree.rootNodes
    }
    // Typing shouldn't re-filter the whole outline on every keystroke (macOS
    // debounces the same way). The text field keeps the immediate query; the
    // outline follows the settled one. Clearing applies immediately.
    var settledQuery by remember(state.documentId) { mutableStateOf(state.filters.query) }
    LaunchedEffect(state.filters.query) {
        val query = state.filters.query
        if (query.isEmpty()) {
            settledQuery = ""
        } else {
            delay(150)
            settledQuery = query
        }
    }
    val effectiveFilters = remember(state.filters, settledQuery) {
        state.filters.copy(query = settledQuery)
    }
    val todayDate = today()
    val dateWindow = remember(effectiveFilters.dateFilter, todayDate) {
        effectiveFilters.dateFilter?.window(todayDate)
    }
    val overdueBefore = remember(effectiveFilters.dateFilter, todayDate) {
        effectiveFilters.dateFilter?.overdueBefore(todayDate)
    }
    val outlineProjection = remember(
        unfilteredRoots,
        effectiveFilters,
        dateWindow,
        overdueBefore,
        todayDate,
        state.todayFocusIds
    ) {
        if (effectiveFilters.isVisible || effectiveFilters.displayType != NestedDisplayType.All) {
            filterNestedTreeWithContext(
                roots = unfilteredRoots,
                start = dateWindow?.start,
                end = dateWindow?.endInclusive,
                query = effectiveFilters.query,
                hideChecked = effectiveFilters.hideChecked,
                selectedTagIds = effectiveFilters.selectedTagIds,
                workingOnly = effectiveFilters.displayType == NestedDisplayType.Working,
                overdueBefore = overdueBefore,
                today = todayDate,
                minPriority = effectiveFilters.minPriority,
                todayFocusIds = state.todayFocusIds,
                todayFocusOnly = effectiveFilters.todayFocusOnly
            )
        } else {
            null
        }
    }
    val visibleRoots = outlineProjection?.roots ?: unfilteredRoots
    // Ancestors kept only to hold matches under them recede visually.
    val contextIds = remember(outlineProjection) { outlineProjection?.contextIds?.toSet().orEmpty() }
    val visibleRows = remember(visibleRoots, contextIds) {
        flattenVisibleNodes(visibleRoots, contextIds)
    }
    val breadcrumbs = remember(state.zoomPath, tree.rootNodes) { buildBreadcrumbs(state, tree.rootNodes) }

    Column(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
            if (state.filters.isVisible) {
                NestedListFilterBar(
                    dateFilter = state.filters.dateFilter,
                    query = state.filters.query,
                    hideChecked = state.filters.hideChecked,
                    isActive = state.filters.isActive,
                    availableTags = state.availableTags,
                    selectedTagIds = state.filters.selectedTagIds,
                    onDatePresetSelected = viewModel::applyDatePreset,
                    onRollingPresetSelected = viewModel::applyRollingFilter,
                    onClearDateFilter = viewModel::clearDateFilter,
                    onQueryChange = viewModel::updateFilterQuery,
                    onHideCheckedChange = { viewModel.toggleHideChecked() },
                    onTagToggle = viewModel::updateFilterTags,
                    todayFocusOnly = state.filters.todayFocusOnly,
                    minPriority = state.filters.minPriority,
                    onToggleTodayFocus = viewModel::toggleTodayFocusFilter,
                    onSelectMinPriority = viewModel::updateMinPriority,
                    onReset = viewModel::resetFilters
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BreadcrumbBar(
                    breadcrumbs = breadcrumbs,
                    onCrumbClick = { itemId -> viewModel.zoomToItem(itemId) },
                    onRootClick = viewModel::zoomToRoot
                )

                NestedDisplayTypeMenu(
                    selected = state.filters.displayType,
                    onSelect = viewModel::updateDisplayType,
                    notePreviewLines = state.notePreviewLines,
                    onSelectNotePreviewLines = viewModel::updateNotePreviewLines,
                    cleanModeEnabled = state.cleanModeEnabled,
                    onSelectCleanMode = viewModel::updateCleanMode,
                    readingTheme = readingTheme,
                    onSelectReadingTheme = viewModel::updateReadingTheme,
                    paperBackground = state.paperBackground,
                    onSelectPaperBackground = viewModel::updatePaperBackground
                )
            }

            if (state.selection.isActive) {
                SelectionToolbar(
                    state = state,
                    onToggleDone = { viewModel.batchSetChecked(true) },
                    onDelete = viewModel::requestDeleteSelected,
                    onExit = viewModel::exitSelectionMode
                )
            } else {
                EditorToolbar(
                    state = state,
                    onZoomIn = viewModel::zoomInSelected,
                    onZoomOut = viewModel::zoomOut,
                    onExpandAll = viewModel::expandAll,
                    onCollapseAll = viewModel::collapseAll,
                    onIndent = { state.selectedItemId?.let(viewModel::indent) },
                    onOutdent = { state.selectedItemId?.let(viewModel::outdent) },
                    onMoveUp = { state.selectedItemId?.let(viewModel::moveUp) },
                    onMoveDown = { state.selectedItemId?.let(viewModel::moveDown) },
                    onAddChild = { state.selectedItemId?.let(viewModel::startAddChild) },
                    onAddSibling = { state.selectedItemId?.let(viewModel::startAddSibling) },
                    onDelete = viewModel::requestDeleteSelected,
                    onAddRoot = viewModel::startAddRoot,
                    onManageDetails = { state.selectedItemId?.let { detailsItemId = it } },
                    onEnterSelection = viewModel::enterSelectionMode,
                    onSortChildren = { showSortDialog = true },
                    onMoveTo = { showMoveDialog = true },
                    focusSelectionEnabled = state.focusSelectionEnabled,
                    onToggleFocusSelection = viewModel::toggleFocusSelection,
                    onToggleTodayFocus = viewModel::toggleTodayFocus,
                    onClearTodayFocus = viewModel::clearTodayFocus,
                    onJumpToTodayFocus = viewModel::jumpToTodayFocusItem,
                    onSelectRootNumberingStyle = { style ->
                        viewModel.updateDocumentNumberingStyle(tree.document.id, style)
                    },
                    onAddToDailyPlan = {
                        state.selectedItemId?.let { id ->
                            state.tree.nodeById[id]?.item?.let { item ->
                                val parentTitle = state.tree.nodeById[item.parentId]?.item?.text
                                val title = parentTitle?.let { "$it - ${item.text}" } ?: item.text
                                onAddToDailyPlan(title, item.tags.map { it.id }, item.id)
                            }
                        }
                    },
                    onCopyToTask = {
                        state.selectedItemId?.let { id ->
                            state.tree.nodeById[id]?.let { node ->
                                onCopyToTask(
                                    node.item.text,
                                    node.item.note,
                                    node.children.sortedBy { it.item.position }.map { it.item.text }
                                )
                            }
                        }
                    },
                    onCopySubtree = viewModel::copySelectedSubtree,
                    onCutSubtree = viewModel::cutSelectedSubtree,
                    onPasteSubtree = { offsetDays -> viewModel.pasteSubtree(offsetDays) },
                    onDuplicate = { offsetDays, clearDates ->
                        viewModel.duplicateSelected(offsetDays, clearDates)
                    },
                    canPasteSubtree = state.canPasteSubtree
                )
            }
            androidx.compose.material3.HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
            )
        }

        Box(
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            val addingItem = state.overlay as? NestedEditorOverlay.AddingItem
            val listState = rememberLazyListState()
            val haptics = LocalHapticFeedback.current
            val density = LocalDensity.current
            val rowActions = remember(viewModel) {
                NestedRowActions(
                    toggleCollapsed = viewModel::toggleCollapsed,
                    zoomToItem = viewModel::zoomToItem,
                    selectItem = viewModel::selectItem,
                    toggleSelect = viewModel::toggleSelect,
                    startEditText = viewModel::startEditText,
                    cancelAddItem = viewModel::cancelAddItem,
                    toggleChecked = viewModel::toggleChecked,
                    saveItemText = viewModel::saveItemText,
                    startAddSibling = viewModel::startAddSibling
                )
            }
            var drag by remember { mutableStateOf<DragDropState?>(null) }

            val draggedDescendantIds = remember<Set<String>>(drag?.itemId, state.tree) {
                val id = drag?.itemId
                val node = if (id != null) state.tree.nodeById[id] else null
                if (node != null && node.hasChildren) {
                    val result = HashSet<String>()
                    val stack = ArrayDeque<NestedItemNode>()
                    stack.addAll(node.children)
                    while (stack.isNotEmpty()) {
                        val curr = stack.removeLast()
                        result.add(curr.item.id)
                        stack.addAll(curr.children)
                    }
                    result
                } else {
                    emptySet()
                }
            }
            val effectiveVisibleRows = remember(visibleRows, draggedDescendantIds) {
                if (draggedDescendantIds.isNotEmpty()) {
                    visibleRows.filterNot { it.node.item.id in draggedDescendantIds }
                } else {
                    visibleRows
                }
            }
            val rowIndexById = remember(effectiveVisibleRows) {
                HashMap<String, Int>(effectiveVisibleRows.size).apply {
                    effectiveVisibleRows.forEachIndexed { index, row ->
                        put(row.node.item.id, index)
                    }
                }
            }
            val guideAlpha by animateFloatAsState(
                targetValue = if (state.cleanModeEnabled) 0f else 1f,
                animationSpec = tween(durationMillis = 150),
                label = "nestedGuideAlpha"
            )
            val guidesFullyHidden = state.cleanModeEnabled && guideAlpha == 0f
            // Resolve heavy tree/guide/numbering inputs only when the visible
            // rows or tree change; selection/edit flags are cheap overlays.
            // Keep full guide data while fading out, then drop it once hidden.
            val rowBases = remember(effectiveVisibleRows, state.tree, guidesFullyHidden) {
                effectiveVisibleRows.map { row ->
                    nestedRowBase(row, state.tree, guidesHidden = guidesFullyHidden)
                }
            }
            val rowSnapshots = remember(
                rowBases,
                state.selection,
                state.selectedItemId,
                state.editingTextItemId,
                addingItem != null
            ) {
                rowBases.map { base ->
                    base.toSnapshot(
                        selection = state.selection,
                        selectedItemId = state.selectedItemId,
                        editingTextItemId = state.editingTextItemId,
                        isAddingItem = addingItem != null
                    )
                }
            }
            val selectionFocusActive = state.focusSelectionEnabled && !state.selection.isActive
            val selectionBranch = remember(
                state.tree,
                state.selectedItemId,
                effectiveVisibleRows,
                rowIndexById,
                state.selection.isActive
            ) {
                if (state.selection.isActive) {
                    null
                } else {
                    selectionBranchOf(
                        effectiveVisibleRows,
                        state.tree,
                        state.selectedItemId,
                        rowIndexById
                    )
                }
            }
            // Focus Selection still dims outside its branch; Today Focus is a
            // wash, so it contributes ranges to the rows instead of a tier.
            val focusRanges = remember(effectiveVisibleRows, selectionBranch, selectionFocusActive) {
                if (selectionFocusActive) listOfNotNull(selectionBranch?.range) else emptyList()
            }
            val focusAncestors = remember(state.tree, selectionBranch, selectionFocusActive) {
                if (selectionFocusActive) {
                    focusAncestorIdsOf(state.tree, selectionBranch?.rootId)
                } else {
                    emptySet()
                }
            }
            val todayFocusWashRanges = remember(effectiveVisibleRows, rowIndexById, state.todayFocusIds) {
                if (state.todayFocusIds.isEmpty()) {
                    emptyList()
                } else {
                    focusRangesOf(effectiveVisibleRows, state.todayFocusIds, rowIndexById)
                }
            }

            val updateDropTargetHolder = rememberUpdatedState<(DragDropState) -> Unit>(
                { current ->
                    val resolved = resolveDropTarget(
                        tree = state.tree,
                        rows = effectiveVisibleRows,
                        layoutInfo = listState.layoutInfo,
                        drag = current,
                        density = density,
                        rowIndexById = rowIndexById
                    )
                    if (resolved != null) {
                        current.targetParentId = resolved.parentId
                        current.targetIndex = resolved.index
                        current.indicatorRowId = resolved.rowId
                        current.below = resolved.below
                        current.indicatorDepth = resolved.depth
                        current.hasResolved = true
                    }
                }
            )

            // Edge auto-scroll while dragging with proportional velocity and real-time drop target updates.
            LaunchedEffect(drag?.itemId) {
                val active = drag ?: return@LaunchedEffect
                val edge = with(density) { 56.dp.toPx() }
                val maxVelocity = with(density) { 16.dp.toPx() }
                while (true) {
                    val info = listState.layoutInfo
                    val viewportY = active.pointerViewportY
                    val scrolled = when {
                        viewportY < edge && listState.canScrollBackward -> {
                            val factor = ((edge - viewportY) / edge).coerceIn(0.1f, 1f)
                            listState.scrollBy(-maxVelocity * factor)
                            true
                        }
                        viewportY > (info.viewportEndOffset - edge) && listState.canScrollForward -> {
                            val factor = ((viewportY - (info.viewportEndOffset - edge)) / edge).coerceIn(0.1f, 1f)
                            listState.scrollBy(maxVelocity * factor)
                            true
                        }
                        else -> false
                    }
                    if (scrolled) {
                        updateDropTargetHolder.value(active)
                    }
                    delay(16.milliseconds)
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .nestedPaperBackground(state.paperBackground)
                    .padding(horizontal = 8.dp)
            ) {
                if (addingItem != null && addingItem.draft.anchorId == null) {
                    item(key = "new-root", contentType = "new-item") {
                        NewItemRow(
                            depth = 0,
                            text = addingItem.draft.text,
                            onTextChange = viewModel::updateNewItemText,
                            onCommit = { viewModel.commitNewItem(thenContinue = false) },
                            onCancel = viewModel::cancelAddItem,
                            continuingLevels = emptySet(),
                            guideAlpha = guideAlpha
                        )
                    }
                }
                if (effectiveVisibleRows.isEmpty()) {
                    if (addingItem == null || addingItem.draft.anchorId != null) {
                        item(key = "empty-list", contentType = "empty-state") {
                            val hasOtherFilter = state.filters.query.isNotBlank() ||
                                state.filters.dateFilter != null ||
                                state.filters.selectedTagIds.isNotEmpty() ||
                                state.filters.hideChecked
                            EmptyNestedList(
                                onAddItem = viewModel::startAddRoot,
                                title = when {
                                    state.filters.todayFocusOnly -> "No today focus items"
                                    state.filters.minPriority != null -> "No matching priority"
                                    hasOtherFilter -> "No matches"
                                    state.filters.displayType == NestedDisplayType.Working ->
                                        "No working items"
                                    else -> "Nothing here yet"
                                },
                                subtitle = when {
                                    state.filters.todayFocusOnly ->
                                        "Mark items with Today Focus to see them here."
                                    state.filters.minPriority != null ->
                                        "Lower or clear the priority filter."
                                    hasOtherFilter ->
                                        "Adjust or reset the filters."
                                    state.filters.displayType == NestedDisplayType.Working ->
                                        "Nothing needs attention right now."
                                    else ->
                                        "Start with a root item, then indent items to build your outline."
                                }
                            )
                        }
                    }
                } else {
                    itemsIndexed(
                        items = effectiveVisibleRows,
                        key = { _, row -> row.node.item.id },
                        contentType = { _, _ -> "nested-row" }
                    ) { index, row ->
                        val rowSnapshot = rowSnapshots[index]
                        val isDragged by remember(row.node.item.id) {
                            derivedStateOf { drag?.itemId == row.node.item.id }
                        }
                        val indicator by remember(row.node.item.id) {
                            derivedStateOf { drag?.takeIf { it.indicatorRowId == row.node.item.id } }
                        }
                        val activeIndicator = indicator
                        val isDragActive = rowSnapshot.isSelected && drag != null
                        val draggedState = if (isDragged) drag else null
                        val dragShadowElevationPx = with(density) { 8.dp.toPx() }
                        Column(
                            modifier = Modifier
                                .animateItem()
                                .zIndex(if (isDragged) 2f else 0f)
                        ) {
                            if (activeIndicator != null && !activeIndicator.below) {
                                DropIndicatorLine(activeIndicator.indicatorDepth)
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        translationY = draggedState?.totalDragY ?: 0f
                                        translationX = draggedState?.totalDragX ?: 0f
                                        shadowElevation = if (isDragged) dragShadowElevationPx else 0f
                                        alpha = if (isDragged) 0.92f else 1f
                                    }
                                    .then(
                                        if (isDragged) {
                                            Modifier.background(
                                                MaterialTheme.colorScheme.surfaceContainerHigh,
                                                dragBackgroundShape
                                            )
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .pointerInput(row.node.item.id) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = { startOffset ->
                                                if (!viewModel.canStartDrag()) return@detectDragGesturesAfterLongPress
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                val entry = listState.layoutInfo.visibleItemsInfo
                                                    .firstOrNull { it.key == row.node.item.id }
                                                val initialY = (entry?.offset ?: 0) + startOffset.y.roundToInt()
                                                val newState = DragDropState(
                                                    itemId = row.node.item.id,
                                                    initialDepth = row.depth
                                                ).apply {
                                                    pointerViewportY = initialY
                                                    indicatorDepth = row.depth
                                                }
                                                drag = newState
                                                updateDropTargetHolder.value(newState)
                                            },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                val current = drag ?: return@detectDragGesturesAfterLongPress
                                                current.totalDragY += amount.y
                                                current.totalDragX += amount.x
                                                current.pointerViewportY += amount.y.roundToInt()
                                                updateDropTargetHolder.value(current)
                                            },
                                            onDragEnd = {
                                                val finished = drag
                                                drag = null
                                                if (finished != null && finished.hasResolved) {
                                                    viewModel.moveItemTo(
                                                        finished.itemId,
                                                        finished.targetParentId,
                                                        finished.targetIndex
                                                    )
                                                }
                                            },
                                            onDragCancel = { drag = null }
                                        )
                                    }
                            ) {
                                NestedItemRow(
                                    snapshot = rowSnapshot,
                                    actions = rowActions,
                                    spineLevel = selectionBranch
                                        ?.takeIf { branch ->
                                            index in branch.range &&
                                                branch.rootId != row.node.item.id
                                        }
                                        ?.depth,
                                    isSpineRoot = selectionBranch?.rootId == row.node.item.id,
                                    focusTier = focusTier(
                                        index = index,
                                        itemId = row.node.item.id,
                                        ranges = focusRanges,
                                        ancestorIds = focusAncestors
                                    ),
                                    isInTodayFocus = todayFocusWashRanges.any { index in it },
                                    isFirstTodayFocus = todayFocusWashRanges.any { it.first == index },
                                    isLastTodayFocus = todayFocusWashRanges.any { it.last == index },
                                    notePreviewLines = state.notePreviewLines,
                                    guidesHidden = state.cleanModeEnabled,
                                    guideAlpha = guideAlpha,
                                    isDragActive = isDragActive,
                                    isDragged = isDragged,
                                    isFirstVisibleRow = index == 0,
                                    density = density,
                                    todayDate = todayDate
                                )
                            }
                            if (activeIndicator != null && activeIndicator.below) {
                                DropIndicatorLine(activeIndicator.indicatorDepth)
                            }
                        }
                        if (addingItem != null && addingItem.draft.anchorId == row.node.item.id) {
                            NewItemRow(
                                depth = addingItem.draft.depth,
                                text = addingItem.draft.text,
                                onTextChange = viewModel::updateNewItemText,
                                onCommit = { viewModel.commitNewItem(thenContinue = true) },
                                onCancel = viewModel::cancelAddItem,
                                continuingLevels = row.continuingLevels,
                                guideAlpha = guideAlpha
                            )
                        }
                    }

                    item(key = "list-footer", contentType = "footer") {
                        Spacer(modifier = Modifier.height(40.dp))
                    }
                }
            }
            if (!state.selection.isActive) {
                val selectedItem = state.selectedItemId?.let { tree.itemById[it] }
                if (selectedItem != null) {
                    Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                        NestedFormattingBar(
                            item = selectedItem,
                            hasChildren = state.tree.nodeById[selectedItem.id]?.hasChildren == true,
                            onBlockChange = { block ->
                                viewModel.updateItemBlock(selectedItem.id, block)
                            },
                            onFormattingChange = { style, size, fontFamily, textColor, backgroundColor ->
                                viewModel.updateItemFormatting(selectedItem.id, style, size, fontFamily, textColor, backgroundColor)
                            },
                            onPresetApply = { preset ->
                                viewModel.applyPreset(selectedItem.id, preset)
                            },
                            onBorderChange = { shape, style, color, width ->
                                viewModel.updateItemBorder(selectedItem.id, shape, style, color, width)
                            },
                            onCalloutChange = { callout, title, icon ->
                                viewModel.updateItemCallout(selectedItem.id, callout, title, icon)
                            },
                            onCalloutLayoutChange = { layout ->
                                viewModel.updateItemCalloutLayout(selectedItem.id, layout)
                            },
                            onCalloutReset = {
                                viewModel.resetItemCalloutToDefaults(selectedItem.id)
                            },
                            onLabelChange = { label ->
                                viewModel.updateItemLabel(selectedItem.id, label)
                            },
                            onPriorityChange = { priority ->
                                viewModel.updateItemPriority(selectedItem.id, priority)
                            },
                            onGuideDotChange = { emoji ->
                                viewModel.updateItemGuideDot(selectedItem.id, emoji)
                            },
                            onGuideDotColorChange = { color ->
                                viewModel.updateItemGuideDotColor(selectedItem.id, color)
                            },
                            onGuideStyleChange = { style ->
                                viewModel.updateItemGuideStyle(selectedItem.id, style)
                            },
                            onNumberingStyleChange = { style ->
                                viewModel.updateItemNumberingStyle(selectedItem.id, style)
                            },
                            onDateRangeChange = { startDate, endDate ->
                                viewModel.updateItemDateRange(selectedItem.id, startDate, endDate)
                            },
                            availableTags = state.availableTags,
                            onTagsChange = { viewModel.updateItemTags(selectedItem.id, it) },
                            cleanModeEnabled = state.cleanModeEnabled,
                            onEditText = { viewModel.startEditItemText(selectedItem.id) },
                            onToggleNote = { viewModel.startEditNote(selectedItem.id) },
                            onToggleCheckbox = { viewModel.toggleCheckboxEnabled(selectedItem.id) },
                            onEnableCheckboxForChildren = { viewModel.enableCheckboxForChildren(selectedItem.id) },
                            onSetChecked = { checked -> viewModel.setChecked(selectedItem.id, checked) },
                            onManageDetails = { detailsItemId = selectedItem.id }
                        )
                    }
                }
            }
        }
    }

    when (val overlay = state.overlay) {
        is NestedEditorOverlay.ConfirmDelete -> {
            val deleteCount = overlay.itemIds.size
            val singleItemText = if (deleteCount == 1) {
                overlay.itemIds.firstOrNull()?.let { state.tree.itemById[it]?.text } ?: ""
            } else {
                ""
            }
            AlertDialog(
                onDismissRequest = viewModel::dismissDeleteConfirm,
                title = { Text(stringResource(Res.string.nested_confirm_delete)) },
                text = {
                    if (deleteCount <= 1) {
                        Text(stringResource(Res.string.nested_delete_confirm, singleItemText))
                    } else {
                        Text(stringResource(Res.string.nested_delete_confirm_multiple, deleteCount))
                    }
                },
                confirmButton = {
                    TextButton(onClick = viewModel::confirmDeleteSelected) {
                        Text(stringResource(Res.string.nested_batch_delete))
                    }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::dismissDeleteConfirm) {
                        Text(stringResource(Res.string.cancel))
                    }
                }
            )
        }
        is NestedEditorOverlay.EditingText -> {
            val isNote = overlay.target == NestedTextEditorTarget.Note
            NestedTextEditorSheet(
                itemId = overlay.itemId,
                initialText = overlay.initialText,
                title = if (isNote) {
                    stringResource(Res.string.nested_edit_note)
                } else {
                    stringResource(Res.string.nested_edit_text)
                },
                placeholder = if (isNote) {
                    stringResource(Res.string.nested_editor_note_placeholder)
                } else {
                    stringResource(Res.string.nested_editor_write_item_text)
                },
                maxLength = NESTED_NOTE_MAX_LENGTH,
                startsInPreview = isNote && overlay.initialText.isNotEmpty(),
                allowBlank = isNote,
                onDismiss = viewModel::dismissTextEditor,
                onSave = { value ->
                    when (overlay.target) {
                        NestedTextEditorTarget.Note -> viewModel.saveItemNote(overlay.itemId, value)
                        NestedTextEditorTarget.ItemText ->
                            viewModel.saveItemTextFromEditor(overlay.itemId, value)
                    }
                }
            )
        }
        else -> {}
    }

    detailsItemId?.let { itemId ->
        state.tree.nodeById[itemId]?.let { node ->
            NestedItemDetailsDialog(
                node = node,
                summary = state.tree.metricSummaryById[itemId] ?: NestedMetricSummary(),
                onDismiss = { detailsItemId = null },
                onSave = { mins, pol, show, progress, metrics ->
                    viewModel.updateItemMetricSettings(itemId, mins, pol, show)
                    viewModel.updateItemProgress(itemId, progress)
                    viewModel.replaceManualMetrics(itemId, metrics)
                    detailsItemId = null
                }
            )
        }
    }

    if (showMoveDialog) {
        val selectedId = state.selectedItemId
        val node = selectedId?.let { state.tree.nodeById[it] }
        if (selectedId != null && node != null) {
            val destinations = remember(state.tree, selectedId) {
                moveDestinations(state.tree.flatItems, selectedId)
            }
            val childCounts = remember(state.tree) {
                state.tree.nodeById.mapValues { it.value.children.size }
            }
            MoveToDialog(
                itemText = node.item.text.ifBlank { "Untitled item" },
                destinations = destinations,
                childCounts = childCounts,
                onDismiss = { showMoveDialog = false },
                onApply = { destinationId ->
                    viewModel.moveUnderSelected(destinationId)
                    showMoveDialog = false
                }
            )
        }
    }

    if (showSortDialog) {
        state.selectedItemId?.let { state.tree.nodeById[it] }?.let { node ->
            SortChildrenDialog(
                itemText = node.item.text.ifBlank { "Untitled item" },
                onDismiss = { showSortDialog = false },
                onApply = { order ->
                    viewModel.sortChildrenOfSelected(order)
                    showSortDialog = false
                }
            )
        }
    }
}
