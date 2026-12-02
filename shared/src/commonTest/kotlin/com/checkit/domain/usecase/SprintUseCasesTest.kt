package com.checkit.domain.usecase

import com.checkit.data.TaskWriteInput
import com.checkit.domain.DailyPlan
import com.checkit.domain.DailyPlanItem
import com.checkit.domain.DailyPlanItemSource
import com.checkit.domain.DailyPlanItemStatus
import com.checkit.domain.task.RepeatRule
import com.checkit.domain.sprint.SprintManager
import com.checkit.domain.sprint.SprintState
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
    fun continueSprintAccumulatesFocusAndSavesOneLinkedPlanItem() = runTest {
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
        env.transition.continueSprint()

        // No database writes until the user explicitly saves.
        assertTrue(env.repository.updatedDailyPlanItemTimes.isEmpty())
        assertTrue(env.repository.statusUpdates.isEmpty())
        assertTrue(env.repository.addedDailyPlanTasks.isEmpty())
        assertTrue(env.repository.addedManualDailyPlanItems.isEmpty())

        val next = assertIs<SprintState.Running>(env.manager.state.value)
        assertTrue(next.isPomodoro)
        assertEquals(taskId, next.taskId)
        assertEquals("p1", next.dailyPlanItemId)
        assertEquals(1500, next.totalSeconds)
        assertEquals(1500, next.remainingSeconds)
        assertEquals(1500, next.carriedFocusSeconds)
        assertEquals(start.toEpochMilliseconds(), next.chainStartTimeEpochMillis)
        assertEquals(start.toEpochMilliseconds() + 1620_000L, next.startTimeEpochMillis)

        env.clock.advanceBy(1500_000L)
        env.manager.completeSprintManually()
        env.transition.saveSprint()

        // One row for the whole 50m chain, linked to the original plan item.
        assertEquals(Triple("p1", 14 * 60, 14 * 60 + 50), env.repository.updatedDailyPlanItemTimes.single())
        assertEquals("p1" to DailyPlanItemStatus.Done, env.repository.statusUpdates.single())
        assertTrue(env.repository.addedDailyPlanTasks.isEmpty())
        assertTrue(env.repository.addedManualDailyPlanItems.isEmpty())
    }

    @Test
    fun breakDoesNotSaveAndContinueKeepsAccumulatedFocus() = runTest {
        val start = LocalDateTime(2026, 6, 10, 9, 0, 0).toInstant(TimeZone.UTC)
        val env = createEnv(initialNow = start)
        val taskId = env.repository.addTask(taskInput(name = "Deep task"))
        assertTrue(env.manager.startSprint(taskId, null, "Deep task", durationSeconds = 1500, isPomodoro = true))
        env.clock.advanceBy(1500_000L)
        env.manager.completeSprintManually()

        env.transition.startBreak()

        // Break transition must not write to the database.
        assertTrue(env.repository.addedDailyPlanTasks.isEmpty())
        assertTrue(env.repository.addedManualDailyPlanItems.isEmpty())
        assertTrue(env.repository.updatedDailyPlanItemTimes.isEmpty())
        assertTrue(env.repository.statusUpdates.isEmpty())

        val onBreak = assertIs<SprintState.Running>(env.manager.state.value)
        assertTrue(onBreak.isBreak)
        assertEquals(300, onBreak.totalSeconds)
        assertEquals(taskId, onBreak.taskId)
        assertEquals("Deep task", onBreak.description)
        assertEquals(1500, onBreak.carriedFocusSeconds)
        assertEquals(start.toEpochMilliseconds(), onBreak.chainStartTimeEpochMillis)

        // Break finishes -> continue starts a fresh Pomodoro for the same task.
        env.clock.advanceBy(300_000L)
        env.manager.completeSprintManually()
        val breakFinished = assertIs<SprintState.Finished>(env.manager.state.value)
        assertTrue(breakFinished.isBreak)
        assertEquals(1500, breakFinished.totalFocusSeconds)
        env.transition.continueSprint()

        assertTrue(env.repository.addedDailyPlanTasks.isEmpty())
        val nextFocus = assertIs<SprintState.Running>(env.manager.state.value)
        assertTrue(nextFocus.isPomodoro)
        assertEquals(1500, nextFocus.totalSeconds)
        assertEquals(taskId, nextFocus.taskId)
        assertEquals("Deep task", nextFocus.description)
        assertEquals(1500, nextFocus.carriedFocusSeconds)
        assertEquals(start.toEpochMilliseconds(), nextFocus.chainStartTimeEpochMillis)

        env.clock.advanceBy(1500_000L)
        env.manager.completeSprintManually()
        env.transition.saveSprint()

        // Break time is excluded: 25m + 25m = 50m focus.
        val (_, task) = env.repository.addedDailyPlanTasks.single()
        assertEquals(taskId, task.id)
        assertEquals(
            Triple(env.repository.lastAssignedDailyPlanItemId, 9 * 60, 9 * 60 + 50),
            env.repository.updatedDailyPlanItemTimes.single()
        )
    }

    @Test
    fun repeatedContinueAndSaveInsertsSingleAdHocEntry() = runTest {
        val start = LocalDateTime(2026, 6, 10, 9, 0, 0).toInstant(TimeZone.UTC)
        val env = createEnv(initialNow = start)
        assertTrue(env.manager.startSprint(null, null, "Write report", durationSeconds = 300))
        env.clock.advanceBy(300_000L)
        env.manager.completeSprintManually()

        repeat(2) {
            env.transition.continueSprint()
            assertTrue(env.repository.addedManualDailyPlanItems.isEmpty())

            env.clock.advanceBy(300_000L)
            env.manager.completeSprintManually()
        }

        env.transition.saveSprint()

        val added = env.repository.addedManualDailyPlanItems.single()
        assertEquals("Write report", added.title)
        assertEquals(9 * 60, added.startTimeMinutes)
        assertEquals(9 * 60 + 15, added.endTimeMinutes)
        assertEquals(DailyPlanItemStatus.Done, added.status)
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
            saveSprintUseCase = saveSprintAsWin,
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
