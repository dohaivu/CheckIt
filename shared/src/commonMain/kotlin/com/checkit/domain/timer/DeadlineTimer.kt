package com.checkit.domain.timer

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds

private const val MILLIS_PER_SECOND = 1_000L

/**
 * Computes ceiling whole seconds remaining until [endsAtEpochMillis], clamped to [0, totalSeconds].
 */
internal fun remainingSecondsForDeadline(
    nowEpochMillis: Long,
    endsAtEpochMillis: Long,
    totalSeconds: Int
): Int {
    val millisLeft = endsAtEpochMillis - nowEpochMillis
    if (millisLeft <= 0L) return 0
    return ((millisLeft + 999L) / 1000L).toInt().coerceAtMost(totalSeconds)
}

/**
 * Delay until the next UI tick: the sooner of the next whole-second boundary and
 * [deadlineEpochMillis]. Aligning to seconds avoids the old fixed 200ms polling
 * loop, while still waking exactly on the deadline so completion is not delayed.
 */
internal fun deadlineTickDelayMillis(
    nowEpochMillis: Long,
    deadlineEpochMillis: Long?
): Long {
    val millisIntoSecond = nowEpochMillis % MILLIS_PER_SECOND
    val untilNextSecond = MILLIS_PER_SECOND - millisIntoSecond
    if (deadlineEpochMillis == null) return untilNextSecond
    val untilDeadline = (deadlineEpochMillis - nowEpochMillis).coerceAtLeast(0L)
    return minOf(untilNextSecond, untilDeadline)
}

/**
 * Periodically invokes [onTick] while it returns true, waking on second boundaries
 * and exactly at the current deadline. The deadline is re-read every iteration so
 * pausing, resuming, or finishing stops the loop promptly.
 */
internal fun launchDeadlineTicker(
    scope: CoroutineScope,
    clock: Clock = Clock.System,
    deadlineEpochMillis: () -> Long?,
    onTick: () -> Boolean
): Job = scope.launch {
    while (true) {
        delay(
            deadlineTickDelayMillis(
                nowEpochMillis = clock.now().toEpochMilliseconds(),
                deadlineEpochMillis = deadlineEpochMillis()
            ).milliseconds
        )
        if (!onTick()) break
    }
}
