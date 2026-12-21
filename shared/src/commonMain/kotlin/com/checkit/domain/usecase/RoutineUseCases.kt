package com.checkit.domain.usecase

import com.checkit.data.RoutineRepository
import com.checkit.data.RoutineTodayStore
import com.checkit.domain.routine.Routine
import com.checkit.domain.routine.RoutineDefaultColorHex
import com.checkit.domain.routine.RoutineLog
import com.checkit.domain.routine.RoutineStepTemplate
import com.checkit.domain.routine.RoutineTodayState
import com.checkit.domain.task.RepeatRule
import com.checkit.domain.routine.resolveRoutineTodayChecks
import com.checkit.domain.routine.routinePercent
import com.checkit.domain.routine.shouldScheduleRoutineReminder
import com.checkit.notifications.RoutineReminderScheduler
import com.checkit.notifications.ScheduledRoutineReminder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

class ObserveRoutinesUseCase(
    private val repository: RoutineRepository
) {
    operator fun invoke(): Flow<List<Routine>> = repository.observeRoutines()
}

class ObserveRoutineTodayUseCase(
    private val todayStore: RoutineTodayStore
) {
    operator fun invoke(): Flow<RoutineTodayState> = todayStore.observe()
}

/**
 * Day rollover for the transient today-state. The stored checks are only
 * meaningful for [RoutineTodayState.epochDay]; when the app loads on a new
 * day this drops the stale checks so observers never render yesterday's
 * state. Idempotent: a fresh store is left untouched.
 */
class ResetStaleRoutineTodayUseCase(
    private val todayStore: RoutineTodayStore
) {
    suspend operator fun invoke() {
        val todayEpochDay = Clock.System.now().toLocalDateTime(TimeZoneContext.System.currentTimeZone()).date
            .toEpochDays().toInt()
        val current = todayStore.observe().first()
        if (current.epochDay != todayEpochDay) {
            todayStore.save(todayEpochDay, emptyMap())
        }
    }
}

class ObserveRoutineLogsUseCase(
    private val repository: RoutineRepository
) {
    operator fun invoke(startDate: LocalDate, endDateInclusive: LocalDate): Flow<List<RoutineLog>> =
        repository.observeLogs(
            startEpochDays = startDate.toEpochDays().toInt(),
            endEpochDays = endDateInclusive.toEpochDays().toInt()
        )
}

class SaveRoutineUseCase(
    private val repository: RoutineRepository,
    private val reminderScheduler: RoutineReminderScheduler
) {
    suspend operator fun invoke(
        id: String?,
        title: String,
        description: String,
        reminderMinutes: Int?,
        repeatRule: RepeatRule,
        steps: List<RoutineStepTemplate>,
        color: String = RoutineDefaultColorHex
    ): String {
        val routineId = repository.saveRoutine(id, title, description, reminderMinutes, repeatRule, steps, color)
        val trimmedTitle = title.trim()
        if (reminderMinutes != null && shouldScheduleRoutineReminder(reminderMinutes, repeatRule)) {
            reminderScheduler.scheduleRoutineReminder(
                ScheduledRoutineReminder(
                    routineId = routineId,
                    title = trimmedTitle,
                    reminderMinutes = reminderMinutes,
                    stepCount = steps.count { it.title.isNotBlank() },
                    repeatRule = repeatRule
                )
            )
        } else if (id != null) {
            reminderScheduler.cancelRoutineReminder(routineId)
        }
        return routineId
    }
}

class DeleteRoutineUseCase(
    private val repository: RoutineRepository,
    private val todayStore: RoutineTodayStore,
    private val reminderScheduler: RoutineReminderScheduler
) {
    suspend operator fun invoke(id: String) {
        repository.deleteRoutine(id)
        reminderScheduler.cancelRoutineReminder(id)
        val current = todayStore.observe().first()
        if (id in current.checks && current.epochDay != null) {
            todayStore.save(current.epochDay, current.checks - id)
        }
    }
}

class UpdateRoutineOrderUseCase(
    private val repository: RoutineRepository
) {
    suspend operator fun invoke(orderedIds: List<String>) =
        repository.updateRoutineOrders(orderedIds)
}

/**
 * Toggles one step for today. No-op for routines not scheduled today.
 * Handles day rollover (stale checks are dropped), persists the transient
 * checks, and seals today's percent-only [RoutineLog] so the heatmap
 * survives the DataStore reset.
 */
class ToggleRoutineStepUseCase(
    private val repository: RoutineRepository,
    private val todayStore: RoutineTodayStore
) {
    suspend operator fun invoke(routineId: String, stepId: String) {
        val today = Clock.System.now().toLocalDateTime(TimeZoneContext.System.currentTimeZone()).date
        val todayEpochDay = today.toEpochDays().toInt()
        val routine = repository.observeRoutines().first().firstOrNull { it.id == routineId }
            ?: return
        if (!routine.repeatRule.isScheduled(today)) return
        val current = todayStore.observe().first()
        val base = resolveRoutineTodayChecks(current.epochDay, current.checks, todayEpochDay)
        val checked = base[routineId].orEmpty()
        val next = if (stepId in checked) checked - stepId else checked + stepId
        todayStore.save(todayEpochDay, base + (routineId to next))
        val validStepIds = routine.steps.map { it.id }.toSet()
        repository.upsertLog(
            RoutineLog(
                routineId = routineId,
                dateEpochDays = todayEpochDay,
                percent = routinePercent(routine.steps.size, next, validStepIds)
            )
        )
    }
}
