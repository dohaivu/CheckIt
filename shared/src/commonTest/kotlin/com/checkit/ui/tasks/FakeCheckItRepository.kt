package com.checkit.ui.tasks

import com.checkit.data.CheckItRepository
import kotlin.uuid.Uuid
import com.checkit.data.DailyPlanItemTimeUpdate
import com.checkit.data.DailyPlanItemWriteInput
import com.checkit.domain.reflect.PeriodGoalHistoryItem
import com.checkit.data.JournalEntryWriteInput
import com.checkit.data.ListWriteInput
import com.checkit.data.NoteWriteInput
import com.checkit.data.TagWriteInput
import com.checkit.data.TaskWriteInput
import com.checkit.domain.MetricItem
import com.checkit.domain.DailyPlan
import com.checkit.domain.DailyPlanItem
import com.checkit.domain.DailyPlanItemSource
import com.checkit.domain.DailyPlanItemStatus
import com.checkit.domain.reflect.DailyReflectStat
import com.checkit.domain.reflect.DailyTagRollup
import com.checkit.domain.dailyplan.DayCloseCommitResult
import com.checkit.domain.dailyplan.TaskSessionSummary
import com.checkit.domain.reflect.DoneItemSummary
import com.checkit.domain.reflect.HabitDailyRollup
import com.checkit.domain.JournalEntry
import com.checkit.domain.ListItem
import com.checkit.domain.nested.MetricRollupPolicy
import com.checkit.domain.nested.NestedColorToken
import com.checkit.domain.nested.NestedDocument
import com.checkit.domain.nested.NestedDocumentTree
import com.checkit.domain.nested.NestedItemMove
import com.checkit.domain.nested.NestedItemStyle
import com.checkit.domain.nested.NestedListItem

import com.checkit.domain.nested.NestedTextSize
import com.checkit.domain.nested.NestedTextStyle
import com.checkit.domain.NoteItem
import com.checkit.domain.reflect.PeriodGoal
import com.checkit.domain.reflect.Period

import com.checkit.domain.SubTaskItem
import com.checkit.domain.TagItem
import com.checkit.domain.TaskBoard
import com.checkit.domain.TaskItem
import com.checkit.domain.TaskPriority
import com.checkit.domain.TaskStatus
import com.checkit.domain.TaskType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import androidx.paging.PagingSource
import androidx.paging.PagingState
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

class FakeCheckItRepository(initialBoard: TaskBoard = TaskBoard()) : CheckItRepository {
    private val boardFlow = MutableStateFlow(initialBoard)
    val addedLists = mutableListOf<ListWriteInput>()
    val updatedLists = mutableListOf<Pair<String, ListWriteInput>>()
    val deletedLists = mutableListOf<String>()
    val addedTags = mutableListOf<TagWriteInput>()
    val updatedTags = mutableListOf<Pair<String, TagWriteInput>>()
    val updatedTagSortOrders = mutableListOf<Pair<String, Int>>()
    val deletedTags = mutableListOf<String>()
    val addedTasks = mutableListOf<TaskWriteInput>()
    val updatedTasks = mutableListOf<Pair<String, TaskWriteInput>>()
    val deletedTasks = mutableListOf<String>()
    val trashedTasks = mutableListOf<String>()
    val permanentlyDeletedTasks = mutableListOf<String>()
    val permanentlyDeletedNotes = mutableListOf<String>()
    val addedDailyPlanTasks = mutableListOf<Pair<LocalDate, TaskItem>>()
    val addedManualDailyPlanItems = mutableListOf<DailyPlanItemWriteInput>()
    val updatedDailyPlanItems = mutableListOf<Pair<String, DailyPlanItemWriteInput>>()
    val updatedDailyPlanItemTimes = mutableListOf<Triple<String, Int?, Int?>>()
    val deletedDailyPlanItemIds = mutableListOf<String>()
    val linkedDailyPlanItemTaskIds = mutableListOf<Pair<String, String>>()
    
    val addedSections = mutableListOf<Triple<String, String, String>>()
    val updatedSections = mutableListOf<com.checkit.domain.ListSection>()
    val deletedSections = mutableListOf<String>()
    
    val currentBoard: TaskBoard get() = boardFlow.value
    
    private var nextListId: Long = 100
    private var nextTagId: Long = 200
    private var nextTaskId: Long = 300
    private var nextDailyPlanItemId: Long = 400
    private var nextSectionId: Long = 600

    val lastAssignedTagId: String get() = (nextTagId - 1).toString()
    val lastAssignedTaskId: String get() = (nextTaskId - 1).toString()
    val lastAssignedDailyPlanItemId: String get() = (nextDailyPlanItemId - 1).toString()

    private val dailyPlansFlow = MutableStateFlow<List<DailyPlan>>(emptyList())

    /** Counts daily-plan query subscriptions; used to verify reload gating. */
    var dailyPlansSubscriptions = 0
        private set
    val copiedDailyPlanItems = mutableListOf<DailyPlanItem>()
    val statusUpdates = mutableListOf<Pair<String, DailyPlanItemStatus>>()
    val markedHandledItemIds = mutableListOf<String>()
    private val periodGoalsFlow = MutableStateFlow<List<PeriodGoal>>(emptyList())

    private val journalEntriesFlow = MutableStateFlow<List<JournalEntry>>(emptyList())
    val addedJournalEntries = mutableListOf<JournalEntryWriteInput>()
    val updatedJournalEntries = mutableListOf<Pair<String, JournalEntryWriteInput>>()
    val deletedJournalEntryIds = mutableListOf<String>()
    private var nextJournalEntryId: Long = 500

    override fun observeTaskBoard(onlyOpen: Boolean): Flow<TaskBoard> = boardFlow.map { board ->
        if (onlyOpen) {
            board.copy(
                tasks = board.tasks.filter { it.status == TaskStatus.Open && !it.isTrashed },
                notes = board.notes.filter { it.status == TaskStatus.Open && !it.isTrashed }
            )
        } else {
            board
        }
    }

