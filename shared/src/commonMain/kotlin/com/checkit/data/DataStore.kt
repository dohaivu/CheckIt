package com.checkit.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.checkit.ui.MinutesPerDay
import com.checkit.domain.notification.CheckInReminderPolicy
import com.checkit.domain.routine.RoutineTodayState
import com.checkit.domain.routine.decodeRoutineChecks
import com.checkit.domain.routine.encodeRoutineChecks
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import okio.Path.Companion.toPath

class AppDataStore(private val dataStore: DataStore<Preferences>) {

    val settings: Flow<UserSettings> = dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { prefs ->
            UserSettings(
                languageCode = prefs[KEY_LANGUAGE] ?: UserSettings().languageCode,
                themeModeCode = prefs[KEY_THEME_MODE] ?: UserSettings().themeModeCode,
                colorSchemeModeCode = prefs[KEY_COLOR_SCHEME] ?: UserSettings().colorSchemeModeCode,
                taskWorkspaceViewCode = prefs[KEY_TASK_WORKSPACE_VIEW] ?: UserSettings().taskWorkspaceViewCode,
                taskListDisplayTypeCode = prefs[KEY_TASK_LIST_DISPLAY_TYPE] ?: UserSettings().taskListDisplayTypeCode,
                nestedDisplayTypeCode = prefs[KEY_NESTED_DISPLAY_TYPE] ?: UserSettings().nestedDisplayTypeCode,
                nestedNotePreviewLines = prefs[KEY_NESTED_NOTE_PREVIEW_LINES] ?: UserSettings().nestedNotePreviewLines,
                nestedCleanMode = prefs[KEY_NESTED_CLEAN_MODE] ?: UserSettings().nestedCleanMode,
                nestedReadingThemeCode = prefs[KEY_NESTED_READING_THEME] ?: UserSettings().nestedReadingThemeCode,
                nestedPaperBackgroundCode = prefs[KEY_NESTED_PAPER_BACKGROUND] ?: UserSettings().nestedPaperBackgroundCode,
                nestedTodayFocusIds = prefs[KEY_NESTED_TODAY_FOCUS_IDS]
                    ?.split(",")
                    ?.filter { it.isNotBlank() }
                    ?: emptyList(),
                nestedTodayFocusEpochDay = prefs[KEY_NESTED_TODAY_FOCUS_EPOCH_DAY],
                taskShowCompleted = prefs[KEY_TASK_SHOW_COMPLETED] ?: UserSettings().taskShowCompleted,
                taskSortOptionCode = prefs[KEY_TASK_SORT_OPTION] ?: UserSettings().taskSortOptionCode,
                planReminderEnabled = prefs[KEY_PLAN_REMINDER_ENABLED] ?: UserSettings().planReminderEnabled,
                planReminderTimeMinutes = prefs[KEY_PLAN_REMINDER_TIME] ?: UserSettings().planReminderTimeMinutes,
                reviewReminderEnabled = prefs[KEY_REVIEW_REMINDER_ENABLED] ?: UserSettings().reviewReminderEnabled,
                reviewReminderTimeMinutes = prefs[KEY_REVIEW_REMINDER_TIME] ?: UserSettings().reviewReminderTimeMinutes,
                checkInReminderEnabled = prefs[KEY_CHECK_IN_REMINDER_ENABLED] ?: UserSettings().checkInReminderEnabled,
                idleCheckInThresholdMinutes = prefs[KEY_IDLE_CHECK_IN_THRESHOLD] ?: UserSettings().idleCheckInThresholdMinutes,
                scheduleReminderEnabled = prefs[KEY_SCHEDULE_REMINDER_ENABLED] ?: UserSettings().scheduleReminderEnabled,
                myDayRemindersEnabled = prefs[KEY_MY_DAY_REMINDERS_ENABLED] ?: UserSettings().myDayRemindersEnabled,
                checkInReminderLastShownAtMillis = prefs[KEY_CHECK_IN_REMINDER_LAST_SHOWN],
                autoMyDayLastRunEpochDay = prefs[KEY_AUTO_MY_DAY_LAST_RUN_EPOCH_DAY],
                lastFabActionType = prefs[KEY_LAST_FAB_ACTION_TYPE] ?: UserSettings().lastFabActionType,
                lastFabActionId = prefs[KEY_LAST_FAB_ACTION_ID],
                lastNestedDocumentId = prefs[KEY_LAST_NESTED_DOCUMENT_ID],
                lastSelectedListId = prefs[KEY_LAST_SELECTED_LIST_ID],
                recentLabels = prefs[KEY_RECENT_LABELS]?.split(",")?.filter { it.isNotBlank() } ?: emptyList(),
                backupFolderUri = prefs[KEY_BACKUP_FOLDER_URI],
                backupFolderName = prefs[KEY_BACKUP_FOLDER_NAME],
                lastBackupAtMillis = prefs[KEY_LAST_BACKUP_AT],
                guidelinesFolderUri = prefs[KEY_GUIDELINES_FOLDER_URI],
                guidelinesFolderName = prefs[KEY_GUIDELINES_FOLDER_NAME]
            )
        }

