package com.checkit.ui.settings

import com.checkit.auth.GoogleAccountState
import com.checkit.ui.AppColorSchemeMode
import com.checkit.ui.AppLanguage
import com.checkit.ui.AppThemeMode
import com.checkit.ui.nested.NestedReadingTheme

data class ReminderSettingsUiState(
    val planEnabled: Boolean = true,
    val planTimeMinutes: Int = 7 * 60,
    val reviewEnabled: Boolean = true,
    val reviewTimeMinutes: Int = 21 * 60,
    val checkInEnabled: Boolean = true,
    val idleThresholdMinutes: Int = 30,
    val scheduleEnabled: Boolean = true,
    val myDayRemindersEnabled: Boolean = true,
    val checkInLastShownAtMillis: Long? = null,
)

data class SettingsUiState(
    val language: AppLanguage = AppLanguage.English,
    val themeMode: AppThemeMode = AppThemeMode.System,
    val colorSchemeMode: AppColorSchemeMode = AppColorSchemeMode.SkyBlue,
    val nestedReadingTheme: NestedReadingTheme = NestedReadingTheme.Default,
    val lastNestedDocumentId: String? = null,
    val reminders: ReminderSettingsUiState = ReminderSettingsUiState(),
    val tagUsageSort: TagUsageSort = TagUsageSort.MostUsed,
    val account: GoogleAccountState = GoogleAccountState(),
    val backupFolderUri: String? = null,
    val backupFolderName: String? = null,
    val lastBackupAtMillis: Long? = null,
    val guidelinesFolderUri: String? = null,
    val guidelinesFolderName: String? = null,
)

enum class TagUsageSort {
    MostUsed,
    RecentlyUsed,
    Alphabetical
}
