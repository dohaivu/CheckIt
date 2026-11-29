package com.checkit.ui.myday

import com.checkit.domain.DailyPlanItem
import com.checkit.domain.TaskItem
import com.checkit.ui.UiEvent
import com.checkit.ui.sprint.SprintUiHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * My Day-specific sprint orchestration: the FAB, quick sprint sheet, and
 * starting a sprint from a My Day item/editor. Generic sprint lifecycle lives
 * in [SprintUiHolder].
 */
internal class MyDaySprintController(
    private val deps: MyDayDependencies,
    private val sprint: SprintUiHolder,
    private val state: MyDayStateHolder,
    private val scope: CoroutineScope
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
        val started = sprint.startSprint(
            taskId = taskId,
            dailyPlanItemId = dailyPlanItemId,
            description = description,
            tagIds = tagIds,
            durationSeconds = durationSeconds
        )
        if (started) {
            dismissQuickSprint()
        } else {
            showSprintInProgress()
        }
    }

    fun startSprintWithTask(task: TaskItem, durationSeconds: Int = DEFAULT_SPRINT_SECONDS) {
        if (sprint.startSprintWithTask(task, durationSeconds)) {
            dismissQuickSprint()
        } else {
            showSprintInProgress()
        }
    }

    fun startSprintWithChoice(choice: SprintChoice, durationSeconds: Int = DEFAULT_SPRINT_SECONDS) {
        when (choice) {
            is SprintChoice.Task -> startSprintWithTask(choice.task, durationSeconds)
            is SprintChoice.PlanItem -> startSprintForItem(choice.item, durationSeconds)
        }
    }

    fun startSprintForItem(item: DailyPlanItem, durationSeconds: Int = DEFAULT_SPRINT_SECONDS) {
        if (sprint.startSprintForItem(item, durationSeconds)) {
            dismissQuickSprint()
        } else {
            showSprintInProgress()
        }
    }

    fun startSprintFromEditor() {
        val editor = state.uiState.value.itemEditor ?: return
        val itemId = editor.itemId ?: return
        scope.launch {
            if (sprint.startSprintByItemId(itemId)) {
                state.update { it.copy(itemEditor = null) }
            } else {
                showSprintInProgress()
            }
        }
    }

    fun openQuickSprint() {
        state.update { it.copy(showQuickSprintSheet = true) }
    }

    fun dismissQuickSprint() {
        state.update { it.copy(showQuickSprintSheet = false) }
    }

    private fun showSprintInProgress() {
        state.sendEvent(UiEvent.ShowSnackbar("A sprint is already in progress"))
    }

    private companion object {
        const val DEFAULT_SPRINT_SECONDS = 5 * 60
    }
}
