//
//  NestedFocusMenuState.swift
//  macosApp — focus rows shown below the Quick Note menu.
//
//  Mirrors the Android `NestedFocusWidget`: one selected document, showing
//  high-priority subtrees, Today Focus subtrees, or both, limited to a
//  configurable depth, with checked rows hidden. The shared bridge does the
//  promotion/flattening/dedupe so both platforms keep identical semantics;
//  Swift owns selection, presentation context (guide inheritance/numbering)
//  and persistence.
//

import Foundation
import Combine
import Shared

/// Which rows the focus panel shows. Mirrors the shared `NestedFocusSource`
/// keys without exposing Kotlin enum names to SwiftUI.
enum NestedFocusSourceOption: String, CaseIterable, Identifiable {
    case highPriority = "high_priority"
    case todayFocus = "today_focus"

    var id: String { rawValue }

    var label: String {
        switch self {
        case .highPriority: return "High priority"
        case .todayFocus: return "Today focus"
        }
    }
}

/// One focus row plus the presentation context the tree contributes:
/// ancestor guide colors/styles and the guide-slot number.
struct NestedFocusDisplayRow: Identifiable {
    let item: NestedListItem
    let depth: Int
    let hasChildren: Bool
    let ancestorGuideColors: [NestedColorToken?]
    let ancestorGuideStyles: [NestedGuideStyle]
    let ancestorBlocks: [NestedBlockKind]
    let numberText: String?

    var id: String { item.id }
}

@MainActor
final class NestedFocusMenuState: ObservableObject {
    private enum Keys {
        static let documentId = "nestedFocusDocumentId"
        static let maxDepth = "nestedFocusMaxDepth"
        static let sources = "nestedFocusSources"
    }

    /// Depth range offered by the menu. Kept in sync with the Android widget's
    /// config activity, which also starts at two levels.
    static let depthRange = 0...4
    static let defaultDepth = 2

    @Published private(set) var documents: [NestedDocument] = []
    @Published private(set) var rows: [NestedFocusDisplayRow] = []
    @Published private(set) var selectedDocumentId: String = ""
    /// True between starting a tree subscription and its first emission, so
    /// the popover can show progress instead of a false "empty" state.
    @Published private(set) var isLoading = false
    @Published var maxDepth: Int {
        didSet {
            guard oldValue != maxDepth else { return }
            UserDefaults.standard.set(maxDepth, forKey: Keys.maxDepth)
            recomputeRows()
        }
    }
    /// Independent sources: high priority and Today Focus, both or neither.
    @Published var sources: Set<NestedFocusSourceOption> {
        didSet {
            guard oldValue != sources else { return }
            UserDefaults.standard.set(
                NestedFocusSourceOption.allCases
                    .filter(sources.contains)
                    .map(\.rawValue),
                forKey: Keys.sources
            )
            recomputeRows()
        }
    }

    /// Compact label for the source menu. Generic so adding a third source
    /// later does not require special-casing "Both".
    var sourcesLabel: String {
        if sources.isEmpty { return "None" }
        if sources.count == 1 { return sources.first?.label ?? "Sources" }
        if sources.count == NestedFocusSourceOption.allCases.count { return "All" }
        return "\(sources.count) sources"
    }

    func setSource(_ option: NestedFocusSourceOption, enabled: Bool) {
        if enabled {
            sources.insert(option)
        } else {
            sources.remove(option)
        }
    }

    private let helper: NestedAppleHelper
    private var docsSub: NestedAppleSubscription?
    private var treeSub: NestedAppleSubscription?
    private var tree: NestedDocumentTree?
    private var nodesById: [String: NestedItemNode] = [:]
    /// Guards queued callbacks so a close cannot resurrect a subscription.
    private var isActive = false

    init() {
        NestedAppleBridge.shared.ensureKoin()
        helper = NestedAppleBridge.shared.helper()
        let saved = UserDefaults.standard.object(forKey: Keys.maxDepth) as? Int
        maxDepth = min(
            max(saved ?? Self.defaultDepth, Self.depthRange.lowerBound),
            Self.depthRange.upperBound
        )
        selectedDocumentId = UserDefaults.standard.string(forKey: Keys.documentId) ?? ""
        if let stored = UserDefaults.standard.stringArray(forKey: Keys.sources) {
            sources = Set(stored.compactMap(NestedFocusSourceOption.init(rawValue:)))
        } else {
            // Preserve the pre-picker behavior for existing users.
            sources = [.highPriority]
        }
    }

