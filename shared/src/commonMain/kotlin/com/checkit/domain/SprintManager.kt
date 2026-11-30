package com.checkit.domain

import com.checkit.notifications.SprintNotificationScheduler
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Clock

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
        val tagIds: List<String> = emptyList(),
        /** Focus seconds accumulated from earlier sessions in the same chain. */
        val carriedFocusSeconds: Int = 0,
        /** Wall-clock start of the first focus session in the chain. */
        val chainStartTimeEpochMillis: Long = startTimeEpochMillis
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
        val tagIds: List<String> = emptyList(),
        /** Focus seconds accumulated from earlier sessions in the same chain. */
        val carriedFocusSeconds: Int = 0,
        /** Wall-clock start of the first focus session in the chain. */
        val chainStartTimeEpochMillis: Long = startTimeEpochMillis
    ) : SprintState {
        /** Total focused time across the whole continue/break chain. */
        val totalFocusSeconds: Int
            get() = carriedFocusSeconds + if (isBreak) 0 else elapsedSeconds
    }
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
        initialElapsedSeconds: Int = 0,
        carriedFocusSeconds: Int = 0,
        chainStartTimeEpochMillis: Long? = null
    ): Boolean {
        val running = synchronized(lock) {
            when (_state.value) {
                is SprintState.Running, is SprintState.Paused -> return false
                is SprintState.Idle, is SprintState.Finished -> Unit
            }

            val safeDuration = durationSeconds.coerceAtLeast(1)
            val now = clock.now().toEpochMilliseconds()
            val start = startTimeEpochMillis ?: now
            val chainStart = chainStartTimeEpochMillis ?: start
            val carriedFocus = carriedFocusSeconds.coerceAtLeast(0)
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
                tagIds = tagIds,
                carriedFocusSeconds = carriedFocus,
                chainStartTimeEpochMillis = chainStart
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
        synchronized(lock) {
            val current = _state.value as? SprintState.Running ?: return
            timerJob?.cancel()
            timerJob = null
            val remaining = remainingSeconds(current)
            val updated = current.copy(remainingSeconds = remaining)
            _state.value = SprintState.Paused(updated, remaining)
        }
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
        timerJob = launchDeadlineTicker(
            scope = scope,
            clock = clock,
            deadlineEpochMillis = { (_state.value as? SprintState.Running)?.endsAtEpochMillis }
        ) {
            var finished: SprintState.Finished? = null
            var shouldContinue = true

            synchronized(lock) {
                val current = _state.value
                if (current !is SprintState.Running) {
                    shouldContinue = false
                    return@synchronized
                }
                val remaining = remainingSeconds(current)
                if (remaining <= 0) {
                    finished = finishWithRemainingLocked(current, remainingSeconds = 0)
                    shouldContinue = false
                } else if (remaining != current.remainingSeconds) {
                    _state.value = current.copy(remainingSeconds = remaining)
                }
            }

            finished?.let { notifyFinished(it) }
            shouldContinue
        }
    }

    private fun remainingSeconds(running: SprintState.Running): Int =
        remainingSecondsForDeadline(
            nowEpochMillis = clock.now().toEpochMilliseconds(),
            endsAtEpochMillis = running.endsAtEpochMillis,
            totalSeconds = running.totalSeconds
        )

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
            tagIds = running.tagIds,
            carriedFocusSeconds = running.carriedFocusSeconds,
            chainStartTimeEpochMillis = running.chainStartTimeEpochMillis
        )
        _state.value = finished
        return finished
    }

    private fun notifyFinished(finished: SprintState.Finished) {
        notificationScheduler.cancelNotification()
        scope.launch {
            // The user may have dismissed/saved the sprint or started another one
            // while this coroutine was queued; do not post a stale notification.
            if (_state.value == finished) {
                notificationScheduler.showFinishedNotification(finished)
            }
        }
    }
}
