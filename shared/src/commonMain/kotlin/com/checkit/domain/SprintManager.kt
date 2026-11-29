package com.checkit.domain

import com.checkit.notifications.SprintNotificationScheduler
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds

sealed interface SprintState {
    data object Idle : SprintState

    data class Running(
        val taskId: String?,
        val dailyPlanItemId: String?,
        val description: String,
        val totalSeconds: Int,
        val remainingSeconds: Int,
        val startTimeEpochMillis: Long,
        /** Wall-clock deadline used to recompute remaining while running. */
        val endsAtEpochMillis: Long,
        val isPomodoro: Boolean = false,
        val isBreak: Boolean = false,
        val tagIds: List<String> = emptyList()
    ) : SprintState

    data class Paused(
        val runningState: Running,
        val remainingSecondsAtPause: Int
    ) : SprintState

    data class Finished(
        val taskId: String?,
        val dailyPlanItemId: String?,
        val description: String,
        val durationSeconds: Int,
        val elapsedSeconds: Int,
        val startTimeEpochMillis: Long,
        val isPomodoro: Boolean,
        val isBreak: Boolean = false,
        val tagIds: List<String> = emptyList()
    ) : SprintState
}

class SprintManager(
    private val notificationScheduler: SprintNotificationScheduler,
    private val clock: Clock = Clock.System,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
) {
    private val lock = SynchronizedObject()
    private val _state = MutableStateFlow<SprintState>(SprintState.Idle)
    val state: StateFlow<SprintState> = _state.asStateFlow()

    private var timerJob: Job? = null

    /**
     * Starts a sprint when idle or after a finished session.
     * Returns false if a sprint is already running or paused (does not overwrite).
     */
    fun startSprint(
        taskId: String?,
        dailyPlanItemId: String?,
        description: String,
        durationSeconds: Int = 300,
        isPomodoro: Boolean = false,
        isBreak: Boolean = false,
        tagIds: List<String> = emptyList(),
        startTimeEpochMillis: Long? = null,
        initialElapsedSeconds: Int = 0
    ): Boolean {
        val running = synchronized(lock) {
            when (_state.value) {
                is SprintState.Running, is SprintState.Paused -> return false
                is SprintState.Idle, is SprintState.Finished -> Unit
            }

            val safeDuration = durationSeconds.coerceAtLeast(1)
            val now = clock.now().toEpochMilliseconds()
            val start = startTimeEpochMillis ?: now
            val endsAt = if (initialElapsedSeconds > 0) {
                val safeInitial = initialElapsedSeconds.coerceIn(0, (safeDuration - 1).coerceAtLeast(0))
                now + (safeDuration - safeInitial) * 1000L
            } else {
                start + safeDuration * 1000L
            }
            val initialRemaining = ((endsAt - now + 999L) / 1000L).toInt().coerceIn(1, safeDuration)
            val created = SprintState.Running(
                taskId = taskId,
                dailyPlanItemId = dailyPlanItemId,
                description = description.ifBlank {
                    if (isBreak) "Short Break" else if (isPomodoro) "Deep Focus" else "Quick Sprint"
                },
                totalSeconds = safeDuration,
                remainingSeconds = initialRemaining,
                startTimeEpochMillis = start,
                endsAtEpochMillis = endsAt,
                isPomodoro = isPomodoro,
                isBreak = isBreak,
                tagIds = tagIds
            )
            timerJob?.cancel()
            _state.value = created
            startTimerLocked()
            created
        }
        notificationScheduler.startPersistentNotification(running)
        return true
    }

    fun pauseSprint() {
        val frozen = synchronized(lock) {
            val current = _state.value as? SprintState.Running ?: return
            timerJob?.cancel()
            timerJob = null
            val remaining = remainingSeconds(current)
            val updated = current.copy(remainingSeconds = remaining)
            _state.value = SprintState.Paused(updated, remaining)
            updated
        }
        notificationScheduler.updatePersistentNotification(frozen, isPaused = true)
    }

    fun resumeSprint() {
        var resumedRunning: SprintState.Running? = null
        var completedFinished: SprintState.Finished? = null

        synchronized(lock) {
            val current = _state.value as? SprintState.Paused ?: return
            val remaining = current.remainingSecondsAtPause.coerceAtLeast(0)
            if (remaining <= 0) {
                completedFinished = finishWithRemainingLocked(current.runningState, remainingSeconds = 0)
            } else {
                val now = clock.now().toEpochMilliseconds()
                val running = current.runningState.copy(
                    remainingSeconds = remaining,
                    endsAtEpochMillis = now + remaining * 1000L
                )
                _state.value = running
                startTimerLocked()
                resumedRunning = running
            }
        }

        resumedRunning?.let {
            // Re-assert foreground service in case it was stopped while paused.
            notificationScheduler.startPersistentNotification(it)
        }
        completedFinished?.let { notifyFinished(it) }
    }

    fun completeSprintManually() {
        val finished = synchronized(lock) {
            when (val current = _state.value) {
                is SprintState.Running -> finishWithRemainingLocked(current, remainingSeconds(current))
                is SprintState.Paused -> finishWithRemainingLocked(current.runningState, current.remainingSecondsAtPause)
                else -> null
            }
        } ?: return
        notifyFinished(finished)
    }

    /**
     * Atomically takes a finished sprint (transitions to Idle) so save can only run once.
     * Cancels persistent notification if still showing.
     */
    fun takeFinished(): SprintState.Finished? {
        val finished = synchronized(lock) {
            val current = _state.value as? SprintState.Finished ?: return null
            _state.value = SprintState.Idle
            current
        }
        notificationScheduler.cancelNotification()
        return finished
    }

    fun dismissFinished() {
        val dismissed = synchronized(lock) {
            if (_state.value !is SprintState.Finished) return
            _state.value = SprintState.Idle
            true
        }
        if (dismissed) {
            notificationScheduler.cancelNotification()
        }
    }

    private fun startTimerLocked() {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (true) {
                delay(200.milliseconds)
                var updatedRunning: SprintState.Running? = null
                var finished: SprintState.Finished? = null
                var shouldStop = false

                synchronized(lock) {
                    val current = _state.value
                    if (current !is SprintState.Running) {
                        shouldStop = true
                        return@synchronized
                    }
                    val remaining = remainingSeconds(current)
                    if (remaining <= 0) {
                        finished = finishWithRemainingLocked(current, remainingSeconds = 0)
                        shouldStop = true
                    } else if (remaining != current.remainingSeconds) {
                        val updated = current.copy(remainingSeconds = remaining)
                        _state.value = updated
                        updatedRunning = updated
                    }
                }

                updatedRunning?.let { notificationScheduler.updatePersistentNotification(it, isPaused = false) }
                finished?.let { notifyFinished(it) }
                if (shouldStop) break
            }
        }
    }

    private fun remainingSeconds(running: SprintState.Running): Int {
        val now = clock.now().toEpochMilliseconds()
        val millisLeft = running.endsAtEpochMillis - now
        if (millisLeft <= 0L) return 0
        return ((millisLeft + 999L) / 1000L).toInt().coerceAtMost(running.totalSeconds)
    }

    private fun finishWithRemainingLocked(
        running: SprintState.Running,
        remainingSeconds: Int
    ): SprintState.Finished {
        timerJob?.cancel()
        timerJob = null
        val remaining = remainingSeconds.coerceIn(0, running.totalSeconds)
        val elapsed = (running.totalSeconds - remaining).coerceIn(0, running.totalSeconds)
        val finished = SprintState.Finished(
            taskId = running.taskId,
            dailyPlanItemId = running.dailyPlanItemId,
            description = running.description,
            durationSeconds = running.totalSeconds,
            elapsedSeconds = elapsed,
            startTimeEpochMillis = running.startTimeEpochMillis,
            isPomodoro = running.isPomodoro,
            isBreak = running.isBreak,
            tagIds = running.tagIds
        )
        _state.value = finished
        return finished
    }

    private fun notifyFinished(finished: SprintState.Finished) {
        notificationScheduler.cancelNotification()
        scope.launch {
            notificationScheduler.showFinishedNotification(finished)
        }
    }
}
