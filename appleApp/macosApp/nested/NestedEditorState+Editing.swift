//
//  NestedEditorState+Editing.swift
//  macosApp — NestedEditorState+Editing.swift — selection, editing, drafts, structure, zoom
//

import SwiftUI
import Shared

@MainActor
extension NestedEditorState {
    // MARK: - Selection / editing

    /// Applies a multi-selection and active row without the `selectedId`
    /// observer collapsing it back to a single selection.
    func setSelection(_ ids: Set<String>, active: String?) {
        isApplyingSelection = true
        if selectedIds != ids { selectedIds = ids }
        if selectedId != active { selectedId = active }
        isApplyingSelection = false
    }

    func clearSelection() {
        draft = nil
        editingId = nil
        setSelection([], active: nil)
    }

    func isRowSelected(_ id: String) -> Bool {
        selectedIds.contains(id)
    }

    func select(id: String) {
        if draft != nil { draft = nil }
        editingId = nil
        if selectedId == id && selectedIds == [id] {
            setSelection([], active: nil)
        } else {
            setSelection([id], active: id)
        }
    }

    /// Shift+click toggles only the clicked row. Active row stays on it even
    /// when the toggle removes the last selected row so keyboard navigation
    /// can continue from the same position.
    func toggleSelection(id: String) {
        guard visibleRowIndex(id) != nil else { return }
        if draft != nil { draft = nil }
        editingId = nil
        var next = selectedIds
        if next.contains(id) {
            next.remove(id)
        } else {
            next.insert(id)
        }
        setSelection(next, active: id)
    }

    func handleRowClick(id: String, shift: Bool) {
        if shift {
            toggleSelection(id: id)
        } else {
            select(id: id)
        }
    }

    /// Selects a Today Focus row without toggling an existing selection; used
    /// by the Today Focus menu to jump to a marked row.
    func selectTodayFocusRow(id: String) {
        draft = nil
        editingId = nil
        setSelection([id], active: id)
    }

    func startEdit(id: String, text: String? = nil) {
        // Same view-update deferral as the draft starters: editingId and
        // friends must not publish synchronously from event handlers.
        Task { @MainActor [weak self] in
            guard let self else { return }
            self.selectedId = id
            self.editingId = id
            self.draft = nil
            // Prefer the caller's text: the tree can lag a just-saved edit.
            self.editingText = text ?? self.indexById[id]?.item.text ?? ""
        }
    }

    func commitEdit(id: String, text: String) {
        Task { @MainActor [weak self] in
            self?.editingId = nil
            self?.editingText = ""
        }
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        helper.saveItemText(itemId: id, text: trimmed)
    }

    /**
     * Synchronous commit from trusted contexts (tap gestures): gesture
     * actions run outside view updates, so direct writes are safe — unlike
     * focus-loss observers, which must hop a tick. Uses the mirrored
     * [editingText] because the field's local copy is unreachable there.
     * Same save semantics as [commitEdit].
     */
    func commitEditing() {
        guard let id = editingId else { return }
        let text = editingText
        editingId = nil
        editingText = ""
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        helper.saveItemText(itemId: id, text: trimmed)
    }

    func cancelEdit() {
        Task { @MainActor [weak self] in
            self?.editingId = nil
            self?.editingText = ""
        }
    }

    // MARK: - Draft (add)

    func startAddRoot() {
        editingId = nil
        draft = NestedDraft(anchorId: "", parentId: "", depth: 0, text: "")
    }

    func startAddChild(of id: String) {
        // Key-press/button handlers can run inside SwiftUI's view-update
        // cycle; publishing draft/editingId synchronously warns ("within
        // view updates"), so hop a tick like the navigation methods do.
        Task { @MainActor [weak self] in
            guard let self, let node = self.indexById[id] else { return }
            self.editingId = nil
            // Anchor after the subtree's last visible descendant (ViewModel parity).
            var anchor = node
            while let last = anchor.children.last, !anchor.item.collapsed {
                anchor = last
            }
            let depth = (self.visibleRowIndex(id).map { self.visibleRows[$0].depth } ?? 0) + 1
            self.draft = NestedDraft(anchorId: anchor.item.id, parentId: id, depth: depth, text: "")
        }
    }

    func startAddSibling(of id: String) {
        // Same view-update deferral as startAddChild above.
        Task { @MainActor [weak self] in
            guard let self, let node = self.indexById[id] else { return }
            self.editingId = nil
            let depth = self.visibleRowIndex(id).map { self.visibleRows[$0].depth } ?? 0
            self.draft = NestedDraft(
                anchorId: id,
                parentId: node.item.parentId ?? "",
                depth: depth,
                text: ""
            )
        }
    }

