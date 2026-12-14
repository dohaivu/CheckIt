package com.checkit.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TagSyncDocumentTest {

    private fun tagEntity(
        id: String = "tag-1",
        name: String = "Work",
        color: String = "#7C3AED",
        sortOrder: Int = 2,
        createdAt: Long = 1_000L,
        updatedAt: Long = 2_000L,
        dirty: Boolean = false,
        deleted: Boolean = false,
    ) = TagEntity(
        id = id,
        name = name,
        color = color,
        sortOrder = sortOrder,
        createdAtMillis = createdAt,
        updatedAtMillis = updatedAt,
        dirty = dirty,
        deleted = deleted,
    )

    @Test
    fun tagRoundTripPreservesFields() {
        val map = TagSyncDocument.tagToMap(tagEntity())
        val json = TagSyncDocument.toJson(map)
        val remote = TagSyncDocument.tagFromMap(
            tagId = "tag-1",
            map = TagSyncDocument.mapFromJson(json),
        )
        assertEquals(
            RemoteTag(
                id = "tag-1",
                name = "Work",
                color = "#7C3AED",
                sortOrder = 2,
                createdAtMillis = 1_000L,
                updatedAtMillis = 2_000L,
                deleted = false,
            ),
            remote,
        )
    }

    @Test
    fun tagMapFallsBackToDocumentIdAndDefaults() {
        val remote = TagSyncDocument.tagFromMap(
            tagId = "from-doc",
            map = mapOf(TagSyncDocument.FIELD_NAME to "Home"),
        )
        assertEquals("from-doc", remote?.id)
        assertEquals("Home", remote?.name)
        assertEquals("#FFFFFF", remote?.color)
        assertEquals(0, remote?.sortOrder)
        assertEquals(0L, remote?.createdAtMillis)
        assertEquals(0L, remote?.updatedAtMillis)
        assertEquals(false, remote?.deleted)
    }

    @Test
    fun tagMapRejectsMissingOrBlankRequiredFields() {
        assertNull(TagSyncDocument.tagFromMap("tag-1", null))
        assertNull(
            TagSyncDocument.tagFromMap(
                tagId = "",
                map = mapOf(TagSyncDocument.FIELD_NAME to "Work"),
            )
        )
        assertNull(
            TagSyncDocument.tagFromMap(
                tagId = "tag-1",
                map = mapOf(TagSyncDocument.FIELD_ID to "tag-1"),
            )
        )
        assertNull(
            TagSyncDocument.tagFromMap(
                tagId = "tag-1",
                map = mapOf(TagSyncDocument.FIELD_NAME to "   "),
            )
        )
    }

    @Test
    fun tagMapReadsTombstoneFlag() {
        val remote = TagSyncDocument.tagFromMap(
            tagId = "tag-1",
            map = mapOf(
                TagSyncDocument.FIELD_NAME to "Work",
                TagSyncDocument.FIELD_UPDATED_AT to 5_000L,
                TagSyncDocument.FIELD_DELETED to true,
            ),
        )
        assertEquals(true, remote?.deleted)
        assertEquals(5_000L, remote?.updatedAtMillis)
    }
}
