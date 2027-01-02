//
//  NestedEditorState+Mutations.swift
//  macosApp — NestedEditorState+Mutations.swift — thin metadata and duplicate wrappers
//

import SwiftUI
import Shared

@MainActor
extension NestedEditorState {
    // MARK: - Metadata mutations (thin wrappers over shared use cases)

    /// Items touched by a formatting/metadata command: the whole selection
    /// when [id] belongs to a multi-selection, otherwise just [id].
    func batchTargetIds(for id: String) -> [String] {
        if selectedIds.contains(id) && selectedIds.count > 1 {
            let ordered = visibleRows.map(\.id).filter { selectedIds.contains($0) }
            return ordered.isEmpty ? Array(selectedIds) : ordered
        }
        return [id]
    }

    func saveNote(id: String, text: String) {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
        helper.saveItemNote(itemId: id, note: t.isEmpty ? nil : t)
    }

    func saveItemText(id: String, text: String) {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !t.isEmpty else { return }
        helper.saveItemText(itemId: id, text: t)
    }

    func updateLabel(id: String, label: String?) {
        let t = label?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let ids = batchTargetIds(for: id)
        helper.saveItemLabelForItems(itemIds: ids, label: t.isEmpty ? nil : t)
    }

    /// Shared predefined label choices, single-sourced in Kotlin.
    var predefinedLabels: [String] { cachedPredefinedLabels }

    func updateFormatting(id: String, style: NestedTextStyle, textSize: NestedTextSize, fontFamily: NestedFontFamily, textColor: NestedColorToken, background: NestedColorToken) {
        let ids = batchTargetIds(for: id)
        helper.updateFormattingFieldsForItems(
            itemIds: ids,
            styleName: style.encode(),
            textSizeName: textSize.name,
            fontFamilyName: fontFamily.name,
            textColorName: textColor.name,
            backgroundColorName: background.name
        )
    }

    func updateFontFamily(id: String, fontFamily: NestedFontFamily) {
        helper.updateFormattingFieldsForItems(
            itemIds: batchTargetIds(for: id),
            styleName: nil,
            textSizeName: nil,
            fontFamilyName: fontFamily.name,
            textColorName: nil,
            backgroundColorName: nil
        )
    }

    /// Row block shape (Outline / Paragraph / Quote / Divider). Quote and
    /// Divider clear callouts and any stale callout overrides in the shared
    /// repository.
    func updateBlock(id: String, block: NestedBlockKind) {
        helper.updateBlockByNameForItems(
            itemIds: batchTargetIds(for: id),
            blockName: block.name
        )
    }

    /// Applies a one-tap BuJo stationery preset atomically to the row (or the
    /// whole multi-selection) through the shared pure helper.
    func applyPreset(id: String, preset: NestedRowPreset) {
        helper.applyPresetForItems(
            itemIds: batchTargetIds(for: id),
            presetName: preset.name
        )
    }

    func toggleTextStyleFlag(id: String, flag: NestedTextStyleFlag) {
        helper.toggleTextStyleFlagForItems(
            itemIds: batchTargetIds(for: id),
            flagName: flag.name
        )
    }

    /// Toggles one style flag on every selected row (or the active row when
    /// multi-selection is empty), preserving each row's other flags.
    func toggleTextStyleFlagForSelection(_ flag: NestedTextStyleFlag) {
        let ids = structuralSelectionIds()
        guard !ids.isEmpty else { return }
        helper.toggleTextStyleFlagForItems(itemIds: ids, flagName: flag.name)
    }

    func clearTextStyle(id: String) {
        helper.updateFormattingFieldsForItems(
            itemIds: batchTargetIds(for: id),
            styleName: "normal",
            textSizeName: nil,
            fontFamilyName: nil,
            textColorName: nil,
            backgroundColorName: nil
        )
    }

