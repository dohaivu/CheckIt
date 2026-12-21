//
//  NestedEditorState+History.swift
//  macosApp — lightweight per-document structural undo/redo
//

import SwiftUI
import Shared

struct NestedSelectionSnapshot: Equatable {
    let ids: Set<String>
    let active: String?
}

enum NestedHistoryAction {
    /// Reorder/reparent operations. `inverse` restores the previous layout.
    case moves(forward: [NestedItemMove], inverse: [NestedItemMove])
    /// Rows inserted by add/duplicate/paste/template/import.
    case insert(rootIds: [String])
    /// Rows deleted/cut from the document.
    case delete(rootIds: [String])
}

struct NestedHistoryEntry {
    let action: NestedHistoryAction
    let before: NestedSelectionSnapshot
    let after: NestedSelectionSnapshot
}

private let nestedHistoryLimit = 50

@MainActor
extension NestedEditorState {
    // MARK: - Structural undo/redo

    var currentSelectionSnapshot: NestedSelectionSnapshot {
        NestedSelectionSnapshot(ids: selectedIds, active: selectedId)
    }

    func refreshHistoryAvailability() {
        let docId = selectedDocId
        let canUndoNow = !(undoStacks[docId]?.isEmpty ?? true)
        let canRedoNow = !(redoStacks[docId]?.isEmpty ?? true)
        if canUndo != canUndoNow { canUndo = canUndoNow }
        if canRedo != canRedoNow { canRedo = canRedoNow }
    }

    func recordHistory(
        documentId: String,
        action: NestedHistoryAction,
        before: NestedSelectionSnapshot,
        after: NestedSelectionSnapshot
    ) {
        guard !documentId.isEmpty else { return }
        let entry = NestedHistoryEntry(action: action, before: before, after: after)
        var stack = undoStacks[documentId] ?? []
        stack.append(entry)
        if stack.count > nestedHistoryLimit {
            stack.removeFirst(stack.count - nestedHistoryLimit)
        }
        undoStacks[documentId] = stack
        redoStacks[documentId] = []
        refreshHistoryAvailability()
    }

    /// Applies [moves] and records the matching inverse from the current tree.
    func applyUndoableMoves(documentId: String? = nil, moves: [NestedItemMove]) {
        guard let docId = documentId ?? (selectedDocId.isEmpty ? nil : selectedDocId),
              !docId.isEmpty,
              !moves.isEmpty,
              let tree
        else { return }
        let byId = Dictionary(uniqueKeysWithValues: tree.flatItems.map { ($0.id, $0) })
        var inverse: [NestedItemMove] = []
        inverse.reserveCapacity(moves.count)
        for move in moves {
            guard let item = byId[move.itemId] else { continue }
            if item.parentId != move.parentId || item.position != move.position {
                inverse.append(
                    NestedItemMove(
                        itemId: item.id,
                        parentId: item.parentId,
                        position: item.position
                    )
                )
            }
        }
        guard !inverse.isEmpty else { return }
        let snapshot = currentSelectionSnapshot
        recordHistory(
            documentId: docId,
            action: .moves(forward: moves, inverse: inverse),
            before: snapshot,
            after: snapshot
        )
        helper.applyPrecomputedMoves(documentId: docId, moves: moves)
    }

    func undo() {
        let docId = selectedDocId
        guard !docId.isEmpty,
              var stack = undoStacks[docId],
              let entry = stack.popLast()
        else { return }
        undoStacks[docId] = stack
        redoStacks[docId, default: []].append(entry)
        applyHistoryEntry(entry, undo: true, documentId: docId)
        refreshHistoryAvailability()
    }

    func redo() {
        let docId = selectedDocId
        guard !docId.isEmpty,
              var stack = redoStacks[docId],
              let entry = stack.popLast()
        else { return }
        redoStacks[docId] = stack
        undoStacks[docId, default: []].append(entry)
        applyHistoryEntry(entry, undo: false, documentId: docId)
        refreshHistoryAvailability()
    }

    private func applyHistoryEntry(_ entry: NestedHistoryEntry, undo: Bool, documentId: String) {
        switch entry.action {
        case .moves(let forward, let inverse):
            helper.applyPrecomputedMoves(documentId: documentId, moves: undo ? inverse : forward)
        case .insert(let rootIds):
            if undo {
                helper.deleteItemList(itemIds: rootIds)
            } else {
                helper.restoreDeletedItems(itemIds: rootIds)
            }
        case .delete(let rootIds):
            if undo {
                helper.restoreDeletedItems(itemIds: rootIds)
            } else {
                helper.deleteItemList(itemIds: rootIds)
            }
        }
        let snapshot = undo ? entry.before : entry.after
        setSelection(snapshot.ids, active: snapshot.active)
    }
}
