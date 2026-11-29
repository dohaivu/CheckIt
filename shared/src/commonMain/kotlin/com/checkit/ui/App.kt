package com.checkit.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.checkit.data.SettingsRepository
import com.checkit.domain.SprintState
import com.checkit.domain.usecase.AutoAddTodayTasksToMyDayUseCase
import com.checkit.domain.usecase.RebuildReflectStatsUseCase
import com.checkit.ui.calendar.CalendarScreen
import com.checkit.ui.guidelines.GuidelinesScreen
import com.checkit.ui.guidelines.GuidelinesDocumentsScreen
import com.checkit.ui.components.LocalSnackbarHostState
import com.checkit.ui.journal.JournalEntryEditorSheet
import com.checkit.ui.journal.JournalHistorySheet
import com.checkit.ui.localization.AppLocaleProvider
import com.checkit.ui.myday.DailyPlanItemEditorSheet
import com.checkit.ui.myday.MyDayScreen
import com.checkit.ui.myday.MyDayView
import com.checkit.ui.myday.SprintBar
import com.checkit.ui.myday.SprintCompletionDialog
import com.checkit.ui.nested.NestedDocumentsScreen
import com.checkit.ui.reflect.PeriodGoalEditorSheet
import com.checkit.ui.reflect.ReflectScreen
import com.checkit.ui.settings.SettingsScreen
import com.checkit.ui.tasks.TaskEditorActions
import com.checkit.ui.tasks.TaskEditorSheet
import com.checkit.ui.tasks.TaskEditorState
import com.checkit.ui.tasks.TaskScreen
import com.checkit.ui.tasks.list.ListSectionScreen
import com.checkit.ui.tasks.tag.TagEditorSheet
import com.checkit.ui.tasks.tag.TagScreen
import com.checkit.ui.theme.AppTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@Composable
fun CheckItApp(
    viewModels: CheckItViewModels = koinCheckItViewModels(),
    autoAddTodayTasksToMyDayUseCase: AutoAddTodayTasksToMyDayUseCase = koinInject(),
    rebuildReflectStatsUseCase: RebuildReflectStatsUseCase = koinInject(),
    settingsRepository: SettingsRepository = koinInject(),
    dailyPlanItemLaunchId: String? = null,
    taskLaunchId: String? = null,
    noteLaunchId: String? = null,
    openMyDaySuggestionsLaunch: Boolean = false,
    openDayCloseLaunch: Boolean = false,
    openPlanAssistLaunch: Boolean = false,
    openRoutinesLaunch: Boolean = false,
    openCheckInLaunch: Boolean = false,
    openNewJournalEntryLaunch: Boolean = false,
    openQuickSprintLaunch: Boolean = false,
    openNewTaskLaunch: Boolean = false,
    startSprintItemIdLaunch: String? = null,
    startQuickSprintLaunch: Boolean = false,
    quickSprintItemIdLaunch: String? = null,
    onWidgetLaunchConsumed: () -> Unit = {}
) {
    val navState = rememberAppNavigationState()
    val appLanguage by remember(viewModels.settings) {
        viewModels.settings.uiState.map { it.language }.distinctUntilChanged()
    }.collectAsState(AppLanguage.English)
    val appThemeMode by remember(viewModels.settings) {
        viewModels.settings.uiState.map { it.themeMode }.distinctUntilChanged()
    }.collectAsState(AppThemeMode.System)
    val appColorSchemeMode by remember(viewModels.settings) {
        viewModels.settings.uiState.map { it.colorSchemeMode }.distinctUntilChanged()
    }.collectAsState(AppColorSchemeMode.SkyBlue)
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        merge(
            viewModels.task.events,
            viewModels.tag.events,
            viewModels.myDay.events,
            viewModels.settings.events,
            viewModels.reflect.events,
            viewModels.nested.events,
            viewModels.quickNote.events
        ).collect { event ->
            when (event) {
                is UiEvent.ShowSnackbar -> snackbarHostState.showSnackbar(event.message)
                is UiEvent.OpenReflect -> navState.resetTo(AppRoute.Reflect)
            }
        }
    }

    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    val selectedTab = remember(navState.currentRoute) { CheckItTab.fromRoute(navState.currentRoute) }

    val taskUiState by viewModels.task.uiState.collectAsState()
    val tagUiState by viewModels.tag.uiState.collectAsState()
    val myDayUiState by viewModels.myDay.uiState.collectAsState()
    val sprintState by viewModels.myDay.sprintManager.state.collectAsState()
    val activeSprint = when (val s = sprintState) {
        is SprintState.Running -> s
        is SprintState.Paused -> s.runningState
        else -> null
    }
    val calendarUiState by viewModels.calendar.uiState.collectAsState()
    val nestedUiState by viewModels.nested.uiState.collectAsState()
    val reflectEditorState by viewModels.reflect.editor.collectAsState()
    val journalHistoryUiState by viewModels.journalHistory.uiState.collectAsState()
    var showJournalHistory by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    val appScope = rememberCoroutineScope()

    fun runAutoTodayTasks() {
        appScope.launch {
            runCatching {
                // Once-a-day gate shared by both maintenance tasks.
                val todayEpochDay = today().toEpochDays().toInt()
                if (settingsRepository.settings.first().autoMyDayLastRunEpochDay == todayEpochDay) {
                    return@runCatching
                }
                autoAddTodayTasksToMyDayUseCase()
                rebuildReflectStatsUseCase()
                settingsRepository.setAutoMyDayLastRunEpochDay(todayEpochDay)
            }
        }
    }

    LaunchedEffect(Unit) {
        runAutoTodayTasks()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                runAutoTodayTasks()
                viewModels.myDay.refreshToday()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(openMyDaySuggestionsLaunch) {
        if (!openMyDaySuggestionsLaunch) return@LaunchedEffect
        navState.resetTo(AppRoute.MyDay)
        viewModels.myDay.openSuggestions()
        onWidgetLaunchConsumed()
    }

    LaunchedEffect(openDayCloseLaunch) {
        if (!openDayCloseLaunch) return@LaunchedEffect
        navState.resetTo(AppRoute.MyDay)
        viewModels.myDay.openDayClose()
        onWidgetLaunchConsumed()
    }

    LaunchedEffect(openPlanAssistLaunch) {
        if (!openPlanAssistLaunch) return@LaunchedEffect
        navState.resetTo(AppRoute.MyDay)
        viewModels.myDay.openSuggestions()
        onWidgetLaunchConsumed()
    }

    LaunchedEffect(openRoutinesLaunch) {
        if (!openRoutinesLaunch) return@LaunchedEffect
        navState.resetTo(AppRoute.MyDay)
        viewModels.myDay.selectView(MyDayView.Routine)
        onWidgetLaunchConsumed()
    }

    LaunchedEffect(openCheckInLaunch) {
        if (!openCheckInLaunch) return@LaunchedEffect
        navState.resetTo(AppRoute.MyDay)
        viewModels.myDay.openQuickSprint()
        onWidgetLaunchConsumed()
    }

    LaunchedEffect(openNewJournalEntryLaunch) {
        if (!openNewJournalEntryLaunch) return@LaunchedEffect
        navState.resetTo(AppRoute.MyDay)
        viewModels.myDay.openNewJournalEntry()
        onWidgetLaunchConsumed()
    }

    LaunchedEffect(openQuickSprintLaunch) {
        if (!openQuickSprintLaunch) return@LaunchedEffect
        navState.resetTo(AppRoute.MyDay)
        viewModels.myDay.openQuickSprint()
        onWidgetLaunchConsumed()
    }

    LaunchedEffect(openNewTaskLaunch) {
        if (!openNewTaskLaunch) return@LaunchedEffect
        viewModels.task.openNewTask()
        onWidgetLaunchConsumed()
    }

    LaunchedEffect(startSprintItemIdLaunch, myDayUiState.dailyPlans) {
        if (startSprintItemIdLaunch == null) return@LaunchedEffect
        if (myDayUiState.dailyPlans.isEmpty()) return@LaunchedEffect
        navState.resetTo(AppRoute.MyDay)
        viewModels.myDay.startSprintByItemId(startSprintItemIdLaunch)
        onWidgetLaunchConsumed()
    }

    LaunchedEffect(startQuickSprintLaunch, quickSprintItemIdLaunch, myDayUiState.dailyPlans) {
        if (!startQuickSprintLaunch) return@LaunchedEffect
        if (quickSprintItemIdLaunch != null && myDayUiState.dailyPlans.isEmpty()) return@LaunchedEffect
        navState.resetTo(AppRoute.MyDay)
        viewModels.myDay.startSprintByItemId(quickSprintItemIdLaunch)
        onWidgetLaunchConsumed()
    }

    WidgetLaunchHandler(
        dailyPlanItemLaunchId = dailyPlanItemLaunchId,
        taskLaunchId = taskLaunchId,
        noteLaunchId = noteLaunchId,
        taskUiState = taskUiState,
        myDayUiState = myDayUiState,
        taskViewModel = viewModels.task,
        myDayViewModel = viewModels.myDay,
        navState = navState,
        onWidgetLaunchConsumed = onWidgetLaunchConsumed
    )

    NavigationBackHandler(
        state = backState,
        isBackEnabled = navState.backStack.size > 1 || navState.currentRoute != AppRoute.MyDay,
        onBackCompleted = { navState.pop() }
    )

    CompositionLocalProvider(LocalSnackbarHostState provides snackbarHostState) {
        AppLocaleProvider(appLanguage.code) {
            AppTheme(themeMode = appThemeMode, colorSchemeMode = appColorSchemeMode) {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            AnimatedVisibility(
                                visible = activeSprint != null,
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically()
                            ) {
                                activeSprint?.let { sprint ->
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        SprintBar(
                                            state = sprint,
                                            isPaused = sprintState is SprintState.Paused,
                                            onPause = viewModels.myDay::pauseSprint,
                                            onResume = viewModels.myDay::resumeSprint,
                                            onStop = viewModels.myDay::completeSprint,
                                            onClick = {
                                                val linkedPlanItem = sprint.dailyPlanItemId?.let { id ->
                                                    myDayUiState.items.firstOrNull { it.id == id }
                                                }
                                                when {
                                                    sprint.taskId != null -> viewModels.task.openTask(sprint.taskId, linkedPlanItem)
                                                    linkedPlanItem != null -> viewModels.myDay.openItemEditor(linkedPlanItem, myDayUiState.today)
                                                    else -> navState.resetTo(AppRoute.MyDay)
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
                            )
                            NavigationBar(
                                modifier = Modifier.height(56.dp),
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                tonalElevation = 0.dp,
                                windowInsets = NavigationBarDefaults.windowInsets
                            ) {
                                CheckItTab.entries.forEach { tab ->
                                    NavigationBarItem(
                                        selected = selectedTab == tab,
                                        onClick = { navState.resetTo(tab.route()) },
                                        icon = {
                                            Icon(
                                                imageVector = tab.icon(),
                                                contentDescription = tab.label(),
                                                modifier = Modifier.size(22.dp)
                                            )
                                        },
                                        alwaysShowLabel = false,
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                        )
                                    )
                                }
                            }
                        }
                    }
                ) { padding ->
                    NavDisplay(
                        modifier = Modifier.fillMaxSize().padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()),
                        backStack = navState.backStack,
                        onBack = { navState.pop() },
                        transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
                        popTransitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
                        predictivePopTransitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
                        entryProvider = { key ->
                            NavEntry(key) {
                                when (key) {
                                    AppRoute.Task -> {
                                        TaskScreen(
                                            state = taskUiState,
                                            viewModel = viewModels.task,
                                            listViewModel = viewModels.list,
                                            onOpenTags = { navState.push(AppRoute.Tags) },
                                            onOpenSections = { listId -> navState.push(AppRoute.ListSections(listId)) }
                                        )
                                    }
                                    AppRoute.Tags -> {
                                        TagScreen(
                                            tags = taskUiState.board.tags,
                                            selectedTagId = taskUiState.selectedTagId,
                                            tagViewModel = viewModels.tag,
                                            onTagClick = { tagId ->
                                                viewModels.task.selectTag(tagId)
                                                navState.pop()
                                            },
                                            onNavigateBack = { navState.pop() }
                                        )
                                    }
                                    AppRoute.MyDay -> {
                                        MyDayScreen(
                                            viewModel = viewModels.myDay,
                                            quickNoteViewModel = viewModels.quickNote,
                                            onTaskClick = viewModels.task::openTask,
                                            onNoteClick = viewModels.task::openNote,
                                            onNoteTimeChange = viewModels.task::updateNoteTime,
                                            onCreateTask = { addToMyDayOnSave ->
                                                viewModels.task.openNewTask(today(), addToMyDayOnSave)
                                            },
                                            onNewTagClick = viewModels.tag::openNewTag,
                                            onOpenNewGoalEditor = { goal, date, period, mode ->
                                                viewModels.reflect.openGoalEditor(goal, date, period, mode)
                                            },
                                            onOpenGoalEditor = { goal, mode ->
                                                viewModels.reflect.openGoal(goal, mode)
                                            }
                                        )
                                    }
                                    AppRoute.Calendar -> {
                                        CalendarScreen(
                                            state = calendarUiState,
                                            board = taskUiState.board,
                                            calendarViewModel = viewModels.calendar,
                                            onDateDoubleClick = { date -> viewModels.task.openNewTaskOnDate(date) },
                                            onDailyPlanItemClick = viewModels.myDay::openItemEditor,
                                            onOpenJournalHistory = { showJournalHistory = true },
                                            onAddDailyPlanItem = { date -> viewModels.myDay.openNewDailyPlan(date = date) },
                                            onTaskClick = viewModels.task::openTask,
                                            onNoteClick = viewModels.task::openNote,
                                            onNewTagClick = viewModels.tag::openNewTag,
                                            onOpenReflect = { date ->
                                                viewModels.reflect.focusDay(date)
                                                navState.resetTo(AppRoute.Reflect)
                                            }
                                        )
                                    }
                                    AppRoute.Reflect -> {
                                        val reflectState by viewModels.reflect.uiState.collectAsState()
                                        ReflectScreen(
                                            state = reflectState,
                                            viewModel = viewModels.reflect,
                                            onOpenGuidelines = { navState.push(AppRoute.GuidelinesDocuments) }
                                        )
                                    }
                                    AppRoute.GuidelinesDocuments -> {
                                        GuidelinesDocumentsScreen(
                                            viewModel = viewModels.guidelines,
                                            onNavigateBack = { navState.pop() },
                                            onOpenSettings = { navState.push(AppRoute.Settings) },
                                            onOpenDocument = { document ->
                                                navState.push(
                                                    AppRoute.GuidelinesDetail(
                                                        uri = document.uri,
                                                        name = document.name
                                                    )
                                                )
                                            }
                                        )
                                    }
                                    is AppRoute.GuidelinesDetail -> {
                                        GuidelinesScreen(
                                            viewModel = viewModels.guidelines,
                                            onNavigateBack = { navState.pop() }
                                        )
                                    }

                                    AppRoute.NestedLists -> {
                                        val settingsUiState by viewModels.settings.uiState.collectAsState()
                                        LaunchedEffect(Unit) {
                                            val lastId = settingsUiState.lastNestedDocumentId
                                            if (lastId != null && nestedUiState.editor == null) {
                                                viewModels.nested.openDocument(lastId)
                                            }
                                        }
                                        NestedDocumentsScreen(
                                            state = nestedUiState,
                                            viewModel = viewModels.nested,
                                            onAddToDailyPlan = { title, tagIds, nestedListItemId ->
                                                navState.resetTo(AppRoute.MyDay)
                                                viewModels.myDay.openNewDailyPlan(title, tagIds, nestedListItemId)
                                            },
                                            onCopyToTask = { title, note, subtaskTexts ->
                                                viewModels.task.openNewTaskFromNestedItem(title, note, subtaskTexts)
                                            }
                                        )
                                    }
                                    is AppRoute.ListSections -> {
                                        val listId = (key as AppRoute.ListSections).listId
                                        val list = taskUiState.board.lists.find { it.id == listId }
                                        LaunchedEffect(list) {
                                            if (list != null) {
                                                viewModels.listSection.loadList(list.id, list.sections)
                                            }
                                        }
                                        ListSectionScreen(
                                            viewModel = viewModels.listSection,
                                            onNavigateBack = { navState.pop() }
                                        )
                                    }
                                    AppRoute.Settings -> SettingsScreen(
                                        settingsViewModel = viewModels.settings
                                    )
                                }
                            }
                        }
                    )
                    taskUiState.editor?.let { editor ->
                        TaskEditorSheet(
                            editor = editor,
                            availableLists = taskUiState.board.lists,
                            availableTags = taskUiState.board.tags,
                            recentLabels = taskUiState.recentLabels,
                            actions = TaskEditorActions(
                                common = TaskEditorActions.Common(
                                    onDismiss = viewModels.task::dismissEditor,
                                    onSave = viewModels.task::saveEditor,
                                    onDelete = viewModels.task::deleteEditorItem,
                                    onRestore = viewModels.task::restoreCurrentItem,
                                    onComplete = viewModels.task::completeCurrentItem,
                                    onReopen = viewModels.task::reopenCurrentItem,
                                    onPinToggle = viewModels.task::togglePin,
                                    onNewTagClick = viewModels.tag::openNewTag,
                                    onAddToMyDay = {
                                        val taskId = (editor as? TaskEditorState.TaskForm)?.taskId
                                        val task = taskUiState.board.tasks.firstOrNull { it.id == taskId }
                                        task?.let { selectedTask ->
                                            viewModels.myDay.addTaskToMyDay(selectedTask)
                                            viewModels.task.dismissEditor()
                                        }
                                    }
                                ),
                                task = TaskEditorActions.Task(
                                    onNameChange = viewModels.task::updateTaskName,
                                    onListChange = viewModels.task::updateTaskListId,
                                    onDescriptionChange = viewModels.task::updateTaskDescription,
                                    onDoDateChange = viewModels.task::updateTaskDoDate,
                                    onTimeChange = viewModels.task::updateTaskTime,
                                    onRepeatChange = viewModels.task::updateTaskRepeat,
                                    onPriorityChange = viewModels.task::updateTaskPriority,
                                    onTagToggle = viewModels.task::toggleTaskTag,
                                    onLabelChange = viewModels.task::updateTaskLabel,
                                    onMetricsChange = viewModels.task::updateTaskMetrics
                                ),
                                dailyPlan = TaskEditorActions.DailyPlan(
                                    onTimeChange = viewModels.task::updateDailyPlanTime,
                                    onTitleChange = viewModels.task::updateDailyPlanTitle,
                                    onNoteChange = viewModels.task::updateDailyPlanNote,
                                    onLabelChange = viewModels.task::updateDailyPlanLabel,
                                    onStatus = viewModels.task::updateDailyPlanStatus,
                                    onDelete = { itemId ->
                                        viewModels.myDay.deleteDailyPlanItem(itemId)
                                        viewModels.task.removeDailyPlanItemFromEditor(itemId)
                                    },
                                    onStartSprint = { item ->
                                        viewModels.myDay.startSprintForItem(item)
                                        viewModels.task.dismissEditor()
                                    }
                                ),
                                subTask = TaskEditorActions.SubTask(
                                    onToggle = viewModels.task::toggleSubTask,
                                    onAdd = viewModels.task::addSubTask,
                                    onNameChange = viewModels.task::updateSubTaskName,
                                    onRemove = viewModels.task::removeSubTask,
                                    onMove = viewModels.task::moveSubTask
                                ),
                                note = TaskEditorActions.Note(
                                    onTitleChange = viewModels.task::updateNoteTitle,
                                    onContentChange = viewModels.task::updateNoteContent,
                                    onListChange = viewModels.task::updateNoteListId,
                                    onDateChange = viewModels.task::updateNoteDate,
                                    onStartTimeChange = viewModels.task::updateNoteStartTime,
                                    onTagToggle = viewModels.task::toggleNoteTag,
                                    onLabelChange = viewModels.task::updateNoteLabel
                                )
                            )
                        )
                    }
                    myDayUiState.itemEditor?.let { editor ->
                        DailyPlanItemEditorSheet(
                            state = editor,
                            availableTags = myDayUiState.tags,
                            recentLabels = myDayUiState.recentLabels,
                            suggestions = myDayUiState.goalSuggestions,
                            onDismiss = viewModels.myDay::dismissDailyPlanEditor,
                            onTitleChange = viewModels.myDay::updateTitle,
                            onNoteChange = viewModels.myDay::updateNote,
                            onLabelChange = viewModels.myDay::updateLabel,
                            onStatusChange = viewModels.myDay::updateStatus,
                            onSourceChange = viewModels.myDay::updateEditorSource,
                            onDateChange = viewModels.myDay::updateDate,
                            onTimeChange = viewModels.myDay::updateTime,
                            onTagToggle = viewModels.myDay::toggleTag,
                            onNewTagClick = viewModels.tag::openNewTag,
                            onAdd = viewModels.myDay::addDailyPlan,
                            onDelete = viewModels.myDay::deleteDailyPlan,
                            onDuplicate = viewModels.myDay::duplicateDailyPlanItem,
                            onStartSprint = viewModels.myDay::startSprintFromEditor,
                            onUpgradeToTask = {
                                val current = myDayUiState.itemEditor
                                viewModels.myDay.dismissDailyPlanEditor()
                                if (current != null && current.itemId != null) {
                                    viewModels.task.openNewTaskFromDailyPlan(
                                        planItemId = current.itemId,
                                        title = current.title,
                                        note = current.note,
                                        label = current.label,
                                        tagIds = current.selectedTagIds
                                    )
                                }
                            }
                        )
                    }
                    myDayUiState.journalEditor?.let { editor ->
                        JournalEntryEditorSheet(
                            state = editor,
                            availableTags = myDayUiState.tags,
                            nowMinutes = myDayUiState.nowMinutes,
                            onDismiss = viewModels.myDay::dismissJournalEditor,
                            onLabelChange = viewModels.myDay::updateJournalEditorLabel,
                            onContentChange = viewModels.myDay::updateJournalEditorContent,
                            onLabelSelected = viewModels.myDay::applyJournalLabel,
                            onPromptSelected = viewModels.myDay::applyJournalPrompt,
                            onPromptCleared = viewModels.myDay::clearJournalPrompt,
                            onDiscardDraft = viewModels.myDay::discardJournalDraft,
                            onMoodToggle = viewModels.myDay::toggleJournalEditorMood,
                            onTagToggle = viewModels.myDay::toggleJournalEditorTag,
                            onNewTagClick = viewModels.tag::openNewTag,
                            onSave = viewModels.myDay::saveJournalEditor,
                            onDelete = { editor.entryId?.let { viewModels.myDay.deleteJournalEntry(it) } }
                        )
                    }
                    if (showJournalHistory) {
                        JournalHistorySheet(
                            state = journalHistoryUiState,
                            onMoodToggle = viewModels.journalHistory::toggleMood,
                            onSearchTextChange = viewModels.journalHistory::updateSearchText,
                            onTagToggle = viewModels.journalHistory::toggleTag,
                            onEntryClick = { entry ->
                                showJournalHistory = false
                                viewModels.myDay.openJournalEditor(entry)
                            },
                            onGoalClick = { goal ->
                                showJournalHistory = false
                                viewModels.reflect.focusDay(goal.startDate)
                                navState.resetTo(AppRoute.Reflect)
                            },
                            onLoadMore = viewModels.journalHistory::loadOlder,
                            onDismiss = { showJournalHistory = false }
                        )
                    }
                    tagUiState.editor?.let { tagEditor ->
                        TagEditorSheet(
                            editor = tagEditor,
                            onDismiss = viewModels.tag::dismissEditor,
                            onSave = { viewModels.tag.saveEditor() },
                            onDelete = { viewModels.tag.deleteEditorTag() },
                            onNameChange = viewModels.tag::updateName,
                            onColorChange = viewModels.tag::updateColor
                        )
                    }
                    reflectEditorState?.let { editor ->
                        PeriodGoalEditorSheet(
                            editor = editor,
                            onReviewChange = viewModels.reflect::updateEditorReview,
                            onGoalChange = viewModels.reflect::updateEditorGoal,
                            onRatingChange = viewModels.reflect::updateEditorRating,
                            onMetricsChange = viewModels.reflect::updateEditorMetrics,
                            onSave = viewModels.reflect::saveEditor,
                            onDismiss = viewModels.reflect::dismissEditor
                        )
                    }
                    (sprintState as? SprintState.Finished)?.let { finished ->
                        SprintCompletionDialog(
                            state = finished,
                            onSaveWin = viewModels.myDay::saveSprintAsWin,
                            onSaveAndBreak = viewModels.myDay::saveAndBreak,
                            onContinueNewPomodoro = viewModels.myDay::continueNewPomodoro,
                            onStartPomodoro = viewModels.myDay::upgradeToPomodoro,
                            onStartNextPomodoro = viewModels.myDay::startNextPomodoro,
                            onDismiss = viewModels.myDay::dismissFinishedSprint
                        )
                    }
                }
            }
        }
    }
}
