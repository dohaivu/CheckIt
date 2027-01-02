package com.checkit.ui.nested

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.checkit.data.NestedSyncManager
import com.checkit.data.NestedSyncState
import com.checkit.auth.GoogleAccountManager
import com.checkit.data.SettingsRepository
import com.checkit.domain.MetricItem
import com.checkit.domain.nested.MetricRollupPolicy
import com.checkit.domain.nested.NestedBlockKind
import com.checkit.domain.nested.NestedColorToken
import com.checkit.domain.nested.NestedBorderShape
import com.checkit.domain.nested.NestedBorderStyle
import com.checkit.domain.nested.NestedBorderWidth
import com.checkit.domain.nested.NestedCalloutStyle
import com.checkit.domain.nested.NestedCalloutLayout
import com.checkit.domain.nested.NestedDocument
import com.checkit.domain.nested.NestedDocumentTree
import com.checkit.domain.nested.NestedGuideStyle
import com.checkit.domain.nested.NestedItemNode
import com.checkit.domain.nested.NestedListItem
import com.checkit.domain.nested.NestedRowPreset
import com.checkit.domain.nested.NestedSortOrder
import com.checkit.domain.nested.applyTo
import com.checkit.domain.nested.toNestedItemStyle
import com.checkit.domain.nested.MoveDestinations
import com.checkit.domain.nested.moveDestinations
import com.checkit.domain.nested.computeNestedInsertPosition

import com.checkit.domain.nested.NestedFontFamily
import com.checkit.domain.nested.NestedTextSize
import com.checkit.domain.nested.NestedTextStyle
import com.checkit.domain.TagItem
import com.checkit.domain.TaskPriority
import com.checkit.domain.usecase.AddNestedDocumentUseCase
import com.checkit.domain.usecase.AddNestedItemUseCase
import com.checkit.domain.usecase.ApplyNestedItemStyleUseCase
import com.checkit.domain.usecase.CopyNestedSubtreeUseCase
import com.checkit.domain.usecase.CutNestedSubtreeUseCase
import com.checkit.domain.usecase.DuplicateNestedItemUseCase
import com.checkit.domain.usecase.DeleteNestedDocumentUseCase
import com.checkit.domain.usecase.DeleteNestedItemsUseCase
import com.checkit.domain.usecase.MoveNestedItemsUseCase
import com.checkit.domain.usecase.NestedSubtreeClipboard
import com.checkit.domain.usecase.ObserveNestedDocumentTreeUseCase
import com.checkit.domain.usecase.ObserveNestedDocumentsUseCase
import com.checkit.domain.usecase.ObserveNestedTagsUseCase
import com.checkit.domain.usecase.PasteNestedSubtreeUseCase
import com.checkit.domain.usecase.RenameNestedDocumentUseCase
import com.checkit.domain.usecase.ReplaceNestedManualMetricsUseCase
import com.checkit.domain.usecase.SetNestedItemCheckboxEnabledUseCase
import com.checkit.domain.usecase.SetNestedItemsCheckedUseCase
import com.checkit.domain.usecase.SetNestedItemsCollapsedUseCase
import com.checkit.domain.usecase.ToggleNestedItemCollapsedUseCase
import com.checkit.domain.usecase.resolveCollapseScopeRoots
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
import com.checkit.ui.UiEvent
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.TransitionHandler
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import com.checkit.domain.reflect.FocusPeriod
import com.checkit.domain.nested.NestedDateFilter
import com.checkit.domain.nested.NestedDatePreset
import com.checkit.domain.nested.NestedRollingPreset
import com.checkit.domain.reflect.Period
import com.checkit.ui.today

// --- State Hierarchy ---

/** Maximum characters kept for one outline item note; matches the macOS note sheet. */
const val NESTED_NOTE_MAX_LENGTH = 5_000

data class NewItemDraft(
    val anchorId: String? = null,
    val parentId: String? = null,
    val depth: Int = 0,
    val text: String = ""
)

data class SelectionState(
    val isActive: Boolean = false,
    val selectedIds: Set<String> = emptySet()
)

data class NestedFilterState(
    val isVisible: Boolean = false,
    val dateFilter: NestedDateFilter? = null,
    val query: String = "",
    val hideChecked: Boolean = false,
    val selectedTagIds: Set<String> = emptySet(),
    val displayType: NestedDisplayType = NestedDisplayType.All,
    /** Restrict the outline to Today Focus subtrees (plus ancestor context). */
    val todayFocusOnly: Boolean = false,
    /** Inclusive priority floor; null = any priority. */
    val minPriority: TaskPriority? = null
) {
    val isActive: Boolean
        get() = dateFilter != null ||
            query.isNotBlank() ||
            hideChecked ||
            selectedTagIds.isNotEmpty() ||
            displayType != NestedDisplayType.All ||
            todayFocusOnly ||
            minPriority != null

    /** Navigable focus for the period header; null for rolling windows. */
    val calendarFocus: FocusPeriod? get() = dateFilter?.calendarFocus
}

enum class NestedDisplayType {
    All,
    Working;

    companion object {
        fun fromCode(code: String): NestedDisplayType =
            entries.firstOrNull { it.name == code } ?: All
    }
}

/** Destructive force-sync direction awaiting confirmation. */
enum class NestedForceAction {
    Push,
    Pull,
}

data class NestedForceRequest(
    val action: NestedForceAction,
    val documentId: String,
    val documentTitle: String,
)

enum class NestedTextEditorTarget {
    Note,
    ItemText
}

sealed interface NestedEditorOverlay {
    data object None : NestedEditorOverlay
    data class AddingItem(val draft: NewItemDraft) : NestedEditorOverlay
    data class EditingText(
        val itemId: String,
        val target: NestedTextEditorTarget,
        val initialText: String
    ) : NestedEditorOverlay
    data class ConfirmDelete(val itemIds: List<String>) : NestedEditorOverlay
}

