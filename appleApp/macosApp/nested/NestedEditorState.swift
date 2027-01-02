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
import Observation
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
    /// Block kind of each ancestor, indexed by depth; only outline ancestors
    /// contribute a vertical guide line.
    let ancestorBlocks: [NestedBlockKind]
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
    /// Stable procedural highlighter seed, resolved once with the row data.
    let highlighterSeed: Int32

    static func == (lhs: NestedRow, rhs: NestedRow) -> Bool {
        lhs.id == rhs.id
            && lhs.depth == rhs.depth
            && lhs.ancestorGuideColors == rhs.ancestorGuideColors
            && lhs.ancestorGuideStyles == rhs.ancestorGuideStyles
            && lhs.ancestorBlocks == rhs.ancestorBlocks
            && lhs.isInCheckedBranch == rhs.isInCheckedBranch
            && lhs.isContext == rhs.isContext
            && lhs.summaryRenderKey == rhs.summaryRenderKey
            && lhs.numberText == rhs.numberText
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
        let today = todayEpochDay
        let storedDay = (defaults.object(forKey: epochDayKey) as? NSNumber)?.intValue
        guard storedDay == today else {
            defaults.removeObject(forKey: idsKey)
            defaults.set(today, forKey: epochDayKey)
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
@Observable
final class NestedEditorState {
    var documents: [NestedDocument] = []
    var availableTags: [TagItem] = []
    var tree: NestedDocumentTree?
    var selectedDocId: String = ""
    var zoomPath: [String] = [] {
        didSet { requestVisibleRowsRecompute() }
    }
    var selectedId: String? = nil {
        didSet {
            requestSelectionFocusRecompute()
            guard !isApplyingSelection, selectedId != oldValue else { return }
            let single: Set<String> = selectedId.map { [$0] } ?? []
            if selectedIds != single { selectedIds = single }
        }
    }
    /// Rows selected in the outline. `selectedId` remains the active/focus row;
    /// with Shift selection it may be temporarily outside this set.
    var selectedIds: Set<String> = []
    @ObservationIgnored var isApplyingSelection = false
    /// Transient view mode: dim everything outside the selection branch.
    /// Not persisted; resets with the editor's lifetime.
    var focusSelectionEnabled: Bool = false {
        didSet { requestFocusSnapshotRecompute() }
    }
    /// Today Focus: item ids shared by all documents, persisted per day.
    /// Non-empty = wash the marked subtrees; the set also force-includes
    /// those subtrees in Working mode.
    var todayFocusIds: Set<String> = [] {
        didSet {
            guard !isLoadingTodayFocus else { return }
            persistTodayFocus()
            // Both the wash and the Today Focus filter read this set. Rebuild
            // unconditionally so a clear + add cannot leave visibleRows (and
            // therefore the first filter enable) on a stale projection.
            requestVisibleRowsRecompute()
        }
    }
    /// Today Focus items present in the current document, in outline order.
    private(set) var todayFocusItems: [NestedListItem] = []
    /// True while `loadTodayFocus()` is restoring stored ids in init.
    @ObservationIgnored var isLoadingTodayFocus = false
    /// Per-document structural undo/redo stacks, kept while the app is open.
    @ObservationIgnored var undoStacks: [String: [NestedHistoryEntry]] = [:]
    @ObservationIgnored var redoStacks: [String: [NestedHistoryEntry]] = [:]
    var canUndo = false
    var canRedo = false
    /// Coalesces derived-state recomputes when a command updates several
    /// observed properties at once (document switch, day change, etc.).
    @ObservationIgnored var batchDepth = 0
    @ObservationIgnored var pendingVisibleRecompute = false
    @ObservationIgnored var pendingSelectionFocus = false
    @ObservationIgnored var pendingFocusSnapshot = false
    /// Effective selection branch: selected node, or its visible parent for a
    /// leaf. Drives both focus scope and the selection spine.
    private(set) var selectionBranch: NestedSelectionBranch? = nil
    /// Pre-order ranges of the Today Focus subtrees, resolved against
    /// `visibleRows` so the wash follows collapse, zoom, and filters.
    private(set) var todayFocusRanges: [ClosedRange<Int>] = []
    /// Derived pre-order range + ancestor path for Focus Selection.
    private(set) var focusSnapshot: NestedFocusSnapshot = .inactive
    var displayType: NestedDisplayFilter = .all {
        didSet {
            UserDefaults.standard.set(displayType == .working ? "working" : "all", forKey: "nested.displayType")
            requestVisibleRowsRecompute()
        }
    }
    /// Restricts the outline to Today Focus subtrees (plus ancestor context).
    var todayFocusOnly: Bool = false {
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
            requestVisibleRowsRecompute()
        }
    }
    /// Inclusive priority floor stacked on top of the display scope; nil = any.
    var priorityFilter: TaskPriority? = nil {
        didSet { requestVisibleRowsRecompute() }
    }
    /// Active calendar focus or rolling window; nil = any date. Transient
    /// view state, same lifetime as the search query; never persisted.
    var dateFilter: NestedDateFilterKind? = nil {
        didSet { requestVisibleRowsRecompute() }
    }
    /// Max lines of the note preview drawn under an outline row.
    /// 0 shows the note icon only, -1 is unlimited; persisted like `displayType`.
    var noteLineLimit: Int = 5 {
        didSet { UserDefaults.standard.set(noteLineLimit, forKey: "nested.noteLineLimit") }
    }
    /// Clean mode: hide vertical guides and guide dots while keeping
    /// indentation and tree shape. Persisted app-wide.
    var cleanModeEnabled = false {
        didSet { UserDefaults.standard.set(cleanModeEnabled, forKey: "nested.cleanMode") }
    }
    /// Reading background palette for the outline editor. Persisted app-wide.
    var readingTheme: NestedReadingTheme = .default {
        didSet { UserDefaults.standard.set(readingTheme.rawValue, forKey: "nested.readingTheme") }
    }
    /// Local view-only notebook page backdrop behind the outline. Persisted app-wide.
    var paperBackground: NestedPaperBackground = .plain {
        didSet { UserDefaults.standard.set(paperBackground.rawValue, forKey: "nested.paperBackground") }
    }
    /// Search behavior: highlight matches in place (default) or filter the
    /// outline. Persisted so the choice survives relaunches.
    var searchMode: NestedSearchMode = .highlight {
        didSet {
            guard oldValue != searchMode else { return }
            UserDefaults.standard.set(searchMode.rawValue, forKey: "nested.searchMode")
            currentSearchMatchIndex = -1
            revealRowId = nil
            requestVisibleRowsRecompute()
        }
    }
    var searchQuery: String = "" {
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
    var appliedQuery: String = "" {
        didSet {
            guard oldValue != appliedQuery else { return }
            currentSearchMatchIndex = -1
            revealRowId = nil
            if searchMode == .highlight {
                refreshSearchHighlights()
            } else {
                requestVisibleRowsRecompute()
            }
        }
    }
    /// Matching row ids in document order, including collapsed descendants.
    var searchMatchIds: [String] = []
    /// Search overlay by visible item id. Kept out of `NestedRow` so typing
    /// and match jumps update a small map instead of copying `visibleRows`.
    var searchHighlights: [String: NestedSearchHighlight] = [:]
    /// Index into `searchMatchIds`; -1 means the user has not jumped yet.
    var currentSearchMatchIndex: Int = -1
    /// Row the next match jump should scroll to once it becomes visible.
    var revealRowId: String? = nil
    /// Bumped when a pending reveal becomes visible; the outline view scrolls.
    var revealRowToken: Int = 0
    /// Command-palette state. `goToQuery` is public for the palette field.
    var isGoToOpen = false
    var goToQuery: String = "" {
        didSet { if isGoToOpen { scheduleGoToSearch() } }
    }
    var goToResults: [NestedGoToResult] = []
    var goToSelectedIndex: Int = -1
    var goToIsSearching = false
    @ObservationIgnored var goToPreviousSelectionId: String?
    @ObservationIgnored var goToResultsQuery: String = ""
    /// Filtered tree roots used by the Highlight fast path, refreshed whenever
    /// the visible rows are rebuilt.
    @ObservationIgnored var currentFilteredRoots: [NestedItemNode] = []
    /// Rendered title text per item, reused across queries. Keyed by the item
    /// timestamp so a text edit invalidates its entry.
    @ObservationIgnored var searchTextCache: [String: (updatedAt: Int64, text: String, lower: String)] = [:]
    /// Batched presentation data for the current tree, populated on demand for
    /// visible rows and cleared when the tree is replaced.
    @ObservationIgnored var rowDataById: [String: NestedAppleRowData] = [:]
    /// Descendant counts for detail rendering, cleared with the tree.
    @ObservationIgnored var descendantCountCache: [String: Int] = [:]
    @ObservationIgnored var searchTask: Task<Void, Never>?
    @ObservationIgnored var goToTask: Task<Void, Never>?
    var editingId: String? = nil
    /// In-progress edit text, mirrored synchronously from the field (no
    /// observation, so typing does not re-render the outline).
    @ObservationIgnored var editingText: String = ""
    var draft: NestedDraft? = nil
    var showDeleteConfirm = false
    var showNoteSheet = false
    var showItemTextSheet = false
    var showDetailsSheet = false
    /// Sidebar visibility; persisted so the window restores its layout.
    var showSidebar = true {
        didSet { UserDefaults.standard.set(showSidebar, forKey: "nested.showSidebar") }
    }
    /// Trailing inspector visibility; persisted. Independent of the
    /// note/details sheets, which remain available as a legacy path.
    var showInspector = true {
        didSet { UserDefaults.standard.set(showInspector, forKey: "nested.showInspector") }
    }
    /// Active inspector tab (details/metrics vs note); persisted.
    var inspectorTab: NestedInspectorTab = .details {
        didSet { UserDefaults.standard.set(inspectorTab.rawValue, forKey: "nested.inspectorTab") }
    }
    var lastError: String? = nil
    var draggedId: String? = nil
    var dropTarget: NestedDropTarget? = nil

    func aboveRow(for target: NestedDropTarget) -> NestedRow? {
        guard let idx = rowIndexById[target.displayRowId],
              visibleRows.indices.contains(idx) else { return nil }
        return target.below ? visibleRows[idx] : (idx > 0 ? visibleRows[idx - 1] : nil)
    }

    func visibleRowIndex(_ id: String) -> Int? {
        guard let idx = rowIndexById[id], visibleRows.indices.contains(idx) else { return nil }
        return idx
    }

    /// Human-readable destination for the drop line, e.g.
    /// `As child of “Foo”`, `In “Bar”`, or `At top level`. Names the parent
    /// that depth alone cannot distinguish.
    var dropTargetLabel: String? {
        guard let t = dropTarget else { return nil }
        if visibleRowIndex(t.displayRowId) == nil { return "Drop here" }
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
    var docDropTargetId: String? = nil
    var docDropBelow: Bool = false
    private(set) var visibleRows: [NestedRow] = []
    private(set) var hasCollapsibleItems = false
    var toastMessage: String? = nil
    /// True while the shared in-memory subtree clipboard has content.
    var hasSubtreeClipboard = false
    /// True while the shared in-memory style clipboard has content.
    var hasStyleClipboard = false
    /// Locally persisted subtree templates, sorted by display name.
    var templates: [NestedTemplate] = []

    @ObservationIgnored let helper: NestedAppleHelper
    @ObservationIgnored let templateStore = NestedTemplateStore()
    @ObservationIgnored var docsSub: NestedAppleSubscription?
    @ObservationIgnored var tagsSub: NestedAppleSubscription?
    @ObservationIgnored var treeSub: NestedAppleSubscription?
    @ObservationIgnored var hostWindow: NSWindow?
    @ObservationIgnored var tabMonitor: Any?
    /// Rebuilds preset windows after midnight so a "Today" filter does not
    /// silently keep showing yesterday.
    @ObservationIgnored var dayChangeObserver: NSObjectProtocol?
    /// Rebuilt once per tree emission instead of for every render and action.
    private(set) var indexById: [String: NestedItemNode] = [:]
    /// Visible row position by item id, rebuilt with `visibleRows`.
    @ObservationIgnored var rowIndexById: [String: Int] = [:]
    /// Last pre-order index of each visible row's subtree, parallel to `visibleRows`.
    @ObservationIgnored var rowSubtreeEnd: [Int] = []
    @ObservationIgnored lazy var cachedPredefinedLabels: [String] = helper.predefinedLabels()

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
        if let v = UserDefaults.standard.object(forKey: "nested.cleanMode") as? Bool {
            cleanModeEnabled = v
        }
        if let raw = UserDefaults.standard.string(forKey: "nested.readingTheme"),
           let theme = NestedReadingTheme(rawValue: raw) {
            readingTheme = theme
        }
        if let raw = UserDefaults.standard.string(forKey: "nested.paperBackground"),
           let background = NestedPaperBackground(rawValue: raw) {
            paperBackground = background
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
        if tagsSub == nil {
            tagsSub = helper.observeTagList { [weak self] tags in
                self?.availableTags = tags
            }
        }
        if dayChangeObserver == nil {
            dayChangeObserver = NotificationCenter.default.addObserver(
                forName: .NSCalendarDayChanged,
                object: nil,
                queue: .main
            ) { [weak self] _ in
                MainActor.assumeIsolated {
                    guard let self else { return }
                    self.performStateBatch {
                        // Clearing Today Focus already requests a recompute
                        // through its observer; otherwise still refresh date
                        // presets for the new day.
                        if !self.resetTodayFocusIfNeeded() {
                            self.requestVisibleRowsRecompute()
                        }
                    }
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

    func handleTabKey(shift: Bool) -> Bool {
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
        performStateBatch {
            treeSub?.cancel()
            clearTree()
            zoomPath = []
            selectedId = nil
            editingId = nil
            draft = nil
            selectedDocId = id
            UserDefaults.standard.set(id, forKey: "nested.lastDoc")
        }
        refreshHistoryAvailability()
        treeSub = helper.observeDocumentTree(documentId: id) { [weak self] tree in
            self?.replaceTree(tree)
        }
    }

    func closeDocument() {
        performStateBatch {
            treeSub?.cancel(); treeSub = nil
            clearTree()
            selectedDocId = ""
            zoomPath = []
            selectedId = nil
            editingId = nil
            draft = nil
        }
        refreshHistoryAvailability()
    }

    func createDocument(title: String) {
        helper.createDocument(title: title) { [weak self] newId in
            if !newId.isEmpty { self?.openDocument(id: newId) }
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
        undoStacks[id] = nil
        redoStacks[id] = nil
        refreshHistoryAvailability()
    }

    // MARK: - Tree traversal (local; mirrors flattenVisibleNodes)

    func findNode(_ id: String, in nodes: [NestedItemNode]) -> NestedItemNode? {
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

    func chain(to id: String, in nodes: [NestedItemNode]) -> [NestedItemNode]? {
        for node in nodes {
            if node.item.id == id { return [node] }
            if let sub = chain(to: id, in: node.children) { return [node] + sub }
        }
        return nil
    }

    func debounceSearch() {
        searchTask?.cancel()
        searchTask = Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: 150_000_000)
            guard !Task.isCancelled, let self else { return }
            self.appliedQuery = self.searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        }
    }

    struct PendingNestedRow {
        let node: NestedItemNode
        let depth: Int
        let ancestorChecked: Bool
        let ancestorGuideColors: [NestedColorToken?]
        let ancestorGuideStyles: [NestedGuideStyle]
        let ancestorBlocks: [NestedBlockKind]
    }

    struct DateFilterResolution {
        let window: NestedAppleDateWindow?
        let overdueBeforeEpochDays: Int32
    }

    func performStateBatch(_ work: () -> Void) {
        batchDepth += 1
        work()
        batchDepth -= 1
        guard batchDepth == 0 else { return }
        let visible = pendingVisibleRecompute
        let selection = pendingSelectionFocus
        let focus = pendingFocusSnapshot
        pendingVisibleRecompute = false
        pendingSelectionFocus = false
        pendingFocusSnapshot = false
        if visible {
            recomputeVisibleRows()
        } else if selection {
            recomputeSelectionFocus()
        } else if focus {
            recomputeFocusSnapshot()
        }
    }

    func requestVisibleRowsRecompute() {
        if batchDepth > 0 {
            pendingVisibleRecompute = true
        } else {
            recomputeVisibleRows()
        }
    }

    func requestSelectionFocusRecompute() {
        if batchDepth > 0 {
            pendingSelectionFocus = true
        } else {
            recomputeSelectionFocus()
        }
    }

    func requestFocusSnapshotRecompute() {
        if batchDepth > 0 {
            pendingFocusSnapshot = true
        } else {
            recomputeFocusSnapshot()
        }
    }

    func recomputeVisibleRows() {
        guard let tree else {
            visibleRows = []
            rowIndexById = [:]
            rowSubtreeEnd = []
            currentFilteredRoots = []
            if !searchMatchIds.isEmpty { searchMatchIds = [] }
            if !searchHighlights.isEmpty { searchHighlights = [:] }
            if currentSearchMatchIndex != -1 { currentSearchMatchIndex = -1 }
            if revealRowId != nil { revealRowId = nil }
            if !todayFocusItems.isEmpty { todayFocusItems = [] }
            recomputeSelectionFocus()
            recomputeTodayFocusRanges()
            return
        }
        let zoomRoots = resolveZoomRoots(tree)
        // Reuse the shared outline projection (text query + Working filter:
        // priority / due date / countdown metric + ancestor context) instead
        // of reimplementing it. Runs on the debounced query (see searchQuery).
        let query = appliedQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        let todayEpochDays = Int32(nestedEpochDays(from: Date()))
        let dateResolution = resolveDateFilter(todayEpochDays: todayEpochDays)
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
                windowStartEpochDays: dateResolution.window?.startEpochDays ?? noDate,
                windowEndEpochDays: dateResolution.window?.endEpochDays ?? noDate,
                overdueBeforeEpochDays: dateResolution.overdueBeforeEpochDays,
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
        let (matches, currentMatchId) = updateSearchMatches(roots: roots, query: query)
        let seeds = collectPendingRows(roots: roots)
        let (out, outIndexById) = buildRows(seeds, tree: tree, contextIds: contextIds)

        rowIndexById = outIndexById
        rowSubtreeEnd = computeSubtreeEnds(out)
        if !selectedIds.isEmpty {
            let visibleSelection = selectedIds.filter { outIndexById[$0] != nil }
            if visibleSelection.count != selectedIds.count {
                setSelection(Set(visibleSelection), active: selectedId)
            }
        }
        visibleRows = out
        searchHighlights = makeSearchHighlights(
            query: query,
            matches: matches,
            currentId: currentMatchId
        )
        refreshTodayFocusItems(tree: tree)
        recomputeSelectionFocus()
        recomputeTodayFocusRanges()
        markRowRevealIfVisible()
    }

    func refreshTodayFocusItems(tree: NestedDocumentTree) {
        let items: [NestedListItem]
        if todayFocusIds.isEmpty {
            items = []
        } else {
            items = tree.flatItems.filter { todayFocusIds.contains($0.id) }
        }
        let previousKeys = todayFocusItems.map { "\($0.id):\($0.updatedAtMillis)" }
        let newKeys = items.map { "\($0.id):\($0.updatedAtMillis)" }
        if previousKeys != newKeys {
            todayFocusItems = items
        }
    }

    func resolveZoomRoots(_ tree: NestedDocumentTree) -> [NestedItemNode] {
        if let zid = zoomPath.last, let focused = indexById[zid] {
            return [focused]
        }
        return tree.rootNodes
    }

    func resolveDateFilter(todayEpochDays: Int32) -> DateFilterResolution {
        let window: NestedAppleDateWindow?
        switch dateFilter {
        case .calendar(let name):
            window = NestedAppleBridge.shared.datePresetWindow(
                presetName: name,
                todayEpochDays: todayEpochDays
            )
        case .rolling(let name):
            window = NestedAppleBridge.shared.rollingWindow(
                presetName: name,
                todayEpochDays: todayEpochDays
            )
        case nil:
            window = nil
        }
        // Overdue has no closed window; it is an exclusive deadline cutoff.
        let overdueBefore: Int32
        if case .rolling(let name)? = dateFilter, name == "Overdue" {
            overdueBefore = todayEpochDays
        } else {
            overdueBefore = noDate
        }
        return DateFilterResolution(window: window, overdueBeforeEpochDays: overdueBefore)
    }

    func collectPendingRows(roots: [NestedItemNode]) -> [PendingNestedRow] {
        var seeds: [PendingNestedRow] = []
        var stack = roots.reversed().map {
            PendingNestedRow(
                node: $0,
                depth: 0,
                ancestorChecked: false,
                ancestorGuideColors: [],
                ancestorGuideStyles: [],
                ancestorBlocks: []
            )
        }
        while let seed = stack.popLast() {
            seeds.append(seed)
            guard !seed.node.item.collapsed else { continue }
            let inCheckedBranch = seed.ancestorChecked || seed.node.item.checked
            let childGuideColors = seed.ancestorGuideColors + [seed.node.item.guideDotColor]
            let childGuideStyles = seed.ancestorGuideStyles + [seed.node.item.guideStyle]
            let childBlocks = seed.ancestorBlocks + [seed.node.item.block]
            for child in seed.node.children.reversed() {
                stack.append(
                    PendingNestedRow(
                        node: child,
                        depth: seed.depth + 1,
                        ancestorChecked: inCheckedBranch,
                        ancestorGuideColors: childGuideColors,
                        ancestorGuideStyles: childGuideStyles,
                        ancestorBlocks: childBlocks
                    )
                )
            }
        }
        return seeds
    }

    func buildRows(
        _ seeds: [PendingNestedRow],
        tree: NestedDocumentTree,
        contextIds: Set<String>
    ) -> ([NestedRow], [String: Int]) {
        ensureRowData(for: seeds.map { $0.node.item.id }, tree: tree)
        var rows: [NestedRow] = []
        rows.reserveCapacity(seeds.count)
        var indexById: [String: Int] = [:]
        indexById.reserveCapacity(seeds.count)
        for seed in seeds {
            let id = seed.node.item.id
            guard let data = rowDataById[id] else { continue }
            indexById[id] = rows.count
            rows.append(
                NestedRow(
                    id: id,
                    index: rows.count,
                    depth: seed.depth,
                    ancestorGuideColors: seed.ancestorGuideColors,
                    ancestorGuideStyles: seed.ancestorGuideStyles,
                    ancestorBlocks: seed.ancestorBlocks,
                    node: seed.node,
                    isInCheckedBranch: seed.ancestorChecked || seed.node.item.checked,
                    isContext: contextIds.contains(id),
                    summary: data.summary,
                    summaryRenderKey: data.summaryRenderKey,
                    visuals: data.visuals,
                    numberText: data.numberText,
                    highlighterSeed: data.highlighterSeed
                )
            )
        }
        return (rows, indexById)
    }

    func ensureRowData(for itemIds: [String], tree: NestedDocumentTree) {
        var missing: [String] = []
        var seen: Set<String> = []
        for id in itemIds where rowDataById[id] == nil && seen.insert(id).inserted {
            missing.append(id)
        }
        guard !missing.isEmpty else { return }
        let fetched = helper.rowDataFor(tree: tree, itemIds: missing)
        for (id, data) in zip(missing, fetched) {
            rowDataById[id] = data
        }
    }

    /// Updates match ids and clamps the current index to the new result set.
    func updateSearchMatches(
        roots: [NestedItemNode],
        query: String
    ) -> (matches: [String], currentId: String?) {
        let matches = searchMatches(in: roots, query: query)
        if searchMatchIds != matches {
            searchMatchIds = matches
        }
        if matches.isEmpty {
            if currentSearchMatchIndex != -1 { currentSearchMatchIndex = -1 }
        } else if currentSearchMatchIndex >= matches.count {
            currentSearchMatchIndex = matches.count - 1
        }
        let currentId: String? = {
            guard currentSearchMatchIndex >= 0, currentSearchMatchIndex < matches.count else { return nil }
            return matches[currentSearchMatchIndex]
        }()
        return (matches, currentId)
    }

    func makeSearchHighlights(
        query: String,
        matches: [String],
        currentId: String?
    ) -> [String: NestedSearchHighlight] {
        guard !query.isEmpty, !matches.isEmpty else { return [:] }
        var highlights: [String: NestedSearchHighlight] = [:]
        highlights.reserveCapacity(matches.count)
        for id in matches where rowIndexById[id] != nil {
            highlights[id] = NestedSearchHighlight(query: query, isCurrent: id == currentId)
        }
        return highlights
    }

    /// Pre-order subtree end index per row, in one backward pass. A row's
    /// subtree stops just before the next row at the same or shallower depth.
    func computeSubtreeEnds(_ rows: [NestedRow]) -> [Int] {
        guard !rows.isEmpty else { return [] }
        var ends = Array(repeating: 0, count: rows.count)
        var candidateIndices: [Int] = []
        for index in stride(from: rows.count - 1, through: 0, by: -1) {
            let depth = rows[index].depth
            while let top = candidateIndices.last, rows[top].depth > depth {
                candidateIndices.removeLast()
            }
            ends[index] = candidateIndices.last.map { $0 - 1 } ?? (rows.count - 1)
            candidateIndices.append(index)
        }
        return ends
    }

    /// branch also drives the spine, so it updates even when focus mode is off.
    func recomputeSelectionFocus() {
        recomputeSelectionBranch()
        recomputeFocusSnapshot()
    }

    /// A selected parent is its own branch root; a leaf promotes to its
    /// visible parent so focus and the selection spine keep the sibling
    /// branch in context. If the parent is filtered out or hidden, the leaf
    /// stays root. A root outside the current projection yields no branch, so
    /// focus suspends until it is visible again.
    func recomputeSelectionBranch() {
        guard let selectedId, let selected = indexById[selectedId] else {
            setSelectionBranch(nil)
            return
        }
        let rootId: String
        if !selected.hasChildren,
           let parentId = selected.item.parentId,
           !parentId.isEmpty,
           visibleRowIndex(parentId) != nil {
            rootId = parentId
        } else {
            rootId = selectedId
        }
        guard let start = visibleRowIndex(rootId), rowSubtreeEnd.indices.contains(start) else {
            setSelectionBranch(nil)
            return
        }
        let end = rowSubtreeEnd[start]
        let depth = visibleRows[start].depth
        setSelectionBranch(
            NestedSelectionBranch(rootId: rootId, range: start...end, depth: depth)
        )
    }

    func setSelectionBranch(_ branch: NestedSelectionBranch?) {
        if selectionBranch != branch {
            selectionBranch = branch
        }
    }

    /// Focus Selection is a render-time overlay on `visibleRows`: filters,
    /// Working Mode, zoom, and collapse have already shaped the list. A branch
    /// hidden by the projection is nil, so focus suspends until it is visible
    /// again; no filter state is touched.
    func recomputeFocusSnapshot() {
        guard focusSelectionEnabled, let branch = selectionBranch else {
            if focusSnapshot != .inactive {
                focusSnapshot = .inactive
            }
            return
        }
        var ancestors: Set<String> = []
        var cursor: String? = indexById[branch.rootId]?.item.parentId
        while let id = cursor, !id.isEmpty, ancestors.insert(id).inserted {
            cursor = indexById[id]?.item.parentId
        }
        let snapshot = NestedFocusSnapshot(range: branch.range, ancestorIds: ancestors)
        if focusSnapshot != snapshot {
            focusSnapshot = snapshot
        }
    }

    /// Resolve Today Focus roots against the current projection for the wash
    /// band. Hidden roots drop out; the marks themselves stay persisted.
    func recomputeTodayFocusRanges() {
        let ids = todayFocusIds.filter { indexById[$0] != nil }
        guard !ids.isEmpty else {
            if !todayFocusRanges.isEmpty {
                todayFocusRanges = []
            }
            return
        }
        var starts: [(start: Int, end: Int)] = []
        for id in ids {
            guard let start = visibleRowIndex(id), rowSubtreeEnd.indices.contains(start) else { continue }
            starts.append((start, rowSubtreeEnd[start]))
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

    /// Clears marks when the calendar day rolls over while the app is open.
    /// Returns true when it cleared marks (which already recomputes rows).
    @discardableResult
    func resetTodayFocusIfNeeded() -> Bool {
        guard !todayFocusIds.isEmpty, !NestedTodayFocusStore.isStoredForToday else { return false }
        todayFocusIds.removeAll()
        return true
    }

    /// Number of descendants in the full document tree, cached per tree.
    func descendantCount(for id: String) -> Int {
        if let cached = descendantCountCache[id] { return cached }
        guard let node = indexById[id] else { return 0 }
        var count = 0
        var stack = node.children
        while let child = stack.popLast() {
            count += 1
            stack.append(contentsOf: child.children)
        }
        descendantCountCache[id] = count
        return count
    }

    func loadTodayFocus() {
        let ids = NestedTodayFocusStore.loadToday()
        isLoadingTodayFocus = true
        todayFocusIds = ids
        isLoadingTodayFocus = false
    }

    func persistTodayFocus() {
        NestedTodayFocusStore.save(todayFocusIds)
    }

    func replaceTree(_ newTree: NestedDocumentTree) {
        var map: [String: NestedItemNode] = [:]
        var stack: [NestedItemNode] = newTree.rootNodes
        var hasCollapsible = false
        while let node = stack.popLast() {
            map[node.item.id] = node
            if node.hasChildren { hasCollapsible = true }
            stack.append(contentsOf: node.children)
        }
        indexById = map
        hasCollapsibleItems = hasCollapsible
        rowDataById = [:]
        descendantCountCache = [:]
        if searchTextCache.count > map.count + 64 {
            searchTextCache = searchTextCache.filter { map[$0.key] != nil }
        }
        tree = newTree
        recomputeVisibleRows()
    }

    func clearTree() {
        performStateBatch {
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
            indexById = [:]
            hasCollapsibleItems = false
            rowDataById = [:]
            descendantCountCache = [:]
            tree = nil
            setSelection([], active: nil)
            searchTextCache.removeAll()
            requestVisibleRowsRecompute()
        }
    }

    func summary(for id: String) -> NestedMetricSummary? {
        if let cached = rowDataById[id]?.summary { return cached }
        guard let tree else { return nil }
        return helper.summaryFor(tree: tree, itemId: id)
    }

}