    override fun observeTagUsageCounts(): Flow<Map<String, Int>> = boardFlow.map { board ->
        val counts = mutableMapOf<String, Int>()
        board.tasks.filter { !it.isTrashed }.forEach { task ->
            task.tags.forEach { tag -> counts[tag.id] = (counts[tag.id] ?: 0) + 1 }
        }
        board.notes.filter { !it.isTrashed }.forEach { note ->
            note.tags.forEach { tag -> counts[tag.id] = (counts[tag.id] ?: 0) + 1 }
        }
        dailyPlansFlow.value.forEach { plan ->
            plan.items.forEach { item ->
                item.tags.forEach { tag -> counts[tag.id] = (counts[tag.id] ?: 0) + 1 }
            }
        }
        journalEntriesFlow.value.forEach { entry ->
            entry.tags.forEach { tag -> counts[tag.id] = (counts[tag.id] ?: 0) + 1 }
        }
        counts
    }

    override fun observeTasksForDate(date: LocalDate): Flow<List<TaskItem>> = boardFlow.map { board ->
        board.tasks.filter { it.doDate == date && !it.isTrashed && it.status != TaskStatus.Completed }
    }

    override fun observeWorkingTasks(date: LocalDate): Flow<List<TaskItem>> = boardFlow.map { board ->
        board.tasks.filter { 
            !it.isTrashed && (it.doDate == date || it.status == TaskStatus.Open || it.completedDate == date)
        }
    }

    override fun observeNotesForDate(date: LocalDate): Flow<List<NoteItem>> = boardFlow.map { board ->
        board.notes.filter { it.date == date && !it.isTrashed && it.status != TaskStatus.Completed }
    }

    override fun observeTasksInRange(startDate: LocalDate, endDateInclusive: LocalDate): Flow<List<TaskItem>> =
        boardFlow.map { board ->
            board.tasks.filter { task ->
                !task.isTrashed && task.status != TaskStatus.Completed &&
                    task.doDate?.let { it >= startDate && it <= endDateInclusive } == true
            }
        }

    override fun observeNotesInRange(startDate: LocalDate, endDateInclusive: LocalDate): Flow<List<NoteItem>> =
        boardFlow.map { board ->
            board.notes.filter { note ->
                !note.isTrashed && note.status != TaskStatus.Completed &&
                    note.date?.let { it >= startDate && it <= endDateInclusive } == true
            }
        }

    override suspend fun getTask(taskId: String): TaskItem? = 
        boardFlow.value.tasks.find { it.id == taskId }

    override suspend fun getNote(noteId: String): NoteItem? = 
        boardFlow.value.notes.find { it.id == noteId }

    override fun observeDailyPlans(startDate: LocalDate?, endDate: LocalDate?): Flow<List<DailyPlan>> =
        dailyPlansFlow.onStart { dailyPlansSubscriptions++ }.map { plans ->
            if (startDate != null && endDate != null) {
                plans.filter { it.date in startDate..endDate }
            } else {
                plans
            }
        }

    override fun observeTaskSessionSummary(taskId: String): Flow<TaskSessionSummary> =
        dailyPlansFlow.map { plans ->
            val doneItems = plans
                .flatMap { it.items }
                .filter { it.taskId == taskId && it.status == DailyPlanItemStatus.Done }
            TaskSessionSummary(
                doneSessions = doneItems.size,
                totalMinutes = doneItems.sumOf { it.workMinutes() }
            )
        }

    override fun observeJournalEntries(): Flow<List<JournalEntry>> = journalEntriesFlow

    fun setJournalEntries(entries: List<JournalEntry>) {
        journalEntriesFlow.value = entries
    }

    override suspend fun addJournalEntry(input: JournalEntryWriteInput): String {
        val id = (nextJournalEntryId++).toString()
        addedJournalEntries.add(input)
        val entry = JournalEntry(
            id = id,
            dateEpochDays = input.date.toEpochDays().toInt(),
            label = input.label,
            content = input.content,
            moods = input.moods,
            tags = input.tagIds.mapNotNull { tagId -> currentBoard.tags.find { it.id == tagId } },
            createdTimeMinutes = 0
        )
        journalEntriesFlow.update { it + entry }
        return id
    }

    fun currentJournalEntry(id: String) = journalEntriesFlow.value.find { it.id == id }

    override suspend fun updateJournalEntry(entryId: String, input: JournalEntryWriteInput) {
        updatedJournalEntries.add(entryId to input)
        journalEntriesFlow.update { list ->
            list.map { entry ->
                if (entry.id == entryId) {
                    entry.copy(
                        label = input.label,
                        content = input.content,
                        moods = input.moods,
                        tags = input.tagIds.mapNotNull { tagId -> currentBoard.tags.find { it.id == tagId } }
                    )
                } else entry
            }
        }
    }

    override suspend fun deleteJournalEntry(entryId: String) {
        deletedJournalEntryIds.add(entryId)
        journalEntriesFlow.update { it.filter { entry -> entry.id != entryId } }
    }

    fun setDailyPlans(plans: List<DailyPlan>) {
        dailyPlansFlow.value = plans
    }

    fun setDayGoals(goals: List<PeriodGoal>) {
        periodGoalsFlow.value = goals
    }

    override suspend fun addList(input: ListWriteInput): String {
        val id = (nextListId++).toString()
        addedLists.add(input)
        val newList = ListItem(id, input.title, input.icon, input.color, 0)
        boardFlow.update { it.copy(lists = it.lists + newList) }
        return id
    }

    override suspend fun updateList(listId: String, input: ListWriteInput) {
        updatedLists.add(listId to input)
        boardFlow.update { board ->
            board.copy(lists = board.lists.map { if (it.id == listId) it.copy(title = input.title, icon = input.icon, color = input.color) else it })
        }
    }

