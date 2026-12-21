//
//  NestedEditorState+Transfer.swift
//  macosApp — NestedEditorState+Transfer.swift — Markdown/JSON export, import, and toast
//

import SwiftUI
import AppKit
import Shared
import UniformTypeIdentifiers

@MainActor
extension NestedEditorState {
    // MARK: - Markdown export

    func markdown(includeTitle: Bool = false) -> String {
        guard let tree else { return "" }
        return helper.exportTreeToMarkdown(tree: tree, includeTitle: includeTitle)
    }

    func markdownForZoom(includeTitle: Bool = false) -> String {
        guard let tree else { return "" }
        if let zid = zoomPath.last, let node = indexById[zid] {
            return helper.exportNodeToMarkdown(node: node, includeNotes: true)
        }
        return helper.exportTreeToMarkdown(tree: tree, includeTitle: includeTitle)
    }

    func markdown(for itemId: String) -> String {
        guard let node = indexById[itemId] else { return "" }
        return helper.exportNodeToMarkdown(node: node, includeNotes: true)
    }

    func copySelectedAsMarkdown() {
        guard let id = selectedId else { return }
        copySubtreeAsMarkdown(id: id)
    }

    func copyDocumentAsMarkdown(id: String? = nil, includeTitle: Bool = true) {
        let text: String
        if let id = id, id != selectedDocId {
            text = helper.exportDocumentToMarkdown(documentId: id, includeTitle: includeTitle)
        } else {
            text = markdownForZoom(includeTitle: includeTitle)
        }
        guard !text.isEmpty else { return }
        copyToClipboard(text, message: "Copied document as Markdown")
    }

    func copyItemAsMarkdown(id: String) {
        guard let node = indexById[id] else { return }
        let singleNode = NestedItemNode(item: node.item, children: [], ordinal: node.ordinal)
        let text = helper.exportNodeToMarkdown(node: singleNode, includeNotes: true)
        guard !text.isEmpty else { return }
        copyToClipboard(text, message: "Copied item as Markdown")
    }

    func copySubtreeAsMarkdown(id: String) {
        guard let node = indexById[id] else { return }
        let text = helper.exportNodeToMarkdown(node: node, includeNotes: true)
        guard !text.isEmpty else { return }
        let msg = node.hasChildren ? "Copied subtree as Markdown" : "Copied item as Markdown"
        copyToClipboard(text, message: msg)
    }

    // MARK: - JSON Export & Import

    func exportDocumentToJson(document: NestedDocument) {
        let panel = NSSavePanel()
        panel.title = "Export Document as JSON"
        panel.allowedContentTypes = [.json]
        let sanitized = document.title
            .replacingOccurrences(of: "/", with: "-")
            .replacingOccurrences(of: ":", with: "-")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        panel.nameFieldStringValue = "\(sanitized.isEmpty ? "document" : sanitized).json"
        panel.canCreateDirectories = true

        if panel.runModal() == .OK, let url = panel.url {
            helper.exportDocumentToJson(documentId: document.id) { [weak self] json, error in
                guard let self else { return }
                if let json {
                    do {
                        try json.write(to: url, atomically: true, encoding: .utf8)
                        self.showToast("Exported to JSON")
                    } catch {
                        self.showToast("Export failed: \(error.localizedDescription)")
                    }
                } else if let error {
                    self.showToast("Export failed: \(error)")
                }
            }
        }
    }

    func importDocumentFromJson() {
        let panel = NSOpenPanel()
        panel.title = "Import Document from JSON"
        panel.allowedContentTypes = [.json]
        panel.allowsMultipleSelection = false
        panel.canChooseDirectories = false
        panel.canChooseFiles = true

        if panel.runModal() == .OK, let url = panel.url {
            do {
                let json = try String(contentsOf: url, encoding: .utf8)
                helper.importDocumentFromJson(json: json) { [weak self] newDocId, error in
                    guard let self else { return }
                    if let newDocId, !newDocId.isEmpty {
                        self.openDocument(id: newDocId)
                        self.showToast("Imported document")
                    } else if let error {
                        self.showToast("Import failed: \(error)")
                    }
                }
            } catch {
                showToast("Failed to read file: \(error.localizedDescription)")
            }
        }
    }

    func showToast(_ message: String) {
        toastMessage = message
        Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: 2_000_000_000)
            if self?.toastMessage == message {
                self?.toastMessage = nil
            }
        }
    }

    func copyToClipboard(_ text: String, message: String = "Copied as Markdown") {
        NSPasteboard.general.clearContents()
        NSPasteboard.general.setString(text, forType: .string)
        showToast(message)
    }
}
