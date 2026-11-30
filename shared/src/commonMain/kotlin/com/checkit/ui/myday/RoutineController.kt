package com.checkit.ui.myday

import com.checkit.domain.routine.RoutineDefaultColorHex
import com.checkit.domain.routine.RoutineStepTemplate
import com.checkit.domain.task.RepeatRule
import com.checkit.ui.UiEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Observes routines + today checks and handles routine actions. */
internal class RoutineController(
    private val deps: MyDayDependencies,
    private val state: MyDayStateHolder,
    private val scope: CoroutineScope
) {
    fun start() {
        scope.launch {
            // Day rollover first: without this, yesterday's checks render
            // until the first toggle of the day.
            runCatching { deps.resetStaleRoutineToday() }
            combine(
                deps.observeRoutines(),
                deps.observeRoutineToday()
            ) { routines, routineToday ->
                routines to routineToday
            }
                .catch { error ->
                    state.sendEvent(UiEvent.ShowSnackbar(error.message ?: "Unable to load routines"))
                }
                .collect { (routines, routineToday) ->
                    state.update {
                        it.copy(
                            routines = routines,
                            routineToday = routineToday
                        )
                    }
                }
        }
    }

    fun toggleStep(routineId: String, stepId: String) {
        scope.launch {
            try {
                deps.toggleRoutineStep(routineId, stepId)
            } catch (error: Exception) {
                state.sendEvent(UiEvent.ShowSnackbar(error.message ?: "Unable to update routine"))
            }
        }
    }

    /**
     * Re-runs the day rollover on foreground return. Idempotent: a fresh
     * store is untouched, so this is safe to call on every resume.
     */
    fun refreshToday() {
        scope.launch {
            runCatching { deps.resetStaleRoutineToday() }
        }
    }

    fun saveRoutine(
        id: String?,
        title: String,
        description: String,
        reminderMinutes: Int?,
        repeatRule: RepeatRule,
        steps: List<RoutineStepTemplate>,
        color: String = RoutineDefaultColorHex
    ) {
        scope.launch {
            try {
                deps.saveRoutine(id, title, description, reminderMinutes, repeatRule, steps, color)
            } catch (error: Exception) {
                state.sendEvent(UiEvent.ShowSnackbar(error.message ?: "Unable to save routine"))
            }
        }
    }

    fun deleteRoutine(id: String) {
        scope.launch {
            try {
                deps.deleteRoutine(id)
            } catch (error: Exception) {
                state.sendEvent(UiEvent.ShowSnackbar(error.message ?: "Unable to delete routine"))
            }
        }
    }

    fun moveRoutine(orderedIds: List<String>) {
        scope.launch {
            try {
                deps.updateRoutineOrder(orderedIds)
            } catch (error: Exception) {
                state.sendEvent(UiEvent.ShowSnackbar(error.message ?: "Unable to reorder routines"))
            }
        }
    }
}