    override suspend fun deleteList(listId: String) {
        deletedLists.add(listId)
        val inbox = currentBoard.lists.find { it.title == "Inbox" } ?: currentBoard.lists.firstOrNull { it.id != listId }
        boardFlow.update { board ->
            board.copy(
                lists = board.lists.filter { it.id != listId },
                tasks = board.tasks.map { if (it.list?.id == listId) it.copy(list = inbox) else it },
                notes = board.notes.map { if (it.list?.id == listId) it.copy(list = inbox) else it }
            )
        }
    }

    override suspend fun addTag(input: TagWriteInput): String {
        val id = (nextTagId++).toString()
        addedTags.add(input)
        val newTag = TagItem(id, input.name, input.color, 0)
        boardFlow.update { it.copy(tags = it.tags + newTag) }
        return id
    }

    override suspend fun updateTag(tagId: String, input: TagWriteInput) {
        updatedTags.add(tagId to input)
        boardFlow.update { board ->
            board.copy(tags = board.tags.map { if (it.id == tagId) it.copy(name = input.name, color = input.color) else it })
        }
    }

    override suspend fun updateTagSortOrder(tagId: String, sortOrder: Int) {
        updatedTagSortOrders.add(tagId to sortOrder)
        boardFlow.update { board ->
            board.copy(tags = board.tags.map { if (it.id == tagId) it.copy(sortOrder = sortOrder) else it })
        }
    }

    override suspend fun deleteTag(tagId: String) {
        deletedTags.add(tagId)
        boardFlow.update { board ->
            board.copy(
                tags = board.tags.filter { it.id != tagId },
                tasks = board.tasks.map { it.copy(tags = it.tags.filter { t -> t.id != tagId }) },
                notes = board.notes.map { it.copy(tags = it.tags.filter { t -> t.id != tagId }) }
            )
        }
    }

    override suspend fun isTagNameTaken(name: String, excludeTagId: String?): Boolean =
        currentBoard.tags.any { it.name == name && it.id != excludeTagId }

    override suspend fun addTask(input: TaskWriteInput): String {
        val id = (nextTaskId++).toString()
        addedTasks.add(input)
        val newTask = TaskItem(
            id = id,
            list = input.listId?.let { lid -> currentBoard.lists.find { it.id == lid } },
            name = input.name,
            description = input.description,
            subtasks = input.subtasks.mapIndexed { i, s -> SubTaskItem(i.toString(), id, s.name, s.isCompleted, i) },
            status = input.status,
            priority = input.priority,
            type = input.type,
            tags = input.tagIds.mapNotNull { tid -> currentBoard.tags.find { it.id == tid } },
            doDate = input.doDate,
            startTimeMinutes = input.startTimeMinutes,
            endTimeMinutes = input.endTimeMinutes,
            repeatRule = input.repeatRule,
            metrics = input.metrics,
            sortOrder = 0,
            createdAtMillis = 0L,
            updatedAtMillis = 0L
        )
        boardFlow.update { it.copy(tasks = it.tasks + newTask) }
        return id
    }

    override suspend fun updateTask(taskId: String, input: TaskWriteInput) {
        updatedTasks.add(taskId to input)
        boardFlow.update { board ->
            board.copy(tasks = board.tasks.map {
                if (it.id == taskId) {
                    it.copy(
                        list = input.listId?.let { lid -> board.lists.find { it.id == lid } },
                        name = input.name,
                        description = input.description,
                        subtasks = input.subtasks.mapIndexed { i, s -> SubTaskItem(i.toString(), taskId, s.name, s.isCompleted, i) },
                        status = input.status,
                        priority = input.priority,
                        type = input.type,
                        tags = input.tagIds.mapNotNull { tid -> board.tags.find { it.id == tid } },
                        doDate = input.doDate,
                        startTimeMinutes = input.startTimeMinutes,
                        endTimeMinutes = input.endTimeMinutes,
                        repeatRule = input.repeatRule,
                        metrics = input.metrics
                    )
                } else it
            })
        }
    }

    override suspend fun trashTask(taskId: String) {
        trashedTasks.add(taskId)
        boardFlow.update { board ->
            board.copy(tasks = board.tasks.map { if (it.id == taskId) it.copy(trashedAtMillis = 1L) else it })
        }
    }

    override suspend fun restoreTask(taskId: String) {
        boardFlow.update { board ->
            board.copy(tasks = board.tasks.map { if (it.id == taskId) it.copy(trashedAtMillis = null) else it })
        }
    }

    override suspend fun permanentlyDeleteTask(taskId: String) {
        permanentlyDeletedTasks.add(taskId)
        boardFlow.update { board ->
            board.copy(
                tasks = board.tasks.filterNot { it.id == taskId && it.isTrashed }
            )
        }
    }

    override suspend fun completeTask(taskId: String) {
        boardFlow.update { board ->
            board.copy(tasks = board.tasks.map { if (it.id == taskId) it.copy(status = TaskStatus.Completed) else it })
        }
    }

    override suspend fun updateTaskStatus(taskId: String, status: TaskStatus) {
        boardFlow.update { board ->
            board.copy(tasks = board.tasks.map { if (it.id == taskId) it.copy(status = status) else it })
        }
    }

    override suspend fun addTaskToDailyPlan(date: LocalDate, task: TaskItem): String {
        val id = (nextDailyPlanItemId++).toString()
        addedDailyPlanTasks.add(date to task)
        val newItem = DailyPlanItem(
            id = id,
            dateEpochDays = date.toEpochDays().toInt(),
            taskId = task.id,
            title = task.name,
            source = DailyPlanItemSource.ExistingTask,
            status = DailyPlanItemStatus.Planned,
            sortOrder = 0,
            addedAtMillis = 0L,
            tags = task.tags,
            isHabit = task.type == TaskType.Habit
        )
        dailyPlansFlow.update { list ->
            val existing = list.find { it.date == date }
            if (existing != null) {
                list.map { if (it.date == date) it.copy(items = it.items + newItem) else it }
            } else {
                list + DailyPlan(date, listOf(newItem))
            }
        }
        return id
    }

