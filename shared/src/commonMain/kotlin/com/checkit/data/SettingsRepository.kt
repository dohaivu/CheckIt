package com.checkit.data

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Serializable
data class UserSettings(
    val languageCode: String = "en",
    val themeModeCode: String = "system",
    val colorSchemeModeCode: String = "sky_blue",
    val taskWorkspaceViewCode: String = "List",
    val taskListDisplayTypeCode: String = "Standard",
    val nestedDisplayTypeCode: String = "All",
    /** 0 = note icon only, -1 = unlimited, > 0 = preview line cap. */
    val nestedNotePreviewLines: Int = 2,
    /** Clean mode hides vertical guide lines and guide dots in nested outlines. */
    val nestedCleanMode: Boolean = false,
    /** Reading background palette for the nested outline workspace. */
    val nestedReadingThemeCode: String = "default",
    /** Local view-only paper backdrop for the nested outline viewport. */
    val nestedPaperBackgroundCode: String = "plain",
    /** Today Focus item ids, shared by all nested documents. */
    val nestedTodayFocusIds: List<String> = emptyList(),
    /** Local epoch day the focus ids were saved for; cleared on a new day. */
    val nestedTodayFocusEpochDay: Int? = null,
    val taskShowCompleted: Boolean = false,
    val taskSortOptionCode: String = "Custom",
    val planReminderEnabled: Boolean = true,
    val planReminderTimeMinutes: Int = 7 * 60,
    val reviewReminderEnabled: Boolean = true,
    val reviewReminderTimeMinutes: Int = 21 * 60,
    val checkInReminderEnabled: Boolean = true,
    val idleCheckInThresholdMinutes: Int = 60,
    val scheduleReminderEnabled: Boolean = true,
    val myDayRemindersEnabled: Boolean = true,
    val checkInReminderLastShownAtMillis: Long? = null,
    val autoMyDayLastRunEpochDay: Int? = null,
    val lastFabActionType: String = "QuickSprint",
    val lastFabActionId: String? = null,
    val lastNestedDocumentId: String? = null,
    val lastSelectedListId: String? = null,
    val recentLabels: List<String> = emptyList(),
    val backupFolderUri: String? = null,
    val backupFolderName: String? = null,
    val lastBackupAtMillis: Long? = null,
    val guidelinesFolderUri: String? = null,
    val guidelinesFolderName: String? = null
)

interface SettingsRepository {
    val settings: Flow<UserSettings>
    suspend fun setLanguageCode(code: String)
    suspend fun setThemeModeCode(code: String)
    suspend fun setColorSchemeModeCode(code: String)
    suspend fun setTaskWorkspaceViewCode(code: String)
    suspend fun setTaskListDisplayTypeCode(code: String)
    suspend fun setNestedDisplayTypeCode(code: String)
    suspend fun setNestedNotePreviewLines(lines: Int)
    suspend fun setNestedCleanMode(enabled: Boolean)
    suspend fun setNestedReadingThemeCode(code: String)
    suspend fun setNestedPaperBackgroundCode(code: String)
    suspend fun setNestedTodayFocus(ids: List<String>, epochDay: Int?)
    suspend fun setTaskShowCompleted(showCompleted: Boolean)
    suspend fun setTaskSortOptionCode(code: String)
    suspend fun setPlanReminderEnabled(enabled: Boolean)
    suspend fun setPlanReminderTimeMinutes(minutes: Int)
    suspend fun setReviewReminderEnabled(enabled: Boolean)
    suspend fun setReviewReminderTimeMinutes(minutes: Int)
    suspend fun setCheckInReminderEnabled(enabled: Boolean)
    suspend fun setIdleCheckInThresholdMinutes(minutes: Int)
    suspend fun setScheduleReminderEnabled(enabled: Boolean)
    suspend fun setMyDayRemindersEnabled(enabled: Boolean)
    suspend fun setCheckInReminderLastShownAtMillis(millis: Long)
    suspend fun setAutoMyDayLastRunEpochDay(epochDay: Int)
    suspend fun setLastFabAction(type: String, id: String?)
    suspend fun setLastNestedDocumentId(id: String?)
    suspend fun setLastSelectedListId(id: String?)
    suspend fun addRecentLabel(label: String)
    suspend fun setBackupFolder(uri: String?, name: String?)
    suspend fun setLastBackupAtMillis(millis: Long)
    suspend fun setGuidelinesFolder(uri: String?, name: String?)
}
