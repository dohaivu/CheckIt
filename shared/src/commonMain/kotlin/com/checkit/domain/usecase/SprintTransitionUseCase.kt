package com.checkit.domain.usecase

import com.checkit.domain.SprintManager
import com.checkit.domain.SprintState

class SprintTransitionUseCase(
    private val sprintManager: SprintManager,
    private val saveSprintAsWin: SaveSprintAsWinUseCase,
    private val getTask: GetTaskUseCase
) {
    suspend fun saveWin() {
        val finished = sprintManager.takeFinished() ?: return
        saveSprintAsWin(finished)
    }

    suspend fun saveAndBreak() {
        val finished = sprintManager.takeFinished() ?: return
        saveSprintAsWin(finished)

        sprintManager.startSprint(
            taskId = finished.taskId,
            dailyPlanItemId = null,
            description = finished.description,
            durationSeconds = DEFAULT_BREAK_SECONDS,
            isBreak = true,
            tagIds = finished.tagIds
        )
    }

    suspend fun saveAndContinue() {
        val finished = sprintManager.takeFinished() ?: return
        saveSprintAsWin(finished)

        val taskName = finished.taskId?.let { getTask(it)?.name }

        // Start a fresh Pomodoro session (do not reuse the already-saved dailyPlanItemId or
        // original startTimeEpochMillis, which would overwrite the previous session's time slot
        // and subtract pauses/dialog wait time).
        sprintManager.startSprint(
            taskId = finished.taskId,
            dailyPlanItemId = null,
            description = taskName ?: finished.description,
            durationSeconds = DEFAULT_POMODORO_SECONDS,
            isPomodoro = true,
            tagIds = finished.tagIds
        )
    }

    suspend fun startNext() {
        val finished = sprintManager.takeFinished() ?: return

        val taskName = finished.taskId?.let { getTask(it)?.name }

        sprintManager.startSprint(
            taskId = finished.taskId,
            dailyPlanItemId = finished.dailyPlanItemId,
            description = taskName ?: finished.description,
            durationSeconds = DEFAULT_POMODORO_SECONDS,
            isPomodoro = true,
            tagIds = finished.tagIds
        )
    }

    suspend fun upgradeToPomodoro() {
        val finished = sprintManager.takeFinished() ?: return
        // No saveWin yet, we are extending the active session.
        val activeElapsed = finished.elapsedSeconds.coerceAtLeast(0)
        val totalDuration = if (activeElapsed < DEFAULT_POMODORO_SECONDS) {
            DEFAULT_POMODORO_SECONDS
        } else {
            activeElapsed + DEFAULT_POMODORO_SECONDS
        }
        val initialElapsed = activeElapsed.coerceAtMost(totalDuration - MIN_UPGRADE_REMAINING_SECONDS)

        sprintManager.startSprint(
            taskId = finished.taskId,
            dailyPlanItemId = finished.dailyPlanItemId,
            description = finished.description,
            durationSeconds = totalDuration,
            isPomodoro = true,
            tagIds = finished.tagIds,
            startTimeEpochMillis = finished.startTimeEpochMillis,
            initialElapsedSeconds = initialElapsed
        )
    }

    private companion object {
        const val DEFAULT_POMODORO_SECONDS = 25 * 60
        const val DEFAULT_BREAK_SECONDS = 5 * 60
        const val MIN_UPGRADE_REMAINING_SECONDS = 60
    }
}
