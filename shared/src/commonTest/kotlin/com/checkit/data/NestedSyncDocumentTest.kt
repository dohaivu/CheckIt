package com.checkit.data

import com.checkit.domain.nested.GuideDot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NestedSyncDocumentTest {

    @Test
    fun docRoundTripPreservesFields() {
        val map = NestedSyncDocument.docToMap(
            id = "doc-1",
            title = "Groceries",
            sortOrder = 3,
            createdAtMillis = 100L,
            updatedAtMillis = 200L,
            deleted = false,
            numberingStyle = "decimal",
        )
        val json = NestedSyncDocument.toJson(map)
        val decoded = NestedSyncDocument.mapFromJson(json)
        val remote = NestedSyncDocument.docFromMap("doc-1", decoded)
        assertEquals(
            RemoteNestedDocument(
                id = "doc-1",
                title = "Groceries",
                sortOrder = 3,
                createdAtMillis = 100L,
                updatedAtMillis = 200L,
                deleted = false,
                numberingStyle = "decimal",
            ),
            remote,
        )
    }

    @Test
    fun docFromMapFallsBackToPathIdAndEmptyTitle() {
        val remote = NestedSyncDocument.docFromMap(
            "doc-9",
            mapOf(
                NestedSyncDocument.FIELD_CREATED_AT to 10L,
                NestedSyncDocument.FIELD_UPDATED_AT to 20L,
            ),
        )
        assertEquals("doc-9", remote?.id)
        assertEquals("", remote?.title)
        assertFalse(remote?.deleted ?: true)
    }

    @Test
    fun docFromMapNullOnMissingClocks() {
        assertNull(NestedSyncDocument.docFromMap("d", null))
        assertNull(
            NestedSyncDocument.docFromMap(
                "d",
                mapOf(NestedSyncDocument.FIELD_UPDATED_AT to 20L),
            )
        )
    }

    @Test
    fun itemRoundTripPreservesFieldsIncludingTags() {
        val map = NestedSyncDocument.itemToMap(
            id = "item-1",
            documentId = "doc-1",
            parentId = "parent-1",
            position = 3,
            text = "Buy milk",
            note = "2%",
            label = "🔥 TOP 3",
            checkboxEnabled = true,
            checked = false,
            completedAtMillis = 150L,
            block = "Paragraph",
            textStyle = "bold+italic",
            textSize = "Large",
            fontFamily = "Serif",
            textColor = "Blue",
            backgroundColor = "Default",
            borderShape = "Cloud",
            borderStyle = "Dashed",
            borderColor = "Pink",
            borderWidth = "Thick",
            callout = "Caution",
            calloutTitle = "Watch out",
            calloutIcon = "lightbulb",
            calloutLayout = "Rail",
            guideDot = GuideDot.fromSymbolKey("star"),
            guideStyle = "Dashed",
            numberingStyle = "decimal",
            startDateEpochDays = 20000,
            endDateEpochDays = 20001,
            priority = "High",
            actualMinutes = 25,
            metricRollupPolicy = "OwnOnly",
            showTrackedMinutes = true,
            progressPercent = 50,
            manualMetricsJson = """[{"name":"m"}]""",
            tagIds = listOf("tag-1", "tag-2"),
            createdAtMillis = 100L,
            updatedAtMillis = 200L,
            deleted = false,
        )
        assertFalse(map.containsKey("collapsed"))
        val json = NestedSyncDocument.toJson(map)
        val remote = NestedSyncDocument.itemFromMap(
            "doc-1",
            NestedSyncDocument.mapFromJson(json),
        )
        assertEquals("item-1", remote?.id)
        assertEquals("doc-1", remote?.documentId)
        assertEquals("parent-1", remote?.parentId)
        assertEquals(3, remote?.position)
        assertEquals("Buy milk", remote?.text)
        assertEquals("2%", remote?.note)
        assertEquals("🔥 TOP 3", remote?.label)
        assertTrue(remote?.checkboxEnabled ?: false)
        assertEquals("Paragraph", remote?.block)
        assertEquals("bold+italic", remote?.textStyle)
        assertEquals("Large", remote?.textSize)
        assertEquals("Serif", remote?.fontFamily)
        assertEquals("Cloud", remote?.borderShape)
        assertEquals("Dashed", remote?.borderStyle)
        assertEquals("Pink", remote?.borderColor)
        assertEquals("Thick", remote?.borderWidth)
        assertEquals("Caution", remote?.callout)
        assertEquals("Watch out", remote?.calloutTitle)
        assertEquals("lightbulb", remote?.calloutIcon)
        assertEquals("Rail", remote?.calloutLayout)
        assertEquals("sym:star", remote?.guideDot)
        assertEquals("Dashed", remote?.guideStyle)
        assertEquals("decimal", remote?.numberingStyle)
        assertEquals("High", remote?.priority)
        assertEquals(25, remote?.actualMinutes)
        assertEquals(150L, remote?.completedAtMillis)
        assertEquals(listOf("tag-1", "tag-2"), remote?.tagIds)
        assertEquals(50, remote?.progressPercent)
        assertFalse(remote?.deleted ?: true)
    }

    @Test
    fun mapNormalizesLegacyTextStyleAndDefaultsTextSize() {
        val map = NestedSyncDocument.itemToMap(
            id = "item-1",
            documentId = "doc-1",
            parentId = null,
            position = 0,
            text = "Legacy",
            note = null,
            checkboxEnabled = false,
            checked = false,
            textStyle = "Heading",
            textColor = "Default",
            backgroundColor = "Default",
            startDateEpochDays = null,
            endDateEpochDays = null,
            priority = "None",
            actualMinutes = 0,
            metricRollupPolicy = "IncludeChildren",
            showTrackedMinutes = false,
            progressPercent = null,
            manualMetricsJson = "[]",
            tagIds = emptyList(),
            createdAtMillis = 100L,
            updatedAtMillis = 200L,
            deleted = false,
        )
        assertEquals("normal", map[NestedSyncDocument.FIELD_TEXT_STYLE])
        assertEquals("Normal", map[NestedSyncDocument.FIELD_TEXT_SIZE])
        assertEquals("Default", map[NestedSyncDocument.FIELD_FONT_FAMILY])
        val decoded = NestedSyncDocument.itemFromMap("doc-1", map)
        assertEquals("normal", decoded?.textStyle)
        assertEquals("Normal", decoded?.textSize)
        assertEquals("Default", decoded?.fontFamily)
    }

    @Test
    fun quoteBlockDropsCalloutInSyncMap() {
        val map = NestedSyncDocument.itemToMap(
            id = "item-1",
            documentId = "doc-1",
            parentId = null,
            position = 0,
            text = "Quote",
            note = null,
            checkboxEnabled = false,
            checked = false,
            block = "Quote",
            textStyle = "Body",
            textColor = "Default",
            backgroundColor = "Default",
            callout = "Caution",
            calloutTitle = "Old",
            calloutIcon = "warning",
            calloutLayout = "Tab",
            startDateEpochDays = null,
            endDateEpochDays = null,
            priority = "None",
            actualMinutes = 0,
            metricRollupPolicy = "IncludeChildren",
            showTrackedMinutes = false,
            progressPercent = null,
            manualMetricsJson = "[]",
            tagIds = emptyList(),
            createdAtMillis = 100L,
            updatedAtMillis = 200L,
            deleted = false,
        )
        assertEquals("None", map[NestedSyncDocument.FIELD_CALLOUT])
        assertNull(map[NestedSyncDocument.FIELD_CALLOUT_TITLE])
        assertNull(map[NestedSyncDocument.FIELD_CALLOUT_ICON])
        assertNull(map[NestedSyncDocument.FIELD_CALLOUT_LAYOUT])
        val decoded = NestedSyncDocument.itemFromMap("doc-1", map)
        assertEquals("Quote", decoded?.block)
        assertEquals("None", decoded?.callout)
        assertNull(decoded?.calloutTitle)
    }

    @Test
    fun itemMapDropsCalloutLayoutWithoutACallout() {
        val map = NestedSyncDocument.itemToMap(
            id = "item-1",
            documentId = "doc-1",
            parentId = null,
            position = 0,
            text = "x",
            note = null,
            checkboxEnabled = false,
            checked = false,
            textStyle = "Body",
            textColor = "Default",
            backgroundColor = "Default",
            callout = "None",
            calloutIcon = "star",
            calloutLayout = "Text",
            startDateEpochDays = null,
            endDateEpochDays = null,
            priority = "None",
            actualMinutes = 0,
            metricRollupPolicy = "IncludeChildren",
            showTrackedMinutes = false,
            progressPercent = null,
            manualMetricsJson = "[]",
            tagIds = emptyList(),
            createdAtMillis = 100L,
            updatedAtMillis = 200L,
            deleted = false,
        )
        assertNull(map[NestedSyncDocument.FIELD_CALLOUT_ICON])
        assertNull(map[NestedSyncDocument.FIELD_CALLOUT_LAYOUT])
    }

    @Test
    fun itemFromMapNullOnMissingRequiredFields() {
        val base = NestedSyncDocument.itemToMap(
            id = "item-1",
            documentId = "doc-1",
            parentId = null,
            position = 0,
            text = "x",
            note = null,
            checkboxEnabled = false,
            checked = false,
            textStyle = "Body",
            textColor = "Default",
            backgroundColor = "Default",
            startDateEpochDays = null,
            endDateEpochDays = null,
            priority = "None",
            actualMinutes = 0,
            metricRollupPolicy = "IncludeChildren",
            showTrackedMinutes = false,
            progressPercent = null,
            manualMetricsJson = "[]",
            tagIds = emptyList(),
            createdAtMillis = 100L,
            updatedAtMillis = 200L,
            deleted = false,
        )
        assertNull(NestedSyncDocument.itemFromMap("doc-1", null))
        assertNull(
            NestedSyncDocument.itemFromMap(
                "doc-1",
                base - NestedSyncDocument.FIELD_TEXT,
            )
        )
        assertNull(
            NestedSyncDocument.itemFromMap(
                "doc-1",
                (base - NestedSyncDocument.FIELD_ID) + (NestedSyncDocument.FIELD_ID to ""),
            )
        )
    }

    @Test
    fun itemFromMapDefaultsGuideDotWhenMissing() {
        val base = NestedSyncDocument.itemToMap(
            id = "item-1",
            documentId = "doc-1",
            parentId = null,
            position = 0,
            text = "x",
            note = null,
            checkboxEnabled = false,
            checked = false,
            textStyle = "Body",
            textColor = "Default",
            backgroundColor = "Default",
            startDateEpochDays = null,
            endDateEpochDays = null,
            priority = "None",
            actualMinutes = 0,
            metricRollupPolicy = "IncludeChildren",
            showTrackedMinutes = false,
            progressPercent = null,
            manualMetricsJson = "[]",
            tagIds = emptyList(),
            createdAtMillis = 100L,
            updatedAtMillis = 200L,
            deleted = false,
        )

        val legacy = NestedSyncDocument.itemFromMap(
            "doc-1",
            base - NestedSyncDocument.FIELD_GUIDE_DOT,
        )

        assertNull(legacy?.guideDot)
    }

    @Test
    fun itemFromMapDefaultsGuideStyleToSolidWhenMissingOrUnknown() {
        val base = NestedSyncDocument.itemToMap(
            id = "item-1",
            documentId = "doc-1",
            parentId = null,
            position = 0,
            text = "x",
            note = null,
            checkboxEnabled = false,
            checked = false,
            textStyle = "Body",
            textColor = "Default",
            backgroundColor = "Default",
            startDateEpochDays = null,
            endDateEpochDays = null,
            priority = "None",
            actualMinutes = 0,
            metricRollupPolicy = "IncludeChildren",
            showTrackedMinutes = false,
            progressPercent = null,
            manualMetricsJson = "[]",
            tagIds = emptyList(),
            createdAtMillis = 100L,
            updatedAtMillis = 200L,
            deleted = false,
        )

        val missing = NestedSyncDocument.itemFromMap(
            "doc-1",
            base - NestedSyncDocument.FIELD_GUIDE_STYLE,
        )
        val unknown = NestedSyncDocument.itemFromMap(
            "doc-1",
            base + (NestedSyncDocument.FIELD_GUIDE_STYLE to "Wavy"),
        )

        assertEquals("Solid", missing?.guideStyle)
        assertEquals("Solid", unknown?.guideStyle)
    }

    @Test
    fun itemFromMapDefaultsBorderWidthToNullWhenMissing() {
        val base = NestedSyncDocument.itemToMap(
            id = "item-1",
            documentId = "doc-1",
            parentId = null,
            position = 0,
            text = "x",
            note = null,
            checkboxEnabled = false,
            checked = false,
            textStyle = "Body",
            textColor = "Default",
            backgroundColor = "Default",
            startDateEpochDays = null,
            endDateEpochDays = null,
            priority = "None",
            actualMinutes = 0,
            metricRollupPolicy = "IncludeChildren",
            showTrackedMinutes = false,
            progressPercent = null,
            manualMetricsJson = "[]",
            tagIds = emptyList(),
            createdAtMillis = 100L,
            updatedAtMillis = 200L,
            deleted = false,
        )

        val legacy = NestedSyncDocument.itemFromMap(
            "doc-1",
            base - NestedSyncDocument.FIELD_BORDER_WIDTH,
        )

        assertNull(legacy?.borderWidth)
    }

    @Test
    fun tombstoneFlagRoundTrips() {
        val map = NestedSyncDocument.docToMap(
            id = "doc-1",
            title = "Gone",
            createdAtMillis = 100L,
            updatedAtMillis = 300L,
            deleted = true,
        )
        val remote = NestedSyncDocument.docFromMap(
            "doc-1",
            NestedSyncDocument.mapFromJson(NestedSyncDocument.toJson(map)),
        )
        assertTrue(remote?.deleted ?: false)
    }

    @Test
    fun shouldApplyRemoteIsLastWriteWins() {
        assertTrue(NestedSyncDocument.shouldApplyRemote(null, 200L))
        assertTrue(NestedSyncDocument.shouldApplyRemote(100L, 200L))
        // Equal timestamps keep local (idempotent re-pulls).
        assertFalse(NestedSyncDocument.shouldApplyRemote(200L, 200L))
        assertFalse(NestedSyncDocument.shouldApplyRemote(300L, 200L))
    }

    @Test
    fun mapFromJsonNullOnInvalidInput() {
        assertNull(NestedSyncDocument.mapFromJson("not json"))
    }

    @Test
    fun canonicalUnifiesIntegralNumbers() {
        val left = mapOf("position" to 3, "updatedAtMillis" to 200L, "tagIds" to listOf(1, 2L))
        val right = mapOf("position" to 3L, "updatedAtMillis" to 200, "tagIds" to listOf(1L, 2))
        assertEquals(
            NestedSyncDocument.canonical(left),
            NestedSyncDocument.canonical(right),
        )
    }

    @Test
    fun canonicalPreservesTypesAndNulls() {
        val map = mapOf(
            "text" to "x",
            "note" to null,
            "checked" to true,
            "score" to 1.5,
            "tagIds" to listOf("a", null),
        )
        assertEquals(map, NestedSyncDocument.canonical(map))
    }

    private fun remoteItem(
        id: String,
        parentId: String? = null,
    ) = RemoteNestedItem(
        id = id,
        documentId = "doc-1",
        parentId = parentId,
        position = 0,
        text = id,
        note = null,
        checkboxEnabled = false,
        checked = false,
        textStyle = "normal",
        textColor = "Default",
        backgroundColor = "Default",
        startDateEpochDays = null,
        endDateEpochDays = null,
        priority = "None",
        actualMinutes = 0,
        metricRollupPolicy = "IncludeChildren",
        showTrackedMinutes = false,
        progressPercent = null,
        manualMetricsJson = "[]",
        tagIds = emptyList(),
        createdAtMillis = 100L,
        updatedAtMillis = 200L,
        deleted = false,
    )

    @Test
    fun orderForApplyPutsParentsBeforeChildren() {
        val ordered = NestedSyncDocument.orderForApply(
            listOf(
                remoteItem("child", parentId = "parent"),
                remoteItem("grandchild", parentId = "child"),
                remoteItem("parent"),
            ),
            localIds = emptySet(),
        ).map { it.id }
        assertEquals(listOf("parent", "child", "grandchild"), ordered)
    }

    @Test
    fun orderForApplyKeepsParentKnownLocally() {
        val ordered = NestedSyncDocument.orderForApply(
            listOf(remoteItem("child", parentId = "parent")),
            localIds = setOf("parent"),
        )
        assertEquals("parent", ordered.single().parentId)
    }

    @Test
    fun orderForApplyReparentsUnknownOrphansToRoot() {
        val ordered = NestedSyncDocument.orderForApply(
            listOf(remoteItem("orphan", parentId = "gone")),
            localIds = emptySet(),
        )
        assertEquals(listOf("orphan"), ordered.map { it.id })
        assertNull(ordered.single().parentId)
    }

    @Test
    fun orderForApplyTerminatesOnCycles() {
        val ordered = NestedSyncDocument.orderForApply(
            listOf(
                remoteItem("a", parentId = "b"),
                remoteItem("b", parentId = "a"),
            ),
            localIds = emptySet(),
        ).map { it.id }
        assertEquals(setOf("a", "b"), ordered.toSet())
    }
}
