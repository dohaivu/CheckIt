package com.checkit.ui.sprint

import com.checkit.domain.DailyPlan
import com.checkit.domain.DailyPlanItem
import com.checkit.domain.DailyPlanItemSource
import com.checkit.domain.DailyPlanItemStatus
import com.checkit.domain.sprint.SprintManager
import com.checkit.domain.sprint.SprintState
import com.checkit.domain.usecase.AddDailyPlanItemUseCase
import com.checkit.domain.usecase.AddTaskToDailyPlanUseCase
import com.checkit.domain.usecase.GetDailyPlanItemUseCase
import com.checkit.domain.usecase.GetTaskUseCase
import com.checkit.domain.usecase.SaveSprintAsWinUseCase
import com.checkit.domain.usecase.SprintTransitionUseCase
import com.checkit.domain.usecase.UpdateDailyPlanItemStatusUseCase
import com.checkit.domain.usecase.UpdateDailyPlanItemTimeUseCase
import com.checkit.notifications.NoOpSprintNotificationScheduler
import com.checkit.ui.tasks.FakeCheckItRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SprintUiHolderTest {

    @Test
    fun startSprintByItemIdResolvesItemFromRepositoryWithoutMyDayState() = runTest {
        val repository = FakeCheckItRepository()
        val date = LocalDate(2026, 1, 1)
        val item = dailyPlanItem(id = "plan-1", date = date, status = DailyPlanItemStatus.Planned)
        repository.setDailyPlans(listOf(DailyPlan(date = date, items = listOf(item))))
        val holder = createHolder(repository, backgroundScope)

        assertTrue(holder.startSprintByItemId(item.id))

        val running = assertIs<SprintState.Running>(holder.state.value)
        assertEquals("plan-1", running.dailyPlanItemId)
        assertEquals("Deep Work", running.description)
    }

    @Test
    fun startSprintByItemIdFallsBackToGenericSprintForUnknownId() = runTest {
        val holder = createHolder(FakeCheckItRepository(), backgroundScope)

        assertTrue(holder.startSprintByItemId("missing"))

        val running = assertIs<SprintState.Running>(holder.state.value)
        assertNull(running.dailyPlanItemId)
        assertEquals("Quick Sprint", running.description)
    }

    @Test
    fun startSprintByItemIdStartsNewSessionForDoneItem() = runTest {
        val repository = FakeCheckItRepository()
        val date = LocalDate(2026, 1, 1)
        val item = dailyPlanItem(id = "plan-2", date = date, status = DailyPlanItemStatus.Done)
        repository.setDailyPlans(listOf(DailyPlan(date = date, items = listOf(item))))
        val holder = createHolder(repository, backgroundScope)

        assertTrue(holder.startSprintByItemId(item.id))

        val running = assertIs<SprintState.Running>(holder.state.value)
        assertNull(running.dailyPlanItemId)
        assertEquals("Deep Work", running.description)
    }

    private fun createHolder(
        repository: FakeCheckItRepository,
        sprintScope: CoroutineScope
    ): SprintUiHolder {
        val sprintManager = SprintManager(
            notificationScheduler = NoOpSprintNotificationScheduler(),
            scope = sprintScope
        )
        val transition = SprintTransitionUseCase(
            sprintManager = sprintManager,
            saveSprintUseCase = SaveSprintAsWinUseCase(
                repository = repository,
                addTaskToDailyPlan = AddTaskToDailyPlanUseCase(repository),
                addDailyPlanItem = AddDailyPlanItemUseCase(repository),
                updateDailyPlanItemTime = UpdateDailyPlanItemTimeUseCase(repository),
                updateDailyPlanItemStatus = UpdateDailyPlanItemStatusUseCase(repository)
            ),
            getTask = GetTaskUseCase(repository)
        )
        return SprintUiHolder(
            sprintManager = sprintManager,
            sprintTransition = transition,
            getDailyPlanItem = GetDailyPlanItemUseCase(repository)
        )
    }

    private fun dailyPlanItem(
        id: String,
        date: LocalDate,
        status: DailyPlanItemStatus
    ) = DailyPlanItem(
        id = id,
        dateEpochDays = date.toEpochDays().toInt(),
        title = "Deep Work",
        source = DailyPlanItemSource.MyDayTask,
        status = status,
        sortOrder = 0,
        addedAtMillis = 0L
    )
}
