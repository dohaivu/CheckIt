//
//  NestedEditorState+Clipboard.swift
//  macosApp — NestedEditorState+Clipboard.swift — subtree/line paste and style clipboard
//

import SwiftUI
import AppKit
import Shared

@MainActor
extension NestedEditorState {
    // MARK: - Subtree clipboard

    /// Copies [id]'s subtree (all descendants, formatting, tags, metrics) into
    /// the shared in-memory clipboard. Kept separate from the Markdown copy
    /// commands, which write plain text to the system pasteboard.
    private func clipboardTargetIds(for id: String) -> [String] {
        if selectedIds.contains(id) && selectedIds.count > 1 {
            return structuralSelectionIds()
        }
        return [id]
    }

    func copySubtree(id: String) {
        guard !selectedDocId.isEmpty else { return }
        let ids = clipboardTargetIds(for: id)
        guard !ids.isEmpty else { return }
        helper.captureSubtrees(documentId: selectedDocId, itemIds: ids) { [weak self] count in
            guard let self else { return }
            let copied = Int(truncating: count)
            guard copied > 0 else { return }
            self.hasSubtreeClipboard = true
            self.showToast(copied == 1 ? "Copied item" : "Copied \(copied) items")
        }
    }

    /// Cuts [id]'s subtree — or the selection when [id] is part of it — into
    /// the shared clipboard. The source rows are deleted once the snapshot
    /// succeeds, so a later paste in any document completes the move.
    func cutSubtree(id: String) {
        guard !selectedDocId.isEmpty else { return }
        let ids = clipboardTargetIds(for: id)
        guard !ids.isEmpty else { return }
        // Commit an open edit inside the cut subtree first so its text is not
        // silently discarded with the rows.
        if let editing = editingId,
           ids.contains(where: { isDescendant(itemId: editing, of: $0) }) {
            commitEditing()
        }
        let clearsDraft = (draft?.anchorId).map { anchor in
            ids.contains { isDescendant(itemId: anchor, of: $0) }
        } ?? false
        // Zoom is a root-to-focus chain: if a cut root is in it, focus moves
        // back to that root's parent.
        let zoomCutIndex = zoomPath.firstIndex { ids.contains($0) }
        let docId = selectedDocId
        let before = currentSelectionSnapshot
        helper.cutSubtrees(documentId: docId, itemIds: ids) { [weak self] count in
            guard let self else { return }
            let cut = Int(truncating: count)
            guard cut > 0 else { return }
            self.hasSubtreeClipboard = self.helper.canPasteSubtree()
            let remaining = self.selectedIds.filter { selectedId in
                !ids.contains { self.isDescendant(itemId: selectedId, of: $0) }
            }
            let active = self.selectedId.flatMap { id -> String? in
                ids.contains { self.isDescendant(itemId: id, of: $0) } ? nil : id
            }
            let after = NestedSelectionSnapshot(ids: Set(remaining), active: active ?? remaining.first)
            self.recordHistory(
                documentId: docId,
                action: .delete(rootIds: ids),
                before: before,
                after: after
            )
            self.setSelection(after.ids, active: after.active)
            if clearsDraft { self.draft = nil }
            if let index = zoomCutIndex {
                self.zoomPath = Array(self.zoomPath.prefix(index))
            }
            self.showToast(cut == 1 ? "Cut item" : "Cut \(cut) items")
        }
    }

    /// Pastes the clipboard as the last child of [parentId], or at the
    /// document root when nil. The shared helper expands a collapsed target.
    func pasteSubtree(under parentId: String? = nil, dateOffsetDays: Int = 0) {
        guard !selectedDocId.isEmpty, hasSubtreeClipboard else { return }
        let target = parentId ?? selectedId ?? ""
        let docId = selectedDocId
        let before = currentSelectionSnapshot
        helper.pasteSubtree(
            documentId: docId,
            parentId: target,
            dateOffsetDays: Int32(dateOffsetDays)
        ) { [weak self] count, rootIds in
            guard let self else { return }
            let pasted = Int(truncating: count)
            guard pasted > 0 else { return }
            self.recordHistory(
                documentId: docId,
                action: .insert(rootIds: rootIds),
                before: before,
                after: before
            )
            self.hasSubtreeClipboard = self.helper.canPasteSubtree()
            self.showToast(pasted == 1 ? "Pasted item" : "Pasted \(pasted) items")
        }
    }

    // MARK: - Paste lines as children

    /// Creates children of `parentId` from the system pasteboard's text. Each
    /// line is trimmed, blank lines dropped, list markers stripped, and bullet
    /// indentation becomes real nesting; `[ ]`/`[x]` become checkboxes.
    /// Parsing, planning, and the single-transaction insert all live in the
    /// shared helper so both platforms agree. A collapsed target is expanded.
    func pasteLinesAsChildren(under parentId: String) {
        guard !selectedDocId.isEmpty else { return }
        guard let text = NSPasteboard.general.string(forType: .string), !text.isEmpty else { return }
        // Commit an open inline edit first so it is not lost when the tree
        // reloads with the new rows.
        commitEditing()
        let docId = selectedDocId
        let before = currentSelectionSnapshot
        helper.addChildItems(documentId: docId, parentId: parentId, text: text) { [weak self] count, rootIds in
            guard let self else { return }
            let added = Int(truncating: count)
            guard added > 0 else { return }
            self.recordHistory(
                documentId: docId,
                action: .insert(rootIds: rootIds),
                before: before,
                after: before
            )
            self.showToast(added == 1 ? "Added 1 item" : "Added \(added) items")
        }
    }

    // MARK: - Style clipboard

    /// Snapshots the selected row's visual formatting (text style/colors,
    /// border, callout, guide settings) into the shared style clipboard.
    /// Content, dates, tags and numbering are not copied.
    func copyStyle(id: String) {
        guard helper.captureItemStyle(itemId: id) else { return }
        hasStyleClipboard = true
        showToast("Copied style")
    }

    /// Overwrites the target row's visual formatting with the copied style.
    func pasteStyle(to id: String) {
        guard hasStyleClipboard else { return }
        let ids = batchTargetIds(for: id)
        if ids.count > 1 {
            helper.pasteItemStyleForItems(itemIds: ids)
        } else {
            helper.pasteItemStyle(itemId: id)
        }
        showToast("Pasted style")
    }

    /// Clears every visual override on the target row(s).
    func removeStyle(from id: String) {
        let ids = batchTargetIds(for: id)
        if ids.count > 1 {
            helper.removeItemStyleForItems(itemIds: ids)
        } else {
            helper.removeItemStyle(itemId: id)
        }
        showToast("Removed style")
    }
}
