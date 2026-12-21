package com.checkit.domain.usecase

import com.checkit.domain.DailyPlan
import com.checkit.domain.DailyPlanItem
import com.checkit.domain.DailyPlanItemSource
import com.checkit.domain.DailyPlanItemStatus
import com.checkit.domain.task.RepeatRule
import com.checkit.domain.TaskBoard
import com.checkit.domain.TaskItem
import com.checkit.domain.TaskStatus
import com.checkit.domain.TagItem
import com.checkit.domain.TaskType
import com.checkit.ui.tasks.FakeCheckItRepository
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock

class AutoAddTodayTasksToMyDayUseCaseTest {
    @Test
    fun addsOpenTodayTasks() = runTest {
        val today = today()
        val repository = FakeCheckItRepository(
            initialBoard = TaskBoard(
                tasks = listOf(
                    task(id = "1", doDate = today),
                    task(id = "2", doDate = today)
                )
            )
        )
        val useCase = AutoAddTodayTasksToMyDayUseCase(
            repository,
            DeleteDailyPlanItemUseCase(repository),
            SmartScheduleDailyPlanUseCase(
                repository = repository,
                todayDate = { today },
                nowMinutes = { 0 }
            )
        )

        val addedCount = useCase()

        assertEquals(2, addedCount)
        assertEquals(listOf("1", "2"), repository.addedDailyPlanTasks.map { it.second.id })
    }

    @Test
    fun smartSchedulesTasksAddedToMyDay() = runTest {
        val today = today()
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val workTag = TagItem(id = "1", name = "Work", color = "#2563EB")
        val repository = FakeCheckItRepository(
            initialBoard = TaskBoard(
                tasks = listOf(task(id = "1", doDate = today, tags = listOf(workTag)))
            )
        )
        repository.setDailyPlans(
            listOf(
                DailyPlan(
                    date = yesterday,
                    items = listOf(
                        historyItem("10", yesterday, workTag, 540, 600)
                    )
                )
            )
        )
        val useCase = AutoAddTodayTasksToMyDayUseCase(
            repository,
            DeleteDailyPlanItemUseCase(repository),
            SmartScheduleDailyPlanUseCase(
                repository = repository,
                todayDate = { today },
                nowMinutes = { 0 }
            )
        )

        useCase()

        assertEquals(1, repository.updatedDailyPlanItemTimes.size)
        assertEquals(Triple("400", 540, 600), repository.updatedDailyPlanItemTimes.single())
    }

    @Test
    fun ignoresCompletedTrashedAndNonTodayTasks() = runTest {
        val today = today()
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val repository = FakeCheckItRepository(
            initialBoard = TaskBoard(
                tasks = listOf(
                    task(id = "1", doDate = today),
                    task(id = "2", doDate = today, status = TaskStatus.Completed),
                    task(id = "3", doDate = today, trashedAtMillis = 1L),
                    task(id = "4", doDate = yesterday),
                    task(id = "5", doDate = null)
                )
            )
        )
        val useCase = AutoAddTodayTasksToMyDayUseCase(
            repository,
            DeleteDailyPlanItemUseCase(repository),
            SmartScheduleDailyPlanUseCase(repository)
        )

        val addedCount = useCase()

        assertEquals(1, addedCount)
        assertEquals(listOf("1"), repository.addedDailyPlanTasks.map { it.second.id })
    }

    @Test
    fun addsOpenHabitsToMyDayWithoutDate() = runTest {
        val today = today()
        val repository = FakeCheckItRepository(
            initialBoard = TaskBoard(
                tasks = listOf(
                    task(id = "1", doDate = null, type = TaskType.Habit),
                    task(id = "2", doDate = null, type = TaskType.Task)
                )
            )
        )
        val useCase = AutoAddTodayTasksToMyDayUseCase(
            repository,
            DeleteDailyPlanItemUseCase(repository),
            SmartScheduleDailyPlanUseCase(repository)
        )

        val addedCount = useCase()

        assertEquals(1, addedCount)
        assertEquals(listOf("1"), repository.addedDailyPlanTasks.map { it.second.id })
    }

