//
//  NestedEditorState+Mutations.swift
//  macosApp — NestedEditorState+Mutations.swift — thin metadata and duplicate wrappers
//

import SwiftUI
import Shared

@MainActor
extension NestedEditorState {
    // MARK: - Metadata mutations (thin wrappers over shared use cases)

    func saveNote(id: String, text: String) {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
        helper.saveItemNote(itemId: id, note: t.isEmpty ? nil : t)
    }

    func updateLabel(id: String, label: String?) {
        let t = label?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        helper.saveItemLabel(itemId: id, label: t.isEmpty ? nil : t)
    }

    /// Shared predefined label choices, single-sourced in Kotlin.
    var predefinedLabels: [String] { cachedPredefinedLabels }

    func updateFormatting(id: String, style: NestedTextStyle, textColor: NestedColorToken, background: NestedColorToken) {
        helper.updateFormattingByName(
            itemId: id,
            styleName: style.name,
            textColorName: textColor.name,
            backgroundColorName: background.name
        )
    }

    func updateBorder(id: String, shape: NestedBorderShape, style: NestedBorderStyle, color: NestedColorToken, width: NestedBorderWidth?) {
        helper.updateBorderByName(
            itemId: id,
            shapeName: shape.name,
            styleName: style.name,
            borderColorName: color.name,
            borderWidthName: width?.name
        )
    }

    /// Callout style plus optional title/icon overrides; nil title shows the
    /// style name and nil icon shows the style icon ("" hides the icon).
    func updateCallout(id: String, style: NestedCalloutStyle, title: String?, icon: String?) {
        helper.updateCalloutByName(
            itemId: id,
            calloutName: style.name,
            calloutTitle: title,
            calloutIcon: icon
        )
    }

    func updateCalloutLayout(id: String, layout: NestedCalloutLayout?) {
        helper.updateCalloutLayoutByName(
            itemId: id,
            layoutName: layout?.name
        )
    }

    /// Clears background, border, layout, title and icon overrides so the
    /// selected callout's preset shows through again.
    func resetCalloutToDefaults(id: String) {
        helper.resetCalloutToDefaults(itemId: id)
    }

    func updatePriority(id: String, priority: TaskPriority) {
        helper.updatePriorityByName(itemId: id, priorityName: priority.name)
    }

    /// Guide-dot value: an emoji or a `sym:<key>` symbol tag (see `GuideDot`).
    /// Nil restores the default dot; blank input is normalized to nil by the
    /// shared sanitizer behind the bridge.
    func updateGuideDot(id: String, emoji: String?) {
        helper.updateGuideDot(itemId: id, guideDot: emoji)
    }

    func updateGuideDotColor(id: String, color: NestedColorToken?) {
        helper.updateGuideDotColorByName(itemId: id, guideDotColorName: color?.name)
    }

    func updateGuideStyle(id: String, style: NestedGuideStyle) {
        helper.updateGuideStyleByName(itemId: id, styleName: style.name)
    }

    /// Sets numbering style for direct children.
    func setNumberingStyle(id: String, styleKey: String) {
        helper.setNumberingStyle(itemId: id, styleKey: styleKey)
    }

    /// Sets numbering style for the document's root level.
    func setDocumentNumberingStyle(_ styleKey: String) {
        guard !selectedDocId.isEmpty else { return }
        helper.setDocumentNumberingStyle(documentId: selectedDocId, styleKey: styleKey)
    }

    func setTag(id: String, tagId: String, enabled: Bool) {
        helper.setTagEnabled(itemId: id, tagId: tagId, enabled: enabled)
    }

    /// Replaces the item's full tag list, so a multi-select popover can apply
    /// several toggles without depending on a stale tree snapshot.
    func setTags(id: String, tagIds: [String]) {
        helper.updateTags(itemId: id, tagIds: tagIds)
    }

    func setCheckboxEnabled(id: String, enabled: Bool) {
        helper.toggleCheckboxEnabled(itemId: id, enabled: enabled)
    }

    /// Enables checkboxes on every direct child that does not already have one.
    func enableCheckboxForChildren(id: String) {
        helper.enableCheckboxForChildren(itemId: id)
    }

    func setCheckedExact(id: String, checked: Bool) {
        helper.toggleChecked(itemId: id, checked: checked)
    }

    func updateDates(id: String, start: Int64?, end: Int64?) {
        helper.updateDateRangeDays(
            itemId: id,
            startEpochDays: start.map { Int32($0) } ?? Int32.min,
            endEpochDays: end.map { Int32($0) } ?? Int32.min
        )
    }

    func updateMetricsSettings(id: String, minutes: Int32, policy: String, show: Bool) {
        helper.updateMetricSettingsByName(itemId: id, actualMinutes: minutes, policyName: policy, showTracked: show)
    }

    func updateProgress(id: String, value: Int32?) {
        helper.updateProgressValue(itemId: id, progress: value ?? -1)
    }

    func replaceMetrics(id: String, json: String) {
        helper.replaceMetricsJson(itemId: id, json: json)
    }

    // MARK: - Duplicate

    /// Duplicates [id] as its next sibling, or the whole multi-selection when
    /// [id] is part of it. Descendants are not copied and execution state is reset.
    func duplicateItem(id: String, dateOffsetDays: Int = 0, clearDates: Bool = false) {
        guard !selectedDocId.isEmpty else { return }
        let ids: [String]
        if selectedIds.contains(id) && selectedIds.count > 1 {
            ids = structuralSelectionIds()
        } else {
            ids = [id]
        }
        guard !ids.isEmpty else { return }
        let docId = selectedDocId
        let before = currentSelectionSnapshot
        helper.duplicateItems(
            documentId: docId,
            itemIds: ids,
            dateOffsetDays: Int32(dateOffsetDays),
            clearDates: clearDates
        ) { [weak self] newIds in
            guard let self, !newIds.isEmpty else { return }
            let after = NestedSelectionSnapshot(ids: Set(newIds), active: newIds.first)
            self.recordHistory(
                documentId: docId,
                action: .insert(rootIds: newIds),
                before: before,
                after: after
            )
            self.setSelection(after.ids, active: after.active)
            self.showToast(newIds.count == 1 ? "Duplicated item" : "Duplicated \(newIds.count) items")
        }
    }
}
