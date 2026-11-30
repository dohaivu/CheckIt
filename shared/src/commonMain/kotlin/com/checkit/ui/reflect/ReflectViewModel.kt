package com.checkit.ui.reflect

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.checkit.data.CheckItRepository
import com.checkit.domain.reflect.DailyReflectStat
import com.checkit.domain.reflect.DoneItemSummary
import com.checkit.domain.reflect.FocusPeriod
import com.checkit.domain.reflect.HabitDailyRollup
import com.checkit.domain.JournalEntry
import com.checkit.domain.MetricItem
import com.checkit.domain.reflect.Period
import com.checkit.domain.reflect.PeriodGoal
import com.checkit.domain.reflect.PeriodGoalHistoryItem
import com.checkit.domain.routine.Routine
import com.checkit.domain.routine.RoutineLog
import com.checkit.domain.usecase.ObserveGoalHistoryUseCase
import com.checkit.domain.usecase.ObservePeriodGoalsUseCase
import com.checkit.domain.usecase.ObserveRoutineLogsUseCase
import com.checkit.domain.usecase.ObserveRoutinesUseCase
import com.checkit.domain.usecase.SavePeriodGoalUseCase
import com.checkit.ui.UiEvent
import com.checkit.ui.components.ReportPeriod
import com.checkit.ui.firstDayOfMonth
import com.checkit.ui.isValidForSave
import com.checkit.ui.today
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** Anchor for the lazy "previous periods" history: period type + exclusive upper bound (epoch days). */
data class GoalHistoryAnchor(
    val period: Period,
    val beforeEpochDays: Int
)

