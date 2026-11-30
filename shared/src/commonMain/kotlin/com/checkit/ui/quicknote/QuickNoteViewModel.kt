package com.checkit.ui.quicknote

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.checkit.data.QuickNoteSyncManager
import com.checkit.data.QuickNoteSyncState
import com.checkit.domain.timer.CountdownManager
import com.checkit.domain.timer.CountdownState
import com.checkit.domain.timer.DurationRules
import com.checkit.domain.quicknote.QuickNote
import com.checkit.domain.quicknote.QuickNoteType
import com.checkit.domain.TaskPriority
import com.checkit.domain.usecase.CreateQuickNoteUseCase
import com.checkit.domain.usecase.DeleteQuickNotePermanentlyUseCase
import com.checkit.domain.usecase.MaintainQuickNotesUseCase
import com.checkit.domain.usecase.MoveQuickNoteToBeDeletedUseCase
import com.checkit.domain.usecase.MoveQuickNoteUseCase
import com.checkit.domain.usecase.ObserveQuickNextUseCase
import com.checkit.domain.usecase.ObserveQuickToBeDeletedUseCase
import com.checkit.domain.usecase.RestoreQuickNoteUseCase
import com.checkit.domain.usecase.SetQuickNotePriorityUseCase
import com.checkit.domain.usecase.SetQuickNoteReminderUseCase
import com.checkit.ui.UiEvent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock

/** Minimum gap between automatic maintenance runs; manual refresh bypasses it. */
internal const val QUICK_NOTE_REFRESH_MIN_INTERVAL_MILLIS = 60L * 60L * 1000L

internal fun shouldRefreshNotes(now: Long, lastRefreshMillis: Long, force: Boolean): Boolean =
    force || now - lastRefreshMillis >= QUICK_NOTE_REFRESH_MIN_INTERVAL_MILLIS

data class QuickNoteUiState(
    val next: List<QuickNote> = emptyList(),
    val toBeDeleted: List<QuickNote> = emptyList(),
    val input: String = "",
    val isLoading: Boolean = true,
    val reminderPickerId: String? = null,
    val countdownPickerId: String? = null,
    val countdown: CountdownState = CountdownState.Idle,
    val syncState: QuickNoteSyncState = QuickNoteSyncState(),
    val pendingImagePath: String? = null,
    val pendingImageTitle: String = "",
    val previewImagePath: String? = null,
    /** In-drag visual order of NEXT ids; null when not dragging. */
    val dragOrder: List<String>? = null,
) {
    val visibleNext: List<QuickNote> = run {
        val order = dragOrder ?: return@run next
        val byId = next.associateBy { it.id }
        order.mapNotNull { byId[it] } + next.filter { it.id !in order.toSet() }
    }
}