    override suspend fun addDailyPlanItem(
        date: LocalDate,
        title: String,
        note: String?,
        startTimeMinutes: Int?,
        endTimeMinutes: Int?,
        source: DailyPlanItemSource,
        status: DailyPlanItemStatus,
        tagIds: List<String>,
        label: String?,
        taskId: String?,
        nestedListItemId: String?,
        carriedFromItemId: String?
    ): String {
        val id = (nextDailyPlanItemId++).toString()
        val input = DailyPlanItemWriteInput(date, title, note, source, status, startTimeMinutes, endTimeMinutes, tagIds, label, nestedListItemId)
        addedManualDailyPlanItems.add(input)
        val newItem = DailyPlanItem(
            id = id,
            dateEpochDays = date.toEpochDays().toInt(),
            taskId = taskId,
            nestedListItemId = nestedListItemId,
            title = title,
            note = note,
            source = source,
            status = status,
            sortOrder = 0,
            label = label,
            startTimeMinutes = startTimeMinutes,
            endTimeMinutes = endTimeMinutes,
            addedAtMillis = 0L,
            tags = tagIds.mapNotNull { tid -> currentBoard.tags.find { it.id == tid } },
            carriedFromItemId = carriedFromItemId
        )
        dailyPlansFlow.update { list ->
            val existingPlan = list.find { it.date == date }
            if (existingPlan != null) {
                list.map { if (it.date == date) it.copy(items = it.items + newItem) else it }
            } else {
                list + DailyPlan(date, listOf(newItem))
            }
        }
        return id
    }

    override suspend fun updateDailyPlanItemTime(itemId: String, startTimeMinutes: Int?, endTimeMinutes: Int?) {
        updatedDailyPlanItemTimes.add(Triple(itemId, startTimeMinutes, endTimeMinutes))
        dailyPlansFlow.update { list ->
            list.map { plan ->
                plan.copy(items = plan.items.map { if (it.id == itemId) it.copy(startTimeMinutes = startTimeMinutes, endTimeMinutes = endTimeMinutes) else it })
            }
        }
    }

    override suspend fun updateDailyPlanItemTimes(updates: List<DailyPlanItemTimeUpdate>) {
        updates.forEach { update -> updateDailyPlanItemTime(update.itemId, update.startTimeMinutes, update.endTimeMinutes) }
    }

    override suspend fun updateDailyPlanItemStatus(itemId: String, status: DailyPlanItemStatus) {
        statusUpdates.add(itemId to status)
        dailyPlansFlow.update { list ->
            list.map { plan ->
                plan.copy(items = plan.items.map { if (it.id == itemId) it.copy(status = status, completedAtMillis = if (status == DailyPlanItemStatus.Done) 1L else null) else it })
            }
        }
    }

    override suspend fun updateDailyPlanItemsStatus(itemIds: List<String>, status: DailyPlanItemStatus) {
        itemIds.forEach { updateDailyPlanItemStatus(it, status) }
    }

    override suspend fun updateDailyPlanItem(itemId: String, input: DailyPlanItemWriteInput) {
        updatedDailyPlanItems.add(itemId to input)
        dailyPlansFlow.update { list ->
            list.map { plan ->
                plan.copy(items = plan.items.map { if (it.id == itemId) it.copy(
                    dateEpochDays = input.date.toEpochDays().toInt(),
                    title = input.title,
                    note = input.note,
                    source = input.source,
                    status = input.status,
                    startTimeMinutes = input.startTimeMinutes,
                    endTimeMinutes = input.endTimeMinutes,
                    tags = input.tagIds.mapNotNull { tid -> boardFlow.value.tags.find { it.id == tid } }
                ) else it })
            }
        }
    }

    override suspend fun updateDailyPlanItemTags(itemId: String, tagIds: List<String>) {
        dailyPlansFlow.update { list ->
            list.map { plan ->
                plan.copy(items = plan.items.map { if (it.id == itemId) it.copy(
                    tags = tagIds.mapNotNull { tid -> boardFlow.value.tags.find { it.id == tid } }
                ) else it })
            }
        }
    }

    override suspend fun linkDailyPlanItemToTask(itemId: String, taskId: String) {
        linkedDailyPlanItemTaskIds.add(itemId to taskId)
        dailyPlansFlow.update { list ->
            list.map { plan ->
                plan.copy(items = plan.items.map { if (it.id == itemId) it.copy(taskId = taskId, source = DailyPlanItemSource.ExistingTask) else it })
            }
        }
    }

    override suspend fun deleteDailyPlanItem(itemId: String) {
        deletedDailyPlanItemIds.add(itemId)
        dailyPlansFlow.update { list ->
            list.map { plan -> plan.copy(items = plan.items.filter { it.id != itemId }) }
        }
    }

    override suspend fun getDailyPlanItem(itemId: String): DailyPlanItem? =
        dailyPlansFlow.value.asSequence().flatMap { it.items.asSequence() }.find { it.id == itemId }

    override suspend fun dailyPlanForDate(date: LocalDate): DailyPlan? =
        dailyPlansFlow.value.find { it.date == date }

    override fun observePeriodGoals(): Flow<List<PeriodGoal>> = periodGoalsFlow

    override fun observePeriodGoalsInRange(
        startDate: LocalDate?,
        endDateInclusive: LocalDate?
    ): Flow<List<PeriodGoal>> =
        periodGoalsFlow.map { goals ->
            goals.filter { goal ->
                val start = startDate?.toEpochDays()?.toInt()
                val end = endDateInclusive?.toEpochDays()?.toInt()
                (start == null || goal.startEpochDays >= start) &&
                    (end == null || goal.startEpochDays <= end)
            }
        }

    override suspend fun periodGoalFor(period: Period, date: LocalDate): PeriodGoal? =
        periodGoalsFlow.value.find { it.period == period && it.startEpochDays == date.toEpochDays().toInt() }

