package com.checkit.domain

import com.checkit.domain.timer.deadlineTickDelayMillis
import com.checkit.domain.timer.launchDeadlineTicker
import com.checkit.domain.timer.remainingSecondsForDeadline
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class DeadlineTimerTest {

    @Test
    fun remainingSecondsCeilsAndClampsToTotal() {
        assertEquals(0, remainingSecondsForDeadline(nowEpochMillis = 1_000, endsAtEpochMillis = 1_000, totalSeconds = 60))
        assertEquals(0, remainingSecondsForDeadline(nowEpochMillis = 1_001, endsAtEpochMillis = 1_000, totalSeconds = 60))
        assertEquals(1, remainingSecondsForDeadline(nowEpochMillis = 1_000, endsAtEpochMillis = 1_001, totalSeconds = 60))
        assertEquals(60, remainingSecondsForDeadline(nowEpochMillis = 0, endsAtEpochMillis = 100_000, totalSeconds = 60))
    }

    @Test
    fun tickDelayAlignsToNextWholeSecond() {
        assertEquals(1_000, deadlineTickDelayMillis(nowEpochMillis = 1_000_000, deadlineEpochMillis = null))
        assertEquals(750, deadlineTickDelayMillis(nowEpochMillis = 1_000_250, deadlineEpochMillis = null))
        assertEquals(1, deadlineTickDelayMillis(nowEpochMillis = 1_000_999, deadlineEpochMillis = null))
    }

    @Test
    fun tickDelayWakesExactlyOnDeadlineWhenSooner() {
        assertEquals(
            250,
            deadlineTickDelayMillis(nowEpochMillis = 1_000_250, deadlineEpochMillis = 1_000_500)
        )
        assertEquals(
            0,
            deadlineTickDelayMillis(nowEpochMillis = 1_000_250, deadlineEpochMillis = 1_000_000)
        )
        assertEquals(
            750,
            deadlineTickDelayMillis(nowEpochMillis = 1_000_250, deadlineEpochMillis = 1_005_000)
        )
    }

    @Test
    fun tickerWakesAtDeadlineBeforeNextSecond() = runTest {
        val clock = FakeClock(Instant.fromEpochMilliseconds(1_000_250))
        var ticks = 0

        launchDeadlineTicker(
            scope = backgroundScope,
            clock = clock,
            deadlineEpochMillis = { 1_000_500 }
        ) {
            ticks++
            false
        }

        advanceTimeBy(249)
        runCurrent()
        assertEquals(0, ticks)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(1, ticks)
    }

    private class FakeClock(private var now: Instant) : Clock {
        override fun now(): Instant = now
    }
}
