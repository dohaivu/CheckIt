package com.checkit.ui.nested

import com.checkit.domain.MetricItem
import com.checkit.domain.nested.GuideDot
import com.checkit.domain.nested.MetricRollupPolicy
import com.checkit.domain.nested.NestedBlockKind
import com.checkit.domain.nested.NestedColorToken
import com.checkit.domain.nested.NestedFontFamily
import com.checkit.domain.nested.NestedBorderShape
import com.checkit.domain.nested.NestedBorderStyle
import com.checkit.domain.nested.NestedBorderWidth
import com.checkit.domain.nested.NestedCalloutStyle
import com.checkit.domain.nested.NestedCalloutLayout
import com.checkit.domain.nested.NestedDocument
import com.checkit.domain.nested.NestedDocumentTree
import com.checkit.domain.nested.NestedGuideStyle
import com.checkit.domain.nested.NestedHighlighterGeometry
import com.checkit.domain.nested.NestedItemNode
import com.checkit.domain.nested.NestedItemStyle
import com.checkit.domain.nested.NestedListItem
import com.checkit.domain.nested.NestedSortOrder
import com.checkit.domain.nested.NestedSubtreeClip
import com.checkit.domain.nested.MoveDestinations
import com.checkit.domain.nested.FocusRow
import com.checkit.domain.nested.EffectiveRowVisuals
import com.checkit.domain.nested.NestedDatePreset
import com.checkit.domain.nested.NestedDateWindow
import com.checkit.domain.nested.NestedRollingPreset
import com.checkit.domain.nested.formatNestedNumber
import com.checkit.domain.nested.buildNestedFocusRows
import com.checkit.domain.nested.captureNestedSubtrees
import com.checkit.domain.nested.moveNestedItemsToPosition
import com.checkit.domain.nested.normalizeNestedSelectionIds
import com.checkit.domain.nested.NestedFocusSource
import com.checkit.domain.nested.moveDestinations
import com.checkit.domain.nested.parseNestedPastedOutline
import com.checkit.domain.nested.NestedMetricSummary
import com.checkit.domain.nested.NestedOutlineProjection
import com.checkit.domain.nested.NestedRowPreset
import com.checkit.domain.nested.applyTo
import com.checkit.domain.nested.toNestedItemStyle
import com.checkit.domain.nested.parseNestedMarkdownOutline
import com.checkit.domain.nested.NestedTextSize
import com.checkit.domain.nested.NestedTextStyle
import com.checkit.domain.nested.NestedTextStyleFlag
import com.checkit.domain.nested.computeNestedInsertPosition
import com.checkit.domain.nested.filterNestedTreeWithContext
import com.checkit.domain.TagItem
import com.checkit.domain.TaskPriority
import com.checkit.ui.isValidForSave
import com.checkit.ui.tasks.PredefinedLabels
import com.checkit.domain.usecase.AddNestedDocumentUseCase
import com.checkit.domain.usecase.AddNestedItemUseCase
import com.checkit.domain.usecase.ApplyNestedItemStyleUseCase
import com.checkit.domain.usecase.CopyNestedItemStyleUseCase
import com.checkit.domain.usecase.CopyNestedSubtreeUseCase
import com.checkit.domain.usecase.CutNestedSubtreeUseCase
import com.checkit.domain.usecase.DuplicateNestedItemUseCase
import com.checkit.domain.usecase.DeleteNestedDocumentUseCase
import com.checkit.domain.usecase.DeleteNestedItemsUseCase
import com.checkit.domain.usecase.InsertNestedOutlineUseCase
import com.checkit.domain.usecase.InsertNestedSubtreeUseCase
import com.checkit.domain.usecase.NestedSubtreeSnapshot
import com.checkit.domain.usecase.MoveNestedItemsUseCase
import com.checkit.domain.usecase.NestedSubtreeClipboard
import com.checkit.domain.usecase.NestedStyleClipboard
import com.checkit.domain.usecase.ObserveNestedDocumentTreeUseCase
import com.checkit.domain.usecase.ObserveNestedDocumentsUseCase
import com.checkit.domain.usecase.ObserveNestedTagsUseCase
import com.checkit.domain.usecase.PasteNestedSubtreeUseCase
import com.checkit.domain.usecase.RenameNestedDocumentUseCase
import com.checkit.domain.usecase.ReorderNestedDocumentsUseCase
import com.checkit.domain.usecase.ReplaceNestedManualMetricsUseCase
import com.checkit.domain.usecase.SetNestedItemCheckboxEnabledUseCase
import com.checkit.domain.usecase.SetNestedItemsCheckedUseCase
import com.checkit.domain.usecase.SetNestedItemsCollapsedUseCase
import com.checkit.domain.usecase.ToggleNestedItemCollapsedUseCase
import com.checkit.domain.usecase.UpdateNestedItemBlockUseCase
import com.checkit.domain.usecase.UpdateNestedItemDateRangeUseCase
import com.checkit.domain.usecase.UpdateNestedItemFormattingUseCase
import com.checkit.domain.usecase.UpdateNestedItemBorderUseCase
import com.checkit.domain.usecase.UpdateNestedItemCalloutUseCase
import com.checkit.domain.usecase.UpdateNestedItemCalloutLayoutUseCase
import com.checkit.domain.usecase.ResetNestedItemCalloutToDefaultsUseCase
import com.checkit.domain.usecase.UpdateNestedItemGuideDotUseCase
import com.checkit.domain.usecase.UpdateNestedItemGuideDotColorUseCase
import com.checkit.domain.usecase.UpdateNestedItemGuideStyleUseCase
import com.checkit.domain.usecase.UpdateNestedItemNumberingStyleUseCase
import com.checkit.domain.usecase.UpdateNestedDocumentNumberingStyleUseCase
import com.checkit.domain.nested.NestedNumberingStyle
import com.checkit.domain.usecase.UpdateNestedItemLabelUseCase
import com.checkit.domain.usecase.UpdateNestedItemMetricSettingsUseCase
import com.checkit.domain.usecase.UpdateNestedItemNoteUseCase
import com.checkit.domain.usecase.UpdateNestedItemPriorityUseCase
import com.checkit.domain.usecase.UpdateNestedItemProgressUseCase
import com.checkit.domain.usecase.UpdateNestedItemTagsUseCase
import com.checkit.domain.usecase.UpdateNestedItemTextUseCase
import com.checkit.domain.usecase.NestedMarkdownExportOptions
import com.checkit.domain.usecase.toExportData
import com.checkit.domain.usecase.toMarkdown
import com.checkit.domain.usecase.toNestedItemNode
import com.checkit.domain.usecase.ExportNestedDocumentJsonUseCase
import com.checkit.domain.usecase.ImportNestedDocumentJsonUseCase
import com.checkit.infrastructure.initKoin
import com.checkit.ui.quicknote.QuickNoteAppleBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import org.koin.core.KoinApplication
import org.koin.mp.KoinPlatform

/**
 * Swift-friendly facade over the nested-list use cases for the macOS
 * SwiftUI window. SwiftUI cannot consume suspend functions or
 * [kotlinx.coroutines.flow.Flow] directly, so all interop goes through
 * callbacks delivered on the Main thread — same pattern as
 * QuickNoteMenuHelper.
 *
 * Nullable Kotlin Int parameters surface to Swift as KotlinInt?
 * (pass nil for null). Entity ids are Strings (stable UUIDs for sync);
 * blank means null for optional parent/anchor ids.
 *
 * The helper caches the latest observed tree so draft-commit position
 * math (mirroring NestedListsViewModel.commitNewItem) and move planning
 * reuse the shared pure logic instead of reimplementing it in Swift.
 * Sync between Android and macOS falls out naturally: both go through
 * the same repository/DAO, so Room is the source of truth and the tree
 * Flow re-emits on every mutation.
 */
class NestedAppleSubscription internal constructor(
    private val job: Job,
) {
    fun cancel() {
        job.cancel()
    }
}