    func commitDraft(thenContinue: Bool) {
        guard let d = draft, !selectedDocId.isEmpty else { return }
        let text = d.text
        guard !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            draft = nil
            return
        }
        helper.commitItem(
            documentId: selectedDocId,
            anchorId: d.anchorId,
            parentId: d.parentId,
            text: text
        ) { [weak self] newId in
            guard let self else { return }
            if newId.isEmpty { self.draft = nil; return }
            if thenContinue {
                self.selectedId = newId
                self.draft = NestedDraft(anchorId: newId, parentId: d.parentId, depth: d.depth, text: "")
            } else {
                self.draft = nil
                self.selectedId = newId
            }
        }
    }

    func cancelDraft() { draft = nil }

    // MARK: - Structure ops on selection

    func indentSelected() {
        guard let id = selectedId, !selectedDocId.isEmpty else { return }
        helper.indent(documentId: selectedDocId, itemId: id)
    }

    func outdentSelected() {
        guard let id = selectedId, !selectedDocId.isEmpty else { return }
        helper.outdent(documentId: selectedDocId, itemId: id)
    }

    func moveSelectedUp() {
        guard let id = selectedId, !selectedDocId.isEmpty else { return }
        helper.moveUp(documentId: selectedDocId, itemId: id)
    }

    func moveSelectedDown() {
        guard let id = selectedId, !selectedDocId.isEmpty else { return }
        helper.moveDown(documentId: selectedDocId, itemId: id)
    }

    /// Moves the selection to the first slot of its sibling group. Same-parent
    /// reorder only: the parent and the item's subtree are untouched.
    func moveSelectedToTop() { moveSelectedToEdge(first: true) }

    /// Moves the selection to the last slot of its sibling group.
    func moveSelectedToBottom() { moveSelectedToEdge(first: false) }

    /// True when the selection is not already first among its siblings.
    var canMoveSelectedToTop: Bool {
        guard let pos = selectedSiblingPosition() else { return false }
        return pos.index > 0
    }

    /// True when the selection is not already last among its siblings.
    var canMoveSelectedToBottom: Bool {
        guard let pos = selectedSiblingPosition() else { return false }
        return pos.index < pos.count - 1
    }

    func moveSelectedToEdge(first: Bool) {
        guard let id = selectedId, let pos = selectedSiblingPosition() else { return }
        helper.moveTo(
            documentId: selectedDocId,
            itemId: id,
            // Blank drops at root, matching the bridge's moveTo contract.
            targetParentId: pos.parentId ?? "",
            targetIndex: Int32(first ? 0 : pos.count - 1)
        )
    }

    /// Selection's 0-based slot plus the size of its sibling group.
    func selectedSiblingPosition() -> (parentId: String?, index: Int, count: Int)? {
        guard !selectedDocId.isEmpty,
              let id = selectedId
        else { return nil }
        let parentId = indexById[id]?.item.parentId
        let group = siblings(of: parentId)
        guard let idx = group.firstIndex(where: { $0.item.id == id }) else { return nil }
        return (parentId, idx, group.count)
    }

    func sortChildrenOfSelected(order: String) {
        guard let id = selectedId, !selectedDocId.isEmpty else { return }
        helper.sortChildren(documentId: selectedDocId, parentId: id, orderName: order)
    }

    func moveDestinationsForSelected() -> MoveDestinations? {
        guard let id = selectedId else { return nil }
        return moveDestinations(for: id)
    }

    func moveDestinations(for id: String) -> MoveDestinations? {
        guard !selectedDocId.isEmpty else { return nil }
        return helper.moveDestinationGroups(documentId: selectedDocId, itemId: id)
    }

    func moveSelectedUnder(destinationId: String) {
        guard let id = selectedId, !selectedDocId.isEmpty else { return }
        helper.moveUnder(documentId: selectedDocId, itemId: id, destinationId: destinationId)
    }

    func toggleCollapse(id: String) { helper.toggleCollapsed(itemId: id) }

    /// Scope roots for expand-all / collapse-all: selection (when it has
    /// children), else the zoom focus (current view), else empty = whole doc.
    func collapseScopeRoots() -> [String] {
        if let id = selectedId, let node = indexById[id], node.hasChildren {
            return [id]
        }
        if let zid = zoomPath.last, indexById[zid] != nil {
            return [zid]
        }
        return []
    }

    func expandAll() {
        guard !selectedDocId.isEmpty else { return }
        helper.expandSubtrees(documentId: selectedDocId, scopeIds: collapseScopeRoots())
    }

    func collapseAll() {
        guard !selectedDocId.isEmpty else { return }
        helper.collapseSubtrees(documentId: selectedDocId, scopeIds: collapseScopeRoots())
    }

    func toggleCheck(id: String, checked: Bool) { helper.toggleChecked(itemId: id, checked: checked) }

    func confirmDeleteSelected() {
        guard let id = selectedId else { return }
        helper.deleteSingleItem(itemId: id)
        selectedId = nil
        editingId = nil
    }

    /// Direct children of `id` that are checked off. Used by the outline's
    /// "Delete checked children" action; each hit takes its own subtree with it.
    func checkedChildren(of id: String) -> [NestedItemNode] {
        (indexById[id]?.children ?? []).filter { $0.item.checkboxEnabled && $0.item.checked }
    }

    /// Deletes every checked direct child of `id` (subtree included). Clears
    /// the selection/editor when they sat inside one of the removed branches,
    /// so focus isn't stranded on an id that no longer exists.
    func deleteCheckedChildren(of id: String) {
        let ids = checkedChildren(of: id).map { $0.item.id }
        guard !ids.isEmpty else { return }
        helper.deleteItemList(itemIds: ids)
        if let sel = selectedId, ids.contains(where: { isDescendant(itemId: sel, of: $0) }) {
            selectedId = nil
        }
        if let editing = editingId, ids.contains(where: { isDescendant(itemId: editing, of: $0) }) {
            editingId = nil
        }
    }

    // MARK: - Zoom

    func zoomInSelected() {
        guard let id = selectedId, let node = indexById[id], node.hasChildren else { return }
        if let c = chain(to: id) {
            zoomPath = c.map { $0.item.id }
        }
    }

    func zoomOut() { _ = zoomPath.popLast() }

    func zoomToRoot() { zoomPath = [] }

    func zoomTo(id: String) {
        if let c = chain(to: id) { zoomPath = c.map { $0.item.id } }
    }
}
