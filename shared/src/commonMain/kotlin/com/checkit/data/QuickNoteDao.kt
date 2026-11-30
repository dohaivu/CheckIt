package com.checkit.data

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Upsert
import com.checkit.domain.quicknote.QuickNote
import com.checkit.domain.quicknote.QuickNoteRules
import com.checkit.domain.quicknote.QuickNoteStatus
import com.checkit.domain.quicknote.QuickNoteType
import com.checkit.domain.TaskPriority
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "quick_notes",
    indices = [
        Index("status"),
        Index("updatedAt"),
        Index(value = ["status", "sortOrder"]),
        Index("dirty", name = "index_quick_notes_dirty"),
    ]
)
data class QuickNoteEntity(
    @PrimaryKey val id: String,
    val content: String,
    val status: String,
    val createdAt: Long,
    val updatedAt: Long,
    val sortOrder: Double,
    val remindAt: Long?,
    val deleteAt: Long?,
    val deleted: Boolean,
    /** True when the row changed locally since the last successful upload. */
    val dirty: Boolean = true,
    val type: String = "TEXT",
    /** Device-local file path; never synced. */
    val attachmentLocalPath: String? = null,
    /** Remote download URL; synced. */
    val attachmentUrl: String? = null,
    /** TaskPriority name; only None or High are used. */
    val priority: String = "None",
)

fun QuickNoteEntity.toDomain(): QuickNote = QuickNote(
    id = id,
    content = content,
    status = runCatching { QuickNoteStatus.valueOf(status) }.getOrDefault(QuickNoteStatus.NEXT),
    createdAt = createdAt,
    updatedAt = updatedAt,
    sortOrder = sortOrder,
    remindAt = remindAt,
    deleteAt = deleteAt,
    deleted = deleted,
    type = runCatching { QuickNoteType.valueOf(type) }.getOrDefault(QuickNoteType.TEXT),
    attachmentLocalPath = attachmentLocalPath,
    attachmentUrl = attachmentUrl,
    priority = runCatching { TaskPriority.valueOf(priority) }.getOrNull()
        ?.let { QuickNoteRules.coercePriority(it) }
        ?: TaskPriority.None,
)

fun QuickNote.toEntity(dirty: Boolean = true): QuickNoteEntity = QuickNoteEntity(
    id = id,
    content = content,
    status = status.name,
    createdAt = createdAt,
    updatedAt = updatedAt,
    sortOrder = sortOrder,
    remindAt = remindAt,
    deleteAt = deleteAt,
    deleted = deleted,
    dirty = dirty,
    type = type.name,
    attachmentLocalPath = attachmentLocalPath,
    attachmentUrl = attachmentUrl,
    priority = priority.name,
)

@Dao
interface QuickNoteDao {
    @Query("SELECT * FROM quick_notes WHERE status = 'NEXT' AND deleted = 0 ORDER BY sortOrder ASC")
    fun observeNext(): Flow<List<QuickNoteEntity>>

    @Query("SELECT * FROM quick_notes WHERE status = 'TO_BE_DELETED' AND deleted = 0 ORDER BY deleteAt DESC")
    fun observeToBeDeleted(): Flow<List<QuickNoteEntity>>

