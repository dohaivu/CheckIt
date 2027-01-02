package com.checkit.data

import com.checkit.domain.nested.NestedBlockKind
import com.checkit.domain.nested.NestedFontFamily
import com.checkit.domain.nested.NestedGuideStyle
import com.checkit.domain.nested.NestedTextSize
import com.checkit.domain.nested.NestedTextStyle
import com.checkit.domain.nested.sanitizeGuideDot

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Firestore document mapping for nested lists:
 * `users/{userId}/nestedDocuments/{documentId}` plus the `nestedItems`
 * subcollection per document.
 *
 * Uses plain `Map<String, Any?>` so it stays platform-agnostic and unit
 * testable; both platforms convert to/from JSON strings at the bridge
 * boundary so the merge logic is implemented exactly once.
 *
 * Tag membership syncs embedded as [FIELD_TAG_IDS]; the join rows stay
 * local-only and are rebuilt from the ids on apply (unknown ids are
 * dropped to satisfy the tags foreign key).
 *
 * `collapsed` is deliberately not synced: it is per-device view state, so
 * it is neither uploaded nor applied from remote rows.
 */
object NestedSyncDocument {
    const val FIELD_ID = "id"
    const val FIELD_TITLE = "title"
    const val FIELD_SORT_ORDER = "sortOrder"
    const val FIELD_NUMBERING_STYLE = "numberingStyle"
    const val FIELD_NUMBER_ROOTS = "numberRoots"
    const val FIELD_CREATED_AT = "createdAtMillis"
    const val FIELD_UPDATED_AT = "updatedAtMillis"
    const val FIELD_DELETED = "deleted"

    const val FIELD_DOCUMENT_ID = "documentId"
    const val FIELD_PARENT_ID = "parentId"
    const val FIELD_POSITION = "position"
    const val FIELD_TEXT = "text"
    const val FIELD_NOTE = "note"
    const val FIELD_LABEL = "label"
    const val FIELD_CHECKBOX_ENABLED = "checkboxEnabled"
    const val FIELD_CHECKED = "checked"
    const val FIELD_COMPLETED_AT = "completedAtMillis"
    const val FIELD_BLOCK = "block"
    const val FIELD_TEXT_STYLE = "textStyle"
    const val FIELD_TEXT_SIZE = "textSize"
    const val FIELD_FONT_FAMILY = "fontFamily"
    const val FIELD_TEXT_COLOR = "textColor"
    const val FIELD_BACKGROUND_COLOR = "backgroundColor"
    const val FIELD_BORDER_SHAPE = "borderShape"
    const val FIELD_BORDER_STYLE = "borderStyle"
    const val FIELD_BORDER_COLOR = "borderColor"
    const val FIELD_BORDER_WIDTH = "borderWidth"
    const val FIELD_CALLOUT = "callout"
    const val FIELD_CALLOUT_TITLE = "calloutTitle"
    const val FIELD_CALLOUT_ICON = "calloutIcon"
    const val FIELD_CALLOUT_LAYOUT = "calloutLayout"
    const val FIELD_GUIDE_DOT = "guideDot"
    const val FIELD_GUIDE_DOT_COLOR = "guideDotColor"
    const val FIELD_GUIDE_STYLE = "guideStyle"
    const val FIELD_NUMBERED_CHILDREN = "numberedChildren"
    const val FIELD_START_DATE = "startDateEpochDays"
    const val FIELD_END_DATE = "endDateEpochDays"
    const val FIELD_PRIORITY = "priority"
    const val FIELD_ACTUAL_MINUTES = "actualMinutes"
    const val FIELD_ROLLUP_POLICY = "metricRollupPolicy"
    const val FIELD_SHOW_TRACKED = "showTrackedMinutes"
    const val FIELD_PROGRESS = "progressPercent"
    const val FIELD_MANUAL_METRICS = "manualMetricsJson"
    const val FIELD_TAG_IDS = "tagIds"

