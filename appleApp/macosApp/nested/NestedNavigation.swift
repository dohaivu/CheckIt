//
//  NestedNavigation.swift
//  macosApp — cross-window navigation for the Nested Lists editor.
//
//  The status-bar popover and the editor window are separate SwiftUI trees,
//  so a request carries the document id through a notification. The pending
//  id covers the case where the editor hierarchy does not exist yet and
//  therefore could not receive the post.
//

import Foundation

extension Notification.Name {
    /// Posted on the main thread with the document id the editor should show.
    /// An empty string means "show the window without changing the selection".
    static let nestedOpenDocument = Notification.Name("checkit.nestedOpenDocument")
}

@MainActor
final class NestedNavigation {
    static let shared = NestedNavigation()

    private var pendingDocumentId: String?

    /// Requests the Nested Lists window, selecting `documentId`.
    func open(documentId: String) {
        guard !documentId.isEmpty else {
            openEditor()
            return
        }
        pendingDocumentId = documentId
        NotificationCenter.default.post(name: .nestedOpenDocument, object: documentId)
    }

    /// Requests the Nested Lists window without changing the selection.
    func openEditor() {
        pendingDocumentId = nil
        NotificationCenter.default.post(name: .nestedOpenDocument, object: "")
    }

    /// Consumes a request that arrived before the editor view existed.
    func consumePending() -> String? {
        defer { pendingDocumentId = nil }
        return pendingDocumentId
    }

    func clearPending() {
        pendingDocumentId = nil
    }
}
