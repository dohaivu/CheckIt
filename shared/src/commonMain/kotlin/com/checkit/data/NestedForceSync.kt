package com.checkit.data

import com.checkit.domain.nested.sanitizeGuideDot

/**
 * Pure decision logic for the manual "force push" / "force pull" actions,
 * kept out of the Firestore orchestration so both platforms share it and it
 * stays unit testable.
 *
 * Force operations deliberately bypass last-write-wins. Force push makes the
 * local rows authoritative (clock bumped to `now` so other devices accept
 * them), while force pull takes the remote rows verbatim with `dirty = false`
 * so they are not re-uploaded.
 */
object NestedForceSync {

    /** Local document as it is staged for a force push, clock bumped to [nowMillis]. */
    fun documentMap(document: NestedDocumentEntity, nowMillis: Long): Map<String, Any?> =
        NestedSyncDocument.docToMap(
            id = document.id,
            title = document.title,
            sortOrder = document.sortOrder,
            createdAtMillis = document.createdAtMillis,
            updatedAtMillis = nowMillis,
            deleted = document.deleted,
            numberingStyle = document.numberingStyle,
        )

    /** Local item as it is staged for a force push, clock bumped to [nowMillis]. */
    fun itemMap(
        item: NestedListItemEntity,
        tagIds: List<String>,
        nowMillis: Long,
    ): Map<String, Any?> =
        NestedSyncDocument.itemToMap(
            id = item.id,
            documentId = item.documentId,
            parentId = item.parentId,
            position = item.position,
            text = item.text,
            note = item.note,
            label = item.label,
            checkboxEnabled = item.checkboxEnabled,
            checked = item.checked,
            completedAtMillis = item.completedAtMillis,
            block = item.block,
            textStyle = item.textStyle,
            textSize = item.textSize,
            fontFamily = item.fontFamily,
            textColor = item.textColor,
            backgroundColor = item.backgroundColor,
            borderShape = item.borderShape,
            borderStyle = item.borderStyle,
            borderColor = item.borderColor,
            borderWidth = item.borderWidth,
            callout = item.callout,
            calloutTitle = item.calloutTitle,
            calloutIcon = item.calloutIcon,
            calloutLayout = item.calloutLayout,
            guideDotColor = item.guideDotColor,
            guideStyle = item.guideStyle,
            guideDot = item.guideDot,
            numberingStyle = item.numberingStyle,
            startDateEpochDays = item.startDateEpochDays,
            endDateEpochDays = item.endDateEpochDays,
            priority = item.priority,
            actualMinutes = item.actualMinutes,
            metricRollupPolicy = item.metricRollupPolicy,
            showTrackedMinutes = item.showTrackedMinutes,
            progressPercent = item.progressPercent,
            manualMetricsJson = item.manualMetricsJson,
            tagIds = tagIds,
            createdAtMillis = item.createdAtMillis,
            updatedAtMillis = nowMillis,
            deleted = item.deleted,
        )

    /**
     * Remote item ids missing locally. A force push mirrors the device, so
     * these are deleted from Firestore (including remote tombstones).
     */
    fun remoteExtrasToDelete(localIds: List<String>, remoteIds: List<String>): List<String> {
        if (remoteIds.isEmpty()) return emptyList()
        val local = localIds.toSet()
        return remoteIds.filter { it !in local }
    }

    /**
     * Remote document row for a force pull, keeping its clocks verbatim and
     * marking it clean. Returns null for a missing/invalid or tombstoned row.
     */
    fun pullDocument(
        map: Map<String, Any?>,
        documentId: String,
    ): NestedDocumentEntity? {
        val remote = NestedSyncDocument.docFromMap(documentId, map) ?: return null
        if (remote.deleted) return null
        return NestedDocumentEntity(
            id = remote.id,
            title = remote.title,
            sortOrder = remote.sortOrder,
            createdAtMillis = remote.createdAtMillis,
            updatedAtMillis = remote.updatedAtMillis,
            numberingStyle = remote.numberingStyle,
            dirty = false,
            deleted = false,
        )
    }

    /**
     * Remote item rows for a force pull: parents ordered before children,
     * orphans reparented to the root, unknown tag ids dropped (tags foreign
     * key), remote clocks kept and rows clean. Deleted remote rows are
     * skipped so the local copy holds only live cloud content.
     *
     * [localCollapsedById] preserves each device's expand/collapse state,
     * which is local view state and intentionally not synced.
     */
    fun pullItems(
        items: List<RemoteNestedItem>,
        documentId: String,
        knownTagIds: Set<String>,
        localCollapsedById: Map<String, Boolean> = emptyMap(),
    ): List<PulledNestedItem> {
        val live = items.filter { !it.deleted }.map { it.copy(documentId = documentId) }
        if (live.isEmpty()) return emptyList()
        return NestedSyncDocument.orderForApply(live, localIds = emptySet()).map { remote ->
            PulledNestedItem(
                item = NestedListItemEntity(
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
                    collapsed = localCollapsedById[remote.id] ?: false,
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
                    manualMetricsJson = remote.manualMetricsJson,
                    createdAtMillis = remote.createdAtMillis,
                    updatedAtMillis = remote.updatedAtMillis,
                    dirty = false,
                    deleted = false,
                ),
                tagIds = remote.tagIds.filter { it in knownTagIds }.distinct(),
            )
        }
    }
}

/** One remote row (plus its resolved tag links) ready for a force pull insert. */
data class PulledNestedItem(
    val item: NestedListItemEntity,
    val tagIds: List<String>,
)