    fun docToMap(
        id: String,
        title: String,
        createdAtMillis: Long,
        updatedAtMillis: Long,
        deleted: Boolean,
        sortOrder: Int = 0,
        numberingStyle: String = "none",
    ): Map<String, Any?> = mapOf(
        FIELD_ID to id,
        FIELD_TITLE to title,
        FIELD_SORT_ORDER to sortOrder,
        FIELD_NUMBERING_STYLE to numberingStyle,
        FIELD_CREATED_AT to createdAtMillis,
        FIELD_UPDATED_AT to updatedAtMillis,
        FIELD_DELETED to deleted,
    )

    fun itemToMap(
        id: String,
        documentId: String,
        parentId: String?,
        position: Int,
        text: String,
        note: String?,
        label: String? = null,
        checkboxEnabled: Boolean,
        checked: Boolean,
        completedAtMillis: Long? = null,
        block: String = "Outline",
        textStyle: String,
        textSize: String = "Normal",
        fontFamily: String = "Default",
        textColor: String,
        backgroundColor: String,
        borderShape: String = "Rounded",
        borderStyle: String = "None",
        borderColor: String = "Default",
        borderWidth: String? = null,
        callout: String = "None",
        calloutTitle: String? = null,
        calloutIcon: String? = null,
        calloutLayout: String? = null,
        guideDotColor: String? = null,
        guideStyle: String = "Solid",
        guideDot: String? = null,
        numberingStyle: String = "none",
        startDateEpochDays: Int?,
        endDateEpochDays: Int?,
        priority: String,
        actualMinutes: Int,
        metricRollupPolicy: String,
        showTrackedMinutes: Boolean,
        progressPercent: Int?,
        manualMetricsJson: String,
        tagIds: List<String>,
        createdAtMillis: Long,
        updatedAtMillis: Long,
        deleted: Boolean,
    ): Map<String, Any?> {
        val suppressesCallout = block == NestedBlockKind.Quote.name ||
            block == NestedBlockKind.Divider.name
        return mapOf(
        FIELD_ID to id,
        FIELD_DOCUMENT_ID to documentId,
        FIELD_PARENT_ID to parentId,
        FIELD_POSITION to position,
        FIELD_TEXT to text,
        FIELD_NOTE to note,
        FIELD_LABEL to label,
        FIELD_CHECKBOX_ENABLED to checkboxEnabled,
        FIELD_CHECKED to checked,
        FIELD_COMPLETED_AT to completedAtMillis,
        FIELD_BLOCK to block,
        FIELD_TEXT_STYLE to NestedTextStyle.parse(textStyle).encode(),
        FIELD_TEXT_SIZE to runCatching { NestedTextSize.valueOf(textSize) }.getOrDefault(NestedTextSize.Normal).name,
        FIELD_FONT_FAMILY to NestedFontFamily.fromName(fontFamily).name,
        FIELD_TEXT_COLOR to textColor,
        FIELD_BACKGROUND_COLOR to backgroundColor,
        FIELD_BORDER_SHAPE to borderShape,
        FIELD_BORDER_STYLE to borderStyle,
        FIELD_BORDER_COLOR to borderColor,
        FIELD_BORDER_WIDTH to borderWidth,
        FIELD_CALLOUT to if (suppressesCallout) "None" else callout,
        FIELD_CALLOUT_TITLE to calloutTitle?.takeUnless { suppressesCallout },
        FIELD_CALLOUT_ICON to calloutIcon?.takeIf { !suppressesCallout && callout != "None" },
        FIELD_CALLOUT_LAYOUT to calloutLayout?.takeIf { !suppressesCallout && callout != "None" },
        FIELD_GUIDE_DOT_COLOR to guideDotColor,
        FIELD_GUIDE_STYLE to guideStyle,
        FIELD_GUIDE_DOT to guideDot,
        FIELD_NUMBERING_STYLE to numberingStyle,
        FIELD_START_DATE to startDateEpochDays,
        FIELD_END_DATE to endDateEpochDays,
        FIELD_PRIORITY to priority,
        FIELD_ACTUAL_MINUTES to actualMinutes,
        FIELD_ROLLUP_POLICY to metricRollupPolicy,
        FIELD_SHOW_TRACKED to showTrackedMinutes,
        FIELD_PROGRESS to progressPercent,
        FIELD_MANUAL_METRICS to manualMetricsJson,
        FIELD_TAG_IDS to tagIds,
        FIELD_CREATED_AT to createdAtMillis,
        FIELD_UPDATED_AT to updatedAtMillis,
        FIELD_DELETED to deleted,
    )
    }

