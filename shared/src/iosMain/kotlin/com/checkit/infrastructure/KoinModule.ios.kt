package com.checkit.infrastructure

import com.checkit.data.NoOpNestedSyncManager
import com.checkit.data.NoOpQuickNoteSyncManager
import com.checkit.data.NoOpTagSyncManager
import com.checkit.data.NestedSyncManager
import com.checkit.data.TagSyncManager
import com.checkit.auth.GoogleAccountManager
import com.checkit.auth.NoOpGoogleAccountManager
import com.checkit.data.GuidelinesStorage
import com.checkit.data.NoOpGuidelinesStorage
import com.checkit.data.QuickNoteSyncManager
import com.checkit.notifications.NoOpQuickNoteReminderScheduler
import com.checkit.notifications.NoOpRoutineReminderScheduler
import com.checkit.notifications.AppReminderScheduler
import com.checkit.notifications.CheckInReminderForceRunner
import com.checkit.notifications.CountdownScheduler
import com.checkit.notifications.DailyPlanScheduleReminderScheduler
import com.checkit.notifications.NoOpAppReminderScheduler
import com.checkit.notifications.NoOpCheckInReminderForceRunner
import com.checkit.notifications.NoOpCountdownScheduler
import com.checkit.notifications.NoOpDailyPlanScheduleReminderScheduler
import com.checkit.notifications.NoOpSprintNotificationScheduler
import com.checkit.notifications.QuickNoteReminderScheduler
import com.checkit.notifications.RoutineReminderScheduler
import com.checkit.notifications.SprintNotificationScheduler
import com.checkit.platform.BackupScheduler
import com.checkit.platform.NoOpBackupScheduler
import com.checkit.ui.quicknote.NoOpQuickNoteCameraCapture
import com.checkit.ui.quicknote.QuickNoteCameraCapture
import org.koin.dsl.module

actual fun platformModule() = module {
    single<DailyPlanScheduleReminderScheduler> { NoOpDailyPlanScheduleReminderScheduler() }
    single<AppReminderScheduler> { NoOpAppReminderScheduler() }
    single<CheckInReminderForceRunner> { NoOpCheckInReminderForceRunner() }
    single<CountdownScheduler> { NoOpCountdownScheduler() }
    single<SprintNotificationScheduler> { NoOpSprintNotificationScheduler() }
    single<QuickNoteReminderScheduler> { NoOpQuickNoteReminderScheduler() }
    single<RoutineReminderScheduler> { NoOpRoutineReminderScheduler() }
    single<QuickNoteSyncManager> { NoOpQuickNoteSyncManager() }
    single<GoogleAccountManager> { NoOpGoogleAccountManager() }
    single<NestedSyncManager> { NoOpNestedSyncManager() }
    single<TagSyncManager> { NoOpTagSyncManager() }
    single<QuickNoteCameraCapture> { NoOpQuickNoteCameraCapture() }
    single<BackupScheduler> { NoOpBackupScheduler() }
    single<GuidelinesStorage> { NoOpGuidelinesStorage() }
}