sealed interface NestedEditorState {
    data object Loading : NestedEditorState
    data class Error(val message: String) : NestedEditorState
    data class Active(
        val documentId: String,
        val tree: NestedDocumentTree,
        val zoomPath: List<String> = emptyList(),
        val selection: SelectionState = SelectionState(),
        val overlay: NestedEditorOverlay = NestedEditorOverlay.None,
        val selectedItemId: String? = null,
        val editingTextItemId: String? = null,
        val availableTags: List<TagItem> = emptyList(),
        val filters: NestedFilterState = NestedFilterState(),
        /**
         * Row note-preview lines: 0 shows the note icon only, -1 is unlimited,
         * positive values cap the preview. Persisted like the display type.
         */
        val notePreviewLines: Int = NestedNotePreviewDefault,
        /**
         * Clean mode hides vertical guide lines and guide dots while keeping
         * the indentation/tree shape. Persisted app-wide like the note preview.
         */
        val cleanModeEnabled: Boolean = false,
        /**
         * Local view-only notebook page backdrop for the list viewport.
         * Persisted app-wide in local storage and never synced.
         */
        val paperBackground: NestedPaperBackground = NestedPaperBackground.Plain,
        /**
         * Transient view mode: dim everything outside the selection branch.
         * Reset per document; never persisted or written to data.
         */
        val focusSelectionEnabled: Boolean = false,
        /**
         * Today Focus item ids, shared by all documents. Empty = inactive.
         * Persisted with the day they were set for and cleared on a new day.
         */
        val todayFocusIds: Set<String> = emptySet(),
        /** True while the shared subtree clipboard holds a clip. */
        val canPasteSubtree: Boolean = false
    ) : NestedEditorState {
        val focusedItem: NestedItemNode? get() = tree.nodeById[zoomPath.lastOrNull()]
        val selectedItem: NestedItemNode? get() = tree.nodeById[selectedItemId]
    }
}

data class NestedUiState(
    val documents: List<NestedDocument> = emptyList(),
    val isListLoading: Boolean = true,
    val documentDeleting: NestedDocument? = null,
    val showNewDocumentDialog: Boolean = false,
    val renamingDocument: NestedDocument? = null,
    val newDocumentTitle: String = "",
    val editor: NestedEditorState? = null,
    val syncState: NestedSyncState = NestedSyncState(),
    /** Force push/pull awaiting confirmation; both overwrite one side. */
    val forceRequest: NestedForceRequest? = null,
    /** Null while anonymous: sync stays on this device until Google sign-in. */
    val accountEmail: String? = null,
    val isAnonymous: Boolean = true,
    val readingTheme: NestedReadingTheme = NestedReadingTheme.Default
)

