//
//  NestedEditorState+MarkdownImport.swift
//  macosApp — Markdown file import into the current nested list
//

import SwiftUI
import AppKit
import Shared
import UniformTypeIdentifiers

@MainActor
extension NestedEditorState {
    /// Opens a `.md` file and imports it under the currently selected row
    /// (or at the document root when nothing is selected).
    func importMarkdownFile() {
        guard !selectedDocId.isEmpty else { return }
        let panel = NSOpenPanel()
        panel.title = "Import Markdown"
        if let md = UTType(filenameExtension: "md") {
            panel.allowedContentTypes = [md]
        } else {
            panel.allowedContentTypes = [.plainText]
        }
        panel.allowsMultipleSelection = false
        panel.canChooseDirectories = false
        panel.canChooseFiles = true
        guard panel.runModal() == .OK, let url = panel.url else { return }
        guard url.pathExtension.lowercased() == "md" else {
            showToast("Choose a .md file")
            return
        }
        do {
            let text = try String(contentsOf: url, encoding: .utf8)
            importMarkdown(text: text)
        } catch {
            showToast("Failed to read file: \(error.localizedDescription)")
        }
    }

    func importMarkdown(text: String) {
        guard !selectedDocId.isEmpty else { return }
        let docId = selectedDocId
        let parentId = selectedId ?? ""
        let before = currentSelectionSnapshot
        helper.importMarkdown(
            documentId: docId,
            parentId: parentId,
            text: text
        ) { [weak self] count, rootIds in
            guard let self else { return }
            let imported = Int(truncating: count)
            guard imported > 0, let firstRoot = rootIds.first else {
                self.showToast("No Markdown items to import")
                return
            }
            self.helper.expandAncestors(documentId: docId, itemId: firstRoot)
            let after = NestedSelectionSnapshot(ids: [firstRoot], active: firstRoot)
            self.recordHistory(
                documentId: docId,
                action: .insert(rootIds: rootIds),
                before: before,
                after: after
            )
            self.setSelection(after.ids, active: after.active)
            self.showToast(imported == 1 ? "Imported 1 item" : "Imported \(imported) items")
        }
    }
}
