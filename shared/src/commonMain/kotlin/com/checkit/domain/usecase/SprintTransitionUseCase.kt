package com.checkit.domain.usecase

import com.checkit.domain.sprint.SprintManager
import com.checkit.domain.sprint.SprintState

class SprintTransitionUseCase(
    private val sprintManager: SprintManager,
    private val saveSprintUseCase: SaveSprintAsWinUseCase,
    private val getTask: GetTaskUseCase
) {
    suspend fun saveSprint() {
        val finished = sprintManager.takeFinished() ?: return
        saveSprintUseCase(finished)
    }

    /**
     * Starts a break without writing the finished focus session to the database.
     * Focus time is carried forward so the eventual save records the whole chain
     * as a single entry.
     */
    suspend fun startBreak() {
        val finished = sprintManager.takeFinished() ?: return

        startSession(
            finished = finished,
            description = finished.description,
            durationSeconds = DEFAULT_BREAK_SECONDS,
            isBreak = true
        )
    }

    /**
     * Starts the next focus session from either a finished focus session or a
     * break. Nothing is written to the database; the accumulated focus time and
     * chain start are preserved until the user explicitly saves.
     */
    suspend fun continueSprint() {
        val finished = sprintManager.takeFinished() ?: return
        val taskName = finished.taskId?.let { getTask(it)?.name }

        startSession(
            finished = finished,
            description = taskName ?: finished.description,
            durationSeconds = DEFAULT_POMODORO_SECONDS,
            isPomodoro = true
        )
    }

    suspend fun upgradeToPomodoro() {
        val finished = sprintManager.takeFinished() ?: return
        // Extend the active session; the eventual save writes one entry.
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
            initialElapsedSeconds = initialElapsed,
            carriedFocusSeconds = finished.carriedFocusSeconds,
            chainStartTimeEpochMillis = finished.chainStartTimeEpochMillis
        )
    }

    private fun startSession(
        finished: SprintState.Finished,
        description: String,
        durationSeconds: Int,
        isPomodoro: Boolean = false,
        isBreak: Boolean = false
    ) {
        sprintManager.startSprint(
            taskId = finished.taskId,
            dailyPlanItemId = finished.dailyPlanItemId,
            description = description,
            durationSeconds = durationSeconds,
            isPomodoro = isPomodoro,
            isBreak = isBreak,
            tagIds = finished.tagIds,
            carriedFocusSeconds = finished.totalFocusSeconds,
            chainStartTimeEpochMillis = finished.chainStartTimeEpochMillis
        )
    }

    private companion object {
        const val DEFAULT_POMODORO_SECONDS = 25 * 60
        const val DEFAULT_BREAK_SECONDS = 5 * 60
        const val MIN_UPGRADE_REMAINING_SECONDS = 60
    }
}