class NestedListsViewModel(
    private val observeDocumentsUseCase: ObserveNestedDocumentsUseCase,
    private val observeTagsUseCase: ObserveNestedTagsUseCase,
    private val observeTreeUseCase: ObserveNestedDocumentTreeUseCase,
    private val addDocumentUseCase: AddNestedDocumentUseCase,
    private val renameDocumentUseCase: RenameNestedDocumentUseCase,
    private val deleteDocumentUseCase: DeleteNestedDocumentUseCase,
    private val addItemUseCase: AddNestedItemUseCase,
    private val updateItemTextUseCase: UpdateNestedItemTextUseCase,
    private val updateItemNoteUseCase: UpdateNestedItemNoteUseCase,
    private val updateItemLabelUseCase: UpdateNestedItemLabelUseCase,
    private val updateItemBlockUseCase: UpdateNestedItemBlockUseCase,
    private val applyItemStyleUseCase: ApplyNestedItemStyleUseCase,
    private val updateItemFormattingUseCase: UpdateNestedItemFormattingUseCase,
    private val updateItemBorderUseCase: UpdateNestedItemBorderUseCase,
    private val updateItemCalloutUseCase: UpdateNestedItemCalloutUseCase,
    private val updateItemCalloutLayoutUseCase: UpdateNestedItemCalloutLayoutUseCase,
    private val resetItemCalloutToDefaultsUseCase: ResetNestedItemCalloutToDefaultsUseCase,
    private val updateItemDateRangeUseCase: UpdateNestedItemDateRangeUseCase,
    private val updateItemPriorityUseCase: UpdateNestedItemPriorityUseCase,
    private val updateItemGuideDotUseCase: UpdateNestedItemGuideDotUseCase,
    private val updateItemGuideDotColorUseCase: UpdateNestedItemGuideDotColorUseCase,
    private val updateItemGuideStyleUseCase: UpdateNestedItemGuideStyleUseCase,
    private val updateItemNumberingStyleUseCase: UpdateNestedItemNumberingStyleUseCase,
    private val updateDocumentNumberingStyleUseCase: UpdateNestedDocumentNumberingStyleUseCase,
    private val updateItemTagsUseCase: UpdateNestedItemTagsUseCase,
    private val updateItemMetricSettingsUseCase: UpdateNestedItemMetricSettingsUseCase,
    private val updateItemProgressUseCase: UpdateNestedItemProgressUseCase,
    private val replaceNestedManualMetricsUseCase: ReplaceNestedManualMetricsUseCase,
    private val setCheckboxEnabledUseCase: SetNestedItemCheckboxEnabledUseCase,
    private val setItemsCheckedUseCase: SetNestedItemsCheckedUseCase,
    private val toggleCollapsedUseCase: ToggleNestedItemCollapsedUseCase,
    private val setItemsCollapsedUseCase: SetNestedItemsCollapsedUseCase,
    private val moveItemsUseCase: MoveNestedItemsUseCase,
    private val deleteItemsUseCase: DeleteNestedItemsUseCase,
    private val copySubtreeUseCase: CopyNestedSubtreeUseCase,
    private val cutSubtreeUseCase: CutNestedSubtreeUseCase,
    private val pasteSubtreeUseCase: PasteNestedSubtreeUseCase,
    private val duplicateItemUseCase: DuplicateNestedItemUseCase,
    private val subtreeClipboard: NestedSubtreeClipboard,
    private val settingsRepository: SettingsRepository,
    private val syncManager: NestedSyncManager,
    private val accountManager: GoogleAccountManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(NestedUiState())
    val uiState: StateFlow<NestedUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()
    
    private var editorObservationJob: Job? = null
    private val moveMutex = Mutex()
    private var latestTags: List<TagItem> = emptyList()
    private var latestNestedDisplayType: NestedDisplayType = NestedDisplayType.All
    private var latestNotePreviewLines: Int = NestedNotePreviewDefault
    private var latestNestedCleanMode: Boolean = false
    private var latestNestedPaperBackground: NestedPaperBackground = NestedPaperBackground.Plain
    private var latestTodayFocusIds: Set<String> = emptySet()

    init {
        collectDocuments()
        viewModelScope.launch {
            syncManager.syncState.collect { syncState ->
                _uiState.update { it.copy(syncState = syncState) }
            }
        }
        viewModelScope.launch {
            accountManager.accountState.collect { account ->
                _uiState.update {
                    it.copy(accountEmail = account.email, isAnonymous = account.isAnonymous)
                }
            }
        }
        viewModelScope.launch {
            observeTagsUseCase().collect { tags ->
                latestTags = tags
                _uiState.update { current ->
                    if (current.editor is NestedEditorState.Active) {
                        current.copy(editor = current.editor.copy(availableTags = tags))
                    } else current
                }
            }
        }
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                val displayType = NestedDisplayType.fromCode(settings.nestedDisplayTypeCode)
                latestNestedDisplayType = displayType
                val noteLines = settings.nestedNotePreviewLines.coerceIn(-1, 50)
                latestNotePreviewLines = noteLines
                val cleanMode = settings.nestedCleanMode
                latestNestedCleanMode = cleanMode
                val paperBackground = NestedPaperBackground.fromCode(settings.nestedPaperBackgroundCode)
                latestNestedPaperBackground = paperBackground
                val readingTheme = NestedReadingTheme.fromCode(settings.nestedReadingThemeCode)
                _uiState.update { it.copy(readingTheme = readingTheme) }
                val todayEpochDay = today().toEpochDays().toInt()
                val focusIds = if (settings.nestedTodayFocusEpochDay == todayEpochDay) {
                    settings.nestedTodayFocusIds.toSet()
                } else {
                    emptySet()
                }
                latestTodayFocusIds = focusIds
                updateActiveEditor { active ->
                    val withDisplay = if (active.filters.displayType == displayType) active
                    else active.copy(filters = active.filters.copy(displayType = displayType))
                    val withNoteLines = if (withDisplay.notePreviewLines == noteLines) withDisplay
                    else withDisplay.copy(notePreviewLines = noteLines)
                    val withCleanMode = if (withNoteLines.cleanModeEnabled == cleanMode) withNoteLines
                    else withNoteLines.copy(cleanModeEnabled = cleanMode)
                    val withPaperBg = if (withCleanMode.paperBackground == paperBackground) withCleanMode
                    else withCleanMode.copy(paperBackground = paperBackground)
                    if (withPaperBg.todayFocusIds == focusIds) withPaperBg
                    else withPaperBg.copy(todayFocusIds = focusIds)
                }
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(millisUntilNextLocalMidnight())
                if (latestTodayFocusIds.isNotEmpty()) clearTodayFocus()
            }
        }
        viewModelScope.launch {
            subtreeClipboard.clip.collect { clip ->
                updateActiveEditor { it.copy(canPasteSubtree = clip != null) }
            }
        }
    }

    private fun collectDocuments() {
        viewModelScope.launch {
            observeDocumentsUseCase()
                .catch { error ->
                    _uiState.update { it.copy(isListLoading = false) }
                    _events.tryEmit(UiEvent.ShowSnackbar(error.message ?: "Unable to load documents"))
                }
                .collect { documents ->
                    _uiState.update { it.copy(documents = documents, isListLoading = false) }
                }
        }
    }

    fun openDocument(documentId: String) {
        val currentEditor = _uiState.value.editor
        if (currentEditor is NestedEditorState.Active && currentEditor.documentId == documentId) return
        
        editorObservationJob?.cancel()
        
        viewModelScope.launch {
            settingsRepository.setLastNestedDocumentId(documentId)
        }

        _uiState.update { it.copy(editor = NestedEditorState.Loading) }
        
        editorObservationJob = viewModelScope.launch {
            observeTreeUseCase(documentId)
                .catch { error ->
                    _uiState.update { it.copy(editor = NestedEditorState.Error(error.message ?: "Failed to load")) }
                    _events.tryEmit(UiEvent.ShowSnackbar(error.message ?: "Unable to load document"))
                }
                .collectLatest { tree ->
                    _uiState.update { current ->
                        val active = (current.editor as? NestedEditorState.Active) ?: NestedEditorState.Active(
                            documentId = documentId,
                            tree = tree,
                            availableTags = latestTags,
                            filters = NestedFilterState(displayType = latestNestedDisplayType),
                            notePreviewLines = latestNotePreviewLines,
                            cleanModeEnabled = latestNestedCleanMode,
                            paperBackground = latestNestedPaperBackground,
                            todayFocusIds = latestTodayFocusIds,
                            canPasteSubtree = subtreeClipboard.clip.value != null
                        )
                        current.copy(editor = active.copy(tree = tree))
                    }
                }
        }
    }

    fun closeDocument() {
        editorObservationJob?.cancel()
        editorObservationJob = null
        _uiState.update { it.copy(editor = null) }
        viewModelScope.launch {
            settingsRepository.setLastNestedDocumentId(null)
        }
    }

    /** Manual Firestore sync of the open document (sync button entry point). */
    fun syncOpenDocument() {
        val documentId = (_uiState.value.editor as? NestedEditorState.Active)?.documentId ?: return
        viewModelScope.launch {
            runCatching { syncManager.syncDocument(documentId) }
                .onFailure { error ->
                    _events.tryEmit(UiEvent.ShowSnackbar(error.message ?: "Sync failed"))
                }
        }
    }

    /** Manual Firestore sync of the document list (drawer entry point). */
    fun syncDocuments() {
        viewModelScope.launch {
            runCatching { syncManager.syncDocuments() }
                .onFailure { error ->
                    _events.tryEmit(UiEvent.ShowSnackbar(error.message ?: "Sync failed"))
                }
        }
    }

    // --- Force sync (destructive, always confirmed) ---

    fun requestForcePush() = requestForce(NestedForceAction.Push)

    fun requestForcePull() = requestForce(NestedForceAction.Pull)

    private fun requestForce(action: NestedForceAction) {
        val active = getActiveEditor() ?: return
        _uiState.update {
            it.copy(
                forceRequest = NestedForceRequest(
                    action = action,
                    documentId = active.documentId,
                    documentTitle = active.tree.document.title,
                )
            )
        }
    }

    fun cancelForceRequest() {
        _uiState.update { it.copy(forceRequest = null) }
    }

    fun confirmForceRequest() {
        val request = _uiState.value.forceRequest ?: return
        _uiState.update { it.copy(forceRequest = null) }
        viewModelScope.launch {
            val ok = runCatching {
                when (request.action) {
                    NestedForceAction.Push -> syncManager.forcePush(request.documentId)
                    NestedForceAction.Pull -> syncManager.forcePull(request.documentId)
                }
            }.getOrElse { error ->
                _events.tryEmit(UiEvent.ShowSnackbar(error.message ?: "Sync failed"))
                return@launch
            }
            val message = if (ok) {
                when (request.action) {
                    NestedForceAction.Push -> "Force push complete"
                    NestedForceAction.Pull -> "Force pull complete"
                }
            } else {
                _uiState.value.syncState.message ?: "Sync failed. Try again."
            }
            _events.tryEmit(UiEvent.ShowSnackbar(message))
        }
    }

    // --- Document Management ---

    fun startNewDocument() {
        _uiState.update { it.copy(showNewDocumentDialog = true, renamingDocument = null, newDocumentTitle = "") }
    }

    fun updateNewDocumentTitle(title: String) {
        _uiState.update { it.copy(newDocumentTitle = title) }
    }

    fun cancelNewDocument() {
        _uiState.update { it.copy(showNewDocumentDialog = false) }
    }

    fun addDocument(title: String) {
        if (title.isBlank()) return
        viewModelScope.launch {
            runCatching { addDocumentUseCase(title) }
                .onSuccess { id ->
                    _uiState.update { it.copy(showNewDocumentDialog = false, newDocumentTitle = "") }
                    openDocument(id)
                }
                .onFailure { error ->
                    _events.tryEmit(UiEvent.ShowSnackbar(error.message ?: "Unable to create document"))
                }
        }
    }

    fun startRenameDocument(document: NestedDocument) {
        _uiState.update {
            it.copy(renamingDocument = document, showNewDocumentDialog = false, newDocumentTitle = document.title)
        }
    }

    fun cancelRenameDocument() {
        _uiState.update { it.copy(renamingDocument = null) }
    }

    fun renameDocument(title: String) {
        val target = _uiState.value.renamingDocument ?: return
        if (title.isBlank()) return
        viewModelScope.launch {
            runCatching { renameDocumentUseCase(target.id, title) }
                .onSuccess {
                    _uiState.update { it.copy(renamingDocument = null, newDocumentTitle = "") }
                }
                .onFailure { error ->
                    _events.tryEmit(UiEvent.ShowSnackbar(error.message ?: "Unable to rename document"))
                }
        }
    }

    fun requestDeleteDocument(document: NestedDocument) {
        _uiState.update { it.copy(documentDeleting = document) }
    }

    fun cancelDeleteDocument() {
        _uiState.update { it.copy(documentDeleting = null) }
    }

    fun confirmDeleteDocument(documentId: String) {
        viewModelScope.launch {
            deleteDocumentUseCase(documentId)
            _uiState.update { 
                val newEditor = if (it.editor is NestedEditorState.Active && it.editor.documentId == documentId) null else it.editor
                it.copy(documentDeleting = null, editor = newEditor)
            }
            _events.tryEmit(UiEvent.ShowSnackbar("Document deleted"))
        }
    }

    // --- Zoom ---

    fun zoomInSelected() {
        updateActiveEditor { current ->
            val id = current.selectedItemId ?: return@updateActiveEditor current
            val node = current.tree.nodeById[id] ?: return@updateActiveEditor current
            if (!node.hasChildren) return@updateActiveEditor current
            
            val chain = ancestorChain(current.tree, id)
            current.copy(zoomPath = chain)
        }
    }

    fun zoomOut() {
        updateActiveEditor { it.copy(zoomPath = it.zoomPath.dropLast(1)) }
    }

    fun zoomToItem(itemId: String) {
        updateActiveEditor { current ->
            val chain = ancestorChain(current.tree, itemId)
            if (chain.isNotEmpty()) current.copy(zoomPath = chain) else current
        }
    }

    fun zoomToRoot() = updateActiveEditor { it.copy(zoomPath = emptyList()) }

    // --- Filtering ---

    fun toggleFilterVisibility() {
        updateActiveEditor { it.copy(filters = it.filters.copy(isVisible = !it.filters.isVisible)) }
    }

    fun updateFilterFocus(focus: FocusPeriod) {
        updateActiveEditor { it.copy(filters = it.filters.copy(dateFilter = NestedDateFilter.Focus(focus))) }
    }

    /** One-tap calendar window; resolves to a [FocusPeriod] for the header. */
    fun applyDatePreset(preset: NestedDatePreset) {
        updateFilterFocus(preset.focus(today()))
    }

    /** One-tap rolling attention window; replaces any calendar focus. */
    fun applyRollingFilter(preset: NestedRollingPreset) {
        updateActiveEditor {
            it.copy(filters = it.filters.copy(dateFilter = NestedDateFilter.Rolling(preset)))
        }
    }

    /** Clears only the date window, leaving query/tags/other filters intact. */
    fun clearDateFilter() {
        updateActiveEditor { it.copy(filters = it.filters.copy(dateFilter = null)) }
    }

    fun updateFilterQuery(query: String) {
        updateActiveEditor { it.copy(filters = it.filters.copy(query = query)) }
    }

    fun toggleHideChecked() {
        updateActiveEditor { it.copy(filters = it.filters.copy(hideChecked = !it.filters.hideChecked)) }
    }

    /** Restricts the outline to Today Focus subtrees. */
    fun toggleTodayFocusFilter() {
        updateActiveEditor {
            it.copy(filters = it.filters.copy(todayFocusOnly = !it.filters.todayFocusOnly))
        }
    }

    /** Sets the inclusive priority floor; null clears it. */
    fun updateMinPriority(priority: TaskPriority?) {
        updateActiveEditor { it.copy(filters = it.filters.copy(minPriority = priority)) }
    }

    fun updateFilterTags(tagId: String) {
        updateActiveEditor { current ->
            val selected = current.filters.selectedTagIds
            val next = if (tagId in selected) selected - tagId else selected + tagId
            current.copy(filters = current.filters.copy(selectedTagIds = next))
        }
    }

    fun resetFilters() {
        updateActiveEditor {
            it.copy(
                filters = it.filters.copy(
                    dateFilter = null,
                    query = "",
                    hideChecked = false,
                    selectedTagIds = emptySet(),
                    displayType = NestedDisplayType.All,
                    todayFocusOnly = false,
                    minPriority = null
                )
            )
        }
    }

    fun updateDisplayType(displayType: NestedDisplayType) {
        var shouldPersist = false
        updateActiveEditor { active ->
            if (active.filters.displayType == displayType) active
            else {
                shouldPersist = true
                active.copy(filters = active.filters.copy(displayType = displayType))
            }
        }
        if (shouldPersist) {
            viewModelScope.launch {
                settingsRepository.setNestedDisplayTypeCode(displayType.name)
            }
        }
    }

    fun updateNotePreviewLines(lines: Int) {
        val clamped = lines.coerceIn(-1, 50)
        var shouldPersist = false
        updateActiveEditor { active ->
            if (active.notePreviewLines == clamped) active
            else {
                shouldPersist = true
                active.copy(notePreviewLines = clamped)
            }
        }
        if (shouldPersist) {
            viewModelScope.launch {
                settingsRepository.setNestedNotePreviewLines(clamped)
            }
        }
    }

    fun updateCleanMode(enabled: Boolean) {
        var shouldPersist = false
        updateActiveEditor { active ->
            if (active.cleanModeEnabled == enabled) active
            else {
                shouldPersist = true
                active.copy(cleanModeEnabled = enabled)
            }
        }
        if (shouldPersist) {
            viewModelScope.launch {
                settingsRepository.setNestedCleanMode(enabled)
            }
        }
    }

    fun updatePaperBackground(background: NestedPaperBackground) {
        var shouldPersist = false
        updateActiveEditor { active ->
            if (active.paperBackground == background) active
            else {
                shouldPersist = true
                active.copy(paperBackground = background)
            }
        }
        if (shouldPersist) {
            viewModelScope.launch {
                settingsRepository.setNestedPaperBackgroundCode(background.code)
            }
        }
    }

    fun updateReadingTheme(theme: NestedReadingTheme) {
        if (_uiState.value.readingTheme == theme) return
        _uiState.update { it.copy(readingTheme = theme) }
        viewModelScope.launch {
            settingsRepository.setNestedReadingThemeCode(theme.code)
        }
    }

    fun nextFilterPeriod() {
        updateActiveEditor { current ->
            val focus = current.filters.calendarFocus ?: return@updateActiveEditor current
            current.copy(
                filters = current.filters.copy(
                    dateFilter = NestedDateFilter.Focus(focus.shift(1))
                )
            )
        }
    }

    fun previousFilterPeriod() {
        updateActiveEditor { current ->
            val focus = current.filters.calendarFocus ?: return@updateActiveEditor current
            current.copy(
                filters = current.filters.copy(
                    dateFilter = NestedDateFilter.Focus(focus.shift(-1))
                )
            )
        }
    }

    fun currentFilterPeriod() {
        updateActiveEditor { current ->
            val period = current.filters.calendarFocus?.period ?: Period.Week
            current.copy(
                filters = current.filters.copy(
                    dateFilter = NestedDateFilter.Focus(FocusPeriod(period, today()))
                )
            )
        }
    }

    // --- Item Editing ---

    fun startAddChild(parentId: String) {
        updateActiveEditor { current ->
            val parent = current.tree.nodeById[parentId] ?: return@updateActiveEditor current
            var anchor = parent
            while (anchor.children.isNotEmpty() && !anchor.item.collapsed) {
                anchor = anchor.children.last()
            }
            current.copy(
                overlay = NestedEditorOverlay.AddingItem(
                    NewItemDraft(
                        anchorId = anchor.item.id,
                        parentId = parentId,
                        depth = current.ancestorDepth(parentId) + 1
                    )
                )
            )
        }
    }

    fun startAddRoot() {
        updateActiveEditor { current ->
            current.copy(overlay = NestedEditorOverlay.AddingItem(NewItemDraft()))
        }
    }

    fun startAddSibling(siblingId: String) {
        updateActiveEditor { current ->
            val item = current.tree.itemById[siblingId] ?: return@updateActiveEditor current
            current.copy(
                overlay = NestedEditorOverlay.AddingItem(
                    NewItemDraft(
                        anchorId = siblingId,
                        parentId = item.parentId,
                        depth = current.ancestorDepth(siblingId)
                    )
                )
            )
        }
    }

    fun updateNewItemText(text: String) {
        updateActiveEditor { current ->
            val overlay = current.overlay as? NestedEditorOverlay.AddingItem ?: return@updateActiveEditor current
            current.copy(overlay = overlay.copy(draft = overlay.draft.copy(text = text)))
        }
    }

    fun cancelAddItem() {
        updateActiveEditor { it.copy(overlay = NestedEditorOverlay.None) }
    }

    fun commitNewItem(thenContinue: Boolean = false) {
        val active = getActiveEditor() ?: return
        val overlay = active.overlay as? NestedEditorOverlay.AddingItem ?: return
        val text = overlay.draft.text
        if (text.isBlank()) {
            cancelAddItem()
            return
        }

        val items = active.tree.flatItems
        val (parentId, position) = computeNestedInsertPosition(
            items,
            overlay.draft.anchorId,
            overlay.draft.parentId
        )

        viewModelScope.launch {
            runCatching { addItemUseCase(active.documentId, parentId, text, position) }
                .onSuccess { itemId ->
                    if (thenContinue) {
                        selectItem(itemId)
                        // Keep the input open, re-anchored below the committed item as its sibling.
                        updateActiveEditor { current ->
                            current.copy(
                                overlay = NestedEditorOverlay.AddingItem(
                                    NewItemDraft(
                                        anchorId = itemId,
                                        parentId = overlay.draft.parentId,
                                        depth = overlay.draft.depth,
                                        text = ""
                                    )
                                )
                            )
                        }
                    } else {
                        cancelAddItem()
                        selectItem(itemId)
                    }
                }
                .onFailure { error -> _events.tryEmit(UiEvent.ShowSnackbar(error.message ?: "Unable to add item")) }
        }
    }

    fun startEditText(itemId: String) {
        val block = getActiveEditor()?.tree?.itemById?.get(itemId)?.block ?: return
        if (block == NestedBlockKind.Divider) return
        updateActiveEditor { it.copy(selectedItemId = itemId, editingTextItemId = itemId) }
    }

    fun selectItem(itemId: String) {
        updateActiveEditor { current ->
            current.copy(
                selectedItemId = if (current.selectedItemId == itemId) null else itemId,
                editingTextItemId = null
            )
        }
    }

    /** Toggles the transient "dim outside the selection branch" view mode. */
    fun toggleFocusSelection() {
        updateActiveEditor { it.copy(focusSelectionEnabled = !it.focusSelectionEnabled) }
    }

    /** Adds/removes the selected row from Today Focus. */
    fun toggleTodayFocus() {
        val active = _uiState.value.editor as? NestedEditorState.Active ?: return
        val id = active.selectedItemId ?: return
        val next = if (id in active.todayFocusIds) {
            active.todayFocusIds - id
        } else {
            active.todayFocusIds + id
        }
        applyTodayFocus(next)
    }

    /** Clears every Today Focus mark. */
    fun clearTodayFocus() {
        if (latestTodayFocusIds.isEmpty()) return
        applyTodayFocus(emptySet())
    }

    /**
     * Selects a Today Focus row, expanding collapsed ancestors so it is
     * reachable, and leaves multi-select mode.
     */
    fun jumpToTodayFocusItem(itemId: String) {
        val active = _uiState.value.editor as? NestedEditorState.Active ?: return
        val tree = active.tree
        val ancestors = generateSequence(tree.itemById[itemId]?.parentId) { parentId ->
            tree.itemById[parentId]?.parentId
        }.toList()
        viewModelScope.launch {
            // Outermost first so each toggle reveals the next level.
            ancestors.asReversed().forEach { ancestorId ->
                if (tree.nodeById[ancestorId]?.item?.collapsed == true) {
                    runCatching { toggleCollapsedUseCase(ancestorId) }
                }
            }
        }
        _uiState.update { current ->
            val editor = current.editor as? NestedEditorState.Active ?: return@update current
            current.copy(
                editor = editor.copy(
                    selectedItemId = itemId,
                    selection = SelectionState(),
                    editingTextItemId = null
                )
            )
        }
    }

    private fun applyTodayFocus(ids: Set<String>) {
        latestTodayFocusIds = ids
        updateActiveEditor { it.copy(todayFocusIds = ids) }
        viewModelScope.launch {
            settingsRepository.setNestedTodayFocus(ids.sorted(), today().toEpochDays().toInt())
        }
    }

    private fun millisUntilNextLocalMidnight(): Long {
        val zone = TimeZoneContext.System.currentTimeZone()
        val now = Clock.System.now()
        val local = now.toLocalDateTime(zone)
        val nextMidnight = LocalDateTime(
            local.date.plus(1, DateTimeUnit.DAY),
            LocalTime(0, 0)
        ).toInstant(zone, TransitionHandler.USE_OFFSET_BEFORE)
        return (nextMidnight - now).inWholeMilliseconds.coerceAtLeast(1_000)
    }

    fun stopEditText() {
        updateActiveEditor { it.copy(editingTextItemId = null) }
    }

    fun saveItemText(itemId: String, text: String) {
        updateActiveEditor { it.copy(editingTextItemId = null) }
        if (text.isBlank()) return
        viewModelScope.launch {
            updateItemTextUseCase(itemId, text)
        }
    }

    fun startEditNote(itemId: String) = startTextEditor(itemId, NestedTextEditorTarget.Note)

    fun startEditItemText(itemId: String) = startTextEditor(itemId, NestedTextEditorTarget.ItemText)

    private fun startTextEditor(itemId: String, target: NestedTextEditorTarget) {
        updateActiveEditor { current ->
            val item = current.tree.itemById[itemId] ?: return@updateActiveEditor current
            if (target == NestedTextEditorTarget.ItemText && item.block == NestedBlockKind.Divider) {
                return@updateActiveEditor current
            }
            val initialText = when (target) {
                NestedTextEditorTarget.Note -> item.note.orEmpty()
                NestedTextEditorTarget.ItemText -> item.text
            }
            current.copy(
                overlay = NestedEditorOverlay.EditingText(itemId, target, initialText)
            )
        }
    }

    fun dismissTextEditor() = updateActiveEditor { it.copy(overlay = NestedEditorOverlay.None) }

    fun saveItemNote(itemId: String, note: String?) {
        dismissTextEditor()
        val trimmed = note?.trim()?.take(NESTED_NOTE_MAX_LENGTH)?.takeIf { it.isNotEmpty() }
        viewModelScope.launch {
            updateItemNoteUseCase(itemId, trimmed)
        }
    }

    fun saveItemTextFromEditor(itemId: String, text: String) {
        dismissTextEditor()
        val trimmed = text.trim().take(NESTED_NOTE_MAX_LENGTH)
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            updateItemTextUseCase(itemId, trimmed)
        }
    }

    // --- Subtree clipboard ---

    /** Copies the selected item and all of its descendants into the app clipboard. */
    fun copySelectedSubtree() {
        val active = getActiveEditor() ?: return
        val itemId = active.selectedItemId ?: return
        val clip = copySubtreeUseCase(active.tree, itemId) ?: return
        _events.tryEmit(
            UiEvent.ShowSnackbar(
                if (clip.itemCount == 1) "Copied item" else "Copied ${clip.itemCount} items"
            )
        )
    }

    /**
     * Moves the selected item and all of its descendants into the app
     * clipboard: the source rows are deleted immediately, and a later paste in
     * any document completes the move.
     */
    fun cutSelectedSubtree() {
        val active = getActiveEditor() ?: return
        val itemId = active.selectedItemId ?: return
        viewModelScope.launch {
            runCatching { cutSubtreeUseCase(active.tree, itemId) }
                .onSuccess { clip ->
                    if (clip == null) return@onSuccess
                    clearStateInCutSubtree(active, itemId)
                    _events.tryEmit(
                        UiEvent.ShowSnackbar(
                            if (clip.itemCount == 1) "Cut item" else "Cut ${clip.itemCount} items"
                        )
                    )
                }
                .onFailure { error ->
                    _events.tryEmit(UiEvent.ShowSnackbar(error.message ?: "Unable to cut subtree"))
                }
        }
    }

    /** Pastes the clipboard under the selected item, or at the document root. */
    fun pasteSubtree(dateOffsetDays: Int = 0) {
        val active = getActiveEditor() ?: return
        val parentId = active.selectedItemId
        viewModelScope.launch {
            runCatching {
                pasteSubtreeUseCase(active.documentId, parentId, active.tree.flatItems, dateOffsetDays)
            }
                .onSuccess { count ->
                    if (count == 0) return@onSuccess
                    if (parentId != null && active.tree.nodeById[parentId]?.item?.collapsed == true) {
                        runCatching { toggleCollapsedUseCase(parentId) }
                    }
                    _events.tryEmit(
                        UiEvent.ShowSnackbar(
                            if (count == 1) "Pasted item" else "Pasted $count items"
                        )
                    )
                }
                .onFailure { error ->
                    _events.tryEmit(UiEvent.ShowSnackbar(error.message ?: "Unable to paste subtree"))
                }
        }
    }

    /**
     * Inserts a copy of the selected item as its next sibling, without
     * children. [dateOffsetDays] shifts the copy's dates; [clearDates] wins
     * over the offset.
     */
    fun duplicateSelected(dateOffsetDays: Int = 0, clearDates: Boolean = false) {
        val active = getActiveEditor() ?: return
        val itemId = active.selectedItemId ?: return
        viewModelScope.launch {
            runCatching {
                duplicateItemUseCase(
                    items = active.tree.flatItems,
                    itemId = itemId,
                    dateOffsetDays = dateOffsetDays,
                    clearDates = clearDates
                )
            }
                .onSuccess { newId ->
                    if (newId == null) return@onSuccess
                    updateActiveEditor {
                        it.copy(selectedItemId = newId, editingTextItemId = null)
                    }
                    _events.tryEmit(UiEvent.ShowSnackbar("Duplicated item"))
                }
                .onFailure { error ->
                    _events.tryEmit(
                        UiEvent.ShowSnackbar(error.message ?: "Unable to duplicate item")
                    )
                }
        }
    }

    // --- Formatting & Metadata ---

    fun updateItemLabel(itemId: String, label: String?) {
        viewModelScope.launch { updateItemLabelUseCase(itemId, label) }
    }

    fun updateItemBlock(itemId: String, block: NestedBlockKind) {
        viewModelScope.launch { updateItemBlockUseCase(itemId, block) }
    }

    /**
     * Applies a one-tap BuJo preset atomically through the single-statement
     * style update path. Content and metadata stay untouched.
     */
    fun applyPreset(itemId: String, preset: NestedRowPreset) {
        val item = getActiveEditor()?.tree?.itemById?.get(itemId) ?: return
        val style = preset.applyTo(item).toNestedItemStyle()
        viewModelScope.launch { applyItemStyleUseCase(itemId, style) }
    }

    fun updateItemFormatting(itemId: String, style: NestedTextStyle, size: NestedTextSize, fontFamily: NestedFontFamily, text: NestedColorToken, bg: NestedColorToken) {
        viewModelScope.launch { updateItemFormattingUseCase(itemId, style, size, fontFamily, text, bg) }
    }

    fun updateItemBorder(itemId: String, shape: NestedBorderShape, style: NestedBorderStyle, color: NestedColorToken, width: NestedBorderWidth?) {
        viewModelScope.launch { updateItemBorderUseCase(itemId, shape, style, color, width) }
    }

    fun updateItemCallout(itemId: String, callout: NestedCalloutStyle, title: String?, icon: String?) {
        viewModelScope.launch { updateItemCalloutUseCase(itemId, callout, title, icon) }
    }

    fun updateItemCalloutLayout(itemId: String, layout: NestedCalloutLayout?) {
        viewModelScope.launch { updateItemCalloutLayoutUseCase(itemId, layout) }
    }

    fun resetItemCalloutToDefaults(itemId: String) {
        viewModelScope.launch { resetItemCalloutToDefaultsUseCase(itemId) }
    }

    fun updateItemDateRange(itemId: String, start: LocalDate?, end: LocalDate?) {
        viewModelScope.launch { updateItemDateRangeUseCase(itemId, start, end) }
    }

    fun updateItemPriority(itemId: String, priority: TaskPriority) {
        viewModelScope.launch { updateItemPriorityUseCase(itemId, priority) }
    }

    fun updateItemGuideDot(itemId: String, guideDot: String?) {
        viewModelScope.launch { updateItemGuideDotUseCase(itemId, guideDot) }
    }

    fun updateItemGuideDotColor(itemId: String, guideDotColor: NestedColorToken?) {
        viewModelScope.launch { updateItemGuideDotColorUseCase(itemId, guideDotColor) }
    }

    fun updateItemGuideStyle(itemId: String, guideStyle: NestedGuideStyle) {
        viewModelScope.launch { updateItemGuideStyleUseCase(itemId, guideStyle) }
    }

    fun updateItemNumberingStyle(itemId: String, style: NestedNumberingStyle) {
        viewModelScope.launch { updateItemNumberingStyleUseCase(itemId, style) }
    }

    fun updateDocumentNumberingStyle(documentId: String, style: NestedNumberingStyle) {
        viewModelScope.launch { updateDocumentNumberingStyleUseCase(documentId, style) }
    }

    fun updateItemTags(itemId: String, tagIds: List<String>) {
        viewModelScope.launch { updateItemTagsUseCase(itemId, tagIds) }
    }

    fun updateItemMetricSettings(itemId: String, min: Int, policy: MetricRollupPolicy, show: Boolean) {
        viewModelScope.launch { updateItemMetricSettingsUseCase(itemId, min, policy, show) }
    }

    fun updateItemProgress(itemId: String, progressPercent: Int?) {
        viewModelScope.launch { updateItemProgressUseCase(itemId, progressPercent) }
    }

    fun replaceManualMetrics(itemId: String, metrics: List<MetricItem>) {
        viewModelScope.launch { replaceNestedManualMetricsUseCase(itemId, metrics) }
    }

    // --- Checkbox & Structure ---

    fun toggleCheckboxEnabled(itemId: String) {
        val item = getActiveEditor()?.tree?.itemById?.get(itemId) ?: return
        viewModelScope.launch { setCheckboxEnabledUseCase(itemId, !item.checkboxEnabled) }
    }

    /** Enables checkboxes on every direct child that does not already have one. */
    fun enableCheckboxForChildren(itemId: String) {
        val children = getActiveEditor()?.tree?.nodeById?.get(itemId)?.children ?: return
        val ids = children.map { it.item }.filter { !it.checkboxEnabled }.map { it.id }
        if (ids.isEmpty()) return
        viewModelScope.launch {
            ids.forEach { setCheckboxEnabledUseCase(it, true) }
        }
    }

    fun toggleChecked(itemId: String) {
        val item = getActiveEditor()?.tree?.itemById?.get(itemId) ?: return
        if (!item.checkboxEnabled) return
        viewModelScope.launch { setItemsCheckedUseCase(listOf(itemId), !item.checked) }
    }

    fun setChecked(itemId: String, checked: Boolean) {
        viewModelScope.launch { setItemsCheckedUseCase(listOf(itemId), checked) }
    }

    fun toggleCollapsed(itemId: String) {
        viewModelScope.launch { toggleCollapsedUseCase(itemId) }
    }

    fun expandAll() = setCollapsedForScope(false)

    fun collapseAll() = setCollapsedForScope(true)

    private fun setCollapsedForScope(collapsed: Boolean) {
        val active = getActiveEditor() ?: return
        val scopeRoots = resolveCollapseScopeRoots(
            items = active.tree.flatItems,
            selectedIds = active.selection.selectedIds,
            selectedItemId = active.selectedItemId,
            focusedItemId = active.focusedItem?.item?.id
        )
        viewModelScope.launch {
            setItemsCollapsedUseCase(active.tree.flatItems, scopeRoots, collapsed)
        }
    }

    fun indent(itemId: String) = applyMove { items -> moveItemsUseCase.indent(items, itemId) }
    fun outdent(itemId: String) = applyMove { items -> moveItemsUseCase.outdent(items, itemId) }
    fun moveUp(itemId: String) = applyMove { items -> moveItemsUseCase.moveUp(items, itemId) }
    fun moveDown(itemId: String) = applyMove { items -> moveItemsUseCase.moveDown(items, itemId) }

    fun sortChildrenOfSelected(order: NestedSortOrder) {
        val id = getActiveEditor()?.selectedItemId ?: return
        applyMove { items -> moveItemsUseCase.sortChildren(items, id, order) }
    }

    fun moveDestinationsForSelected(): MoveDestinations {
        val active = getActiveEditor() ?: return MoveDestinations(emptyList(), emptyList())
        val id = active.selectedItemId ?: return MoveDestinations(emptyList(), emptyList())
        return moveDestinations(active.tree.flatItems, id)
    }

    fun moveUnderSelected(destinationId: String) {
        val active = getActiveEditor() ?: return
        val id = active.selectedItemId ?: return
        val expandDestination = active.tree.nodeById[destinationId]?.item?.collapsed == true
        applyMove { items -> moveItemsUseCase.moveUnder(items, id, destinationId) }
        if (expandDestination) {
            viewModelScope.launch { toggleCollapsedUseCase(destinationId) }
        }
    }

    fun canStartDrag(): Boolean {
        val active = getActiveEditor() ?: return false
        return !active.selection.isActive &&
            active.overlay is NestedEditorOverlay.None &&
            !active.filters.isActive &&
            active.editingTextItemId == null
    }

    fun moveItemTo(itemId: String, targetParentId: String?, targetIndex: Int) =
        applyMove { items -> moveItemsUseCase.moveToPosition(items, itemId, targetParentId, targetIndex) }

    private fun applyMove(planner: (List<NestedListItem>) -> List<com.checkit.domain.nested.NestedItemMove>) {
        val active = getActiveEditor() ?: return
        val moves = planner(active.tree.flatItems)
        if (moves.isEmpty()) return
        viewModelScope.launch {
            moveMutex.withLock { moveItemsUseCase(moves) }
        }
    }

    // --- Selection Mode ---

    fun enterSelectionMode() {
        updateActiveEditor { it.copy(selection = SelectionState(isActive = true)) }
    }

    fun exitSelectionMode() {
        updateActiveEditor { it.copy(selection = SelectionState()) }
    }

    fun toggleSelect(itemId: String) {
        updateActiveEditor { current ->
            val selected = current.selection.selectedIds
            val next = if (itemId in selected) selected - itemId else selected + itemId
            current.copy(selection = current.selection.copy(selectedIds = next))
        }
    }

    fun selectAll() {
        updateActiveEditor { current ->
            current.copy(selection = current.selection.copy(selectedIds = current.tree.flatItems.map { it.id }.toSet()))
        }
    }

    fun batchSetChecked(checked: Boolean) {
        val ids = getActiveEditor()?.selection?.selectedIds?.toList().orEmpty()
        if (ids.isEmpty()) return
        viewModelScope.launch { setItemsCheckedUseCase(ids, checked) }
    }

    fun requestDeleteSelected() {
        updateActiveEditor { current ->
            val ids = if (current.selection.isActive) {
                current.selection.selectedIds.toList()
            } else {
                listOfNotNull(current.selectedItemId)
            }
            current.copy(overlay = NestedEditorOverlay.ConfirmDelete(ids))
        }
    }

    fun dismissDeleteConfirm() = updateActiveEditor { it.copy(overlay = NestedEditorOverlay.None) }

    fun confirmDeleteSelected() {
        val active = getActiveEditor() ?: return
        val overlay = active.overlay as? NestedEditorOverlay.ConfirmDelete ?: return
        updateActiveEditor { it.copy(overlay = NestedEditorOverlay.None, selection = SelectionState(), selectedItemId = null, editingTextItemId = null) }
        viewModelScope.launch {
            deleteItemsUseCase(overlay.itemIds)
            _events.tryEmit(UiEvent.ShowSnackbar("Items deleted"))
        }
    }

    // --- Private Helpers ---

    private fun getActiveEditor(): NestedEditorState.Active? = _uiState.value.editor as? NestedEditorState.Active

    private fun updateActiveEditor(action: (NestedEditorState.Active) -> NestedEditorState.Active) {
        _uiState.update { current ->
            val active = current.editor as? NestedEditorState.Active ?: return@update current
            current.copy(editor = action(active))
        }
    }

    /**
     * Drops selection, inline editing, drafts, note overlays and zoom state
     * that pointed inside the subtree just cut. Zoom pops back to the cut
     * root's parent. Skips the update if the user switched documents while the
     * cut was running.
     */
    private fun clearStateInCutSubtree(source: NestedEditorState.Active, cutRootId: String) {
        fun isCut(id: String): Boolean = cutRootId in ancestorChain(source.tree, id)
        updateActiveEditor { current ->
            if (current.documentId != source.documentId) return@updateActiveEditor current
            current.copy(
                selectedItemId = current.selectedItemId?.takeUnless(::isCut),
                editingTextItemId = current.editingTextItemId?.takeUnless(::isCut),
                zoomPath = if (current.zoomPath.any(::isCut)) {
                    current.zoomPath.takeWhile { !isCut(it) }
                } else current.zoomPath,
                selection = if (current.selection.isActive) {
                    current.selection.copy(
                        selectedIds = current.selection.selectedIds.filterNot(::isCut).toSet()
                    )
                } else current.selection,
                overlay = when (val overlay = current.overlay) {
                    is NestedEditorOverlay.EditingText ->
                        if (isCut(overlay.itemId)) NestedEditorOverlay.None else overlay
                    is NestedEditorOverlay.AddingItem -> {
                        val draft = overlay.draft
                        val anchoredInCut = listOfNotNull(draft.anchorId, draft.parentId).any(::isCut)
                        if (anchoredInCut) NestedEditorOverlay.None else overlay
                    }
                    else -> overlay
                }
            )
        }
    }

    private fun ancestorChain(tree: NestedDocumentTree, id: String): List<String> {
        val chain = ArrayDeque<String>()
        var current = tree.itemById[id] ?: return emptyList()
        while (true) {
            chain.addFirst(current.id)
            val parentId = current.parentId ?: break
            current = tree.itemById[parentId] ?: return emptyList()
        }
        return chain.toList()
    }

    private fun NestedEditorState.Active.ancestorDepth(id: String): Int {
        var depth = 0
        var currentId = tree.itemById[id]?.parentId
        while (currentId != null) {
            depth++
            currentId = tree.itemById[currentId]?.parentId
        }
        return depth
    }
}
