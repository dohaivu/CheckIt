//
//  NestedEditorState.swift
//  macosApp — full nested-list editor window.
//
//  Observable state around the shared KMP nested-list use cases. SwiftUI
//  cannot consume suspend functions or Kotlin Flow directly, so all KMP
//  interop goes through NestedAppleHelper callbacks (same pattern as
//  QuickNoteMenuState). Tree math (flatten, zoom, breadcrumbs) runs locally
//  in Swift over tree.rootNodes; mutations go through the helper, Room is
//  the source of truth, and the tree Flow re-emits — which is also what
//  keeps Android and macOS in sync.
//

import SwiftUI
import Combine
import AppKit
import Shared
import UniformTypeIdentifiers

/// Outline display filter. Named to avoid clashing with the shared
/// Kotlin `NestedDisplayType` (Android filter state) in the Shared module.
enum NestedDisplayFilter {
    case all
    case working
}

/// Search can keep the outline intact and highlight matches, or filter it
/// down to the matching branches (the pre-existing behavior).
enum NestedSearchMode: String {
    case highlight
    case filter
}

/// Search overlay for one row. `isCurrent` drives the stronger highlight for
/// the match reached with Return / Shift+Return.
struct NestedSearchHighlight: Equatable {
    let query: String
    var isCurrent: Bool
}

/// One row in the Go-to palette result list.
struct NestedGoToResult: Identifiable, Equatable {
    let id: String
    let title: String
    /// Ancestor breadcrumb, empty for a root.
    let path: String
}

/// Tab shown in the trailing inspector pane. Persisted as its raw value.
enum NestedInspectorTab: String {
    case details
    case note
}

/// One-tap date window for the outline filter and the date editors.
/// `name` matches the shared Kotlin `NestedDatePreset` enum case; the bridge
/// resolves it to epoch days so both platforms agree on calendar boundaries.
struct NestedDatePresetOption: Identifiable, Equatable {
    let name: String
    let label: String
    let icon: String
    var id: String { name }
}

let nestedDatePresetOptions: [NestedDatePresetOption] = [
    NestedDatePresetOption(name: "Today", label: "Today", icon: "sun.max"),
    NestedDatePresetOption(name: "Yesterday", label: "Yesterday", icon: "arrow.uturn.backward"),
    NestedDatePresetOption(name: "Tomorrow", label: "Tomorrow", icon: "sunrise"),
    NestedDatePresetOption(name: "ThisWeek", label: "This week", icon: "calendar"),
    NestedDatePresetOption(name: "NextWeek", label: "Next week", icon: "calendar.badge.plus"),
    NestedDatePresetOption(name: "ThisMonth", label: "This month", icon: "calendar.circle"),
    NestedDatePresetOption(name: "NextMonth", label: "Next month", icon: "calendar.badge.plus"),
]

/// Rolling attention windows mirror `NestedRollingPreset` in Kotlin. They are
/// not calendar periods, so they have no previous/next navigation.
let nestedRollingPresetOptions: [NestedDatePresetOption] = [
    NestedDatePresetOption(name: "Last7Days", label: "Last 7 days", icon: "clock.arrow.circlepath"),
    NestedDatePresetOption(name: "Next7Days", label: "Next 7 days", icon: "clock.arrow.circlepath"),
    NestedDatePresetOption(name: "Last30Days", label: "Last 30 days", icon: "clock.arrow.circlepath"),
    NestedDatePresetOption(name: "Overdue", label: "Overdue", icon: "exclamationmark.circle"),
]

/// Active outline date criterion. Calendar focus is navigable; rolling
/// windows slide with the clock. One value keeps the two modes exclusive.
enum NestedDateFilterKind: Equatable {
    case calendar(String)
    case rolling(String)
}

/// One visible outline row: node + indent depth.
struct NestedRow: Identifiable, Equatable {
    let id: String
    /// Position in `visibleRows`; Focus Selection uses the contiguous
    /// pre-order range of the selection branch, Today Focus uses the marked
    /// subtree ranges.
    let index: Int
    let depth: Int
    /// Palette overrides owned by ancestor spines, indexed by their depth.
    let ancestorGuideColors: [NestedColorToken?]
    /// Stroke styles owned by ancestor spines, indexed by their depth.
    let ancestorGuideStyles: [NestedGuideStyle]
    let node: NestedItemNode
    /// Self or any ancestor checked (Android `isInCheckedBranch` parity).
    let isInCheckedBranch: Bool
    /// Kept only as ancestor scaffolding for a filtered match.
    var isContext: Bool = false
    /// Summary is prepared when the tree changes, rather than crossing the
    /// Kotlin bridge during every SwiftUI row update.
    let summary: NestedMetricSummary?
    /// Equatable rendering key for the summary. Parent summaries may change
    /// when a descendant changes without altering the parent's item timestamp.
    let summaryRenderKey: String
    /// Preset + explicit formatting resolved once when the row snapshot is
    /// built, so SwiftUI bodies do not re-run `resolveVisuals()` per property.
    let visuals: EffectiveRowVisuals
    /// Ordinal to draw in the guide slot, or nil for a dot. An explicit guide
    /// emoji still wins, so the row resolves this once instead of per draw.
    let numberText: String?
    /// Search overlay, nil for rows that do not contain the query.
    var searchHighlight: NestedSearchHighlight? = nil

    static func == (lhs: NestedRow, rhs: NestedRow) -> Bool {
        lhs.id == rhs.id
            && lhs.depth == rhs.depth
            && lhs.ancestorGuideColors == rhs.ancestorGuideColors
            && lhs.ancestorGuideStyles == rhs.ancestorGuideStyles
            && lhs.isInCheckedBranch == rhs.isInCheckedBranch
            && lhs.isContext == rhs.isContext
            && lhs.summaryRenderKey == rhs.summaryRenderKey
            && lhs.numberText == rhs.numberText
            && lhs.searchHighlight == rhs.searchHighlight
            && lhs.node.item.collapsed == rhs.node.item.collapsed
            && lhs.node.item.updatedAtMillis == rhs.node.item.updatedAtMillis
    }
}

/// Render-time emphasis tier for the transient focus-selection mode.
enum NestedFocusTier: Equatable {
    case none
    case focused
    case path
    case outside
}

/// Snapshot of the Focus Selection branch's pre-order range plus its ancestor
/// path. Computed once per selection/filter change; rows only do an O(1) check.
struct NestedFocusSnapshot: Equatable {
    var range: ClosedRange<Int>? = nil
    var ancestorIds: Set<String> = []

    static let inactive = NestedFocusSnapshot()

    func tier(for row: NestedRow) -> NestedFocusTier {
        guard let range else { return .none }
        if range.contains(row.index) { return .focused }
        if ancestorIds.contains(row.id) { return .path }
        return .outside
    }
}

/// Effective selection branch: the root row, its contiguous pre-order range,
/// and the guide column that carries its spine. Resolving this once lets rows
/// check membership in O(1) instead of walking ancestors one by one.
struct NestedSelectionBranch: Equatable {
    let rootId: String
    let range: ClosedRange<Int>
    let depth: Int
}

/// Draft for the inline "new item" row.
struct NestedDraft: Equatable {
    /// Anchor row id below which the draft sits; blank inserts at root head.
    var anchorId: String = ""
    /// Parent id; blank means document root.
    var parentId: String = ""
    var depth: Int = 0
    var text: String = ""
}

/// Active drop target resolution for outline drag & drop.
struct NestedDropTarget: Equatable {
    let parentId: String?
    let index: Int
    let displayRowId: String
    let below: Bool
    let depth: Int
}

private let noDate = Int32.min

/// Epoch days (LocalDate.toEpochDays()) <-> Foundation Date.
func nestedDate(fromEpochDays days: Int64) -> Date {
    Date(timeIntervalSince1970: Double(days) * 86400.0)
}

func nestedEpochDays(from date: Date) -> Int64 {
    Int64((date.timeIntervalSince1970 / 86400.0).rounded(.down))
}

/// UserDefaults-backed Today Focus marks, scoped to one local day. Shared by
/// the editor and the menu-bar focus panel so both read the same set.
enum NestedTodayFocusStore {
    private static let idsKey = "nested.todayFocusIds"
    private static let epochDayKey = "nested.todayFocusDay"

    private static var todayEpochDay: Int {
        Int(nestedEpochDays(from: Date()))
    }

    /// Marks stored for today. A stale day clears the ids and re-stamps the
    /// store, so a later launch cannot resurrect yesterday's marks.
    static func loadToday() -> Set<String> {
        let defaults = UserDefaults.standard
        let storedDay = (defaults.object(forKey: epochDayKey) as? NSNumber)?.intValue
        guard storedDay == todayEpochDay else {
            defaults.removeObject(forKey: idsKey)
            defaults.set(todayEpochDay, forKey: epochDayKey)
            return []
        }
        return Set(defaults.stringArray(forKey: idsKey) ?? [])
    }