class QuickNoteViewModel(
    private val observeNext: ObserveQuickNextUseCase,
    private val observeToBeDeleted: ObserveQuickToBeDeletedUseCase,
    private val createNote: CreateQuickNoteUseCase,
    private val moveToBeDeleted: MoveQuickNoteToBeDeletedUseCase,
    private val setReminder: SetQuickNoteReminderUseCase,
    private val moveNote: MoveQuickNoteUseCase,
    private val deletePermanentlyUseCase: DeleteQuickNotePermanentlyUseCase,
    private val restoreUseCase: RestoreQuickNoteUseCase,
    private val maintain: MaintainQuickNotesUseCase,
    private val syncManager: QuickNoteSyncManager,
    private val cameraCapture: QuickNoteCameraCapture,
    private val setPriority: SetQuickNotePriorityUseCase,
    private val countdownManager: CountdownManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(QuickNoteUiState())
    val uiState: StateFlow<QuickNoteUiState> = _uiState.asStateFlow()

    private var lastRefreshMillis = 0L

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            combine(observeNext(), observeToBeDeleted()) { next, deleted -> next to deleted }
                .catch { error ->
                    _uiState.update { it.copy(isLoading = false) }
                    _events.tryEmit(UiEvent.ShowSnackbar(error.message ?: "Unable to load quick notes"))
                }
                .collect { (next, deleted) ->
                    _uiState.update { it.copy(next = next, toBeDeleted = deleted, isLoading = false) }
                }
        }
        viewModelScope.launch {
            syncManager.syncState.collect { syncState ->
                _uiState.update { it.copy(syncState = syncState) }
            }
        }
        viewModelScope.launch {
            countdownManager.state.collect { countdown ->
                _uiState.update { it.copy(countdown = countdown) }
            }
        }
        refresh()
    }

    fun updateInput(text: String) {
        _uiState.update { it.copy(input = text) }
    }

    fun submitInput() {
        val text = _uiState.value.input
        if (text.isBlank()) return
        _uiState.update { it.copy(input = "") }
        viewModelScope.launch {
            runCatching { createNote(text) }
                .onFailure { error ->
                    _uiState.update { state -> state.copy(input = text) }
                    _events.tryEmit(UiEvent.ShowSnackbar(error.message ?: "Unable to save note"))
                }
        }
    }

    fun swipeRight(id: String) {
        viewModelScope.launch {
            runCatching { moveToBeDeleted(id) }
                .onFailure { error ->
                    _events.tryEmit(UiEvent.ShowSnackbar(error.message ?: "Unable to move note"))
                }
        }
    }

    fun deletePermanently(id: String) {
        viewModelScope.launch {
            runCatching { deletePermanentlyUseCase(id) }
                .onFailure { error ->
                    _events.tryEmit(UiEvent.ShowSnackbar(error.message ?: "Unable to delete note"))
                }
        }
    }

    fun restore(id: String) {
        viewModelScope.launch {
            runCatching { restoreUseCase(id) }
                .onFailure { error ->
                    _events.tryEmit(UiEvent.ShowSnackbar(error.message ?: "Unable to restore note"))
                }
        }
    }

    fun togglePriority(note: QuickNote) {
        viewModelScope.launch {
            runCatching {
                val next = if (note.priority == TaskPriority.High) TaskPriority.None else TaskPriority.High
                setPriority(note.id, next)
            }.onFailure { error ->
                _events.tryEmit(UiEvent.ShowSnackbar(error.message ?: "Unable to change priority"))
            }
        }
    }

    fun openReminderPicker(id: String) {
        _uiState.update { it.copy(reminderPickerId = id) }
    }

    fun dismissReminderPicker() {
        _uiState.update { it.copy(reminderPickerId = null) }
    }

    fun setReminder15Min() = setReminderWithDuration(DurationRules.MIN_15_MILLIS)

    fun setReminder30Min() = setReminderWithDuration(DurationRules.MIN_30_MILLIS)

    fun setReminder1Hour() = setReminderWithDuration(DurationRules.HOUR_1_MILLIS)

    private fun setReminderWithDuration(durationMillis: Long) {
        val id = _uiState.value.reminderPickerId ?: return
        _uiState.update { it.copy(reminderPickerId = null) }
        viewModelScope.launch {
            runCatching { setReminder(id, durationMillis) }
                .onFailure { error ->
                    _events.tryEmit(UiEvent.ShowSnackbar(error.message ?: "Unable to set reminder"))
                }
        }
    }

    fun openCountdownPicker(id: String) {
        _uiState.update { it.copy(countdownPickerId = id) }
    }

    fun dismissCountdownPicker() {
        _uiState.update { it.copy(countdownPickerId = null) }
    }

    fun startCountdownWithDuration(durationMillis: Long) {
        val id = _uiState.value.countdownPickerId ?: return
        val content = _uiState.value.next.firstOrNull { it.id == id }?.content.orEmpty()
        if (content.isBlank()) {
            _uiState.update { it.copy(countdownPickerId = null) }
            return
        }
        _uiState.update { it.copy(countdownPickerId = null) }
        val started = countdownManager.start(content, (durationMillis / 1000L).toInt())
        if (!started) {
            viewModelScope.launch {
                _events.tryEmit(UiEvent.ShowSnackbar("A countdown is already running"))
            }
        }
    }

    fun stopCountdown() {
        countdownManager.stop()
    }

    // --- Drag-and-drop ordering (NEXT only) ---

    fun moveDragging(fromIndex: Int, toIndex: Int) {
        _uiState.update { state ->
            val visible = state.visibleNext
            if (fromIndex !in visible.indices || toIndex !in visible.indices) return@update state
            if (fromIndex == toIndex) return@update state
            val reordered = visible.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
            state.copy(dragOrder = reordered.map { it.id })
        }
    }

    fun commitDrag() {
        val state = _uiState.value
        val order = state.dragOrder ?: return
        _uiState.update { it.copy(dragOrder = null) }
        val current = state.next.sortedBy { it.sortOrder }
        if (order == current.map { it.id }) return
        viewModelScope.launch {
            runCatching {
                val indexOf = order.withIndex().associate { (idx, id) -> id to idx }
                // Persist as a single semantic placement of the moved item is complex after
                // multi-step visual drags; fall back to sequential adjacent placements.
                var working = current.map { it.id }.toMutableList()
                order.forEachIndexed { targetIndex, id ->
                    val from = working.indexOf(id)
                    if (from != targetIndex) {
                        working.add(targetIndex, working.removeAt(from))
                        val beforeId = working.getOrNull(targetIndex - 1)?.takeIf { it != id }
                        val afterId = working.getOrNull(targetIndex + 1)?.takeIf { it != id }
                        moveNote(id, beforeId, afterId)
                    }
                }
                // Keep a local copy of the intended order for logging parity; repository is source of truth.
                indexOf
            }.onFailure { error ->
                _events.tryEmit(UiEvent.ShowSnackbar(error.message ?: "Unable to reorder"))
            }
        }
    }

    fun cancelDrag() {
        _uiState.update { it.copy(dragOrder = null) }
    }

    /**
     * Full maintenance: expire 24h items, reconcile alarms, and sync.
     * Called on screen show, app resume, and manual refresh. Calls closer
     * together than [QUICK_NOTE_REFRESH_MIN_INTERVAL_MILLIS] are ignored
     * (pager tab switches recompose the content) unless [force] is true,
     * which the manual refresh button uses.
     */
    fun refresh(force: Boolean = false) {
        val now = Clock.System.now().toEpochMilliseconds()
        if (!shouldRefreshNotes(now, lastRefreshMillis, force)) return
        lastRefreshMillis = now
        viewModelScope.launch {
            runCatching { maintain() }
        }
    }

    // --- Image capture ---

    fun onCameraClick() {
        cameraCapture.capture { path ->
            if (path != null) {
                _uiState.update { it.copy(pendingImagePath = path, pendingImageTitle = "") }
            }
        }
    }

    fun updatePendingImageTitle(title: String) {
        _uiState.update { it.copy(pendingImageTitle = title) }
    }

    fun confirmPendingImage() {
        val path = _uiState.value.pendingImagePath ?: return
        val title = _uiState.value.pendingImageTitle.ifBlank { "Photo" }
        _uiState.update { it.copy(pendingImagePath = null, pendingImageTitle = "") }
        viewModelScope.launch {
            runCatching {
                createNote(title, QuickNoteType.IMAGE, path)
            }.onFailure { error ->
                cameraCapture.discard(path)
                _events.tryEmit(UiEvent.ShowSnackbar(error.message ?: "Unable to save photo"))
            }
        }
    }

    fun dismissPendingImage() {
        val path = _uiState.value.pendingImagePath ?: return
        _uiState.update { it.copy(pendingImagePath = null, pendingImageTitle = "") }
        cameraCapture.discard(path)
    }

    // --- Full-size image preview ---

    fun openImagePreview(path: String) {
        _uiState.update { it.copy(previewImagePath = path) }
    }

    fun dismissImagePreview() {
        _uiState.update { it.copy(previewImagePath = null) }
    }
}