    /** Returns null when the document is missing required fields. */
    fun docFromMap(documentId: String, map: Map<String, Any?>?): RemoteNestedDocument? {
        if (map == null) return null
        val createdAt = (map[FIELD_CREATED_AT] as? Number)?.toLong() ?: return null
        val updatedAt = (map[FIELD_UPDATED_AT] as? Number)?.toLong() ?: return null
        val numberingStyle = map[FIELD_NUMBERING_STYLE] as? String
            ?: if (map[FIELD_NUMBER_ROOTS] == true) "decimal" else "none"
        return RemoteNestedDocument(
            id = (map[FIELD_ID] as? String)?.takeIf { it.isNotBlank() } ?: documentId,
            title = map[FIELD_TITLE] as? String ?: "",
            sortOrder = (map[FIELD_SORT_ORDER] as? Number)?.toInt() ?: 0,
            numberingStyle = numberingStyle,
            createdAtMillis = createdAt,
            updatedAtMillis = updatedAt,
            deleted = map[FIELD_DELETED] as? Boolean ?: false,
        )
    }

    /** Returns null when the document is missing required fields. */
    fun itemFromMap(documentId: String, map: Map<String, Any?>?): RemoteNestedItem? {
        if (map == null) return null
        val createdAt = (map[FIELD_CREATED_AT] as? Number)?.toLong() ?: return null
        val updatedAt = (map[FIELD_UPDATED_AT] as? Number)?.toLong() ?: return null
        val text = map[FIELD_TEXT] as? String ?: return null
        val numberingStyle = map[FIELD_NUMBERING_STYLE] as? String
            ?: if (map[FIELD_NUMBERED_CHILDREN] == true) "decimal" else "none"
        val blockKind = runCatching {
            NestedBlockKind.valueOf(map[FIELD_BLOCK] as? String ?: "Outline")
        }.getOrDefault(NestedBlockKind.Outline)
        val suppressesCallout = blockKind == NestedBlockKind.Quote ||
            blockKind == NestedBlockKind.Divider
        return RemoteNestedItem(
            id = (map[FIELD_ID] as? String)?.takeIf { it.isNotBlank() } ?: return null,
            documentId = (map[FIELD_DOCUMENT_ID] as? String)?.takeIf { it.isNotBlank() } ?: documentId,
            parentId = (map[FIELD_PARENT_ID] as? String)?.takeIf { it.isNotBlank() },
            position = (map[FIELD_POSITION] as? Number)?.toInt() ?: 0,
            text = text,
            note = map[FIELD_NOTE] as? String,
            label = map[FIELD_LABEL] as? String,
            checkboxEnabled = map[FIELD_CHECKBOX_ENABLED] as? Boolean ?: false,
            checked = map[FIELD_CHECKED] as? Boolean ?: false,
            completedAtMillis = (map[FIELD_COMPLETED_AT] as? Number)?.toLong(),
            block = blockKind.name,
            textStyle = NestedTextStyle.parse(map[FIELD_TEXT_STYLE] as? String).encode(),
            textSize = runCatching {
                NestedTextSize.valueOf(map[FIELD_TEXT_SIZE] as? String ?: "Normal")
            }.getOrDefault(NestedTextSize.Normal).name,
            fontFamily = NestedFontFamily.fromName(map[FIELD_FONT_FAMILY] as? String).name,
            textColor = map[FIELD_TEXT_COLOR] as? String ?: "Default",
            backgroundColor = map[FIELD_BACKGROUND_COLOR] as? String ?: "Default",
            borderShape = map[FIELD_BORDER_SHAPE] as? String ?: "Rounded",
            borderStyle = map[FIELD_BORDER_STYLE] as? String ?: "None",
            borderColor = map[FIELD_BORDER_COLOR] as? String ?: "Default",
            borderWidth = map[FIELD_BORDER_WIDTH] as? String,
            callout = if (suppressesCallout) "None" else map[FIELD_CALLOUT] as? String ?: "None",
            calloutTitle = map[FIELD_CALLOUT_TITLE]?.takeUnless { suppressesCallout } as? String,
            calloutIcon = map[FIELD_CALLOUT_ICON]?.takeUnless { suppressesCallout } as? String,
            calloutLayout = map[FIELD_CALLOUT_LAYOUT]?.takeUnless { suppressesCallout } as? String,
            guideDotColor = map[FIELD_GUIDE_DOT_COLOR] as? String,
            guideStyle = runCatching {
                NestedGuideStyle.valueOf(map[FIELD_GUIDE_STYLE] as? String ?: "Solid")
            }.getOrDefault(NestedGuideStyle.Solid).name,
            guideDot = sanitizeGuideDot(map[FIELD_GUIDE_DOT] as? String),
            numberingStyle = numberingStyle,
            startDateEpochDays = (map[FIELD_START_DATE] as? Number)?.toInt(),
            endDateEpochDays = (map[FIELD_END_DATE] as? Number)?.toInt(),
            priority = map[FIELD_PRIORITY] as? String ?: "None",
            actualMinutes = (map[FIELD_ACTUAL_MINUTES] as? Number)?.toInt() ?: 0,
            metricRollupPolicy = map[FIELD_ROLLUP_POLICY] as? String ?: "IncludeChildren",
            showTrackedMinutes = map[FIELD_SHOW_TRACKED] as? Boolean ?: false,
            progressPercent = (map[FIELD_PROGRESS] as? Number)?.toInt(),
            manualMetricsJson = map[FIELD_MANUAL_METRICS] as? String ?: "[]",
            tagIds = (map[FIELD_TAG_IDS] as? List<*>).orEmpty().filterIsInstance<String>(),
            createdAtMillis = createdAt,
            updatedAtMillis = updatedAt,
            deleted = map[FIELD_DELETED] as? Boolean ?: false,
        )
    }