@OptIn(ExperimentalCoroutinesApi::class)
class ReflectViewModel(
    private val repository: CheckItRepository,
    private val observePeriodGoals: ObservePeriodGoalsUseCase,
    private val observeGoalHistory: ObserveGoalHistoryUseCase,
    private val savePeriodGoal: SavePeriodGoalUseCase,
    private val observeRoutines: ObserveRoutinesUseCase,
    private val observeRoutineLogs: ObserveRoutineLogsUseCase,
    private val dataDispatcher: CoroutineDispatcher = Dispatchers.Default
) : ViewModel() {
    private val _uiState = MutableStateFlow(ReflectUiState())
    val uiState: StateFlow<ReflectUiState> = _uiState.asStateFlow()

    private val _historyAnchor = MutableStateFlow<GoalHistoryAnchor?>(null)
    val historyAnchor: StateFlow<GoalHistoryAnchor?> = _historyAnchor.asStateFlow()

    /**
     * Unlimited newest-first history, collected only while the history sheet
     * is open ([_historyAnchor] non-null): opening the sheet is the lazy-load
     * trigger, dismissing it stops the query.
     */
    val historyPaging: Flow<PagingData<PeriodGoalHistoryItem>> =
        _historyAnchor.filterNotNull().distinctUntilChanged().flatMapLatest { anchor ->
            observeGoalHistory(anchor.period, anchor.beforeEpochDays)
        }.cachedIn(viewModelScope)

    private val _editor = MutableStateFlow<ReflectGoalEditorState?>(null)
    val editor: StateFlow<ReflectGoalEditorState?> = _editor.asStateFlow()

    private val _events = Channel<UiEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    init {
        viewModelScope.launch {
            _uiState
                .map { ReflectSelection(it.selectedPeriod, it.selectedDate) }
                .distinctUntilChanged()
                .flatMapLatest { selection ->
                    observeSelection(selection)
                }
                .flowOn(dataDispatcher)
                .catch { error ->
                    _uiState.update { it.copy(isLoading = false) }
                    sendEvent(UiEvent.ShowSnackbar(error.message ?: "Unable to load Reflect"))
                }
                .collect { data ->
                _uiState.update {
                    it.copy(
                        dailyStats = data.dailyStats,
                        doneItems = data.doneItems,
                        journalEntries = data.journalEntries,
                        habitRollups = data.habitRollups,
                        routines = data.routines,
                        routineLogs = data.routineLogs,
                        goals = data.goals,
                        isLoading = false
                    )
                }
                }
        }
    }

    /**
     * Subscribes only to the rollup windows needed for [selection]:
     * daily stats over the selection window, tag/done/journal windows scoped to
     * the focused period, and fixed trailing windows for habits and routines.
     */
    private fun observeSelection(selection: ReflectSelection) =
        combine(
            repository.observeDailyReflectStats(
                startDate = selection.period.statsWindow(selection.date).first,
                endDateInclusive = selection.period.statsWindow(selection.date).second
            ),
            repository.observeDoneItemSummaries(
                startDate = selection.period.focusWindow(selection.date).first,
                endDateInclusive = selection.period.focusWindow(selection.date).second
            ),
            repository.observeJournalEntriesInRange(
                startDate = selection.period.focusWindow(selection.date).first,
                endDateInclusive = selection.period.focusWindow(selection.date).second
            ),
            combine(
                repository.observeHabitDailyRollups(
                    startDate = habitRollupWindow(today()).first,
                    endDateInclusive = habitRollupWindow(today()).second
                ),
                observePeriodGoals(
                    // Goals shown are the child-period ones within the current
                    // window (plus the focus goal itself), so only that span
                    // needs to be observed.
                    startDate = selection.goalsWindow().first,
                    endDateInclusive = selection.goalsWindow().second
                ),
                observeRoutines(),
                observeRoutineLogs(
                    startDate = habitRollupWindow(today()).first,
                    endDateInclusive = habitRollupWindow(today()).second
                )
            ) { habits, goals, routines, routineLogs ->
                HabitAndRoutineRollups(habits, goals, routines, routineLogs)
            }
        ) { stats, doneItems, journals, rollups ->
            ReflectData(
                dailyStats = stats,
                doneItems = doneItems,
                journalEntries = journals,
                habitRollups = rollups.habits,
                routines = rollups.routines,
                routineLogs = rollups.routineLogs,
                goals = rollups.goals
            )
        }

    /**
     * Inclusive date span covering every goal the UI can display for this
     * selection: the child-period goals of the current window and the focus
     * goal itself.
     */
    private fun ReflectSelection.goalsWindow(): Pair<LocalDate, LocalDate> {
        val focus = FocusPeriod(period.toPeriod(), date)
        val rangeFocus = if (period == ReportPeriod.Daily) focus.zoomOut() else focus
        return rangeFocus.start to rangeFocus.endInclusive
    }

    /**
     * The parent period's goal for top-down planning context (Day → Week →
     * Month → Year), or null when there is no parent or no stored goal.
     */
    private fun findParentGoal(focus: FocusPeriod, goals: List<PeriodGoal>): PeriodGoal? {
        val parentPeriod = focus.parentPeriod() ?: return null
        val parent = FocusPeriod(parentPeriod, focus.anchorDate)
        val parentStartEpoch = parent.start.toEpochDays().toInt()
        return goals.firstOrNull { it.period == parentPeriod && it.startEpochDays == parentStartEpoch }
    }

    fun selectPeriod(period: ReportPeriod) {
        _uiState.update { it.copy(selectedPeriod = period) }
    }

    fun previousPeriod() {
        _uiState.update { state ->
            state.copy(selectedDate = state.selectedPeriod.move(state.selectedDate, -1))
        }
    }

    fun nextPeriod() {
        _uiState.update { state ->
            state.copy(selectedDate = state.selectedPeriod.move(state.selectedDate, 1))
        }
    }

    fun resetToCurrentPeriod() {
        _uiState.update { it.copy(selectedDate = today()) }
    }

    fun zoomIn() {
        _uiState.update { it.copy(selectedPeriod = it.selectedPeriod.zoomInPeriod()) }
    }

    fun zoomOut() {
        _uiState.update { it.copy(selectedPeriod = it.selectedPeriod.zoomOutPeriod()) }
    }

    /** Zoom into the child period anchored at [date] (tap-to-zoom-in). */
    fun zoomInTo(date: LocalDate) {
        _uiState.update {
            it.copy(selectedPeriod = it.selectedPeriod.zoomInPeriod(), selectedDate = date)
        }
    }

    /** Jump straight to a specific day (used by deep links from Calendar/agenda). */
    fun focusDay(date: LocalDate) {
        _uiState.update {
            it.copy(selectedPeriod = ReportPeriod.Daily, selectedDate = date)
        }
    }

    /** Breadcrumb zoom-out: jump to a broader level keeping the anchor. */
    fun zoomOutTo(period: ReportPeriod) {
        _uiState.update { it.copy(selectedPeriod = period) }
    }

    fun goToGoal(goal: PeriodGoal) {
        _uiState.update {
            it.copy(
                selectedPeriod = goal.period.toReportPeriod(),
                selectedDate = goal.startDate
            )
        }
    }

    fun openGoal(goal: PeriodGoal,
                 mode: ReflectGoalEditorMode = ReflectGoalEditorMode.GoalOnly) {
        val focus = FocusPeriod(goal.period, goal.startDate)
        _editor.value = ReflectGoalEditorState(
            focus = focus,
            mode = mode,
            existing = goal,
            parentGoal = findParentGoal(focus, _uiState.value.goals),
            review = goal.review,
            goal = goal.goal.orEmpty(),
            rating = goal.rating,
            metrics = goal.metrics
        )
    }

    fun openGoalEditor(
        goal: PeriodGoal?,
        date: LocalDate,
        period: Period,
        mode: ReflectGoalEditorMode = ReflectGoalEditorMode.GoalOnly
    ) {
        val focus = FocusPeriod(period, date)
        _editor.value = ReflectGoalEditorState(
            focus = focus,
            mode = mode,
            existing = goal,
            parentGoal = findParentGoal(focus, _uiState.value.goals),
            review = goal?.review.orEmpty(),
            goal = goal?.goal.orEmpty(),
            rating = goal?.rating ?:0f,
            metrics = goal?.metrics ?: emptyList()
        )
    }

    fun openEditor() {
        val state = _uiState.value
        _editor.value = ReflectGoalEditorState(
            focus = state.focus,
            mode = ReflectGoalEditorMode.Full,
            existing = state.focusGoal,
            review = state.focusGoal?.review.orEmpty(),
            goal = state.focusGoal?.goal.orEmpty(),
            rating = state.focusGoal?.rating ?: 0f,
            metrics = state.focusGoal?.metrics.orEmpty()
        )
    }

    /**
     * Opens the "previous periods" history anchored at the current focus: the
     * same period type (day/week/month/year) strictly before the focused
     * period's start. Called on tap, so history data loads lazily.
     */
    fun openHistory() {
        val focus = _uiState.value.focus
        _historyAnchor.value = GoalHistoryAnchor(
            period = focus.period,
            beforeEpochDays = focus.start.toEpochDays().toInt()
        )
    }

    fun dismissHistory() {
        _historyAnchor.value = null
    }

    fun updateEditorReview(value: String) {
        _editor.update { editor -> editor?.copy(review = value) }
    }

    fun updateEditorGoal(value: String) {
        _editor.update { editor -> editor?.copy(goal = value) }
    }

    fun updateEditorRating(value: Float) {
        _editor.update { editor -> editor?.copy(rating = value) }
    }

    fun updateEditorMetrics(value: List<MetricItem>) {
        _editor.update { editor -> editor?.copy(metrics = value) }
    }

    fun dismissEditor() {
        _editor.value = null
    }

    fun saveEditor() {
        val editor = _editor.value ?: return
        if (editor.isSaving) return
        _editor.value = editor.copy(isSaving = true)
        viewModelScope.launch {
            runCatching {
                savePeriodGoal(
                    focus = editor.focus,
                    review = editor.review,
                    goal = editor.goal,
                    rating = editor.rating,
                    metrics = editor.metrics.filter { it.isValidForSave() }
                )
            }.onSuccess {
                _editor.value = null
                sendEvent(UiEvent.ShowSnackbar("Goal saved"))
            }.onFailure { error ->
                _editor.update { it?.copy(isSaving = false) }
                sendEvent(UiEvent.ShowSnackbar(error.message ?: "Unable to save goal"))
            }
        }
    }

    private fun sendEvent(event: UiEvent) {
        viewModelScope.launch { _events.send(event) }
    }
}

private data class ReflectSelection(
    val period: ReportPeriod,
    val date: LocalDate
)

private data class ReflectData(
    val dailyStats: List<DailyReflectStat>,
    val doneItems: List<DoneItemSummary>,
    val journalEntries: List<JournalEntry>,
    val habitRollups: List<HabitDailyRollup>,
    val routines: List<Routine>,
    val routineLogs: List<RoutineLog>,
    val goals: List<PeriodGoal>
)

private data class HabitAndRoutineRollups(
    val habits: List<HabitDailyRollup>,
    val goals: List<PeriodGoal>,
    val routines: List<Routine>,
    val routineLogs: List<RoutineLog>
)

private fun ReportPeriod.move(date: LocalDate, amount: Int): LocalDate = when (this) {
    ReportPeriod.Daily -> date.plus(amount, DateTimeUnit.DAY)
    ReportPeriod.Week -> date.plus(amount * 7, DateTimeUnit.DAY)
    ReportPeriod.Month -> date.plus(amount, DateTimeUnit.MONTH).firstDayOfMonth()
    ReportPeriod.Annual -> date.plus(amount, DateTimeUnit.YEAR)
    ReportPeriod.Habit -> date
}
