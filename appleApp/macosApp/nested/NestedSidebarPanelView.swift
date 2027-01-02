//
//  NestedSidebarPanelView.swift
//  macosApp — tabbed sidebar: document list and document outline map.
//

import SwiftUI
import AppKit
import Shared
import UniformTypeIdentifiers

private enum NestedSidebarTab: Hashable {
    case documents
    case outline
}

/// Force-sync direction chosen from the sidebar context menu.
private enum NestedSidebarForceAction {
    case push
    case pull
}

private struct NestedSidebarForceRequest {
    let action: NestedSidebarForceAction
    let document: NestedDocument
}

struct NestedSidebarPanelView: View {
    let state: NestedEditorState
    @Environment(\.nestedReadingPalette) private var readingPalette
    @ObservedObject private var sync = NestedFirestoreSync.shared
    @ObservedObject private var account = QuickNoteGoogleSignIn.shared

    @State private var selectedTab: NestedSidebarTab = .documents
    @State private var showNewDoc = false
    @State private var newDocTitle = ""
    @State private var renameDoc: NestedDocument? = nil
    @State private var showRename = false
    @State private var renameTitle = ""
    @State private var deleteDoc: NestedDocument? = nil
    @State private var forceRequest: NestedSidebarForceRequest? = nil

    var body: some View {
        VStack(spacing: 0) {
            Picker("Sidebar Section", selection: $selectedTab) {
                Text("Documents").tag(NestedSidebarTab.documents)
                Text("Outline").tag(NestedSidebarTab.outline)
            }
            .pickerStyle(.segmented)
            .labelsHidden()
            .padding(.horizontal, 8)
            .padding(.vertical, 6)
            Divider()
            switch selectedTab {
            case .documents:
                documentsSidebar
            case .outline:
                NestedDocumentOutlineView(state: state)
            }
        }
        .background(readingPalette.canvas)
        .sheet(isPresented: $showNewDoc) {
            VStack(alignment: .leading, spacing: 12) {
                Text("New document").font(.headline)
                TextField("Title", text: $newDocTitle)
                    .textFieldStyle(.roundedBorder)
                    .onSubmit { createDoc() }
                HStack {
                    Spacer()
                    Button("Cancel") { showNewDoc = false }.keyboardShortcut(.cancelAction)
                    Button("Create") { createDoc() }
                        .disabled(newDocTitle.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                        .keyboardShortcut(.defaultAction)
                }
            }
            .padding()
            .frame(width: 320)
        }
        .sheet(isPresented: $showRename) {
            VStack(alignment: .leading, spacing: 12) {
                Text("Rename document").font(.headline)
                TextField("Title", text: $renameTitle)
                    .textFieldStyle(.roundedBorder)
                HStack {
                    Spacer()
                    Button("Cancel") { showRename = false }.keyboardShortcut(.cancelAction)
                    Button("Save") {
                        if let doc = renameDoc {
                            state.renameDocument(id: doc.id, title: renameTitle)
                        }
                        showRename = false
                    }.keyboardShortcut(.defaultAction)
                }
            }
            .padding()
            .frame(width: 320)
            .onAppear { renameTitle = renameDoc?.title ?? "" }
        }
        .alert(
            "Delete document?",
            isPresented: Binding(
                get: { deleteDoc != nil },
                set: { if !$0 { deleteDoc = nil } }
            )
        ) {
            Button("Delete", role: .destructive) {
                if let doc = deleteDoc { state.deleteDocument(id: doc.id) }
                deleteDoc = nil
            }
            Button("Cancel", role: .cancel) { deleteDoc = nil }
        } message: {
            Text(deleteDoc?.title ?? "")
        }
    }

    private var docSelection: Binding<String?> {
        Binding(
            get: { state.selectedDocId.isEmpty ? nil : state.selectedDocId },
            set: { if let id = $0 { state.openDocument(id: id) } }
        )
    }

    /// Stable leading child for the `HSplitView`. Wrapped in a concrete
    /// container so the split view always sees exactly two children; when
    /// hidden, the sidebar collapses to zero width instead of disappearing.
    ///
    /// The width is pinned (not `minWidth`/`idealWidth`/`maxWidth`) so the
    /// split view can't re-derive it from the sidebar's content — otherwise
    /// selecting a different document shifts the divider as the fitting width
    private var documentsSidebar: some View {
        VStack(spacing: 0) {
            List(state.documents, id: \.id, selection: docSelection) { doc in
                Label(doc.title.isEmpty ? "Untitled document" : doc.title, systemImage: "list.bullet")
                    .onDrag { NSItemProvider(object: "nested-doc:\(doc.id)" as NSString) }
                    // Top/bottom halves are separate drop zones (insert above /
                    // below), so no geometry measuring is needed and the list
                    // end stays reachable via the last row's bottom half.
                    .background {
                        VStack(spacing: 0) {
                            Color.clear
                                .contentShape(Rectangle())
                                .onDrop(of: [.text], delegate: NestedDocDropDelegate(state: state, targetId: doc.id, below: false))
                            Color.clear
                                .contentShape(Rectangle())
                                .onDrop(of: [.text], delegate: NestedDocDropDelegate(state: state, targetId: doc.id, below: true))
                        }
                    }
                    .listRowBackground(
                        state.docDropTargetId == doc.id ? Color.accentColor.opacity(0.15) : Color.clear
                    )
                    .overlay(alignment: state.docDropBelow ? .bottom : .top) {
                        if state.docDropTargetId == doc.id {
                            Rectangle()
                                .fill(Color.accentColor)
                                .frame(height: 2)
                        }
                    }
                    .contextMenu {
                        Button {
                            state.copyDocumentAsMarkdown(id: doc.id)
                        } label: {
                            Label("Copy as Markdown", systemImage: "doc.on.doc")
                        }
                        Button {
                            state.exportDocumentToJson(document: doc)
                        } label: {
                            Label("Export to JSON…", systemImage: "square.and.arrow.up")
                        }
                        Divider()
                        Button {
                            forceRequest = NestedSidebarForceRequest(action: .push, document: doc)
                        } label: {
                            Label("Force Push to Cloud", systemImage: "icloud.and.arrow.up")
                        }
                        .disabled(sync.uiState.status == .syncing)
                        Button {
                            forceRequest = NestedSidebarForceRequest(action: .pull, document: doc)
                        } label: {
                            Label("Force Pull from Cloud", systemImage: "icloud.and.arrow.down")
                        }
                        .disabled(sync.uiState.status == .syncing)
                        Divider()
                        Button("Rename") { renameDoc = doc; showRename = true }
                        Button("Delete", role: .destructive) { deleteDoc = doc }
                    }
            }
            .listStyle(.sidebar)
            .scrollContentBackground(.hidden)
            .alert(
                forceRequest?.action == .pull ? "Force pull from cloud?" : "Force push to cloud?",
                isPresented: Binding(
                    get: { forceRequest != nil },
                    set: { if !$0 { forceRequest = nil } }
                )
            ) {
                if let request = forceRequest {
                    Button(request.action == .pull ? "Force Pull" : "Force Push", role: .destructive) {
                        forceRequest = nil
                        // Commit any open inline edit first: a force pull can
                        // remove the row being edited.
                        state.commitEditing()
                        switch request.action {
                        case .push:
                            NestedFirestoreSync.shared.forcePush(documentId: request.document.id)
                        case .pull:
                            NestedFirestoreSync.shared.forcePull(documentId: request.document.id)
                        }
                    }
                }
                Button("Cancel", role: .cancel) { forceRequest = nil }
            } message: {
                if let request = forceRequest {
                    Text(forceMessage(for: request))
                }
            }
            Divider()
            Divider()
            Button {
                newDocTitle = ""
                showNewDoc = true
            } label: {
                Label("New document", systemImage: "plus")
            }
            .buttonStyle(.plain)
            .padding(.horizontal, 8)
            .padding(.top, 8)

            Button {
                state.importDocumentFromJson()
            } label: {
                Label("Import from JSON…", systemImage: "square.and.arrow.down")
            }
            .buttonStyle(.plain)
            .padding(.horizontal, 8)
            .padding(.vertical, 6)
            Divider()
            nestedDocsSyncRow
                .padding(12)
        }
    }

    /// Sidebar document reorder: each row's top/bottom half is a drop zone
    /// (insert above / below the row). Hover highlights the row with an
    /// insertion edge, so the landing spot is always visible.
    struct NestedDocDropDelegate: DropDelegate {
        let state: NestedEditorState
        let targetId: String
        let below: Bool

        func validateDrop(info: DropInfo) -> Bool {
            info.hasItemsConforming(to: [.text])
        }

        func dropUpdated(info: DropInfo) -> DropProposal? {
            DropProposal(operation: .move)
        }

        func dropEntered(info: DropInfo) {
            state.showDocDropTarget(id: targetId, below: below)
        }

        func dropExited(info: DropInfo) {
            if state.docDropTargetId == targetId {
                state.clearDocDropTarget()
            }
        }

        func performDrop(info: DropInfo) -> Bool {
            // Clear first on every path: foreign payloads and torn-down
            // sessions otherwise strand the highlight.
            state.clearDocDropTarget()
            guard let provider = info.itemProviders(for: [.text]).first else { return false }
            _ = provider.loadObject(ofClass: NSString.self) { payload, _ in
                guard let s = payload as? String, s.hasPrefix("nested-doc:") else { return }
                let dragged = String(s.dropFirst("nested-doc:".count))
                DispatchQueue.main.async {
                    state.moveDocument(draggedId: dragged, onto: targetId, below: below)
                }
            }
            return true
        }
    }

    private func createDoc() {
        let t = newDocTitle.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !t.isEmpty else { return }
        state.createDocument(title: t)
        showNewDoc = false
    }

    /// Confirmation copy for the sidebar force-sync actions. Both directions
    /// are destructive on the side that loses.
    private func forceMessage(for request: NestedSidebarForceRequest) -> String {
        let title = request.document.title.isEmpty ? "Untitled document" : request.document.title
        switch request.action {
        case .push:
            return "Replace the cloud copy of “\(title)” with this Mac's version? Changes made on other devices will be overwritten."
        case .pull:
            return "Delete the copy of “\(title)” on this Mac and download the cloud version? Local changes that have not been synced will be lost."
        }
    }

    /// Manual sync row for the document list (no auto-sync).
    /// List sync reports `documentId == nil`, so open-document status
    /// never leaks into this row.
    @ViewBuilder
    private var nestedDocsSyncRow: some View {
        let isListSync = sync.uiState.documentId == nil
        let syncing = isListSync && sync.uiState.status == .syncing
        HStack(spacing: 6) {
            Button {
                NestedFirestoreSync.shared.syncDocumentsNow()
            } label: {
                Label("Sync", systemImage: "arrow.clockwise")
            }
            .buttonStyle(.plain)
            .foregroundStyle(.secondary)
            .help("Sync the document list")
            .disabled(syncing)
            Spacer()
            VStack(alignment: .trailing, spacing: 0) {
                Group {
                    switch sync.uiState.status {
                    case .syncing where isListSync:
                        Text("Syncing…")
                    case .synced where isListSync:
                        if let at = sync.uiState.lastSyncedAt {
                            Text("Synced \(at.formatted(date: .omitted, time: .shortened))")
                        } else {
                            Text("Synced")
                        }
                    case .offline where isListSync:
                        Text("Offline")
                    case .error where isListSync:
                        Text(sync.uiState.message ?? "Failed")
                    default:
                        EmptyView()
                    }
                }
                .font(.caption)
                .foregroundStyle(.secondary)
                .lineLimit(1)
                if account.isAnonymous {
                    Text("Sign in Settings to share between devices")
                        .font(.caption2)
                        .foregroundStyle(.tertiary)
                        .lineLimit(1)
                } else if let email = account.email {
                    Text(email)
                        .font(.caption2)
                        .foregroundStyle(.tertiary)
                        .lineLimit(1)
                        .truncationMode(.middle)
                }
            }
        }
    }
}