    /**
     * Last-write-wins on `updatedAtMillis`: true when the remote should
     * replace the local row. A missing local row always accepts remote
     * (including tombstones); equal timestamps keep local.
     */
    fun shouldApplyRemote(localUpdatedAt: Long?, remoteUpdatedAt: Long): Boolean =
        localUpdatedAt == null || remoteUpdatedAt > localUpdatedAt

    /** Encodes a push/pull map for the bridge boundary (both platforms). */
    fun toJson(map: Map<String, Any?>): String = buildJsonObject {
        map.forEach { (key, value) ->
            when (value) {
                null -> put(key, JsonNull)
                is String -> put(key, value)
                is Boolean -> put(key, value)
                is Number ->
                    if (value is Double || value is Float) put(key, value.toDouble())
                    else put(key, value.toLong())
                is List<*> -> put(
                    key,
                    JsonArray(value.map {
                        when (it) {
                            null -> JsonNull
                            is String -> JsonPrimitive(it)
                            is Boolean -> JsonPrimitive(it)
                            is Number -> JsonPrimitive(it.toLong())
                            else -> JsonPrimitive(it.toString())
                        }
                    })
                )
                else -> put(key, value.toString())
            }
        }
    }.toString()

    /** Decodes a bridge JSON string back to a map; null on invalid input. */
    fun mapFromJson(json: String): Map<String, Any?>? =
        runCatching { Json.parseToJsonElement(json).jsonObject }
            .getOrNull()
            ?.mapValues { it.value.toSyncValue() }

