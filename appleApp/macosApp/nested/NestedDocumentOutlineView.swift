//
//  NestedDocumentOutlineView.swift
//  macosApp — compact two-level document outline map in the sidebar
//

import SwiftUI
import Shared

struct NestedDocumentOutlineView: View {
    let state: NestedEditorState

    private struct OutlineEntry: Identifiable {
        let id: String
        let title: String
        let depth: Int
    }

    private var entries: [OutlineEntry] {
        guard let roots = state.tree?.rootNodes else { return [] }
        var out: [OutlineEntry] = []
        out.reserveCapacity(roots.reduce(0) { $0 + 1 + $1.children.count })
        for root in roots {
            out.append(entry(for: root, depth: 0))
            for child in root.children {
                out.append(entry(for: child, depth: 1))
            }
        }
        return out
    }

    private func entry(for node: NestedItemNode, depth: Int) -> OutlineEntry {
        let raw = node.item.text.trimmingCharacters(in: .whitespacesAndNewlines)
        let title = raw.isEmpty ? "Untitled item" : raw
        return OutlineEntry(id: node.item.id, title: title, depth: depth)
    }

    var body: some View {
        Group {
            if state.selectedDocId.isEmpty {
                emptyState("No document open")
            } else if entries.isEmpty {
                emptyState("No items")
            } else {
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 1) {
                        ForEach(entries) { entry in
                            Button {
                                state.jumpToOutlineItem(id: entry.id)
                            } label: {
                                Text(renderInlineMarkdown(entry.title))
                                    .font(.system(size: 12, weight: entry.depth == 0 ? .bold : .regular))
                                    .lineLimit(1)
                                    .truncationMode(.tail)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .padding(.leading, CGFloat(entry.depth) * 14)
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 4)
                                    .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            .help(entry.title)
                        }
                    }
                    .padding(.vertical, 4)
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func emptyState(_ message: String) -> some View {
        Text(message)
            .font(.callout)
            .foregroundStyle(.secondary)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .center)
    }
}