    @Test
    fun habitWithoutRuleKeepsAddingEveryDay() = runTest {
        val today = today()
        val repository = FakeCheckItRepository(
            initialBoard = TaskBoard(
                tasks = listOf(
                    // No rule means the historical every-day behaviour.
                    task(id = "1", doDate = null, type = TaskType.Habit, repeatRule = RepeatRule.None)
                )
            )
        )
        val useCase = AutoAddTodayTasksToMyDayUseCase(
            repository,
            DeleteDailyPlanItemUseCase(repository),
            SmartScheduleDailyPlanUseCase(repository)
        )

        assertEquals(1, useCase())
        assertEquals(listOf("1"), repository.addedDailyPlanTasks.map { it.second.id })
    }

    @Test
    fun habitWithRuleIsAddedOnScheduledWeekday() = runTest {
        val today = today()
        val repository = FakeCheckItRepository(
            initialBoard = TaskBoard(
                tasks = listOf(
                    task(
                        id = "1",
                        doDate = null,
                        type = TaskType.Habit,
                        repeatRule = RepeatRule.weekly(setOf(today.dayOfWeek))
                    )
                )
            )
        )
        val useCase = AutoAddTodayTasksToMyDayUseCase(
            repository,
            DeleteDailyPlanItemUseCase(repository),
            SmartScheduleDailyPlanUseCase(repository)
        )

        assertEquals(1, useCase())
        assertEquals(listOf("1"), repository.addedDailyPlanTasks.map { it.second.id })
    }

    @Test
    fun habitWithRuleIsSkippedOnUnscheduledWeekday() = runTest {
        val today = today()
        val tomorrow = today.plus(1, DateTimeUnit.DAY)
        val repository = FakeCheckItRepository(
            initialBoard = TaskBoard(
                tasks = listOf(
                    task(
                        id = "1",
                        doDate = null,
                        type = TaskType.Habit,
                        // Scheduled, but not today.
                        repeatRule = RepeatRule.weekly(setOf(tomorrow.dayOfWeek))
                    )
                )
            )
        )
        val useCase = AutoAddTodayTasksToMyDayUseCase(
            repository,
            DeleteDailyPlanItemUseCase(repository),
            SmartScheduleDailyPlanUseCase(repository)
        )

        assertEquals(0, useCase())
        assertEquals(emptyList(), repository.addedDailyPlanTasks)
    }

    @Test
    fun habitWithRuleIsStillSkippedWhenCompleted() = runTest {
        val today = today()
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val repository = FakeCheckItRepository(
            initialBoard = TaskBoard(
                tasks = listOf(
                    task(
                        id = "1",
                        doDate = null,
                        type = TaskType.Habit,
                        completedDate = yesterday,
                        repeatRule = RepeatRule.daily()
                    )
                )
            )
        )
        val useCase = AutoAddTodayTasksToMyDayUseCase(
            repository,
            DeleteDailyPlanItemUseCase(repository),
            SmartScheduleDailyPlanUseCase(repository)
        )

        assertEquals(0, useCase())
    }

    @Test
    fun skipsHabitsAlreadyCompleted() = runTest {
        val today = today()
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val repository = FakeCheckItRepository(
            initialBoard = TaskBoard(
                tasks = listOf(
                    task(id = "1", doDate = null, type = TaskType.Habit),
                    task(id = "2", doDate = null, type = TaskType.Habit, completedDate = yesterday)
                )
            )
        )
        val useCase = AutoAddTodayTasksToMyDayUseCase(
            repository,
            DeleteDailyPlanItemUseCase(repository),
            SmartScheduleDailyPlanUseCase(repository)
        )

        val addedCount = useCase()

        assertEquals(1, addedCount)
        assertEquals(listOf("1"), repository.addedDailyPlanTasks.map { it.second.id })
    }

    @Test
    fun addsWeeklyTaskOnItsScheduledWeekdayEvenWhenDueDateIsOlder() = runTest {
        val today = today()
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val weeklyRule = RepeatRule.weekly(setOf(today.dayOfWeek))
        val repository = FakeCheckItRepository(
            initialBoard = TaskBoard(
                tasks = listOf(
                    task(id = "1", doDate = yesterday, repeatRule = weeklyRule)
                )
            )
        )
        val useCase = AutoAddTodayTasksToMyDayUseCase(
            repository,
            DeleteDailyPlanItemUseCase(repository),
            SmartScheduleDailyPlanUseCase(repository)
        )

        val addedCount = useCase()

        assertEquals(1, addedCount)
        assertEquals(listOf("1"), repository.addedDailyPlanTasks.map { it.second.id })
    }

