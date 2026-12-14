package com.checkit.ui.tasks

import com.checkit.data.SettingsRepository
import com.checkit.data.UserSettings
import com.checkit.domain.DailyPlan
import com.checkit.domain.DailyPlanItem
import com.checkit.domain.DailyPlanItemSource
import com.checkit.domain.DailyPlanItemStatus
import com.checkit.domain.DueDatePreset
import com.checkit.domain.ListItem
import com.checkit.domain.TaskBoard
import com.checkit.domain.TaskFilter
import com.checkit.domain.TaskItem
import com.checkit.domain.NoteItem
import com.checkit.domain.TaskPriority
import com.checkit.domain.TagItem
import com.checkit.domain.TaskType
import com.checkit.domain.usecase.AddNoteUseCase
import com.checkit.domain.usecase.AddTaskToDailyPlanUseCase
import com.checkit.domain.usecase.AddTaskUseCase
import com.checkit.domain.usecase.CompleteTaskUseCase
import com.checkit.domain.usecase.CompleteNoteUseCase
import com.checkit.domain.usecase.LinkDailyPlanItemToTaskUseCase
import com.checkit.domain.usecase.GetNoteUseCase
import com.checkit.domain.usecase.GetTaskUseCase
import com.checkit.domain.usecase.UpdateTaskStatusUseCase
import com.checkit.domain.usecase.UpdateNoteStatusUseCase
import com.checkit.domain.usecase.RestoreNoteUseCase
import com.checkit.domain.usecase.RestoreTaskUseCase
import com.checkit.domain.usecase.DeleteNoteUseCase
import com.checkit.domain.usecase.DeleteTaskUseCase
import com.checkit.domain.usecase.PermanentlyDeleteNoteUseCase
import com.checkit.domain.usecase.PermanentlyDeleteTaskUseCase
import com.checkit.domain.usecase.MoveNoteUseCase
import com.checkit.domain.usecase.MoveTaskUseCase
import com.checkit.domain.usecase.ObserveTaskBoardUseCase
import com.checkit.domain.usecase.ObserveTaskSessionSummaryUseCase
import com.checkit.domain.usecase.SelectTaskBoardItemsUseCase
import com.checkit.domain.usecase.UpdateDailyPlanItemStatusUseCase
import com.checkit.domain.usecase.UpdateDailyPlanItemTagUseCase
import com.checkit.domain.usecase.UpdateDailyPlanItemUseCase
import com.checkit.domain.usecase.UpdateDailyPlanItemTimeUseCase
import com.checkit.domain.usecase.UpdateNoteUseCase
import com.checkit.domain.usecase.UpdateTaskUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TaskViewModelViewsTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var repository: FakeCheckItRepository
    private lateinit var viewModel: TaskViewModel

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        val board = TaskBoard(
            lists = listOf(
                ListItem(id = "1", title = "Inbox", color = "#2563EB", icon = "Inbox", sortOrder = 0)
            ),
            filters = listOf(
                todayFilter("1"),
                highPriorityFilter("2"),
                allFilter("0")
            )
        )
        repository = FakeCheckItRepository(initialBoard = board)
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
    fun timelineViewIsAvailableForTodayFilter() = runTest(dispatcher) {
        viewModel.selectFilter("1")
        viewModel.selectView(TaskWorkspaceView.Timeline)

        val state = viewModel.uiState.value
        assertEquals(TaskWorkspaceView.Timeline, state.selectedView)
        assertEquals(1, state.dayLimit)
        assertTrue(TaskWorkspaceView.Timeline in state.availableViews)
    }

    @Test
    fun selectingNonTodayFilterCoercesTimelineBackToList() = runTest(dispatcher) {
        viewModel.selectFilter("1")
        viewModel.selectView(TaskWorkspaceView.Timeline)
        viewModel.selectFilter("2")

        val state = viewModel.uiState.value
        assertNull(state.dayLimit)
        assertEquals(TaskWorkspaceView.List, state.selectedView)
        assertFalse(TaskWorkspaceView.Timeline in state.availableViews)
    }

    @Test
    fun selectingActiveFilterClearsScope() = runTest(dispatcher) {
        viewModel.selectFilter("2")
        viewModel.selectFilter("2")

        val state = viewModel.uiState.value
        assertNull(state.selectedFilterId)
    }

    @Test
    fun selectViewTimelineIsIgnoredWhenFilterIsNotToday() = runTest(dispatcher) {
        viewModel.selectFilter("2")
        viewModel.selectView(TaskWorkspaceView.Timeline)

        val state = viewModel.uiState.value
        assertEquals(TaskWorkspaceView.List, state.selectedView)
    }

    @Test
    fun allFilterExcludesTimelineView() = runTest(dispatcher) {
        viewModel.selectFilter("0")
        viewModel.selectView(TaskWorkspaceView.Timeline)

        val state = viewModel.uiState.value
        assertNull(state.dayLimit)
        assertEquals(TaskWorkspaceView.List, state.selectedView)
        assertFalse(TaskWorkspaceView.Timeline in state.availableViews)
    }

    @Test
    fun filterPersistsWhenSelectingList() = runTest(dispatcher) {
        viewModel.selectFilter("1")
        viewModel.selectView(TaskWorkspaceView.Timeline)
        viewModel.selectList("99")

        val state = viewModel.uiState.value
        assertEquals(1, state.dayLimit)
        assertEquals(TaskWorkspaceView.Timeline, state.selectedView)
        assertEquals("99", state.selectedListId)
    }

    @Test
    fun filterPersistsWhenSelectingTag() = runTest(dispatcher) {
        viewModel.selectFilter("1")
        viewModel.selectView(TaskWorkspaceView.Timeline)
        viewModel.selectTag("7")

        val state = viewModel.uiState.value
        assertEquals(1, state.dayLimit)
        assertEquals(TaskWorkspaceView.Timeline, state.selectedView)
        assertEquals("7", state.selectedTagId)
    }

    @Test
    fun selectListPersistsLastSelectedListId() = runTest(dispatcher) {
        val fakeSettings = FakeSettingsRepository()
        val board = TaskBoard(
            lists = listOf(ListItem(id = "42", title = "List 42", color = "#123456", icon = "List", sortOrder = 0))
        )
        val testViewModel = createViewModel(board, fakeSettings)
        dispatcher.scheduler.advanceUntilIdle()

        testViewModel.selectList("42")
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals("42", fakeSettings.currentSettings().lastSelectedListId)
    }

    @Test
    fun initializationRestoresLastSelectedListId() = runTest(dispatcher) {
        val initialSettings = UserSettings(lastSelectedListId = "100")
        val fakeSettings = FakeSettingsRepository(initialSettings)
        val board = TaskBoard(
            lists = listOf(ListItem(id = "100", title = "List 100", color = "#123456", icon = "List", sortOrder = 0))
        )
        val testViewModel = createViewModel(board, fakeSettings)
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals("100", testViewModel.uiState.value.selectedListId)
    }

    @Test
    fun titleSortBuildsUnifiedTaskAndNoteListOrder() = runTest(dispatcher) {
        val inbox = ListItem(id = "1", title = "Inbox", color = "#2563EB", icon = "Inbox", sortOrder = 0)
        viewModel = createViewModel(
            TaskBoard(
                lists = listOf(inbox),
                tasks = listOf(
                    task(id = "1", list = inbox, name = "Bravo"),
                    task(id = "2", list = inbox, name = "Delta")
                ),
                notes = listOf(
                    note(id = "3", list = inbox, title = "Alpha"),
                    note(id = "4", list = inbox, title = "Charlie")
                )
            )
        )
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.selectSortOption(TaskSortOption.Title)

        val labels = viewModel.uiState.value.visibleListItems.map { entry ->
            when (entry) {
                is TaskListEntry.Task -> "task:${entry.item.name}"
                is TaskListEntry.Note -> "note:${entry.item.title}"
                is TaskListEntry.SectionHeader -> "section:${entry.section?.title}"
                is TaskListEntry.PinnedHeader -> "pinned"
            }
        }
        assertEquals(listOf("note:Alpha", "task:Bravo", "note:Charlie", "task:Delta"), labels)
    }

    @Test
    fun searchFiltersTasksAndNotesByTitleAndBody() = runTest(dispatcher) {
        val inbox = ListItem(id = "1", title = "Inbox", color = "#2563EB", icon = "Inbox", sortOrder = 0)
        viewModel = createViewModel(
            TaskBoard(
                lists = listOf(inbox),
                tasks = listOf(
                    task(id = "1", list = inbox, name = "Budget", description = "Quarterly planning"),
                    task(id = "2", list = inbox, name = "Groceries", description = "Milk")
                ),
                notes = listOf(
                    note(id = "3", list = inbox, title = "Ideas", content = "Quarterly roadmap"),
                    note(id = "4", list = inbox, title = "Receipt", content = "Coffee")
                )
            )
        )
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.updateSearchText("quarter")

        val labels = viewModel.uiState.value.visibleListItems.map { entry ->
            when (entry) {
                is TaskListEntry.Task -> "task:${entry.item.name}"
                is TaskListEntry.Note -> "note:${entry.item.title}"
                is TaskListEntry.SectionHeader -> "section:${entry.section?.title}"
                is TaskListEntry.PinnedHeader -> "pinned"
            }
        }
        assertEquals(listOf("task:Budget", "note:Ideas"), labels)
    }

    @Test
    fun moveListItemPreviewsOrderWithoutPersistingUntilCommit() = runTest(dispatcher) {
        val inbox = ListItem(id = "1", title = "Inbox", color = "#2563EB", icon = "Inbox", sortOrder = 0)
        viewModel = createViewModel(
            TaskBoard(
                lists = listOf(inbox),
                tasks = listOf(
                    task(id = "1", list = inbox, name = "First", sortOrder = 0),
                    task(id = "2", list = inbox, name = "Second", sortOrder = 1)
                )
            )
        )
        dispatcher.scheduler.advanceUntilIdle()
        viewModel.selectList("1")

        viewModel.moveListItem(0, 1)
        dispatcher.scheduler.advanceUntilIdle()

        val previewIds = viewModel.uiState.value.visibleListItems.mapNotNull { entry ->
            (entry as? TaskListEntry.Task)?.item?.id
        }
        assertEquals(listOf("2", "1"), previewIds)
        assertEquals(0, repository.currentBoard.tasks.first { it.id == "1" }.sortOrder)
        assertEquals(1, repository.currentBoard.tasks.first { it.id == "2" }.sortOrder)

        viewModel.commitMovedListItems()
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(1, repository.currentBoard.tasks.first { it.id == "1" }.sortOrder)
        assertEquals(0, repository.currentBoard.tasks.first { it.id == "2" }.sortOrder)
    }

    @Test
    fun habitsViewShowsOnlyHabitTasks() = runTest(dispatcher) {
        val inbox = ListItem(id = "1", title = "Inbox", color = "#2563EB", icon = "Inbox", sortOrder = 0)
        viewModel = createViewModel(
            TaskBoard(
                lists = listOf(inbox),
                tasks = listOf(
                    task(id = "1", list = inbox, name = "Read"),
                    task(id = "2", list = inbox, name = "Meditate", type = TaskType.Habit),
                    task(id = "3", list = inbox, name = "Write")
                )
            )
        )
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.selectView(TaskWorkspaceView.Habits)

        val state = viewModel.uiState.value
        assertEquals(listOf("Meditate"), state.visibleTasks.map { it.name })
        assertTrue(state.visibleNotes.isEmpty())
    }

    @Test
    fun togglingTaskTagAlsoUpdatesDailyPlanItemTags() = runTest(dispatcher) {
        val inbox = ListItem(id = "1", title = "Inbox", color = "#2563EB", icon = "Inbox", sortOrder = 0)
        val workTag = TagItem(id = "1", name = "Work", color = "#DC2626", sortOrder = 0)
        val homeTag = TagItem(id = "2", name = "Home", color = "#0891B2", sortOrder = 1)
        val item = task(id = "5", list = inbox, name = "Gym", tags = listOf(workTag))
        viewModel = createViewModel(
            TaskBoard(
                lists = listOf(inbox),
                tags = listOf(workTag, homeTag),
                tasks = listOf(item)
            )
        )
        val today = LocalDate(2026, 6, 14)
        repository.setDailyPlans(
            listOf(
                DailyPlan(
                    date = today,
                    items = listOf(
                        DailyPlanItem(
                            id = "10",
                            dateEpochDays = today.toEpochDays().toInt(),
                            taskId = item.id,
                            title = "Gym",
                            source = DailyPlanItemSource.ExistingTask,
                            status = DailyPlanItemStatus.Planned,
                            tags = listOf(workTag),
                            sortOrder = 0,
                            addedAtMillis = 0L
                        )
                    )
                )
            )
        )
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.openTask(item, repository.dailyPlanForDate(today)?.items?.first())
        viewModel.toggleTaskTag(homeTag.id)
        dispatcher.scheduler.advanceUntilIdle()

        val updatedItem = repository.dailyPlanForDate(today)?.items?.first()
        assertEquals(setOf(workTag.id, homeTag.id), updatedItem?.tags?.map { it.id }?.toSet())
    }

    @Test
    fun editorSummaryCountsDoneSessionsAcrossAllDatesForTask() = runTest(dispatcher) {
        val inbox = ListItem(id = "1", title = "Inbox", color = "#2563EB", icon = "Inbox", sortOrder = 0)
        viewModel = createViewModel(
            TaskBoard(
                lists = listOf(inbox),
                tasks = listOf(task(id = "1", list = inbox, name = "Write report"))
            )
        )
        dispatcher.scheduler.advanceUntilIdle()

        val older = LocalDate(2026, 6, 1)
        val newer = LocalDate(2026, 6, 2)
        repository.setDailyPlans(
            listOf(
                DailyPlan(
                    date = older,
                    items = listOf(
                        planItem("1", older, "1", DailyPlanItemStatus.Done, 600, 660),
                        planItem("2", older, "1", DailyPlanItemStatus.Planned, 700, 760)
                    )
                ),
                DailyPlan(
                    date = newer,
                    items = listOf(
                        planItem("3", newer, "1", DailyPlanItemStatus.Done, 300, 345),
                        planItem("4", newer, "2", DailyPlanItemStatus.Done, 0, 60),
                        planItem("5", newer, null, DailyPlanItemStatus.Done, 0, 60)
                    )
                )
            )
        )
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.openTask("1")
        dispatcher.scheduler.advanceUntilIdle()

        val form = viewModel.uiState.value.editor as TaskEditorState.TaskForm
        val summary = assertNotNull(form.sessionSummary)
        assertEquals(2, summary.doneSessions)
        assertEquals(105, summary.totalMinutes)
    }

    @Test
    fun editorSummaryCountsUntimedSessionsAndUpdatesWhenTimesChange() = runTest(dispatcher) {
        val inbox = ListItem(id = "1", title = "Inbox", color = "#2563EB", icon = "Inbox", sortOrder = 0)
        viewModel = createViewModel(
            TaskBoard(
                lists = listOf(inbox),
                tasks = listOf(task(id = "1", list = inbox, name = "Write report"))
            )
        )
        dispatcher.scheduler.advanceUntilIdle()

        val date = LocalDate(2026, 6, 3)
        repository.setDailyPlans(
            listOf(
                DailyPlan(
                    date = date,
                    items = listOf(
                        planItem("1", date, "1", DailyPlanItemStatus.Done, null, null)
                    )
                )
            )
        )
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.openTask("1")
        dispatcher.scheduler.advanceUntilIdle()

        val initial = assertNotNull((viewModel.uiState.value.editor as TaskEditorState.TaskForm).sessionSummary)
        assertEquals(1, initial.doneSessions)
        assertEquals(0, initial.totalMinutes)

        repository.setDailyPlans(
            listOf(
                DailyPlan(
                    date = date,
                    items = listOf(
                        planItem("1", date, "1", DailyPlanItemStatus.Done, 600, 630)
                    )
                )
            )
        )
        dispatcher.scheduler.advanceUntilIdle()

        val updated = assertNotNull((viewModel.uiState.value.editor as TaskEditorState.TaskForm).sessionSummary)
        assertEquals(1, updated.doneSessions)
        assertEquals(30, updated.totalMinutes)
    }

    @Test
    fun permanentlyDeleteCurrentItemRemovesOnlyTrashedTask() = runTest(dispatcher) {
        val inbox = ListItem(id = "1", title = "Inbox", color = "#2563EB", icon = "Inbox", sortOrder = 0)
        viewModel = createViewModel(
            TaskBoard(
                lists = listOf(inbox),
                tasks = listOf(
                    task(id = "1", list = inbox, name = "Trashed").copy(trashedAtMillis = 1L),
                    task(id = "2", list = inbox, name = "Active")
                )
            )
        )
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.openTask("1")
        dispatcher.scheduler.advanceUntilIdle()
        viewModel.permanentlyDeleteCurrentItem()
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(listOf("1"), repository.permanentlyDeletedTasks)
        assertNull(viewModel.uiState.value.editor)
        assertEquals(listOf("2"), repository.currentBoard.tasks.map { it.id })
    }

    @Test
    fun permanentlyDeleteCurrentItemIgnoresActiveTask() = runTest(dispatcher) {
        val inbox = ListItem(id = "1", title = "Inbox", color = "#2563EB", icon = "Inbox", sortOrder = 0)
        viewModel = createViewModel(
            TaskBoard(
                lists = listOf(inbox),
                tasks = listOf(task(id = "1", list = inbox, name = "Active"))
            )
        )
        dispatcher.scheduler.advanceUntilIdle()

        viewModel.openTask("1")
        dispatcher.scheduler.advanceUntilIdle()
        viewModel.permanentlyDeleteCurrentItem()
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(repository.permanentlyDeletedTasks.isEmpty())
        assertNotNull(viewModel.uiState.value.editor)
        assertEquals(listOf("1"), repository.currentBoard.tasks.map { it.id })
    }

    private fun createViewModel(
        board: TaskBoard,
        settingsRepository: SettingsRepository = FakeSettingsRepository()
    ): TaskViewModel {
        repository = FakeCheckItRepository(initialBoard = board)
        return TaskViewModel(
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
            settingsRepository = settingsRepository
        )
    }

    private fun planItem(
        id: String,
        date: LocalDate,
        taskId: String?,
        status: DailyPlanItemStatus,
        startTimeMinutes: Int? = null,
        endTimeMinutes: Int? = null
    ) = DailyPlanItem(
        id = id,
        dateEpochDays = date.toEpochDays().toInt(),
        taskId = taskId,
        title = "Session $id",
        source = if (taskId == null) DailyPlanItemSource.MyDayNote else DailyPlanItemSource.MyDayTask,
        status = status,
        sortOrder = id.toIntOrNull() ?: 0,
        startTimeMinutes = startTimeMinutes,
        endTimeMinutes = endTimeMinutes,
        addedAtMillis = 0L
    )

    private fun task(
        id: String,
        list: ListItem,
        name: String,
        description: String = "",
        type: TaskType = TaskType.Task,
        tags: List<TagItem> = emptyList(),
        sortOrder: Int = id.toInt()
    ) = TaskItem(
        id = id,
        list = list,
        name = name,
        description = description,
        type = type,
        tags = tags,
        sortOrder = sortOrder,
        createdAtMillis = 0L,
        updatedAtMillis = 0L
    )

    private fun note(
        id: String,
        list: ListItem,
        title: String,
        content: String = ""
    ) = NoteItem(
        id = id,
        list = list,
        title = title,
        content = content,
        date = LocalDate(2026, 6, 14),
        createdAtMillis = 0L,
        editedAtMillis = 0L,
        sortOrder = id.toInt()
    )

    private fun todayFilter(id: String = "1") = TaskFilter(
        id = id,
        name = "Today",
        icon = "Today",
        color = "#2563EB",
        dueDatePreset = DueDatePreset.Today,
        sortOrder = 0
    )

    private fun allFilter(id: String = "") = TaskFilter(
        id = id,
        name = "All",
        icon = "AllInclusive",
        color = "#475569",
        sortOrder = -1
    )

    private fun highPriorityFilter(id: String = "2") = TaskFilter(
        id = id,
        name = "High priority",
        icon = "PriorityHigh",
        color = "#DC2626",
        priority = TaskPriority.High,
        sortOrder = 2
    )
}
