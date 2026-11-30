package com.checkit.domain.usecase

import com.checkit.data.NoOpQuickNoteSyncManager
import com.checkit.data.QuickNoteRepository
import com.checkit.domain.quicknote.QuickNote
import com.checkit.domain.quicknote.QuickNoteRules
import com.checkit.domain.quicknote.QuickNoteStatus
import com.checkit.domain.quicknote.QuickNoteType
import com.checkit.domain.TaskPriority
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock

private class FakeQuickNoteRepository : QuickNoteRepository {
    private val notes = mutableMapOf<String, QuickNote>()
    private val flow = MutableStateFlow(0)
    var reconciled = 0
        private set

    fun put(note: QuickNote) {
        notes[note.id] = note
    }

    fun get(id: String): QuickNote? = notes[id]

    private fun active() = notes.values.filter { !it.deleted }

    override fun observeNext(): Flow<List<QuickNote>> =
        flow.map { active().filter { it.status == QuickNoteStatus.NEXT } }

    override fun observeToBeDeleted(): Flow<List<QuickNote>> =
        flow.map { active().filter { it.status == QuickNoteStatus.TO_BE_DELETED } }

    override suspend fun create(content: String): QuickNote? = null

    override suspend fun create(
        content: String,
        type: QuickNoteType,
        attachmentLocalPath: String?,
    ): QuickNote? = null

    override suspend fun moveToBeDeleted(id: String) = Unit

    override suspend fun deletePermanently(id: String) {
        notes[id]?.let { notes[id] = it.copy(deleted = true) }
    }

    override suspend fun restore(id: String) = Unit

    override suspend fun setReminder(id: String, remindAt: Long?) {
        notes[id]?.let { notes[id] = it.copy(remindAt = remindAt) }
    }

    override suspend fun setPriority(id: String, priority: TaskPriority) {
        notes[id]?.let { notes[id] = it.copy(priority = priority) }
    }

    override suspend fun clearReminder(id: String) {
        notes[id]?.let { notes[id] = it.copy(remindAt = null) }
    }

    override suspend fun clearExpiredReminders(): Int {
        val now = Clock.System.now().toEpochMilliseconds()
        var count = 0
        notes.forEach { (id, note) ->
            if (!note.deleted && note.remindAt != null && note.remindAt <= now) {
                notes[id] = note.copy(remindAt = null)
                count++
            }
        }
        return count
    }

    override suspend fun move(id: String, beforeId: String?, afterId: String?) = Unit

    override suspend fun reorder(fromIndex: Int, toIndex: Int) = Unit

    override suspend fun autoTrashInactive(): Int {
        val now = Clock.System.now().toEpochMilliseconds()
        var count = 0
        notes.forEach { (id, note) ->
            if (note.status == QuickNoteStatus.NEXT && !note.deleted &&
                note.remindAt == null &&
                note.createdAt <= now - QuickNoteRules.INACTIVITY_AFTER_MILLIS
            ) {
                notes[id] = note.copy(
                    status = QuickNoteStatus.TO_BE_DELETED,
                    deleteAt = now + QuickNoteRules.DELETE_AFTER_MILLIS,
                    updatedAt = now,
                )
                count++
            }
        }
        return count
    }

    override suspend fun processExpired(): Int = 0

    override suspend fun reconcileReminders() {
        reconciled++
    }
}

class MaintainQuickNotesUseCaseTest {
    private val now = Clock.System.now().toEpochMilliseconds()

    private fun note(
        id: String,
        remindAt: Long?,
        updatedAt: Long = now - 1000,
        status: QuickNoteStatus = QuickNoteStatus.NEXT,
        createdAt: Long = now - 1000,
    ) = QuickNote(
        id = id,
        content = id,
        status = status,
        createdAt = createdAt,
        updatedAt = updatedAt,
        sortOrder = 1000.0,
        remindAt = remindAt,
        deleteAt = null,
        deleted = false,
    )

    @Test
    fun clearsPastDueRemindersButKeepsFutureOnes() = runTest {
        val repo = FakeQuickNoteRepository().apply {
            put(note("past", now - 60_000L))
            put(note("future", now + 3_600_000L))
            put(note("none", null))
        }
        MaintainQuickNotesUseCase(repo, NoOpQuickNoteSyncManager())()

        assertNull(repo.get("past")?.remindAt)
        assertEquals(now + 3_600_000L, repo.get("future")?.remindAt)
        assertNull(repo.get("none")?.remindAt)
        assertEquals(1, repo.reconciled)
    }

    @Test
    fun autoTrashesUntouchedNextAfter24h() = runTest {
        val old = now - QuickNoteRules.INACTIVITY_AFTER_MILLIS - 1000
        val repo = FakeQuickNoteRepository().apply {
            put(note("stale", null, createdAt = old))
        }
        MaintainQuickNotesUseCase(repo, NoOpQuickNoteSyncManager())()

        val moved = repo.get("stale")
        assertEquals(QuickNoteStatus.TO_BE_DELETED, moved?.status)
        assertNotNull(moved?.deleteAt)
        assertTrue(moved.deleteAt > now)
        assertTrue(moved.deleteAt <= now + QuickNoteRules.DELETE_AFTER_MILLIS + 60_000L)
    }

    @Test
    fun editsDoNotRestartAutoTrashClock() = runTest {
        val old = now - QuickNoteRules.INACTIVITY_AFTER_MILLIS - 1000
        val repo = FakeQuickNoteRepository().apply {
            put(note("edited", null, createdAt = old, updatedAt = now))
        }
        MaintainQuickNotesUseCase(repo, NoOpQuickNoteSyncManager())()

        assertEquals(QuickNoteStatus.TO_BE_DELETED, repo.get("edited")?.status)
    }

    @Test
    fun keepsRecentlyCreatedAndRemindedNotesInNext() = runTest {
        val old = now - QuickNoteRules.INACTIVITY_AFTER_MILLIS - 1000
        val repo = FakeQuickNoteRepository().apply {
            put(note("fresh", null, createdAt = now))
            put(note("reminded", now + 3_600_000L, createdAt = old))
            put(note("alreadyTrash", null, createdAt = old, status = QuickNoteStatus.TO_BE_DELETED))
        }
        MaintainQuickNotesUseCase(repo, NoOpQuickNoteSyncManager())()

        assertEquals(QuickNoteStatus.NEXT, repo.get("fresh")?.status)
        assertEquals(QuickNoteStatus.NEXT, repo.get("reminded")?.status)
        assertEquals(QuickNoteStatus.TO_BE_DELETED, repo.get("alreadyTrash")?.status)
        assertNull(repo.get("alreadyTrash")?.deleteAt)
    }
}