class NestedAppleHelper(
    private val observeDocuments: ObserveNestedDocumentsUseCase,
    private val observeTags: ObserveNestedTagsUseCase,
    private val observeTree: ObserveNestedDocumentTreeUseCase,
    private val addDocument: AddNestedDocumentUseCase,
    private val renameDocumentUseCase: RenameNestedDocumentUseCase,
    private val deleteDocument: DeleteNestedDocumentUseCase,
    private val reorderDocumentsUseCase: ReorderNestedDocumentsUseCase,
    private val addItem: AddNestedItemUseCase,
    private val insertOutline: InsertNestedOutlineUseCase,
    private val updateItemText: UpdateNestedItemTextUseCase,
    private val updateItemNote: UpdateNestedItemNoteUseCase,
    private val updateItemLabel: UpdateNestedItemLabelUseCase,
    private val updateItemBlock: UpdateNestedItemBlockUseCase,
    private val updateItemFormatting: UpdateNestedItemFormattingUseCase,
    private val updateItemBorder: UpdateNestedItemBorderUseCase,
    private val updateItemCallout: UpdateNestedItemCalloutUseCase,
    private val updateItemCalloutLayout: UpdateNestedItemCalloutLayoutUseCase,
    private val resetItemCalloutToDefaults: ResetNestedItemCalloutToDefaultsUseCase,
    private val updateItemDateRange: UpdateNestedItemDateRangeUseCase,
    private val updateItemPriority: UpdateNestedItemPriorityUseCase,
    private val updateItemGuideDot: UpdateNestedItemGuideDotUseCase,
    private val updateItemGuideDotColor: UpdateNestedItemGuideDotColorUseCase,
    private val updateItemGuideStyle: UpdateNestedItemGuideStyleUseCase,
    private val updateItemNumberingStyle: UpdateNestedItemNumberingStyleUseCase,
    private val updateDocumentNumberingStyle: UpdateNestedDocumentNumberingStyleUseCase,
    private val updateItemTags: UpdateNestedItemTagsUseCase,
    private val updateItemMetricSettings: UpdateNestedItemMetricSettingsUseCase,
    private val updateItemProgress: UpdateNestedItemProgressUseCase,
    private val replaceManualMetrics: ReplaceNestedManualMetricsUseCase,
    private val setCheckboxEnabled: SetNestedItemCheckboxEnabledUseCase,
    private val setItemsChecked: SetNestedItemsCheckedUseCase,
    private val toggleCollapsedUseCase: ToggleNestedItemCollapsedUseCase,
    private val setItemsCollapsed: SetNestedItemsCollapsedUseCase,
    private val moveItems: MoveNestedItemsUseCase,
    private val deleteItems: DeleteNestedItemsUseCase,
    private val copySubtreeUseCase: CopyNestedSubtreeUseCase,
    private val cutSubtreeUseCase: CutNestedSubtreeUseCase,
    private val pasteSubtreeUseCase: PasteNestedSubtreeUseCase,
    private val insertNestedSubtreeUseCase: InsertNestedSubtreeUseCase,
    private val duplicateItemUseCase: DuplicateNestedItemUseCase,
    private val subtreeClipboard: NestedSubtreeClipboard,
    private val styleClipboard: NestedStyleClipboard,
    private val copyStyle: CopyNestedItemStyleUseCase,
    private val applyStyle: ApplyNestedItemStyleUseCase,
    private val exportDocumentJsonUseCase: ExportNestedDocumentJsonUseCase,
    private val importDocumentJsonUseCase: ImportNestedDocumentJsonUseCase,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val moveMutex = Mutex()
    private val structureMutex = Mutex()

    /** Latest tree snapshot per observed document, for draft/move planning. */
    private val latestTrees = mutableMapOf<String, NestedDocumentTree>()

    /** Latest tags seen by the editor, so template inserts can resolve names. */
    private var latestTags: List<TagItem> = emptyList()

    fun observeDocumentList(onUpdate: (List<NestedDocument>) -> Unit): NestedAppleSubscription {
        val job = scope.launch {
            observeDocuments().collect { onUpdate(it) }
        }
        return NestedAppleSubscription(job)
    }

    fun observeTagList(onUpdate: (List<TagItem>) -> Unit): NestedAppleSubscription {
        val job = scope.launch {
            observeTags().collect { tags ->
                latestTags = tags
                onUpdate(tags)
            }
        }
        return NestedAppleSubscription(job)
    }

    fun observeDocumentTree(documentId: String, onUpdate: (NestedDocumentTree) -> Unit): NestedAppleSubscription {
        val job = scope.launch {
            observeTree(documentId).collect { tree ->
                latestTrees[documentId] = tree
                onUpdate(tree)
            }
        }
        return NestedAppleSubscription(job)
    }

    // --- Documents ---

    fun createDocument(title: String, onDone: (String) -> Unit) {
        scope.launch {
            val id = runCatching { addDocument(title) }.getOrNull() ?: ""
            onDone(id)
        }
    }

    fun renameDocument(documentId: String, title: String) {
        scope.launch { runCatching { renameDocumentUseCase(documentId, title) } }
    }

    fun removeDocument(documentId: String) {
        scope.launch {
            runCatching { deleteDocument(documentId) }
            latestTrees.remove(documentId)
        }
    }

    fun reorderDocuments(documentIds: List<String>) {
        scope.launch { runCatching { reorderDocumentsUseCase(documentIds) } }
    }

    // --- Items: add (mirrors NestedListsViewModel.commitNewItem position math) ---

    /**
     * Commits a new item. Blank [anchorId]/[parentId] mean null (root insert).
     * onDone receives the new item id (or blank on failure/blank).
     */
    fun commitItem(
        documentId: String,
        anchorId: String,
        parentId: String,
        text: String,
        onDone: (String) -> Unit,
    ) {
        scope.launch {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) {
                onDone("")
                return@launch
            }
            val anchor: String? = anchorId.takeIf { it.isNotEmpty() }
            val parent: String? = parentId.takeIf { it.isNotEmpty() }
            val items = latestTrees[documentId]?.flatItems.orEmpty()
            val (resolvedParent, position) = computeNestedInsertPosition(items, anchor, parent)
            val id = runCatching { addItem(documentId, resolvedParent, trimmed, position) }.getOrNull() ?: ""
            onDone(id)
        }
    }

    /**
     * Creates one item per parsed pasted outline row (see
     * [parseNestedPastedOutline]) as the last child of [parentId], or at the
     * document root when [parentId] is blank. Bullet indentation becomes real
     * nesting, `[ ]`/`[x]` become checkboxes, and the rows are written in one
     * transaction so a multi-level paste arrives as a subtree. Expands a
     * collapsed target so the new rows are visible. [onDone] receives the
     * inserted row count.
     */
    fun addChildItems(
        documentId: String,
        parentId: String,
        text: String,
        onDone: (Int, List<String>) -> Unit,
    ) {
        val rows = parseNestedPastedOutline(text)
        val parent: String? = parentId.takeIf { it.isNotEmpty() }
        if (rows.isEmpty()) {
            onDone(0, emptyList())
            return
        }
        scope.launch {
            val inserted = runCatching {
                insertOutline.insert(
                    documentId = documentId,
                    parentId = parent,
                    rows = rows,
                    currentItems = latestTrees[documentId]?.flatItems.orEmpty()
                )
            }.getOrDefault(emptyList())
            if (inserted.isNotEmpty() && parent != null &&
                latestTrees[documentId]?.nodeById?.get(parent)?.item?.collapsed == true
            ) {
                runCatching { toggleCollapsedUseCase(parent) }
            }
            onDone(inserted.size, inserted.filter { it.parentId == parent }.map { it.id })
        }
    }

    /**
     * Inserts a copy of [itemId] as its next sibling, excluding descendants.
     * [onDone] receives the new item id, or blank on failure.
     */
    fun duplicateItem(
        documentId: String,
        itemId: String,
        dateOffsetDays: Int,
        clearDates: Boolean,
        onDone: (String) -> Unit
    ) {
        scope.launch {
            val items = latestTrees[documentId]?.flatItems.orEmpty()
            val newId = runCatching {
                duplicateItemUseCase(items, itemId, dateOffsetDays, clearDates)
            }.getOrNull() ?: ""
            onDone(newId)
        }
    }

    fun saveItemText(itemId: String, text: String) {
        scope.launch { runCatching { updateItemText(itemId, text) } }
    }

    fun saveItemNote(itemId: String, note: String?) {
        scope.launch { runCatching { updateItemNote(itemId, note?.take(NESTED_NOTE_MAX_LENGTH)) } }
    }

    fun saveItemLabel(itemId: String, label: String?) {
        scope.launch { runCatching { updateItemLabel(itemId, label) } }
    }

    fun saveItemLabelForItems(itemIds: List<String>, label: String?) {
        applyToItems(itemIds) { updateItemLabel(it, label) }
    }

    private fun applyToItems(itemIds: List<String>, action: suspend (String) -> Unit) {
        if (itemIds.isEmpty()) return
        scope.launch {
            structureMutex.withLock {
                for (id in itemIds) {
                    runCatching { action(id) }
                }
            }
        }
    }

    private fun cachedItem(itemId: String): NestedListItem? =
        latestTrees.values.asSequence().mapNotNull { it.itemById[itemId] }.firstOrNull()

    /** Shared predefined labels so Swift and Android offer the same choices. */
    fun predefinedLabels(): List<String> = PredefinedLabels

    // --- Formatting & metadata (same use cases as Android) ---

    fun updateFormatting(
        itemId: String,
        style: NestedTextStyle,
        textSize: NestedTextSize,
        fontFamily: NestedFontFamily,
        textColor: NestedColorToken,
        backgroundColor: NestedColorToken
    ) {
        scope.launch { runCatching { updateItemFormatting(itemId, style, textSize, fontFamily, textColor, backgroundColor) } }
    }

    /** Row block shape (Outline / Paragraph / Quote / Divider), string-based for Swift. */
    fun updateBlockByName(itemId: String, blockName: String) {
        val block = runCatching { NestedBlockKind.valueOf(blockName) }.getOrNull() ?: return
        scope.launch { runCatching { updateItemBlock(itemId, block) } }
    }

    fun updateBlockByNameForItems(itemIds: List<String>, blockName: String) {
        val block = runCatching { NestedBlockKind.valueOf(blockName) }.getOrNull() ?: return
        applyToItems(itemIds) { updateItemBlock(it, block) }
    }

    /** String-based overloads so Swift never touches reserved-word enum cases. */
    fun updateFormattingByName(
        itemId: String,
        styleName: String,
        textSizeName: String,
        fontFamilyName: String,
        textColorName: String,
        backgroundColorName: String
    ) {
        scope.launch {
            runCatching {
                updateItemFormatting(
                    itemId,
                    NestedTextStyle.parse(styleName),
                    runCatching { NestedTextSize.valueOf(textSizeName) }.getOrDefault(NestedTextSize.Normal),
                    NestedFontFamily.fromName(fontFamilyName),
                    NestedColorToken.valueOf(textColorName),
                    NestedColorToken.valueOf(backgroundColorName)
                )
            }
        }
    }

    /**
     * Partial formatting update across selected rows: null fields keep each
     * item's existing value, so changing only text color or background does
     * not overwrite other selected rows' styles/colors.
     */
    fun updateFormattingFieldsForItems(
        itemIds: List<String>,
        styleName: String?,
        textSizeName: String?,
        fontFamilyName: String?,
        textColorName: String?,
        backgroundColorName: String?
    ) {
        if (itemIds.isEmpty()) return
        val style = styleName?.let { NestedTextStyle.parse(it) }
        val textSize = textSizeName?.let {
            runCatching { NestedTextSize.valueOf(it) }.getOrNull()
        }
        val fontFamily = fontFamilyName?.let { NestedFontFamily.fromName(it) }
        val textColor = textColorName?.let { runCatching { NestedColorToken.valueOf(it) }.getOrNull() }
        val background = backgroundColorName?.let { runCatching { NestedColorToken.valueOf(it) }.getOrNull() }
        scope.launch {
            structureMutex.withLock {
                for (itemId in itemIds) {
                    val item = cachedItem(itemId) ?: continue
                    runCatching {
                        updateItemFormatting(
                            itemId,
                            style ?: item.textStyle,
                            textSize ?: item.textSize,
                            fontFamily ?: item.fontFamily,
                            textColor ?: item.textColor,
                            background ?: item.backgroundColor
                        )
                    }
                }
            }
        }
    }

    /** Toggles one style flag per item, preserving each row's other flags. */
    fun toggleTextStyleFlagForItems(itemIds: List<String>, flagName: String) {
        if (itemIds.isEmpty()) return
        val flag = runCatching { NestedTextStyleFlag.valueOf(flagName) }.getOrNull() ?: return
        scope.launch {
            structureMutex.withLock {
                for (itemId in itemIds) {
                    val item = cachedItem(itemId) ?: continue
                    runCatching {
                        updateItemFormatting(
                            itemId,
                            item.textStyle.toggled(flag),
                            item.textSize,
                            item.fontFamily,
                            item.textColor,
                            item.backgroundColor
                        )
                    }
                }
            }
        }
    }

    /** Border shape/style/color/width, string-based for the SwiftUI editor. Null width inherits the preset. */
    fun updateBorderByName(itemId: String, shapeName: String, styleName: String, borderColorName: String, borderWidthName: String?) {
        scope.launch {
            runCatching {
                updateItemBorder(
                    itemId,
                    NestedBorderShape.valueOf(shapeName),
                    NestedBorderStyle.valueOf(styleName),
                    NestedColorToken.valueOf(borderColorName),
                    borderWidthName?.let { NestedBorderWidth.valueOf(it) }
                )
            }
        }
    }

    fun updateBorderShapeForItems(itemIds: List<String>, shapeName: String) {
        val shape = runCatching { NestedBorderShape.valueOf(shapeName) }.getOrNull() ?: return
        scope.launch {
            structureMutex.withLock {
                for (itemId in itemIds) {
                    val item = cachedItem(itemId) ?: continue
                    runCatching { updateItemBorder(itemId, shape, item.borderStyle, item.borderColor, item.borderWidth) }
                }
            }
        }
    }

    fun updateBorderStyleForItems(itemIds: List<String>, styleName: String) {
        val style = runCatching { NestedBorderStyle.valueOf(styleName) }.getOrNull() ?: return
        scope.launch {
            structureMutex.withLock {
                for (itemId in itemIds) {
                    val item = cachedItem(itemId) ?: continue
                    runCatching { updateItemBorder(itemId, item.borderShape, style, item.borderColor, item.borderWidth) }
                }
            }
        }
    }

    fun updateBorderColorForItems(itemIds: List<String>, borderColorName: String) {
        val color = runCatching { NestedColorToken.valueOf(borderColorName) }.getOrNull() ?: return
        scope.launch {
            structureMutex.withLock {
                for (itemId in itemIds) {
                    val item = cachedItem(itemId) ?: continue
                    runCatching { updateItemBorder(itemId, item.borderShape, item.borderStyle, color, item.borderWidth) }
                }
            }
        }
    }

    fun updateBorderWidthForItems(itemIds: List<String>, borderWidthName: String?) {
        val width = borderWidthName?.let { runCatching { NestedBorderWidth.valueOf(it) }.getOrNull() }
        scope.launch {
            structureMutex.withLock {
                for (itemId in itemIds) {
                    val item = cachedItem(itemId) ?: continue
                    runCatching { updateItemBorder(itemId, item.borderShape, item.borderStyle, item.borderColor, width) }
                }
            }
        }
    }

    /** Callout style plus optional title/icon overrides; blank title means default. */
    fun updateCalloutByName(
        itemId: String,
        calloutName: String,
        calloutTitle: String?,
        calloutIcon: String?
    ) {
        scope.launch {
            runCatching {
                val title = calloutTitle?.trim()?.takeIf { it.isNotBlank() }
                updateItemCallout(
                    itemId,
                    NestedCalloutStyle.valueOf(calloutName),
                    title,
                    calloutIcon
                )
            }
        }
    }

    fun updateCalloutStyleForItems(itemIds: List<String>, calloutName: String) {
        val callout = runCatching { NestedCalloutStyle.valueOf(calloutName) }.getOrNull() ?: return
        val clearing = callout == NestedCalloutStyle.None
        scope.launch {
            structureMutex.withLock {
                for (itemId in itemIds) {
                    val item = cachedItem(itemId) ?: continue
                    runCatching {
                        updateItemCallout(
                            itemId,
                            callout,
                            if (clearing) null else item.calloutTitle,
                            if (clearing) null else item.calloutIcon
                        )
                    }
                }
            }
        }
    }

    fun updateCalloutForItems(
        itemIds: List<String>,
        calloutName: String,
        calloutTitle: String?,
        calloutIcon: String?
    ) {
        val callout = runCatching { NestedCalloutStyle.valueOf(calloutName) }.getOrNull() ?: return
        val title = calloutTitle?.trim()?.takeIf { it.isNotBlank() }
        applyToItems(itemIds) { updateItemCallout(it, callout, title, calloutIcon) }
    }

    /** Updates callout title/icon on selected rows while preserving each row's callout style. */
    fun updateCalloutTitleForItems(
        itemIds: List<String>,
        calloutTitle: String?,
        calloutIcon: String?
    ) {
        val title = calloutTitle?.trim()?.takeIf { it.isNotBlank() }
        scope.launch {
            structureMutex.withLock {
                for (itemId in itemIds) {
                    val item = cachedItem(itemId) ?: continue
                    runCatching { updateItemCallout(itemId, item.callout, title, calloutIcon) }
                }
            }
        }
    }

    /** Callout layout override; null or invalid string resets to preset default. */
    fun updateCalloutLayoutByName(itemId: String, layoutName: String?) {
        scope.launch {
            runCatching {
                val layout = layoutName?.let { runCatching { NestedCalloutLayout.valueOf(it) }.getOrNull() }
                updateItemCalloutLayout(itemId, layout)
            }
        }
    }

    fun updateCalloutLayoutForItems(itemIds: List<String>, layoutName: String?) {
        val layout = layoutName?.let { runCatching { NestedCalloutLayout.valueOf(it) }.getOrNull() }
        applyToItems(itemIds) { updateItemCalloutLayout(it, layout) }
    }

    /** Clears item visual overrides so the selected callout preset shows through. */
    fun resetCalloutToDefaults(itemId: String) {
        scope.launch { runCatching { resetItemCalloutToDefaults(itemId) } }
    }

    fun resetCalloutToDefaultsForItems(itemIds: List<String>) {
        applyToItems(itemIds) { resetItemCalloutToDefaults(it) }
    }

    /**
     * Dates cross the bridge as epoch days (LocalDate.toEpochDays()).
     * Pass Int.MIN_VALUE to clear one side.
     */
    fun updateDateRangeDays(itemId: String, startEpochDays: Int, endEpochDays: Int) {
        scope.launch {
            runCatching {
                updateItemDateRange(
                    itemId,
                    startEpochDays.takeIf { it != Int.MIN_VALUE }?.let { LocalDate.fromEpochDays(it) },
                    endEpochDays.takeIf { it != Int.MIN_VALUE }?.let { LocalDate.fromEpochDays(it) }
                )
            }
        }
    }

    fun updateDateRangeDaysForItems(itemIds: List<String>, startEpochDays: Int, endEpochDays: Int) {
        val start = startEpochDays.takeIf { it != Int.MIN_VALUE }?.let { LocalDate.fromEpochDays(it) }
        val end = endEpochDays.takeIf { it != Int.MIN_VALUE }?.let { LocalDate.fromEpochDays(it) }
        applyToItems(itemIds) { updateItemDateRange(it, start, end) }
    }

    fun updatePriority(itemId: String, priority: TaskPriority) {
        scope.launch { runCatching { updateItemPriority(itemId, priority) } }
    }

    fun updatePriorityByName(itemId: String, priorityName: String) {
        scope.launch { runCatching { updateItemPriority(itemId, TaskPriority.valueOf(priorityName)) } }
    }

    fun updatePriorityByNameForItems(itemIds: List<String>, priorityName: String) {
        val priority = runCatching { TaskPriority.valueOf(priorityName) }.getOrNull() ?: return
        applyToItems(itemIds) { updateItemPriority(it, priority) }
    }

    /** Guide-dot emoji; pass null (or blank) to restore the default dot. */
    fun updateGuideDot(itemId: String, guideDot: String?) {
        scope.launch { runCatching { updateItemGuideDot(itemId, guideDot) } }
    }

    fun updateGuideDotForItems(itemIds: List<String>, guideDot: String?) {
        applyToItems(itemIds) { updateItemGuideDot(it, guideDot) }
    }

    /** Nullable token override for the row's dot and guide segments. */
    fun updateGuideDotColorByName(itemId: String, guideDotColorName: String?) {
        scope.launch {
            runCatching {
                updateItemGuideDotColor(
                    itemId,
                    guideDotColorName?.let { NestedColorToken.valueOf(it) }?.takeIf { it != NestedColorToken.Default }
                )
            }
        }
    }

    fun updateGuideDotColorByNameForItems(itemIds: List<String>, guideDotColorName: String?) {
        val color = guideDotColorName
            ?.let { runCatching { NestedColorToken.valueOf(it) }.getOrNull() }
            ?.takeIf { it != NestedColorToken.Default }
        applyToItems(itemIds) { updateItemGuideDotColor(it, color) }
    }

    /** Vertical guide stroke style; unknown names are ignored. */
    fun updateGuideStyleByName(itemId: String, styleName: String) {
        val style = runCatching { NestedGuideStyle.valueOf(styleName) }.getOrNull() ?: return
        scope.launch { runCatching { updateItemGuideStyle(itemId, style) } }
    }

    fun updateGuideStyleByNameForItems(itemIds: List<String>, styleName: String) {
        val style = runCatching { NestedGuideStyle.valueOf(styleName) }.getOrNull() ?: return
        applyToItems(itemIds) { updateItemGuideStyle(it, style) }
    }

    /** Sets numbering style for the row's direct children. */
    fun setNumberingStyle(itemId: String, styleKey: String) {
        val style = NestedNumberingStyle.fromKey(styleKey)
        scope.launch { runCatching { updateItemNumberingStyle(itemId, style) } }
    }

    fun setNumberingStyleForItems(itemIds: List<String>, styleKey: String) {
        val style = NestedNumberingStyle.fromKey(styleKey)
        applyToItems(itemIds) { updateItemNumberingStyle(it, style) }
    }

    /** Sets numbering style for the document's root level. */
    fun setDocumentNumberingStyle(documentId: String, styleKey: String) {
        val style = NestedNumberingStyle.fromKey(styleKey)
        scope.launch { runCatching { updateDocumentNumberingStyle(documentId, style) } }
    }

    fun updateTags(itemId: String, tagIds: List<String>) {
        scope.launch { runCatching { updateItemTags(itemId, tagIds) } }
    }

    fun updateTagsForItems(itemIds: List<String>, tagIds: List<String>) {
        applyToItems(itemIds) { updateItemTags(it, tagIds) }
    }

    /** Toggles one tag using the cached tree, so Swift only passes plain ids. */
    fun setTagEnabled(itemId: String, tagId: String, enabled: Boolean) {
        scope.launch {
            val current = latestTrees.values
                .firstNotNullOfOrNull { it.itemById[itemId] }
                ?.tags.orEmpty().map { it.id }.toMutableSet()
            if (enabled) current.add(tagId) else current.remove(tagId)
            runCatching { updateItemTags(itemId, current.toList()) }
        }
    }

    fun setTagEnabledForItems(itemIds: List<String>, tagId: String, enabled: Boolean) {
        scope.launch {
            structureMutex.withLock {
                for (itemId in itemIds) {
                    val current = latestTrees.values
                        .firstNotNullOfOrNull { it.itemById[itemId] }
                        ?.tags.orEmpty().map { it.id }.toMutableSet()
                    if (enabled) current.add(tagId) else current.remove(tagId)
                    runCatching { updateItemTags(itemId, current.toList()) }
                }
            }
        }
    }

    fun updateMetricSettings(itemId: String, actualMinutes: Int, policy: MetricRollupPolicy, showTracked: Boolean) {
        scope.launch { runCatching { updateItemMetricSettings(itemId, actualMinutes, policy, showTracked) } }
    }

    /** Adds tracked timer minutes to [itemId]'s existing actualMinutes atomically. */
    fun addNestedItemActualMinutes(itemId: String, deltaMinutes: Int) {
        if (deltaMinutes <= 0) return
        scope.launch { runCatching { updateItemMetricSettings.addActualMinutes(itemId, deltaMinutes) } }
    }

    fun updateMetricSettingsByName(itemId: String, actualMinutes: Int, policyName: String, showTracked: Boolean) {
        scope.launch {
            runCatching {
                updateItemMetricSettings(
                    itemId,
                    actualMinutes,
                    MetricRollupPolicy.valueOf(policyName),
                    showTracked
                )
            }
        }
    }

    /** Pass -1 progress to hide the progress UI. */
    fun updateProgressValue(itemId: String, progress: Int) {
        scope.launch {
            runCatching { updateItemProgress(itemId, progress.takeIf { it >= 0 }) }
        }
    }

    fun replaceMetrics(itemId: String, metrics: List<MetricItem>) {
        scope.launch { runCatching { replaceManualMetrics(itemId, metrics) } }
    }

    /**
     * JSON-based metric replace so Swift builds payloads with
     * JSONSerialization instead of Kotlin enum constructors.
     * Shape matches MetricItem: [{"name":"","value":"","targetValue":null,
     * "unit":"None","customUnit":null,"sortOrder":0,"enabled":true,
     * "isCompleted":false}]. Empty drafts are dropped (blank values, or
     * date-based units without a due date).
     */
    fun replaceMetricsJson(itemId: String, json: String) {
        scope.launch {
            runCatching {
                val decoded = Json.decodeFromString<List<MetricItem>>(json)
                replaceManualMetrics(itemId, decoded.filter { it.isValidForSave() })
            }
        }
    }

    // --- Checkbox & structure ---

    fun toggleCheckboxEnabled(itemId: String, enabled: Boolean) {
        scope.launch { runCatching { setCheckboxEnabled(itemId, enabled) } }
    }

    fun toggleCheckboxEnabledForItems(itemIds: List<String>, enabled: Boolean) {
        applyToItems(itemIds) { setCheckboxEnabled(it, enabled) }
    }

    /** Enables checkboxes on every direct child that does not already have one. */
    fun enableCheckboxForChildren(itemId: String) {
        scope.launch {
            val ids = latestTrees.values
                .firstNotNullOfOrNull { it.nodeById[itemId] }
                ?.children
                .orEmpty()
                .map { it.item }
                .filter { !it.checkboxEnabled }
                .map { it.id }
            ids.forEach { runCatching { setCheckboxEnabled(it, true) } }
        }
    }

    fun enableCheckboxForChildrenForItems(itemIds: List<String>) {
        scope.launch {
            val ids = itemIds.flatMap { id ->
                latestTrees.values
                    .firstNotNullOfOrNull { it.nodeById[id] }
                    ?.children.orEmpty()
                    .map { it.item }
                    .filter { !it.checkboxEnabled }
                    .map { it.id }
            }.distinct()
            for (id in ids) {
                runCatching { setCheckboxEnabled(id, true) }
            }
        }
    }

    fun setChecked(itemIds: List<String>, checked: Boolean) {
        scope.launch { runCatching { setItemsChecked(itemIds, checked) } }
    }

    fun toggleChecked(itemId: String, checked: Boolean) {
        scope.launch { runCatching { setItemsChecked(listOf(itemId), checked) } }
    }

    fun toggleCollapsed(itemId: String) {
        scope.launch { runCatching { toggleCollapsedUseCase(itemId) } }
    }

    /**
     * Expand/collapse-all for Swift. [scopeIds] are scope roots resolved in
     * Swift (selection, else zoom focus); empty means the whole document.
     */
    fun expandSubtrees(documentId: String, scopeIds: List<String>) {
        scope.launch {
            val items = latestTrees[documentId]?.flatItems.orEmpty()
            runCatching { setItemsCollapsed(items, scopeIds, false) }
        }
    }

    fun collapseSubtrees(documentId: String, scopeIds: List<String>) {
        scope.launch {
            val items = latestTrees[documentId]?.flatItems.orEmpty()
            runCatching { setItemsCollapsed(items, scopeIds, true) }
        }
    }

    fun expandSubtreesToLevel(documentId: String, scopeIds: List<String>, level: Int) {
        scope.launch {
            val items = latestTrees[documentId]?.flatItems.orEmpty()
            runCatching { setItemsCollapsed.expandToLevel(items, scopeIds, level) }
        }
    }

    fun collapseSubtreesToLevel(documentId: String, scopeIds: List<String>, level: Int) {
        scope.launch {
            val items = latestTrees[documentId]?.flatItems.orEmpty()
            runCatching { setItemsCollapsed.collapseToLevel(items, scopeIds, level) }
        }
    }

    /**
     * Expands only the collapsed ancestors of [itemId] so a hidden search
     * match can be revealed without expanding the whole branch.
     */
    fun expandAncestors(documentId: String, itemId: String) {
        val tree = latestTrees[documentId] ?: return
        val collapsed = ArrayList<String>()
        var cursor = tree.itemById[itemId]?.parentId
        while (!cursor.isNullOrEmpty()) {
            if (tree.nodeById[cursor]?.item?.collapsed == true) collapsed += cursor
            cursor = tree.itemById[cursor]?.parentId
        }
        if (collapsed.isEmpty()) return
        scope.launch { runCatching { setItemsCollapsed.setIds(collapsed, false) } }
    }

    fun indent(documentId: String, itemId: String) {
        applyMove(documentId) { items -> moveItems.indent(items, itemId) }
    }

    fun outdent(documentId: String, itemId: String) {
        applyMove(documentId) { items -> moveItems.outdent(items, itemId) }
    }

    fun moveUp(documentId: String, itemId: String) {
        applyMove(documentId) { items -> moveItems.moveUp(items, itemId) }
    }

    fun moveDown(documentId: String, itemId: String) {
        applyMove(documentId) { items -> moveItems.moveDown(items, itemId) }
    }

    /** [targetParentId] blank drops at root. [targetIndex] is gap-based within the target group. */
    fun moveTo(documentId: String, itemId: String, targetParentId: String, targetIndex: Int) {
        applyMove(documentId) { items ->
            moveItems.moveToPosition(items, itemId, targetParentId.takeIf { it.isNotEmpty() }, targetIndex)
        }
    }

    fun indentItems(documentId: String, itemIds: List<String>) {
        applyMove(documentId) { items -> moveItems.indentMany(items, itemIds) }
    }

    fun outdentItems(documentId: String, itemIds: List<String>) {
        applyMove(documentId) { items -> moveItems.outdentMany(items, itemIds) }
    }

    fun moveItemsUp(documentId: String, itemIds: List<String>) {
        applyMove(documentId) { items -> moveItems.moveManyBy(items, itemIds, -1) }
    }

    fun moveItemsDown(documentId: String, itemIds: List<String>) {
        applyMove(documentId) { items -> moveItems.moveManyBy(items, itemIds, 1) }
    }

    fun moveItemsToTop(documentId: String, itemIds: List<String>) {
        applyMove(documentId) { items -> moveItems.moveManyToEdge(items, itemIds, first = true) }
    }

    fun moveItemsToBottom(documentId: String, itemIds: List<String>) {
        applyMove(documentId) { items -> moveItems.moveManyToEdge(items, itemIds, first = false) }
    }

    fun moveItemsTo(documentId: String, itemIds: List<String>, targetParentId: String, targetIndex: Int) {
        applyMove(documentId) { items ->
            moveNestedItemsToPosition(
                items = items,
                selectedIds = itemIds,
                newParentId = targetParentId.takeIf { it.isNotEmpty() },
                newIndex = targetIndex
            )
        }
    }

    /** Moves all [itemIds] under [destinationId], expanding it when collapsed. */
    fun moveItemsUnder(documentId: String, itemIds: List<String>, destinationId: String) {
        val expand = latestTrees[documentId]?.nodeById?.get(destinationId)?.item?.collapsed == true
        applyMove(documentId) { items -> moveItems.moveManyUnder(items, itemIds, destinationId) }
        if (expand) {
            scope.launch { runCatching { toggleCollapsedUseCase(destinationId) } }
        }
    }

    fun duplicateItems(
        documentId: String,
        itemIds: List<String>,
        dateOffsetDays: Int = 0,
        clearDates: Boolean = false,
        onDone: (List<String>) -> Unit
    ) {
        scope.launch {
            val items = latestTrees[documentId]?.flatItems.orEmpty()
            val ids = runCatching {
                duplicateItemUseCase.duplicateMany(
                    items = items,
                    itemIds = itemIds,
                    dateOffsetDays = dateOffsetDays,
                    clearDates = clearDates,
                    documentId = documentId
                )
            }.getOrDefault(emptyList())
            onDone(ids)
        }
    }

    /** Sorts the children of [parentId]; [orderName] is a [NestedSortOrder] name. */
    fun sortChildren(documentId: String, parentId: String, orderName: String) {
        val order = runCatching { NestedSortOrder.valueOf(orderName) }.getOrNull() ?: return
        applyMove(documentId) { items -> moveItems.sortChildren(items, parentId, order) }
    }

    fun moveDestinationGroups(documentId: String, itemId: String): MoveDestinations {
        val items = latestTrees[documentId]?.flatItems.orEmpty()
        return moveDestinations(items, itemId)
    }

    /** Moves [itemId] under [destinationId], expanding it when collapsed. */
    fun moveUnder(documentId: String, itemId: String, destinationId: String) {
        val expand = latestTrees[documentId]?.nodeById?.get(destinationId)?.item?.collapsed == true
        applyMove(documentId) { items -> moveItems.moveUnder(items, itemId, destinationId) }
        if (expand) {
            scope.launch { runCatching { toggleCollapsedUseCase(destinationId) } }
        }
    }

    fun deleteItemList(itemIds: List<String>) {
        if (itemIds.isEmpty()) return
        scope.launch {
            structureMutex.withLock { runCatching { deleteItems(itemIds) } }
        }
    }

    fun deleteSingleItem(itemId: String) {
        deleteItemList(listOf(itemId))
    }

    /** Restores soft-deleted rows for structural undo. */
    fun restoreDeletedItems(itemIds: List<String>) {
        if (itemIds.isEmpty()) return
        scope.launch {
            structureMutex.withLock { runCatching { deleteItems.restore(itemIds) } }
        }
    }

    /** Applies precomputed structural moves; serialized with undo/redo. */
    fun applyPrecomputedMoves(documentId: String, moves: List<com.checkit.domain.nested.NestedItemMove>) {
        if (moves.isEmpty()) return
        scope.launch {
            structureMutex.withLock { runCatching { moveItems(moves) } }
        }
    }

    // --- Subtree clipboard ---

    /** True when the shared in-memory clipboard holds a structural subtree. */
    fun canPasteSubtree(): Boolean = subtreeClipboard.clip.value != null

    /**
     * Copies [itemId]'s subtree in [documentId] into the shared clipboard.
     * [onDone] receives the copied row count (0 on failure), on the Main thread.
     */
    fun captureSubtree(documentId: String, itemId: String, onDone: (Int) -> Unit) {
        val tree = latestTrees[documentId]
        val clip = tree?.let { copySubtreeUseCase(it, itemId) }
        onDone(clip?.itemCount ?: 0)
    }

    /** Copies multiple selected subtree roots into the shared clipboard. */
    fun captureSubtrees(documentId: String, itemIds: List<String>, onDone: (Int) -> Unit) {
        val tree = latestTrees[documentId]
        val clip = tree?.let { captureNestedSubtrees(it, itemIds) }
        if (clip != null) subtreeClipboard.copy(clip)
        onDone(clip?.itemCount ?: 0)
    }

    /**
     * Serializes [itemId]'s full subtree for the macOS-local template store.
     * Returns a blank string when the tree or item is unavailable. Nothing is
     * written to the database or sync here; Swift owns the template file.
     */
    fun captureSubtreeSnapshot(documentId: String, itemId: String): String {
        val node = latestTrees[documentId]?.nodeById?.get(itemId) ?: return ""
        return runCatching {
            NestedSubtreeSnapshot(root = node.toExportData()).toJson()
        }.getOrDefault("")
    }

    /**
     * Inserts a locally-stored template snapshot as the last child of
     * [parentId], or at the document root when blank. The snapshot's earliest
     * date is shifted to [targetDateEpochDays] and execution state is reset.
     * [onDone] receives the new root id, or blank on failure.
     */
    fun insertTemplate(
        snapshotJson: String,
        documentId: String,
        parentId: String,
        targetDateEpochDays: Int,
        onDone: (String) -> Unit
    ) {
        val parent = parentId.takeIf { it.isNotEmpty() }
        scope.launch {
            val snapshot = runCatching { NestedSubtreeSnapshot.fromJson(snapshotJson) }.getOrNull()
            if (snapshot == null) {
                onDone("")
                return@launch
            }
            val tagsByName = latestTags.associateBy { it.name.trim().lowercase() }
            val rootNode = runCatching { snapshot.root.toNestedItemNode(tagsByName) }.getOrNull()
            if (rootNode == null) {
                onDone("")
                return@launch
            }
            val tree = latestTrees[documentId]
            val clip = NestedSubtreeClip(
                roots = listOf(rootNode),
                sourceDocumentId = ""
            )
            val items = runCatching {
                insertNestedSubtreeUseCase(
                    clip = clip,
                    documentId = documentId,
                    parentId = parent,
                    currentItems = tree?.flatItems.orEmpty(),
                    targetDateEpochDay = targetDateEpochDays
                )
            }.getOrDefault(emptyList())
            val newId = items.firstOrNull()?.id.orEmpty()
            if (newId.isNotEmpty() && parent != null &&
                tree?.nodeById?.get(parent)?.item?.collapsed == true
            ) {
                runCatching { toggleCollapsedUseCase(parent) }
            }
            onDone(newId)
        }
    }

    /**
     * Cuts [itemId]'s subtree in [documentId] into the shared clipboard by
     * deleting the source rows. A later paste in any document completes the
     * move. [onDone] receives the cut row count (0 on failure), on the Main
     * thread.
     */
    fun cutSubtree(documentId: String, itemId: String, onDone: (Int) -> Unit) {
        val tree = latestTrees[documentId]
        if (tree == null) {
            onDone(0)
            return
        }
        scope.launch {
            val clip = runCatching { cutSubtreeUseCase(tree, itemId) }.getOrNull()
            onDone(clip?.itemCount ?: 0)
        }
    }

    /** Cuts multiple selected subtree roots into the shared clipboard. */
    fun cutSubtrees(documentId: String, itemIds: List<String>, onDone: (Int) -> Unit) {
        val tree = latestTrees[documentId]
        if (tree == null) {
            onDone(0)
            return
        }
        scope.launch {
            val clip = captureNestedSubtrees(tree, itemIds)
            if (clip == null) {
                onDone(0)
                return@launch
            }
            val ids = normalizeNestedSelectionIds(tree.flatItems, itemIds)
            val deleted = runCatching { deleteItems(ids) }.isSuccess
            if (!deleted) {
                onDone(0)
                return@launch
            }
            subtreeClipboard.copy(clip)
            onDone(clip.itemCount)
        }
    }

    /**
     * Pastes the clipboard's subtree as the last child of [parentId], or at
     * the document root when [parentId] is blank. Expands a collapsed target
     * so the paste is visible. [onDone] receives the inserted row count.
     */
    fun pasteSubtree(
        documentId: String,
        parentId: String,
        dateOffsetDays: Int,
        onDone: (Int, List<String>) -> Unit
    ) {
        scope.launch {
            val tree = latestTrees[documentId]
            val parent = parentId.takeIf { it.isNotEmpty() }
            val inserted = runCatching {
                pasteSubtreeUseCase.insert(documentId, parent, tree?.flatItems.orEmpty(), dateOffsetDays)
            }.getOrDefault(emptyList())
            if (inserted.isNotEmpty() && parent != null && tree?.nodeById?.get(parent)?.item?.collapsed == true) {
                runCatching { toggleCollapsedUseCase(parent) }
            }
            onDone(inserted.size, inserted.filter { it.parentId == parent }.map { it.id })
        }
    }

    /**
     * Parses Markdown from a `.md` import and inserts it as the last children
     * of [parentId] (document root when blank) in one transaction.
     * [onDone] receives (inserted row count, inserted root item ids).
     */
    fun importMarkdown(
        documentId: String,
        parentId: String,
        text: String,
        onDone: (Int, List<String>) -> Unit
    ) {
        val rows = parseNestedMarkdownOutline(text)
        val parent = parentId.takeIf { it.isNotEmpty() }
        if (rows.isEmpty()) {
            onDone(0, emptyList())
            return
        }
        scope.launch {
            val inserted = runCatching {
                insertOutline.insert(
                    documentId = documentId,
                    parentId = parent,
                    rows = rows,
                    currentItems = latestTrees[documentId]?.flatItems.orEmpty()
                )
            }.getOrDefault(emptyList())
            if (inserted.isNotEmpty() && parent != null &&
                latestTrees[documentId]?.nodeById?.get(parent)?.item?.collapsed == true
            ) {
                runCatching { toggleCollapsedUseCase(parent) }
            }
            onDone(inserted.size, inserted.filter { it.parentId == parent }.map { it.id })
        }
    }

    // --- Style clipboard (copy/paste/remove visual formatting) ---

    /** True when the shared in-memory clipboard holds a copied style. */
    fun canPasteStyle(): Boolean = styleClipboard.style.value != null

    /**
     * Snapshots [itemId]'s visual style (text style/colors, border, callout,
     * guide dot/color/style) into the shared clipboard. Content and numbering
     * are not included, matching [NestedItemStyle]. Returns false when the
     * item is unknown.
     */
    fun captureItemStyle(itemId: String): Boolean {
        val item = latestTrees.values.asSequence()
            .mapNotNull { it.itemById[itemId] }
            .firstOrNull()
            ?: return false
        copyStyle(item)
        return true
    }

    /** Overwrites [itemId]'s visual style with the clipboard's style. */
    fun pasteItemStyle(itemId: String) {
        val style = styleClipboard.style.value ?: return
        scope.launch { runCatching { applyStyle(itemId, style) } }
    }

    /** Clears every visual override on [itemId]. */
    fun removeItemStyle(itemId: String) {
        scope.launch { runCatching { applyStyle(itemId, NestedItemStyle.Default) } }
    }

    fun pasteItemStyleForItems(itemIds: List<String>) {
        val style = styleClipboard.style.value ?: return
        applyToItems(itemIds) { applyStyle(it, style) }
    }

    fun removeItemStyleForItems(itemIds: List<String>) {
        applyToItems(itemIds) { applyStyle(it, NestedItemStyle.Default) }
    }

    // --- One-tap BuJo presets ---

    /** Applies a preset name (e.g. "Title", "BoxedNote", "Reset") atomically. */
    fun applyPreset(itemId: String, presetName: String) {
        val preset = NestedRowPreset.fromName(presetName) ?: return
        val item = cachedItem(itemId) ?: return
        val style = preset.applyTo(item).toNestedItemStyle()
        scope.launch { runCatching { applyStyle(itemId, style) } }
    }

    fun applyPresetForItems(itemIds: List<String>, presetName: String) {
        val preset = NestedRowPreset.fromName(presetName) ?: return
        if (itemIds.isEmpty()) return
        scope.launch {
            structureMutex.withLock {
                for (itemId in itemIds) {
                    val item = cachedItem(itemId) ?: continue
                    runCatching { applyStyle(itemId, preset.applyTo(item).toNestedItemStyle()) }
                }
            }
        }
    }

    private fun applyMove(documentId: String, planner: (List<NestedListItem>) -> List<com.checkit.domain.nested.NestedItemMove>) {
        val items = latestTrees[documentId]?.flatItems ?: return
        val moves = planner(items)
        if (moves.isEmpty()) return
        scope.launch {
            moveMutex.withLock { moveItems(moves) }
        }
    }

    // --- Read helpers for Swift (avoid Map<String, ...> interop friction) ---

    fun summaryFor(tree: NestedDocumentTree, itemId: String): NestedMetricSummary =
        tree.metricSummaryById[itemId] ?: NestedMetricSummary()

    /**
     * Batched presentation data for the outline rows with [itemIds], in the
     * same order. One bridge call replaces per-row summary, visuals, and
     * numbering calls while Swift flattens the visible tree.
     */
    fun rowDataFor(tree: NestedDocumentTree, itemIds: List<String>): List<NestedAppleRowData> =
        nestedRowDataFor(tree, itemIds)

    fun findItem(tree: NestedDocumentTree, itemId: String): NestedListItem? =
        tree.itemById[itemId]

    fun findNode(tree: NestedDocumentTree, itemId: String): NestedItemNode? =
        tree.nodeById[itemId]

    fun exportTreeToMarkdown(tree: NestedDocumentTree, includeTitle: Boolean = false): String =
        tree.toMarkdown(NestedMarkdownExportOptions(includeDocumentTitle = includeTitle))

    fun exportNodeToMarkdown(node: NestedItemNode, includeNotes: Boolean = true): String =
        node.toMarkdown(NestedMarkdownExportOptions(includeNotes = includeNotes))

    fun exportDocumentToMarkdown(documentId: String, includeTitle: Boolean = false): String {
        val tree = latestTrees[documentId] ?: return ""
        return tree.toMarkdown(NestedMarkdownExportOptions(includeDocumentTitle = includeTitle))
    }

    fun exportDocumentToJson(documentId: String, onComplete: (String?, String?) -> Unit) {
        scope.launch(Dispatchers.Default) {
            val result = runCatching { exportDocumentJsonUseCase(documentId) }
            withContext(Dispatchers.Main) {
                result.onSuccess { json ->
                    onComplete(json, null)
                }.onFailure { err ->
                    onComplete(null, err.message ?: "Export failed")
                }
            }
        }
    }

    fun importDocumentFromJson(json: String, onComplete: (String?, String?) -> Unit) {
        scope.launch(Dispatchers.Default) {
            val result = runCatching { importDocumentJsonUseCase(json) }
            withContext(Dispatchers.Main) {
                result.onSuccess { docId ->
                    onComplete(docId, null)
                }.onFailure { err ->
                    onComplete(null, err.message ?: "Import failed")
                }
            }
        }
    }

    fun close() {
        scope.cancel()
    }
}

