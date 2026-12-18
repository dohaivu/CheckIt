//
//  NestedEditorState+OutlineNavigation.swift
//  macosApp — jump from the sidebar document outline to an item in the editor
//

import SwiftUI
import Shared

@MainActor
extension NestedEditorState {
    /// Navigates to [id] from the document outline map: makes it the active
    /// selection, clears anything hiding it, expands ancestors, and requests
    /// a scroll/focus reveal in the detail outline.
    func jumpToOutlineItem(id: String) {
        guard !selectedDocId.isEmpty, indexById[id] != nil else { return }
        draft = nil
        editingId = nil

        if let zoomRoot = zoomPath.last,
           zoomRoot != id,
           !isDescendant(itemId: id, of: zoomRoot) {
            zoomPath = []
        }

        if !outlineProjectionContains(id) {
            performStateBatch {
                if displayType != .all { displayType = .all }
                if todayFocusOnly { todayFocusOnly = false }
                if priorityFilter != nil { priorityFilter = nil }
                if dateFilter != nil { dateFilter = nil }
                searchTask?.cancel()
                if !searchQuery.isEmpty { searchQuery = "" }
                if !appliedQuery.isEmpty { appliedQuery = "" }
            }
        }

        setSelection([id], active: id)
        helper.expandAncestors(documentId: selectedDocId, itemId: id)
        revealRowId = id
        markRowRevealIfVisible()
    }

    private func outlineProjectionContains(_ id: String) -> Bool {
        var stack = currentFilteredRoots
        while let node = stack.popLast() {
            if node.item.id == id { return true }
            stack.append(contentsOf: node.children)
        }
        return false
    }
}