    @Query("SELECT * FROM quick_notes WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): QuickNoteEntity?

    @Upsert
    suspend fun upsert(note: QuickNoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(note: QuickNoteEntity)

    @Query("UPDATE quick_notes SET status = 'TO_BE_DELETED', deleteAt = :deleteAt, remindAt = NULL, priority = 'None', updatedAt = :updatedAt, dirty = 1 WHERE id = :id")
    suspend fun moveToBeDeleted(id: String, deleteAt: Long, updatedAt: Long)

    @Query("UPDATE quick_notes SET remindAt = :remindAt, updatedAt = :updatedAt, dirty = 1 WHERE id = :id")
    suspend fun setReminder(id: String, remindAt: Long?, updatedAt: Long)

    @Query("UPDATE quick_notes SET sortOrder = :sortOrder, updatedAt = :updatedAt, dirty = 1 WHERE id = :id")
    suspend fun updateSortOrder(id: String, sortOrder: Double, updatedAt: Long)

    @Query("UPDATE quick_notes SET deleted = 1, updatedAt = :updatedAt, dirty = 1 WHERE id = :id")
    suspend fun markDeleted(id: String, updatedAt: Long)

    @Query("UPDATE quick_notes SET status = 'NEXT', deleteAt = NULL, remindAt = NULL, sortOrder = :sortOrder, createdAt = :updatedAt, updatedAt = :updatedAt, dirty = 1 WHERE id = :id")
    suspend fun restore(id: String, sortOrder: Double, updatedAt: Long)

    /**
     * Trash notes whose retention has lapsed ([deleteAt] reached) and are due
     * to become tombstones: still listed under TO_BE_DELETED with
     * deleted = 0. The caller marks them deleted = 1 (dirty = 1) so the
     * deletion syncs; the rows themselves are hard-deleted much later via
     * [getPurgeableTombstones].
     *
     * Not to be confused with [getDueReminders] (fired reminder times) or
     * [getInactiveNext] (NEXT notes old enough to auto-move to trash).
     */
    @Query("SELECT * FROM quick_notes WHERE status = 'TO_BE_DELETED' AND deleted = 0 AND deleteAt IS NOT NULL AND deleteAt <= :now")
    suspend fun getTrashDueForDeletion(now: Long): List<QuickNoteEntity>

    @Query("SELECT * FROM quick_notes WHERE deleted = 0 AND remindAt IS NOT NULL AND remindAt <= :now")
    suspend fun getDueReminders(now: Long): List<QuickNoteEntity>

    /**
     * Drops reminder times that already passed without firing (missed while
     * the device was off, alarm denied, etc.). Bumps updatedAt so the
     * cleared state propagates on next sync.
     */
    @Query("UPDATE quick_notes SET remindAt = NULL, updatedAt = :now, dirty = 1 WHERE deleted = 0 AND remindAt IS NOT NULL AND remindAt <= :now")
    suspend fun clearExpiredReminders(now: Long)

    /**
     * NEXT notes created before [cutoff] with no active reminder: candidates
     * for automatic move to TO_BE_DELETED. Age is measured from createdAt so
     * later edits don't restart the clock; active reminders exempt the note.
     */
    @Query("SELECT * FROM quick_notes WHERE status = 'NEXT' AND deleted = 0 AND createdAt <= :cutoff AND remindAt IS NULL ORDER BY createdAt ASC")
    suspend fun getInactiveNext(cutoff: Long): List<QuickNoteEntity>

    /**
     * Tombstones safe to purge: old enough that every device had a chance to
     * sync them, and confirmed uploaded (dirty = 0).
     */
    @Query("SELECT * FROM quick_notes WHERE deleted = 1 AND dirty = 0 AND updatedAt <= :cutoff ORDER BY updatedAt ASC")
    suspend fun getPurgeableTombstones(cutoff: Long): List<QuickNoteEntity>

    @Query("DELETE FROM quick_notes WHERE id IN (:ids)")
    suspend fun hardDelete(ids: List<String>)

    @Query("SELECT * FROM quick_notes WHERE deleted = 0 AND remindAt IS NOT NULL")
    suspend fun getScheduledReminders(): List<QuickNoteEntity>

    @Query("SELECT COALESCE(MAX(sortOrder), 0.0) FROM quick_notes WHERE status = 'NEXT' AND deleted = 0")
    suspend fun maxNextSortOrder(): Double

    @Query("SELECT * FROM quick_notes WHERE deleted = 0 ORDER BY updatedAt DESC")
    suspend fun getAllActive(): List<QuickNoteEntity>

    @Query("SELECT * FROM quick_notes ORDER BY updatedAt DESC")
    suspend fun getAllForSync(): List<QuickNoteEntity>

    @Query("SELECT * FROM quick_notes WHERE dirty = 1 ORDER BY updatedAt ASC")
    suspend fun getDirty(): List<QuickNoteEntity>

    /**
     * Clears the dirty flag only for rows unchanged since they were read for
     * upload, so edits landing mid-push stay dirty and upload next time.
     */
    @Query("UPDATE quick_notes SET dirty = 0 WHERE id IN (:ids) AND updatedAt <= :maxUpdatedAt")
    suspend fun markClean(ids: List<String>, maxUpdatedAt: Long)

    /**
     * Re-dirties all live rows so they upload after an account switch.
     * Tombstones stay untouched (already synced deletions need no re-push).
     */
    @Query("UPDATE quick_notes SET dirty = 1 WHERE deleted = 0")
    suspend fun markAllDirty(): Int

    @Query("UPDATE quick_notes SET attachmentUrl = :url, updatedAt = :updatedAt, dirty = 1 WHERE id = :id")
    suspend fun setAttachmentUrl(id: String, url: String, updatedAt: Long)

    @Query("UPDATE quick_notes SET priority = :priority, updatedAt = :updatedAt, dirty = 1 WHERE id = :id")
    suspend fun setPriority(id: String, priority: String, updatedAt: Long)

    // ---------------- JSON backup / restore ----------------

    @Query("SELECT * FROM quick_notes")
    suspend fun getAllOnce(): List<QuickNoteEntity>

    @Query("DELETE FROM quick_notes")
    suspend fun clearAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rows: List<QuickNoteEntity>)
}
