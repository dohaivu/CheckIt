package com.checkit.data

import android.content.Context
import android.net.ConnectivityManager
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.checkit.domain.quicknote.QuickNoteRules
import com.checkit.util.awaitTask
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.time.Clock

private val Context.nestedSyncDataStore by preferencesDataStore(name = "nested_sync")

/**
 * Manual Firestore sync for nested lists on Android: one open document
 * ([syncDocument]) plus the document list ([syncDocuments]).
 *
 * Offline-first: every mutation is already in Room; sync pulls remote
 * state with last-write-wins on `updatedAtMillis` (watermarked for open document
 * items), pushes remaining dirty rows second, reconciles rows deleted elsewhere,
 * then purges uploaded tombstones after the shared retention window. An account
 * switch re-dirties live rows so they upload to the new collection instead of stranding.
 *
 * Unlike QuickNote there are no automatic triggers (no debounce, no
 * reconnect callback): the UI calls sync explicitly from sync buttons.
 * Failures are surfaced through [syncState]; the app stays fully usable
 * offline.
 */
class FirestoreNestedSyncManager(
    context: Context,
    private val bridge: NestedSyncBridge,
    private val tagBridge: TagSyncBridge,
) : NestedSyncManager {
    private val appContext = context.applicationContext
    private val dataStore = appContext.nestedSyncDataStore
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val syncMutex = Mutex()
    private val _syncState = MutableStateFlow(NestedSyncState())
    override val syncState: StateFlow<NestedSyncState> = _syncState.asStateFlow()

    override suspend fun syncDocument(documentId: String) {
        syncDocumentInternal(documentId = documentId, isFullPull = false)
    }

    suspend fun syncDocumentNow(documentId: String) {
        syncDocumentInternal(documentId = documentId, isFullPull = true)
    }

    private suspend fun syncDocumentInternal(documentId: String, isFullPull: Boolean) {
        syncMutex.withLock {
            writePreSyncSnapshot(documentId)
            val prepared = prepareSync(documentId) ?: return
            val (userId, firestore) = prepared
            Log.d(TAG, "Nested sync started uid=$userId doc=$documentId (isFullPull=$isFullPull)")
            val docsRef = firestore
                .collection(NestedSyncConfig.USERS_COLLECTION)
                .document(userId)
                .collection(NestedSyncConfig.DOCUMENTS_COLLECTION)
            val docRef = docsRef.document(documentId)
            val itemsRef = docRef.collection(NestedSyncConfig.ITEMS_COLLECTION)
            try {
                // PULL & MERGE FIRST:
                // Pull document header plus item updates (watermarked if incremental, full if initial/manual).
                var applied = 0
                var reconciled = 0
                val pullStart = Clock.System.now().toEpochMilliseconds()
                val lastSynced = if (isFullPull) 0L else (lastSyncedAt(documentId) ?: 0L)

                docRef.get().awaitTask().let { snapshot ->
                    if (snapshot.exists()) {
                        val data = sanitizeFirestoreMap(snapshot.data.orEmpty()) + (NestedSyncDocument.FIELD_ID to snapshot.id)
                        if (bridge.applyRemoteDocumentJson(NestedSyncDocument.toJson(data))) {
                            applied++
                        }
                    } else if (bridge.reconcileDocumentMissing(documentId, pullStart)) {
                        reconciled++
                    }
                }

                // Watermarked item query for performance & read cost savings:
                // Full query on initial sync or manual refresh; incremental query for subsequent runs.
                val itemQuery = if (lastSynced == 0L) {
                    itemsRef.get()
                } else {
                    itemsRef.whereGreaterThan(
                        NestedSyncDocument.FIELD_UPDATED_AT,
                        lastSynced - NestedSyncConfig.PULL_OVERLAP_MILLIS,
                    ).get()
                }
                val itemDocs = itemQuery.awaitTask().documents
                val itemJsons = itemDocs.map { doc ->
                    val data = sanitizeFirestoreMap(doc.data.orEmpty()) + (NestedSyncDocument.FIELD_ID to doc.id)
                    NestedSyncDocument.toJson(data)
                }

                // Batch apply orders parents before children so the self-FK can never fail on first pulls.
                applied += bridge.applyRemoteItemJsons(itemJsons)

                // Reconcile missing items only on full pulls when we have the complete remote item set.
                if (lastSynced == 0L) {
                    reconciled += bridge.reconcileMissingItems(documentId, remoteIds(itemJsons), pullStart)
                }

                // TAGS FIRST:
                // macOS pulls tags before items, so new tag ids must exist
                // remotely before any item referencing them is uploaded.
                val tagsPushed = mirrorTagsToCloud(firestore, userId)

                // PUSH REMAINING DIRTY SECOND:
                // Pushes the open document row (if still dirty) plus dirty items (batched).
                var pushed = 0
                bridge.dirtyDocumentJson(documentId)?.let { json ->
                    val map = NestedSyncDocument.mapFromJson(json) ?: return@let
                    docRef.set(map).awaitTask()
                    pushed++
                    bridge.markDocumentClean(
                        documentId,
                        (map[NestedSyncDocument.FIELD_UPDATED_AT] as? Number)?.toLong() ?: 0L,
                    )
                }
                pushed += pushAllDirtyItems(firestore, userId)

                // PURGE TOMBSTONES LAST:
                // Uploaded item tombstones, then the document tombstone.
                val purgeCutoff = pullStart - QuickNoteRules.PURGE_AFTER_MILLIS
                val purged = purgeItems(itemsRef, documentId, purgeCutoff) +
                    purgeDocument(docRef, documentId, purgeCutoff)

                setLastSyncedAt(documentId, pullStart)
                _syncState.value = NestedSyncState(NestedSyncStatus.SYNCED, documentId, pullStart)
                Log.i(
                    TAG,
                    "Nested sync succeeded doc=$documentId pulled=${itemJsons.size} " +
                        "applied=$applied reconciled=$reconciled tagsPushed=$tagsPushed " +
                        "pushed=$pushed purged=$purged",
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                recordSyncFailure(documentId, e)
            }
        }
    }

    /**
     * Force push: overwrites the cloud document with this device's rows and
     * makes the cloud item set mirror local (remote-only items are deleted).
     *
     * Local clocks are bumped to the staging time first, so the pushed
     * versions win last-write-wins on other devices. A failed push leaves
     * the rows dirty, so the next regular sync uploads them anyway.
     */
    override suspend fun forcePush(documentId: String): Boolean = syncMutex.withLock {
        writePreSyncSnapshot(documentId)
        val prepared = prepareSync(documentId, NestedSyncOperation.FORCE_PUSH) ?: return@withLock false
        val (userId, firestore) = prepared
        val docRef = nestedDocRef(firestore, userId, documentId)
        val itemsRef = docRef.collection(NestedSyncConfig.ITEMS_COLLECTION)
        try {
            val pushedAt = Clock.System.now().toEpochMilliseconds()
            val payload = bridge.stageForcePush(documentId, pushedAt) ?: run {
                recordFailure(
                    documentId,
                    "This document is not available on this device.",
                    NestedSyncOperation.FORCE_PUSH,
                )
                return@withLock false
            }
            val docMap = NestedSyncDocument.mapFromJson(payload.documentJson) ?: run {
                recordFailure(
                    documentId,
                    "Force push failed (invalid local document).",
                    NestedSyncOperation.FORCE_PUSH,
                )
                return@withLock false
            }
            docRef.set(docMap).awaitTask()
            val itemMaps = payload.itemJsons.mapNotNull { NestedSyncDocument.mapFromJson(it) }
            val pushed = 1 + pushMaps(firestore, itemsRef, itemMaps) { ids, max ->
                bridge.markItemsClean(ids, max)
            }

            // Mirror: anything in the cloud collection that is not local is removed.
            val remoteItemIds = itemsRef.get().awaitTask().documents.map { it.id }
            val extras = NestedForceSync.remoteExtrasToDelete(payload.itemIds, remoteItemIds)
            deleteRemoteDocuments(firestore, itemsRef, extras)

            bridge.markDocumentClean(documentId, pushedAt)
            setLastSyncedAt(documentId, pushedAt)
            _syncState.value = NestedSyncState(
                status = NestedSyncStatus.SYNCED,
                documentId = documentId,
                lastSyncedAt = pushedAt,
                message = "Force push complete",
                operation = NestedSyncOperation.FORCE_PUSH,
            )
            Log.i(
                TAG,
                "Nested force push succeeded doc=$documentId pushed=$pushed removedRemote=${extras.size}",
            )
            true
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            recordSyncFailure(documentId, e, NestedSyncOperation.FORCE_PUSH)
            false
        }
    }

    /**
     * Force pull: replaces this device's copy of the document with the cloud
     * copy (remote clocks kept, unknown tag ids dropped). Aborts without
     * touching local data when the cloud has no live copy.
     */
    override suspend fun forcePull(documentId: String): Boolean = syncMutex.withLock {
        writePreSyncSnapshot(documentId)
        val prepared = prepareSync(documentId, NestedSyncOperation.FORCE_PULL) ?: return@withLock false
        val (userId, firestore) = prepared
        val docRef = nestedDocRef(firestore, userId, documentId)
        val itemsRef = docRef.collection(NestedSyncConfig.ITEMS_COLLECTION)
        try {
            val pullStart = Clock.System.now().toEpochMilliseconds()
            val snapshot = docRef.get().awaitTask()
            if (!snapshot.exists()) {
                recordFailure(documentId, "No cloud copy to pull.", NestedSyncOperation.FORCE_PULL)
                return@withLock false
            }
            val data = sanitizeFirestoreMap(snapshot.data.orEmpty()) +
                (NestedSyncDocument.FIELD_ID to snapshot.id)
            val remoteDocument = NestedSyncDocument.docFromMap(documentId, data)
            if (remoteDocument == null || remoteDocument.deleted) {
                recordFailure(documentId, "No cloud copy to pull.", NestedSyncOperation.FORCE_PULL)
                return@withLock false
            }
            val itemJsons = itemsRef.get().awaitTask().documents.map { doc ->
                val itemData = sanitizeFirestoreMap(doc.data.orEmpty()) +
                    (NestedSyncDocument.FIELD_ID to doc.id)
                NestedSyncDocument.toJson(itemData)
            }
            if (!bridge.replaceDocumentFromRemote(NestedSyncDocument.toJson(data), itemJsons)) {
                recordFailure(
                    documentId,
                    "Force pull failed (invalid cloud copy).",
                    NestedSyncOperation.FORCE_PULL,
                )
                return@withLock false
            }
            setLastSyncedAt(documentId, pullStart)
            _syncState.value = NestedSyncState(
                status = NestedSyncStatus.SYNCED,
                documentId = documentId,
                lastSyncedAt = pullStart,
                message = "Force pull complete",
                operation = NestedSyncOperation.FORCE_PULL,
            )
            Log.i(
                TAG,
                "Nested force pull succeeded doc=$documentId items=${itemJsons.size}",
            )
            true
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            recordSyncFailure(documentId, e, NestedSyncOperation.FORCE_PULL)
            false
        }
    }

    /**
     * Manual sync of the document list: pulls full document set first,
     * pushes remaining dirty documents plus dirty items second, and purges
     * uploaded document tombstones last.
     */
    override suspend fun syncDocuments() {
        syncMutex.withLock {
            writePreSyncSnapshot(null)
            val prepared = prepareSync(null, NestedSyncOperation.LIST_SYNC) ?: return
            val (userId, firestore) = prepared
            Log.d(TAG, "Nested docs sync started uid=$userId")
            val docsRef = firestore
                .collection(NestedSyncConfig.USERS_COLLECTION)
                .document(userId)
                .collection(NestedSyncConfig.DOCUMENTS_COLLECTION)
            try {
                // PULL & MERGE FIRST:
                // Pull full documents. Manual sync converges: LWW applies
                // remote wins, delete detection tombstones clean rows missing remotely.
                var applied = 0
                val pullStart = Clock.System.now().toEpochMilliseconds()
                val docJsons = docsRef.get().awaitTask().documents.map { doc ->
                    val data = sanitizeFirestoreMap(doc.data.orEmpty()) + (NestedSyncDocument.FIELD_ID to doc.id)
                    NestedSyncDocument.toJson(data)
                }
                docJsons.forEach { json ->
                    if (bridge.applyRemoteDocumentJson(json)) applied++
                }
                val reconciled = bridge.reconcileMissingDocuments(remoteIds(docJsons), pullStart)

                // TAGS FIRST:
                // macOS pulls tags before documents/items, so new tag ids must
                // exist remotely before any item referencing them is uploaded.
                val tagsPushed = mirrorTagsToCloud(firestore, userId)

                // PUSH REMAINING DIRTY SECOND:
                // Push all dirty document rows (batched) plus all dirty items anywhere.
                val pushed = pushMaps(
                    firestore,
                    docsRef,
                    bridge.dirtyDocumentJsons().mapNotNull { NestedSyncDocument.mapFromJson(it) },
                ) { ids, max -> bridge.markDocumentsClean(ids, max) } +
                    pushAllDirtyItems(firestore, userId)

                // PURGE TOMBSTONES LAST:
                var purged = 0
                val purgeCutoff = pullStart - QuickNoteRules.PURGE_AFTER_MILLIS
                bridge.purgeableDocumentIds(purgeCutoff).forEach { id ->
                    purged += purgeItems(
                        docsRef.document(id).collection(NestedSyncConfig.ITEMS_COLLECTION),
                        id,
                        purgeCutoff,
                    )
                    purged += purgeDocument(docsRef.document(id), id, purgeCutoff)
                }

                setLastSyncedDocsAt(pullStart)
                _syncState.value = NestedSyncState(
                    status = NestedSyncStatus.SYNCED,
                    documentId = null,
                    lastSyncedAt = pullStart,
                    operation = NestedSyncOperation.LIST_SYNC,
                )
                Log.i(
                    TAG,
                    "Nested docs sync succeeded pulled=${docJsons.size} " +
                        "applied=$applied reconciled=$reconciled tagsPushed=$tagsPushed " +
                        "pushed=$pushed purged=$purged",
                )
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                recordSyncFailure(null, e, NestedSyncOperation.LIST_SYNC)
            }
        }
    }

    /**
     * Force-pushes this device's tag set to `users/{userId}/tags` and mirrors
     * the cloud collection to match: every live local tag is overwritten,
     * remote-only tags are deleted, and uploaded tombstones are purged.
     *
     * macOS is read-only for tags, so this is the only writer. Runs before
     * item upload so tags exist remotely when macOS pulls item tag ids.
     */
    private suspend fun mirrorTagsToCloud(firestore: FirebaseFirestore, userId: String): Int {
        val tagsRef = firestore
            .collection(NestedSyncConfig.USERS_COLLECTION)
            .document(userId)
            .collection(NestedSyncConfig.TAGS_COLLECTION)
        val tagMaps = tagBridge.liveTagJsons().mapNotNull { TagSyncDocument.mapFromJson(it) }
        val pushed = pushMaps(firestore, tagsRef, tagMaps) { ids, max ->
            tagBridge.markTagsClean(ids, max)
        }

        // Mirror: anything in the cloud collection that is not local is removed.
        val localIds = tagMaps.mapNotNull { it[TagSyncDocument.FIELD_ID] as? String }
        val remoteIds = tagsRef.get().awaitTask().documents.map { it.id }
        val extras = NestedForceSync.remoteExtrasToDelete(localIds, remoteIds)
        deleteRemoteDocuments(firestore, tagsRef, extras)
        tagBridge.purgeTagTombstones()

        Log.i(TAG, "Tag mirror pushed=$pushed removedRemote=${extras.size}")
        return pushed
    }

    /**
     * Pushes every dirty item across all documents, grouped by parent
     * collection. Both buttons use this so no edit is ever stranded by
     * tapping the "wrong" one; pull scopes stay per-button.
     */
    private suspend fun pushAllDirtyItems(firestore: FirebaseFirestore, userId: String): Int {
        val maps = bridge.dirtyAllItemJsons().mapNotNull { NestedSyncDocument.mapFromJson(it) }
        var pushed = 0
        maps.groupBy { it[NestedSyncDocument.FIELD_DOCUMENT_ID] as? String ?: "" }
            .filterKeys { it.isNotEmpty() }
            .forEach { (docId, group) ->
                val itemsRef = firestore
                    .collection(NestedSyncConfig.USERS_COLLECTION)
                    .document(userId)
                    .collection(NestedSyncConfig.DOCUMENTS_COLLECTION)
                    .document(docId)
                    .collection(NestedSyncConfig.ITEMS_COLLECTION)
                pushed += pushMaps(firestore, itemsRef, group) { ids, max ->
                    bridge.markItemsClean(ids, max)
                }
            }
        return pushed
    }

    private data class PreparedSync(val userId: String, val firestore: FirebaseFirestore)

    /**
     * Pre-sync safety snapshot (full nested JSON, last 3 kept). Never
     * throws: a snapshot must never break a sync.
     */
    private suspend fun writePreSyncSnapshot(documentId: String?) {
        try {
            val json = bridge.exportNestedSnapshotJson()
            withContext(Dispatchers.IO) {
                val dir = File(appContext.filesDir, SNAPSHOT_DIR).apply { mkdirs() }
                val name = "nested_${documentId ?: "docs"}_${Clock.System.now().toEpochMilliseconds()}.json"
                File(dir, name).writeText(json)
                dir.listFiles()
                    ?.sortedBy { it.lastModified() }
                    ?.dropLast(SNAPSHOT_KEEP)
                    ?.forEach { runCatching { it.delete() } }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "Pre-sync snapshot failed; continuing sync", e)
        }
    }

    /**
     * Shared online/config/sign-in prologue. Sets [syncState] and returns
     * null when a terminal state was already set (offline or sign-in fail).
     */
    private suspend fun prepareSync(
        documentId: String?,
        operation: NestedSyncOperation = NestedSyncOperation.SYNC,
    ): PreparedSync? {
        val last = if (documentId != null) lastSyncedAt(documentId) else lastSyncedDocsAt()
        if (!isOnline()) {
            _syncState.value = NestedSyncState(NestedSyncStatus.OFFLINE, documentId, last, operation = operation)
            return null
        }
        _syncState.value = NestedSyncState(NestedSyncStatus.SYNCING, documentId, last, operation = operation)
        val userId = ensureUserId()
        if (userId == null) {
            recordFailure(documentId, "Sign-in failed. Try again.", operation)
            return null
        }
        // Account switch (link, sign-in/out, reinstall-side): clean rows
        // would never upload to the new collection, stranding the device
        // split-brained with a green status. Re-dirty live rows instead.
        val lastUid = dataStore.data.map { it[KEY_LAST_UID] }.first()
        if (lastUid != userId) {
            val revived = bridge.markAllDirty()
            dataStore.edit { prefs -> prefs[KEY_LAST_UID] = userId }
            Log.i(TAG, "Account changed; marked $revived nested rows dirty for re-upload")
        }
        return PreparedSync(userId, FirebaseFirestore.getInstance(NestedSyncConfig.DATABASE_ID))
    }

    /**
     * Pushes maps into [collection] in batches, clears dirty flags guarded
     * by the pushed watermark per chunk, and returns the pushed count. Rows without
     * an id are skipped before batching so counts stay accurate.
     */
    private suspend fun pushMaps(
        firestore: FirebaseFirestore,
        collection: CollectionReference,
        maps: List<Map<String, Any?>>,
        markClean: suspend (ids: List<String>, maxUpdatedAt: Long) -> Unit,
    ): Int {
        val rows = maps.mapNotNull { map ->
            val id = map[NestedSyncDocument.FIELD_ID] as? String ?: return@mapNotNull null
            val updated = (map[NestedSyncDocument.FIELD_UPDATED_AT] as? Number)?.toLong() ?: 0L
            Triple(id, updated, map)
        }
        rows.chunked(NestedSyncConfig.PUSH_BATCH_SIZE).forEach { chunk ->
            val batch = firestore.batch()
            chunk.forEach { (id, _, map) -> batch.set(collection.document(id), map) }
            batch.commit().awaitTask()
            markClean(chunk.map { it.first }, chunk.maxOf { it.second })
        }
        return rows.size
    }

    /** Converts Firestore timestamps in a document map to millisecond longs. */
    private fun sanitizeFirestoreMap(map: Map<String, Any?>): Map<String, Any?> =
        map.mapValues { (_, value) ->
            if (value is Timestamp) {
                value.seconds * 1000 + value.nanoseconds / 1000000
            } else {
                value
            }
        }

    /** One nested document reference under the signed-in user. */
    private fun nestedDocRef(
        firestore: FirebaseFirestore,
        userId: String,
        documentId: String,
    ): DocumentReference = firestore
        .collection(NestedSyncConfig.USERS_COLLECTION)
        .document(userId)
        .collection(NestedSyncConfig.DOCUMENTS_COLLECTION)
        .document(documentId)

    /**
     * Deletes remote rows a force push found only in the cloud. Batched like
     * pushes so a large mirror never exceeds the commit limit.
     */
    private suspend fun deleteRemoteDocuments(
        firestore: FirebaseFirestore,
        collection: CollectionReference,
        ids: List<String>,
    ) {
        ids.chunked(NestedSyncConfig.PUSH_BATCH_SIZE).forEach { chunk ->
            val batch = firestore.batch()
            chunk.forEach { id -> batch.delete(collection.document(id)) }
            batch.commit().awaitTask()
        }
    }

    /** Ids of bridge JSON rows for delete detection. */
    private fun remoteIds(jsons: List<String>): List<String> =
        jsons.mapNotNull {
            NestedSyncDocument.mapFromJson(it)?.get(NestedSyncDocument.FIELD_ID) as? String
        }

    /**
     * Purges uploaded item tombstones of one document. Returns the count.
     */
    private suspend fun purgeItems(
        itemsRef: CollectionReference,
        documentId: String,
        cutoff: Long,
    ): Int {
        var purged = 0
        bridge.purgeableItemIds(documentId, cutoff).forEach { id ->
            try {
                itemsRef.document(id).delete().awaitTask()
                bridge.hardDeleteItems(listOf(id))
                purged++
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w(TAG, "Nested purge failed for item $id; will retry next sync", e)
            }
        }
        return purged
    }

    /**
     * Purges one uploaded document tombstone. Skipped while the document
     * still has dirty items, so list sync can never orphan unsynced item
     * rows through the cascading hard delete. Returns 0 or 1.
     */
    private suspend fun purgeDocument(
        docRef: DocumentReference,
        documentId: String,
        cutoff: Long,
    ): Int {
        val id = bridge.purgeableDocumentId(documentId, cutoff) ?: return 0
        if (bridge.hasDirtyItems(documentId)) return 0
        try {
            docRef.delete().awaitTask()
            bridge.hardDeleteDocument(id)
            return 1
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "Nested purge failed for document $id; will retry next sync", e)
            return 0
        }
    }

    private suspend fun lastSyncedAt(documentId: String): Long? =
        dataStore.data.map { it[longPreferencesKey(syncedKey(documentId))] }.first()

    private suspend fun setLastSyncedAt(documentId: String, value: Long) {
        dataStore.edit { prefs -> prefs[longPreferencesKey(syncedKey(documentId))] = value }
    }

    private fun syncedKey(documentId: String) = "last_synced_$documentId"

    private suspend fun lastSyncedDocsAt(): Long? =
        dataStore.data.map { it[KEY_LAST_SYNCED_DOCS] }.first()

    private suspend fun setLastSyncedDocsAt(value: Long) {
        dataStore.edit { prefs -> prefs[KEY_LAST_SYNCED_DOCS] = value }
    }

    private suspend fun recordFailure(
        documentId: String?,
        message: String,
        operation: NestedSyncOperation = NestedSyncOperation.SYNC,
    ) {
        _syncState.value = NestedSyncState(
            NestedSyncStatus.ERROR,
            documentId,
            documentId?.let { lastSyncedAt(it) } ?: lastSyncedDocsAt(),
            message,
            operation,
        )
        Log.w(TAG, "Nested sync failed for $documentId: $message")
    }

    /** Shared catch-block mapping: offline vs failed, surfaced via state. */
    private suspend fun recordSyncFailure(
        documentId: String?,
        e: Exception,
        operation: NestedSyncOperation = NestedSyncOperation.SYNC,
    ) {
        val offline = !isOnline()
        recordFailure(
            documentId,
            if (offline) "You're offline. Changes are saved on this device."
            else "Sync failed (${e.message ?: "unknown error"}). Try again.",
            operation,
        )
    }

    private fun isOnline(): Boolean =
        runCatching { connectivityManager.activeNetwork != null }.getOrDefault(true)

    private suspend fun ensureUserId(): String? = try {
        val auth = FirebaseAuth.getInstance()
        val existing = auth.currentUser?.uid
        if (existing != null) {
            existing
        } else {
            val uid = auth.signInAnonymously().awaitTask().user?.uid
            if (uid != null) {
                Log.d(TAG, "Anonymous sign-in succeeded (uid=${uid.take(6)}…)")
            }
            uid
        }
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Log.w(TAG, "Nested anonymous sign-in failed", e)
        null
    }

    companion object {
        private const val TAG = "NestedSync"
        private const val SNAPSHOT_DIR = "nested_sync_snapshots"
        private const val SNAPSHOT_KEEP = 3
        private val KEY_LAST_SYNCED_DOCS = longPreferencesKey("last_synced_docs")
        private val KEY_LAST_UID = stringPreferencesKey("uid")
    }
}