    override fun pagingGoalHistory(period: Period, beforeEpochDays: Int): PagingSource<Int, PeriodGoalHistoryItem> =
        object : PagingSource<Int, PeriodGoalHistoryItem>() {
            override fun getRefreshKey(state: PagingState<Int, PeriodGoalHistoryItem>): Int? = null

            override suspend fun load(params: LoadParams<Int>): LoadResult<Int, PeriodGoalHistoryItem> {
                val plans = dailyPlansFlow.value
                val all = periodGoalsFlow.value
                    .filter { it.period == period && it.startEpochDays < beforeEpochDays }
                    .sortedByDescending { it.startEpochDays }
                val offset = params.key ?: 0
                val page = all.drop(offset).take(params.loadSize)
                val rows = page.map { goal ->
                    PeriodGoalHistoryItem(
                        goal = goal,
                        trackedMinutes = plans.sumOf { plan ->
                            val epoch = plan.date.toEpochDays().toInt()
                            if (epoch in goal.startEpochDays until goal.endEpochDays) {
                                plan.items
                                    .filter { it.status == DailyPlanItemStatus.Done }
                                    .sumOf { it.workMinutes() }
                            } else {
                                0
                            }
                        }
                    )
                }
                val nextKey = if (offset + page.size >= all.size) null else offset + page.size
                return LoadResult.Page(data = rows, prevKey = null, nextKey = nextKey)
            }
        }

    override suspend fun savePeriodGoal(goal: PeriodGoal) {
        periodGoalsFlow.update { list ->
            val existingIndex = list.indexOfFirst {
                (it.id.isNotEmpty() && it.id == goal.id) ||
                    (it.period == goal.period && it.startEpochDays == goal.startEpochDays)
            }
            if (existingIndex >= 0) {
                list.toMutableList().apply {
                    val old = get(existingIndex)
                    set(existingIndex, goal.copy(id = if (goal.id.isEmpty()) old.id else goal.id))
                }
            } else {
                val newId = if (goal.id.isEmpty()) Uuid.random().toString() else goal.id
                list + goal.copy(id = newId)
            }
        }
    }

    override fun observeDailyReflectStats(
        startDate: LocalDate,
        endDateInclusive: LocalDate
    ): Flow<List<DailyReflectStat>> =
        combine(dailyPlansFlow, journalEntriesFlow) { plans, journals ->
            val itemsByDate = plans.groupBy({ it.date }) { plan -> plan.items }.mapValues { it.value.flatten() }
            (itemsByDate.keys + journals.map { LocalDate.fromEpochDays(it.dateEpochDays) })
                .distinct()
                .filter { it in startDate..endDateInclusive }
                .sorted()
                .map { date ->
                    val epoch = date.toEpochDays().toInt()
                    val items = itemsByDate[date].orEmpty()
                    DailyReflectStat(
                        dateEpochDays = epoch,
                        plannedItemCount = items.count { it.status == DailyPlanItemStatus.Planned && it.source.isActionableDigestSource() },
                        doneItemCount = items.count { it.status == DailyPlanItemStatus.Done && it.source.isActionableDigestSource() },
                        doneMinutes = items.filter { it.status == DailyPlanItemStatus.Done }.sumOf { it.workMinutes() },
                        journalCount = journals.count { it.dateEpochDays == epoch }
                    )
                }
        }

    override fun observeDailyTagRollups(
        startDate: LocalDate,
        endDateInclusive: LocalDate
    ): Flow<List<DailyTagRollup>> =
        dailyPlansFlow.map { plans ->
            plans.asSequence()
                .filter { it.date in startDate..endDateInclusive }
                .flatMap { plan ->
                    plan.items.asSequence().flatMap { item ->
                        item.tags.asSequence().map { Triple(plan.date, item, it) }
                    }
                }
                .filter { (_, item, _) -> item.status == DailyPlanItemStatus.Done }
                .groupBy({ (date, _, tag) -> date.toEpochDays().toInt() to tag.id })
                .map { (_, rows) ->
                    val tag = rows.first().third
                    val items = rows.map { it.second }
                    DailyTagRollup(
                        dateEpochDays = rows.first().first.toEpochDays().toInt(),
                        tagId = tag.id,
                        tagName = tag.name,
                        tagColor = tag.color,
                        doneCount = items.size,
                        doneMinutes = items.sumOf { it.workMinutes() }
                    )
                }
                .toList()
        }

    override fun observeHabitDailyRollups(
        startDate: LocalDate,
        endDateInclusive: LocalDate
    ): Flow<List<HabitDailyRollup>> =
        dailyPlansFlow.map { plans ->
            plans.asSequence()
                .filter { it.date in startDate..endDateInclusive }
                .flatMap { plan ->
                    plan.items.asSequence()
                        .filter { it.isHabit && it.status == DailyPlanItemStatus.Done }
                        .map { HabitDailyRollup(
                            dateEpochDays = plan.date.toEpochDays().toInt(),
                            habitKey = habitKeyFor(it),
                            title = it.title,
                            doneMinutes = it.workMinutes()
                        ) }
                }
                .toList()
        }

    override fun observeHabitDailyRollupsForHabit(habitKey: String): Flow<List<HabitDailyRollup>> =
        dailyPlansFlow.map { plans ->
            plans.asSequence()
                .flatMap { plan ->
                    plan.items.asSequence()
                        .filter { it.isHabit && it.status == DailyPlanItemStatus.Done }
                        .filter { habitKeyFor(it) == habitKey }
                        .map {
                            HabitDailyRollup(
                                dateEpochDays = plan.date.toEpochDays().toInt(),
                                habitKey = habitKey,
                                title = it.title,
                                doneMinutes = it.workMinutes()
                            )
                        }
                }
                .sortedBy { it.dateEpochDays }
                .toList()
        }