    func updateTextSize(id: String, size: NestedTextSize) {
        helper.updateFormattingFieldsForItems(
            itemIds: batchTargetIds(for: id),
            styleName: nil,
            textSizeName: size.name,
            fontFamilyName: nil,
            textColorName: nil,
            backgroundColorName: nil
        )
    }

    /// Steps the selected rows through the text-size scale, using the active
    /// row as the baseline when the selection has mixed sizes.
    func stepTextSizeForSelection(by delta: Int) {
        let ids = structuralSelectionIds()
        guard !ids.isEmpty else { return }
        let activeId = selectedId.flatMap { ids.contains($0) ? $0 : nil } ?? ids[0]
        guard let currentSize = indexById[activeId]?.item.textSize else { return }
        let sizes = NestedTextSize.entries
        guard let index = sizes.firstIndex(where: { $0 == currentSize }) else { return }
        let nextIndex = min(max(index + delta, 0), sizes.count - 1)
        guard nextIndex != index else { return }
        helper.updateFormattingFieldsForItems(
            itemIds: ids,
            styleName: nil,
            textSizeName: sizes[nextIndex].name,
            fontFamilyName: nil,
            textColorName: nil,
            backgroundColorName: nil
        )
    }

    func updateTextColor(id: String, color: NestedColorToken) {
        helper.updateFormattingFieldsForItems(
            itemIds: batchTargetIds(for: id),
            styleName: nil,
            textSizeName: nil,
            fontFamilyName: nil,
            textColorName: color.name,
            backgroundColorName: nil
        )
    }

    func updateBackgroundColor(id: String, color: NestedColorToken) {
        helper.updateFormattingFieldsForItems(
            itemIds: batchTargetIds(for: id),
            styleName: nil,
            textSizeName: nil,
            fontFamilyName: nil,
            textColorName: nil,
            backgroundColorName: color.name
        )
    }

    func updateBorder(id: String, shape: NestedBorderShape, style: NestedBorderStyle, color: NestedColorToken, width: NestedBorderWidth?) {
        let ids = batchTargetIds(for: id)
        helper.updateBorderShapeForItems(itemIds: ids, shapeName: shape.name)
        helper.updateBorderStyleForItems(itemIds: ids, styleName: style.name)
        helper.updateBorderColorForItems(itemIds: ids, borderColorName: color.name)
        helper.updateBorderWidthForItems(itemIds: ids, borderWidthName: width?.name)
    }

    func updateBorderShape(id: String, shape: NestedBorderShape) {
        helper.updateBorderShapeForItems(
            itemIds: batchTargetIds(for: id),
            shapeName: shape.name
        )
    }

    func updateBorderStyle(id: String, style: NestedBorderStyle) {
        helper.updateBorderStyleForItems(
            itemIds: batchTargetIds(for: id),
            styleName: style.name
        )
    }

    func updateBorderColor(id: String, color: NestedColorToken) {
        helper.updateBorderColorForItems(
            itemIds: batchTargetIds(for: id),
            borderColorName: color.name
        )
    }

    func updateBorderWidth(id: String, width: NestedBorderWidth?) {
        helper.updateBorderWidthForItems(
            itemIds: batchTargetIds(for: id),
            borderWidthName: width?.name
        )
    }

    /// Callout style plus optional title/icon overrides; nil title shows the
    /// style name and nil icon shows the style icon ("" hides the icon).
    func updateCallout(id: String, style: NestedCalloutStyle, title: String?, icon: String?) {
        helper.updateCalloutForItems(
            itemIds: batchTargetIds(for: id),
            calloutName: style.name,
            calloutTitle: title,
            calloutIcon: icon
        )
    }

    func updateCalloutStyle(id: String, style: NestedCalloutStyle) {
        helper.updateCalloutStyleForItems(
            itemIds: batchTargetIds(for: id),
            calloutName: style.name
        )
    }