    var selectedDocument: NestedDocument? {
        documents.first { $0.id == selectedDocumentId }
    }

    var hasDocuments: Bool { !documents.isEmpty }

    /// Subscribes while the popover is open; `stop()` on close keeps the menu
    /// bar app from holding a tree flow the user cannot see.
    func start() {
        guard docsSub == nil else { return }
        isActive = true
        if tree == nil { isLoading = true }
        // The document list emits immediately; `apply` then opens the
        // remembered (or fallback) document. Waiting for it avoids observing
        // a tree for a document that no longer exists.
        docsSub = helper.observeDocumentList { [weak self] docs in
            DispatchQueue.main.async {
                guard let self, self.isActive else { return }
                self.apply(documents: docs)
            }
        }
    }

    func stop() {
        isActive = false
        docsSub?.cancel()
        docsSub = nil
        treeSub?.cancel()
        treeSub = nil
        tree = nil
        nodesById = [:]
        rows = []
        isLoading = false
    }

    /// Re-subscribes so both the document list and selected tree re-emit.
    func refresh() {
        docsSub?.cancel()
        docsSub = nil
        treeSub?.cancel()
        treeSub = nil
        isLoading = true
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
            nodesById = [:]
            rows = []
            isLoading = false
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
        nodesById = [:]
        rows = []
        isLoading = true
        treeSub = helper.observeDocumentTree(documentId: documentId) { [weak self] tree in
            DispatchQueue.main.async {
                guard let self, self.isActive, self.selectedDocumentId == documentId else { return }
                self.tree = tree
                self.nodesById = Self.indexNodes(tree)
                self.recomputeRows()
                self.isLoading = false
            }
        }
    }

    private static func indexNodes(_ tree: NestedDocumentTree) -> [String: NestedItemNode] {
        var index: [String: NestedItemNode] = [:]
        var stack = tree.rootNodes
        while let node = stack.popLast() {
            index[node.item.id] = node
            stack.append(contentsOf: node.children)
        }
        return index
    }

    private func recomputeRows() {
        guard let tree else {
            rows = []
            return
        }
        let focusRows = NestedAppleBridge.shared.nestedFocusRows(
            roots: tree.rootNodes,
            maxDepth: Int32(maxDepth),
            todayFocusIds: sources.contains(.todayFocus)
                ? Array(NestedTodayFocusStore.loadToday())
                : [],
            sourceKeys: NestedFocusSourceOption.allCases
                .filter(sources.contains)
                .map(\.rawValue)
        )
        rows = focusRows.map { focusRow in
            let item = focusRow.item
            let depth = Int(focusRow.depth)
            var colors: [NestedColorToken?] = []
            var styles: [NestedGuideStyle] = []
            var blocks: [NestedBlockKind] = []
            var parentId = item.parentId
            while colors.count < depth, let id = parentId, let parent = nodesById[id]?.item {
                colors.insert(parent.guideDotColor, at: 0)
                styles.insert(parent.guideStyle, at: 0)
                blocks.insert(parent.block, at: 0)
                parentId = parent.parentId
            }
            // Defensive padding: a promoted root has no displayed ancestors,
            // so a shorter chain only happens on an inconsistent snapshot.
            while colors.count < depth {
                colors.insert(nil, at: 0)
                styles.insert(NestedGuideStyle.solid, at: 0)
                blocks.insert(.outline, at: 0)
            }
            // Mirrors NestedEditorState.recomputeVisibleRows: the parent's
            // numbering style wins, roots fall back to the document's, and an
            // explicit guide glyph suppresses the number.
            let numberingStyle = item.parentId
                .flatMap { nodesById[$0]?.item.numberingStyle }
                ?? tree.document.numberingStyle
            let numberText: String? =
                (item.block == .outline &&
                 (item.guideDot == nil || GuideDot.shared.isNoDot(raw: item.guideDot)) &&
                 numberingStyle != NestedNumberingStyle.none)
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
                ancestorBlocks: blocks,
                numberText: numberText
            )
        }
    }
}
