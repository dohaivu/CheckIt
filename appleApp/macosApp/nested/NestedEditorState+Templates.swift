//
//  NestedEditorState+Templates.swift
//  macosApp — NestedEditorState+Templates.swift — macOS-local subtree templates
//

import SwiftUI
import AppKit
import Shared

@MainActor
extension NestedEditorState {
    // MARK: - Templates (macOS-local)

    /// Default name for the save dialog: the selected row's first line.
    var defaultTemplateName: String {
        let raw = selectedId.flatMap { indexById[$0]?.item.text } ?? ""
        let first = raw.split(whereSeparator: { $0.isNewline }).first
        let firstLine = first.map(String.init)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        guard !firstLine.isEmpty else { return "Template" }
        return firstLine.count > 48 ? String(firstLine.prefix(48)) + "…" : firstLine
    }

    /// Saves the selected subtree. Returns false when there is no selection,
    /// the snapshot is empty, or the local file write fails.
    @discardableResult
    func saveSelectedAsTemplate(name: String) -> Bool {
        guard !selectedDocId.isEmpty, let id = selectedId else { return false }
        commitEditing()
        if draft != nil { commitDraft(thenContinue: false) }
        let snapshot = helper.captureSubtreeSnapshot(documentId: selectedDocId, itemId: id)
        guard !snapshot.isEmpty else {
            showToast("Couldn't capture template")
            return false
        }
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return false }
        let finalName = uniqueTemplateName(trimmed)
        let selectedText = indexById[id]?.item.text ?? ""
        let preview = selectedText.isEmpty
            ? ""
            : String(renderInlineMarkdown(selectedText).characters)
        let template = NestedTemplate(
            id: UUID().uuidString,
            name: finalName,
            preview: preview,
            snapshotJSON: snapshot
        )
        var updated = templates
        updated.append(template)
        do {
            try templateStore.save(updated)
            templates = updated.sorted {
                $0.name.localizedStandardCompare($1.name) == .orderedAscending
            }
            showToast("Saved template “\(finalName)”")
            return true
        } catch {
            showToast("Couldn't save template")
            return false
        }
    }

    /// Inserts the template under the current selection, or at document root
    /// when there is no selection. Dates shift so the earliest date is today.
    func insertTemplate(id: String) {
        guard !selectedDocId.isEmpty,
              let template = templates.first(where: { $0.id == id }) else { return }
        commitEditing()
        if draft != nil { commitDraft(thenContinue: false) }
        let parent = selectedId ?? ""
        let today = Int32(nestedEpochDays(from: Date()))
        let docId = selectedDocId
        let before = currentSelectionSnapshot
        helper.insertTemplate(
            snapshotJson: template.snapshotJSON,
            documentId: docId,
            parentId: parent,
            targetDateEpochDays: today
        ) { [weak self] newId in
            guard let self else { return }
            guard !newId.isEmpty else {
                self.showToast("Couldn't insert template")
                return
            }
            let after = NestedSelectionSnapshot(ids: [newId], active: newId)
            self.recordHistory(
                documentId: docId,
                action: .insert(rootIds: [newId]),
                before: before,
                after: after
            )
            self.setSelection(after.ids, active: after.active)
            self.showToast("Inserted “\(template.name)”")
        }
    }

    func deleteTemplate(id: String) {
        guard let index = templates.firstIndex(where: { $0.id == id }) else { return }
        var updated = templates
        let removed = updated.remove(at: index)
        do {
            try templateStore.save(updated)
            templates = updated
            showToast("Deleted “\(removed.name)”")
        } catch {
            showToast("Couldn't delete template")
        }
    }

    /// Keeps the manager readable when the user reuses a name.
    func uniqueTemplateName(_ candidate: String) -> String {
        let existing = Set(templates.map { $0.name.lowercased() })
        if !existing.contains(candidate.lowercased()) { return candidate }
        var counter = 2
        while existing.contains("\(candidate) (\(counter))".lowercased()) {
            counter += 1
        }
        return "\(candidate) (\(counter))"
    }
}
