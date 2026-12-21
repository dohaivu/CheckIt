package com.checkit.domain.usecase

import com.checkit.data.CheckItRepository
import com.checkit.domain.DailyPlanItemSource
import com.checkit.domain.DailyPlanItemStatus
import com.checkit.domain.sprint.SprintState
import kotlinx.coroutines.flow.first
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

class SaveSprintAsWinUseCase(
    private val repository: CheckItRepository,
    private val addTaskToDailyPlan: AddTaskToDailyPlanUseCase,
    private val addDailyPlanItem: AddDailyPlanItemUseCase,
    private val updateDailyPlanItemTime: UpdateDailyPlanItemTimeUseCase,
    private val updateDailyPlanItemStatus: UpdateDailyPlanItemStatusUseCase,
    private val timeZoneProvider: () -> TimeZone = { TimeZoneContext.System.currentTimeZone() }
) {
    suspend operator fun invoke(finished: SprintState.Finished): String? {
        if (finished.isBreak) return null

        val startInstant = Instant.fromEpochMilliseconds(finished.chainStartTimeEpochMillis)
        val startDateTime = startInstant.toLocalDateTime(timeZoneProvider())
        val sessionDate = startDateTime.date
        val startMinutes = startDateTime.hour * 60 + startDateTime.minute
        val durationMinutes = (finished.totalFocusSeconds / 60).coerceAtLeast(1)
        val endMinutes = (startMinutes + durationMinutes).coerceAtMost(MINUTES_PER_DAY)

        val taskId = finished.taskId
        val dailyPlanItemId = finished.dailyPlanItemId

        return if (dailyPlanItemId != null) {
            updateDailyPlanItemTime(dailyPlanItemId, startMinutes, endMinutes)
            updateDailyPlanItemStatus(dailyPlanItemId, DailyPlanItemStatus.Done)
            dailyPlanItemId
        } else if (taskId != null) {
            val board = repository.observeTaskBoard(onlyOpen = false).first()
            val task = board.tasksById[taskId] ?: return null

            val itemId = addTaskToDailyPlan(sessionDate, task)

            updateDailyPlanItemTime(itemId, startMinutes, endMinutes)
            updateDailyPlanItemStatus(itemId, DailyPlanItemStatus.Done)
            itemId
        } else {
            addDailyPlanItem(
                date = sessionDate,
                title = finished.description,
                note = "Sprint session (${durationMinutes}m)",
                startTimeMinutes = startMinutes,
                endTimeMinutes = endMinutes,
                source = DailyPlanItemSource.MyDayTask,
                status = DailyPlanItemStatus.Done,
                tagIds = finished.tagIds
            )
        }
    }

    private companion object {
        const val MINUTES_PER_DAY = 24 * 60
    }
}
