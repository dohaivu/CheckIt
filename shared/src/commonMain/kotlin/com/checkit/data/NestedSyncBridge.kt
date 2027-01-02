package com.checkit.data

import com.checkit.domain.nested.sanitizeGuideDot

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.time.Clock

/**
 * Swift-friendly Room access for Firestore sync of one nested document,
 * shared by Android (`FirestoreNestedSyncManager`) and macOS (Swift
 * `NestedFirestoreSync`). Document mapping stays single-sourced in
 * [NestedSyncDocument]; platforms exchange JSON strings and ids/booleans.
 *
 * Sync is manual and scoped to the open document: the UI calls
 * `NestedSyncManager.syncDocument(documentId)`; nothing here triggers
 * automatically.
 */
class NestedSyncBridge(
    private val dao: CheckItDao,
) {
    /** JSON-encoded push document for the row, or null when not dirty/missing. */
    suspend fun dirtyDocumentJson(documentId: String): String? {
        val entity = dao.nestedDocumentById(documentId)?.takeIf { it.dirty } ?: return null
        return NestedSyncDocument.toJson(
            NestedSyncDocument.docToMap(
                id = entity.id,
                title = entity.title,
                sortOrder = entity.sortOrder,
                createdAtMillis = entity.createdAtMillis,
                updatedAtMillis = entity.updatedAtMillis,
                deleted = entity.deleted,
                numberingStyle = entity.numberingStyle,
            )
        )
    }

    /** JSON-encoded push documents for all dirty documents (list sync). */
    suspend fun dirtyDocumentJsons(): List<String> {
        return dao.getDirtyNestedDocuments().map { entity ->
            NestedSyncDocument.toJson(
                NestedSyncDocument.docToMap(
                    id = entity.id,
                    title = entity.title,
                    sortOrder = entity.sortOrder,
                    createdAtMillis = entity.createdAtMillis,
                    updatedAtMillis = entity.updatedAtMillis,
                    deleted = entity.deleted,
                    numberingStyle = entity.numberingStyle,
                )
            )
        }
    }

    /** JSON-encoded push documents for dirty items of one document. */
    suspend fun dirtyItemJsons(documentId: String): List<String> =
        itemJsons(dao.getDirtyNestedItemsForDocument(documentId))

    /**
     * JSON-encoded push documents for ALL dirty items. Both sync buttons
     * push these, so no edit is ever stranded by tapping the "wrong"
     * button; pull scopes stay per-button.
     */
    suspend fun dirtyAllItemJsons(): List<String> =
        itemJsons(dao.getDirtyNestedItems())

    /**
     * Stages a force push: bumps the document and every live item clock to
     * [nowMillis] (so the pushed rows win last-write-wins on other devices),
     * then returns the full local document plus all live items as JSON.
     * Returns null when the document is missing or already a tombstone.
     *
     * The bump is persisted before the upload, so a failed force push leaves
     * dirty rows that the next regular sync uploads anyway.
     */
    suspend fun stageForcePush(documentId: String, nowMillis: Long): NestedForcePushPayload? {
        val existing = dao.nestedDocumentById(documentId)?.takeIf { !it.deleted } ?: return null
        dao.touchNestedDocumentForForcePush(existing.id, nowMillis)
        dao.touchNestedItemsForForcePush(existing.id, nowMillis)
        val document = dao.nestedDocumentById(existing.id) ?: return null
        val items = dao.getLiveNestedItemsForDocument(existing.id)
        val tagsByItem = if (items.isEmpty()) {
            emptyMap()
        } else {
            dao.nestedItemTagsForItems(items.map { it.id })
                .groupBy { it.itemId }
                .mapValues { entry -> entry.value.map { it.tagId } }
        }
        return NestedForcePushPayload(
            documentJson = NestedSyncDocument.toJson(
                NestedForceSync.documentMap(document, nowMillis)
            ),
            itemJsons = items.map { item ->
                NestedSyncDocument.toJson(
                    NestedForceSync.itemMap(item, tagsByItem[item.id].orEmpty(), nowMillis)
                )
            },
            itemIds = items.map { it.id },
        )
    }

    /**
     * Applies a force pull: replaces the local document and items with the
     * remote rows verbatim (remote clocks kept, clean, unknown tag ids
     * dropped) in one transaction. Returns false for an invalid or
     * tombstoned remote document.
     */
    suspend fun replaceDocumentFromRemote(
        documentJson: String,
        itemJsons: List<String>,
    ): Boolean {
        val map = NestedSyncDocument.mapFromJson(documentJson) ?: return false
        val documentId = map[NestedSyncDocument.FIELD_ID] as? String ?: return false
        val document = NestedForceSync.pullDocument(map, documentId) ?: return false
        val remotes = itemJsons.mapNotNull { json ->
            NestedSyncDocument.mapFromJson(json)?.let { itemMap ->
                NestedSyncDocument.itemFromMap(document.id, itemMap)
            }
        }
        val referencedTagIds = remotes.flatMap { it.tagIds }.distinct()
        val knownTagIds = if (referencedTagIds.isEmpty()) {
            emptySet()
        } else {
            dao.tagsByIds(referencedTagIds).map { it.id }.toSet()
        }
        val pulled = NestedForceSync.pullItems(
            items = remotes,
            documentId = document.id,
            knownTagIds = knownTagIds,
            localCollapsedById = dao.getLiveNestedItemsForDocument(document.id)
                .associate { it.id to it.collapsed },
        )
        dao.replaceNestedDocumentFromSync(
            document = document,
            items = pulled.map { it.item },
            tagLinks = pulled.flatMap { row ->
                row.tagIds.map { tagId -> NestedItemTagEntity(itemId = row.item.id, tagId = tagId) }
            },
        )
        return true
    }

    private suspend fun itemJsons(items: List<NestedListItemEntity>): List<String> {
        if (items.isEmpty()) return emptyList()
        val tagsByItem = dao.nestedItemTagsForItems(items.map { it.id })
            .groupBy { it.itemId }.mapValues { entry -> entry.value.map { it.tagId } }
        return items.map { entity ->
            NestedSyncDocument.toJson(
                NestedSyncDocument.itemToMap(
                    id = entity.id,
                    documentId = entity.documentId,
                    parentId = entity.parentId,
                    position = entity.position,
                    text = entity.text,
                    note = entity.note,
                    label = entity.label,
                    checkboxEnabled = entity.checkboxEnabled,
                    checked = entity.checked,
                    completedAtMillis = entity.completedAtMillis,
                    block = entity.block,
                    textStyle = entity.textStyle,
                    textSize = entity.textSize,
                    textColor = entity.textColor,
                    backgroundColor = entity.backgroundColor,
                    borderShape = entity.borderShape,
                    borderStyle = entity.borderStyle,
                    borderColor = entity.borderColor,
                    borderWidth = entity.borderWidth,
                    callout = entity.callout,
                    calloutTitle = entity.calloutTitle,
                    calloutIcon = entity.calloutIcon,
                    calloutLayout = entity.calloutLayout,
                    guideDotColor = entity.guideDotColor,
                    guideStyle = entity.guideStyle,
                    guideDot = entity.guideDot,
                    numberingStyle = entity.numberingStyle,
                    startDateEpochDays = entity.startDateEpochDays,
                    endDateEpochDays = entity.endDateEpochDays,
                    priority = entity.priority,
                    actualMinutes = entity.actualMinutes,
                    metricRollupPolicy = entity.metricRollupPolicy,
                    showTrackedMinutes = entity.showTrackedMinutes,
                    progressPercent = entity.progressPercent,
                    manualMetricsJson = entity.manualMetricsJson,
                    tagIds = tagsByItem[entity.id].orEmpty(),
                    createdAtMillis = entity.createdAtMillis,
                    updatedAtMillis = entity.updatedAtMillis,
                    deleted = entity.deleted,
                )
            )
        }
    }

    suspend fun markDocumentClean(id: String, maxUpdatedAt: Long) {
        dao.markNestedDocumentsClean(listOf(id), maxUpdatedAt)
    }

    suspend fun markDocumentsClean(ids: List<String>, maxUpdatedAt: Long) {
        if (ids.isNotEmpty()) dao.markNestedDocumentsClean(ids, maxUpdatedAt)
    }

    suspend fun markItemsClean(ids: List<String>, maxUpdatedAt: Long) {
        if (ids.isNotEmpty()) dao.markNestedItemsClean(ids, maxUpdatedAt)
    }

    /** True when the document has unsynced item rows (cheap purge guard). */
    suspend fun hasDirtyItems(documentId: String): Boolean =
        dao.hasDirtyNestedItems(documentId)

    /**
     * Re-dirties all live rows so they upload after an account switch.
     * Returns the revived count. Tombstones stay untouched.
     */
    suspend fun markAllDirty(): Int =
        dao.markAllNestedDocumentsDirty() + dao.markAllNestedItemsDirty()

    /**
     * Last-write-wins merge of one remote document into Room. Returns true
     * when the remote won and was applied with dirty = false. A winning
     * remote tombstone also tombstones locally synced items (dirty edits
     * survive), mirroring local delete semantics so deletion converges.
     *
     * Same-millisecond ties with differing content heal: a clean local row
     * takes the remote, bumps its clock, and stays dirty so the healed
     * version pushes next sync — ties converge instead of forking forever.
     * `createdAtMillis` is write-once and always preserved.
     */
    suspend fun applyRemoteDocumentJson(json: String): Boolean {
        val map = NestedSyncDocument.mapFromJson(json) ?: return false
        val remote = NestedSyncDocument.docFromMap(
            documentId = map[NestedSyncDocument.FIELD_ID] as? String ?: "",
            map = map,
        ) ?: return false
        val existing = dao.nestedDocumentById(remote.id)
        val now = Clock.System.now().toEpochMilliseconds()
        val (updatedAt, dirty) = when {
            existing == null || remote.updatedAtMillis > existing.updatedAtMillis ->
                remote.updatedAtMillis to false
            remote.updatedAtMillis == existing.updatedAtMillis &&
                !existing.dirty && contentDiffers(
                    local = NestedSyncDocument.docToMap(
                        id = existing.id,
                        title = existing.title,
                        sortOrder = existing.sortOrder,
                        createdAtMillis = existing.createdAtMillis,
                        updatedAtMillis = existing.updatedAtMillis,
                        deleted = existing.deleted,
                        numberingStyle = existing.numberingStyle,
                    ),
                    remote = NestedSyncDocument.docToMap(
                        id = remote.id,
                        title = remote.title,
                        sortOrder = remote.sortOrder,
                        createdAtMillis = remote.createdAtMillis,
                        updatedAtMillis = remote.updatedAtMillis,
                        deleted = remote.deleted,
                        numberingStyle = remote.numberingStyle,
                    ),
                ) -> {
                println("NestedSync: healing tie on document ${remote.id}")
                now to true
            }
            else -> return false
        }
        dao.upsertNestedDocument(
            NestedDocumentEntity(
                id = remote.id,
                title = remote.title,
                sortOrder = remote.sortOrder,
                createdAtMillis = existing?.createdAtMillis ?: remote.createdAtMillis,
                updatedAtMillis = updatedAt,
                numberingStyle = remote.numberingStyle,
                dirty = dirty,
                deleted = remote.deleted,
            )
        )
        if (remote.deleted) {
            dao.tombstoneCleanItemsForDocument(remote.id, now)
        }
        return true
    }

    /**
     * Batch merge for pulls: parses all rows, drops items whose document is
     * unknown locally, orders parents before children (orphans reparented
     * to the root), then applies sequentially. Returns the applied count.
     * One bad row is skipped, never fatal.
     */
    suspend fun applyRemoteItemJsons(jsons: List<String>): Int {
        val remotes = jsons.mapNotNull { json ->
            val map = NestedSyncDocument.mapFromJson(json) ?: return@mapNotNull null
            NestedSyncDocument.itemFromMap(
                documentId = map[NestedSyncDocument.FIELD_DOCUMENT_ID] as? String ?: "",
                map = map,
            )
        }.filter { it.documentId.isNotBlank() }
        if (remotes.isEmpty()) return 0
        var applied = 0
        remotes.groupBy { it.documentId }.forEach { (documentId, items) ->
            ensureDocumentStub(documentId)
            val localIds = dao.nestedItemIdsForDocument(documentId).toSet()
            NestedSyncDocument.orderForApply(items, localIds).forEach { remote ->
                val won = runCatching { upsertRemoteItem(remote) }
                    .onFailure { println("NestedSync: skipping item ${remote.id}: ${it.message}") }
                    .getOrDefault(false)
                if (won) applied++
            }
        }
        return applied
    }

    /**
     * Creates a placeholder for items arriving without their document
     * (deleted/purged locally while live remotely). Zero clocks lose LWW
     * against any real version; clean so it never pushes junk. Data shown
     * beats data silently dropped.
     */
    private suspend fun ensureDocumentStub(documentId: String) {
        if (dao.nestedDocumentById(documentId) != null) return
        dao.insertNestedDocument(
            NestedDocumentEntity(
                id = documentId,
                title = "",
                createdAtMillis = 0L,
                updatedAtMillis = 0L,
                dirty = false,
                deleted = false,
            )
        )
        println("NestedSync: resurrected stub for document $documentId")
    }

    /**
     * Delete detection for a document missing remotely: a locally clean,
     * live row was deleted elsewhere (tombstone aged out) — tombstone it
     * so it converges instead of lingering. Dirty rows carry unpushed
     * edits and are never touched. Returns true when tombstoned.
     */
    suspend fun reconcileDocumentMissing(documentId: String, nowMillis: Long): Boolean {
        val entity = dao.nestedDocumentById(documentId) ?: return false
        if (entity.deleted || entity.dirty) return false
        dao.markDocumentsDeleted(listOf(documentId), nowMillis)
        dao.tombstoneCleanItemsForDocument(documentId, nowMillis)
        return true
    }

    /**
     * Delete detection over a full remote id set: clean, live local docs
     * missing remotely were deleted elsewhere. Returns the count.
     */
    suspend fun reconcileMissingDocuments(remoteIds: List<String>, nowMillis: Long): Int {
        val remote = remoteIds.toSet()
        val missing = dao.cleanLiveDocumentIds().filter { it !in remote }
        if (missing.isEmpty()) return 0
        dao.markDocumentsDeleted(missing, nowMillis)
        missing.forEach { dao.tombstoneCleanItemsForDocument(it, nowMillis) }
        return missing.size
    }

    /**
     * Delete detection over a full remote id set for one document's items.
     * Returns the count.
     */
    suspend fun reconcileMissingItems(
        documentId: String,
        remoteIds: List<String>,
        nowMillis: Long,
    ): Int {
        val remote = remoteIds.toSet()
        val missing = dao.cleanLiveItemIds(documentId).filter { it !in remote }
        if (missing.isEmpty()) return 0
        dao.markItemsDeleted(missing, nowMillis)
        return missing.size
    }

    /**
     * True when two row maps differ ignoring write-once `createdAtMillis`
     * (never merged). Numbers are canonicalized so Int-vs-Long never
     * false-positives across the JSON boundary.
     */
    private fun contentDiffers(local: Map<String, Any?>, remote: Map<String, Any?>): Boolean {
        val ignore = setOf(NestedSyncDocument.FIELD_CREATED_AT)
        return NestedSyncDocument.canonical(local - ignore) !=
            NestedSyncDocument.canonical(remote - ignore)
    }

    /**
     * Inserts one winning remote row with dirty = false and rebuilds its
     * tag links. Callers must guarantee the document exists and parents
     * apply first (see [applyRemoteItemJsons]); failures throw.
     */
    private suspend fun upsertRemoteItem(remote: RemoteNestedItem): Boolean {
        val existing = dao.nestedItemById(remote.id)
        if (existing != null && remote.updatedAtMillis < existing.updatedAtMillis) return false
        val now = Clock.System.now().toEpochMilliseconds()
        val knownRemoteTags = if (remote.tagIds.isNotEmpty()) {
            dao.tagsByIds(remote.tagIds).map { it.id }.toSet()
        } else emptySet()
        // Tie (same millisecond, both sides edited): a clean local row heals
        // by taking remote scalars but UNIONING tag membership, so neither
        // side's tags are lost; the bumped clock converges both sides.
        // A dirty local row keeps winning — its push is in flight or next.
        val (updatedAt, dirty, tagIds) =
            if (existing == null || remote.updatedAtMillis > existing.updatedAtMillis) {
                Triple(
                    remote.updatedAtMillis,
                    false,
                    remote.tagIds.filter { it in knownRemoteTags },
                )
            } else {
                if (existing.dirty) return false
                val localTags = localTagIds(existing.id)
                val union = (localTags + remote.tagIds.filter { it in knownRemoteTags }).distinct()
                if (!contentDiffers(itemMap(existing, localTags), itemMap(remote.copy(tagIds = union)))) {
                    return false
                }
                println("NestedSync: healing tie on item ${remote.id}")
                Triple(now, true, union)
            }
        dao.upsertNestedListItem(
            NestedListItemEntity(
                id = remote.id,
                documentId = remote.documentId,
                parentId = remote.parentId,
                position = remote.position,
                text = remote.text,
                note = remote.note,
                label = remote.label,
                checkboxEnabled = remote.checkboxEnabled,
                checked = remote.checked,
                completedAtMillis = remote.completedAtMillis,
                // Collapsed is local view state; never take it from the cloud.
                collapsed = existing?.collapsed ?: false,
                block = remote.block,
                textStyle = remote.textStyle,
                textSize = remote.textSize,
                fontFamily = remote.fontFamily,
                textColor = remote.textColor,
                backgroundColor = remote.backgroundColor,
                borderShape = remote.borderShape,
                borderStyle = remote.borderStyle,
                borderColor = remote.borderColor,
                borderWidth = remote.borderWidth,
                callout = remote.callout,
                calloutTitle = remote.calloutTitle,
                calloutIcon = remote.calloutIcon,
                calloutLayout = remote.calloutLayout,
                guideDotColor = remote.guideDotColor,
                guideStyle = remote.guideStyle,
                guideDot = sanitizeGuideDot(remote.guideDot),
                numberingStyle = remote.numberingStyle,
                startDateEpochDays = remote.startDateEpochDays,
                endDateEpochDays = remote.endDateEpochDays,
                priority = remote.priority,
                actualMinutes = remote.actualMinutes,
                metricRollupPolicy = remote.metricRollupPolicy,
                showTrackedMinutes = remote.showTrackedMinutes,
                progressPercent = remote.progressPercent,
                createdAtMillis = existing?.createdAtMillis ?: remote.createdAtMillis,
                updatedAtMillis = updatedAt,
                dirty = dirty,
                deleted = remote.deleted,
                manualMetricsJson = remote.manualMetricsJson,
            )
        )
        dao.replaceNestedItemTags(remote.id, tagIds)
        return true
    }

    /** Tag ids currently linked locally, sorted for order-insensitive compare. */
    private suspend fun localTagIds(itemId: String): List<String> =
        dao.nestedItemTagsForItems(listOf(itemId)).map { it.tagId }.sorted()

    private fun itemMap(entity: NestedListItemEntity, tagIds: List<String>): Map<String, Any?> =
        NestedSyncDocument.itemToMap(
            id = entity.id,
            documentId = entity.documentId,
            parentId = entity.parentId,
            position = entity.position,
            text = entity.text,
            note = entity.note,
            label = entity.label,
            checkboxEnabled = entity.checkboxEnabled,
            checked = entity.checked,
            completedAtMillis = entity.completedAtMillis,
            block = entity.block,
            textStyle = entity.textStyle,
            textSize = entity.textSize,
            fontFamily = entity.fontFamily,
            textColor = entity.textColor,
            backgroundColor = entity.backgroundColor,
            borderShape = entity.borderShape,
            borderStyle = entity.borderStyle,
            borderColor = entity.borderColor,
            borderWidth = entity.borderWidth,
            callout = entity.callout,
            calloutTitle = entity.calloutTitle,
            calloutIcon = entity.calloutIcon,
            calloutLayout = entity.calloutLayout,
            guideDotColor = entity.guideDotColor,
            guideStyle = entity.guideStyle,
            guideDot = entity.guideDot,
            numberingStyle = entity.numberingStyle,
            startDateEpochDays = entity.startDateEpochDays,
            endDateEpochDays = entity.endDateEpochDays,
            priority = entity.priority,
            actualMinutes = entity.actualMinutes,
            metricRollupPolicy = entity.metricRollupPolicy,
            showTrackedMinutes = entity.showTrackedMinutes,
            progressPercent = entity.progressPercent,
            manualMetricsJson = entity.manualMetricsJson,
            tagIds = tagIds,
            createdAtMillis = entity.createdAtMillis,
            updatedAtMillis = entity.updatedAtMillis,
            deleted = entity.deleted,
        )

    private fun itemMap(remote: RemoteNestedItem): Map<String, Any?> =
        NestedSyncDocument.itemToMap(
            id = remote.id,
            documentId = remote.documentId,
            parentId = remote.parentId,
            position = remote.position,
            text = remote.text,
            note = remote.note,
            label = remote.label,
            checkboxEnabled = remote.checkboxEnabled,
            checked = remote.checked,
            completedAtMillis = remote.completedAtMillis,
            block = remote.block,
            textStyle = remote.textStyle,
            textSize = remote.textSize,
            textColor = remote.textColor,
            backgroundColor = remote.backgroundColor,
            borderShape = remote.borderShape,
            borderStyle = remote.borderStyle,
            borderColor = remote.borderColor,
            borderWidth = remote.borderWidth,
            callout = remote.callout,
            calloutTitle = remote.calloutTitle,
            calloutIcon = remote.calloutIcon,
            calloutLayout = remote.calloutLayout,
            guideDotColor = remote.guideDotColor,
            guideStyle = remote.guideStyle,
            guideDot = sanitizeGuideDot(remote.guideDot),
            numberingStyle = remote.numberingStyle,
            startDateEpochDays = remote.startDateEpochDays,
            endDateEpochDays = remote.endDateEpochDays,
            priority = remote.priority,
            actualMinutes = remote.actualMinutes,
            metricRollupPolicy = remote.metricRollupPolicy,
            showTrackedMinutes = remote.showTrackedMinutes,
            progressPercent = remote.progressPercent,
            manualMetricsJson = remote.manualMetricsJson,
            tagIds = remote.tagIds.sorted(),
            createdAtMillis = remote.createdAtMillis,
            updatedAtMillis = remote.updatedAtMillis,
            deleted = remote.deleted,
        )

    /** Ids of uploaded tombstones of one document old enough to purge. */
    suspend fun purgeableItemIds(documentId: String, cutoffMillis: Long): List<String> =
        dao.getPurgeableNestedItemIdsForDocument(documentId, cutoffMillis)

    /** The document id when its tombstone is uploaded and old enough to purge. */
    suspend fun purgeableDocumentId(documentId: String, cutoffMillis: Long): String? {
        val entity = dao.nestedDocumentById(documentId) ?: return null
        return entity.id.takeIf {
            entity.deleted && !entity.dirty && entity.updatedAtMillis <= cutoffMillis
        }
    }

    /** Ids of uploaded document tombstones old enough to purge. */
    suspend fun purgeableDocumentIds(cutoffMillis: Long): List<String> =
        dao.getPurgeableNestedDocumentTombstones(cutoffMillis).map { it.id }

    suspend fun hardDeleteItems(ids: List<String>) {
        if (ids.isNotEmpty()) dao.hardDeleteNestedItems(ids)
    }

    suspend fun hardDeleteDocument(id: String) {
        dao.hardDeleteNestedDocuments(listOf(id))
    }

    /**
     * Full nested snapshot for pre-sync safety: written to app storage
     * before each sync (platform keeps the last 3). Never throws — a
     * snapshot must never break a sync. Restore is manual for now.
     */
    suspend fun exportNestedSnapshotJson(): String {
        val snapshot = NestedSyncSnapshot(
            exportedAtMillis = Clock.System.now().toEpochMilliseconds(),
            documents = dao.getAllNestedDocumentsOnce(),
            items = dao.getAllNestedListItemsOnce(),
            itemTags = dao.getAllNestedItemTagsOnce(),
        )
        return snapshotJson.encodeToString(NestedSyncSnapshot.serializer(), snapshot)
    }
}

@Serializable
data class NestedSyncSnapshot(
    val exportedAtMillis: Long,
    val documents: List<NestedDocumentEntity>,
    val items: List<NestedListItemEntity>,
    val itemTags: List<NestedItemTagEntity>,
)

/**
 * Staged force-push upload: the local document plus every live item, all
 * clock-bumped to the staging time. Swift receives this across the bridge.
 */
data class NestedForcePushPayload(
    val documentJson: String,
    val itemJsons: List<String>,
    val itemIds: List<String>,
)

private val snapshotJson = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
}
