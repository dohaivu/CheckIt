//
//  NestedFocusMenuState.swift
//  macosApp — high-priority focus rows shown below the Quick Note menu.
//
//  Mirrors the Android `NestedFocusWidget`: one selected document, promoted
//  high-priority subtrees limited to a configurable depth, checked rows
//  hidden. The shared bridge does the promotion/flattening so both platforms
//  keep identical semantics; Swift only owns selection and persistence.
//

import Foundation
import Combine
import Shared

/// One focus row plus the guide context its ancestors contribute. `FocusRow`
/// only carries depth/hasChildren; the popover resolves ancestor colors and
/// styles here so indent guides match the editor's inheritance.
struct NestedFocusDisplayRow: Identifiable {
    let item: NestedListItem
    let depth: Int
    let hasChildren: Bool
    let ancestorGuideColors: [NestedColorToken?]
    let ancestorGuideStyles: [NestedGuideStyle]    
    let numberText: String?

    var id: String { item.id }
}

@MainActor
final class NestedFocusMenuState: ObservableObject {
    private enum Keys {
        static let documentId = "nestedFocusDocumentId"
        static let maxDepth = "nestedFocusMaxDepth"
    }

    /// Depth range offered by the menu. Kept in sync with the Android widget's
    /// config activity, which also starts at two levels.
    static let depthRange = 0...4
    static let defaultDepth = 2

    @Published private(set) var documents: [NestedDocument] = []
    @Published private(set) var rows: [NestedFocusDisplayRow] = []
    @Published private(set) var selectedDocumentId: String = ""
    @Published var maxDepth: Int {
        didSet {
            guard oldValue != maxDepth else { return }
            UserDefaults.standard.set(maxDepth, forKey: Keys.maxDepth)
            recomputeRows()
        }
    }

    private let helper: NestedAppleHelper
    private var docsSub: NestedAppleSubscription?
    private var treeSub: NestedAppleSubscription?
    private var tree: NestedDocumentTree?

    init() {
        NestedAppleBridge.shared.ensureKoin()
        helper = NestedAppleBridge.shared.helper()
        let saved = UserDefaults.standard.object(forKey: Keys.maxDepth) as? Int
        maxDepth = min(
            max(saved ?? Self.defaultDepth, Self.depthRange.lowerBound),
            Self.depthRange.upperBound
        )
        selectedDocumentId = UserDefaults.standard.string(forKey: Keys.documentId) ?? ""
    }

    var selectedDocument: NestedDocument? {
        documents.first { $0.id == selectedDocumentId }
    }

    var hasDocuments: Bool { !documents.isEmpty }

    /// Subscribes while the popover is open; `stop()` on close keeps the menu
    /// bar app from holding a tree flow the user cannot see.
    func start() {
        guard docsSub == nil else { return }
        docsSub = helper.observeDocumentList { [weak self] docs in
            DispatchQueue.main.async { self?.apply(documents: docs) }
        }
        if treeSub == nil, !selectedDocumentId.isEmpty {
            observeTree(selectedDocumentId)
        }
    }

    func stop() {
        docsSub?.cancel()
        docsSub = nil
        treeSub?.cancel()
        treeSub = nil
        tree = nil
        rows = []
    }

    /// Re-subscribes so both the document list and selected tree re-emit.
    func refresh() {
        docsSub?.cancel()
        docsSub = nil
        treeSub?.cancel()
        treeSub = nil
        start()
    }

    func select(documentId: String) {
        guard documentId != selectedDocumentId else { return }
        selectedDocumentId = documentId
        UserDefaults.standard.set(documentId, forKey: Keys.documentId)
        observeTree(documentId)
    }

    private func apply(documents: [NestedDocument]) {
        self.documents = documents
        guard !documents.isEmpty else {
            treeSub?.cancel()
            treeSub = nil
            tree = nil
            rows = []
            selectedDocumentId = ""
            return
        }
        if documents.contains(where: { $0.id == selectedDocumentId }) {
            if treeSub == nil { observeTree(selectedDocumentId) }
            return
        }
        // Remembered document is gone: prefer the recently edited one, then
        // the first document in the sidebar's order.
        let saved = UserDefaults.standard.string(forKey: Keys.documentId)
        let target = saved.flatMap { id in documents.first { $0.id == id } }
            ?? documents.max(by: { $0.updatedAtMillis < $1.updatedAtMillis })
            ?? documents[0]
        selectedDocumentId = target.id
        UserDefaults.standard.set(target.id, forKey: Keys.documentId)
        observeTree(target.id)
    }

    private func observeTree(_ documentId: String) {
        treeSub?.cancel()
        tree = nil
        rows = []
        treeSub = helper.observeDocumentTree(documentId: documentId) { [weak self] tree in
            DispatchQueue.main.async {
                guard let self, self.selectedDocumentId == documentId else { return }
                self.tree = tree
                self.recomputeRows()
            }
        }
    }

    private func recomputeRows() {
        guard let tree else {
            rows = []
            return
        }
        let focusRows = NestedAppleBridge.shared.nestedFocusRows(
            roots: tree.rootNodes,
            maxDepth: Int32(maxDepth)
        )
        var nodesById: [String: NestedItemNode] = [:]
        var stack = tree.rootNodes
        while let node = stack.popLast() {
            nodesById[node.item.id] = node
            stack.append(contentsOf: node.children)
        }
        rows = focusRows.map { focusRow in
            let item = focusRow.item
            let depth = Int(focusRow.depth)
            var colors: [NestedColorToken?] = []
            var styles: [NestedGuideStyle] = []
            var parentId = item.parentId
            while colors.count < depth, let id = parentId, let parent = nodesById[id]?.item {
                colors.insert(parent.guideDotColor, at: 0)
                styles.insert(parent.guideStyle, at: 0)
                parentId = parent.parentId
            }
            // Defensive padding: a promoted root has no displayed ancestors,
            // so a shorter chain only happens on an inconsistent snapshot.
            while colors.count < depth {
                colors.insert(nil, at: 0)
                styles.insert(NestedGuideStyle.solid, at: 0)
            }
            // Mirrors NestedEditorState.recomputeVisibleRows: the parent's
            // numbering style wins, roots fall back to the document's, and an
            // explicit guide glyph suppresses the number.
            let numberingStyle = item.parentId
                .flatMap { nodesById[$0]?.item.numberingStyle }
                ?? tree.document.numberingStyle
            let numberText: String? =
                (item.guideDot == nil && numberingStyle != NestedNumberingStyle.none)
                ? NestedModelsKt.formatNestedNumber(
                    style: numberingStyle,
                    ordinal: nodesById[item.id]?.ordinal ?? 1,
                    ancestorOrdinals: tree.ancestorOrdinals(itemId: item.id)
                )
                : nil
            return NestedFocusDisplayRow(
                item: item,
                depth: depth,
                hasChildren: focusRow.hasChildren,
                ancestorGuideColors: colors,
                ancestorGuideStyles: styles,
                numberText: numberText
            )
        }
    }
}