    static func save(_ ids: Set<String>) {
        let defaults = UserDefaults.standard
        if ids.isEmpty {
            defaults.removeObject(forKey: idsKey)
        } else {
            defaults.set(ids.sorted(), forKey: idsKey)
        }
        defaults.set(todayEpochDay, forKey: epochDayKey)
    }

    /// True when the stored day matches today; no writes.
    static var isStoredForToday: Bool {
        (UserDefaults.standard.object(forKey: epochDayKey) as? NSNumber)?.intValue == todayEpochDay
    }
}

@MainActor
final class NestedEditorState: ObservableObject {
    @Published var documents: [NestedDocument] = []
    @Published var availableTags: [TagItem] = []
    @Published var tree: NestedDocumentTree?
    @Published var selectedDocId: String = ""
    @Published var zoomPath: [String] = [] {
        didSet { recomputeVisibleRows() }
    }
    @Published var selectedId: String? = nil {
        didSet { recomputeSelectionFocus() }
    }
    /// Transient view mode: dim everything outside the selection branch.
    /// Not persisted; resets with the editor's lifetime.
    @Published var focusSelectionEnabled: Bool = false {
        didSet { recomputeFocusSnapshot() }
    }
    /// Today Focus: item ids shared by all documents, persisted per day.
    /// Non-empty = wash the marked subtrees; the set also force-includes
    /// those subtrees in Working mode.
    @Published var todayFocusIds: Set<String> = [] {
        didSet {
            guard !isLoadingTodayFocus else { return }
            persistTodayFocus()
            // Both the wash and the Today Focus filter read this set. Rebuild
            // unconditionally so a clear + add cannot leave visibleRows (and
            // therefore the first filter enable) on a stale projection.
            recomputeVisibleRows()
        }
    }
    /// True while `loadTodayFocus()` is restoring stored ids in init.
    private var isLoadingTodayFocus = false
    /// Effective selection branch: selected node, or its visible parent for a
    /// leaf. Drives both focus scope and the selection spine.
    @Published private(set) var selectionBranch: NestedSelectionBranch? = nil
    /// Pre-order ranges of the Today Focus subtrees, resolved against
    /// `visibleRows` so the wash follows collapse, zoom, and filters.
    @Published private(set) var todayFocusRanges: [ClosedRange<Int>] = []
    /// Derived pre-order range + ancestor path for Focus Selection.
    @Published private(set) var focusSnapshot: NestedFocusSnapshot = .inactive
    @Published var displayType: NestedDisplayFilter = .all {
        didSet {
            UserDefaults.standard.set(displayType == .working ? "working" : "all", forKey: "nested.displayType")
            recomputeVisibleRows()
        }
    }
    /// Restricts the outline to Today Focus subtrees (plus ancestor context).
    @Published var todayFocusOnly: Bool = false {
        didSet {
            // Defensive: if the in-memory set was lost while marks are still
            // persisted for today, recover before building the projection.
            if todayFocusOnly, todayFocusIds.isEmpty {
                let stored = NestedTodayFocusStore.loadToday()
                if !stored.isEmpty {
                    isLoadingTodayFocus = true
                    todayFocusIds = stored
                    isLoadingTodayFocus = false
                }
            }
            recomputeVisibleRows()
            guard todayFocusOnly else { return }
            // A Menu Toggle can commit while SwiftUI is still dismissing the
            // menu. Re-run once on the next turn so the projection sees the
            // final Today Focus set instead of a stale snapshot.
            DispatchQueue.main.async { [weak self] in
                guard let self, self.todayFocusOnly else { return }
                self.recomputeVisibleRows()
            }
        }
    }
    /// Inclusive priority floor stacked on top of the display scope; nil = any.
    @Published var priorityFilter: TaskPriority? = nil {
        didSet { recomputeVisibleRows() }
    }
    /// Active calendar focus or rolling window; nil = any date. Transient
    /// view state, same lifetime as the search query; never persisted.
    @Published var dateFilter: NestedDateFilterKind? = nil {
        didSet { recomputeVisibleRows() }
    }
    /// Max lines of the note preview drawn under an outline row.
    /// 0 shows the note icon only, -1 is unlimited; persisted like `displayType`.
    @Published var noteLineLimit: Int = 5 {
        didSet { UserDefaults.standard.set(noteLineLimit, forKey: "nested.noteLineLimit") }
    }
    /// Search behavior: highlight matches in place (default) or filter the
    /// outline. Persisted so the choice survives relaunches.
    @Published var searchMode: NestedSearchMode = .highlight {
        didSet {
            guard oldValue != searchMode else { return }
            UserDefaults.standard.set(searchMode.rawValue, forKey: "nested.searchMode")
            currentSearchMatchIndex = -1
            searchRevealId = nil
            recomputeVisibleRows()
        }
    }
    @Published var searchQuery: String = "" {
        didSet {
            if searchQuery.isEmpty {
                // Clearing restores the full outline immediately; typing
                // debounces below so fast input doesn't re-search per keystroke.
                searchTask?.cancel()
                appliedQuery = ""
            } else {
                debounceSearch()
            }
        }
    }
    /// Debounced mirror of searchQuery; the outline filters/highlights on this.
    @Published private(set) var appliedQuery: String = "" {
        didSet {
            guard oldValue != appliedQuery else { return }
            currentSearchMatchIndex = -1
            searchRevealId = nil
            if searchMode == .highlight {
                refreshSearchHighlights()
            } else {
                recomputeVisibleRows()
            }
        }
    }
    /// Matching row ids in document order, including collapsed descendants.
    @Published private(set) var searchMatchIds: [String] = []
    /// Index into `searchMatchIds`; -1 means the user has not jumped yet.
    @Published private(set) var currentSearchMatchIndex: Int = -1
    /// Row the next match jump should scroll to once it becomes visible.
    @Published private(set) var searchRevealId: String? = nil
    /// Bumped when a pending reveal becomes visible; the outline view scrolls.
    @Published private(set) var searchRevealToken: Int = 0
    /// Command-palette state. `goToQuery` is public for the palette field.
    @Published private(set) var isGoToOpen = false
    @Published var goToQuery: String = "" {
        didSet { if isGoToOpen { scheduleGoToSearch() } }
    }
    @Published private(set) var goToResults: [NestedGoToResult] = []
    @Published private(set) var goToSelectedIndex: Int = -1
    @Published private(set) var goToIsSearching = false
    private var goToPreviousSelectionId: String?
    private var goToResultsQuery: String = ""
    /// Filtered tree roots used by the Highlight fast path, refreshed whenever
    /// the visible rows are rebuilt.
    private var currentFilteredRoots: [NestedItemNode] = []
    /// Rendered title text per item, reused across queries. Keyed by the item
    /// timestamp so a text edit invalidates its entry.
    private var searchTextCache: [String: (updatedAt: Int64, text: String)] = [:]
    private var searchTask: Task<Void, Never>?
    private var goToTask: Task<Void, Never>?
    @Published var editingId: String? = nil
    @Published var draft: NestedDraft? = nil
    @Published var showDeleteConfirm = false
    @Published var showNoteSheet = false
    @Published var showDetailsSheet = false
    /// Sidebar visibility; persisted so the window restores its layout.
    @Published var showSidebar = true {
        didSet { UserDefaults.standard.set(showSidebar, forKey: "nested.showSidebar") }
    }
    /// Trailing inspector visibility; persisted. Independent of the
    /// note/details sheets, which remain available as a legacy path.
    @Published var showInspector = true {
        didSet { UserDefaults.standard.set(showInspector, forKey: "nested.showInspector") }
    }
    /// Active inspector tab (details/metrics vs note); persisted.
    @Published var inspectorTab: NestedInspectorTab = .details {
        didSet { UserDefaults.standard.set(inspectorTab.rawValue, forKey: "nested.inspectorTab") }
    }
    @Published var lastError: String? = nil
    @Published var draggedId: String? = nil
    @Published var dropTarget: NestedDropTarget? = nil

    private func aboveRow(for target: NestedDropTarget) -> NestedRow? {
        guard let idx = visibleRows.firstIndex(where: { $0.id == target.displayRowId }) else { return nil }
        return target.below ? visibleRows[idx] : (idx > 0 ? visibleRows[idx - 1] : nil)
    }

