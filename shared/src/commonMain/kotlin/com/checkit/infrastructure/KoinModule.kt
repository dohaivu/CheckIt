package com.checkit.infrastructure

import androidx.room3.RoomDatabase
import com.checkit.data.AppDataStore
import com.checkit.data.CheckItDatabase
import com.checkit.data.CheckItRepository
import com.checkit.data.DataStoreRoutineTodayStore
import com.checkit.data.DataStoreSettingsRepository
import com.checkit.data.QuickNoteRepository
import com.checkit.data.RoomCheckItRepository
import com.checkit.data.RoomQuickNoteRepository
import com.checkit.data.RoomRoutineRepository
import com.checkit.data.RoutineRepository
import com.checkit.data.RoutineTodayStore
import com.checkit.data.SettingsRepository
import com.checkit.data.buildCheckItDatabase
import com.checkit.data.createPreferencesDataStore
import com.checkit.data.provideDatabaseBuilder
import com.checkit.domain.notification.CheckInReminderPolicy
import com.checkit.domain.timer.CountdownManager
import com.checkit.domain.notification.DailyPlanScheduleReminderPolicy
import com.checkit.domain.sprint.SprintManager
import com.checkit.domain.usecase.AddDailyPlanItemUseCase
import com.checkit.domain.usecase.AddJournalEntryUseCase
import com.checkit.domain.usecase.AddListUseCase
import com.checkit.domain.usecase.AddSectionUseCase
import com.checkit.domain.usecase.AddNestedDocumentUseCase
import com.checkit.domain.usecase.AddNestedItemUseCase
import com.checkit.domain.usecase.ApplyNestedItemStyleUseCase
import com.checkit.domain.usecase.AddNoteUseCase
import com.checkit.domain.usecase.AddSuggestedTaskToMyDayUseCase
import com.checkit.domain.usecase.AddTagUseCase
import com.checkit.domain.usecase.AddTaskToDailyPlanUseCase
import com.checkit.domain.usecase.AddTaskUseCase
import com.checkit.domain.usecase.AutoAddTodayTasksToMyDayUseCase
import com.checkit.domain.usecase.BuildDayCloseSummaryUseCase
import com.checkit.domain.usecase.RebuildReflectStatsUseCase
import com.checkit.domain.usecase.ObserveDailyReflectStatsUseCase
import com.checkit.domain.usecase.CarryOverDailyPlanItemsUseCase
import com.checkit.domain.usecase.CompleteDayCloseUseCase
import com.checkit.domain.usecase.CompleteNoteUseCase
import com.checkit.domain.usecase.CompleteTaskUseCase
import com.checkit.domain.usecase.CopyNestedSubtreeUseCase
import com.checkit.domain.usecase.CopyNestedItemStyleUseCase
import com.checkit.domain.usecase.CutNestedSubtreeUseCase
import com.checkit.domain.usecase.DuplicateNestedItemUseCase
import com.checkit.domain.usecase.DeleteDailyPlanItemUseCase
import com.checkit.domain.usecase.DeleteJournalEntryUseCase
import com.checkit.domain.usecase.DeleteListUseCase
import com.checkit.domain.usecase.DeleteRoutineUseCase
import com.checkit.domain.usecase.ExportBackupUseCase
import com.checkit.domain.usecase.ExportNestedListToMarkdownUseCase
import com.checkit.domain.usecase.ExportNestedDocumentJsonUseCase
import com.checkit.domain.usecase.ImportNestedDocumentJsonUseCase
import com.checkit.domain.usecase.InsertNestedOutlineUseCase
import com.checkit.domain.usecase.InsertNestedSubtreeUseCase
import com.checkit.domain.usecase.ImportBackupUseCase
import com.checkit.domain.usecase.DeleteSectionUseCase
import com.checkit.domain.usecase.DeleteNestedDocumentUseCase
import com.checkit.domain.usecase.DeleteNestedItemsUseCase
import com.checkit.domain.usecase.DeleteNoteUseCase
import com.checkit.domain.usecase.PermanentlyDeleteNoteUseCase
import com.checkit.domain.usecase.PermanentlyDeleteTaskUseCase
import com.checkit.domain.usecase.DeleteTagUseCase
import com.checkit.domain.usecase.DeleteTaskUseCase
import com.checkit.domain.usecase.GetDailyPlanItemUseCase
import com.checkit.domain.usecase.GetNoteUseCase
import com.checkit.domain.usecase.GetTaskUseCase
import com.checkit.domain.usecase.MoveNoteUseCase
import com.checkit.domain.usecase.MoveTaskUseCase
import com.checkit.domain.usecase.IsTagNameTakenUseCase
import com.checkit.domain.usecase.MoveNestedItemsUseCase
import com.checkit.domain.usecase.NestedSubtreeClipboard
import com.checkit.domain.usecase.NestedStyleClipboard
import com.checkit.domain.usecase.ObserveDailyPlansUseCase
import com.checkit.domain.usecase.ObserveTaskSessionSummaryUseCase
import com.checkit.domain.usecase.ObserveHabitDailyRollupsForHabitUseCase
import com.checkit.domain.usecase.ObserveJournalEntriesUseCase
import com.checkit.domain.usecase.ObserveNestedDocumentTreeUseCase
import com.checkit.domain.usecase.ObserveNestedDocumentsUseCase
import com.checkit.domain.usecase.ObserveNestedTagsUseCase
import com.checkit.domain.usecase.ObserveNotesForDateUseCase
import com.checkit.domain.usecase.ObserveNotesInRangeUseCase
import com.checkit.domain.usecase.ObservePeriodGoalsUseCase
import com.checkit.domain.usecase.ObserveGoalHistoryUseCase
import com.checkit.domain.usecase.ObserveTaskBoardUseCase
import com.checkit.domain.usecase.ObserveTagUsageCountsUseCase
import com.checkit.domain.usecase.ObserveTasksForDateUseCase
import com.checkit.domain.usecase.ObserveTasksInRangeUseCase
import com.checkit.domain.usecase.ObserveTagsUseCase
import com.checkit.domain.usecase.ObserveWorkingTasksUseCase
import com.checkit.domain.usecase.PasteNestedSubtreeUseCase
import com.checkit.domain.usecase.ObserveRoutineLogsUseCase
import com.checkit.domain.usecase.ObserveRoutineTodayUseCase
import com.checkit.domain.usecase.ObserveRoutinesUseCase
import com.checkit.domain.usecase.ResetStaleRoutineTodayUseCase
import com.checkit.domain.usecase.SaveRoutineUseCase
import com.checkit.domain.usecase.ToggleRoutineStepUseCase
import com.checkit.domain.usecase.UpdateRoutineOrderUseCase
import com.checkit.domain.usecase.UpdateNoteStatusUseCase
import com.checkit.domain.usecase.UpdateTaskStatusUseCase
import com.checkit.domain.usecase.RenameNestedDocumentUseCase
import com.checkit.domain.usecase.ReorderNestedDocumentsUseCase
import com.checkit.domain.usecase.ReplaceNestedManualMetricsUseCase
import com.checkit.domain.usecase.RestoreNoteUseCase
import com.checkit.domain.usecase.RestoreTaskUseCase
import com.checkit.domain.usecase.SavePeriodGoalUseCase
import com.checkit.domain.usecase.SaveSprintAsWinUseCase
import com.checkit.domain.usecase.SelectTaskBoardItemsUseCase
import com.checkit.domain.usecase.SetNestedItemCheckboxEnabledUseCase
import com.checkit.domain.usecase.SetNestedItemsCheckedUseCase
import com.checkit.domain.usecase.SetNestedItemsCollapsedUseCase
import com.checkit.domain.usecase.SmartScheduleDailyPlanUseCase
import com.checkit.domain.usecase.SprintTransitionUseCase
import com.checkit.domain.usecase.ToggleNestedItemCollapsedUseCase
import com.checkit.domain.usecase.LinkDailyPlanItemToTaskUseCase
import com.checkit.domain.usecase.UpdateDailyPlanItemStatusUseCase
import com.checkit.domain.usecase.UpdateDailyPlanItemTagUseCase
import com.checkit.domain.usecase.UpdateDailyPlanItemTimeUseCase
import com.checkit.domain.usecase.UpdateDailyPlanItemUseCase
import com.checkit.domain.usecase.UpdateJournalEntryUseCase
import com.checkit.domain.usecase.UpdateListUseCase
import com.checkit.domain.usecase.UpdateSectionUseCase
import com.checkit.domain.usecase.UpdateNestedItemDateRangeUseCase
import com.checkit.domain.usecase.UpdateNestedItemBlockUseCase
import com.checkit.domain.usecase.UpdateNestedItemFormattingUseCase
import com.checkit.domain.usecase.UpdateNestedItemBorderUseCase
import com.checkit.domain.usecase.UpdateNestedItemCalloutUseCase
import com.checkit.domain.usecase.UpdateNestedItemCalloutLayoutUseCase
import com.checkit.domain.usecase.ResetNestedItemCalloutToDefaultsUseCase
import com.checkit.domain.usecase.UpdateNestedItemGuideDotUseCase
import com.checkit.domain.usecase.UpdateNestedItemGuideStyleUseCase
import com.checkit.domain.usecase.UpdateNestedItemGuideDotColorUseCase
import com.checkit.domain.usecase.UpdateNestedItemNumberingStyleUseCase
import com.checkit.domain.usecase.UpdateNestedDocumentNumberingStyleUseCase
import com.checkit.domain.usecase.UpdateNestedItemLabelUseCase
import com.checkit.domain.usecase.UpdateNestedItemMetricSettingsUseCase
import com.checkit.domain.usecase.UpdateNestedItemNoteUseCase
import com.checkit.domain.usecase.UpdateNestedItemPriorityUseCase
import com.checkit.domain.usecase.UpdateNestedItemProgressUseCase
import com.checkit.domain.usecase.UpdateNestedItemTagsUseCase
import com.checkit.domain.usecase.UpdateNestedItemTextUseCase
import com.checkit.domain.usecase.UpdateNoteUseCase
import com.checkit.domain.usecase.UpdateTagSortOrderUseCase
import com.checkit.domain.usecase.UpdateTagUseCase
import com.checkit.domain.usecase.UpdateTaskUseCase
import com.checkit.domain.usecase.UpsertDailyPlanItemUseCase
import com.checkit.domain.usecase.CreateQuickNoteUseCase
import com.checkit.domain.usecase.ClearExpiredQuickNoteRemindersUseCase
import com.checkit.domain.usecase.DeleteQuickNotePermanentlyUseCase
import com.checkit.domain.usecase.MaintainQuickNotesUseCase
import com.checkit.domain.usecase.MoveQuickNoteToBeDeletedUseCase
import com.checkit.domain.usecase.MoveQuickNoteUseCase
import com.checkit.domain.usecase.ObserveQuickNextUseCase
import com.checkit.domain.usecase.ObserveQuickNotesForWidgetUseCase
import com.checkit.domain.usecase.ObserveQuickToBeDeletedUseCase
import com.checkit.domain.usecase.RestoreQuickNoteUseCase
import com.checkit.domain.usecase.SetQuickNotePriorityUseCase
import com.checkit.domain.usecase.SetQuickNoteReminderUseCase
import com.checkit.notifications.AppReminderScheduler
import com.checkit.ui.calendar.CalendarViewModel
import com.checkit.ui.calendar.YearViewModel
import com.checkit.ui.guidelines.GuidelinesViewModel
import com.checkit.ui.quicknote.QuickNoteViewModel
import com.checkit.ui.myday.MyDayViewModel
import com.checkit.ui.nested.NestedListsViewModel
import com.checkit.ui.nested.NestedAppleHelper
import com.checkit.ui.reflect.HabitHeatmapViewModel
import com.checkit.ui.reflect.ReflectViewModel
import com.checkit.ui.journal.JournalHistoryViewModel
import com.checkit.ui.quicknote.QuickNoteMenuHelper
import com.checkit.ui.settings.SettingsViewModel
import com.checkit.ui.sprint.SprintUiHolder
import com.checkit.ui.sprint.SprintViewModel
import com.checkit.ui.tasks.TaskViewModel
import com.checkit.ui.tasks.list.ListViewModel
import com.checkit.ui.tasks.list.ListSectionViewModel
import com.checkit.ui.tasks.tag.TagViewModel
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.KoinAppDeclaration
import org.koin.dsl.module

