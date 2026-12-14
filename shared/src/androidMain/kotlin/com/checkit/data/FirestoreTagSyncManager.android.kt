package com.checkit.data

import android.content.Context
import android.net.ConnectivityManager
import android.util.Log
import com.checkit.util.awaitTask
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock

/**
 * Android tag force push, independent from nested document sync.
 *
 * Mirrors this device's local tag set to `users/{userId}/tags`: every live
 * tag is overwritten, remote-only tags are deleted, and uploaded tombstones
 * are purged. macOS is read-only for tags and force-pulls the same collection.
 */
class FirestoreTagSyncManager(
    context: Context,
    private val bridge: TagSyncBridge,
) : TagSyncManager {
    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val syncMutex = Mutex()
    private val _syncState = MutableStateFlow(TagSyncState())
    override val syncState: StateFlow<TagSyncState> = _syncState.asStateFlow()

    override suspend fun forcePush(): Boolean = syncMutex.withLock {
        val lastSynced = _syncState.value.lastSyncedAt
        if (!isOnline()) {
            _syncState.value = TagSyncState(
                TagSyncStatus.OFFLINE,
                lastSynced,
                "You're offline. Changes are saved on this device.",
            )
            return@withLock false
        }
        _syncState.value = TagSyncState(TagSyncStatus.SYNCING, lastSynced)
        val userId = ensureUserId() ?: run {
            _syncState.value = TagSyncState(
                TagSyncStatus.ERROR,
                lastSynced,
                "Sign-in failed. Try again.",
            )
            return@withLock false
        }

        try {
            val firestore = FirebaseFirestore.getInstance(NestedSyncConfig.DATABASE_ID)
            val tagsRef = firestore
                .collection(NestedSyncConfig.USERS_COLLECTION)
                .document(userId)
                .collection(NestedSyncConfig.TAGS_COLLECTION)
            val rows = bridge.liveTagJsons()
                .mapNotNull { json ->
                    val map = TagSyncDocument.mapFromJson(json) ?: return@mapNotNull null
                    val id = map[TagSyncDocument.FIELD_ID] as? String ?: return@mapNotNull null
                    Triple(
                        id,
                        (map[TagSyncDocument.FIELD_UPDATED_AT] as? Number)?.toLong() ?: 0L,
                        map,
                    )
                }

            var pushed = 0
            rows.chunked(NestedSyncConfig.PUSH_BATCH_SIZE).forEach { chunk ->
                val batch = firestore.batch()
                chunk.forEach { (id, _, map) -> batch.set(tagsRef.document(id), map) }
                batch.commit().awaitTask()
                bridge.markTagsClean(chunk.map { it.first }, chunk.maxOf { it.second })
                pushed += chunk.size
            }

            // Mirror: anything in the cloud collection that is not local is removed.
            val localIds = rows.map { it.first }
            val remoteIds = tagsRef.get().awaitTask().documents.map { it.id }
            val extras = NestedForceSync.remoteExtrasToDelete(localIds, remoteIds)
            extras.chunked(NestedSyncConfig.PUSH_BATCH_SIZE).forEach { chunk ->
                val batch = firestore.batch()
                chunk.forEach { id -> batch.delete(tagsRef.document(id)) }
                batch.commit().awaitTask()
            }

            bridge.purgeTagTombstones()
            val now = Clock.System.now().toEpochMilliseconds()
            _syncState.value = TagSyncState(
                TagSyncStatus.SYNCED,
                now,
                "Pushed $pushed tag${if (pushed == 1) "" else "s"}",
            )
            Log.i(
                TAG,
                "Tag push succeeded uid=$userId pushed=$pushed removedRemote=${extras.size}",
            )
            true
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val message = if (!isOnline()) {
                "You're offline. Changes are saved on this device."
            } else {
                "Tag sync failed (${e.message ?: "unknown error"}). Try again."
            }
            _syncState.value = TagSyncState(TagSyncStatus.ERROR, lastSynced, message)
            Log.w(TAG, "Tag sync failed", e)
            false
        }
    }

    private fun isOnline(): Boolean =
        runCatching { connectivityManager.activeNetwork != null }.getOrDefault(true)

    private suspend fun ensureUserId(): String? = try {
        val auth = FirebaseAuth.getInstance()
        val existing = auth.currentUser?.uid
        if (existing != null) {
            existing
        } else {
            auth.signInAnonymously().awaitTask().user?.uid
        }
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Log.w(TAG, "Tag anonymous sign-in failed", e)
        null
    }

    private companion object {
        const val TAG = "TagSync"
    }
}
