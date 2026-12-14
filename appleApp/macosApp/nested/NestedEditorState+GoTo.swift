//
//  NestedEditorState+GoTo.swift
//  macosApp — NestedEditorState+GoTo.swift — command-palette Go-to search and preview
//

import SwiftUI
import Shared

@MainActor
extension NestedEditorState {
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

    func closeGoTo(commit: Bool) {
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
    func flushGoToSearch() {
        let query = goToQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !query.isEmpty, query != goToResultsQuery else { return }
        goToTask?.cancel()
        computeGoToResults(query: query)
    }

    func scheduleGoToSearch() {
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

    func computeGoToResults(query: String) {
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
            if !title.isEmpty,
               let score = goToScore(lower: searchableLowerText(for: node.item), queryLower: queryLower) {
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

    func goToScore(lower: String, queryLower: String) -> Int? {
        if lower == queryLower { return 0 }
        if lower.hasPrefix(queryLower) { return 1 }
        let startsWord = lower
            .split(whereSeparator: { !$0.isLetter && !$0.isNumber })
            .contains { $0.hasPrefix(queryLower) }
        if startsWord { return 2 }
        if lower.contains(queryLower) { return 3 }
        return nil
    }

    func previewGoToResult(_ result: NestedGoToResult) {
        selectedId = result.id
        helper.expandAncestors(documentId: selectedDocId, itemId: result.id)
        searchRevealId = result.id
        markSearchRevealIfVisible()
    }

    /// Keep the selection branch and Focus Selection snapshot in sync. The
}