    override fun observeDoneItemSummaries(
        startDate: LocalDate,
        endDateInclusive: LocalDate
    ): Flow<List<DoneItemSummary>> =
        dailyPlansFlow.map { plans ->
            plans.asSequence()
                .filter { it.date in startDate..endDateInclusive }
                .flatMap { it.items.asSequence() }
                .filter { it.status == DailyPlanItemStatus.Done }
                .sortedByDescending { it.completedAtMillis }
                .map {
                    DoneItemSummary(
                        id = it.id,
                        dateEpochDays = it.dateEpochDays,
                        title = it.title,
                        note = it.note,
                        sourceName = it.source.name,
                        startTimeMinutes = it.startTimeMinutes,
                        endTimeMinutes = it.endTimeMinutes,
                        completedAtMillis = it.completedAtMillis
                    )
                }
                .toList()
        }

    override fun observeJournalEntriesInRange(
        startDate: LocalDate,
        endDateInclusive: LocalDate
    ): Flow<List<JournalEntry>> =
        journalEntriesFlow.map { entries ->
            entries.filter { LocalDate.fromEpochDays(it.dateEpochDays) in startDate..endDateInclusive }
        }

    override fun observeJournalEntriesFiltered(
        moodEmojis: List<String>,
        searchText: String?,
        tagId: String?,
        startDate: LocalDate?,
        endDateInclusive: LocalDate?
    ): Flow<List<JournalEntry>> =
        journalEntriesFlow.map { entries ->
            entries.filter { entry ->
                val moodMatches = moodEmojis.isEmpty() || entry.moods.any { it in moodEmojis }
                val searchMatches = searchText == null ||
                    entry.content.contains(searchText, ignoreCase = true) ||
                    (entry.label?.contains(searchText, ignoreCase = true) == true)
                val tagMatches = tagId == null || entry.tags.any { it.id == tagId }
                val startMatches = startDate == null || entry.dateEpochDays >= startDate.toEpochDays().toInt()
                val endMatches = endDateInclusive == null ||
                    entry.dateEpochDays <= endDateInclusive.toEpochDays().toInt()
                moodMatches && searchMatches && tagMatches && startMatches && endMatches
            }.sortedWith(
                compareByDescending<JournalEntry> { it.dateEpochDays }.thenBy { it.createdTimeMinutes }
            )
        }

    override fun observeOlderJournalHistoryExists(beforeDate: LocalDate): Flow<Boolean> {
        val epochDays = beforeDate.toEpochDays().toInt()
        val hasOlder = combine(
            journalEntriesFlow,
            periodGoalsFlow
        ) { entries, goals ->
            entries.any { it.dateEpochDays < epochDays } ||
                goals.any {
                    it.period == Period.Day && it.startEpochDays < epochDays
                }
        }
        return hasOlder
    }

    override suspend fun rebuildReflectStats() = Unit

    override suspend fun completeDayClose(
        date: LocalDate,
        markDoneItemIds: List<String>,
        carryItemIds: List<String>,
        dropItemIds: List<String>,
        winNote: String?,
        tomorrowGoal: String?,
        rating: Float,
        doneCount: Int,
        plannedCount: Int,
        doneMinutes: Int,
        targetDate: LocalDate,
        nowMillis: Long
    ): DayCloseCommitResult {
        val handledIds = markDoneItemIds + carryItemIds + dropItemIds
        
        dailyPlansFlow.update { plans ->
            plans.map { plan ->
                plan.copy(items = plan.items.map { item ->
                    if (item.id in handledIds) {
                        item.copy(
                            handledAtMillis = nowMillis,
                            status = if (item.id in markDoneItemIds) DailyPlanItemStatus.Done else item.status,
                            completedAtMillis = if (item.id in markDoneItemIds) nowMillis else item.completedAtMillis
                        )
                    } else item
                })
            }
        }

        markDoneItemIds.forEach { statusUpdates.add(it to DailyPlanItemStatus.Done) }
        markedHandledItemIds.addAll(handledIds)
        
        var carriedCount = 0
        var skippedCount = 0
        carryItemIds.forEach { itemId ->
            val source = getDailyPlanItem(itemId) ?: return@forEach
            val newId = copyDailyPlanItemToDate(source, targetDate, true)
            if (newId != null) carriedCount++ else skippedCount++
        }

        // Merge the win note and rating into any existing record so its goal
        // text and metrics are preserved, mirroring CheckItDao.
        val existingToday = periodGoalFor(Period.Day, date)
        savePeriodGoal(
            (existingToday ?: PeriodGoal(
                period = Period.Day,
                startEpochDays = date.toEpochDays().toInt(),
                endEpochDays = date.toEpochDays().toInt() + 1
            )).copy(
                review = winNote?.trim().orEmpty(),
                rating = rating.coerceIn(0f, 5f),
                completedAtMillis = nowMillis,
                editedAtMillis = nowMillis
            )
        )

        // The tomorrow goal is the next day's goal, mirroring CheckItDao.
        tomorrowGoal?.trim()?.takeIf { it.isNotEmpty() }?.let { goal ->
            val nextDate = date.plus(1, DateTimeUnit.DAY)
            val existing = periodGoalFor(Period.Day, nextDate)
            savePeriodGoal(
                (existing ?: PeriodGoal(
                    period = Period.Day,
                    startEpochDays = nextDate.toEpochDays().toInt(),
                    endEpochDays = nextDate.toEpochDays().toInt() + 1
                )).copy(goal = goal, editedAtMillis = nowMillis)
            )
        }
        
        return DayCloseCommitResult(carriedCount = carriedCount, skippedCount = skippedCount)
    }

    private fun markDailyPlanItemsHandled(ids: List<String>) {
        ids.forEach { id ->
            if (!markedHandledItemIds.contains(id)) {
                markedHandledItemIds.add(id)
            }
        }
        val now = 1L
        dailyPlansFlow.update { plans ->
            plans.map { plan ->
                plan.copy(items = plan.items.map { item ->
                    if (item.id in ids) {
                        item.copy(handledAtMillis = item.handledAtMillis ?: now)
                    } else item
                })
            }
        }
    }

