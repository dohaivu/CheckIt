//
//  NestedListsWindowView.swift
//  macosApp — full nested-list editor window (sidebar + outline).
//
//  No filter bar (per spec). Keyboard-first: Up/Down navigate, Return edit,
//  Return-in-edit commits, Shift+Return commits and adds a sibling below,
//  Return-in-draft commits and opens the next sibling draft, Tab/Shift+Tab
//  indent/outdent, Cmd+Up/Down move, Cmd+Left/Right outdent/indent,
//  Cmd+Return adds a child, Shift+Return adds a sibling, Cmd+C/Cmd+V
//  copy/paste the selected subtree, Delete confirms deletion, Esc cancels.
//  Editor actions also live in the native window toolbar.
//

import SwiftUI
import AppKit
import Shared
import UniformTypeIdentifiers


struct NestedListsWindowView: View {
    @State private var state = NestedEditorState()

    /// Trailing inspector width; clamped to the space the window can spare.
    @State private var inspectorWidth: CGFloat = NestedListsWindowView.inspectorDefaultWidth

    private var readingPalette: NestedReadingPalette { state.readingTheme.palette }

    // MARK: - Window sizing

    /// Smallest content size that shows all three panes without clipping:
    /// sidebar (240) + detail (760) + inspector (350 default) plus the two
    /// dividers, with a little headroom. The inspector can grow beyond 350
    /// when the window allows.
    static let minContentWidth: CGFloat = 1400
    static let minContentHeight: CGFloat = 680
    /// Default content size — wide enough to open with every pane visible.
    static let defaultContentSize = NSSize(width: 1440, height: 820)
    private static let sidebarWidth: CGFloat = 240
    private static let detailMinWidth: CGFloat = 760
    private static let inspectorDefaultWidth: CGFloat = 350
    private static let inspectorMinWidth: CGFloat = 260
    private static let inspectorMaxWidth: CGFloat = 520


    var body: some View {
        // Layout notes (this shape is deliberate; a constraint pass used to
        // loop forever and abort the app):
        //  • HSplitView must always keep the same number of children. Hiding
        //    the sidebar by removing it leaves a single-child split view,
        //    which thrashes Auto Layout — so the leading child is stable and
        //    the sidebar collapses to zero width instead.
        //  • The inspector is a trailing sibling with a custom drag handle
        //    rather than `.inspector(...)`, whose column-size negotiation
        //    also fought the split view's constraints.
        GeometryReader { geo in
            let maxInspectorWidth = inspectorMaxWidth(for: geo.size.width)
            let width = inspectorWidthBinding(maxWidth: maxInspectorWidth)
            HStack(spacing: 0) {
                HSplitView {
                    sidebarColumn
                    NestedDetailView(state: state)
                        .frame(
                            minWidth: Self.detailMinWidth,
                            idealWidth: Self.detailMinWidth,
                            maxWidth: .infinity,
                            maxHeight: .infinity
                        )
                }
                .overlay(alignment: .leading) {
                    if state.showSidebar {
                        // Cover HSplitView's native separator with the
                        // selected reading palette instead of system gray.
                        Rectangle()
                            .fill(readingPalette.canvas)
                            .frame(width: 3)
                            .overlay {
                                Rectangle()
                                    .fill(readingPalette.ink.opacity(0.16))
                                    .frame(width: 1)
                            }
                            .frame(maxHeight: .infinity)
                            .offset(x: Self.sidebarWidth - 1)
                            .allowsHitTesting(false)
                    }
                }
                if state.showInspector {
                    InspectorResizeHandle(
                        width: width,
                        minWidth: Self.inspectorMinWidth,
                        maxWidth: maxInspectorWidth,
                        defaultWidth: Self.inspectorDefaultWidth
                    )
                    NestedInspectorPane(state: state)
                        .frame(width: width.wrappedValue)
                }
            }
            .environment(\.nestedReadingPalette, state.readingTheme.palette)
            .environment(\.colorScheme, state.readingTheme.palette.isDark ? .dark : .light)
        }
        // Catch-all for drags that leave the outline (inspector, sidebar,
        // toolbar, empty canvas): inner row/gap delegates win while over
        // them, so this only fires outside — clearing the stranded drop
        // line instead of freezing it.
        .onDrop(of: [.text], delegate: OutlineOutsideDropDelegate(state: state))
        .frame(minWidth: Self.minContentWidth, minHeight: Self.minContentHeight)
        // Pin the outline to the light theme: the bright canvas/cream
        // selection assume dark ink, so every component inside resolves
        // its semantic colors (.primary/.secondary/...) to light values.
        .preferredColorScheme(.light)
        .background(WindowAccessor(onWindow: { win in
            win?.appearance = NSAppearance(named: .aqua)
            Task { @MainActor in state.attachWindow(win) }
        }))
        .onAppear { state.start() }
        .onReceive(NotificationCenter.default.publisher(for: .nestedOpenDocument)) { note in
            guard let id = note.object as? String, !id.isEmpty else { return }
            NestedNavigation.shared.clearPending()
            state.openDocument(id: id)
        }
        .onDisappear {
            state.detachWindow()
            state.stop()
        }
    }

