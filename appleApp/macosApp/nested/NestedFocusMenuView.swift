//
//  NestedFocusMenuView.swift
//  macosApp — focus list for the menu-bar popover.
//
//  Same recipe as the Android `NestedFocusWidget`: the selected document's
//  high-priority subtrees, Today Focus subtrees, or both, limited to a few
//  descendant levels, with checked rows hidden. Tapping a row opens the
//  Nested Lists window at that document.
//

import SwiftUI
import Shared

struct NestedFocusMenuView: View {
    @ObservedObject var state: NestedFocusMenuState
    let onOpenDocument: (String) -> Void
    let onOpenEditor: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 4) {
                Spacer(minLength: 4)
                Button(action: onOpenEditor) {
                    Image(systemName: "arrow.up.forward.app")
                        .font(.system(size: 12))
                }
                .buttonStyle(.plain)
                .foregroundStyle(.secondary)
                .help("Open Nested Lists")
                .accessibilityLabel("Open Nested Lists")
                Button {
                    state.refresh()
                } label: {
                    Image(systemName: "arrow.clockwise")
                        .font(.system(size: 12))
                }
                .buttonStyle(.plain)
                .foregroundStyle(.secondary)
                .help("Refresh focus items")
                .accessibilityLabel("Refresh focus items")
            }

            if state.hasDocuments {
                HStack(spacing: 6) {
                    documentMenu
                    Spacer(minLength: 4)
                    sourceMenu
                    if !state.sources.isEmpty {
                        depthMenu
                    }
                }
            }

            content
        }
    }

    @ViewBuilder
    private var content: some View {
        if state.isLoading && state.rows.isEmpty {
            HStack(spacing: 6) {
                ProgressView()
                    .controlSize(.small)
                Text("Loading…")
                    .font(.callout)
                    .foregroundStyle(.secondary)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.vertical, 6)
        } else if !state.hasDocuments {
            emptyText("No nested documents")
        } else if state.rows.isEmpty {
            emptyText(emptyMessage)
        } else {
            let documentId = state.selectedDocumentId
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 0) {
                    ForEach(state.rows) { row in
                        NestedFocusRowView(row: row)
                            .onTapGesture {
                                onOpenDocument(documentId)
                            }
                            .accessibilityAddTraits(.isButton)
                            .accessibilityHint("Opens this document in Nested Lists")
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .frame(maxHeight: .infinity)
        }
    }

    private var emptyMessage: String {
        if state.sources.isEmpty { return "Choose a source" }
        let high = state.sources.contains(.highPriority)
        let today = state.sources.contains(.todayFocus)
        if high && today { return "Nothing to focus" }
        if today { return "No today focus items" }
        return "No high-priority items"
    }

    private func emptyText(_ text: String) -> some View {
        Text(text)
            .font(.callout)
            .foregroundStyle(.secondary)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.vertical, 6)
    }

    private var sourceMenu: some View {
        Menu {
            ForEach(NestedFocusSourceOption.allCases) { option in
                Toggle(
                    option.label,
                    isOn: Binding(
                        get: { state.sources.contains(option) },
                        set: { state.setSource(option, enabled: $0) }
                    )
                )
            }
        } label: {
            Text(state.sourcesLabel)
                .font(.caption)
                .lineLimit(1)
                .foregroundStyle(.primary)
                .padding(.horizontal, 7)
                .padding(.vertical, 3)
                .background(
                    RoundedRectangle(cornerRadius: 6)
                        .fill(Color.secondary.opacity(0.14))
                )
        }
        .menuStyle(.borderlessButton)
        .fixedSize()
        .accessibilityLabel("Focus source")
        .help("Show high-priority items, Today Focus, or both")
    }

    private var documentMenu: some View {
        Menu {
            ForEach(state.documents, id: \.id) { document in
                Button {
                    state.select(documentId: document.id)
                } label: {
                    if document.id == state.selectedDocumentId {
                        Label(document.title, systemImage: "checkmark")
                    } else {
                        Text(document.title)
                    }
                }
            }
        } label: {
            HStack(spacing: 3) {
                Image(systemName: "doc.text")
                    .font(.caption)
                Text(state.selectedDocument?.title ?? "Choose document")
                    .lineLimit(1)
                    .truncationMode(.middle)
                Image(systemName: "chevron.down")
                    .font(.system(size: 8, weight: .semibold))
            }
            .foregroundStyle(.secondary)
            .frame(maxWidth: 200, alignment: .leading)
        }
        .menuStyle(.borderlessButton)
        .fixedSize(horizontal: false, vertical: true)
        .accessibilityLabel("Focus document")
        .help("Choose the nested document to watch")
    }

    private var depthMenu: some View {
        Menu {
            ForEach(Array(NestedFocusMenuState.depthRange), id: \.self) { depth in
                Button {
                    state.maxDepth = depth
                } label: {
                    if depth == state.maxDepth {
                        Label(Self.depthLabel(depth), systemImage: "checkmark")
                    } else {
                        Text(Self.depthLabel(depth))
                    }
                }
            }
        } label: {
            HStack(spacing: 3) {
                Image(systemName: "list.bullet.indent")
                    .font(.caption)
                Text(Self.depthLabel(state.maxDepth))
                    .lineLimit(1)
            }
            .foregroundStyle(.secondary)
        }
        .menuStyle(.borderlessButton)
        .fixedSize()
        .accessibilityLabel("Focus depth")
        .help("Levels of descendants shown below each focus item")
    }

    private static func depthLabel(_ depth: Int) -> String {
        depth == 1 ? "1 level" : "\(depth) levels"
    }
}

