package com.checkit.data

/**
 * Swift-friendly Room access for tag sync, shared by Android
 * (`FirestoreNestedSyncManager`) and macOS (Swift `NestedFirestoreSync`).
 *
 * Android uses [liveTagJsons]/[markTagsClean]/[purgeTagTombstones] to mirror
 * its local tag set to Firestore. macOS uses [replaceTagsFromRemote] to make
 * Room match the cloud copy. No tag push path exists on macOS, which keeps
 * tags read-only there.
 */
class TagSyncBridge(
    private val dao: CheckItDao,
) {
    /** JSON-encoded live tags for a force push, ordered like the UI. */
    suspend fun liveTagJsons(): List<String> =
        dao.getAllTagsOnce()
            .filter { !it.deleted }
            .sortedWith(compareBy({ it.sortOrder }, { it.name }))
            .map { TagSyncDocument.toJson(TagSyncDocument.tagToMap(it)) }

    /** Clears dirty flags guarded by the pushed watermark. */
    suspend fun markTagsClean(ids: List<String>, maxUpdatedAt: Long) {
        if (ids.isNotEmpty()) dao.markTagsClean(ids, maxUpdatedAt)
    }

    /**
     * Drops local tombstones after a successful mirror. Android never pulls
     * tags, so once the remote copy is deleted the local tombstone has no
     * remaining purpose.
     */
    suspend fun purgeTagTombstones() {
        val ids = dao.getAllTagsOnce().filter { it.deleted }.map { it.id }
        if (ids.isNotEmpty()) dao.hardDeleteTags(ids)
    }

    /**
     * Force pull: replaces the local tag set with [tagJsons] (remote clocks
     * kept, rows clean, local usage recency preserved) and returns how many
     * live tags were applied.
     */
    suspend fun replaceTagsFromRemote(tagJsons: List<String>): Int {
        val remote = tagJsons.mapNotNull { json ->
            val map = TagSyncDocument.mapFromJson(json) ?: return@mapNotNull null
            TagSyncDocument.tagFromMap(
                tagId = map[TagSyncDocument.FIELD_ID] as? String ?: "",
                map = map,
            )
        }
        val plan = TagSyncMerge.plan(dao.getAllTagsOnce(), remote)
        dao.replaceTagsFromRemote(plan.rows, plan.deleteIds)
        return plan.rows.size
    }
}
