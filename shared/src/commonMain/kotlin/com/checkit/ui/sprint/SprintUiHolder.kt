package com.checkit.ui.sprint

import com.checkit.domain.DailyPlanItem
import com.checkit.domain.DailyPlanItemStatus
import com.checkit.domain.SprintManager
import com.checkit.domain.SprintState
import com.checkit.domain.TaskItem
import com.checkit.domain.usecase.GetDailyPlanItemUseCase
import com.checkit.domain.usecase.SprintTransitionUseCase
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.time.Clock

/**
 * App-level sprint operations shared by My Day, the app shell, widgets, and
 * notification actions. Keeps the single [SprintManager] instance and its
 * persistence transitions in one place instead of hiding them inside My Day.
 */
class SprintUiHolder(
    private val sprintManager: SprintManager,
    private val sprintTransition: SprintTransitionUseCase,
    private val getDailyPlanItem: GetDailyPlanItemUseCase,
    private val clock: Clock = Clock.System,
    private val timeZoneProvider: () -> TimeZone = { TimeZone.currentSystemDefault() }
) {
    val state: StateFlow<SprintState> = sprintManager.state

    fun startSprint(
        taskId: String? = null,
        dailyPlanItemId: String? = null,
        description: String = "",
        tagIds: List<String> = emptyList(),
        durationSeconds: Int = DEFAULT_SPRINT_SECONDS
    ): Boolean = sprintManager.startSprint(
        taskId = taskId,
        dailyPlanItemId = dailyPlanItemId,
        description = description,
        durationSeconds = durationSeconds,
        isPomodoro = durationSeconds >= POMODORO_THRESHOLD_SECONDS,
        tagIds = tagIds
    )

    fun startSprintWithTask(task: TaskItem, durationSeconds: Int = DEFAULT_SPRINT_SECONDS): Boolean =
        startSprint(
            taskId = task.id,
            description = task.name,
            durationSeconds = durationSeconds,
            tagIds = task.tags.map { it.id }
        )

    fun startSprintForItem(item: DailyPlanItem, durationSeconds: Int = DEFAULT_SPRINT_SECONDS): Boolean {
        if (item.startTimeMinutes != null && item.status != DailyPlanItemStatus.Done) {
            return startOngoingSprintForItem(item)
        }
        return startSprint(
            taskId = item.taskId,
            dailyPlanItemId = item.takeIf { it.status != DailyPlanItemStatus.Done }?.id,
            description = item.title,
            durationSeconds = durationSeconds,
            tagIds = item.tags.map { it.id }
        )
    }

    /**
     * Starts a 5-minute sprint from a notification action or widget. Resolves
     * the item from the repository so callers do not need My Day screen state.
     * Unknown ids fall back to a generic sprint rather than staying silent.
     */
    suspend fun startSprintByItemId(itemId: String? = null): Boolean {
        val item = itemId?.let { getDailyPlanItem(it) }
        return if (item == null) startSprint() else startSprintForItem(item)
    }

    fun pauseSprint() = sprintManager.pauseSprint()

    fun resumeSprint() = sprintManager.resumeSprint()

    fun completeSprint() = sprintManager.completeSprintManually()

    fun dismissFinishedSprint() = sprintManager.dismissFinished()

    suspend fun upgradeToPomodoro() = sprintTransition.upgradeToPomodoro()

    suspend fun saveSprintAsWin() = sprintTransition.saveWin()

    suspend fun saveAndBreak() = sprintTransition.saveAndBreak()

    suspend fun continueNewPomodoro() = sprintTransition.saveAndContinue()

    suspend fun startNextPomodoro() = sprintTransition.startNext()

    /** Starts a sprint that is already in progress from its scheduled start time. */
    private fun startOngoingSprintForItem(item: DailyPlanItem): Boolean {
        val startTimeMinutes = item.startTimeMinutes ?: return false

        val date = LocalDate.fromEpochDays(item.dateEpochDays)
        val scheduledTimeMillis = date.atStartOfDayIn(timeZoneProvider()).toEpochMilliseconds() +
            (startTimeMinutes * 60 * 1000L)
        val nowMillis = clock.now().toEpochMilliseconds()

        val elapsedSeconds = ((nowMillis - scheduledTimeMillis) / 1000).toInt()
        val (durationSeconds, isPomodoro) = when {
            elapsedSeconds < POMODORO_THRESHOLD_SECONDS -> POMODORO_THRESHOLD_SECONDS to true
            else -> (elapsedSeconds + DEFAULT_SPRINT_SECONDS) to false
        }

        return sprintManager.startSprint(
            taskId = item.taskId,
            dailyPlanItemId = item.id,
            description = item.title,
            durationSeconds = durationSeconds,
            isPomodoro = isPomodoro,
            tagIds = item.tags.map { it.id },
            startTimeEpochMillis = if (elapsedSeconds < 0) nowMillis else scheduledTimeMillis
        )
    }

    private companion object {
        const val DEFAULT_SPRINT_SECONDS = 5 * 60
        const val POMODORO_THRESHOLD_SECONDS = 25 * 60
    }
}