/**
 * Precomputed outline-row presentation data bundled for Swift.
 */
class NestedAppleRowData internal constructor(
    val summary: NestedMetricSummary,
    val summaryRenderKey: String,
    val visuals: EffectiveRowVisuals,
    val numberText: String?,
    /** Stable highlighter paint seed, resolved here to avoid per-row bridge calls. */
    val highlighterSeed: Int
)

internal fun nestedRowDataFor(
    tree: NestedDocumentTree,
    itemIds: List<String>
): List<NestedAppleRowData> {
    if (itemIds.isEmpty()) return emptyList()
    val summaries = tree.metricSummaryById
    return itemIds.map { itemId ->
        val node = tree.nodeById.getValue(itemId)
        val item = node.item
        val summary = summaries[itemId] ?: NestedMetricSummary()
        val numberingStyle = item.parentId
            ?.let { tree.nodeById[it]?.item?.numberingStyle }
            ?: tree.document.numberingStyle
        val numberText = if (
            item.block == NestedBlockKind.Outline &&
            (item.guideDot == null || GuideDot.isNoDot(item.guideDot)) &&
            numberingStyle != NestedNumberingStyle.None
        ) {
            formatNestedNumber(
                style = numberingStyle,
                ordinal = node.ordinal,
                ancestorOrdinals = if (numberingStyle == NestedNumberingStyle.Legal) {
                    tree.ancestorOrdinals(itemId)
                } else {
                    emptyList()
                }
            )
        } else {
            null
        }
        NestedAppleRowData(
            summary = summary,
            summaryRenderKey = "${summary.doneTaskCount}|${summary.totalTaskCount}|${summary.trackedMinutes}",
            visuals = item.resolveVisuals(),
            numberText = numberText,
            highlighterSeed = NestedHighlighterGeometry.seedFor(itemId)
        )
    }
}

