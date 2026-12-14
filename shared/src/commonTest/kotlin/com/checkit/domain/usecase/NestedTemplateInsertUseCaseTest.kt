package com.checkit.domain.usecase

import com.checkit.data.CheckItRepository
import com.checkit.domain.TagItem
import com.checkit.domain.nested.NestedItemNode
import com.checkit.domain.nested.NestedListItem
import com.checkit.domain.nested.NestedSubtreeClip
import com.checkit.ui.tasks.FakeCheckItRepository
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import com.checkit.domain.usecase.toExportData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class NestedTemplateInsertUseCaseTest {

    private fun item(
        id: String,
        parentId: String? = null,
        position: Int = 0,
        startDate: LocalDate? = null,
        endDate: LocalDate? = null,
        checked: Boolean = false,
        completedAtMillis: Long? = null,
        actualMinutes: Int = 0,
        progressPercent: Int? = null,
        tags: List<TagItem> = emptyList()
    ) = NestedListItem(
        id = id,
        documentId = "doc-1",
        parentId = parentId,
        position = position,
        text = "item $id",
        checkboxEnabled = true,
        checked = checked,
        completedAtMillis = completedAtMillis,
        startDate = startDate,
        endDate = endDate,
        tags = tags,
        actualMinutes = actualMinutes,
        progressPercent = progressPercent,
        createdAtMillis = 10L,
        updatedAtMillis = 20L
    )

    private class RecordingRepo : CheckItRepository by FakeCheckItRepository() {
        var inserted: List<NestedListItem> = emptyList()

        override suspend fun addNestedSubtree(documentId: String, items: List<NestedListItem>) {
            inserted = items
        }
    }

    @Test
    fun snapshotRoundTripsTextChildrenAndTags() {
        val work = TagItem("tag-1", "Work", "#fff")
        val root = NestedItemNode(
            item = item("a", tags = listOf(work)),
            children = listOf(NestedItemNode(item = item("b", parentId = "a")))
        )
        val json = NestedSubtreeSnapshot(root = root.toExportData()).toJson()

        val decoded = NestedSubtreeSnapshot.fromJson(json)
        val rebuilt = decoded.root.toNestedItemNode(
            tagsByName = mapOf("work" to work)
        )

        assertEquals("a", rebuilt.item.id)
        assertEquals(1, rebuilt.children.size)
        assertEquals("b", rebuilt.children.single().item.id)
        assertEquals(listOf(work), rebuilt.item.tags)
    }

    @Test
    fun insertShiftsEarliestDateResetsExecutionAndRemapsIds() = runTest {
        val repo = RecordingRepo()
        val work = TagItem("tag-1", "Work", "#fff")
        val root = NestedItemNode(
            item = item(
                id = "a",
                startDate = LocalDate(2026, 1, 1),
                endDate = LocalDate(2026, 1, 2),
                checked = true,
                completedAtMillis = 999L,
                actualMinutes = 45,
                progressPercent = 80,
                tags = listOf(work)
            ),
            children = listOf(
                NestedItemNode(
                    item = item(
                        id = "b",
                        parentId = "a",
                        startDate = LocalDate(2026, 1, 3),
                        endDate = LocalDate(2026, 1, 4),
                        checked = true,
                        completedAtMillis = 888L,
                        actualMinutes = 20,
                        progressPercent = 50,
                        tags = listOf(work)
                    )
                )
            )
        )
        val target = LocalDate(2026, 2, 10).toEpochDays().toInt()

        val inserted = InsertNestedSubtreeUseCase(repo)(
            clip = NestedSubtreeClip(listOf(root), "doc-1"),
            documentId = "doc-1",
            parentId = null,
            currentItems = emptyList(),
            targetDateEpochDay = target
        )

        assertEquals(2, inserted.size)
        assertEquals(2, repo.inserted.size)
        val newRoot = inserted[0]
        val newChild = inserted[1]
        assertNotEquals("a", newRoot.id)
        assertNotEquals("b", newChild.id)
        assertEquals(newRoot.id, newChild.parentId)
        assertEquals(0, newRoot.position)
        assertEquals(0, newChild.position)

        assertEquals(LocalDate(2026, 2, 10), newRoot.startDate)
        assertEquals(LocalDate(2026, 2, 11), newRoot.endDate)
        assertEquals(LocalDate(2026, 2, 12), newChild.startDate)
        assertEquals(LocalDate(2026, 2, 13), newChild.endDate)

        assertFalse(newRoot.checked)
        assertFalse(newChild.checked)
        assertNull(newRoot.completedAtMillis)
        assertNull(newChild.completedAtMillis)
        assertEquals(0, newRoot.actualMinutes)
        assertEquals(0, newChild.actualMinutes)
        assertNull(newRoot.progressPercent)
        assertNull(newChild.progressPercent)
        assertEquals(listOf(work), newRoot.tags)
    }

    @Test
    fun insertWithoutDatesDoesNotShiftAnyDate() = runTest {
        val repo = RecordingRepo()
        val root = NestedItemNode(item = item("a"))

        val inserted = InsertNestedSubtreeUseCase(repo)(
            clip = NestedSubtreeClip(listOf(root), "doc-1"),
            documentId = "doc-1",
            parentId = null,
            currentItems = emptyList(),
            targetDateEpochDay = LocalDate(2026, 2, 10).toEpochDays().toInt()
        )

        assertEquals(1, inserted.size)
        assertNull(inserted.single().startDate)
        assertNull(inserted.single().endDate)
    }
}