/// Read-only mirror of the editor row's visual language: ancestry guides,
/// guide dot/ring (or its emoji/symbol), checkbox, priority, label and rich
/// text. Editing, drag/drop, selection and metadata stay in the full editor.
private struct NestedFocusRowView: View {
    /// Mirrors the editor's guide grid: 16pt per level with the 1pt line at
    /// x = 10, and a 20pt dot slot whose center also sits at x = 10.
    private enum Layout {
        static let indentStep: CGFloat = 16
        static let guideInset: CGFloat = 10
        static let dotColumnWidth: CGFloat = 20
        static let dotColumnHeight: CGFloat = 18
        static let dotTopPadding: CGFloat = 2
        static let continuationTop: CGFloat = 15
        static let badgeHeight: CGFloat = 18
    }

    let row: NestedFocusDisplayRow

    @State private var hovering = false

    private var item: NestedListItem { row.item }

    private var guideBaseColor: Color {
        nestedGuideBaseColor(row.depth, override: item.guideDotColor)
    }

    private var hidesLeafDot: Bool {
        item.block == .outline &&
            !row.hasChildren &&
            row.numberText == nil &&
            GuideDot.shared.isNoDot(raw: item.guideDot)
    }

    var body: some View {
        HStack(alignment: .top, spacing: 0) {
            indentGuides
            Group {
                if item.block == .outline && !hidesLeafDot {
                    guideDot
                } else {
                    Color.clear
                }
            }
            .frame(width: Layout.dotColumnWidth, height: Layout.dotColumnHeight, alignment: .center)
            .padding(.top, Layout.dotTopPadding)
            contentRow
        }
        .background(alignment: .topLeading) {
            continuationGuide
        }
        .background(
            RoundedRectangle(cornerRadius: 6)
                .fill(hovering ? Color.primary.opacity(0.055) : Color.clear)
        )
        .contentShape(Rectangle())
        .onHover { hovering = $0 }
        .animation(.easeOut(duration: 0.12), value: hovering)
        .help(plainText)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(accessibilityText)
    }

    private var indentGuides: some View {
        ForEach(0..<row.depth, id: \.self) { level in
            Group {
                if row.ancestorBlocks[level] == .outline {
                    NestedGuideLine()
                        .stroke(
                            nestedGuideColor(
                                nestedGuideBaseColor(level, override: row.ancestorGuideColors[level])
                            ),
                            style: StrokeStyle(
                                lineWidth: 1,
                                lineCap: .round,
                                dash: row.ancestorGuideStyles[level].guideDash
                            )
                        )
                } else {
                    Color.clear
                }
            }
            .frame(width: 1)
            .padding(.leading, Layout.guideInset)
            .frame(width: Layout.indentStep, alignment: .leading)
        }
    }