/**
 * Closed date window in epoch days, exposed to Swift so the UI never has to
 * reimplement Kotlin's calendar-period arithmetic.
 */
class NestedAppleDateWindow internal constructor(
    val startEpochDays: Int,
    val endEpochDays: Int
)

/**
 * Epoch-day pair produced by the shared range-ordering helpers. Swift reads
 * [Int.MIN_VALUE] from either side as "unset", matching
 * `updateDateRangeDays`.
 */
class NestedAppleDateRange internal constructor(
    val startEpochDays: Int,
    val endEpochDays: Int
)

object NestedAppleBridge {
    private var koinApp: KoinApplication? = null

    fun ensureKoin() {
        QuickNoteAppleBridge.ensureKoin()
        if (KoinPlatform.getKoinOrNull() == null) {
            koinApp = runCatching { initKoin() }.getOrNull()
        }
    }

    fun helper(): NestedAppleHelper =
        koinApp?.koin?.get() ?: KoinPlatform.getKoin().get()

    /**
     * Swift-friendly outline projection for the macOS Working/search UI:
     * title query, the Working filter and an optional closed date window, with
     * the same ancestor-context keep semantics as the Compose editor. The
     * shared filter matches item titles only (notes are excluded).
     *
     * Pass [Int.MIN_VALUE] for both window bounds to filter by text only. The
     * bounds are epoch days (`LocalDate.toEpochDays()`); a start-only or
     * end-only node participates through the shared open-ended matching rules.
     * [overdueBeforeEpochDays] carries the [NestedRollingPreset.Overdue]
     * predicate, which has no closed window of its own. [todayEpochDays] lets
     * the Working filter drop overdue items; pass [Int.MIN_VALUE] to skip that
     * check. [todayFocusIds] keep marked subtrees visible in Working mode,
     * [minPriorityName] applies an inclusive priority floor, and
     * [todayFocusOnly] restricts the outline to the marked focus subtrees.
     */
    fun filterOutlineProjection(
        roots: List<NestedItemNode>,
        query: String = "",
        workingOnly: Boolean = false,
        windowStartEpochDays: Int = Int.MIN_VALUE,
        windowEndEpochDays: Int = Int.MIN_VALUE,
        overdueBeforeEpochDays: Int = Int.MIN_VALUE,
        todayEpochDays: Int = Int.MIN_VALUE,
        todayFocusIds: List<String> = emptyList(),
        minPriorityName: String? = null,
        todayFocusOnly: Boolean = false
    ): NestedOutlineProjection {
        val hasWindow =
            windowStartEpochDays != Int.MIN_VALUE && windowEndEpochDays != Int.MIN_VALUE
        return filterNestedTreeWithContext(
            roots = roots,
            start = if (hasWindow) LocalDate.fromEpochDays(windowStartEpochDays) else null,
            end = if (hasWindow) LocalDate.fromEpochDays(windowEndEpochDays) else null,
            query = query,
            workingOnly = workingOnly,
            overdueBefore = overdueBeforeEpochDays
                .takeIf { it != Int.MIN_VALUE }
                ?.let(LocalDate::fromEpochDays),
            today = todayEpochDays
                .takeIf { it != Int.MIN_VALUE }
                ?.let(LocalDate::fromEpochDays),
            minPriority = minPriorityName
                ?.let { runCatching { TaskPriority.valueOf(it) }.getOrNull() },
            todayFocusIds = todayFocusIds.toSet(),
            todayFocusOnly = todayFocusOnly
        )
    }