    func updateCalloutTitle(id: String, title: String?, icon: String?) {
        helper.updateCalloutTitleForItems(
            itemIds: batchTargetIds(for: id),
            calloutTitle: title,
            calloutIcon: icon
        )
    }

    func updateCalloutLayout(id: String, layout: NestedCalloutLayout?) {
        helper.updateCalloutLayoutForItems(
            itemIds: batchTargetIds(for: id),
            layoutName: layout?.name
        )
    }

    /// Clears background, border, layout, title and icon overrides so the
    /// selected callout's preset shows through again.
    func resetCalloutToDefaults(id: String) {
        helper.resetCalloutToDefaultsForItems(itemIds: batchTargetIds(for: id))
    }

    func updatePriority(id: String, priority: TaskPriority) {
        helper.updatePriorityByNameForItems(
            itemIds: batchTargetIds(for: id),
            priorityName: priority.name
        )
    }

    /// Guide-dot value: an emoji or a `sym:<key>` symbol tag (see `GuideDot`).
    /// Nil restores the default dot; blank input is normalized to nil by the
    /// shared sanitizer behind the bridge.
    func updateGuideDot(id: String, emoji: String?) {
        helper.updateGuideDotForItems(
            itemIds: batchTargetIds(for: id),
            guideDot: emoji
        )
    }

    func updateGuideDotColor(id: String, color: NestedColorToken?) {
        helper.updateGuideDotColorByNameForItems(
            itemIds: batchTargetIds(for: id),
            guideDotColorName: color?.name
        )
    }

    func updateGuideStyle(id: String, style: NestedGuideStyle) {
        helper.updateGuideStyleByNameForItems(
            itemIds: batchTargetIds(for: id),
            styleName: style.name
        )
    }

    /// Sets numbering style for direct children.
    func setNumberingStyle(id: String, styleKey: String) {
        helper.setNumberingStyleForItems(
            itemIds: batchTargetIds(for: id),
            styleKey: styleKey
        )
    }

    /// Sets numbering style for the document's root level.
    func setDocumentNumberingStyle(_ styleKey: String) {
        guard !selectedDocId.isEmpty else { return }
        helper.setDocumentNumberingStyle(documentId: selectedDocId, styleKey: styleKey)
    }

    func setTag(id: String, tagId: String, enabled: Bool) {
        helper.setTagEnabled(itemId: id, tagId: tagId, enabled: enabled)
    }

    /// Toggles one tag on every selected row, preserving each row's other tags.
    func toggleTag(id: String, tagId: String) {
        let currentlyOn = indexById[id]?.item.tags.contains { $0.id == tagId } ?? false
        let ids = batchTargetIds(for: id)
        if ids.count > 1 {
            helper.setTagEnabledForItems(
                itemIds: ids,
                tagId: tagId,
                enabled: !currentlyOn
            )
        } else {
            helper.setTagEnabled(itemId: id, tagId: tagId, enabled: !currentlyOn)
        }
    }

    /// Replaces the item's full tag list, so a multi-select popover can apply
    /// several toggles without depending on a stale tree snapshot.
    func setTags(id: String, tagIds: [String]) {
        helper.updateTagsForItems(
            itemIds: batchTargetIds(for: id),
            tagIds: tagIds
        )
    }

    func setCheckboxEnabled(id: String, enabled: Bool) {
        helper.toggleCheckboxEnabledForItems(
            itemIds: batchTargetIds(for: id),
            enabled: enabled
        )
    }

    /// Enables checkboxes on every direct child that does not already have one.
    func enableCheckboxForChildren(id: String) {
        helper.enableCheckboxForChildrenForItems(itemIds: batchTargetIds(for: id))
    }

    func setCheckedExact(id: String, checked: Bool) {
        helper.setChecked(itemIds: batchTargetIds(for: id), checked: checked)
    }

    func updateDates(id: String, start: Int64?, end: Int64?) {
        helper.updateDateRangeDaysForItems(
            itemIds: batchTargetIds(for: id),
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
