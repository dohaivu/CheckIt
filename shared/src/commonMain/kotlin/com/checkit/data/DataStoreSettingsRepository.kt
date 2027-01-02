package com.checkit.data

import kotlinx.coroutines.flow.Flow

class DataStoreSettingsRepository(
    private val dataStore: AppDataStore,
) : SettingsRepository {

    override val settings: Flow<UserSettings> = dataStore.settings

    override suspend fun setLanguageCode(code: String) {
        dataStore.setLanguageCode(code)
    }

    override suspend fun setThemeModeCode(code: String) {
        dataStore.setThemeModeCode(code)
    }

    override suspend fun setColorSchemeModeCode(code: String) {
        dataStore.setColorSchemeModeCode(code)
    }

    override suspend fun setTaskWorkspaceViewCode(code: String) {
        dataStore.setTaskWorkspaceViewCode(code)
    }

    override suspend fun setTaskListDisplayTypeCode(code: String) {
        dataStore.setTaskListDisplayTypeCode(code)
    }

    override suspend fun setNestedDisplayTypeCode(code: String) {
        dataStore.setNestedDisplayTypeCode(code)
    }

    override suspend fun setNestedNotePreviewLines(lines: Int) {
        dataStore.setNestedNotePreviewLines(lines)
    }

    override suspend fun setNestedCleanMode(enabled: Boolean) {
        dataStore.setNestedCleanMode(enabled)
    }

    override suspend fun setNestedReadingThemeCode(code: String) {
        dataStore.setNestedReadingThemeCode(code)
    }

    override suspend fun setNestedPaperBackgroundCode(code: String) {
        dataStore.setNestedPaperBackgroundCode(code)
    }

    override suspend fun setNestedTodayFocus(ids: List<String>, epochDay: Int?) {
        dataStore.setNestedTodayFocus(ids, epochDay)
    }

    override suspend fun setTaskShowCompleted(showCompleted: Boolean) {
        dataStore.setTaskShowCompleted(showCompleted)
    }

    override suspend fun setTaskSortOptionCode(code: String) {
        dataStore.setTaskSortOptionCode(code)
    }

    override suspend fun setPlanReminderEnabled(enabled: Boolean) {
        dataStore.setPlanReminderEnabled(enabled)
    }

    override suspend fun setPlanReminderTimeMinutes(minutes: Int) {
        dataStore.setPlanReminderTimeMinutes(minutes)
    }

    override suspend fun setReviewReminderEnabled(enabled: Boolean) {
        dataStore.setReviewReminderEnabled(enabled)
    }

    override suspend fun setReviewReminderTimeMinutes(minutes: Int) {
        dataStore.setReviewReminderTimeMinutes(minutes)
    }

    override suspend fun setCheckInReminderEnabled(enabled: Boolean) {
        dataStore.setCheckInReminderEnabled(enabled)
    }

    override suspend fun setIdleCheckInThresholdMinutes(minutes: Int) {
        dataStore.setIdleCheckInThresholdMinutes(minutes)
    }

    override suspend fun setScheduleReminderEnabled(enabled: Boolean) {
        dataStore.setScheduleReminderEnabled(enabled)
    }

    override suspend fun setMyDayRemindersEnabled(enabled: Boolean) {
        dataStore.setMyDayRemindersEnabled(enabled)
    }

    override suspend fun setCheckInReminderLastShownAtMillis(millis: Long) {
        dataStore.setCheckInReminderLastShownAtMillis(millis)
    }

    override suspend fun setAutoMyDayLastRunEpochDay(epochDay: Int) {
        dataStore.setAutoMyDayLastRunEpochDay(epochDay)
    }

    override suspend fun setLastFabAction(type: String, id: String?) {
        dataStore.setLastFabAction(type, id)
    }

    override suspend fun setLastNestedDocumentId(id: String?) {
        dataStore.setLastNestedDocumentId(id)
    }

    override suspend fun setLastSelectedListId(id: String?) {
        dataStore.setLastSelectedListId(id)
    }

    override suspend fun addRecentLabel(label: String) {
        dataStore.addRecentLabel(label)
    }

    override suspend fun setBackupFolder(uri: String?, name: String?) {
        dataStore.setBackupFolder(uri, name)
    }

    override suspend fun setLastBackupAtMillis(millis: Long) {
        dataStore.setLastBackupAtMillis(millis)
    }

    override suspend fun setGuidelinesFolder(uri: String?, name: String?) {
        dataStore.setGuidelinesFolder(uri, name)
    }
}
