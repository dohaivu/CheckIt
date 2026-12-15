//
//  NestedEditorState+Keyboard.swift
//  macosApp — NestedEditorState+Keyboard.swift — keyboard row navigation
//

import SwiftUI
import Shared

@MainActor
extension NestedEditorState {
    // MARK: - Keyboard navigation

    func moveSelection(by delta: Int, extendSelection: Bool = false) {
        // Key-press handlers can run inside SwiftUI's view-update cycle;
        // publishing synchronously warns ("within view updates") and is
        // undefined behavior, so hop a tick like the view's onChange
        // observers do.
        Task { @MainActor [weak self] in
            guard let self else { return }
            let rows = self.visibleRows
            guard !rows.isEmpty else { return }
            if let id = self.selectedId, let idx = self.visibleRowIndex(id) {
                let next = min(max(idx + delta, 0), rows.count - 1)
                if extendSelection {
                    if next != idx {
                        let destinationId = rows[next].id
                        var nextSelection = self.selectedIds
                        if nextSelection.contains(destinationId) {
                            nextSelection.remove(destinationId)
                        } else {
                            nextSelection.insert(destinationId)
                        }
                        self.setSelection(nextSelection, active: destinationId)
                    }
                } else {
                    let destinationId = rows[next].id
                    self.setSelection([destinationId], active: destinationId)
                }
            } else {
                let destinationId = rows[delta > 0 ? 0 : rows.count - 1].id
                self.setSelection([destinationId], active: destinationId)
            }
            self.editingId = nil
            if self.draft != nil { self.draft = nil }
        }
    }

    /// Plain Left on a collapsed node or leaf: move selection to its parent.
    func selectParentOfSelected() {
        // Same view-update deferral as moveSelection above.
        Task { @MainActor [weak self] in
            guard let self,
                  let id = self.selectedId,
                  let parentId = self.indexById[id]?.item.parentId,
                  !parentId.isEmpty
            else { return }
            self.selectedId = parentId
            self.editingId = nil
        }
    }

    /// Sibling group of the selection (roots when parentless), in position order.
    func siblingGroup() -> [NestedItemNode]? {
        guard let id = selectedId, let tree else { return nil }
        if let pid = indexById[id]?.item.parentId, !pid.isEmpty {
            return indexById[pid]?.children
        }
        return tree.rootNodes
    }

    /// Move selection within the sibling group, clamped at the ends.
    func moveToSibling(by delta: Int) {
        // Same view-update deferral as moveSelection above.
        Task { @MainActor [weak self] in
            guard let self,
                  let group = self.siblingGroup(),
                  let id = self.selectedId,
                  let idx = group.firstIndex(where: { $0.item.id == id }),
                  !group.isEmpty
            else { return }
            self.selectedId = group[min(max(idx + delta, 0), group.count - 1)].item.id
            self.editingId = nil
        }
    }

    /// Jump selection to the first/last sibling.
    func moveToSiblingEnd(first: Bool) {
        // Same view-update deferral as moveSelection above.
        Task { @MainActor [weak self] in
            guard let self,
                  let group = self.siblingGroup(),
                  !group.isEmpty
            else { return }
            self.selectedId = (first ? group.first : group.last)!.item.id
            self.editingId = nil
        }
    }
}
