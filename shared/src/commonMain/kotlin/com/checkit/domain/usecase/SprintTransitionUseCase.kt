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

    /**
     * Starts a break without writing the finished focus session to the database.
     * Focus time is carried forward so the eventual save records the whole chain
     * as a single entry.
     */
    suspend fun startBreak() {
        val finished = sprintManager.takeFinished() ?: return

        sprintManager.startSprint(
            taskId = finished.taskId,
            dailyPlanItemId = finished.dailyPlanItemId,
            description = finished.description,
            durationSeconds = DEFAULT_BREAK_SECONDS,
            isBreak = true,
            tagIds = finished.tagIds,
            carriedFocusSeconds = finished.accumulatedFocusSeconds(),
            chainStartTimeEpochMillis = finished.chainStartTimeEpochMillis
        )
    }

    /**
     * Starts the next pomodoro without writing the finished focus session to the
     * database. The accumulated focus time and original chain start are preserved
     * so the eventual single save covers the whole chain.
     */
    suspend fun continueSprint() {
        val finished = sprintManager.takeFinished() ?: return
        val taskName = finished.taskId?.let { getTask(it)?.name }

        sprintManager.startSprint(
            taskId = finished.taskId,
            dailyPlanItemId = finished.dailyPlanItemId,
            description = taskName ?: finished.description,
            durationSeconds = DEFAULT_POMODORO_SECONDS,
            isPomodoro = true,
            tagIds = finished.tagIds,
            carriedFocusSeconds = finished.accumulatedFocusSeconds(),
            chainStartTimeEpochMillis = finished.chainStartTimeEpochMillis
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
            tagIds = finished.tagIds,
            carriedFocusSeconds = finished.accumulatedFocusSeconds(),
            chainStartTimeEpochMillis = finished.chainStartTimeEpochMillis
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

    /** Break elapsed time is not focus time, so only the carried total counts. */
    private fun SprintState.Finished.accumulatedFocusSeconds(): Int =
        if (isBreak) carriedFocusSeconds else carriedFocusSeconds + elapsedSeconds

    private companion object {
        const val DEFAULT_POMODORO_SECONDS = 25 * 60
        const val DEFAULT_BREAK_SECONDS = 5 * 60
        const val MIN_UPGRADE_REMAINING_SECONDS = 60
    }
}