expect fun platformModule(): Module

fun doInitKoin() {
    initKoin()
}

fun initKoin(config: KoinAppDeclaration? = null) =
    startKoin {
        config?.invoke(this)
        modules(
            platformModule(),
            provideCommonModule,
            provideDatabaseModule,
            provideInteractorModule,
            provideLocalServiceModule,
            provideViewModelModule
        )
    }

val provideCommonModule = module {
    single<CoroutineDispatcher> { Dispatchers.Default }
}

val provideInteractorModule = module {
    single { HttpClient() }
    single { SprintManager(get()) }
    single { CountdownManager(get()) }
    single { SaveSprintAsWinUseCase(get(), get(), get(), get(), get()) }
    single { SprintTransitionUseCase(get(), get(), get()) }
    single { SprintUiHolder(get(), get(), get()) }
    single { UpsertDailyPlanItemUseCase(get()) }
    single { AddSuggestedTaskToMyDayUseCase(get(), get(), get()) }
    single { RoomCheckItRepository(get(), get(), get(), get()) as CheckItRepository }
    single { ObserveTaskBoardUseCase(get()) }
    single { ObserveTagUsageCountsUseCase(get()) }
    single { GetTaskUseCase(get()) }
    single { GetDailyPlanItemUseCase(get()) }
    single { GetNoteUseCase(get()) }
    single { ObserveTasksForDateUseCase(get()) }
    single { ObserveNotesForDateUseCase(get()) }
    single { ObserveTasksInRangeUseCase(get()) }
    single { ObserveNotesInRangeUseCase(get()) }
    single { ObserveWorkingTasksUseCase(get()) }
    single { ObserveTagsUseCase(get()) }
    single { ObserveDailyPlansUseCase(get()) }
    single { ObserveTaskSessionSummaryUseCase(get()) }
    single { ObserveJournalEntriesUseCase(get()) }
    single { AddJournalEntryUseCase(get()) }
    single { UpdateJournalEntryUseCase(get()) }
    single { DeleteJournalEntryUseCase(get()) }
    single { AutoAddTodayTasksToMyDayUseCase(get(), get(), get()) }
    single { ObserveDailyReflectStatsUseCase(get()) }
    single { AddListUseCase(get()) }
    single { UpdateListUseCase(get()) }
    single { DeleteListUseCase(get()) }
    single { AddSectionUseCase(get()) }
    single { UpdateSectionUseCase(get()) }
    single { DeleteSectionUseCase(get()) }
    single { AddTagUseCase(get()) }
    single { UpdateTagUseCase(get()) }
    single { UpdateTagSortOrderUseCase(get()) }
    single { DeleteTagUseCase(get()) }
    single { IsTagNameTakenUseCase(get()) }
    single { AddTaskUseCase(get()) }
    single { UpdateTaskUseCase(get()) }
    single { DeleteTaskUseCase(get()) }
    single { PermanentlyDeleteTaskUseCase(get()) }
    single { RestoreTaskUseCase(get()) }
    single { MoveTaskUseCase(get()) }
    single { MoveNoteUseCase(get()) }
    single { CompleteTaskUseCase(get()) }
    single { CompleteNoteUseCase(get()) }
    single { UpdateTaskStatusUseCase(get()) }
    single { UpdateNoteStatusUseCase(get()) }
    single { AddTaskToDailyPlanUseCase(get()) }
    single { AddDailyPlanItemUseCase(get()) }
    single { LinkDailyPlanItemToTaskUseCase(get()) }
    single { UpdateDailyPlanItemTimeUseCase(get()) }
    single { UpdateDailyPlanItemUseCase(get()) }
    single { SmartScheduleDailyPlanUseCase(get()) }
    single { UpdateDailyPlanItemStatusUseCase(get()) }
    single { UpdateDailyPlanItemTagUseCase(get()) }
    single { DeleteDailyPlanItemUseCase(get()) }
    single { BuildDayCloseSummaryUseCase(get()) }
    single { CarryOverDailyPlanItemsUseCase(get(), get()) }
    single { ObservePeriodGoalsUseCase(get()) }
    single { ObserveHabitDailyRollupsForHabitUseCase(get()) }
    single { ObserveGoalHistoryUseCase(get()) }
    single { SavePeriodGoalUseCase(get()) }
    single { RebuildReflectStatsUseCase(get()) }
    single { CompleteDayCloseUseCase(get(), get(), get()) }
    single { AddNoteUseCase(get()) }
    single { UpdateNoteUseCase(get()) }
    single { DeleteNoteUseCase(get()) }
    single { PermanentlyDeleteNoteUseCase(get()) }
    single { RestoreNoteUseCase(get()) }
    single { SelectTaskBoardItemsUseCase() }
    single { ExportBackupUseCase(get()) }
    single { ImportBackupUseCase(get()) }
    single { CheckInReminderPolicy(get(), get()) }
    single { DailyPlanScheduleReminderPolicy(get(), get()) }
    single { ObserveNestedDocumentsUseCase(get()) }
    single { ObserveNestedTagsUseCase(get()) }
    single { ObserveNestedDocumentTreeUseCase(get()) }
    single { AddNestedDocumentUseCase(get()) }
    single { RenameNestedDocumentUseCase(get()) }
    single { DeleteNestedDocumentUseCase(get()) }
    single { ReorderNestedDocumentsUseCase(get()) }
    single { AddNestedItemUseCase(get()) }
    single { InsertNestedOutlineUseCase(get()) }
    single { UpdateNestedItemTextUseCase(get()) }
    single { UpdateNestedItemNoteUseCase(get()) }
    single { UpdateNestedItemLabelUseCase(get()) }
    single { UpdateNestedItemBlockUseCase(get()) }
    single { UpdateNestedItemFormattingUseCase(get()) }
    single { UpdateNestedItemBorderUseCase(get()) }
    single { UpdateNestedItemCalloutUseCase(get()) }
    single { UpdateNestedItemCalloutLayoutUseCase(get()) }
    single { ResetNestedItemCalloutToDefaultsUseCase(get()) }
    single { UpdateNestedItemPriorityUseCase(get()) }
    single { UpdateNestedItemGuideDotUseCase(get()) }
    single { UpdateNestedItemGuideDotColorUseCase(get()) }
    single { UpdateNestedItemGuideStyleUseCase(get()) }
    single { UpdateNestedItemNumberingStyleUseCase(get()) }
    single { UpdateNestedDocumentNumberingStyleUseCase(get()) }
    single { UpdateNestedItemDateRangeUseCase(get()) }
    single { UpdateNestedItemTagsUseCase(get()) }
    single { UpdateNestedItemMetricSettingsUseCase(get()) }
    single { UpdateNestedItemProgressUseCase(get()) }
    single { ReplaceNestedManualMetricsUseCase(get()) }
    single { SetNestedItemCheckboxEnabledUseCase(get()) }
    single { SetNestedItemsCheckedUseCase(get()) }
    single { ToggleNestedItemCollapsedUseCase(get()) }
    single { SetNestedItemsCollapsedUseCase(get()) }
    single { MoveNestedItemsUseCase(get()) }
    single { DeleteNestedItemsUseCase(get()) }
    single { NestedSubtreeClipboard() }
    single { NestedStyleClipboard() }
    single { CopyNestedItemStyleUseCase(get()) }
    single { ApplyNestedItemStyleUseCase(get()) }
    single { CopyNestedSubtreeUseCase(get()) }
    single { CutNestedSubtreeUseCase(get(), get()) }
    single { PasteNestedSubtreeUseCase(get(), get()) }
    single { InsertNestedSubtreeUseCase(get()) }
    single { DuplicateNestedItemUseCase(get()) }
    single { ExportNestedListToMarkdownUseCase() }
    single { ExportNestedDocumentJsonUseCase(get()) }
    single { ImportNestedDocumentJsonUseCase(get()) }
    single {
        NestedAppleHelper(
            observeDocuments = get(),
            observeTags = get(),
            observeTree = get(),
            addDocument = get(),
            renameDocumentUseCase = get(),
            deleteDocument = get(),
            reorderDocumentsUseCase = get(),
            addItem = get(),
            insertOutline = get(),
            insertNestedSubtreeUseCase = get(),
            updateItemText = get(),
            updateItemNote = get(),
            updateItemLabel = get(),
            updateItemBlock = get(),
            updateItemFormatting = get(),
            updateItemBorder = get(),
            updateItemCallout = get(),
            updateItemCalloutLayout = get(),
            resetItemCalloutToDefaults = get(),
            updateItemDateRange = get(),
            updateItemPriority = get(),
            updateItemGuideDot = get(),
            updateItemGuideDotColor = get(),
            updateItemGuideStyle = get(),
            updateItemNumberingStyle = get(),
            updateDocumentNumberingStyle = get(),
            updateItemTags = get(),
            updateItemMetricSettings = get(),
            updateItemProgress = get(),
            replaceManualMetrics = get(),
            setCheckboxEnabled = get(),
            setItemsChecked = get(),
            toggleCollapsedUseCase = get(),
            setItemsCollapsed = get(),
            moveItems = get(),
            deleteItems = get(),
            copySubtreeUseCase = get(),
            cutSubtreeUseCase = get(),
            pasteSubtreeUseCase = get(),
            duplicateItemUseCase = get(),
            subtreeClipboard = get(),
            styleClipboard = get(),
            copyStyle = get(),
            applyStyle = get(),
            exportDocumentJsonUseCase = get(),
            importDocumentJsonUseCase = get()
        )
    }
    single<QuickNoteRepository> { RoomQuickNoteRepository(get(), get(), get()) }
    single { ObserveQuickNextUseCase(get()) }
    single { ObserveQuickNotesForWidgetUseCase(get()) }
    single { ObserveQuickToBeDeletedUseCase(get()) }
    single { CreateQuickNoteUseCase(get()) }
    single { MoveQuickNoteToBeDeletedUseCase(get()) }
    single { DeleteQuickNotePermanentlyUseCase(get()) }
    single { RestoreQuickNoteUseCase(get()) }
    single { SetQuickNoteReminderUseCase(get()) }
    single { SetQuickNotePriorityUseCase(get()) }
    single { MoveQuickNoteUseCase(get()) }
    single { MaintainQuickNotesUseCase(get(), get()) }
    single { ClearExpiredQuickNoteRemindersUseCase(get()) }
    single<RoutineRepository> { RoomRoutineRepository(get()) }
    single<RoutineTodayStore> { DataStoreRoutineTodayStore(get()) }
    single { ObserveRoutinesUseCase(get()) }
    single { ObserveRoutineTodayUseCase(get()) }
    single { ResetStaleRoutineTodayUseCase(get()) }
    single { ObserveRoutineLogsUseCase(get()) }
    single { SaveRoutineUseCase(get(), get()) }
    single { DeleteRoutineUseCase(get(), get(), get()) }
    single { ToggleRoutineStepUseCase(get(), get()) }
    single { UpdateRoutineOrderUseCase(get()) }
    single { QuickNoteMenuHelper(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
}

val provideDatabaseModule = module {
    single<RoomDatabase.Builder<CheckItDatabase>> { provideDatabaseBuilder() }
    single { buildCheckItDatabase(get()) }
    single { get<CheckItDatabase>().checkItDao() }
    single { get<CheckItDatabase>().quickNoteDao() }
    single { com.checkit.data.QuickNoteSyncBridge(get()) }
    single { com.checkit.data.NestedSyncBridge(get()) }
    single { com.checkit.data.TagSyncBridge(get()) }
}

val provideLocalServiceModule = module {
    single { AppDataStore(createPreferencesDataStore()) }
    single<SettingsRepository> { DataStoreSettingsRepository(get()) }
}

val provideViewModelModule = module {
    viewModel {
        TaskViewModel(
            observeTaskBoard = get(),
            selectTaskBoardItems = get(),
            getTask = get(),
            getNote = get(),
            addTask = get(),
            addTaskToDailyPlan = get(),
            updateTask = get(),
            deleteTask = get(),
            restoreTask = get(),
            permanentlyDeleteTask = get(),
            completeTask = get(),
            completeNote = get(),
            updateTaskStatus = get(),
            updateNoteStatus = get(),
            addNote = get(),
            updateNote = get(),
            deleteNote = get(),
            restoreNote = get(),
            permanentlyDeleteNote = get(),
            moveTask = get(),
            moveNote = get(),
            updateDailyPlanItemTime = get(),
            updateDailyPlanItemStatus = get(),
            updateDailyPlanItemTag = get(),
            updateDailyPlanItem = get(),
            linkDailyPlanItemToTask = get(),
            observeTaskSessionSummary = get(),
            settingsRepository = get()
        )
    }
    viewModel { ListViewModel(get(), get(), get()) }
    viewModel { ListSectionViewModel(get(), get(), get()) }
    viewModel { TagViewModel(get(), get(), get(), get(), get(), get(), get()) }
    viewModel {
        CalendarViewModel(
            observeDailyPlans = get(),
            observePeriodGoals = get(),
            observeJournalEntries = get(),
            observeDailyReflectStats = get(),
            observeTasksInRange = get(),
            observeNotesInRange = get(),
            observeTasksForDate = get(),
            observeNotesForDate = get()
        )
    }
    viewModel {
        YearViewModel(
            observePeriodGoals = get(),
            observeDailyReflectStats = get()
        )
    }
    viewModel { JournalHistoryViewModel(get(), get(), get()) }
    viewModel { SprintViewModel(get()) }
    viewModel {
        MyDayViewModel(
            observeDailyPlans = get(),
            observeJournalEntries = get(),
            observePeriodGoals = get(),
            observeTags = get(),
            observeWorkingTasks = get(),
            observeNotesForDate = get(),
            addJournalEntry = get(),
            updateJournalEntry = get(),
            deleteJournalEntry = get(),
            deleteDailyPlanItemUseCase = get(),
            settingsRepository = get(),
            buildDayCloseSummary = get(),
            completeDayClose = get(),
            carryOverDailyPlanItems = get(),
            upsertDailyPlanItem = get(),
            addSuggestedTaskToMyDay = get(),
            updateDailyPlanItemTime = get(),
            smartSchedule = get(),
            observeRoutines = get(),
            observeRoutineToday = get(),
            resetStaleRoutineToday = get(),
            saveRoutine = get(),
            deleteRoutine = get(),
            toggleRoutineStep = get(),
            updateRoutineOrder = get(),
            sprint = get()
        )
    }
    viewModel {
        ReflectViewModel(
            repository = get(),
            observePeriodGoals = get(),
            observeGoalHistory = get(),
            savePeriodGoal = get(),
            observeRoutines = get(),
            observeRoutineLogs = get()
        )
    }
    viewModel { HabitHeatmapViewModel(get()) }
    viewModel { SettingsViewModel(get(), get(), get(), get<AppReminderScheduler>(), get(), get()) }
    viewModel { GuidelinesViewModel(get(), get()) }
    viewModel {
        NestedListsViewModel(
            observeDocumentsUseCase = get(),
            observeTagsUseCase = get(),
            observeTreeUseCase = get(),
            addDocumentUseCase = get(),
            renameDocumentUseCase = get(),
            deleteDocumentUseCase = get(),
            addItemUseCase = get(),
            updateItemTextUseCase = get(),
            updateItemNoteUseCase = get(),
            updateItemLabelUseCase = get(),
            updateItemBlockUseCase = get(),
            applyItemStyleUseCase = get(),
            updateItemFormattingUseCase = get(),
            updateItemBorderUseCase = get(),
            updateItemCalloutUseCase = get(),
            updateItemCalloutLayoutUseCase = get(),
            resetItemCalloutToDefaultsUseCase = get(),
            updateItemDateRangeUseCase = get(),
            updateItemPriorityUseCase = get(),
            updateItemGuideDotUseCase = get(),
            updateItemGuideDotColorUseCase = get(),
            updateItemGuideStyleUseCase = get(),
            updateItemNumberingStyleUseCase = get(),
            updateDocumentNumberingStyleUseCase = get(),
            updateItemTagsUseCase = get(),
            updateItemMetricSettingsUseCase = get(),
            updateItemProgressUseCase = get(),
            replaceNestedManualMetricsUseCase = get(),
            setCheckboxEnabledUseCase = get(),
            setItemsCheckedUseCase = get(),
            toggleCollapsedUseCase = get(),
            setItemsCollapsedUseCase = get(),
            moveItemsUseCase = get(),
            deleteItemsUseCase = get(),
            copySubtreeUseCase = get(),
            cutSubtreeUseCase = get(),
            pasteSubtreeUseCase = get(),
            duplicateItemUseCase = get(),
            subtreeClipboard = get(),
            settingsRepository = get(),
            syncManager = get(),
            accountManager = get()
        )
    }
    viewModel {
        QuickNoteViewModel(
            observeNext = get(),
            observeToBeDeleted = get(),
            createNote = get(),
            moveToBeDeleted = get(),
            setReminder = get(),
            moveNote = get(),
            deletePermanentlyUseCase = get(),
            restoreUseCase = get(),
            maintain = get(),
            syncManager = get(),
            cameraCapture = get(),
            setPriority = get(),
            countdownManager = get()
        )
    }
}
