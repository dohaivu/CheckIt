//
//  NestedEditorState+DragDrop.swift
//  macosApp — NestedEditorState+DragDrop.swift — outline and document drag targets
//

import SwiftUI
import AppKit
import Shared

@MainActor
extension NestedEditorState {
    // MARK: - Drag & drop

    func isDescendant(itemId: String, of ancestorId: String) -> Bool {
        var cursor: String? = itemId
        while let c = cursor, !c.isEmpty {
            if c == ancestorId { return true }
            cursor = indexById[c]?.item.parentId
        }
        return false
    }

    func siblings(of parentId: String?) -> [NestedItemNode] {
        if let pid = parentId, !pid.isEmpty {
            return indexById[pid]?.children ?? []
        } else {
            return tree?.rootNodes ?? []
        }
    }

    func updateDropTarget(hoveredRow: NestedRow, isBelow: Bool, pointerX: CGFloat, draggedItemId: String?) {
        let resolved = resolveDropTarget(
            hoveredRow: hoveredRow,
            isBelow: isBelow,
            pointerX: pointerX,
            draggedItemId: draggedItemId
        )
        if dropTarget != resolved {
            dropTarget = resolved
        }
    }

    func clearDropTarget() {
        if dropTarget != nil {
            dropTarget = nil
        }
    }

    private func draggedSelectionIds(_ draggedId: String) -> [String] {
        if selectedIds.contains(draggedId) && selectedIds.count > 1 {
            return structuralSelectionIds()
        }
        return [draggedId]
    }

    func resolveDropTarget(
        hoveredRow: NestedRow,
        isBelow: Bool,
        pointerX: CGFloat,
        draggedItemId: String?
    ) -> NestedDropTarget? {
        guard let dragged = draggedItemId ?? draggedId, !dragged.isEmpty else { return nil }
        guard let tree else { return nil }
        let draggedIds = draggedSelectionIds(dragged)
        let draggedSet = Set(draggedIds)

        let rows = visibleRows
        // `hoveredRow.index` is already the position during a drag (the
        // tree doesn't move until release); fall back to a scan only if
        // the snapshot went stale mid-drag.
        let hoveredRowIdx: Int
        if rows.indices.contains(hoveredRow.index), rows[hoveredRow.index].id == hoveredRow.id {
            hoveredRowIdx = hoveredRow.index
        } else if let idx = visibleRowIndex(hoveredRow.id) {
            hoveredRowIdx = idx
        } else {
            return nil
        }

        let aboveRow: NestedRow?
        let belowRow: NestedRow?
        if !isBelow {
            aboveRow = (hoveredRowIdx > 0) ? rows[hoveredRowIdx - 1] : nil
            belowRow = hoveredRow
        } else {
            aboveRow = hoveredRow
            belowRow = (hoveredRowIdx < rows.count - 1) ? rows[hoveredRowIdx + 1] : nil
        }

        let minDepth = belowRow?.depth ?? 0
        let maxDepth = (aboveRow != nil) ? (aboveRow!.depth + 1) : 0
        let effectiveMinDepth = min(minDepth, maxDepth)

        // Depth snapped to the nearest guide dot (center at
        // depth*nestedIndentWidth + nestedDotCenterOffset), so hovering
        // near a dot selects its depth. Option forces max depth.
        let targetDepth: Int
        if NSEvent.modifierFlags.contains(.option) {
            targetDepth = maxDepth
        } else {
            let rawDepth = max(0, Int(((pointerX - nestedDotCenterOffset) / nestedIndentWidth).rounded()))
            targetDepth = min(max(rawDepth, effectiveMinDepth), maxDepth)
        }

        let targetParentId: String?
        let targetIndex: Int

        if aboveRow == nil {
            targetParentId = belowRow?.node.item.parentId
            targetIndex = 0
        } else if targetDepth == aboveRow!.depth + 1 {
            targetParentId = aboveRow!.node.item.id
            let s = siblings(of: targetParentId).filter { !draggedSet.contains($0.item.id) }
            targetIndex = s.count
        } else if targetDepth == aboveRow!.depth {
            targetParentId = aboveRow!.node.item.parentId
            let s = siblings(of: targetParentId).filter { !draggedSet.contains($0.item.id) }
            if let aboveIdx = s.firstIndex(where: { $0.item.id == aboveRow!.node.item.id }) {
                targetIndex = aboveIdx + 1
            } else {
                targetIndex = s.count
            }
        } else {
            let levelsUp = aboveRow!.depth - targetDepth
            var ancestorItem: NestedListItem? = aboveRow!.node.item
            for _ in 0..<levelsUp {
                if let pid = ancestorItem?.parentId, !pid.isEmpty {
                    ancestorItem = indexById[pid]?.item
                } else {
                    ancestorItem = nil
                    break
                }
            }
            if let ancestor = ancestorItem {
                targetParentId = ancestor.parentId
                let s = siblings(of: targetParentId).filter { !draggedSet.contains($0.item.id) }
                if let ancIdx = s.firstIndex(where: { $0.item.id == ancestor.id }) {
                    targetIndex = ancIdx + 1
                } else {
                    targetIndex = s.count
                }
            } else {
                targetParentId = nil
                let s = siblings(of: nil).filter { !draggedSet.contains($0.item.id) }
                targetIndex = s.count
            }
        }

        // Prevent dragging into any dragged item or its subtree
        if let pid = targetParentId, !pid.isEmpty {
            if draggedSet.contains(pid) ||
                draggedIds.contains(where: { isDescendant(itemId: pid, of: $0) }) {
                return nil
            }
        }

        let displayRowId: String
        let displayBelow: Bool
        if let belowRow = belowRow {
            displayRowId = belowRow.node.item.id
            displayBelow = false
        } else if let aboveRow = aboveRow {
            displayRowId = aboveRow.node.item.id
            displayBelow = true
        } else {
            displayRowId = hoveredRow.node.item.id
            displayBelow = isBelow
        }

        return NestedDropTarget(
            parentId: targetParentId,
            index: targetIndex,
            displayRowId: displayRowId,
            below: displayBelow,
            depth: targetDepth
        )
    }

    func executeDrop(target: NestedDropTarget, draggedId: String) {
        let ids = draggedSelectionIds(draggedId)
        guard !selectedDocId.isEmpty, !ids.isEmpty,
              !ids.contains(target.parentId ?? "") else {
            self.dropTarget = nil
            self.draggedId = nil
            return
        }
        let pid = target.parentId ?? ""
        if !pid.isEmpty && ids.contains(where: { isDescendant(itemId: pid, of: $0) }) {
            self.dropTarget = nil
            self.draggedId = nil
            return
        }

        // Auto-expand parent if collapsed so the moved item is visible
        if let targetPid = target.parentId, let parentNode = indexById[targetPid], parentNode.item.collapsed {
            helper.toggleCollapsed(itemId: targetPid)
        }

        if ids.count == 1 {
            helper.moveTo(
                documentId: selectedDocId,
                itemId: ids[0],
                targetParentId: pid,
                targetIndex: Int32(target.index)
            )
        } else {
            helper.moveItemsTo(
                documentId: selectedDocId,
                itemIds: ids,
                targetParentId: pid,
                targetIndex: Int32(target.index)
            )
        }
        self.dropTarget = nil
        self.draggedId = nil
    }
}