    @Test
    fun skipsWeeklyTaskOnAnUnscheduledWeekday() = runTest {
        val today = today()
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val otherWeekday = yesterday.dayOfWeek
        val repository = FakeCheckItRepository(
            initialBoard = TaskBoard(
                tasks = listOf(
                    task(id = "1", doDate = yesterday, repeatRule = RepeatRule.weekly(setOf(otherWeekday)))
                )
            )
        )
        val useCase = AutoAddTodayTasksToMyDayUseCase(
            repository,
            DeleteDailyPlanItemUseCase(repository),
            SmartScheduleDailyPlanUseCase(repository)
        )

        assertEquals(0, useCase())
        assertEquals(emptyList(), repository.addedDailyPlanTasks)
    }

    @Test
    fun addsDailyTaskEveryDayRegardlessOfDueDate() = runTest {
        val today = today()
        val longAgo = today.minus(30, DateTimeUnit.DAY)
        val repository = FakeCheckItRepository(
            initialBoard = TaskBoard(
                tasks = listOf(task(id = "1", doDate = longAgo, repeatRule = RepeatRule.daily()))
            )
        )
        val useCase = AutoAddTodayTasksToMyDayUseCase(
            repository,
            DeleteDailyPlanItemUseCase(repository),
            SmartScheduleDailyPlanUseCase(repository)
        )

        assertEquals(1, useCase())
        assertEquals(listOf("1"), repository.addedDailyPlanTasks.map { it.second.id })
    }

    @Test
    fun skipsMonthlyTaskWhenTodayIsNotItsDayOfMonth() = runTest {
        val today = today()
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val monthlyRule = RepeatRule.monthly(yesterday.day)
        val repository = FakeCheckItRepository(
            initialBoard = TaskBoard(
                tasks = listOf(task(id = "1", doDate = yesterday, repeatRule = monthlyRule))
            )
        )
        val useCase = AutoAddTodayTasksToMyDayUseCase(
            repository,
            DeleteDailyPlanItemUseCase(repository),
            SmartScheduleDailyPlanUseCase(repository)
        )

        assertEquals(0, useCase())
    }

    @Test
    fun addsMonthlyTaskOnItsDayOfMonth() = runTest {
        val today = today()
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val monthlyRule = RepeatRule.monthly(today.day)
        val repository = FakeCheckItRepository(
            initialBoard = TaskBoard(
                tasks = listOf(task(id = "1", doDate = yesterday, repeatRule = monthlyRule))
            )
        )
        val useCase = AutoAddTodayTasksToMyDayUseCase(
            repository,
            DeleteDailyPlanItemUseCase(repository),
            SmartScheduleDailyPlanUseCase(repository)
        )

        assertEquals(1, useCase())
        assertEquals(listOf("1"), repository.addedDailyPlanTasks.map { it.second.id })
    }

    @Test
    fun skipsRepeatingTaskThatIsCompletedOrTrashed() = runTest {
        val today = today()
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val weeklyRule = RepeatRule.weekly(setOf(today.dayOfWeek))
        val repository = FakeCheckItRepository(
            initialBoard = TaskBoard(
                tasks = listOf(
                    task(id = "1", doDate = yesterday, repeatRule = weeklyRule, status = TaskStatus.Completed),
                    task(id = "2", doDate = yesterday, repeatRule = weeklyRule, trashedAtMillis = 1L)
                )
            )
        )
        val useCase = AutoAddTodayTasksToMyDayUseCase(
            repository,
            DeleteDailyPlanItemUseCase(repository),
            SmartScheduleDailyPlanUseCase(repository)
        )

        assertEquals(0, useCase())
        assertEquals(emptyList(), repository.addedDailyPlanTasks)
    }

