package com.checkit.ui.myday

import com.checkit.data.UserSettings
import com.checkit.domain.DailyPlan
import com.checkit.domain.DailyPlanItem
import com.checkit.domain.JournalEntry
import com.checkit.domain.NoteItem
import com.checkit.domain.reflect.Period
import com.checkit.domain.reflect.PeriodGoal
import com.checkit.domain.isOpen
import com.checkit.domain.reflect.startOf
import com.checkit.domain.TagItem
import com.checkit.domain.TaskItem
import com.checkit.domain.dailyplan.defaultReviewAction
import com.checkit.ui.UiEvent
import com.checkit.ui.currentMyDayTimeMinutes
import com.checkit.ui.today
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** Observes the underlying data sources and derives the My Day UI state. */
internal class MyDayDataLoader(
    private val deps: MyDayDependencies,
    private val state: MyDayStateHolder,
    private val scope: CoroutineScope
) {
    private var loadJob: Job? = null
    private var pinnedEpochDay: Int? = null

    /**
     * (Re)subscribes with query windows pinned to the current day.
     * Restartable: re-calling re-pins the windows after midnight without an
     * app restart. Repeat calls for the same day are skipped so resume
     * events don't churn all seven subscriptions; the previous collection
     * is cancelled first so only one collector ever writes state.
     * No loading flicker: the existing state stays visible until the fresh
     * queries emit.
     */
    fun start() {
        val todayEpochDay = today().toEpochDays().toInt()
        if (pinnedEpochDay == todayEpochDay && loadJob?.isActive == true) return
        pinnedEpochDay = todayEpochDay
        loadJob?.cancel()
        loadJob = scope.launch {
            val today = today()
            combine(
                deps.observeWorkingTasks(today),
                deps.observeNotesForDate(today),
                deps.observeTags(),
                deps.observeDailyPlans(startDate = today.minus(1, DateTimeUnit.DAY), endDate = today),
                deps.settingsRepository.settings,
                deps.observePeriodGoals(
                    startDate = minOf(Period.Month.startOf(today), Period.Week.startOf(today)),
                    endDateInclusive = today
                ),
                deps.observeJournalEntries(startDate = today, endDateInclusive = today)
            ) { array ->
                ReviewCombined(
                    tasks = array[0] as List<TaskItem>,
                    notes = array[1] as List<NoteItem>,
                    tags = array[2] as List<TagItem>,
                    dailyPlans = array[3] as List<DailyPlan>,
                    settings = array[4] as UserSettings,
                    periodGoals = array[5] as List<PeriodGoal>,
                    journalEntries = array[6] as List<JournalEntry>
                )
            }
                .catch { error ->
                    state.update { it.copy(isLoading = false) }
                    state.sendEvent(UiEvent.ShowSnackbar(error.message ?: "Unable to load My Day"))
                }
                .collect { combined ->
                    val date = today()
                    val plan = combined.dailyPlans.firstOrNull { it.date == date }
                    val pendingLeftovers = calculatePendingLeftovers(combined.dailyPlans, date)

                    val summary = deps.buildDayCloseSummary(date, plan)
                    state.update { current ->
                        val updatedReview = current.dayClose?.let { existing ->
                            val validItems = summary.plannedItems + summary.alreadyCarriedItems
                            val validIds = validItems.map { it.id }.toSet()
                            existing.copy(
                                summary = summary,
                                leftoverActions = existing.leftoverActions.filterKeys { it in validIds } +
                                    validItems
                                        .filter { it.id !in existing.leftoverActions }
                                        .associate { it.id to it.defaultReviewAction(combined.dailyPlans) }
                            )
                        }

                        val lastFabAction = when (combined.settings.lastFabActionType) {
                            "TagSprint" -> combined.tags.find { it.id == combined.settings.lastFabActionId }?.let { FabAction.TagSprint(it) } ?: FabAction.QuickSprint
                            else -> FabAction.QuickSprint
                        }
                        current.copy(
                            tasks = combined.tasks,
                            notes = combined.notes,
                            tags = combined.tags,
                            dailyPlans = combined.dailyPlans,
                            dayClose = updatedReview,
                            journalEntries = combined.journalEntries,
                            pendingYesterdayLeftovers = pendingLeftovers,
                            recentTags = combined.tags.sortedByDescending { it.lastUsedAtMillis }.take(5),
                            lastFabAction = lastFabAction,
                            periodGoals = combined.periodGoals,
                            recentLabels = combined.settings.recentLabels,
                            nowMinutes = currentMyDayTimeMinutes(),
                            showReminderBanners = combined.settings.myDayRemindersEnabled,
                            isLoading = false
                        )
                    }
                }
        }
    }

    private fun calculatePendingLeftovers(
        dailyPlans: List<DailyPlan>,
        today: LocalDate
    ): List<DailyPlanItem> {
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val yesterdayPlan = dailyPlans.firstOrNull { it.date == yesterday } ?: return emptyList()
        val todayItems = dailyPlans.firstOrNull { it.date == today }?.items.orEmpty()

        val todayTaskIds = todayItems.mapNotNull { it.taskId }.toSet()
        val todayCarriedFromIds = todayItems.mapNotNull { it.carriedFromItemId }.toSet()

        return yesterdayPlan.items
            .filter { it.status.isOpen && it.handledAtMillis == null }
            .filter { item ->
                val taskId = item.taskId
                (taskId == null || taskId !in todayTaskIds) && item.id !in todayCarriedFromIds
            }
            .sortedBy { it.startTimeMinutes ?: Int.MAX_VALUE }
    }
}

private data class ReviewCombined(
    val tasks: List<TaskItem>,
    val notes: List<NoteItem>,
    val tags: List<TagItem>,
    val dailyPlans: List<DailyPlan>,
    val settings: UserSettings,
    val periodGoals: List<PeriodGoal>,
    val journalEntries: List<JournalEntry>
)