    override suspend fun copyDailyPlanItemToDate(
        source: DailyPlanItem,
        targetDate: LocalDate,
        clearTimes: Boolean
    ): String? {
        val alreadyPresent = dailyPlansFlow.value.find { it.date == targetDate }?.items?.any { item ->
            (source.taskId != null && item.taskId == source.taskId) ||
                (item.carriedFromItemId != null && item.carriedFromItemId == source.id)
        } ?: false
        if (alreadyPresent) return null

        val newItemId = addDailyPlanItem(
            date = targetDate,
            title = source.title,
            note = source.note,
            startTimeMinutes = if (clearTimes) null else source.startTimeMinutes,
            endTimeMinutes = if (clearTimes) null else source.endTimeMinutes,
            source = source.source,
            status = DailyPlanItemStatus.Planned,
            tagIds = source.tags.map { it.id },
            label = source.label,
            taskId = source.taskId,
            nestedListItemId = source.nestedListItemId,
            carriedFromItemId = source.id
        )
        val newItem = getDailyPlanItem(newItemId)!!
        copiedDailyPlanItems.add(newItem)
        markDailyPlanItemsHandled(listOf(source.id))
        return newItemId
    }

    override suspend fun countDoneDailyPlanItemsForTaskOnDate(taskId: String, dateEpochDays: Int, excludeItemId: String): Int = 0

    override suspend fun addNote(input: NoteWriteInput): String {
        val id = (nextTaskId++).toString() // sharing ID space
        val newNote = NoteItem(
            id = id,
            list = input.listId?.let { lid -> currentBoard.lists.find { it.id == lid } },
            title = input.title,
            content = input.content,
            status = input.status,
            tags = input.tagIds.mapNotNull { tid -> currentBoard.tags.find { it.id == tid } },
            date = input.date,
            startTimeMinutes = input.startTimeMinutes,
            createdAtMillis = 0L,
            editedAtMillis = 0L,
            sortOrder = 0
        )
        boardFlow.update { it.copy(notes = it.notes + newNote) }
        return id
    }

    override suspend fun updateNote(noteId: String, input: NoteWriteInput) {
        boardFlow.update { board ->
            board.copy(notes = board.notes.map { if (it.id == noteId) it.copy(
                list = input.listId?.let { lid -> board.lists.find { it.id == lid } },
                title = input.title,
                content = input.content,
                status = input.status,
                tags = input.tagIds.mapNotNull { tid -> board.tags.find { it.id == tid } },
                date = input.date,
                startTimeMinutes = input.startTimeMinutes
            ) else it })
        }
    }

    override suspend fun completeNote(noteId: String) {
        boardFlow.update { board ->
            board.copy(notes = board.notes.map { if (it.id == noteId) it.copy(status = TaskStatus.Completed) else it })
        }
    }

    override suspend fun updateNoteStatus(noteId: String, status: TaskStatus) {
        boardFlow.update { board ->
            board.copy(notes = board.notes.map { if (it.id == noteId) it.copy(status = status) else it })
        }
    }

    override suspend fun trashNote(noteId: String) {
        boardFlow.update { board ->
            board.copy(notes = board.notes.map { if (it.id == noteId) it.copy(trashedAtMillis = 1L) else it })
        }
    }

    override suspend fun restoreNote(noteId: String) {
        boardFlow.update { board ->
            board.copy(notes = board.notes.map { if (it.id == noteId) it.copy(trashedAtMillis = null) else it })
        }
    }

    override suspend fun permanentlyDeleteNote(noteId: String) {
        permanentlyDeletedNotes.add(noteId)
        boardFlow.update { board ->
            board.copy(
                notes = board.notes.filterNot { it.id == noteId && it.isTrashed }
            )
        }
    }

    override suspend fun moveTask(taskId: String, listId: String, sectionId: String?, sortOrder: Int, isPinned: Boolean) {
        boardFlow.update { board ->
            board.copy(
                tasks = board.tasks.map {
                    if (it.id == taskId) it.copy(sectionId = sectionId, sortOrder = sortOrder, isPinned = isPinned) else it
                }
            )
        }
    }

    override suspend fun moveNote(noteId: String, listId: String, sectionId: String?, sortOrder: Int, isPinned: Boolean) {
        boardFlow.update { board ->
            board.copy(
                notes = board.notes.map {
                    if (it.id == noteId) it.copy(sectionId = sectionId, sortOrder = sortOrder, isPinned = isPinned) else it
                }
            )
        }
    }


    override suspend fun addSection(listId: String, title: String, color: String): String {
        val id = (nextSectionId++).toString()
        addedSections.add(Triple(listId, title, color))
        boardFlow.update { board ->
            board.copy(
                lists = board.lists.map { list ->
                    if (list.id == listId) {
                        list.copy(
                            sections = list.sections + com.checkit.domain.ListSection(
                                id = id,
                                listId = listId,
                                title = title,
                                color = color,
                                sortOrder = list.sections.size
                            )
                        )
                    } else list
                }
            )
        }
        return id
    }

    override suspend fun updateSection(sectionId: String, title: String, color: String, sortOrder: Int) {
        val section = com.checkit.domain.ListSection(sectionId, "0", title, color, sortOrder)
        updatedSections.add(section)
        boardFlow.update { board ->
            board.copy(
                lists = board.lists.map { list ->
                    list.copy(
                        sections = list.sections.map { s ->
                            if (s.id == sectionId) section.copy(listId = s.listId) else s
                        }
                    )
                }
            )
        }
    }

    override suspend fun deleteSection(sectionId: String) {
        deletedSections.add(sectionId)
        boardFlow.update { board ->
            board.copy(
                lists = board.lists.map { list ->
                    list.copy(sections = list.sections.filter { it.id != sectionId })
                }
            )
        }
    }

