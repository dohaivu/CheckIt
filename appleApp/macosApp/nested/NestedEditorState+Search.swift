//
//  NestedEditorState+Search.swift
//  macosApp — NestedEditorState+Search.swift — search matching, highlights, and match jumping
//

import SwiftUI
import Shared

@MainActor
extension NestedEditorState {
    // MARK: - Search matches

    /// Fast path for typing in Highlight mode: the tree structure does not
    /// change, so update the highlight map instead of re-flattening the
    /// outline and rebuilding every row.
    func refreshSearchHighlights() {
        let query = appliedQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        let (matches, currentMatchId) = updateSearchMatches(roots: currentFilteredRoots, query: query)
        searchHighlights = makeSearchHighlights(
            query: query,
            matches: matches,
            currentId: currentMatchId
        )
        markSearchRevealIfVisible()
    }

    /// Result rows for [query] in document order, including collapsed
    /// descendants. Titles only; matches rendered inline text so highlighted
    /// ranges line up with what the row shows.
    func searchMatches(in roots: [NestedItemNode], query: String) -> [String] {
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

    func itemMatchesSearch(_ item: NestedListItem, query: String) -> Bool {
        let rendered = searchableText(for: item)
        guard !rendered.isEmpty else { return false }
        return rendered.range(of: query, options: [.caseInsensitive]) != nil
    }

    /// Rendered plain title, cached by item timestamp. Shared by search and
    /// the Go-to palette so both match the same text.
    func searchableText(for item: NestedListItem) -> String {
        cachedSearchableText(for: item).text
    }

    /// Lowercased rendered title, cached alongside the plain title.
    func searchableLowerText(for item: NestedListItem) -> String {
        cachedSearchableText(for: item).lower
    }

    func cachedSearchableText(
        for item: NestedListItem
    ) -> (updatedAt: Int64, text: String, lower: String) {
        if let cached = searchTextCache[item.id], cached.updatedAt == item.updatedAtMillis {
            return cached
        }
        guard !item.text.isEmpty else {
            let empty = (updatedAt: item.updatedAtMillis, text: "", lower: "")
            searchTextCache[item.id] = empty
            return empty
        }
        let rendered = String(renderInlineMarkdown(item.text).characters)
        let entry = (updatedAt: item.updatedAtMillis, text: rendered, lower: rendered.lowercased())
        searchTextCache[item.id] = entry
        return entry
    }

    func markSearchRevealIfVisible() {
        guard let id = searchRevealId, visibleRowIndex(id) != nil else { return }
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
    func updateCurrentSearchHighlight(newId: String) {
        guard var updated = searchHighlights[newId] else { return }
        var next = searchHighlights
        for (id, var highlight) in next where highlight.isCurrent && id != newId {
            highlight.isCurrent = false
            next[id] = highlight
        }
        if !updated.isCurrent {
            updated.isCurrent = true
            next[newId] = updated
        }
        if next != searchHighlights {
            searchHighlights = next
        }
    }
}
