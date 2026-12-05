package com.checkit.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TagSyncMergeTest {

    private fun localTag(
        id: String,
        name: String = id,
        color: String = "#111111",
        sortOrder: Int = 0,
        lastUsedAtMillis: Long = 0L,
        createdAtMillis: Long = 100L,
        updatedAtMillis: Long = 200L,
        dirty: Boolean = true,
        deleted: Boolean = false,
    ) = TagEntity(
        id = id,
        name = name,
        color = color,
        sortOrder = sortOrder,
        lastUsedAtMillis = lastUsedAtMillis,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis,
        dirty = dirty,
        deleted = deleted,
    )

    private fun remoteTag(
        id: String,
        name: String = id,
        color: String = "#7C3AED",
        sortOrder: Int = 0,
        createdAtMillis: Long = 1_000L,
        updatedAtMillis: Long = 2_000L,
        deleted: Boolean = false,
    ) = RemoteTag(
        id = id,
        name = name,
        color = color,
        sortOrder = sortOrder,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis,
        deleted = deleted,
    )

    @Test
    fun remoteWinsAndLocalExtrasAreDeleted() {
        val plan = TagSyncMerge.plan(
            local = listOf(localTag("keep"), localTag("stale")),
            remote = listOf(remoteTag("keep", name = "Work", color = "#22C55E", sortOrder = 3)),
        )
        assertEquals(listOf("stale"), plan.deleteIds)
        assertEquals(1, plan.rows.size)
        val row = plan.rows.single()
        assertEquals("keep", row.id)
        assertEquals("Work", row.name)
        assertEquals("#22C55E", row.color)
        assertEquals(3, row.sortOrder)
        assertFalse(row.dirty)
        assertFalse(row.deleted)
    }

    @Test
    fun localUsageAndCreatedAtArePreserved() {
        val plan = TagSyncMerge.plan(
            local = listOf(
                localTag(
                    id = "tag-1",
                    lastUsedAtMillis = 9_000L,
                    createdAtMillis = 500L,
                )
            ),
            remote = listOf(remoteTag("tag-1", createdAtMillis = 1_000L)),
        )
        val row = plan.rows.single()
        assertEquals(9_000L, row.lastUsedAtMillis)
        assertEquals(500L, row.createdAtMillis)
    }

    @Test
    fun remoteCreatedAtWinsForNewRows() {
        val plan = TagSyncMerge.plan(
            local = emptyList(),
            remote = listOf(remoteTag("tag-1", createdAtMillis = 1_000L)),
        )
        assertEquals(1_000L, plan.rows.single().createdAtMillis)
        assertEquals(0L, plan.rows.single().lastUsedAtMillis)
    }

    @Test
    fun emptyRemoteDeletesAllLocalTags() {
        val plan = TagSyncMerge.plan(
            local = listOf(localTag("a"), localTag("b")),
            remote = emptyList(),
        )
        assertEquals(listOf("a", "b"), plan.deleteIds)
        assertTrue(plan.rows.isEmpty())
    }

    @Test
    fun tombstonesAndMalformedRowsAreSkipped() {
        val plan = TagSyncMerge.plan(
            local = listOf(localTag("live"), localTag("dead")),
            remote = listOf(
                remoteTag("live"),
                remoteTag("remote-dead", deleted = true),
                remoteTag("blank", name = "   "),
                remoteTag(""),
            ),
        )
        assertEquals(listOf("dead"), plan.deleteIds)
        assertEquals(listOf("live"), plan.rows.map { it.id })
    }

    @Test
    fun duplicateIdsAndNamesKeepFirstRemoteRow() {
        val plan = TagSyncMerge.plan(
            local = emptyList(),
            remote = listOf(
                remoteTag("first", name = "Same", color = "#111111"),
                remoteTag("first", name = "Other", color = "#222222"),
                remoteTag("second", name = "Same", color = "#333333"),
                remoteTag("third", name = "Unique", color = "#444444"),
            ),
        )
        assertEquals(listOf("first", "third"), plan.rows.map { it.id })
        assertEquals("#111111", plan.rows.first().color)
    }

    @Test
    fun deletedLocalTagIsResurrectedWhenRemoteIsLive() {
        val plan = TagSyncMerge.plan(
            local = listOf(localTag("tag-1", deleted = true, lastUsedAtMillis = 4_000L)),
            remote = listOf(remoteTag("tag-1", name = "Restored")),
        )
        assertTrue(plan.deleteIds.isEmpty())
        val row = plan.rows.single()
        assertEquals("Restored", row.name)
        assertFalse(row.deleted)
        assertEquals(4_000L, row.lastUsedAtMillis)
    }
}