    override fun observeNestedDocuments(): Flow<List<NestedDocument>> = MutableStateFlow(emptyList())
    override fun observeTags(): Flow<List<TagItem>> = boardFlow.map { it.tags }
    override fun observeNestedDocumentTree(documentId: String): Flow<NestedDocumentTree> = MutableStateFlow(NestedDocumentTree(NestedDocument("", "", 0, 0), emptyList()))
    override suspend fun addNestedDocument(title: String): String = Uuid.random().toString()
    override suspend fun renameNestedDocument(documentId: String, title: String) {}
    override suspend fun deleteNestedDocument(documentId: String) {}
    override suspend fun reorderNestedDocuments(documentIds: List<String>) {}
    override suspend fun addNestedItem(documentId: String, parentId: String?, text: String, position: Int?): String = Uuid.random().toString()
    override suspend fun addNestedSubtree(documentId: String, items: List<NestedListItem>) {}
    override suspend fun updateNestedItemText(itemId: String, text: String) {}
    override suspend fun updateNestedItemNote(itemId: String, note: String?) {}
    override suspend fun updateNestedItemLabel(itemId: String, label: String?) {}
    val blockByItemId = mutableMapOf<String, com.checkit.domain.nested.NestedBlockKind>()
    override suspend fun updateNestedItemBlock(itemId: String, block: com.checkit.domain.nested.NestedBlockKind) {
        blockByItemId[itemId] = block
    }
    override suspend fun updateNestedItemFormatting(itemId: String, textStyle: NestedTextStyle, textSize: NestedTextSize, fontFamily: com.checkit.domain.nested.NestedFontFamily, textColor: NestedColorToken, backgroundColor: NestedColorToken) {}
    override suspend fun updateNestedItemBorder(itemId: String, borderShape: com.checkit.domain.nested.NestedBorderShape, borderStyle: com.checkit.domain.nested.NestedBorderStyle, borderColor: NestedColorToken, borderWidth: com.checkit.domain.nested.NestedBorderWidth?) {}
    override suspend fun updateNestedItemCallout(itemId: String, callout: com.checkit.domain.nested.NestedCalloutStyle, calloutTitle: String?, calloutIcon: String?) {}
    override suspend fun updateNestedItemCalloutLayout(itemId: String, layout: com.checkit.domain.nested.NestedCalloutLayout?) {}
    val resetCalloutItemIds = mutableListOf<String>()
    override suspend fun resetNestedItemCalloutToDefaults(itemId: String) {
        resetCalloutItemIds += itemId
    }
    val appliedNestedStyles = mutableMapOf<String, NestedItemStyle>()
    override suspend fun applyNestedItemStyle(itemId: String, style: NestedItemStyle) {
        appliedNestedStyles[itemId] = style
    }
    override suspend fun updateNestedItemGuideDot(itemId: String, guideDot: String?) {}
    override suspend fun updateNestedItemGuideDotColor(itemId: String, guideDotColor: NestedColorToken?) {}
    val guideStyleByItemId = mutableMapOf<String, com.checkit.domain.nested.NestedGuideStyle>()
    override suspend fun updateNestedItemGuideStyle(itemId: String, guideStyle: com.checkit.domain.nested.NestedGuideStyle) {
        guideStyleByItemId[itemId] = guideStyle
    }
    val numberingStyleByItemId = mutableMapOf<String, com.checkit.domain.nested.NestedNumberingStyle>()
    override suspend fun updateNestedItemNumberingStyle(itemId: String, numberingStyle: com.checkit.domain.nested.NestedNumberingStyle) {
        numberingStyleByItemId[itemId] = numberingStyle
    }
    val numberingStyleByDocumentId = mutableMapOf<String, com.checkit.domain.nested.NestedNumberingStyle>()
    override suspend fun updateNestedDocumentNumberingStyle(documentId: String, numberingStyle: com.checkit.domain.nested.NestedNumberingStyle) {
        numberingStyleByDocumentId[documentId] = numberingStyle
    }
    override suspend fun updateNestedItemPriority(itemId: String, priority: TaskPriority) {}
    override suspend fun updateNestedItemDateRange(itemId: String, startDate: LocalDate?, endDate: LocalDate?) {}
    override suspend fun updateNestedItemTags(itemId: String, tagIds: List<String>) {}
    override suspend fun updateNestedItemMetricSettings(itemId: String, actualMinutes: Int, metricRollupPolicy: MetricRollupPolicy, showTrackedMinutes: Boolean) {}
    override suspend fun updateNestedItemProgress(itemId: String, progressPercent: Int?) {}
    override suspend fun replaceNestedManualMetrics(itemId: String, metrics: List<MetricItem>) {}
    override suspend fun setNestedItemCheckboxEnabled(itemId: String, checkboxEnabled: Boolean) {}
    override suspend fun setNestedItemsChecked(itemIds: List<String>, checked: Boolean) {}
    override suspend fun toggleNestedItemCollapsed(itemId: String) {}
    override suspend fun setNestedItemsCollapsed(itemIds: List<String>, collapsed: Boolean) {}
    override suspend fun moveNestedItems(moves: List<NestedItemMove>) {}
    override suspend fun deleteNestedItems(itemIds: List<String>) {}
    override suspend fun restoreNestedItems(itemIds: List<String>) {}
    override suspend fun addNestedItemActualMinutes(itemId: String, deltaMinutes: Int) {}

    var lastBackupJson: String? = null
    override suspend fun exportBackupJson(): String = lastBackupJson ?: "{}"
    override suspend fun importBackupJson(json: String) {
        lastBackupJson = json
    }
    override suspend fun exportNestedDocumentJson(documentId: String): String = "{}"
    override suspend fun importNestedDocumentJson(json: String): String = Uuid.random().toString()
}

private fun DailyPlanItemSource.isActionableDigestSource(): Boolean =
    this == DailyPlanItemSource.MyDayTask ||
        this == DailyPlanItemSource.MyDayReminder ||
        this == DailyPlanItemSource.ExistingTask

private fun habitKeyFor(item: DailyPlanItem): String =
    item.taskId?.let { "task:$it" } ?: "title:${item.title.trim().lowercase()}"
