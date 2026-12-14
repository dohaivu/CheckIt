package com.checkit.ui.tasks

import com.checkit.domain.TaskBoard
import com.checkit.domain.TaskItem
import com.checkit.domain.ListItem
import com.checkit.domain.usecase.AddNoteUseCase
import com.checkit.domain.usecase.AddTaskToDailyPlanUseCase
import com.checkit.domain.usecase.AddTaskUseCase
import com.checkit.domain.usecase.CompleteTaskUseCase
import com.checkit.domain.usecase.CompleteNoteUseCase
import com.checkit.domain.usecase.UpdateTaskStatusUseCase
import com.checkit.domain.usecase.UpdateNoteStatusUseCase
import com.checkit.domain.usecase.RestoreNoteUseCase
import com.checkit.domain.usecase.RestoreTaskUseCase
import com.checkit.domain.usecase.DeleteNoteUseCase
import com.checkit.domain.usecase.DeleteTaskUseCase
import com.checkit.domain.usecase.PermanentlyDeleteNoteUseCase
import com.checkit.domain.usecase.PermanentlyDeleteTaskUseCase
import com.checkit.domain.usecase.LinkDailyPlanItemToTaskUseCase
import com.checkit.domain.usecase.GetNoteUseCase
import com.checkit.domain.usecase.GetTaskUseCase
import com.checkit.domain.usecase.MoveNoteUseCase
import com.checkit.domain.usecase.MoveTaskUseCase
import com.checkit.domain.usecase.ObserveDailyPlansUseCase
import com.checkit.domain.usecase.ObserveTaskBoardUseCase
import com.checkit.domain.usecase.ObserveTaskSessionSummaryUseCase
import com.checkit.domain.usecase.SelectTaskBoardItemsUseCase
import com.checkit.domain.usecase.UpdateDailyPlanItemStatusUseCase
import com.checkit.domain.usecase.UpdateDailyPlanItemTagUseCase
import com.checkit.domain.usecase.UpdateDailyPlanItemUseCase
import com.checkit.domain.usecase.UpdateDailyPlanItemTimeUseCase
import com.checkit.domain.usecase.UpdateNoteUseCase
import com.checkit.domain.usecase.UpdateTaskUseCase
import com.checkit.ui.today
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class TaskTimelineViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var repository: FakeCheckItRepository
    private lateinit var viewModel: TaskViewModel

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        val inbox = ListItem(id = "1", title = "Inbox", color = "#2563EB", icon = "Inbox", sortOrder = 0)
        repository = FakeCheckItRepository(initialBoard = TaskBoard(lists = listOf(inbox)))
        viewModel = TaskViewModel(
            observeTaskBoard = ObserveTaskBoardUseCase(repository),
            selectTaskBoardItems = SelectTaskBoardItemsUseCase(),
            getTask = GetTaskUseCase(repository),
            getNote = GetNoteUseCase(repository),
            addTask = AddTaskUseCase(repository),
            addTaskToDailyPlan = AddTaskToDailyPlanUseCase(repository),
            updateTask = UpdateTaskUseCase(repository),
            deleteTask = DeleteTaskUseCase(repository),
            restoreTask = RestoreTaskUseCase(repository),
            permanentlyDeleteTask = PermanentlyDeleteTaskUseCase(repository),
            completeTask = CompleteTaskUseCase(repository),
            completeNote = CompleteNoteUseCase(repository),
            updateTaskStatus = UpdateTaskStatusUseCase(repository),
            updateNoteStatus = UpdateNoteStatusUseCase(repository),
            addNote = AddNoteUseCase(repository),
            updateNote = UpdateNoteUseCase(repository),
            deleteNote = DeleteNoteUseCase(repository),
            restoreNote = RestoreNoteUseCase(repository),
            permanentlyDeleteNote = PermanentlyDeleteNoteUseCase(repository),
            moveTask = MoveTaskUseCase(repository),
            moveNote = MoveNoteUseCase(repository),
            updateDailyPlanItemTime = UpdateDailyPlanItemTimeUseCase(repository),
            updateDailyPlanItemStatus = UpdateDailyPlanItemStatusUseCase(repository),
            updateDailyPlanItemTag = UpdateDailyPlanItemTagUseCase(repository),
            updateDailyPlanItem = UpdateDailyPlanItemUseCase(repository),
            linkDailyPlanItemToTask = LinkDailyPlanItemToTaskUseCase(repository),
            observeTaskSessionSummary = ObserveTaskSessionSummaryUseCase(repository),
            settingsRepository = FakeSettingsRepository()
        )
        dispatcher.scheduler.advanceUntilIdle()
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun openNewTaskAtPrefillsTimelineSlot() = runTest(dispatcher) {
        viewModel.openNewTaskAt(10 * 60 + 15, 11 * 60 + 15)

        val editor = viewModel.uiState.value.editor as TaskEditorState.TaskForm
        assertEquals(EditorMode.Add, editor.mode)
        assertEquals(10 * 60 + 15, editor.startTimeMinutes)
        assertEquals(11 * 60 + 15, editor.endTimeMinutes)
    }

    @Test
    fun updateTaskTimePersistsTimelineMove() = runTest(dispatcher) {
        val task = timedTask()

        viewModel.updateTaskTime(task, 12 * 60, 13 * 60 + 15)
        dispatcher.scheduler.advanceUntilIdle()

        val (taskId, input) = repository.updatedTasks.single()
        assertEquals(task.id, taskId)
        assertEquals(12 * 60, input.startTimeMinutes)
        assertEquals(13 * 60 + 15, input.endTimeMinutes)
    }

    private fun inboxList() = ListItem(
        id = "1",
        title = "Inbox",
        color = "#2563EB",
        icon = "Inbox",
        sortOrder = 0
    )

    private fun timedTask() = TaskItem(
        id = "7",
        list = null,
        name = "Focus",
        startTimeMinutes = 9 * 60,
        endTimeMinutes = 10 * 60,
        sortOrder = 0,
        createdAtMillis = 0L,
        updatedAtMillis = 0L
    )
}
