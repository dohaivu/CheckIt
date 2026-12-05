package com.checkit.data

/**
 * Firestore document mapping for tags: `users/{userId}/tags/{tagId}`.
 *
 * Tags are global app data (shared by tasks, notes, daily plan items and
 * nested items), so they live in their own user-scoped collection instead of
 * being embedded in a nested document. Sync is one-way: Android force-pushes
 * the local tag set; macOS force-pulls it into Room read-only.
 *
 * `lastUsedAtMillis` is deliberately not synced: it is device-local usage
 * recency and would otherwise fight last-write-wins on the two devices.
 */
object TagSyncDocument {
    const val FIELD_ID = "id"
    const val FIELD_NAME = "name"
    const val FIELD_COLOR = "color"
    const val FIELD_SORT_ORDER = "sortOrder"
    const val FIELD_CREATED_AT = "createdAtMillis"
    const val FIELD_UPDATED_AT = "updatedAtMillis"
    const val FIELD_DELETED = "deleted"

    fun tagToMap(tag: TagEntity): Map<String, Any?> = mapOf(
        FIELD_ID to tag.id,
        FIELD_NAME to tag.name,
        FIELD_COLOR to tag.color,
        FIELD_SORT_ORDER to tag.sortOrder,
        FIELD_CREATED_AT to tag.createdAtMillis,
        FIELD_UPDATED_AT to tag.updatedAtMillis,
        FIELD_DELETED to tag.deleted,
    )

    /** Returns null when [map] is missing the fields a tag cannot live without. */
    fun tagFromMap(tagId: String, map: Map<String, Any?>?): RemoteTag? {
        if (map == null) return null
        val id = (map[FIELD_ID] as? String)?.takeIf { it.isNotBlank() }
            ?: tagId.takeIf { it.isNotBlank() }
            ?: return null
        val name = (map[FIELD_NAME] as? String)?.takeIf { it.isNotBlank() } ?: return null
        return RemoteTag(
            id = id,
            name = name,
            color = (map[FIELD_COLOR] as? String)?.takeIf { it.isNotBlank() } ?: "#FFFFFF",
            sortOrder = (map[FIELD_SORT_ORDER] as? Number)?.toInt() ?: 0,
            createdAtMillis = (map[FIELD_CREATED_AT] as? Number)?.toLong() ?: 0L,
            updatedAtMillis = (map[FIELD_UPDATED_AT] as? Number)?.toLong() ?: 0L,
            deleted = map[FIELD_DELETED] as? Boolean ?: false,
        )
    }

    /** Encodes a push/pull map for the bridge boundary (both platforms). */
    fun toJson(map: Map<String, Any?>): String = NestedSyncDocument.toJson(map)

    /** Decodes a bridge JSON string back to a map; null on invalid input. */
    fun mapFromJson(json: String): Map<String, Any?>? = NestedSyncDocument.mapFromJson(json)
}

/** Sync view of one tag row (detached from Room). */
data class RemoteTag(
    val id: String,
    val name: String,
    val color: String,
    val sortOrder: Int = 0,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val deleted: Boolean = false,
)