    suspend fun setLanguageCode(code: String) {
        dataStore.edit { it[KEY_LANGUAGE] = code }
    }

    suspend fun setThemeModeCode(code: String) {
        dataStore.edit { it[KEY_THEME_MODE] = code }
    }

    suspend fun setColorSchemeModeCode(code: String) {
        dataStore.edit { it[KEY_COLOR_SCHEME] = code }
    }

    suspend fun setTaskWorkspaceViewCode(code: String) {
        dataStore.edit { it[KEY_TASK_WORKSPACE_VIEW] = code }
    }

    suspend fun setTaskListDisplayTypeCode(code: String) {
        dataStore.edit { it[KEY_TASK_LIST_DISPLAY_TYPE] = code }
    }

    suspend fun setNestedDisplayTypeCode(code: String) {
        dataStore.edit { it[KEY_NESTED_DISPLAY_TYPE] = code }
    }

    suspend fun setNestedNotePreviewLines(lines: Int) {
        dataStore.edit { it[KEY_NESTED_NOTE_PREVIEW_LINES] = lines.coerceIn(-1, 50) }
    }

    suspend fun setNestedCleanMode(enabled: Boolean) {
        dataStore.edit { it[KEY_NESTED_CLEAN_MODE] = enabled }
    }

    suspend fun setNestedReadingThemeCode(code: String) {
        dataStore.edit { it[KEY_NESTED_READING_THEME] = code }
    }

    suspend fun setNestedPaperBackgroundCode(code: String) {
        dataStore.edit { it[KEY_NESTED_PAPER_BACKGROUND] = code }
    }

    suspend fun setNestedTodayFocus(ids: List<String>, epochDay: Int?) {
        dataStore.edit {
            if (ids.isEmpty()) {
                it.remove(KEY_NESTED_TODAY_FOCUS_IDS)
            } else {
                it[KEY_NESTED_TODAY_FOCUS_IDS] = ids.joinToString(",")
            }
            if (epochDay == null) {
                it.remove(KEY_NESTED_TODAY_FOCUS_EPOCH_DAY)
            } else {
                it[KEY_NESTED_TODAY_FOCUS_EPOCH_DAY] = epochDay
            }
        }
    }

    suspend fun setTaskShowCompleted(showCompleted: Boolean) {
        dataStore.edit { it[KEY_TASK_SHOW_COMPLETED] = showCompleted }
    }

    suspend fun setTaskSortOptionCode(code: String) {
        dataStore.edit { it[KEY_TASK_SORT_OPTION] = code }
    }