    /**
     * macOS menu-bar focus projection: high-priority subtrees, Today Focus
     * marks, or both, flattened for the popover. Keeping it here means Swift
     * never reimplements the promotion/limit/dedupe rules.
     */
    fun nestedFocusRows(
        roots: List<NestedItemNode>,
        maxDepth: Int,
        todayFocusIds: List<String>,
        sourceKeys: List<String>
    ): List<FocusRow> = buildNestedFocusRows(
        roots = roots,
        maxDepth = maxDepth,
        sources = NestedFocusSource.setFromKeys(sourceKeys),
        todayFocusIds = todayFocusIds.toSet()
    )

    /**
     * Resolves a [NestedDatePreset] name for Swift using the device-local
     * [todayEpochDays]. Keeping the period math in Kotlin means macOS and
     * Android always agree on week starts and month boundaries.
     */
    fun datePresetWindow(presetName: String, todayEpochDays: Int): NestedAppleDateWindow? {
        val preset = NestedDatePreset.entries.firstOrNull { it.name == presetName } ?: return null
        val window = preset.window(LocalDate.fromEpochDays(todayEpochDays))
        return window.toAppleWindow()
    }

    /**
     * Resolves a [NestedRollingPreset] name ("Last7Days", "Next7Days", …) for
     * Swift. Rolling windows are local attention views, not calendar periods.
     */
    fun rollingWindow(presetName: String, todayEpochDays: Int): NestedAppleDateWindow? {
        val preset = NestedRollingPreset.entries.firstOrNull { it.name == presetName } ?: return null
        return preset.window(LocalDate.fromEpochDays(todayEpochDays))?.toAppleWindow()
    }