    /// Human-readable destination for the drop line, e.g.
    /// `As child of “Foo”`, `In “Bar”`, or `At top level`. Names the parent
    /// that depth alone cannot distinguish.
    var dropTargetLabel: String? {
        guard let t = dropTarget else { return nil }
        if visibleRows.firstIndex(where: { $0.id == t.displayRowId }) == nil { return "Drop here" }
        let above = aboveRow(for: t)
        if let pid = t.parentId, !pid.isEmpty {
            let trimmed = (indexById[pid]?.item.text ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            let display = trimmed.isEmpty ? "Untitled item" : (trimmed.count > 30 ? String(trimmed.prefix(30)) + "…" : trimmed)
            return above?.node.item.id == pid ? "As child of “\(display)”" : "In “\(display)”"
        }
        return "At top level"
    }

    /// Hint shown beside the label when the gap could still nest deeper.
    var dropTargetHint: String? {
        guard let t = dropTarget,
              !NSEvent.modifierFlags.contains(.option),
              let ab = aboveRow(for: t) else { return nil }
        return ab.depth + 1 > t.depth ? "Hold ⌥ to nest" : nil
    }
    @Published var docDropTargetId: String? = nil
    @Published var docDropBelow: Bool = false
    @Published private(set) var visibleRows: [NestedRow] = []
    @Published private(set) var hasCollapsibleItems = false
    @Published var toastMessage: String? = nil
    /// True while the shared in-memory subtree clipboard has content.
    @Published var hasSubtreeClipboard = false
    /// True while the shared in-memory style clipboard has content.
    @Published var hasStyleClipboard = false
    /// Locally persisted subtree templates, sorted by display name.
    @Published private(set) var templates: [NestedTemplate] = []

    private let helper: NestedAppleHelper
    private let templateStore = NestedTemplateStore()
    private var docsSub: NestedAppleSubscription?
    private var tagsSub: NestedAppleSubscription?
    private var treeSub: NestedAppleSubscription?
    private var hostWindow: NSWindow?
    private var tabMonitor: Any?
    /// Rebuilds preset windows after midnight so a "Today" filter does not
    /// silently keep showing yesterday.
    private var dayChangeObserver: NSObjectProtocol?
    /// Rebuilt once per tree emission instead of for every render and action.
    private var nodeIndex: [String: NestedItemNode] = [:]

    init() {
        NestedAppleBridge.shared.ensureKoin()
        helper = NestedAppleBridge.shared.helper()
        hasSubtreeClipboard = helper.canPasteSubtree()
        hasStyleClipboard = helper.canPasteStyle()
        if UserDefaults.standard.string(forKey: "nested.displayType") == "working" {
            displayType = .working
        }
        if let raw = UserDefaults.standard.string(forKey: "nested.searchMode"),
           let mode = NestedSearchMode(rawValue: raw) {
            searchMode = mode
        }
        if let v = UserDefaults.standard.object(forKey: "nested.noteLineLimit") as? Int {
            noteLineLimit = max(-1, min(50, v))
        }
        // This build repurposes 0 as "None"; it used to mean "Unlimited".
        // Translate a stored 0 once, then mark the scale so a deliberate None
        // is not mistaken for the old value on later launches.
        let noteLineScaleKey = "nested.noteLineLimitScale"
        if UserDefaults.standard.integer(forKey: noteLineScaleKey) == 0 {
            if noteLineLimit == 0 { noteLineLimit = -1 }
            UserDefaults.standard.set(1, forKey: noteLineScaleKey)
        }
        if let v = UserDefaults.standard.object(forKey: "nested.showSidebar") as? Bool {
            showSidebar = v
        }
        if let v = UserDefaults.standard.object(forKey: "nested.showInspector") as? Bool {
            showInspector = v
        }
        if let raw = UserDefaults.standard.string(forKey: "nested.inspectorTab"),
           let tab = NestedInspectorTab(rawValue: raw) {
            inspectorTab = tab
        }
        templates = templateStore.load().sorted {
            $0.name.localizedStandardCompare($1.name) == .orderedAscending
        }
        loadTodayFocus()
    }

    func start() {
        if docsSub == nil {
            docsSub = helper.observeDocumentList { [weak self] docs in
                DispatchQueue.main.async {
                    self?.documents = docs
                    // Auto-select last opened doc, else first.
                    if let self, self.selectedDocId.isEmpty, let first = docs.first {
                        let saved = UserDefaults.standard.string(forKey: "nested.lastDoc")
                        let target = saved.flatMap { id in docs.first(where: { $0.id == id }) } ?? first
                        self.openDocument(id: target.id)
                    } else if let self, !docs.contains(where: { $0.id == self.selectedDocId }) {
                        self.closeDocument()
                    }
                }
            }
        }
        if tagsSub == nil {
            tagsSub = helper.observeTagList { [weak self] tags in
                DispatchQueue.main.async { self?.availableTags = tags }
            }
        }
        if dayChangeObserver == nil {
            dayChangeObserver = NotificationCenter.default.addObserver(
                forName: .NSCalendarDayChanged,
                object: nil,
                queue: .main
            ) { [weak self] _ in
                MainActor.assumeIsolated {
                    self?.resetTodayFocusIfNeeded()
                    self?.recomputeVisibleRows()
                }
            }
        }
        // A menu-bar row tapped before this window existed leaves a request
        // behind; consume it now that the editor is alive.
        if let pending = NestedNavigation.shared.consumePending() {
            openDocument(id: pending)
        }
    }

    func stop() {
        docsSub?.cancel(); docsSub = nil
        tagsSub?.cancel(); tagsSub = nil
        treeSub?.cancel(); treeSub = nil
        if let dayChangeObserver {
            NotificationCenter.default.removeObserver(dayChangeObserver)
            self.dayChangeObserver = nil
        }
        detachWindow()
    }

    // MARK: - Tab key monitor (Shift+Tab reliability)

    /// AppKit focus navigation can swallow Shift+Tab before SwiftUI's
    /// onKeyPress sees it, so nav-mode Tab is intercepted here at the
    /// NSEvent level. Edit/draft Tabs keep flowing to the SwiftUI field
    /// handlers, which own the in-progress text.
    func attachWindow(_ window: NSWindow?) {
        if hostWindow === window { return }
        detachWindow()
        hostWindow = window
        guard window != nil else { return }
        tabMonitor = NSEvent.addLocalMonitorForEvents(matching: [.keyDown, .leftMouseUp]) { [weak self] event in
            guard let self else { return event }

            // Mouse-up is handled even when `event.window != hostWindow`
            // (or nil): a drag released outside the window (desktop,
            // title bar) never satisfies the window check, so the
            // cancelled-drag sweep below would never run and `draggedId`
            // / `dropTarget` would strand the dimmed row + indicator.
            if event.type == .leftMouseUp {
                // Previously this cleared `draggedId/dropTarget` synchronously
                // on mouse-up, racing `DropDelegate.performDrop`, which
                // parses the drag payload asynchronously *after* the same
                // mouse-up. Depending on AppKit vs SwiftUI ordering, the
                // clear could run before or after the drop computed its
                // target — the "sometimes doesn't move" flake. Drop
                // handling now resolves fresh and owns cleanup, so only
                // sweep cancelled drags, and only if the handling that ran
                // since (performDrop/executeDrop) didn't already clear or
                // replace them.
                let oldDragged = self.draggedId
                let oldTarget = self.dropTarget
                let oldDocTarget = self.docDropTargetId
                if oldDragged != nil || oldTarget != nil || oldDocTarget != nil {
                    DispatchQueue.main.async { [weak self] in
                        MainActor.assumeIsolated { [weak self] in
                            guard let self else { return }
                            if self.draggedId == oldDragged {
                                self.draggedId = nil
                            }
                            if self.dropTarget == oldTarget {
                                self.dropTarget = nil
                            }
                            if self.docDropTargetId == oldDocTarget {
                                self.clearDocDropTarget()
                            }
                        }
                    }
                }
                return event
            }

            guard let window = self.hostWindow,
                  event.window == window,
                  window.attachedSheet == nil,
                  event.keyCode == 48, // Tab
                  !(window.firstResponder is NSText)
            else { return event }
            let handled = MainActor.assumeIsolated { self.handleTabKey(shift: event.modifierFlags.contains(.shift)) }
            return handled ? nil : event
        }
    }

    func detachWindow() {
        if let m = tabMonitor { NSEvent.removeMonitor(m); tabMonitor = nil }
        hostWindow = nil
    }

    private func handleTabKey(shift: Bool) -> Bool {
        guard editingId == nil, draft == nil, selectedId != nil else { return false }
        if shift { outdentSelected() } else { indentSelected() }
        return true
    }

    // MARK: - Panes (sidebar / inspector)

    func toggleSidebar() { showSidebar.toggle() }

    func toggleInspector() { showInspector.toggle() }

    /// Selected node's item, or nil when nothing/stale is selected.
    var selectedItem: NestedListItem? {
        guard let id = selectedId else { return nil }
        return indexById[id]?.item
    }

    // MARK: - Documents

    var selectedDocument: NestedDocument? {
        documents.first(where: { $0.id == selectedDocId })
    }

    func openDocument(id: String) {
        if selectedDocId == id, tree != nil { return }
        treeSub?.cancel()
        clearTree()
        zoomPath = []
        selectedId = nil
        editingId = nil
        draft = nil
        selectedDocId = id
        UserDefaults.standard.set(id, forKey: "nested.lastDoc")
        treeSub = helper.observeDocumentTree(documentId: id) { [weak self] tree in
            DispatchQueue.main.async { self?.replaceTree(tree) }
        }
    }

    func closeDocument() {
        treeSub?.cancel(); treeSub = nil
        clearTree()
        selectedDocId = ""
        zoomPath = []
        selectedId = nil
        editingId = nil
        draft = nil
    }

    func createDocument(title: String) {
        helper.createDocument(title: title) { [weak self] newId in
            DispatchQueue.main.async {
                if !newId.isEmpty { self?.openDocument(id: newId) }
            }
        }
    }

    /// Sidebar drag-drop: move the dragged document above (`below` false)
    /// or below the target row, then persist the order. Skips when the
    /// result matches the current order (self-drops, no-op moves), so no
    /// redundant sync churn. Unknown ids are ignored.
    func moveDocument(draggedId: String, onto targetId: String, below: Bool) {
        var ids = documents.map { $0.id }.filter { $0 != draggedId }
        guard ids.count != documents.count,
              targetId != draggedId,
              let idx = ids.firstIndex(of: targetId)
        else { return }
        ids.insert(draggedId, at: below ? idx + 1 : idx)
        guard ids != documents.map({ $0.id }) else { return }
        helper.reorderDocuments(documentIds: ids)
    }

    func clearDocDropTarget() {
        docDropTargetId = nil
        docDropBelow = false
    }

    /// Hover highlight with same-value guard: dropEntered fires on every
    /// pointer movement, and republishing identical values rebuilds the
    /// list mid-drag (flicker, wedged sessions, stuck highlight).
    func showDocDropTarget(id: String, below: Bool) {
        if docDropTargetId == id && docDropBelow == below { return }
        docDropTargetId = id
        docDropBelow = below
    }

    func renameDocument(id: String, title: String) {
        helper.renameDocument(documentId: id, title: title)
    }

    func deleteDocument(id: String) {
        helper.removeDocument(documentId: id)
    }

    // MARK: - Tree traversal (local; mirrors flattenVisibleNodes)

    private func findNode(_ id: String, in nodes: [NestedItemNode]) -> NestedItemNode? {
        for node in nodes {
            if node.item.id == id { return node }
            if let found = findNode(id, in: node.children) { return found }
        }
        return nil
    }

    /// Chain from a root down to id (for breadcrumbs), or nil.
    func chain(to id: String) -> [NestedItemNode]? {
        guard let tree else { return nil }
        return chain(to: id, in: tree.rootNodes)
    }

    private func chain(to id: String, in nodes: [NestedItemNode]) -> [NestedItemNode]? {
        for node in nodes {
            if node.item.id == id { return [node] }
            if let sub = chain(to: id, in: node.children) { return [node] + sub }
        }
        return nil
    }

    private func debounceSearch() {
        searchTask?.cancel()
        searchTask = Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: 150_000_000)
            guard !Task.isCancelled, let self else { return }
            self.appliedQuery = self.searchQuery
        }
    }

    private func recomputeVisibleRows() {
        guard let tree else {
            visibleRows = []
            currentFilteredRoots = []
            if !searchMatchIds.isEmpty { searchMatchIds = [] }
            if currentSearchMatchIndex != -1 { currentSearchMatchIndex = -1 }
            if searchRevealId != nil { searchRevealId = nil }
            recomputeSelectionFocus()
            recomputeTodayFocusRanges()
            return
        }
        let zoomRoots: [NestedItemNode]
        if let zid = zoomPath.last, let focused = nodeIndex[zid] {
            zoomRoots = [focused]
        } else {
            zoomRoots = tree.rootNodes
        }
        // Reuse the shared outline projection (text query + Working filter:
        // priority / due date / countdown metric + ancestor context) instead
        // of reimplementing it. Runs on the debounced query (see searchQuery).
        let query = appliedQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        let todayEpochDays = Int32(nestedEpochDays(from: Date()))
        let dateWindow: NestedAppleDateWindow? = {
            guard let filter = dateFilter else { return nil }
            switch filter {
            case .calendar(let name):
                return NestedAppleBridge.shared.datePresetWindow(
                    presetName: name,
                    todayEpochDays: todayEpochDays
                )
            case .rolling(let name):
                return NestedAppleBridge.shared.rollingWindow(
                    presetName: name,
                    todayEpochDays: todayEpochDays
                )
            }
        }()
        // Overdue has no closed window; it is an exclusive deadline cutoff.
        let overdueBeforeEpochDays: Int32 = {
            guard case .rolling(let name)? = dateFilter, name == "Overdue" else { return noDate }
            return todayEpochDays
        }()
        let hasDateFilter = dateFilter != nil
        let hasQuickFilter = todayFocusOnly || priorityFilter != nil
        // Highlight mode keeps the structure: only Filter mode feeds the query
        // into the shared projection.
        let filteringSearch = searchMode == .filter && !query.isEmpty
        let projection: NestedOutlineProjection? =
            (displayType == .working || filteringSearch || hasDateFilter || hasQuickFilter)
            ? NestedAppleBridge.shared.filterOutlineProjection(
                roots: zoomRoots,
                query: filteringSearch ? query : "",
                workingOnly: displayType == .working,
                windowStartEpochDays: dateWindow?.startEpochDays ?? noDate,
                windowEndEpochDays: dateWindow?.endEpochDays ?? noDate,
                overdueBeforeEpochDays: overdueBeforeEpochDays,
                todayEpochDays: todayEpochDays,
                todayFocusIds: Array(todayFocusIds),
                minPriorityName: priorityFilter?.name,
                todayFocusOnly: todayFocusOnly
            )
            : nil
        let contextIds = Set(projection?.contextIds ?? [])
        let roots: [NestedItemNode] = projection?.roots ?? zoomRoots
        currentFilteredRoots = roots

        // Matches are collected over the filtered tree (including collapsed
        // descendants) so Return/Shift+Return can reveal hidden matches.
        let matches = searchMatches(in: roots, query: query)
        if searchMatchIds != matches {
            searchMatchIds = matches
        }
        if matches.isEmpty {
            if currentSearchMatchIndex != -1 { currentSearchMatchIndex = -1 }
        } else if currentSearchMatchIndex >= matches.count {
            currentSearchMatchIndex = matches.count - 1
        }
        let currentMatchId: String? = {
            guard currentSearchMatchIndex >= 0, currentSearchMatchIndex < matches.count else { return nil }
            return matches[currentSearchMatchIndex]
        }()
        let matchedIds = matches.isEmpty ? Set<String>() : Set(matches)
        let highlightQuery = query.isEmpty ? nil : query

        var out: [NestedRow] = []
        var stack = roots.reversed().map { ($0, 0, false, [NestedColorToken?](), [NestedGuideStyle]()) }
        while let (node, depth, ancestorChecked, ancestorGuideColors, ancestorGuideStyles) = stack.popLast() {
            let inCheckedBranch = ancestorChecked || node.item.checked
            let summary = helper.summaryFor(tree: tree, itemId: node.item.id)
            let numberingStyle = node.item.parentId.flatMap { nodeIndex[$0]?.item.numberingStyle }
                ?? tree.document.numberingStyle
            let numberText: String? = (node.item.guideDot == nil && numberingStyle != NestedNumberingStyle.none)
                ? NestedModelsKt.formatNestedNumber(style: numberingStyle, ordinal: node.ordinal, ancestorOrdinals: tree.ancestorOrdinals(itemId: node.item.id))
                : nil
            let highlight: NestedSearchHighlight? = {
                guard let highlightQuery, matchedIds.contains(node.item.id) else { return nil }
                return NestedSearchHighlight(
                    query: highlightQuery,
                    isCurrent: node.item.id == currentMatchId
                )
            }()
            out.append(
                NestedRow(
                    id: node.item.id,
                    index: out.count,
                    depth: depth,
                    ancestorGuideColors: ancestorGuideColors,
                    ancestorGuideStyles: ancestorGuideStyles,
                    node: node,
                    isInCheckedBranch: inCheckedBranch,
                    isContext: contextIds.contains(node.item.id),
                    summary: summary,
                    summaryRenderKey: "\(summary.doneTaskCount)|\(summary.totalTaskCount)|\(summary.trackedMinutes)",
                    visuals: node.item.resolveVisuals(),
                    numberText: numberText,
                    searchHighlight: highlight
                )
            )
            if !node.item.collapsed {
                for child in node.children.reversed() {
                    stack.append((child, depth + 1, inCheckedBranch, ancestorGuideColors + [node.item.guideDotColor], ancestorGuideStyles + [node.item.guideStyle]))
                }
            }
        }
        visibleRows = out
        recomputeSelectionFocus()
        recomputeTodayFocusRanges()
        markSearchRevealIfVisible()
    }

    // MARK: - Search matches

    /// Fast path for typing in Highlight mode: the tree structure does not
    /// change, so update highlight flags on the existing rows instead of
    /// re-flattening the outline and rebuilding every summary.
    private func refreshSearchHighlights() {
        let query = appliedQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        let matches = searchMatches(in: currentFilteredRoots, query: query)
        if searchMatchIds != matches {
            searchMatchIds = matches
        }
        if matches.isEmpty {
            if currentSearchMatchIndex != -1 { currentSearchMatchIndex = -1 }
        } else if currentSearchMatchIndex >= matches.count {
            currentSearchMatchIndex = matches.count - 1
        }
        let currentMatchId: String? = {
            guard currentSearchMatchIndex >= 0, currentSearchMatchIndex < matches.count else { return nil }
            return matches[currentSearchMatchIndex]
        }()
        let matchedIds = matches.isEmpty ? Set<String>() : Set(matches)
        var rows = visibleRows
        var changed = false
        for index in rows.indices {
            let newHighlight: NestedSearchHighlight? = {
                guard !query.isEmpty, matchedIds.contains(rows[index].id) else { return nil }
                return NestedSearchHighlight(
                    query: query,
                    isCurrent: rows[index].id == currentMatchId
                )
            }()
            if rows[index].searchHighlight != newHighlight {
                rows[index].searchHighlight = newHighlight
                changed = true
            }
        }
        if changed { visibleRows = rows }
        markSearchRevealIfVisible()
    }

    /// Result rows for [query] in document order, including collapsed
    /// descendants. Titles only; matches rendered inline text so highlighted
    /// ranges line up with what the row shows.
    private func searchMatches(in roots: [NestedItemNode], query: String) -> [String] {
        guard !query.isEmpty else { return [] }
        var matches: [String] = []
        var stack: [NestedItemNode] = Array(roots.reversed())
        while let node = stack.popLast() {
            if itemMatchesSearch(node.item, query: query) {
                matches.append(node.item.id)
            }
            stack.append(contentsOf: node.children.reversed())
        }
        return matches
    }

    private func itemMatchesSearch(_ item: NestedListItem, query: String) -> Bool {
        let rendered = searchableText(for: item)
        guard !rendered.isEmpty else { return false }
        return rendered.range(of: query, options: [.caseInsensitive]) != nil
    }

    /// Rendered plain title, cached by item timestamp. Shared by search and
    /// the Go-to palette so both match the same text.
    private func searchableText(for item: NestedListItem) -> String {
        guard !item.text.isEmpty else { return "" }
        if let cached = searchTextCache[item.id], cached.updatedAt == item.updatedAtMillis {
            return cached.text
        }
        let rendered = String(renderInlineMarkdown(item.text).characters)
        searchTextCache[item.id] = (item.updatedAtMillis, rendered)
        return rendered
    }

    private func markSearchRevealIfVisible() {
        guard let id = searchRevealId,
              visibleRows.contains(where: { $0.id == id }) else { return }
        searchRevealToken &+= 1
    }

    func consumeSearchReveal() {
        searchRevealId = nil
    }

    /// Commit the debounced query immediately (Return in the search field).
    func commitSearchQuery() {
        searchTask?.cancel()
        let trimmed = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        if appliedQuery != trimmed {
            appliedQuery = trimmed
        }
    }

    /// Moves to the next/previous match, wrapping at the ends. The first jump
    /// from -1 goes to the first match (forward) or last match (backward).
    func advanceSearchMatch(forward: Bool) {
        // Buttons (unlike Return) do not otherwise flush the debounce.
        commitSearchQuery()
        let count = searchMatchIds.count
        guard count > 0 else { return }
        let next: Int
        if forward {
            next = currentSearchMatchIndex < 0 ? 0 : (currentSearchMatchIndex + 1) % count
        } else {
            next = currentSearchMatchIndex < 0 ? count - 1 : (currentSearchMatchIndex - 1 + count) % count
        }
        currentSearchMatchIndex = next
        let id = searchMatchIds[next]
        updateCurrentSearchHighlight(newId: id)
        helper.expandAncestors(documentId: selectedDocId, itemId: id)
        searchRevealId = id
        selectedId = id
        markSearchRevealIfVisible()
    }

    /// Jumping only moves the stronger highlight; a full row rebuild would
    /// rescan the tree for matches on every Return.
    private func updateCurrentSearchHighlight(newId: String) {
        var rows = visibleRows
        var changed = false
        for index in rows.indices {
            guard var highlight = rows[index].searchHighlight else { continue }
            let shouldBeCurrent = rows[index].id == newId
            if highlight.isCurrent != shouldBeCurrent {
                highlight.isCurrent = shouldBeCurrent
                rows[index].searchHighlight = highlight
                changed = true
            }
        }
        if changed { visibleRows = rows }
    }

    // MARK: - Go to

    func openGoTo() {
        guard !isGoToOpen else { return }
        // Commit an in-progress row edit/draft before taking focus.
        if editingId != nil { commitEditing() }
        if draft != nil { commitDraft(thenContinue: false) }
        goToPreviousSelectionId = selectedId
        goToTask?.cancel()
        goToQuery = ""
        goToResults = []
        goToResultsQuery = ""
        goToSelectedIndex = -1
        goToIsSearching = false
        isGoToOpen = true
    }

    func cancelGoTo() {
        guard isGoToOpen else { return }
        closeGoTo(commit: false)
    }

    func commitGoTo() {
        guard isGoToOpen else { return }
        flushGoToSearch()
        // Only an explicit ↑/↓ (or click) previews a result; Enter without a
        // selection does nothing.
        guard goToSelectedIndex >= 0, goToResults.indices.contains(goToSelectedIndex) else { return }
        closeGoTo(commit: true)
    }

    func moveGoToSelection(by delta: Int) {
        guard isGoToOpen else { return }
        flushGoToSearch()
        guard !goToResults.isEmpty else { return }
        let count = goToResults.count
        let next: Int
        if goToSelectedIndex < 0 {
            next = delta > 0 ? 0 : count - 1
        } else {
            next = (goToSelectedIndex + delta + count) % count
        }
        selectGoToResult(at: next)
    }

    func selectGoToResult(at index: Int) {
        guard goToResults.indices.contains(index) else { return }
        goToSelectedIndex = index
        previewGoToResult(goToResults[index])
    }

    private func closeGoTo(commit: Bool) {
        goToTask?.cancel()
        isGoToOpen = false
        goToQuery = ""
        goToResults = []
        goToResultsQuery = ""
        goToSelectedIndex = -1
        goToIsSearching = false
        if !commit {
            searchRevealId = nil
            selectedId = goToPreviousSelectionId
        }
        goToPreviousSelectionId = nil
    }

    /// Return/arrows can arrive before the debounce fires; resolve the current
    /// query immediately when needed.
    private func flushGoToSearch() {
        let query = goToQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !query.isEmpty, query != goToResultsQuery else { return }
        goToTask?.cancel()
        computeGoToResults(query: query)
    }

    private func scheduleGoToSearch() {
        goToTask?.cancel()
        // Typing never jumps by itself: drop any previous arrow preview and
        // return to the row selected before the palette opened.
        goToSelectedIndex = -1
        searchRevealId = nil
        if selectedId != goToPreviousSelectionId {
            selectedId = goToPreviousSelectionId
        }
        let query = goToQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !query.isEmpty else {
            goToResults = []
            goToResultsQuery = ""
            goToIsSearching = false
            return
        }
        goToIsSearching = true
        goToTask = Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: 120_000_000)
            guard !Task.isCancelled, let self, self.isGoToOpen else { return }
            self.computeGoToResults(query: query)
        }
    }

    private func computeGoToResults(query: String) {
        guard isGoToOpen else { return }
        goToIsSearching = false
        let queryLower = query.lowercased()
        struct Candidate {
            let result: NestedGoToResult
            let score: Int
            let order: Int
        }
        var candidates: [Candidate] = []
        var order = 0
        var stack: [(node: NestedItemNode, ancestors: [String])] =
            currentFilteredRoots.reversed().map { ($0, [String]()) }
        while let (node, ancestors) = stack.popLast() {
            let title = searchableText(for: node.item)
            if !title.isEmpty, let score = goToScore(title: title, queryLower: queryLower) {
                candidates.append(
                    Candidate(
                        result: NestedGoToResult(
                            id: node.item.id,
                            title: title,
                            path: ancestors.suffix(2).joined(separator: " › ")
                        ),
                        score: score,
                        order: order
                    )
                )
            }
            order += 1
            let path = ancestors + [title.isEmpty ? "Untitled item" : title]
            for child in node.children.reversed() {
                stack.append((child, path))
            }
        }
        candidates.sort {
            $0.score != $1.score ? $0.score < $1.score : $0.order < $1.order
        }
        let results = Array(candidates.prefix(50).map(\.result))
        goToResultsQuery = query
        if goToResults != results { goToResults = results }
        goToSelectedIndex = -1
        if results.isEmpty {
            searchRevealId = nil
        }
    }

    private func goToScore(title: String, queryLower: String) -> Int? {
        let lower = title.lowercased()
        if lower == queryLower { return 0 }
        if lower.hasPrefix(queryLower) { return 1 }
        let startsWord = lower
            .split(whereSeparator: { !$0.isLetter && !$0.isNumber })
            .contains { $0.hasPrefix(queryLower) }
        if startsWord { return 2 }
        if lower.contains(queryLower) { return 3 }
        return nil
    }

    private func previewGoToResult(_ result: NestedGoToResult) {
        selectedId = result.id
        helper.expandAncestors(documentId: selectedDocId, itemId: result.id)
        searchRevealId = result.id
        markSearchRevealIfVisible()
    }

    /// Keep the selection branch and Focus Selection snapshot in sync. The
    /// branch also drives the spine, so it updates even when focus mode is off.
    private func recomputeSelectionFocus() {
        recomputeSelectionBranch()
        recomputeFocusSnapshot()
    }

    /// A selected parent is its own branch root; a leaf promotes to its
    /// visible parent so focus and the selection spine keep the sibling
    /// branch in context. If the parent is filtered out or hidden, the leaf
    /// stays root. A root outside the current projection yields no branch, so
    /// focus suspends until it is visible again.
    private func recomputeSelectionBranch() {
        guard let selectedId, let selected = nodeIndex[selectedId] else {
            setSelectionBranch(nil)
            return
        }
        let rootId: String
        if !selected.hasChildren,
           let parentId = selected.item.parentId,
           !parentId.isEmpty,
           visibleRows.contains(where: { $0.id == parentId }) {
            rootId = parentId
        } else {
            rootId = selectedId
        }
        guard let start = visibleRows.firstIndex(where: { $0.id == rootId }) else {
            setSelectionBranch(nil)
            return
        }
        let depth = visibleRows[start].depth
        var end = start
        while end + 1 < visibleRows.count, visibleRows[end + 1].depth > depth {
            end += 1
        }
        setSelectionBranch(
            NestedSelectionBranch(rootId: rootId, range: start...end, depth: depth)
        )
    }

    private func setSelectionBranch(_ branch: NestedSelectionBranch?) {
        if selectionBranch != branch {
            selectionBranch = branch
        }
    }

    /// Focus Selection is a render-time overlay on `visibleRows`: filters,
    /// Working Mode, zoom, and collapse have already shaped the list. A branch
    /// hidden by the projection is nil, so focus suspends until it is visible
    /// again; no filter state is touched.
    private func recomputeFocusSnapshot() {
        guard focusSelectionEnabled, let branch = selectionBranch else {
            if focusSnapshot != .inactive {
                focusSnapshot = .inactive
            }
            return
        }
        var ancestors: Set<String> = []
        var cursor: String? = nodeIndex[branch.rootId]?.item.parentId
        while let id = cursor, !id.isEmpty, ancestors.insert(id).inserted {
            cursor = nodeIndex[id]?.item.parentId
        }
        let snapshot = NestedFocusSnapshot(range: branch.range, ancestorIds: ancestors)
        if focusSnapshot != snapshot {
            focusSnapshot = snapshot
        }
    }

    /// Resolve Today Focus roots against the current projection for the wash
    /// band. Hidden roots drop out; the marks themselves stay persisted.
    private func recomputeTodayFocusRanges() {
        let ids = todayFocusIds.filter { nodeIndex[$0] != nil }
        guard !ids.isEmpty else {
            if !todayFocusRanges.isEmpty {
                todayFocusRanges = []
            }
            return
        }
        var starts: [(start: Int, end: Int)] = []
        for id in ids {
            guard let start = visibleRows.firstIndex(where: { $0.id == id }) else { continue }
            let depth = visibleRows[start].depth
            var end = start
            while end + 1 < visibleRows.count, visibleRows[end + 1].depth > depth {
                end += 1
            }
            starts.append((start, end))
        }
        // Sort so a nested mark (its range starts inside an ancestor's band)
        // does not create a second, overlapping band.
        starts.sort { $0.start < $1.start }
        var ranges: [ClosedRange<Int>] = []
        for candidate in starts {
            if let last = ranges.last, candidate.start <= last.upperBound { continue }
            ranges.append(candidate.start...candidate.end)
        }
        if todayFocusRanges != ranges {
            todayFocusRanges = ranges
        }
    }

    // MARK: - Today Focus

    func isTodayFocused(id: String) -> Bool {
        todayFocusIds.contains(id)
    }

    /// Adds/removes one row. Persisted and re-rendered by `todayFocusIds.didSet`.
    func toggleTodayFocus(id: String) {
        if todayFocusIds.contains(id) {
            todayFocusIds.remove(id)
        } else {
            todayFocusIds.insert(id)
        }
    }

    /// Clears every mark, which also turns the dimming and Working inclusion off.
    func clearTodayFocus() {
        guard !todayFocusIds.isEmpty else { return }
        todayFocusIds.removeAll()
    }

    /// Today Focus items present in the current document, in outline order.
    var todayFocusItems: [NestedListItem] {
        guard let tree, !todayFocusIds.isEmpty else { return [] }
        return tree.flatItems.filter { todayFocusIds.contains($0.id) }
    }

    /// Clears marks when the calendar day rolls over while the app is open.
    func resetTodayFocusIfNeeded() {
        guard !todayFocusIds.isEmpty, !NestedTodayFocusStore.isStoredForToday else { return }
        todayFocusIds.removeAll()
    }

    private func loadTodayFocus() {
        let ids = NestedTodayFocusStore.loadToday()
        isLoadingTodayFocus = true
        todayFocusIds = ids
        isLoadingTodayFocus = false
    }

    private func persistTodayFocus() {
        NestedTodayFocusStore.save(todayFocusIds)
    }

    var indexById: [String: NestedItemNode] {
        nodeIndex
    }

    private func replaceTree(_ newTree: NestedDocumentTree) {
        var map: [String: NestedItemNode] = [:]
        var stack: [NestedItemNode] = newTree.rootNodes
        while let node = stack.popLast() {
            map[node.item.id] = node
            stack.append(contentsOf: node.children)
        }
        nodeIndex = map
        hasCollapsibleItems = map.values.contains(where: { $0.hasChildren })
        tree = newTree
        recomputeVisibleRows()
    }

    private func clearTree() {
        // Focus Selection is per open document; switching or closing clears
        // it. Today Focus is shared across documents and survives switching.
        focusSelectionEnabled = false
        goToTask?.cancel()
        isGoToOpen = false
        goToQuery = ""
        goToResults = []
        goToResultsQuery = ""
        goToSelectedIndex = -1
        goToPreviousSelectionId = nil
        nodeIndex = [:]
        hasCollapsibleItems = false
        tree = nil
        searchTextCache.removeAll()
        recomputeVisibleRows()
    }

    func summary(for id: String) -> NestedMetricSummary? {
        guard let tree else { return nil }
        return helper.summaryFor(tree: tree, itemId: id)
    }

    // MARK: - Selection / editing

    func select(id: String) {
        if draft != nil { draft = nil }
        selectedId = (selectedId == id) ? nil : id
        editingId = nil
    }

    /// Selects a Today Focus row without toggling an existing selection; used
    /// by the Today Focus menu to jump to a marked row.
    func selectTodayFocusRow(id: String) {
        draft = nil
        editingId = nil
        selectedId = id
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

    /// In-progress edit text, mirrored synchronously from the field (plain
    /// var: no publish, no re-render, no view-update warning).
    var editingText: String = ""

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
            let depth = (self.visibleRows.first(where: { $0.id == id })?.depth ?? 0) + 1
            self.draft = NestedDraft(anchorId: anchor.item.id, parentId: id, depth: depth, text: "")
        }
    }

    func startAddSibling(of id: String) {
        // Same view-update deferral as startAddChild above.
        Task { @MainActor [weak self] in
            guard let self, let node = self.indexById[id] else { return }
            self.editingId = nil
            let depth = self.visibleRows.first(where: { $0.id == id })?.depth ?? 0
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
            DispatchQueue.main.async {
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

    private func moveSelectedToEdge(first: Bool) {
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
    private func selectedSiblingPosition() -> (parentId: String?, index: Int, count: Int)? {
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
    private func collapseScopeRoots() -> [String] {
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

    func resolveDropTarget(
        hoveredRow: NestedRow,
        isBelow: Bool,
        pointerX: CGFloat,
        draggedItemId: String?
    ) -> NestedDropTarget? {
        guard let dragged = draggedItemId ?? draggedId, !dragged.isEmpty else { return nil }
        guard let tree else { return nil }

        let rows = visibleRows
        // `hoveredRow.index` is already the position during a drag (the
        // tree doesn't move until release); fall back to a scan only if
        // the snapshot went stale mid-drag.
        let hoveredRowIdx: Int
        if rows.indices.contains(hoveredRow.index), rows[hoveredRow.index].id == hoveredRow.id {
            hoveredRowIdx = hoveredRow.index
        } else if let idx = rows.firstIndex(where: { $0.id == hoveredRow.id }) {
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
            let s = siblings(of: targetParentId).filter { $0.item.id != dragged }
            targetIndex = s.count
        } else if targetDepth == aboveRow!.depth {
            targetParentId = aboveRow!.node.item.parentId
            let s = siblings(of: targetParentId).filter { $0.item.id != dragged }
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
                let s = siblings(of: targetParentId).filter { $0.item.id != dragged }
                if let ancIdx = s.firstIndex(where: { $0.item.id == ancestor.id }) {
                    targetIndex = ancIdx + 1
                } else {
                    targetIndex = s.count
                }
            } else {
                targetParentId = nil
                let s = siblings(of: nil).filter { $0.item.id != dragged }
                targetIndex = s.count
            }
        }

        // Prevent dragging into self or own subtree
        if let pid = targetParentId, !pid.isEmpty {
            if pid == dragged || isDescendant(itemId: pid, of: dragged) {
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
        guard !selectedDocId.isEmpty, draggedId != target.parentId else {
            self.dropTarget = nil
            self.draggedId = nil
            return
        }
        let pid = target.parentId ?? ""
        if !pid.isEmpty && isDescendant(itemId: pid, of: draggedId) {
            self.dropTarget = nil
            self.draggedId = nil
            return
        }

        // Auto-expand parent if collapsed so the moved item is visible
        if let targetPid = target.parentId, let parentNode = indexById[targetPid], parentNode.item.collapsed {
            helper.toggleCollapsed(itemId: targetPid)
        }

        helper.moveTo(
            documentId: selectedDocId,
            itemId: draggedId,
            targetParentId: pid,
            targetIndex: Int32(target.index)
        )
        self.dropTarget = nil
        self.draggedId = nil
    }

    // MARK: - Metadata mutations (thin wrappers over shared use cases)

    func saveNote(id: String, text: String) {
        let t = text.trimmingCharacters(in: .whitespacesAndNewlines)
        helper.saveItemNote(itemId: id, note: t.isEmpty ? nil : t)
    }

    func updateLabel(id: String, label: String?) {
        let t = label?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        helper.saveItemLabel(itemId: id, label: t.isEmpty ? nil : t)
    }

    /// Shared predefined label choices, single-sourced in Kotlin.
    var predefinedLabels: [String] { helper.predefinedLabels() }

    func updateFormatting(id: String, style: NestedTextStyle, textColor: NestedColorToken, background: NestedColorToken) {
        helper.updateFormattingByName(
            itemId: id,
            styleName: style.name,
            textColorName: textColor.name,
            backgroundColorName: background.name
        )
    }

    func updateBorder(id: String, shape: NestedBorderShape, style: NestedBorderStyle, color: NestedColorToken, width: NestedBorderWidth?) {
        helper.updateBorderByName(
            itemId: id,
            shapeName: shape.name,
            styleName: style.name,
            borderColorName: color.name,
            borderWidthName: width?.name
        )
    }

    /// Callout style plus optional title/icon overrides; nil title shows the
    /// style name and nil icon shows the style icon ("" hides the icon).
    func updateCallout(id: String, style: NestedCalloutStyle, title: String?, icon: String?) {
        helper.updateCalloutByName(
            itemId: id,
            calloutName: style.name,
            calloutTitle: title,
            calloutIcon: icon
        )
    }

    func updateCalloutLayout(id: String, layout: NestedCalloutLayout?) {
        helper.updateCalloutLayoutByName(
            itemId: id,
            layoutName: layout?.name
        )
    }

    /// Clears background, border, layout, title and icon overrides so the
    /// selected callout's preset shows through again.
    func resetCalloutToDefaults(id: String) {
        helper.resetCalloutToDefaults(itemId: id)
    }

    func updatePriority(id: String, priority: TaskPriority) {
        helper.updatePriorityByName(itemId: id, priorityName: priority.name)
    }

    /// Guide-dot value: an emoji or a `sym:<key>` symbol tag (see `GuideDot`).
    /// Nil restores the default dot; blank input is normalized to nil by the
    /// shared sanitizer behind the bridge.
    func updateGuideDot(id: String, emoji: String?) {
        helper.updateGuideDot(itemId: id, guideDot: emoji)
    }

    func updateGuideDotColor(id: String, color: NestedColorToken?) {
        helper.updateGuideDotColorByName(itemId: id, guideDotColorName: color?.name)
    }

    func updateGuideStyle(id: String, style: NestedGuideStyle) {
        helper.updateGuideStyleByName(itemId: id, styleName: style.name)
    }

    /// Sets numbering style for direct children.
    func setNumberingStyle(id: String, styleKey: String) {
        helper.setNumberingStyle(itemId: id, styleKey: styleKey)
    }

    /// Sets numbering style for the document's root level.
    func setDocumentNumberingStyle(_ styleKey: String) {
        guard !selectedDocId.isEmpty else { return }
        helper.setDocumentNumberingStyle(documentId: selectedDocId, styleKey: styleKey)
    }

    func setTag(id: String, tagId: String, enabled: Bool) {
        helper.setTagEnabled(itemId: id, tagId: tagId, enabled: enabled)
    }

    /// Replaces the item's full tag list, so a multi-select popover can apply
    /// several toggles without depending on a stale tree snapshot.
    func setTags(id: String, tagIds: [String]) {
        helper.updateTags(itemId: id, tagIds: tagIds)
    }

    func setCheckboxEnabled(id: String, enabled: Bool) {
        helper.toggleCheckboxEnabled(itemId: id, enabled: enabled)
    }

    /// Enables checkboxes on every direct child that does not already have one.
    func enableCheckboxForChildren(id: String) {
        helper.enableCheckboxForChildren(itemId: id)
    }

    func setCheckedExact(id: String, checked: Bool) {
        helper.toggleChecked(itemId: id, checked: checked)
    }

    func updateDates(id: String, start: Int64?, end: Int64?) {
        helper.updateDateRangeDays(
            itemId: id,
            startEpochDays: start.map { Int32($0) } ?? Int32.min,
            endEpochDays: end.map { Int32($0) } ?? Int32.min
        )
    }

    func updateMetricsSettings(id: String, minutes: Int32, policy: String, show: Bool) {
        helper.updateMetricSettingsByName(itemId: id, actualMinutes: minutes, policyName: policy, showTracked: show)
    }

    func updateProgress(id: String, value: Int32?) {
        helper.updateProgressValue(itemId: id, progress: value ?? -1)
    }

    func replaceMetrics(id: String, json: String) {
        helper.replaceMetricsJson(itemId: id, json: json)
    }

    // MARK: - Keyboard navigation

    func moveSelection(by delta: Int) {
        // Key-press handlers can run inside SwiftUI's view-update cycle;
        // publishing synchronously warns ("within view updates") and is
        // undefined behavior, so hop a tick like the view's onChange
        // observers do.
        Task { @MainActor [weak self] in
            guard let self else { return }
            let rows = self.visibleRows
            guard !rows.isEmpty else { return }
            if let id = self.selectedId, let idx = rows.firstIndex(where: { $0.id == id }) {
                let next = min(max(idx + delta, 0), rows.count - 1)
                self.selectedId = rows[next].id
            } else {
                self.selectedId = rows[delta > 0 ? 0 : rows.count - 1].id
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
    private func siblingGroup() -> [NestedItemNode]? {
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

    // MARK: - Subtree clipboard

    /// Copies [id]'s subtree (all descendants, formatting, tags, metrics) into
    /// the shared in-memory clipboard. Kept separate from the Markdown copy
    /// commands, which write plain text to the system pasteboard.
    func copySubtree(id: String) {
        guard !selectedDocId.isEmpty else { return }
        helper.captureSubtree(documentId: selectedDocId, itemId: id) { [weak self] count in
            DispatchQueue.main.async {
                guard let self else { return }
                let copied = Int(truncating: count)
                guard copied > 0 else { return }
                self.hasSubtreeClipboard = true
                self.showToast(copied == 1 ? "Copied item" : "Copied \(copied) items")
            }
        }
    }

    /// Cuts [id]'s subtree into the shared clipboard: the source rows are
    /// deleted once the snapshot succeeds, so a later paste in any document
    /// completes the move. Kept separate from the Markdown copy commands.
    func cutSubtree(id: String) {
        guard !selectedDocId.isEmpty else { return }
        // Commit an open edit inside the cut subtree first so its text is not
        // silently discarded with the rows.
        if let editing = editingId, isDescendant(itemId: editing, of: id) {
            commitEditing()
        }
        let clearsSelection = selectedId.map { isDescendant(itemId: $0, of: id) } ?? false
        let clearsDraft = (draft?.anchorId).map { isDescendant(itemId: $0, of: id) } ?? false
        // Zoom is a root-to-focus chain: if the cut root is in it, focus moves
        // back to the cut root's parent.
        let zoomCutIndex = zoomPath.firstIndex(of: id)
        helper.cutSubtree(documentId: selectedDocId, itemId: id) { [weak self] count in
            DispatchQueue.main.async {
                guard let self else { return }
                let cut = Int(truncating: count)
                guard cut > 0 else { return }
                self.hasSubtreeClipboard = self.helper.canPasteSubtree()
                if clearsSelection { self.selectedId = nil }
                if clearsDraft { self.draft = nil }
                if let index = zoomCutIndex {
                    self.zoomPath = Array(self.zoomPath.prefix(index))
                }
                self.showToast(cut == 1 ? "Cut item" : "Cut \(cut) items")
            }
        }
    }

    /// Pastes the clipboard as the last child of [parentId], or at the
    /// document root when nil. The shared helper expands a collapsed target.
    func pasteSubtree(under parentId: String? = nil, dateOffsetDays: Int = 0) {
        guard !selectedDocId.isEmpty, hasSubtreeClipboard else { return }
        let target = parentId ?? selectedId ?? ""
        helper.pasteSubtree(
            documentId: selectedDocId,
            parentId: target,
            dateOffsetDays: Int32(dateOffsetDays)
        ) { [weak self] count in
            DispatchQueue.main.async {
                guard let self else { return }
                let pasted = Int(truncating: count)
                guard pasted > 0 else { return }
                self.hasSubtreeClipboard = self.helper.canPasteSubtree()
                self.showToast(pasted == 1 ? "Pasted item" : "Pasted \(pasted) items")
            }
        }
    }

    // MARK: - Paste lines as children

    /// Creates children of `parentId` from the system pasteboard's text. Each
    /// line is trimmed, blank lines dropped, list markers stripped, and bullet
    /// indentation becomes real nesting; `[ ]`/`[x]` become checkboxes.
    /// Parsing, planning, and the single-transaction insert all live in the
    /// shared helper so both platforms agree. A collapsed target is expanded.
    func pasteLinesAsChildren(under parentId: String) {
        guard !selectedDocId.isEmpty else { return }
        guard let text = NSPasteboard.general.string(forType: .string), !text.isEmpty else { return }
        // Commit an open inline edit first so it is not lost when the tree
        // reloads with the new rows.
        commitEditing()
        helper.addChildItems(documentId: selectedDocId, parentId: parentId, text: text) { [weak self] count in
            DispatchQueue.main.async {
                guard let self else { return }
                let added = Int(truncating: count)
                guard added > 0 else { return }
                self.showToast(added == 1 ? "Added 1 item" : "Added \(added) items")
            }
        }
    }

    // MARK: - Style clipboard

    /// Snapshots the selected row's visual formatting (text style/colors,
    /// border, callout, guide settings) into the shared style clipboard.
    /// Content, dates, tags and numbering are not copied.
    func copyStyle(id: String) {
        guard helper.captureItemStyle(itemId: id) else { return }
        hasStyleClipboard = true
        showToast("Copied style")
    }

    /// Overwrites the target row's visual formatting with the copied style.
    func pasteStyle(to id: String) {
        guard hasStyleClipboard else { return }
        helper.pasteItemStyle(itemId: id)
        showToast("Pasted style")
    }

    /// Clears every visual override on the target row.
    func removeStyle(from id: String) {
        helper.removeItemStyle(itemId: id)
        showToast("Removed style")
    }

    // MARK: - Duplicate

    /// Duplicates [id] as its next sibling. Descendants are not copied and
    /// execution state (checked, tracked minutes) is reset by the shared use case.
    func duplicateItem(id: String, dateOffsetDays: Int = 0, clearDates: Bool = false) {
        guard !selectedDocId.isEmpty else { return }
        helper.duplicateItem(
            documentId: selectedDocId,
            itemId: id,
            dateOffsetDays: Int32(dateOffsetDays),
            clearDates: clearDates
        ) { [weak self] newId in
            DispatchQueue.main.async {
                guard let self, !newId.isEmpty else { return }
                self.selectedId = newId
                self.showToast("Duplicated item")
            }
        }
    }

    // MARK: - Templates (macOS-local)

    /// Default name for the save dialog: the selected row's first line.
    var defaultTemplateName: String {
        let raw = selectedId.flatMap { indexById[$0]?.item.text } ?? ""
        let first = raw.split(whereSeparator: { $0.isNewline }).first
        let firstLine = first.map(String.init)?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        guard !firstLine.isEmpty else { return "Template" }
        return firstLine.count > 48 ? String(firstLine.prefix(48)) + "…" : firstLine
    }

    /// Saves the selected subtree. Returns false when there is no selection,
    /// the snapshot is empty, or the local file write fails.
    @discardableResult
    func saveSelectedAsTemplate(name: String) -> Bool {
        guard !selectedDocId.isEmpty, let id = selectedId else { return false }
        commitEditing()
        if draft != nil { commitDraft(thenContinue: false) }
        let snapshot = helper.captureSubtreeSnapshot(documentId: selectedDocId, itemId: id)
        guard !snapshot.isEmpty else {
            showToast("Couldn't capture template")
            return false
        }
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return false }
        let finalName = uniqueTemplateName(trimmed)
        let selectedText = indexById[id]?.item.text ?? ""
        let preview = selectedText.isEmpty
            ? ""
            : String(renderInlineMarkdown(selectedText).characters)
        let template = NestedTemplate(
            id: UUID().uuidString,
            name: finalName,
            preview: preview,
            snapshotJSON: snapshot
        )
        var updated = templates
        updated.append(template)
        do {
            try templateStore.save(updated)
            templates = updated.sorted {
                $0.name.localizedStandardCompare($1.name) == .orderedAscending
            }
            showToast("Saved template “\(finalName)”")
            return true
        } catch {
            showToast("Couldn't save template")
            return false
        }
    }

    /// Inserts the template under the current selection, or at document root
    /// when there is no selection. Dates shift so the earliest date is today.
    func insertTemplate(id: String) {
        guard !selectedDocId.isEmpty,
              let template = templates.first(where: { $0.id == id }) else { return }
        commitEditing()
        if draft != nil { commitDraft(thenContinue: false) }
        let parent = selectedId ?? ""
        let today = Int32(nestedEpochDays(from: Date()))
        helper.insertTemplate(
            snapshotJson: template.snapshotJSON,
            documentId: selectedDocId,
            parentId: parent,
            targetDateEpochDays: today
        ) { [weak self] newId in
            DispatchQueue.main.async {
                guard let self else { return }
                guard !newId.isEmpty else {
                    self.showToast("Couldn't insert template")
                    return
                }
                self.selectedId = newId
                self.showToast("Inserted “\(template.name)”")
            }
        }
    }

    func deleteTemplate(id: String) {
        guard let index = templates.firstIndex(where: { $0.id == id }) else { return }
        var updated = templates
        let removed = updated.remove(at: index)
        do {
            try templateStore.save(updated)
            templates = updated
            showToast("Deleted “\(removed.name)”")
        } catch {
            showToast("Couldn't delete template")
        }
    }

    /// Keeps the manager readable when the user reuses a name.
    private func uniqueTemplateName(_ candidate: String) -> String {
        let existing = Set(templates.map { $0.name.lowercased() })
        if !existing.contains(candidate.lowercased()) { return candidate }
        var counter = 2
        while existing.contains("\(candidate) (\(counter))".lowercased()) {
            counter += 1
        }
        return "\(candidate) (\(counter))"
    }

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

    private func copyToClipboard(_ text: String, message: String = "Copied as Markdown") {
        NSPasteboard.general.clearContents()
        NSPasteboard.general.setString(text, forType: .string)
        showToast(message)
    }
}