    suspend fun setPlanReminderEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_PLAN_REMINDER_ENABLED] = enabled }
    }

    suspend fun setPlanReminderTimeMinutes(minutes: Int) {
        dataStore.edit { it[KEY_PLAN_REMINDER_TIME] = minutes.coerceIn(0, MinutesPerDay - 1) }
    }

    suspend fun setReviewReminderEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_REVIEW_REMINDER_ENABLED] = enabled }
    }

    suspend fun setReviewReminderTimeMinutes(minutes: Int) {
        dataStore.edit { it[KEY_REVIEW_REMINDER_TIME] = minutes.coerceIn(0, MinutesPerDay - 1) }
    }

    suspend fun setCheckInReminderEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_CHECK_IN_REMINDER_ENABLED] = enabled }
    }

    suspend fun setIdleCheckInThresholdMinutes(minutes: Int) {
        dataStore.edit {
            it[KEY_IDLE_CHECK_IN_THRESHOLD] = minutes.coerceIn(
                CheckInReminderPolicy.MinIdleThresholdMinutes,
                CheckInReminderPolicy.MaxIdleThresholdMinutes
            )
        }
    }

    suspend fun setScheduleReminderEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_SCHEDULE_REMINDER_ENABLED] = enabled }
    }

    suspend fun setMyDayRemindersEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_MY_DAY_REMINDERS_ENABLED] = enabled }
    }

    suspend fun setCheckInReminderLastShownAtMillis(millis: Long) {
        dataStore.edit { it[KEY_CHECK_IN_REMINDER_LAST_SHOWN] = millis }
    }

    suspend fun setAutoMyDayLastRunEpochDay(epochDay: Int) {
        dataStore.edit { it[KEY_AUTO_MY_DAY_LAST_RUN_EPOCH_DAY] = epochDay }
    }

    suspend fun setLastFabAction(type: String, id: String?) {
        dataStore.edit { prefs ->
            prefs[KEY_LAST_FAB_ACTION_TYPE] = type
            if (id != null) {
                prefs[KEY_LAST_FAB_ACTION_ID] = id
            } else {
                prefs.remove(KEY_LAST_FAB_ACTION_ID)
            }
        }
    }

    suspend fun setLastNestedDocumentId(id: String?) {
        dataStore.edit { prefs ->
            if (id != null) {
                prefs[KEY_LAST_NESTED_DOCUMENT_ID] = id
            } else {
                prefs.remove(KEY_LAST_NESTED_DOCUMENT_ID)
            }
        }
    }

    suspend fun setLastSelectedListId(id: String?) {
        dataStore.edit { prefs ->
            if (id != null) {
                prefs[KEY_LAST_SELECTED_LIST_ID] = id
            } else {
                prefs.remove(KEY_LAST_SELECTED_LIST_ID)
            }
        }
    }

    suspend fun addRecentLabel(label: String) {
        if (label.isBlank()) return
        dataStore.edit { prefs ->
            val current = prefs[KEY_RECENT_LABELS]?.split(",")?.filter { it.isNotBlank() }?.toMutableList() ?: mutableListOf()
            current.remove(label)
            current.add(0, label)
            prefs[KEY_RECENT_LABELS] = current.take(15).joinToString(",")
        }
    }

    suspend fun setLastBackupAtMillis(millis: Long) {
        dataStore.edit { it[KEY_LAST_BACKUP_AT] = millis }
    }

    suspend fun setBackupFolder(uri: String?, name: String?) {
        dataStore.edit { prefs ->
            if (uri != null) {
                prefs[KEY_BACKUP_FOLDER_URI] = uri
            } else {
                prefs.remove(KEY_BACKUP_FOLDER_URI)
            }
            if (name != null) {
                prefs[KEY_BACKUP_FOLDER_NAME] = name
            } else {
                prefs.remove(KEY_BACKUP_FOLDER_NAME)
            }
        }
    }

    suspend fun setGuidelinesFolder(uri: String?, name: String?) {
        dataStore.edit { prefs ->
            if (uri != null) {
                prefs[KEY_GUIDELINES_FOLDER_URI] = uri
            } else {
                prefs.remove(KEY_GUIDELINES_FOLDER_URI)
            }
            if (name != null) {
                prefs[KEY_GUIDELINES_FOLDER_NAME] = name
            } else {
                prefs.remove(KEY_GUIDELINES_FOLDER_NAME)
            }
        }
    }

    /** Transient routine checks for one day; reset by rollover logic when the day changes. */
    val routineToday: Flow<RoutineTodayState> = dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { prefs ->
            RoutineTodayState(
                epochDay = prefs[KEY_ROUTINE_DAY],
                checks = decodeRoutineChecks(prefs[KEY_ROUTINE_CHECKS_JSON])
            )
        }

    suspend fun setRoutineToday(epochDay: Int, checks: Map<String, Set<String>>) {
        dataStore.edit { prefs ->
            prefs[KEY_ROUTINE_DAY] = epochDay
            prefs[KEY_ROUTINE_CHECKS_JSON] = encodeRoutineChecks(checks)
        }
    }

    private companion object {
        val KEY_LANGUAGE = stringPreferencesKey("language")
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        val KEY_COLOR_SCHEME = stringPreferencesKey("color_scheme_mode")
        val KEY_TASK_WORKSPACE_VIEW = stringPreferencesKey("task_workspace_view")
        val KEY_TASK_LIST_DISPLAY_TYPE = stringPreferencesKey("task_list_display_type")
        val KEY_NESTED_DISPLAY_TYPE = stringPreferencesKey("nested_display_type")
        val KEY_NESTED_NOTE_PREVIEW_LINES = intPreferencesKey("nested_note_preview_lines")
        val KEY_NESTED_CLEAN_MODE = booleanPreferencesKey("nested_clean_mode")
        val KEY_NESTED_READING_THEME = stringPreferencesKey("nested_reading_theme")
        val KEY_NESTED_PAPER_BACKGROUND = stringPreferencesKey("nested_paper_background")
        val KEY_NESTED_TODAY_FOCUS_IDS = stringPreferencesKey("nested_today_focus_ids")
        val KEY_NESTED_TODAY_FOCUS_EPOCH_DAY = intPreferencesKey("nested_today_focus_epoch_day")
        val KEY_TASK_SHOW_COMPLETED = booleanPreferencesKey("task_show_completed")
        val KEY_TASK_SORT_OPTION = stringPreferencesKey("task_sort_option")
        val KEY_PLAN_REMINDER_ENABLED = booleanPreferencesKey("plan_reminder_enabled")
        val KEY_PLAN_REMINDER_TIME = intPreferencesKey("plan_reminder_time_minutes")
        val KEY_REVIEW_REMINDER_ENABLED = booleanPreferencesKey("review_reminder_enabled")
        val KEY_REVIEW_REMINDER_TIME = intPreferencesKey("review_reminder_time_minutes")
        val KEY_CHECK_IN_REMINDER_ENABLED = booleanPreferencesKey("check_in_reminder_enabled")
        val KEY_IDLE_CHECK_IN_THRESHOLD = intPreferencesKey("idle_check_in_threshold_minutes")
        val KEY_SCHEDULE_REMINDER_ENABLED = booleanPreferencesKey("schedule_reminder_enabled")
        val KEY_MY_DAY_REMINDERS_ENABLED = booleanPreferencesKey("my_day_reminders_enabled")
        val KEY_CHECK_IN_REMINDER_LAST_SHOWN = longPreferencesKey("check_in_reminder_last_shown_at_millis")
        val KEY_AUTO_MY_DAY_LAST_RUN_EPOCH_DAY = intPreferencesKey("auto_my_day_last_run_epoch_day")
        val KEY_LAST_FAB_ACTION_TYPE = stringPreferencesKey("last_fab_action_type")
        val KEY_LAST_FAB_ACTION_ID = stringPreferencesKey("last_fab_action_id")
        val KEY_LAST_NESTED_DOCUMENT_ID = stringPreferencesKey("last_nested_document_id")
        val KEY_LAST_SELECTED_LIST_ID = stringPreferencesKey("last_selected_list_id")
        val KEY_RECENT_LABELS = stringPreferencesKey("recent_labels")
        val KEY_BACKUP_FOLDER_URI = stringPreferencesKey("backup_folder_uri")
        val KEY_BACKUP_FOLDER_NAME = stringPreferencesKey("backup_folder_name")
        val KEY_LAST_BACKUP_AT = longPreferencesKey("last_backup_at_millis")
        val KEY_GUIDELINES_FOLDER_URI = stringPreferencesKey("guidelines_folder_uri")
        val KEY_GUIDELINES_FOLDER_NAME = stringPreferencesKey("guidelines_folder_name")
        val KEY_ROUTINE_DAY = intPreferencesKey("routine_today_epoch_day")
        val KEY_ROUTINE_CHECKS_JSON = stringPreferencesKey("routine_today_checks_json")
    }
}

internal const val dataStoreFileName = "settings.preferences_pb"

fun getPreferencesDataStore(path: String) = PreferenceDataStoreFactory.createWithPath {
    path.toPath()
}

expect fun createPreferencesDataStore(): DataStore<Preferences>