    /**
     * Orders a newly picked start against the current end for the macOS range
     * picker through `com.checkit.ui.orderedRangeForStart`, using the same
     * rule as the Compose picker: a start after the end clears the end, while
     * equal days stay valid because the end is inclusive. Pass
     * [Int.MIN_VALUE] for an unset side.
     */
    fun orderedRangeForStart(startEpochDays: Int, endEpochDays: Int): NestedAppleDateRange =
        com.checkit.ui.orderedRangeForStart(
            startEpochDays.toLocalDateOrNull(),
            endEpochDays.toLocalDateOrNull()
        ).toAppleDateRange()

    /**
     * Mirror of `orderedRangeForStart` for a newly picked end: an end before
     * the start clears the start, so the latest pick always survives.
     */
    fun orderedRangeForEnd(startEpochDays: Int, endEpochDays: Int): NestedAppleDateRange =
        com.checkit.ui.orderedRangeForEnd(
            startEpochDays.toLocalDateOrNull(),
            endEpochDays.toLocalDateOrNull()
        ).toAppleDateRange()

    private fun Int.toLocalDateOrNull(): LocalDate? =
        takeIf { it != Int.MIN_VALUE }?.let(LocalDate::fromEpochDays)

    private fun Pair<LocalDate?, LocalDate?>.toAppleDateRange() = NestedAppleDateRange(
        startEpochDays = first?.toEpochDays()?.toInt() ?: Int.MIN_VALUE,
        endEpochDays = second?.toEpochDays()?.toInt() ?: Int.MIN_VALUE
    )

    private fun NestedDateWindow.toAppleWindow() = NestedAppleDateWindow(
        startEpochDays = start.toEpochDays().toInt(),
        endEpochDays = endInclusive.toEpochDays().toInt()
    )

    fun syncBridge(): com.checkit.data.NestedSyncBridge =
        koinApp?.koin?.get() ?: KoinPlatform.getKoin().get()

    fun tagSyncBridge(): com.checkit.data.TagSyncBridge =
        koinApp?.koin?.get() ?: KoinPlatform.getKoin().get()
}