    /**
     * Canonical form for content comparison: all integral numbers become
     * Long, floating point becomes Double, lists recurse. Lets tie-heal
     * compare a locally built map against a JSON-parsed one without
     * Int-vs-Long false positives. Pure for testing.
     */
    fun canonical(map: Map<String, Any?>): Map<String, Any?> =
        map.mapValues { canonicalValue(it.value) }

    private fun canonicalValue(value: Any?): Any? = when (value) {
        is Number -> if (value is Double || value is Float) value.toDouble() else value.toLong()
        is List<*> -> value.map { canonicalValue(it) }
        else -> value
    }

    /**
     * Orders pulled items so parents apply before children, and reparents
     * orphans (parent neither in this batch nor known locally) to the root
     * so no row is ever lost to a foreign-key violation. Pure for testing.
     *
     * Cycles fall back to input order with parents kept as-is; the per-row
     * insert is still guarded, so a corrupt batch can never abort a sync.
     */
    fun orderForApply(
        items: List<RemoteNestedItem>,
        localIds: Set<String>,
    ): List<RemoteNestedItem> {
        if (items.isEmpty()) return emptyList()
        val batchIds = items.map { it.id }.toSet()
        val reparented = items.map { item ->
            val parent = item.parentId
            if (parent != null && parent !in batchIds && parent !in localIds) {
                item.copy(parentId = null)
            } else {
                item
            }
        }
        val byId = reparented.associateBy { it.id }
        fun depthOf(id: String): Int {
            var depth = 0
            var cursor = byId[id]?.parentId
            val seen = HashSet<String>(4).apply { add(id) }
            while (cursor != null && cursor in byId && seen.add(cursor) && depth < byId.size) {
                depth++
                cursor = byId[cursor]?.parentId
            }
            return depth
        }
        return reparented
            .mapIndexed { index, item -> Triple(index, depthOf(item.id), item) }
            .sortedWith(compareBy({ it.second }, { it.first }))
            .map { it.third }
    }

    private fun JsonElement.toSyncValue(): Any? = when (this) {
        is JsonNull -> null
        is JsonArray -> map { it.toSyncValue() }
        is JsonPrimitive -> when {
            isString -> contentOrNull
            booleanOrNull != null -> booleanOrNull
            longOrNull != null || intOrNull != null -> longOrNull ?: intOrNull?.toLong()
            else -> doubleOrNull
        }
        else -> null
    }
}

/** Sync view of one nested document row (detached from Room/domain). */
data class RemoteNestedDocument(
    val id: String,
    val title: String,
    val sortOrder: Int = 0,
    val numberingStyle: String = "none",
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val deleted: Boolean,
)

/** Sync view of one nested item row, tags embedded (detached from Room/domain). */
data class RemoteNestedItem(
    val id: String,
    val documentId: String,
    val parentId: String?,
    val position: Int,
    val text: String,
    val note: String?,
    val label: String? = null,
    val checkboxEnabled: Boolean,
    val checked: Boolean,
    val completedAtMillis: Long? = null,
    val block: String = "Outline",
    val textStyle: String,
    val textSize: String = "Normal",
    val fontFamily: String = "Default",
    val textColor: String,
    val backgroundColor: String,
    val borderShape: String = "Rounded",
    val borderStyle: String = "None",
    val borderColor: String = "Default",
    val borderWidth: String? = null,
    val callout: String = "None",
    val calloutTitle: String? = null,
    val calloutIcon: String? = null,
    val calloutLayout: String? = null,
    val guideDotColor: String? = null,
    val guideStyle: String = "Solid",
    val guideDot: String? = null,
    val numberingStyle: String = "none",
    val startDateEpochDays: Int?,
    val endDateEpochDays: Int?,
    val priority: String,
    val actualMinutes: Int,
    val metricRollupPolicy: String,
    val showTrackedMinutes: Boolean,
    val progressPercent: Int?,
    val manualMetricsJson: String,
    val tagIds: List<String>,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val deleted: Boolean,
)
