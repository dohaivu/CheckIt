package com.checkit.ui.myday

import com.checkit.domain.DailyPlanItem
import com.checkit.domain.DailyPlanItemStatus
import com.checkit.domain.TaskItem
import com.checkit.ui.UiEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.time.Clock

/** Handles sprints: starting (incl. from items/editor/tasks), quick sprint sheet, and pomodoro transitions. */
internal class SprintController(
    private val deps: MyDayDependencies,
    private val state: MyDayStateHolder,
    private val scope: CoroutineScope,
    private val clock: Clock = Clock.System,
    private val timeZoneProvider: () -> TimeZone = { TimeZone.currentSystemDefault() }
) {
    fun executeFabAction(action: FabAction) {
        when (action) {
            is FabAction.QuickSprint -> {
                openQuickSprint()
                setLastFabAction(action)
            }
            is FabAction.TagSprint -> {
                val tag = action.tag
                startSprint(description = tag.name, tagIds = listOf(tag.id))
                setLastFabAction(action)
            }
        }
    }

    fun setLastFabAction(action: FabAction) {
        scope.launch {
            when (action) {
                is FabAction.QuickSprint -> deps.settingsRepository.setLastFabAction("QuickSprint", null)
                is FabAction.TagSprint -> deps.settingsRepository.setLastFabAction("TagSprint", action.tag.id)
            }
        }
    }

    fun startSprint(
        taskId: String? = null,
        dailyPlanItemId: String? = null,
        description: String = "",
        tagIds: List<String> = emptyList(),
        durationSeconds: Int = DEFAULT_SPRINT_SECONDS
    ) {
        val started = deps.sprintManager.startSprint(
            taskId = taskId,
            dailyPlanItemId = dailyPlanItemId,
            description = description,
            durationSeconds = durationSeconds,
            isPomodoro = durationSeconds >= POMODORO_THRESHOLD_SECONDS,
            tagIds = tagIds
        )
        if (started) {
            dismissQuickSprint()
        } else {
            state.sendEvent(UiEvent.ShowSnackbar("A sprint is already in progress"))
        }
    }

    /**
     * Starts a 5-minute sprint from a notification action or widget — no sheet.
     * Links to the item when it is still unfinished, otherwise generic.
     * Unknown ids fall back to a generic sprint rather than staying silent.
     */
    fun startSprintByItemId(itemId: String? = null) {
        val item = itemId?.let { id -> state.uiState.value.items.firstOrNull { it.id == id } }
        startSprint(
            taskId = item?.taskId,
            dailyPlanItemId = item?.takeIf { it.status != DailyPlanItemStatus.Done }?.id,
            description = item?.title.orEmpty(),
            tagIds = item?.tags?.map { it.id }.orEmpty()
        )
    }

    fun startSprintWithTask(task: TaskItem, durationSeconds: Int = DEFAULT_SPRINT_SECONDS) {
        val started = deps.sprintManager.startSprint(
            taskId = task.id,
            dailyPlanItemId = null,
            description = task.name,
            durationSeconds = durationSeconds,
            isPomodoro = durationSeconds >= POMODORO_THRESHOLD_SECONDS,
            tagIds = task.tags.map { it.id }
        )
        if (started) {
            dismissQuickSprint()
        } else {
            state.sendEvent(UiEvent.ShowSnackbar("A sprint is already in progress"))
        }
    }

    fun startSprintWithChoice(choice: SprintChoice, durationSeconds: Int = DEFAULT_SPRINT_SECONDS) {
        when (choice) {
            is SprintChoice.Task -> startSprintWithTask(choice.task, durationSeconds)
            is SprintChoice.PlanItem -> startSprintForItem(choice.item, durationSeconds)
        }
    }

    fun startSprintForItem(item: DailyPlanItem, durationSeconds: Int = DEFAULT_SPRINT_SECONDS) {
        if (item.startTimeMinutes != null && item.status != DailyPlanItemStatus.Done) {
            startOngoingSprintForItem(item)
        } else {
            // If the item is already Done, we start a NEW session (new daily plan item) on finish.
            val itemId = if (item.status == DailyPlanItemStatus.Done) null else item.id
            val success = deps.sprintManager.startSprint(
                taskId = item.taskId,
                dailyPlanItemId = itemId,
                description = item.title,
                durationSeconds = durationSeconds,
                isPomodoro = durationSeconds >= POMODORO_THRESHOLD_SECONDS,
                tagIds = item.tags.map { it.id }
            )
            if (success) {
                dismissQuickSprint()
            } else {
                state.sendEvent(UiEvent.ShowSnackbar("A sprint is already in progress"))
            }
        }
    }

    private fun startOngoingSprintForItem(item: DailyPlanItem) {
        val startTimeMinutes = item.startTimeMinutes ?: return

        val date = LocalDate.fromEpochDays(item.dateEpochDays)
        val scheduledTimeMillis = date.atStartOfDayIn(timeZoneProvider()).toEpochMilliseconds() + (startTimeMinutes * 60 * 1000L)
        val nowMillis = clock.now().toEpochMilliseconds()

        val elapsedSeconds = ((nowMillis - scheduledTimeMillis) / 1000).toInt()
        val pomodoroDurationSeconds = POMODORO_THRESHOLD_SECONDS
        val gracePeriodSeconds = DEFAULT_SPRINT_SECONDS

        val (durationSeconds, isPomodoro) = when {
            elapsedSeconds < 0 -> pomodoroDurationSeconds to true
            elapsedSeconds < pomodoroDurationSeconds -> pomodoroDurationSeconds to true
            else -> (elapsedSeconds + gracePeriodSeconds) to false
        }

        val success = deps.sprintManager.startSprint(
            taskId = item.taskId,
            dailyPlanItemId = item.id,
            description = item.title,
            durationSeconds = durationSeconds,
            isPomodoro = isPomodoro,
            tagIds = item.tags.map { it.id },
            startTimeEpochMillis = if (elapsedSeconds < 0) nowMillis else scheduledTimeMillis
        )

        if (success) {
            dismissQuickSprint()
        } else {
            state.sendEvent(UiEvent.ShowSnackbar("A sprint is already in progress"))
        }
    }

    fun startSprintFromEditor() {
        val editor = state.uiState.value.itemEditor ?: return
        val itemId = editor.itemId ?: return
        val planItem = state.uiState.value.items.firstOrNull { it.id == itemId } ?: return

        startSprintForItem(planItem)
        state.update { it.copy(itemEditor = null) }
    }

    fun openQuickSprint() {
        state.update { it.copy(showQuickSprintSheet = true) }
    }

    fun dismissQuickSprint() {
        state.update { it.copy(showQuickSprintSheet = false) }
    }

    fun pauseSprint() = deps.sprintManager.pauseSprint()
    fun resumeSprint() = deps.sprintManager.resumeSprint()
    fun completeSprint() = deps.sprintManager.completeSprintManually()

    fun upgradeToPomodoro() {
        scope.launch { deps.sprintTransition.upgradeToPomodoro() }
    }

    fun saveSprintAsWin() {
        scope.launch { deps.sprintTransition.saveWin() }
    }

    fun saveAndBreak() {
        scope.launch { deps.sprintTransition.saveAndBreak() }
    }

    fun continueNewPomodoro() {
        scope.launch { deps.sprintTransition.saveAndContinue() }
    }

    fun startNextPomodoro() {
        scope.launch { deps.sprintTransition.startNext() }
    }

    fun dismissFinishedSprint() = deps.sprintManager.dismissFinished()

    private companion object {
        const val DEFAULT_SPRINT_SECONDS = 5 * 60
        const val POMODORO_THRESHOLD_SECONDS = 25 * 60
    }
}
