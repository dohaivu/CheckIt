package com.checkit.ui.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.checkit.data.DailyPlanItemWriteInput
import com.checkit.data.NoteWriteInput
import com.checkit.data.SettingsRepository
import com.checkit.data.SubTaskWriteInput
import com.checkit.data.TaskWriteInput
import com.checkit.domain.DailyPlanItem
import com.checkit.domain.DailyPlanItemStatus
import com.checkit.domain.MetricItem
import com.checkit.domain.NoteItem
import com.checkit.domain.TaskBoard
import com.checkit.domain.TaskItem
import com.checkit.domain.TaskPriority
import com.checkit.domain.dailyplan.TaskSessionSummary
import com.checkit.domain.task.RepeatRule
import com.checkit.domain.TaskStatus
import com.checkit.domain.TaskType
import com.checkit.domain.usecase.AddNoteUseCase
import com.checkit.domain.usecase.AddTaskToDailyPlanUseCase
import com.checkit.domain.usecase.AddTaskUseCase
import com.checkit.domain.usecase.CompleteNoteUseCase
import com.checkit.domain.usecase.CompleteTaskUseCase
import com.checkit.domain.usecase.GetNoteUseCase
import com.checkit.domain.usecase.GetTaskUseCase
import com.checkit.domain.usecase.LinkDailyPlanItemToTaskUseCase
import com.checkit.domain.usecase.MoveNoteUseCase
import com.checkit.domain.usecase.MoveTaskUseCase
import com.checkit.domain.usecase.DeleteNoteUseCase
import com.checkit.domain.usecase.DeleteTaskUseCase
import com.checkit.domain.usecase.PermanentlyDeleteNoteUseCase
import com.checkit.domain.usecase.PermanentlyDeleteTaskUseCase
import com.checkit.domain.usecase.ObserveTaskBoardUseCase
import com.checkit.domain.usecase.ObserveTaskSessionSummaryUseCase
import com.checkit.domain.usecase.UpdateNoteStatusUseCase
import com.checkit.domain.usecase.UpdateTaskStatusUseCase
import com.checkit.domain.usecase.RestoreNoteUseCase
import com.checkit.domain.usecase.RestoreTaskUseCase
import com.checkit.domain.usecase.SelectTaskBoardItemsUseCase
import com.checkit.domain.usecase.UpdateDailyPlanItemStatusUseCase
import com.checkit.domain.usecase.UpdateDailyPlanItemTagUseCase
import com.checkit.domain.usecase.UpdateDailyPlanItemTimeUseCase
import com.checkit.domain.usecase.UpdateDailyPlanItemUseCase
import com.checkit.domain.usecase.UpdateNoteUseCase
import com.checkit.domain.usecase.UpdateTaskUseCase
import com.checkit.ui.MinutesPerDay
import com.checkit.ui.UiEvent
import com.checkit.ui.isValidForSave
import com.checkit.ui.today
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class TaskViewModel(
    private val observeTaskBoard: ObserveTaskBoardUseCase,
    private val selectTaskBoardItems: SelectTaskBoardItemsUseCase,
    private val getTask: GetTaskUseCase,
    private val getNote: GetNoteUseCase,
    private val addTask: AddTaskUseCase,
    private val addTaskToDailyPlan: AddTaskToDailyPlanUseCase,
    private val updateTask: UpdateTaskUseCase,
    private val deleteTask: DeleteTaskUseCase,
    private val restoreTask: RestoreTaskUseCase,
    private val permanentlyDeleteTask: PermanentlyDeleteTaskUseCase,
    private val completeTask: CompleteTaskUseCase,
    private val completeNote: CompleteNoteUseCase,
    private val updateTaskStatus: UpdateTaskStatusUseCase,
    private val updateNoteStatus: UpdateNoteStatusUseCase,
    private val addNote: AddNoteUseCase,
    private val updateNote: UpdateNoteUseCase,
    private val deleteNote: DeleteNoteUseCase,
    private val restoreNote: RestoreNoteUseCase,
    private val permanentlyDeleteNote: PermanentlyDeleteNoteUseCase,
    private val moveTask: MoveTaskUseCase,
    private val moveNote: MoveNoteUseCase,
    private val updateDailyPlanItemTime: UpdateDailyPlanItemTimeUseCase,
    private val updateDailyPlanItemStatus: UpdateDailyPlanItemStatusUseCase,
    private val updateDailyPlanItemTag: UpdateDailyPlanItemTagUseCase,
    private val updateDailyPlanItem: UpdateDailyPlanItemUseCase,
    private val linkDailyPlanItemToTask: LinkDailyPlanItemToTaskUseCase,
    private val observeTaskSessionSummary: ObserveTaskSessionSummaryUseCase,
    private val settingsRepository: SettingsRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(TaskUiState())
    val uiState: StateFlow<TaskUiState> = _uiState.asStateFlow()
    private val visibleItemsBuilder = TaskVisibleItemsBuilder(selectTaskBoardItems)
    private var pendingTaskTextSaveJob: Job? = null
    private var persistListOrderJob: Job? = null
    private var isReorderingList = false
    private var reorderGeneration = 0

    private val _events = Channel<UiEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    init {
        viewModelScope.launch {
            settingsRepository.settings
                .map { it.taskShowCompleted }
                .distinctUntilChanged()
                .flatMapLatest { showCompleted ->
                    observeTaskBoard(onlyOpen = !showCompleted)
                }
                .catch { error ->
                    _uiState.update {
                        it.copy(isLoading = false)
                    }
                    sendEvent(UiEvent.ShowSnackbar(error.message ?: "Unable to load tasks"))
                }
                .collect { board ->
                    _uiState.update { current -> current.withBoard(board) }
                }
        }
        viewModelScope.launch {
            var isFirstLoad = true
            settingsRepository.settings.collect { settings ->
                _uiState.update { state ->
                    val persistedView = TaskWorkspaceView.fromCode(settings.taskWorkspaceViewCode)
                    val nextOptions = state.options.copy(
                        selectedView = persistedView,
                        listDisplayType = TaskListDisplayType.fromCode(settings.taskListDisplayTypeCode),
                        showCompleted = settings.taskShowCompleted,
                        sortOption = TaskSortOption.fromCode(settings.taskSortOptionCode)
                    )
                    val nextSelection = if (isFirstLoad && settings.lastSelectedListId != null) {
                        state.selection.copy(selectedListId = settings.lastSelectedListId)
                    } else {
                        state.selection
                    }
                    isFirstLoad = false

                    val nextState = if (nextOptions == state.options && nextSelection == state.selection) {
                        state
                    } else if (nextOptions.hasSameVisibleItemsAs(state.options) && nextSelection == state.selection) {
                        state.copy(options = nextOptions).coerceViewToAvailable()
                    } else {
                        state.copy(options = nextOptions, selection = nextSelection)
                            .refreshVisibleItems()
                            .coerceViewToAvailable()
                    }
                    nextState.copy(recentLabels = settings.recentLabels)
                }
            }
        }
        viewModelScope.launch {
            _uiState
                .map { (it.editor as? TaskEditorState.TaskForm)?.taskId }
                .distinctUntilChanged()
                .flatMapLatest { taskId ->
                    if (taskId == null) {
                        emptyFlow<Pair<String, TaskSessionSummary?>>()
                    } else {
                        val id = taskId
                        observeTaskSessionSummary(id)
                            .map { summary -> id to (summary as TaskSessionSummary?) }
                            .catch { emit(id to null) }
                    }
                }
                .collect { (taskId, summary) ->
                    _uiState.update { state ->
                        val form = state.editor as? TaskEditorState.TaskForm
                            ?: return@update state
                        if (form.taskId != taskId || form.sessionSummary == summary) {
                            state
                        } else {
                            state.copy(editor = form.copy(sessionSummary = summary))
                        }
                    }
                }
        }
    }

    fun selectBoard() {
        _uiState.update {
            it.copy(selection = TaskSelectionState())
                .refreshVisibleItems()
                .coerceViewToAvailable()
        }
    }

    fun selectList(listId: String) {
        _uiState.update {
            it.copy(selection = TaskSelectionState(selectedListId = listId))
                .refreshVisibleItems()
                .coerceViewToAvailable()
        }
        viewModelScope.launch {
            settingsRepository.setLastSelectedListId(listId)
        }
    }

    fun selectFilter(filterId: String) {
        _uiState.update { state ->
            val nextFilterId = filterId.takeUnless { state.options.selectedFilterId == filterId }
            state.copy(options = state.options.copy(selectedFilterId = nextFilterId))
                .refreshVisibleItems()
                .coerceViewToAvailable()
        }
    }

    fun selectTag(tagId: String) {
        _uiState.update {
            it.copy(selection = TaskSelectionState(selectedTagId = tagId))
                .refreshVisibleItems()
                .coerceViewToAvailable()
        }
    }

    fun toggleTagFilter(tagId: String) {
        _uiState.update { state ->
            state.copy(options = state.options.copy(selectedTagIds = state.options.selectedTagIds.toggle(tagId)))
                .refreshVisibleItems()
                .coerceViewToAvailable()
        }
    }

    fun selectView(view: TaskWorkspaceView) {
        var shouldPersist = false
        _uiState.update {
            if (view == it.selectedView || view !in it.availableViews) {
                it
            } else {
                shouldPersist = true
                it.copy(options = it.options.copy(selectedView = view))
                    .refreshVisibleItems()
            }
        }
        if (shouldPersist) {
            viewModelScope.launch {
                settingsRepository.setTaskWorkspaceViewCode(view.name)
            }
        }
    }

    fun selectListDisplayType(displayType: TaskListDisplayType) {
        var shouldPersist = false
        _uiState.update {
            if (displayType == it.listDisplayType) {
                it
            } else {
                shouldPersist = true
                it.copy(options = it.options.copy(listDisplayType = displayType))
            }
        }
        if (shouldPersist) {
            viewModelScope.launch {
                settingsRepository.setTaskListDisplayTypeCode(displayType.name)
            }
        }
    }

    fun setShowCompleted(showCompleted: Boolean) {
        var shouldPersist = false
        _uiState.update {
            if (showCompleted == it.showCompleted) {
                it
            } else {
                shouldPersist = true
                it.copy(options = it.options.copy(showCompleted = showCompleted)).refreshVisibleItems()
            }
        }
        if (shouldPersist) {
            viewModelScope.launch {
                settingsRepository.setTaskShowCompleted(showCompleted)
            }
        }
    }

    fun updateSearchText(searchText: String) {
        _uiState.update {
            if (searchText == it.searchText) {
                it
            } else {
                it.copy(options = it.options.copy(searchText = searchText)).refreshVisibleItems()
            }
        }
    }

    fun selectSortOption(sortOption: TaskSortOption) {
        var shouldPersist = false
        _uiState.update {
            if (sortOption == it.sortOption) {
                it
            } else {
                shouldPersist = true
                it.copy(options = it.options.copy(sortOption = sortOption)).refreshVisibleItems()
            }
        }
        if (shouldPersist) {
            viewModelScope.launch {
                settingsRepository.setTaskSortOptionCode(sortOption.name)
            }
        }
    }

    fun moveListItem(fromIndex: Int, toIndex: Int) {
        if (fromIndex == toIndex) return
        val currentState = _uiState.value
        if (currentState.selectedListId == null) return
        if (currentState.sortOption != TaskSortOption.Custom) return

        val visibleEntries = currentState.visibleListItems
        if (fromIndex !in visibleEntries.indices || toIndex !in visibleEntries.indices) return

        val movedEntry = visibleEntries[fromIndex]
        if (movedEntry !is TaskListEntry.Task && movedEntry !is TaskListEntry.Note) return

        val nextVisibleItems = visibleEntries.move(fromIndex, toIndex)
        isReorderingList = true
        reorderGeneration++
        _uiState.update { it.copy(visibleItems = it.visibleItems.copy(listItems = nextVisibleItems)) }
    }

    fun commitMovedListItems() {
        if (!isReorderingList) return
        val currentState = _uiState.value
        val listId = currentState.selectedListId ?: run {
            isReorderingList = false
            return
        }
        val nextVisibleItems = currentState.visibleListItems
        val generation = reorderGeneration
        persistListOrderJob?.cancel()
        persistListOrderJob = viewModelScope.launch {
            persistVisibleListOrder(listId, nextVisibleItems)
            if (generation == reorderGeneration) {
                isReorderingList = false
                _uiState.update { it.refreshVisibleItems() }
            }
        }
    }

    private suspend fun persistVisibleListOrder(listId: String, nextVisibleItems: List<TaskListEntry>) {
        nextVisibleItems.forEachIndexed { index, entry ->
            val newSectionId = findSectionIdForIndex(nextVisibleItems, index)
            val isPinned = isIndexInPinnedArea(nextVisibleItems, index)
            when (entry) {
                is TaskListEntry.Task -> {
                    moveTask(entry.item.id, listId, newSectionId, index, isPinned)
                }
                is TaskListEntry.Note -> {
                    moveNote(entry.item.id, listId, newSectionId, index, isPinned)
                }
                else -> {}
            }
        }
    }

    private fun isIndexInPinnedArea(entries: List<TaskListEntry>, index: Int): Boolean {
        var inPinnedArea = false
        for (i in 0..index) {
            val entry = entries[i]
            if (entry is TaskListEntry.PinnedHeader) {
                inPinnedArea = true
            } else if (entry is TaskListEntry.SectionHeader) {
                inPinnedArea = false
            }
        }
        return inPinnedArea
    }

    private fun findSectionIdForIndex(entries: List<TaskListEntry>, index: Int): String? {
        var lastSectionId: String? = null
        for (i in 0..index) {
            val entry = entries[i]
            if (entry is TaskListEntry.SectionHeader) {
                lastSectionId = entry.section?.id
            }
        }
        return lastSectionId
    }


    fun openNewTask(date: LocalDate? = null, addToMyDayOnSave: Boolean = false) {
        openNewTaskOnDate(date, addToMyDayOnSave)
    }

    fun openNewHabit() {
        val listId = editableListId()
        cancelPendingTaskTextSave()
        _uiState.update {
            it.copy(
                editor = TaskEditorState.TaskForm(
                    mode = EditorMode.Add,
                    listId = listId,
                    type = TaskType.Habit,
                )
            )
        }
    }

    fun openNewTaskFromDailyPlan(
        planItemId: String,
        title: String,
        note: String,
        label: String?,
        tagIds: Set<String>
    ) {
        val listId = editableListId()
        cancelPendingTaskTextSave()
        _uiState.update {
            it.copy(
                editor = TaskEditorState.TaskForm(
                    mode = EditorMode.Add,
                    listId = listId,
                    name = title,
                    description = note,
                    label = label,
                    selectedTagIds = tagIds,
                    upgradeDailyPlanItemId = planItemId
                )
            )
        }
    }

    fun openNewTaskFromNestedItem(title: String, note: String?, subtaskTexts: List<String>) {
        val listId = editableListId()
        cancelPendingTaskTextSave()
        _uiState.update {
            it.copy(
                editor = TaskEditorState.TaskForm(
                    mode = EditorMode.Add,
                    listId = listId,
                    name = title,
                    description = note.orEmpty(),
                    subtasks = subtaskTexts.map { text -> SubTaskEditorState(name = text) }
                )
            )
        }
    }

    fun openNewTaskOnDate(date: LocalDate?, addToMyDayOnSave: Boolean = false) {
        val listId = editableListId()
        cancelPendingTaskTextSave()
        _uiState.update {
            it.copy(
                editor = TaskEditorState.TaskForm(
                    mode = EditorMode.Add,
                    listId = listId,
                    doDate = date,
                    addToMyDayOnSave = addToMyDayOnSave
                )
            )
        }
    }

    fun openNewTaskAt(startTimeMinutes: Int, endTimeMinutes: Int) {
        val listId = editableListId()
        cancelPendingTaskTextSave()
        _uiState.update {
            it.copy(
                editor = TaskEditorState.TaskForm(
                    mode = EditorMode.Add,
                    listId = listId,
                    doDate = today(),
                    startTimeMinutes = startTimeMinutes.coerceIn(0, LastTimelineStartMinute),
                    endTimeMinutes = endTimeMinutes.coerceIn(MinimumTimelineDurationMinutes, MinutesPerDay)
                )
            )
        }
    }

    fun openNewNote() {
        val listId = editableListId()
        cancelPendingTaskTextSave()
        _uiState.update {
            it.copy(editor = TaskEditorState.NoteForm(mode = EditorMode.Add, listId = listId, date = null))
        }
    }

    fun openTask(taskId: String, dailyPlan: DailyPlanItem? = null) {
        viewModelScope.launch {
            val task = getTask(taskId) ?: return@launch
            openTask(task, dailyPlan)
        }
    }

    fun openTask(task: TaskItem, dailyPlan: DailyPlanItem? = null) {
        cancelPendingTaskTextSave()
        _uiState.update {
            it.copy(
                editor = TaskEditorState.TaskForm(
                    mode = EditorMode.Edit,
                    taskId = task.id,
                    listId = task.list?.id,
                    name = task.name,
                    description = task.description,
                    doDate = task.doDate,
                    startTimeMinutes = task.startTimeMinutes,
                    endTimeMinutes = task.endTimeMinutes,
                    repeatRule = task.repeatRule,
                    subtasks = task.subtasks.map { subtask -> subtask.toEditorState() },
                    status = task.status,
                    priority = task.priority,
                    type = task.type,
                    label = task.label,
                    isPinned = task.isPinned,
                    selectedTagIds = task.tags.map { it.id }.toSet(),
                    metrics = task.metrics,
                    dailyPlanItem = dailyPlan,
                    createdAtMillis = task.createdAtMillis,
                    updatedAtMillis = task.updatedAtMillis,
                    trashedAtMillis = task.trashedAtMillis
                )
            )
        }
    }

    fun openNote(noteId: String) {
        viewModelScope.launch {
            val note = getNote(noteId) ?: return@launch
            openNote(note)
        }
    }
    fun openNote(note: NoteItem) {
        cancelPendingTaskTextSave()
        _uiState.update {
            it.copy(
                editor = TaskEditorState.NoteForm(
                    mode = EditorMode.Edit,
                    noteId = note.id,
                    listId = note.list?.id,
                    title = note.title,
                    content = note.content,
                    status = note.status,
                    date = note.date,
                    startTimeMinutes = note.startTimeMinutes,
                    label = note.label,
                    isPinned = note.isPinned,
                    selectedTagIds = note.tags.map { it.id }.toSet(),
                    trashedAtMillis = note.trashedAtMillis
                )
            )
        }
    }

    fun editCurrentItem() {
        _uiState.update { state ->
            val editor = state.editor ?: return@update state
            val editingEditor = when (editor) {
                is TaskEditorState.TaskForm -> editor.copy(mode = EditorMode.Edit)
                is TaskEditorState.NoteForm -> editor.copy(mode = EditorMode.Edit)
            }
            state.copy(editor = editingEditor)
        }
    }

    fun dismissEditor() {
        flushPendingTaskTextSave()
        _uiState.update { it.copy(editor = null) }
    }

    fun updateTaskName(name: String) = updateTaskForm(saveImmediately = false) { it.copy(name = name, error = null) }
    fun updateTaskListId(listId: String) = updateTaskForm { it.copy(listId = listId) }
    fun updateTaskDescription(description: String) = updateTaskForm(saveImmediately = false) { it.copy(description = description) }
    fun updateTaskDoDate(doDate: LocalDate?) = updateTaskForm { it.copy(doDate = doDate) }
    fun updateTaskTime(startTimeMinutes: Int?, endTimeMinutes: Int?) = updateTaskForm {
        it.copy(
            startTimeMinutes = startTimeMinutes,
            endTimeMinutes = if ((startTimeMinutes == null) || ((endTimeMinutes != null) && (startTimeMinutes > endTimeMinutes))) null else endTimeMinutes
        )
    }
    fun updateTaskRepeat(repeatRule: RepeatRule) = updateTaskForm { it.copy(repeatRule = repeatRule) }
    fun updateTaskPriority(priority: TaskPriority) = updateTaskForm { it.copy(priority = priority) }
    fun addSubTask() = updateTaskForm { form ->
        form.copy(subtasks = form.subtasks + SubTaskEditorState(name = ""))
    }
    fun updateSubTaskName(index: Int, name: String) = updateTaskForm(saveImmediately = false) { form ->
        form.copy(
            subtasks = form.subtasks.mapIndexed { subtaskIndex, subtask ->
                if (subtaskIndex == index) subtask.copy(name = name) else subtask
            }
        )
    }
    fun removeSubTask(index: Int) = updateTaskForm { form ->
        form.copy(subtasks = form.subtasks.filterIndexed { subtaskIndex, _ -> subtaskIndex != index })
    }
    fun moveSubTask(fromIndex: Int, toIndex: Int) = updateTaskForm { form ->
        if (fromIndex == toIndex ||
            fromIndex !in form.subtasks.indices ||
            toIndex !in form.subtasks.indices
        ) {
            form
        } else {
            form.copy(subtasks = form.subtasks.move(fromIndex, toIndex))
        }
    }
    fun toggleSubTask(index: Int) {
        val current = _uiState.value.editor as? TaskEditorState.TaskForm ?: return
        val nextSubtasks = current.subtasks.mapIndexed { subtaskIndex, subtask ->
            if (subtaskIndex == index) subtask.copy(isCompleted = !subtask.isCompleted) else subtask
        }
        val nextForm = current.copy(subtasks = nextSubtasks)
        _uiState.update { it.copy(editor = nextForm) }
        if (current.mode == EditorMode.View || current.mode == EditorMode.Edit) {
            cancelPendingTaskTextSave()
            persistTaskInPlace(nextForm)
        }
    }
    fun toggleTaskTag(tagId: String) {
        val previousForm = _uiState.value.editor as? TaskEditorState.TaskForm ?: return
        val nextTagIds = previousForm.selectedTagIds.toggle(tagId)
        updateTaskForm { it.copy(selectedTagIds = nextTagIds) }
        previousForm.dailyPlanItem?.let { item ->
            viewModelScope.launch {
                updateDailyPlanItemTag(item.id, nextTagIds.toList())
            }
        }
    }
    fun updateNoteTitle(title: String) = updateNoteForm { it.copy(title = title, error = null) }
    fun updateNoteContent(content: String) = updateNoteForm { it.copy(content = content, error = null) }
    fun updateNoteListId(listId: String) = updateNoteForm { it.copy(listId = listId) }
    fun updateNoteDate(date: LocalDate?) = updateNoteForm { it.copy(date = date) }
    fun updateNoteStartTime(timeMinutes: Int?) = updateNoteForm { it.copy(startTimeMinutes = timeMinutes) }
    fun toggleNoteTag(tagId: String) = updateNoteForm { form ->
        form.copy(selectedTagIds = form.selectedTagIds.toggle(tagId))
    }

    fun togglePin() {
        _uiState.update { state ->
            val nextEditor = when (val editor = state.editor) {
                is TaskEditorState.TaskForm -> editor.copy(isPinned = !editor.isPinned)
                is TaskEditorState.NoteForm -> editor.copy(isPinned = !editor.isPinned)
                null -> null
            }
            if (nextEditor != null) {
                when (nextEditor) {
                    is TaskEditorState.TaskForm -> if (nextEditor.mode == EditorMode.Edit) persistTaskInPlace(nextEditor)
                    is TaskEditorState.NoteForm -> if (nextEditor.mode == EditorMode.Edit) saveNote(nextEditor)
                }
            }
            state.copy(editor = nextEditor)
        }
    }

    fun updateTaskLabel(label: String) = updateTaskForm(saveImmediately = false) { it.copy(label = label) }
    fun updateTaskMetrics(metrics: List<MetricItem>) = updateTaskForm { it.copy(metrics = metrics) }
    fun updateNoteLabel(label: String) = updateNoteForm { it.copy(label = label, error = null) }

    fun saveEditor() {
        flushPendingTaskTextSave()
        val editor = _uiState.value.editor ?: return
        val didSave = when (editor) {
            is TaskEditorState.TaskForm -> if (editor.mode != EditorMode.View) saveTask(editor) else true
            is TaskEditorState.NoteForm -> if (editor.mode != EditorMode.View) saveNote(editor) else true
        }
        if (didSave) {
            _uiState.update { it.copy(editor = null) }
        }
    }

    fun deleteEditorItem() {
        cancelPendingTaskTextSave()
        val editor = _uiState.value.editor ?: return
        viewModelScope.launch {
            when (editor) {
                is TaskEditorState.TaskForm -> editor.taskId?.let { deleteTask(it) }
                is TaskEditorState.NoteForm -> editor.noteId?.let { deleteNote(it) }
            }
            _uiState.update { it.copy(editor = null) }
            sendEvent(UiEvent.ShowSnackbar("Moved to trash"))
        }
    }

    fun permanentlyDeleteCurrentItem() {
        cancelPendingTaskTextSave()
        val editor = _uiState.value.editor ?: return
        val isTrashed = when (editor) {
            is TaskEditorState.TaskForm -> editor.trashedAtMillis != null
            is TaskEditorState.NoteForm -> editor.trashedAtMillis != null
        }
        if (!isTrashed) return
        viewModelScope.launch {
            when (editor) {
                is TaskEditorState.TaskForm -> editor.taskId?.let { permanentlyDeleteTask(it) }
                is TaskEditorState.NoteForm -> editor.noteId?.let { permanentlyDeleteNote(it) }
            }
            _uiState.update { it.copy(editor = null) }
            sendEvent(UiEvent.ShowSnackbar("Deleted permanently"))
        }
    }

    fun completeCurrentItem() {
        flushPendingTaskTextSave()
        val editor = _uiState.value.editor ?: return
        viewModelScope.launch {
            when (editor) {
                is TaskEditorState.TaskForm -> completeTask(editor.taskId ?: return@launch)
                is TaskEditorState.NoteForm -> completeNote(editor.noteId ?: return@launch)
            }
            _uiState.update { it.copy(editor = null) }
            sendEvent(UiEvent.ShowSnackbar("Completed"))
        }
    }

    fun reopenCurrentItem() {
        flushPendingTaskTextSave()
        val editor = _uiState.value.editor ?: return
        viewModelScope.launch {
            when (editor) {
                is TaskEditorState.TaskForm -> updateTaskStatus(editor.taskId ?: return@launch, TaskStatus.Open)
                is TaskEditorState.NoteForm -> updateNoteStatus(editor.noteId ?: return@launch, TaskStatus.Open)
            }
            _uiState.update { it.copy(editor = null) }
            sendEvent(UiEvent.ShowSnackbar("Opened"))
        }
    }

    fun restoreCurrentItem() {
        cancelPendingTaskTextSave()
        val editor = _uiState.value.editor ?: return
        viewModelScope.launch {
            when (editor) {
                is TaskEditorState.TaskForm -> restoreTask(editor.taskId ?: return@launch)
                is TaskEditorState.NoteForm -> restoreNote(editor.noteId ?: return@launch)
            }
            _uiState.update { state ->
                when (val current = state.editor) {
                    is TaskEditorState.TaskForm -> state.copy(editor = current.copy(trashedAtMillis = null))
                    is TaskEditorState.NoteForm -> state.copy(editor = current.copy(trashedAtMillis = null))
                    null -> state
                }.copy(editor = null)
            }
            sendEvent(UiEvent.ShowSnackbar("Restored"))
        }
    }

    fun updateDailyPlanTime(startTimeMinutes: Int?, endTimeMinutes: Int?) = updateTaskDailyPlanItem { item ->
        item.copy(
            startTimeMinutes = startTimeMinutes,
            endTimeMinutes = if ((startTimeMinutes == null) || ((endTimeMinutes != null) && (startTimeMinutes > endTimeMinutes))) null else endTimeMinutes
        )
    }

    fun updateDailyPlanTitle(title: String) = updateTaskDailyPlanItem { it.copy(title = title) }
    fun updateDailyPlanNote(note: String) = updateTaskDailyPlanItem { it.copy(note = note.takeIf { it.isNotBlank() }) }
    fun updateDailyPlanLabel(label: String) = updateTaskDailyPlanItem { it.copy(label = label.takeIf { it.isNotBlank() }) }

    private fun updateTaskDailyPlanItem(transform: (DailyPlanItem) -> DailyPlanItem) {
        val updatedItem = (_uiState.value.editor as? TaskEditorState.TaskForm)
            ?.dailyPlanItem
            ?.let(transform)
            ?: return
        _uiState.update { state ->
            val form = state.editor as? TaskEditorState.TaskForm ?: return@update state
            state.copy(editor = form.copy(dailyPlanItem = updatedItem))
        }
        viewModelScope.launch {
            persistDailyPlanItem(updatedItem)
        }
    }

    private suspend fun persistDailyPlanItem(item: DailyPlanItem) {
        updateDailyPlanItem(
            item.id,
            DailyPlanItemWriteInput(
                date = LocalDate.fromEpochDays(item.dateEpochDays),
                title = item.title,
                note = item.note,
                source = item.source,
                status = item.status,
                startTimeMinutes = item.startTimeMinutes,
                endTimeMinutes = item.endTimeMinutes,
                tagIds = item.tags.map { it.id },
                label = item.label,
                nestedListItemId = item.nestedListItemId
            )
        )
    }

    fun updateDailyPlanStatus(status: DailyPlanItemStatus) {
        val form = _uiState.value.editor as? TaskEditorState.TaskForm ?: return
        val item = form.dailyPlanItem ?: return
        if (item.status == status) return
        val updatedItem = item.copy(status = status)
        _uiState.update { state ->
            val currentForm = state.editor as? TaskEditorState.TaskForm ?: return@update state
            state.copy(editor = currentForm.copy(dailyPlanItem = updatedItem))
        }
        viewModelScope.launch {
            updateDailyPlanItemStatus(item.id, status)
        }
    }

    fun removeDailyPlanItemFromEditor(itemId: String) {
        _uiState.update { state ->
            val form = state.editor as? TaskEditorState.TaskForm ?: return@update state
            if (form.dailyPlanItem?.id != itemId) return@update state
            state.copy(editor = form.copy(dailyPlanItem = null))
        }
    }

    fun updateTaskTime(task: TaskItem, startTimeMinutes: Int, endTimeMinutes: Int) {
        val normalizedStart = startTimeMinutes.coerceIn(0, LastTimelineStartMinute)
        val normalizedEnd = endTimeMinutes.coerceIn(
            normalizedStart + MinimumTimelineDurationMinutes,
            MinutesPerDay
        )
        viewModelScope.launch {
            updateTask(
                task.id,
                task.toWriteInput(
                    startTimeMinutes = normalizedStart,
                    endTimeMinutes = normalizedEnd
                )
            )
        }
    }

    fun updateNoteTime(note: NoteItem, startTimeMinutes: Int) {
        val normalizedStart = startTimeMinutes.coerceIn(0, MinutesPerDay - 30)
        viewModelScope.launch {
            updateNote(
                note.id,
                NoteWriteInput(
                    listId = note.list?.id,
                    title = note.title,
                    content = note.content,
                    status = note.status,
                    date = note.date,
                    startTimeMinutes = normalizedStart,
                    tagIds = note.tags.map { it.id }
                )
            )
        }
    }

    private fun saveTask(form: TaskEditorState.TaskForm): Boolean {
        if (form.name.isBlank()) {
            _uiState.update { state ->
                val current = state.editor as? TaskEditorState.TaskForm ?: return@update state
                // Only update if still same form (by taskId/mode) to avoid clobbering newer edits
                if (current.taskId != form.taskId || current.mode != form.mode) return@update state
                state.copy(editor = current.copy(error = "Task name cannot be empty"))
            }
            return false
        }
        // Clear previous error if now valid
        if (form.error != null) {
            _uiState.update { state ->
                val current = state.editor as? TaskEditorState.TaskForm ?: return@update state
                if (current.taskId != form.taskId || current.mode != form.mode) return@update state
                state.copy(editor = current.copy(error = null))
            }
        }
        val input = form.toWriteInput() ?: return false
        viewModelScope.launch {
            if (form.taskId == null) form.label?.let { settingsRepository.addRecentLabel(it) }
            if (form.mode == EditorMode.Add) {
                val taskId = addTask(input)
                if (form.addToMyDayOnSave) {
                    val task = _uiState.value.board.tasksById[taskId]
                        ?: observeTaskBoard()
                            .mapNotNull { board -> board.tasksById[taskId] }
                            .first()
                    addTaskToDailyPlan(today(), task)
                }
                form.upgradeDailyPlanItemId?.let { planItemId ->
                    linkDailyPlanItemToTask(planItemId, taskId)
                }
            } else {
                updateTask(form.taskId ?: return@launch, input)
            }
        }
        return true
    }

    private fun saveNote(form: TaskEditorState.NoteForm): Boolean {
        if (form.title.isBlank() && form.content.isBlank()) {
            _uiState.update { state ->
                val current = state.editor as? TaskEditorState.NoteForm ?: return@update state
                if (current.noteId != form.noteId || current.mode != form.mode) return@update state
                state.copy(editor = current.copy(error = "Add a note title or content"))
            }
            return false
        }
        if (form.error != null) {
            _uiState.update { state ->
                val current = state.editor as? TaskEditorState.NoteForm ?: return@update state
                if (current.noteId != form.noteId || current.mode != form.mode) return@update state
                state.copy(editor = current.copy(error = null))
            }
        }
        viewModelScope.launch {
            if (form.noteId == null) form.label?.let { settingsRepository.addRecentLabel(it) }
            val input = NoteWriteInput(
                listId = form.listId,
                title = form.title.trim(),
                content = form.content.trim(),
                status = form.status,
                date = form.date,
                startTimeMinutes = form.startTimeMinutes,
                label = form.label,
                isPinned = form.isPinned,
                tagIds = form.selectedTagIds.toList()
            )
            if (form.mode == EditorMode.Add) {
                addNote(input)
            } else {
                updateNote(form.noteId ?: return@launch, input)
            }
        }
        return true
    }

    private fun TaskEditorState.TaskForm.toWriteInput(): TaskWriteInput? {
        if (name.isBlank()) {
            return null
        }
        return TaskWriteInput(
            listId = listId,
            name = name.trim(),
            description = description.trim(),
            status = status,
            priority = priority,
            type = type,
            doDate = doDate,
            startTimeMinutes = startTimeMinutes,
            endTimeMinutes = endTimeMinutes,
            repeatRule = repeatRule,
            label = label,
            isPinned = isPinned,
            subtasks = subtasks
                .map { it.copy(name = it.name.trim()) }
                .filter { it.name.isNotBlank() }
                .map { SubTaskWriteInput(name = it.name, isCompleted = it.isCompleted) },
            tagIds = selectedTagIds.toList(),
            metrics = metrics.filter { it.isValidForSave() }
        )
    }

    private fun TaskItem.toWriteInput(
        startTimeMinutes: Int?,
        endTimeMinutes: Int?
    ): TaskWriteInput {
        return TaskWriteInput(
            listId = list?.id,
            name = name,
            description = description,
            status = status,
            priority = priority,
            type = type,
            doDate = doDate,
            startTimeMinutes = startTimeMinutes,
            endTimeMinutes = endTimeMinutes,
            repeatRule = repeatRule,
            subtasks = subtasks.map { SubTaskWriteInput(name = it.name, isCompleted = it.isCompleted) },
            tagIds = tags.map { it.id },
            metrics = metrics.filter { it.isValidForSave() }
        )
    }

    private fun persistTaskInPlace(form: TaskEditorState.TaskForm) {
        // For in-place edits (e.g. toggles, pin), silently skip if invalid to avoid spamming inline errors
        if (form.name.isBlank()) {
            _uiState.update { state ->
                val current = state.editor as? TaskEditorState.TaskForm ?: return@update state
                if (current.taskId != form.taskId) return@update state
                state.copy(editor = current.copy(error = "Task name cannot be empty"))
            }
            return
        }
        if (form.error != null) {
            _uiState.update { state ->
                val current = state.editor as? TaskEditorState.TaskForm ?: return@update state
                if (current.taskId != form.taskId) return@update state
                state.copy(editor = current.copy(error = null))
            }
        }
        val input = form.toWriteInput() ?: return
        val taskId = form.taskId ?: return
        viewModelScope.launch {
            updateTask(taskId, input)
        }
    }

    private fun updateTaskForm(
        saveImmediately: Boolean = true,
        transform: (TaskEditorState.TaskForm) -> TaskEditorState.TaskForm
    ) {
        var updatedForm: TaskEditorState.TaskForm? = null
        _uiState.update { state ->
            val form = state.editor as? TaskEditorState.TaskForm ?: return@update state
            updatedForm = transform(form)
            state.copy(editor = updatedForm)
        }
        val form = updatedForm ?: return
        if (form.mode != EditorMode.Edit) return
        if (saveImmediately) {
            cancelPendingTaskTextSave()
            saveTask(form)
        } else {
            scheduleTaskTextSave()
        }
    }

    private fun updateNoteForm(transform: (TaskEditorState.NoteForm) -> TaskEditorState.NoteForm) {
        _uiState.update { state ->
            val form = state.editor as? TaskEditorState.NoteForm ?: return@update state
            val updatedForm = transform(form)
            if (form.mode == EditorMode.Edit) saveNote(updatedForm)
            state.copy(editor = updatedForm)
        }
    }

    private fun scheduleTaskTextSave() {
        pendingTaskTextSaveJob?.cancel()
        pendingTaskTextSaveJob = viewModelScope.launch {
            delay(TaskTextSaveDebounceMillis)
            pendingTaskTextSaveJob = null
            saveCurrentTaskForm()
        }
    }

    private fun flushPendingTaskTextSave() {
        val pendingSave = pendingTaskTextSaveJob ?: return
        pendingSave.cancel()
        pendingTaskTextSaveJob = null
        saveCurrentTaskForm()
    }

    private fun cancelPendingTaskTextSave() {
        pendingTaskTextSaveJob?.cancel()
        pendingTaskTextSaveJob = null
    }

    private fun saveCurrentTaskForm() {
        val form = _uiState.value.editor as? TaskEditorState.TaskForm ?: return
        if (form.mode == EditorMode.Edit) saveTask(form)
    }

    private fun editableListId(): String? =
        _uiState.value.selectedListId ?: _uiState.value.board.lists.firstOrNull()?.id

    private fun sendEvent(event: UiEvent) {
        viewModelScope.launch { _events.send(event) }
    }

    private fun TaskUiState.withBoard(board: TaskBoard): TaskUiState {
        val nextListId = selectedListId?.takeIf { selectedId -> board.lists.any { it.id == selectedId } }
        val nextFilterId = options.selectedFilterId?.takeIf { selectedId -> board.filters.any { it.id == selectedId } }
        val nextTagId = selectedTagId?.takeIf { selectedId -> board.tags.any { it.id == selectedId } }
        val nextSelectedTagIds = options.selectedTagIds.filter { tagId -> board.tags.any { it.id == tagId } }.toSet()
        val syncedEditor = when (val current = editor) {
            is TaskEditorState.TaskForm -> {
                val task = current.taskId?.let { board.tasksById[it] }
                if (task != null) {
                    current.copy(
                        createdAtMillis = task.createdAtMillis,
                        updatedAtMillis = task.updatedAtMillis
                    )
                } else {
                    current
                }
            }
            else -> current
        }
        return copy(
            board = board,
            editor = syncedEditor,
            selection = TaskSelectionState(
                selectedListId = nextListId,
                selectedTagId = nextTagId
            ),
            options = options.copy(
                selectedFilterId = nextFilterId,
                selectedTagIds = nextSelectedTagIds
            ),
            isLoading = false
        ).refreshVisibleItems().coerceViewToAvailable()
    }

    private fun TaskUiState.coerceViewToAvailable(): TaskUiState =
        if (selectedView in availableViews) {
            this
        } else {
            copy(options = options.copy(selectedView = TaskWorkspaceView.List))
        }

    private fun TaskUiState.refreshVisibleItems(): TaskUiState {
        val built = visibleItemsBuilder.build(
            board = board,
            selection = selection,
            options = options,
            today = today()
        )
        return copy(
            visibleItems = if (isReorderingList) {
                built.copy(listItems = visibleItems.listItems)
            } else {
                built
            }
        )
    }
}

private fun <T> Set<T>.toggle(value: T): Set<T> =
    if (contains(value)) this - value else this + value

private fun <T> List<T>.move(fromIndex: Int, toIndex: Int): List<T> =
    toMutableList().apply {
        add(toIndex, removeAt(fromIndex))
    }

private fun TaskViewOptionsState.hasSameVisibleItemsAs(other: TaskViewOptionsState): Boolean =
    showCompleted == other.showCompleted &&
        searchText == other.searchText &&
        sortOption == other.sortOption &&
        selectedTagIds == other.selectedTagIds

private const val MinimumTimelineDurationMinutes = 15
private const val LastTimelineStartMinute = MinutesPerDay - MinimumTimelineDurationMinutes
private const val TaskTextSaveDebounceMillis = 600L
