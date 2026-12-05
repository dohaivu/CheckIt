package com.checkit.data

/**
 * Pure merge decision for the macOS force pull of tags.
 *
 * The cloud copy is authoritative: local-only tags are hard-deleted and every
 * remote tag replaces the local name/color/sort order. Device-local
 * `lastUsedAtMillis` is preserved for ids that already exist, and
 * `createdAtMillis` is write-once.
 */
object TagSyncMerge {

    data class Plan(
        val deleteIds: List<String>,
        val rows: List<TagEntity>,
    )

    fun plan(local: List<TagEntity>, remote: List<RemoteTag>): Plan {
        // The local table has a unique name index. Drop malformed rows and
        // collapse duplicates deterministically (first row wins) so applying
        // the plan can never violate that index.
        val liveRemoteById = LinkedHashMap<String, RemoteTag>()
        val seenNames = HashSet<String>()
        remote.forEach { tag ->
            if (tag.deleted || tag.id.isBlank() || tag.name.isBlank()) return@forEach
            if (liveRemoteById.containsKey(tag.id)) return@forEach
            if (!seenNames.add(tag.name)) return@forEach
            liveRemoteById[tag.id] = tag
        }

        val localById = local.associateBy { it.id }
        val deleteIds = local.map { it.id }.filter { it !in liveRemoteById }
        val rows = liveRemoteById.values.map { remoteTag ->
            val existing = localById[remoteTag.id]
            TagEntity(
                id = remoteTag.id,
                name = remoteTag.name,
                color = remoteTag.color,
                sortOrder = remoteTag.sortOrder,
                lastUsedAtMillis = existing?.lastUsedAtMillis ?: 0L,
                createdAtMillis = existing?.createdAtMillis ?: remoteTag.createdAtMillis,
                updatedAtMillis = remoteTag.updatedAtMillis,
                dirty = false,
                deleted = false,
            )
        }
        return Plan(deleteIds = deleteIds, rows = rows)
    }
}