    @ViewBuilder
    private var guideDot: some View {
        if let symbolKey = GuideDot.shared.symbolKey(raw: item.guideDot) {
            if row.hasChildren {
                ZStack {
                    parentRing(diameter: 18)
                    Image(systemName: appSymbol(symbolKey))
                        .font(.system(size: 10))
                        .foregroundStyle(guideBaseColor)
                }
            } else {
                Image(systemName: appSymbol(symbolKey))
                    .font(.system(size: 11))
                    .foregroundStyle(guideBaseColor)
            }
        } else if let emoji = GuideDot.shared.emoji(raw: item.guideDot) {
            if row.hasChildren {
                ZStack {
                    parentRing(diameter: 18)
                    Text(emoji)
                        .font(.system(size: 10))
                }
            } else {
                Text(emoji)
                    .font(.system(size: 12))
            }
        } else if let number = row.numberText {
            // Numbered level, compact enough for the 20pt guide slot: a
            // circle for one/two characters and a capsule beyond that, with
            // the parent ring drawn around it.
            let isCapsule = number.count >= 3
            let badgeWidth: CGFloat = isCapsule ? 20 : 18
            let fontScale: CGFloat = {
                switch number.count {
                case ...2: return 10
                case 3: return 8.5
                case 4: return 7.5
                default: return 6.5
                }
            }()
            ZStack {
                if isCapsule {
                    RoundedRectangle(cornerRadius: 5)
                        .fill(guideBaseColor.opacity(0.16))
                    if row.hasChildren {
                        RoundedRectangle(cornerRadius: 5)
                            .stroke(nestedDotColor(guideBaseColor), lineWidth: 1)
                    }
                } else {
                    Circle()
                        .fill(guideBaseColor.opacity(0.16))
                    if row.hasChildren {
                        Circle()
                            .stroke(nestedDotColor(guideBaseColor), lineWidth: 1)
                    }
                }
                Text(number)
                    .font(.system(size: fontScale, weight: .semibold))
                    .monospacedDigit()
                    .foregroundStyle(.primary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
                    .padding(.horizontal, 1)
            }
            .frame(width: badgeWidth, height: Layout.badgeHeight)
        } else if row.hasChildren {
            ZStack {
                parentRing(diameter: 11)
                Circle()
                    .fill(guideBaseColor.opacity(0.55))
                    .frame(width: 3.5, height: 3.5)
            }
        } else {
            Circle()
                .fill(nestedDotColor(guideBaseColor, isLeafDot: true))
                .frame(width: 5.5, height: 5.5)
        }
    }

    private func parentRing(diameter: CGFloat) -> some View {
        Circle()
            .stroke(guideBaseColor.opacity(0.85), lineWidth: 1.2)
            .frame(width: diameter, height: diameter)
    }

    private var contentRow: some View {
        HStack(alignment: .top, spacing: 5) {
            if item.checkboxEnabled && item.block == .outline {
                Image(systemName: item.checked ? "checkmark.square.fill" : "square")
                    .font(.system(size: 12))
                    .foregroundStyle(item.checked ? Color.accentColor : .secondary)
                    .padding(.top, 2)
            }
            if let hex = item.priority.priorityHex(),
               let color = Color(nestedHex: hex) {
                Image(systemName: "flag.fill")
                    .imageScale(.small)
                    .foregroundStyle(color)
                    .padding(.top, 3)
                    .help("Priority: \(item.priority.name)")
            }
            if let label = item.label, !label.isEmpty {
                Text(label)
                    .font(.caption2.weight(.medium))
                    .lineLimit(1)
                    .truncationMode(.tail)
                    .padding(.horizontal, 5)
                    .padding(.vertical, 2)
                    .background(Color.accentColor.opacity(0.15), in: Capsule())
                    .frame(maxWidth: 110, alignment: .leading)
                    .fixedSize(horizontal: true, vertical: false)
                    .help("Label: \(label)")
            }
            text
        }
        .padding(.vertical, 3)
        .padding(.trailing, 4)
    }

    private var text: some View {
        Text(item.text.isEmpty ? AttributedString("Untitled item") : renderInlineMarkdown(item.text))
            .font(nestedRowFont(item.textStyle, size: item.textSize, block: item.block, fontFamily: item.fontFamily))
            .foregroundStyle(textColor)
            .strikethrough((item.checked && item.block == .outline) || item.textStyle.strikethrough)
            .underline(item.textStyle.underline)
            .lineLimit(2)
            .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var textColor: Color {
        if item.checked { return .secondary }
        let base: Color = item.textColor != NestedColorToken.default_
            ? nestedTokenColor(item.textColor)
            : .primary
        let quiet = item.textStyle.italic || item.block == .quote
        return base.opacity(quiet ? 0.72 : 1.0)
    }

    /// Rich-text markers stripped, used for the tooltip and VoiceOver.
    private var plainText: String {
        let parsed = RichTextKt.parseRichText(input: item.text).text
        return parsed.isEmpty ? "Untitled item" : parsed
    }

    private var accessibilityText: String {
        var parts: [String] = []
        if item.checkboxEnabled {
            parts.append(item.checked ? "Checked" : "Not checked")
        }
        parts.append(plainText)
        if let number = row.numberText {
            parts.append("Number \(number)")
        }
        if item.priority == TaskPriority.high {
            parts.append("High priority")
        }
        if let label = item.label, !label.isEmpty {
            parts.append("Label \(label)")
        }
        return parts.joined(separator: ", ")
    }

    @ViewBuilder
    private var continuationGuide: some View {
        if row.hasChildren && item.block == .outline {
            NestedGuideLine()
                .stroke(
                    nestedGuideColor(guideBaseColor),
                    style: StrokeStyle(
                        lineWidth: 1,
                        lineCap: .round,
                        dash: item.guideStyle.guideDash
                    )
                )
                .frame(width: 1)
                .padding(.top, Layout.continuationTop)
                .padding(.leading, CGFloat(row.depth) * Layout.indentStep + Layout.guideInset)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        }
    }
}
