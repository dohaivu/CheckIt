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
    func copySubtree(id: String) {
        guard !selectedDocId.isEmpty else { return }
        helper.captureSubtree(documentId: selectedDocId, itemId: id) { [weak self] count in
            guard let self else { return }
            let copied = Int(truncating: count)
            guard copied > 0 else { return }
            self.hasSubtreeClipboard = true
            self.showToast(copied == 1 ? "Copied item" : "Copied \(copied) items")
        }
    }

    /// Cuts [id]'s subtree into the shared clipboard: the source rows are
    /// deleted once the snapshot succeeds, so a later paste in any document
    /// completes the move. Kept separate from the Markdown copy commands.
    func cutSubtree(id: String) {
        guard !selectedDocId.isEmpty else { return }
        // Commit an open edit inside the cut subtree first so its text is not
        // silently discarded with the rows.
        if let editing = editingId, isDescendant(itemId: editing, of: id) {
            commitEditing()
        }
        let clearsSelection = selectedId.map { isDescendant(itemId: $0, of: id) } ?? false
        let clearsDraft = (draft?.anchorId).map { isDescendant(itemId: $0, of: id) } ?? false
        // Zoom is a root-to-focus chain: if the cut root is in it, focus moves
        // back to the cut root's parent.
        let zoomCutIndex = zoomPath.firstIndex(of: id)
        helper.cutSubtree(documentId: selectedDocId, itemId: id) { [weak self] count in
            guard let self else { return }
            let cut = Int(truncating: count)
            guard cut > 0 else { return }
            self.hasSubtreeClipboard = self.helper.canPasteSubtree()
            if clearsSelection { self.selectedId = nil }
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
        helper.pasteSubtree(
            documentId: selectedDocId,
            parentId: target,
            dateOffsetDays: Int32(dateOffsetDays)
        ) { [weak self] count in
            guard let self else { return }
            let pasted = Int(truncating: count)
            guard pasted > 0 else { return }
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
        helper.addChildItems(documentId: selectedDocId, parentId: parentId, text: text) { [weak self] count in
            guard let self else { return }
            let added = Int(truncating: count)
            guard added > 0 else { return }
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
        helper.pasteItemStyle(itemId: id)
        showToast("Pasted style")
    }

    /// Clears every visual override on the target row.
    func removeStyle(from id: String) {
        helper.removeItemStyle(itemId: id)
        showToast("Removed style")
    }
}
