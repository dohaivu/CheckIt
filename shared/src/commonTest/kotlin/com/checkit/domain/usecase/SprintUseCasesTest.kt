package com.checkit.domain.usecase

import com.checkit.data.TaskWriteInput
import com.checkit.domain.DailyPlan
import com.checkit.domain.DailyPlanItem
import com.checkit.domain.DailyPlanItemSource
import com.checkit.domain.DailyPlanItemStatus
import com.checkit.domain.RepeatRule
import com.checkit.domain.SprintManager
import com.checkit.domain.SprintState
import com.checkit.domain.TaskPriority
import com.checkit.domain.TaskStatus
import com.checkit.notifications.NoOpSprintNotificationScheduler
import com.checkit.ui.tasks.FakeCheckItRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class SprintUseCasesTest {

    @Test
    fun saveSprintAsWinIgnoresBreak() = runTest {
        val env = createEnv()
        val result = env.saveSprintAsWin(
            SprintState.Finished(
                taskId = null,
                dailyPlanItemId = null,
                description = "Short Break",
                durationSeconds = 300,
                elapsedSeconds = 300,
                startTimeEpochMillis = 1_000_000L,
                isPomodoro = false,
                isBreak = true
            )
        )
        assertNull(result)
        assertTrue(env.repository.addedManualDailyPlanItems.isEmpty())
    }

    @Test
    fun saveSprintAsWinUsesSessionStartDateAndClampsMidnightEndTime() = runTest {
        val env = createEnv()
        val startMillis = LocalDateTime(2026, 6, 10, 23, 55, 0)
            .toInstant(TimeZone.UTC)
            .toEpochMilliseconds()

        val itemId = env.saveSprintAsWin(
            SprintState.Finished(
                taskId = null,
                dailyPlanItemId = null,
                description = "Late focus",
                durationSeconds = 600,
                elapsedSeconds = 600,
                startTimeEpochMillis = startMillis,
                isPomodoro = false
            )
        )

        assertEquals(env.repository.lastAssignedDailyPlanItemId, itemId)
        val added = env.repository.addedManualDailyPlanItems.single()
        assertEquals(LocalDate(2026, 6, 10), added.date)
        assertEquals(23 * 60 + 55, added.startTimeMinutes)
        assertEquals(24 * 60, added.endTimeMinutes)
        assertEquals(DailyPlanItemStatus.Done, added.status)
    }

    @Test
    fun saveSprintAsWinAddsTaskToSessionDateAndMarksDone() = runTest {
        val env = createEnv()
        val taskId = env.repository.addTask(taskInput(name = "Ship feature"))
        val startMillis = LocalDateTime(2026, 6, 10, 9, 30, 0)
            .toInstant(TimeZone.UTC)
            .toEpochMilliseconds()

        val itemId = env.saveSprintAsWin(
            SprintState.Finished(
                taskId = taskId,
                dailyPlanItemId = null,
                description = "Ship feature",
                durationSeconds = 1500,
                elapsedSeconds = 1500,
                startTimeEpochMillis = startMillis,
                isPomodoro = true
            )
        )

        assertEquals(env.repository.lastAssignedDailyPlanItemId, itemId)
        val (date, task) = env.repository.addedDailyPlanTasks.single()
        assertEquals(LocalDate(2026, 6, 10), date)
        assertEquals(taskId, task.id)
        assertEquals(Triple(itemId!!, 9 * 60 + 30, 9 * 60 + 55), env.repository.updatedDailyPlanItemTimes.single())
        assertEquals(itemId to DailyPlanItemStatus.Done, env.repository.statusUpdates.single())
    }

    @Test
    fun saveSprintAsWinKeepsTaskThatWasCompletedDuringSprint() = runTest {
        val env = createEnv()
        val taskId = env.repository.addTask(
            taskInput(name = "Finished mid-sprint", status = TaskStatus.Completed)
        )

        val itemId = env.saveSprintAsWin(
            SprintState.Finished(
                taskId = taskId,
                dailyPlanItemId = null,
                description = "Finished mid-sprint",
                durationSeconds = 300,
                elapsedSeconds = 300,
                startTimeEpochMillis = 1_000_000_000L,
                isPomodoro = false
            )
        )

        assertNotNull(itemId)
        assertEquals(taskId, env.repository.addedDailyPlanTasks.single().second.id)
    }

    @Test
    fun upgradeToPomodoroPreservesActiveWorkWithoutPenalizingPausesOrDialogDelay() = runTest {
        val start = LocalDateTime(2026, 6, 10, 10, 0, 0).toInstant(TimeZone.UTC)
        val env = createEnv(initialNow = start)

        assertTrue(env.manager.startSprint(null, "p1", "Write specs", durationSeconds = 300))
        // Work 3 minutes, pause for 10 minutes, work 2 more minutes -> 5m elapsed.
        env.clock.advanceBy(180_000L)
        env.manager.pauseSprint()
        env.clock.advanceBy(600_000L)
        env.manager.resumeSprint()
        env.clock.advanceBy(120_000L)
        env.manager.completeSprintManually()

        val finished = assertIs<SprintState.Finished>(env.manager.state.value)
        assertEquals(300, finished.elapsedSeconds)

        // Wait 5 minutes on the completion dialog before tapping Keep Going.
        env.clock.advanceBy(300_000L)
        env.transition.upgradeToPomodoro()

        val upgraded = assertIs<SprintState.Running>(env.manager.state.value)
        assertTrue(upgraded.isPomodoro)
        assertEquals(1500, upgraded.totalSeconds)
        assertEquals(1200, upgraded.remainingSeconds)
        assertEquals(start.toEpochMilliseconds(), upgraded.startTimeEpochMillis)
    }

    @Test
    fun upgradeToPomodoroAfterLongOngoingSessionAddsFullPomodoroBlock() = runTest {
        val env = createEnv()
        assertTrue(env.manager.startSprint(null, "p1", "Long work", durationSeconds = 2400))
        env.clock.advanceBy(2100_000L) // 35 minutes elapsed
        env.manager.completeSprintManually()

        env.transition.upgradeToPomodoro()

        val upgraded = assertIs<SprintState.Running>(env.manager.state.value)
        assertTrue(upgraded.isPomodoro)
        assertEquals(2100 + 1500, upgraded.totalSeconds)
        assertEquals(1500, upgraded.remainingSeconds)
    }

    @Test
    fun saveAndContinueSavesFirstSessionAndStartsFreshPomodoroWithoutOverwritingItem() = runTest {
        val start = LocalDateTime(2026, 6, 10, 14, 0, 0).toInstant(TimeZone.UTC)
        val env = createEnv(initialNow = start)
        val taskId = env.repository.addTask(taskInput(name = "Refactor"))
        val planItem = DailyPlanItem(
            id = "p1",
            dateEpochDays = LocalDate(2026, 6, 10).toEpochDays().toInt(),
            taskId = taskId,
            title = "Refactor",
            source = DailyPlanItemSource.ExistingTask,
            status = DailyPlanItemStatus.Planned,
            sortOrder = 0,
            addedAtMillis = 0L
        )
        env.repository.setDailyPlans(listOf(DailyPlan(LocalDate(2026, 6, 10), listOf(planItem))))

        assertTrue(env.manager.startSprint(taskId, "p1", "Refactor", durationSeconds = 1500, isPomodoro = true))
        env.clock.advanceBy(1500_000L)
        env.manager.completeSprintManually()

        env.clock.advanceBy(120_000L)
        env.transition.saveAndContinue()

        // First item is marked Done with its 25m window.
        assertEquals(Triple("p1", 14 * 60, 14 * 60 + 25), env.repository.updatedDailyPlanItemTimes.single())
        assertEquals("p1" to DailyPlanItemStatus.Done, env.repository.statusUpdates.single())

        // Second Pomodoro starts fresh for 25m without reusing p1.
        val next = assertIs<SprintState.Running>(env.manager.state.value)
        assertTrue(next.isPomodoro)
        assertEquals(taskId, next.taskId)
        assertNull(next.dailyPlanItemId)
        assertEquals(1500, next.totalSeconds)
        assertEquals(1500, next.remainingSeconds)
        assertEquals(start.toEpochMilliseconds() + 1620_000L, next.startTimeEpochMillis)
    }

    @Test
    fun saveAndBreakAndStartNextTransitionCorrectly() = runTest {
        val env = createEnv()
        val taskId = env.repository.addTask(taskInput(name = "Deep task"))
        assertTrue(env.manager.startSprint(taskId, null, "Deep task", durationSeconds = 1500, isPomodoro = true))
        env.clock.advanceBy(1500_000L)
        env.manager.completeSprintManually()

        env.transition.saveAndBreak()
        val onBreak = assertIs<SprintState.Running>(env.manager.state.value)
        assertTrue(onBreak.isBreak)
        assertEquals(300, onBreak.totalSeconds)
        assertEquals(taskId, onBreak.taskId)
        assertEquals("Deep task", onBreak.description)

        // Break finishes -> startNext starts a fresh Pomodoro for the same task.
        env.clock.advanceBy(300_000L)
        env.manager.completeSprintManually()
        env.transition.startNext()

        val nextFocus = assertIs<SprintState.Running>(env.manager.state.value)
        assertTrue(nextFocus.isPomodoro)
        assertEquals(1500, nextFocus.totalSeconds)
        assertEquals(taskId, nextFocus.taskId)
        assertEquals("Deep task", nextFocus.description)
    }

    private fun taskInput(
        name: String,
        status: TaskStatus = TaskStatus.Open
    ) = TaskWriteInput(
        name = name,
        description = "",
        subtasks = emptyList(),
        status = status,
        priority = TaskPriority.None,
        doDate = null,
        startTimeMinutes = null,
        endTimeMinutes = null,
        repeatRule = RepeatRule.None,
        tagIds = emptyList()
    )

    private fun TestScope.createEnv(
        initialNow: Instant = Instant.fromEpochMilliseconds(1_000_000_000L)
    ): TestEnv {
        val clock = FakeClock(initialNow)
        val repository = FakeCheckItRepository()
        val manager = SprintManager(
            notificationScheduler = NoOpSprintNotificationScheduler(),
            clock = clock,
            scope = backgroundScope
        )
        val saveSprintAsWin = SaveSprintAsWinUseCase(
            repository = repository,
            addTaskToDailyPlan = AddTaskToDailyPlanUseCase(repository),
            addDailyPlanItem = AddDailyPlanItemUseCase(repository),
            updateDailyPlanItemTime = UpdateDailyPlanItemTimeUseCase(repository),
            updateDailyPlanItemStatus = UpdateDailyPlanItemStatusUseCase(repository),
            timeZoneProvider = { TimeZone.UTC }
        )
        val transition = SprintTransitionUseCase(
            sprintManager = manager,
            saveSprintAsWin = saveSprintAsWin,
            getTask = GetTaskUseCase(repository)
        )
        return TestEnv(clock, repository, manager, saveSprintAsWin, transition)
    }

    private data class TestEnv(
        val clock: FakeClock,
        val repository: FakeCheckItRepository,
        val manager: SprintManager,
        val saveSprintAsWin: SaveSprintAsWinUseCase,
        val transition: SprintTransitionUseCase
    )

    private class FakeClock(private var now: Instant) : Clock {
        override fun now(): Instant = now
        fun advanceBy(millis: Long) {
            now = Instant.fromEpochMilliseconds(now.toEpochMilliseconds() + millis)
        }
    }
}