    // MARK: - Inspector width

    /// Widest the inspector may grow while the detail pane keeps its minimum
    /// width. The allowance covers the drag handle and the split-view divider.
    private func inspectorMaxWidth(for totalWidth: CGFloat) -> CGFloat {
        let sidebar = state.showSidebar ? Self.sidebarWidth : 0
        let available = totalWidth - sidebar - Self.detailMinWidth - 4
        return max(Self.inspectorMinWidth, min(Self.inspectorMaxWidth, available))
    }

    /// Keeps the stored width useful when the window shrinks: the value the
    /// handle and pane see is always clamped to the current window budget.
    private func inspectorWidthBinding(maxWidth: CGFloat) -> Binding<CGFloat> {
        Binding(
            get: { min(max(inspectorWidth, Self.inspectorMinWidth), maxWidth) },
            set: { inspectorWidth = min(max($0, Self.inspectorMinWidth), maxWidth) }
        )
    }
    // MARK: - Sidebar
    /// Stable leading child for the `HSplitView`. Wrapped in a concrete
    /// container so the split view always sees exactly two children; when
    /// hidden, the sidebar collapses to zero width instead of disappearing.
    ///
    /// The width is pinned (not `minWidth`/`idealWidth`/`maxWidth`) so the
    /// split view can't re-derive it from the sidebar's content — otherwise
    /// selecting a different document shifts the divider as the fitting width
    /// of the document list / sync row changes.
    private var sidebarColumn: some View {
        VStack(spacing: 0) {
            if state.showSidebar {
                NestedSidebarPanelView(state: state)
            }
        }
        .frame(width: state.showSidebar ? Self.sidebarWidth : 0)
        .frame(maxHeight: .infinity)
    }

}

// MARK: - Window access for the Tab key monitor

final class WindowReportView: NSView {
    var onWindow: ((NSWindow?) -> Void)?
    override func viewDidMoveToWindow() {
        super.viewDidMoveToWindow()
        onWindow?(window)
    }
}

struct WindowAccessor: NSViewRepresentable {
    let onWindow: (NSWindow?) -> Void
    func makeNSView(context: Context) -> WindowReportView {
        let v = WindowReportView()
        v.onWindow = onWindow
        return v
    }
    func updateNSView(_ nsView: WindowReportView, context: Context) {
        nsView.onWindow = onWindow
    }
}

/// Draggable seam for the trailing inspector. The visible 1 pt rule sits in
/// an 8 pt hit target so the cursor can grab it without a wider visual line.
private struct InspectorResizeHandle: View {
    @Binding var width: CGFloat
    let minWidth: CGFloat
    let maxWidth: CGFloat
    let defaultWidth: CGFloat

    @Environment(\.nestedReadingPalette) private var readingPalette
    @State private var dragStartWidth: CGFloat?
    @State private var hovering = false

    var body: some View {
        Rectangle()
            .fill(readingPalette.ink.opacity(0.16))
            .frame(width: 1)
            .frame(width: 8)
            .frame(maxHeight: .infinity)
            .background(readingPalette.canvas)
            .contentShape(Rectangle())
            .onHover { inside in
                // Balance the cursor push/pop ourselves; `onHover` can stop
                // firing when the inspector closes under the pointer.
                guard inside != hovering else { return }
                hovering = inside
                if inside {
                    NSCursor.resizeLeftRight.push()
                } else {
                    NSCursor.pop()
                }
            }
            .onDisappear {
                if hovering {
                    hovering = false
                    NSCursor.pop()
                }
            }
            .gesture(
                // Global coordinates keep the translation steady even though
                // the handle itself moves while the width changes.
                DragGesture(minimumDistance: 1, coordinateSpace: .global)
                    .onChanged { value in
                        let start = dragStartWidth ?? width
                        if dragStartWidth == nil { dragStartWidth = start }
                        width = min(max(start - value.translation.width, minWidth), maxWidth)
                    }
                    .onEnded { _ in dragStartWidth = nil }
            )
            .onTapGesture(count: 2) {
                width = defaultWidth
            }
            .accessibilityElement()
            .accessibilityLabel("Resize inspector")
            .accessibilityValue(Text("\(Int(width)) points wide"))
            .accessibilityAdjustableAction { direction in
                switch direction {
                case .increment:
                    width = min(width + 20, maxWidth)
                case .decrement:
                    width = max(width - 20, minWidth)
                @unknown default:
                    break
                }
            }
            .help("Drag to resize the inspector; double-click to reset")
    }
}