    @Test
    fun doesNotDuplicateTaskAlreadyPlannedToday() = runTest {
        val today = today()
        val repository = FakeCheckItRepository(
            initialBoard = TaskBoard(tasks = listOf(task(id = "1", doDate = today)))
        )
        repository.setDailyPlans(
            listOf(
                DailyPlan(
                    date = today,
                    items = listOf(
                        DailyPlanItem(
                            id = "10",
                            dateEpochDays = today.toEpochDays().toInt(),
                            taskId = "1",
                            title = "Task 1",
                            source = DailyPlanItemSource.ExistingTask,
                            status = DailyPlanItemStatus.Planned,
                            sortOrder = 0,
                            addedAtMillis = 0L
                        )
                    )
                )
            )
        )
        val useCase = AutoAddTodayTasksToMyDayUseCase(
            repository,
            DeleteDailyPlanItemUseCase(repository),
            SmartScheduleDailyPlanUseCase(repository)
        )

        val addedCount = useCase()

        assertEquals(0, addedCount)
        assertEquals(emptyList(), repository.addedDailyPlanTasks)
    }

    @Test
    fun removesIncompleteDailyPlanFromYesterday() = runTest {
        val today = today()
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val repository = FakeCheckItRepository(
            initialBoard = TaskBoard(tasks = listOf(task(id = "1", doDate = today)))
        )
        repository.setDailyPlans(
            listOf(
                DailyPlan(
                    date = yesterday,
                    items = listOf(
                        habitItem(id = "100", taskId = "1"),
                        habitItem(id = "101", taskId = "1", status = DailyPlanItemStatus.Done),
                        item(id = "102", taskId = "1", source = DailyPlanItemSource.MyDayTask)
                    )
                )
            )
        )
        val useCase = AutoAddTodayTasksToMyDayUseCase(
            repository,
            DeleteDailyPlanItemUseCase(repository),
            SmartScheduleDailyPlanUseCase(repository)
        )

        useCase()

        assertEquals(listOf("100", "102"), repository.deletedDailyPlanItemIds)
        assertEquals(
            listOf("101"),
            repository.dailyPlanForDate(yesterday)?.items?.map { it.id }
        )
    }

    private fun habitItem(
        id: String,
        taskId: String,
        status: DailyPlanItemStatus = DailyPlanItemStatus.Planned
    ) = DailyPlanItem(
        id = id,
        dateEpochDays = 0,
        taskId = taskId,
        title = "Habit $id",
        source = DailyPlanItemSource.ExistingTask,
        status = status,
        isHabit = true,
        sortOrder = 0,
        addedAtMillis = 0L
    )

    private fun item(
        id: String,
        taskId: String,
        source: DailyPlanItemSource
    ) = DailyPlanItem(
        id = id,
        dateEpochDays = 0,
        taskId = taskId,
        title = "Item $id",
        source = source,
        status = DailyPlanItemStatus.Planned,
        sortOrder = 0,
        addedAtMillis = 0L
    )

    private fun historyItem(
        id: String,
        date: LocalDate,
        tag: TagItem,
        start: Int,
        end: Int
    ) = DailyPlanItem(
        id = id,
        dateEpochDays = date.toEpochDays().toInt(),
        title = "History $id",
        source = DailyPlanItemSource.ExistingTask,
        status = DailyPlanItemStatus.Done,
        tags = listOf(tag),
        sortOrder = 0,
        startTimeMinutes = start,
        endTimeMinutes = end,
        addedAtMillis = 0L,
        completedAtMillis = 1L
    )

    private fun today(): LocalDate =
        Clock.System.now().toLocalDateTime(TimeZoneContext.System.currentTimeZone()).date

    private fun task(
        id: String,
        doDate: LocalDate?,
        status: TaskStatus = TaskStatus.Open,
        type: TaskType = TaskType.Task,
        trashedAtMillis: Long? = null,
        completedDate: LocalDate? = null,
        tags: List<TagItem> = emptyList(),
        repeatRule: RepeatRule = RepeatRule.None
    ) = TaskItem(
        id = id,
        list = null,
        name = "Task $id",
        status = status,
        type = type,
        doDate = doDate,
        completedDate = completedDate,
        repeatRule = repeatRule,
        tags = tags,
        sortOrder = id.toInt(),
        createdAtMillis = 0L,
        updatedAtMillis = 0L,
        trashedAtMillis = trashedAtMillis
    )
}
