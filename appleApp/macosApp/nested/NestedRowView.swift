//
//  NestedRowView.swift
//  macosApp — one outline row + shared display helpers.
//

import SwiftUI
import AppKit
import Shared
import UniformTypeIdentifiers

// MARK: - Display mappings (mirror NestedListScreen.kt)

func nestedTokenColor(_ token: NestedColorToken) -> Color {
    guard let hex = token.hex(), let color = Color(nestedHex: hex) else {
        return .secondary
    }
    return color
}

/// Highlighter pigment mixed over the canvas at
/// `EffectiveRowVisuals.HIGHLIGHTER_TINT_FRACTION`; mirrors Compose.
func nestedHighlighterColor(_ token: NestedColorToken) -> Color {
    guard let hex = token.highlighterInkHex(), let color = Color(nestedHex: hex) else {
        return nestedTokenColor(token)
    }
    return color
}

/// Slightly lift pale swatches and soften dark ones so every paper tint has
/// similar presence on the warm canvas.
private func nestedAdjustedBackgroundAlpha(_ token: NestedColorToken, base: Double) -> Double {
    guard let hex = token.hex() else { return base }
    var s = hex.trimmingCharacters(in: .whitespacesAndNewlines)
    if s.hasPrefix("#") { s.removeFirst() }
    guard s.count == 6, let v = UInt32(s, radix: 16) else { return base }
    func linear(_ channel: UInt32) -> Double {
        let x = Double(channel) / 255.0
        return x <= 0.04045 ? x / 12.92 : pow((x + 0.055) / 1.055, 2.4)
    }
    let r = linear((v >> 16) & 0xFF)
    let g = linear((v >> 8) & 0xFF)
    let b = linear(v & 0xFF)
    let luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b
    let factor = min(1.20, max(0.90, 0.90 + (luminance - 0.15) / 0.15 * 0.30))
    return base * factor
}

func nestedRowFont(
    _ style: NestedTextStyle,
    size: NestedTextSize,
    block: NestedBlockKind = .outline,
    fontFamily: NestedFontFamily = .default_
) -> Font {
    let basePointSize: CGFloat
    switch size {
    case .small: basePointSize = 12
    case .normal: basePointSize = 14
    case .medium: basePointSize = 16
    case .large: basePointSize = 22
    case .extralarge: basePointSize = 24
    case .huge: basePointSize = 28
    default: basePointSize = 14
    }
    // Hand runs optically smaller than the sans default.
    let pointSize = fontFamily == .hand ? basePointSize + 1 : basePointSize
    let weight: Font.Weight = style.bold ? .bold : .regular
    var font: Font
    switch fontFamily {
    case .hand:
        if NSFont(name: "Bradley Hand", size: pointSize) != nil {
            font = Font.custom("Bradley Hand", size: pointSize)
        } else {
            font = Font.system(size: pointSize, weight: weight, design: .serif).italic()
        }
    case .serif:
        font = Font.system(size: pointSize, weight: weight, design: .serif)
    case .mono:
        font = Font.system(size: pointSize, weight: weight, design: .monospaced)
    default:
        font = Font.system(size: pointSize, weight: weight, design: .default)
    }
    if style.italic || block == .quote {
        font = font.italic()
    }
    return font
}

// MARK: - Symbol & Callout display mappings (mirror AppSymbols.kt & NestedCalloutVisuals.kt)

/// Global SF Symbol lookup via the shared central `AppSymbols` registry.
func appSymbol(_ key: String) -> String {
    AppSymbols.shared.sfSymbol(key: key)
}

/// SF Symbol for the shared `NestedCalloutSpec.iconKey`.
func nestedCalloutSymbol(_ key: String) -> String {
    appSymbol(key)
}

/// Tinted symbol for the callout picker rows. `None` keeps a muted icon so the
/// reset row lines up with the kinds, matching Android's picker.
func nestedCalloutMenuImage(_ style: NestedCalloutStyle) -> NSImage? {
    let symbol: String
    let color: NSColor
    if let spec = style.spec() {
        symbol = nestedCalloutSymbol(spec.iconKey)
        color = spec.accent.hex().flatMap { NSColor(nestedHex: $0) } ?? .secondaryLabelColor
    } else {
        symbol = "megaphone"
        color = .secondaryLabelColor
    }
    let configuration = NSImage.SymbolConfiguration(pointSize: 13, weight: .regular)
        .applying(NSImage.SymbolConfiguration(paletteColors: [color]))
    guard let image = NSImage(
        systemSymbolName: symbol,
        accessibilityDescription: nil
    )?.withSymbolConfiguration(configuration) else { return nil }
    image.isTemplate = false
    return image
}

/// Height of the Tab title badge. Fixed so its vertical center can sit on the
/// card's top border; the row reserves half of it above the card so the upper
/// half can overhang.
private let nestedCalloutBadgeHeight: CGFloat = 20

/// Row title treatment. Panel and Text use an uppercase eyebrow, Tab a filled
/// badge sitting on the card's top border at the leading edge, and Rail an
/// inline accent label next to the icon.
@ViewBuilder
func nestedCalloutHeader(
    iconKey: String?,
    placement: NestedCalloutTitlePlacement,
    title: String,
    accent: Color,
    focusOpacity: Double,
    canvas: Color
) -> some View {
    switch placement {
    case NestedCalloutTitlePlacement.eyebrow:
        HStack(spacing: 4) {
            if let iconKey {
                Image(systemName: nestedCalloutSymbol(iconKey))
                    .font(.system(size: 10, weight: .semibold))
            }
            Text(title.uppercased())
                .font(.system(size: 10, weight: .bold))
                .tracking(0.8)
        }
        .foregroundStyle(accent)
        .opacity(focusOpacity)
    case NestedCalloutTitlePlacement.toptab:
        HStack(spacing: 4) {
            if let iconKey {
                Image(systemName: nestedCalloutSymbol(iconKey))
                    .font(.system(size: 10, weight: .semibold))
            }
            Text(title)
                .font(.system(size: 10, weight: .semibold))
                .lineLimit(1)
                .truncationMode(.tail)
        }
        .foregroundStyle(accent)
        .opacity(focusOpacity)
        .frame(height: nestedCalloutBadgeHeight)
        .padding(.horizontal, 7)
        .background {
            ZStack {
                canvas
                accent.opacity(0.16 * focusOpacity)
            }
            .clipShape(RoundedRectangle(cornerRadius: 5))
        }
    case NestedCalloutTitlePlacement.inline_:
        HStack(spacing: 5) {
            if let iconKey {
                Image(systemName: nestedCalloutSymbol(iconKey))
                    .font(.system(size: 11, weight: .semibold))
            }
            Text(title).font(.system(size: 11, weight: .semibold))
        }
        .foregroundStyle(accent)
        .opacity(focusOpacity)
    default:
        EmptyView()
    }
}

extension Color {
    init?(nestedHex hex: String) {
        var s = hex.trimmingCharacters(in: .whitespacesAndNewlines)
        if s.hasPrefix("#") { s.removeFirst() }
        guard s.count == 6, let v = UInt32(s, radix: 16) else { return nil }
        self.init(
            red: Double((v >> 16) & 0xFF) / 255.0,
            green: Double((v >> 8) & 0xFF) / 255.0,
            blue: Double(v & 0xFF) / 255.0
        )
    }
}

// MARK: - Palette (match NestedListScreen reference, tuned for long sessions)
//
// Warm paper canvas instead of near-white: it cuts blue-light glare while
// keeping dark-ink contrast, which fatigues less over hours. Guides cycle
// one muted color per depth; the toggle ring/dot uses the same depth color
// so the eye can follow nesting by hue. Both stay faint by default and only
// the active row (see `isEmphasized`) draws them at full strength.

let nestedDepthSolids: [Color] = [
    Color(red: 0xD9 / 255.0, green: 0x7F / 255.0, blue: 0x5F / 255.0), // 0 terracotta
    Color(red: 0x7E / 255.0, green: 0xA3 / 255.0, blue: 0x8A / 255.0), // 1 sage
    Color(red: 0x7B / 255.0, green: 0x9E / 255.0, blue: 0xBD / 255.0), // 2 dusty blue
    Color(red: 0xC0 / 255.0, green: 0x9F / 255.0, blue: 0x5E / 255.0), // 3 warm sand
]
let nestedDotColor = nestedDepthSolids[0]
/// Reading palette colors (canvas, ink, selection, focus wash) are supplied
/// per-screen via `NestedReadingTheme` / `NestedReadingPalette`.

// Guides and dots are quiet by default: the depth hue is a hint, not a
// statement. The active row (selected or editing) promotes its own guides
// and spine to full strength so the eye can follow the branch, without
// repainting the whole outline.
let nestedGuideSubtleOpacity = 0.18
let nestedGuideStrongOpacity = 0.92
let nestedDotSubtleOpacity = 0.5
let nestedLeafDotSubtleOpacity = 0.35

/// Minimum card width so very short nodes and decorative shapes do not
/// collapse into slivers.
private let nestedCardMinWidth: CGFloat = 44
/// Horizontal indent per outline depth. Single source so the row guides,
/// drop indicator, and `resolveDropTarget` depth snapping cannot drift.
let nestedIndentWidth: CGFloat = 16
/// Guide-dot center at depth 0, as positioned by the toggle slot.
let nestedDotCenterOffset: CGFloat = 11

func nestedDepthColor(_ depth: Int) -> Color {
    nestedDepthSolids[depth % nestedDepthSolids.count]
}

func nestedGuideColor(_ level: Int, emphasized: Bool = false) -> Color {
    nestedGuideColor(nestedDepthColor(level), emphasized: emphasized)
}

func nestedGuideColor(_ color: Color, emphasized: Bool = false) -> Color {
    color.opacity(emphasized ? nestedGuideStrongOpacity : nestedGuideSubtleOpacity)
}

/// Quiet by default; `emphasized` restores the solid depth color.
func nestedDotForDepth(_ depth: Int, emphasized: Bool = false) -> Color {
    nestedDotColor(nestedDepthColor(depth), emphasized: emphasized)
}

func nestedDotColor(_ color: Color, emphasized: Bool = false, isLeafDot: Bool = false) -> Color {
    color.opacity(emphasized ? 1.0 : (isLeafDot ? nestedLeafDotSubtleOpacity : nestedDotSubtleOpacity))
}

func nestedGuideBaseColor(_ depth: Int, override: NestedColorToken?) -> Color {
    guard let token = override, token != .default_, let hex = token.hex(), let color = Color(nestedHex: hex) else {
        return nestedDepthColor(depth)
    }
    return color
}

extension NestedGuideStyle {
    /// Dash lengths in points matching `NestedGuideStyle.toPathEffect` in
    /// NestedItemRow.kt so Compose and SwiftUI share one pattern.
    var guideDash: [CGFloat] {
        switch self {
        case NestedGuideStyle.dashed: return [4.5, 3]
        case NestedGuideStyle.dotted: return [0.5, 2.8]
        default: return []
        }
    }
}

/// One vertical guide segment drawn as a stroked path so dashed and dotted
/// styles are possible; the default solid style is the same 1pt line as before.
struct NestedGuideLine: Shape {
    func path(in rect: CGRect) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: rect.midX, y: rect.minY))
        path.addLine(to: CGPoint(x: rect.midX, y: rect.maxY))
        return path
    }
}

private let nestedDateFormatter: DateFormatter = {
    let fmt = DateFormatter()
    fmt.dateStyle = .medium
    fmt.timeStyle = .none
    return fmt
}()

struct NestedDateLabel {
    let text: String
    let isOverdue: Bool
}

func nestedDateLabel(
    startDays: Int64?,
    endDays: Int64?,
    hasMissedDeadline: Bool
) -> NestedDateLabel? {
    guard startDays != nil || endDays != nil else { return nil }
    func s(_ d: Int64) -> String { nestedDateFormatter.string(from: nestedDate(fromEpochDays: d)) }
    let text: String
    switch (startDays, endDays) {
    case let (.some(a), .some(b)): text = a == b ? s(a) : "\(s(a)) → \(s(b))"
    case let (.some(a), nil): text = "from \(s(a))"
    case let (nil, .some(b)): text = "until \(s(b))"
    default: return nil
    }
    // Red means a missed deadline, not merely a past range: only open
    // deadlines (unchecked tasks or unfinished date metrics) highlight.
    return NestedDateLabel(text: text, isOverdue: hasMissedDeadline)
}

// MARK: - Row

struct NestedRowView: View, Equatable {
    /// Intentionally not observed here. The outline passes the small render
    /// snapshot this row needs, so a state change elsewhere does not rebuild
    /// every visible row.
    let state: NestedEditorState
    let row: NestedRow
    let searchHighlight: NestedSearchHighlight?
    let isEditing: Bool
    let isSelected: Bool
    let noteLineLimit: Int
    let guidesHidden: Bool
    let focusTier: NestedFocusTier
    let selectionBranch: NestedSelectionBranch?
    /// Today Focus subtree ranges; their rows carry one continuous wash.
    let todayFocusRanges: [ClosedRange<Int>]
    let readingTheme: NestedReadingTheme

    private var palette: NestedReadingPalette { readingTheme.palette }

    @State private var editText = ""
    @State private var rowHeight: CGFloat = 32
    @State private var isHovering = false
    @FocusState private var fieldFocused: Bool

    private var item: NestedListItem { row.node.item }

    private var isOutlineBlock: Bool { item.block == .outline }

    private var isQuoteBlock: Bool { item.block == .quote }

    private var isDividerBlock: Bool { item.block == .divider }

    /// Gentle breathing room above large headings after the first row.
    private var headingTopPadding: CGFloat {
        guard row.index > 0, isOutlineBlock || item.block == .paragraph else { return 0 }
        switch item.textSize {
        case .large: return 6
        case .extralarge, .huge: return 10
        default: return 0
        }
    }

    private var dividerRow: some View {
        let label = item.text.trimmingCharacters(in: .whitespacesAndNewlines)
        let lineColor: Color = item.borderColor == NestedColorToken.default_
            ? palette.ink.opacity(0.22 * focusOpacity)
            : nestedTokenColor(item.borderColor).opacity(0.75 * focusOpacity)
        let lineWidth = CGFloat(visuals.borderWidthDp)
        return HStack(spacing: 8) {
            if label.isEmpty {
                NestedDividerRule(
                    color: lineColor,
                    lineWidth: lineWidth,
                    style: item.borderStyle,
                    seed: highlighterSeed
                )
            } else {
                NestedDividerRule(
                    color: lineColor,
                    lineWidth: lineWidth,
                    style: item.borderStyle,
                    seed: highlighterSeed
                )
                Text(renderInlineMarkdown(label))
                    .font(.system(size: 11))
                    .foregroundStyle(palette.ink.opacity(0.55 * focusOpacity))
                    .lineLimit(1)
                NestedDividerRule(
                    color: lineColor,
                    lineWidth: lineWidth,
                    style: item.borderStyle,
                    seed: highlighterSeed + 1
                )
            }
        }
        .frame(height: 18)
        .padding(.horizontal, 8)
        .background(
            isEmphasized ? Color.accentColor.opacity(0.10 * focusOpacity) : Color.clear,
            in: RoundedRectangle(cornerRadius: 6)
        )
        .overlay {
            if isEmphasized {
                RoundedRectangle(cornerRadius: 6)
                    .strokeBorder(
                        Color.accentColor.opacity(0.85 * focusOpacity),
                        lineWidth: 1.5
                    )
            }
        }
    }

    /// A leaf row can opt out of the default dot; numbering and parent rings
    /// still take precedence.
    private var hidesLeafDot: Bool {
        isOutlineBlock &&
            !row.node.hasChildren &&
            row.numberText == nil &&
            GuideDot.shared.isNoDot(raw: item.guideDot)
    }

    /// Row title with the optional search overlay applied after the cached
    /// markdown render, so markdown styling and search highlight coexist.
    private var rowText: AttributedString {
        let base: AttributedString = item.text.isEmpty
            ? AttributedString("Untitled item")
            : renderInlineMarkdown(item.text)
        guard let highlight = searchHighlight else { return base }
        return base.applyingSearchHighlight(query: highlight.query, isCurrent: highlight.isCurrent)
    }

    var body: some View {
        // Ancestor guides stay quiet always: the emphasis is the selection
        // branch's dot/ring plus its spine running down through its children.
        // Descendant rows carry that spine at the root's level.
        let spineLevel = selectedSpineLevel
        HStack(alignment: .top, spacing: 0) {
            // Indent guides, sharing one x per depth (slightly right of
            // cell center) — the toggle column below uses the same grid.
            // Hide only the line owned by a non-outline ancestor; guide-dot
            // ancestors keep drawing through prose rows. Empty slots preserve
            // the tree indentation.
            if guidesHidden {
                Color.clear
                    .frame(width: CGFloat(row.depth) * 16, height: 1)
                    .transition(.opacity)
            } else {
                ForEach(0..<row.depth, id: \.self) { level in
                    Group {
                        if row.ancestorBlocks[level] == .outline {
                            let style = row.ancestorGuideStyles[level]
                            NestedGuideLine()
                                .stroke(
                                    nestedGuideColor(
                                        nestedGuideBaseColor(level, override: row.ancestorGuideColors[level]),
                                        emphasized: level == spineLevel
                                    ),
                                    style: StrokeStyle(lineWidth: 1, lineCap: .round, dash: style.guideDash)
                                )
                                .opacity(focusOpacity)
                                .animation(.easeOut(duration: 0.15), value: level == spineLevel)
                        } else {
                            Color.clear
                        }
                    }
                    .frame(width: 1)
                    .padding(.leading, 10)
                    .frame(width: 16, alignment: .leading)
                }
                .transition(.opacity)
            }
            // Collapse toggle: chevron wrapped in an outside circle (parents)
            // or a small filled dot (leaves), matching the attachment where
            // a collapsed parent shows a dot inside an outer ring.
            // 2pt top offset puts the 12pt ring on the text's visual
            // center (content starts 5pt down), whatever the row height; a
            // ring holding an emoji is larger but keeps the same center.
            // Leaves get the bare glyph instead of a disabled Button: a
            // disabled control dims its label, which washed out leaf emoji.
            Group {
                if guidesHidden {
                    if isOutlineBlock && row.node.hasChildren && (isSelected || isHovering) {
                        Button {
                            state.toggleCollapse(id: item.id)
                        } label: {
                            Image(systemName: item.collapsed ? "chevron.right" : "chevron.down")
                                .font(.system(size: 10, weight: .semibold))
                                .foregroundStyle(.secondary)
                                .opacity(0.65)
                                .frame(width: 16, height: 24)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .help(item.collapsed ? "Expand" : "Collapse")
                        .transition(.opacity)
                    } else {
                        Color.clear
                            .frame(width: 16, height: 24)
                            .transition(.opacity)
                    }
                } else if !isOutlineBlock || hidesLeafDot {
                    Color.clear
                        .frame(width: 16, height: 24)
                        .transition(.opacity)
                } else if row.node.hasChildren {
                    Button {
                        state.toggleCollapse(id: item.id)
                    } label: {
                        guideDotGlyph
                    }
                    .buttonStyle(.plain)
                    .help(item.collapsed ? "Expand" : "Collapse")
                    .transition(.opacity)
                } else {
                    guideDotGlyph
                        .transition(.opacity)
                }
            }
            .padding(.top, 2).padding(.leading, 3)
            .animation(.easeOut(duration: 0.12), value: isSelected)
            .animation(.easeOut(duration: 0.12), value: isHovering)

            if isDividerBlock {
                dividerRow
                    .frame(maxWidth: .infinity, alignment: .leading)
            } else {
            VStack(alignment: .leading, spacing: calloutHeaderSpacing) {
                // Tab's badge lives on the card border (see the overlay
                // below), so it is not part of the content column.
                if calloutSpec != nil, !isTabCallout {
                    nestedCalloutHeader(
                        iconKey: item.effectiveCalloutIconKey(),
                        placement: effectiveTitlePlacement,
                        title: item.calloutTitle ?? item.callout.displayName(),
                        accent: effectiveCalloutAccent,
                        focusOpacity: focusOpacity,
                        canvas: palette.canvas
                    )
                }
                HStack(alignment: .top, spacing: 6) {
                    if item.checkboxEnabled && isOutlineBlock {
                        Button {
                            state.toggleCheck(id: item.id, checked: !item.checked)
                        } label: {
                            Image(systemName: item.checked ? "checkmark.square.fill" : "square")
                                .foregroundStyle(item.checked ? Color.accentColor : .secondary)
                                .opacity(focusOpacity)
                        }
                        .buttonStyle(.plain)
                        .padding(.top, 2)
                        .help(item.checked ? "Uncheck" : "Check off")
                    }
                    if let hex = item.priority.priorityHex(),
                       let color = Color(nestedHex: hex) {
                        Image(systemName: "flag.fill")
                            .imageScale(.small)
                            .foregroundStyle(color)
                            .opacity(metadataOpacity)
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
                            .background(Color.accentColor.opacity(0.08), in: Capsule())
                            .frame(maxWidth: 160, alignment: .leading)
                            .fixedSize(horizontal: true, vertical: false)
                            .opacity(metadataOpacity)
                            .help("Label: \(label)")
                    }
                    // Direct field (not overlay): multiline growth needs a
                    // layout-defining field; the few-pt inset delta while
                    // editing is accepted. Edit stays raw; display parses.
                    if isEditing {
                        TextField("", text: $editText, axis: .vertical)
                            .textFieldStyle(.plain)
                            .font(nestedRowFont(item.textStyle, size: item.textSize, block: item.block, fontFamily: item.fontFamily))
                            .strikethrough(item.textStyle.strikethrough)
                            .underline(item.textStyle.underline)
                            .focused($fieldFocused)
                            .onAppear {
                                editText = item.text
                                fieldFocused = true
                            }
                            .onChange(of: editText) { state.editingText = $1 }
                            .onChange(of: fieldFocused) { _, focused in
                                // Focus loss (tap-away, toolbar, sheet) commits;
                                // explicit paths already cleared editingId, so
                                // this skips then. Must hop a tick: observers
                                // run inside view updates.
                                if !focused {
                                    Task { @MainActor in state.commitEditing() }
                                }
                            }
                            .onKeyPress(keys: [.return]) { press in
                                // Plain Return commits (never newline).
                                // Shift+Return inserts via the field editor
                                // directly: returning `.ignored` does not
                                // reliably re-deliver for insertion.
                                // Cmd+Return commits without opening a draft.
                                if press.modifiers.contains(.shift) {
                                    if let editor = nestedFieldEditor() {
                                        editor.insertText("\n", replacementRange: editor.selectedRange())
                                    }
                                    return .handled
                                }
                                state.commitEdit(id: item.id, text: editText)
                                fieldFocused = false
                                return .handled
                            }
                            .onKeyPress(.escape) {
                                fieldFocused = false
                                state.cancelEdit()
                                return .handled
                            }
                            .onKeyPress(keys: [.tab]) { press in
                                fieldFocused = false
                                state.commitEdit(id: item.id, text: editText)
                                if press.modifiers.contains(.shift) {
                                    state.outdentSelected()
                                } else {
                                    state.indentSelected()
                                }
                                state.startEdit(id: item.id, text: editText)
                                return .handled
                            }
                            .onKeyPress(keys: [.leftArrow, .rightArrow, .upArrow, .downArrow]) { press in
                                // Bare Cmd+Up/Down keeps its move-item meaning,
                                // committing first. Everything else is cursor or
                                // selection movement in the field.
                                if press.modifiers.contains(.command), !press.modifiers.contains(.shift),
                                   press.key == .upArrow || press.key == .downArrow {
                                    fieldFocused = false
                                    state.commitEdit(id: item.id, text: editText)
                                    if press.key == .upArrow { state.moveSelectedUp() } else { state.moveSelectedDown() }
                                    return .handled
                                }
                                return nestedArrowKeys(press)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .writingToolsBehavior(.complete)
                    } else {
                        Text(rowText)
                            .font(nestedRowFont(item.textStyle, size: item.textSize, block: item.block, fontFamily: item.fontFamily))
                            .foregroundStyle(nestedTextColor)
                            .strikethrough((item.checked && isOutlineBlock) || item.textStyle.strikethrough)
                            .underline(item.textStyle.underline)
                            .contentShape(Rectangle())
                    }
                }
                metadata
                    .opacity(metadataOpacity)
                    .animation(.easeOut(duration: 0.15), value: metadataOpacity)
            }
            // Tab's badge straddles the border: half sits above the card, so
            // the content starts below the badge's lower half plus the gap.
            .padding(.top, (isTabCallout ? nestedCalloutBadgeHeight / 2 + 4 : 5 + shapeExtraVerticalPadding) + headingTopPadding)
            .padding(.bottom, 5 + (effectiveBorderStyle == NestedBorderStyle.underline ? 3 : 0) + shapeExtraVerticalPadding)
            .padding(.horizontal, paperHorizontalPadding + shapeExtraHorizontalPadding)
            .frame(minWidth: nestedCardMinWidth, alignment: .leading)
            .background {
                if isPaperFillCard {
                    // Procedural filled paper swatch (Highlighter / WashiTape).
                    // The overlay only contributes hover/selection outlines.
                    ZStack {
                        NestedPaperShape(style: effectiveBorderStyle, seed: highlighterSeed)
                            .fill(paperFill, style: FillStyle(eoFill: true))
                        rowBorderOverlay
                    }
                } else if isPaperStrokeCard {
                    // Procedural open pen stroke (SketchBox / Underline).
                    ZStack {
                        if rowBackground != .clear {
                            RoundedRectangle(cornerRadius: 4).fill(rowBackground)
                        }
                        NestedPaperShape(style: effectiveBorderStyle, seed: highlighterSeed)
                            .stroke(
                                rowBorderColor,
                                style: StrokeStyle(
                                    lineWidth: CGFloat(visuals.borderWidthDp),
                                    lineCap: .round,
                                    lineJoin: .round
                                )
                            )
                        rowBorderOverlay
                    }
                } else {
                    // Border behind the content so the Tab badge can mask the top
                    // stroke where it sits.
                    ZStack {
                        rowShape.fill(rowBackground)
                        rowBorderOverlay
                    }
                }
            }
            .modifier(NestedRowCardClip(isPaperStyle: isPaperCard, shape: rowShape))
            .contentShape(Rectangle())
            // Reserve the badge's top half above the card, then lay the badge
            // on the border at the leading edge. The overlay is outside the
            // clip so the shape cannot cut the badge.
            .padding(.top, isTabCallout ? nestedCalloutBadgeHeight / 2 : 0)
            .overlay(alignment: .topLeading) {
                if isTabCallout, calloutSpec != nil {
                    HStack(spacing: 0) {
                        nestedCalloutHeader(
                            iconKey: item.effectiveCalloutIconKey(),
                            placement: effectiveTitlePlacement,
                            title: item.calloutTitle ?? item.callout.displayName(),
                            accent: effectiveCalloutAccent,
                            focusOpacity: focusOpacity,
                            canvas: palette.canvas
                        )
                        Spacer(minLength: 0)
                    }
                    .padding(.horizontal, 12)
                }
            }
            }
        }
        // Keep the row container full width for hit testing, drag/drop, guides,
        // Today Focus wash and height measurement while the card hugs content.
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(alignment: .topLeading) {
            // Guide continuation from the toggle down through the children.
            // Same 16pt grid x as the guides. The toggle is a circle in a 16pt
            // slot with 2pt top padding, so start the line at its bottom edge
            // (which drops as the ring grows to hold an emoji) to touch it.
            if !guidesHidden && isOutlineBlock && row.node.hasChildren && !item.collapsed {
                NestedGuideLine()
                    .stroke(
                        nestedGuideColor(guideBaseColor, emphasized: isEmphasized || isSpineRoot),
                        style: StrokeStyle(lineWidth: 1, lineCap: .round, dash: item.guideStyle.guideDash)
                    )
                    .frame(width: 1)
                    .padding(.top, guideRingBottom)
                    .padding(.leading, CGFloat(row.depth * 16) + 10)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                    .opacity(focusOpacity)
                    .animation(.easeOut(duration: 0.15), value: isEmphasized || isSpineRoot)
                    .transition(.opacity)
            }
        }
        .background {
            // Today Focus wash sits behind the guides and row card; the canvas
            // (or paper backdrop) is drawn once behind the ScrollView so dots
            // and notebook rules remain visible across rows.
            todayFocusBand
        }
        .background(
            GeometryReader { geo in
                Color.clear
                    .onAppear { if state.draggedId == nil { rowHeight = geo.size.height } }
                    .onChange(of: geo.size.height) { _, newH in
                        // Frozen mid-drag so theme/metadata shifts don't
                        // move the above/below boundary.
                        if state.draggedId == nil, abs(rowHeight - newH) > 1 { rowHeight = newH }
                    }
            }
        )
        .onDrag({
            state.draggedId = item.id
            return NSItemProvider(object: "nested:\(item.id)" as NSString)
        }) {
            dragPreview
        }
        .onDrop(
            of: [.text],
            delegate: NestedRowDropDelegate(
                row: row,
                state: state,
                rowHeight: rowHeight
            )
        )
        .animation(.easeOut(duration: 0.15), value: guidesHidden)
        .onHover { hovering in
            guard isHovering != hovering else { return }
            isHovering = hovering
        }
        .onDisappear { isHovering = false }
    }

    private var dragPreview: some View {
        HStack(spacing: 6) {
            if !guidesHidden {
                Circle()
                    .fill(nestedDepthColor(row.depth))
                    .frame(width: 7, height: 7)
            }
            Text(item.text.isEmpty ? AttributedString("Untitled item") : renderInlineMarkdown(item.text))
                .font(nestedRowFont(item.textStyle, size: item.textSize, block: item.block, fontFamily: item.fontFamily))
                .foregroundStyle(nestedTextColor)
                .strikethrough(item.textStyle.strikethrough)
                .underline(item.textStyle.underline)
                .lineLimit(1)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .background(palette.selected)
        .clipShape(RoundedRectangle(cornerRadius: 6))
        .shadow(color: .black.opacity(0.18), radius: 4, y: 2)
    }

    private var nestedTextColor: Color {
        // Android parity: italic and quote rows recede by ~28% while keeping their hue.
        let italicAlpha: Double = (item.textStyle.italic || isQuoteBlock) ? 0.72 : 1.0
        // Context rows (kept only to hold matches under their ancestors)
        // recede so working rows carry the eye; selecting one restores ink.
        if row.isContext && !isEmphasized {
            return Color.secondary.opacity(min(0.6, focusOpacity) * italicAlpha)
        }
        // Android parity (NestedListScreen): rows in a checked branch (self
        // or any ancestor checked) fade to onSurfaceVariant at 0.68 alpha.
        if row.isInCheckedBranch {
            return Color.secondary.opacity(min(0.68, focusOpacity) * italicAlpha)
        }
        // Explicit light-theme ink: .primary would turn white in dark mode
        // and vanish on the paper canvas. Warm charcoal is softer than pure
        // black for long sessions.
        let base = item.textColor == NestedColorToken.default_
            ? palette.ink
            : nestedTokenColor(item.textColor)
        return base.opacity(focusOpacity * italicAlpha)
    }

    /// Focus selection dims everything outside the selection branch. Path
    /// rows keep a little more ink than unrelated branches so the way back
    /// to the root stays legible. `min()` in `nestedTextColor` avoids
    /// stacking context/checked-branch alpha into unreadable text.
    private var focusOpacity: Double {
        switch focusTier {
        case .none, .focused: return 1
        case .path: return 0.72
        case .outside: return 0.45
        }
    }

    /// Clean mode dims row metadata until the row is selected or hovered.
    private var metadataOpacity: Double {
        let quiet = guidesHidden && !isSelected && !isHovering
        return focusOpacity * (quiet ? 0.45 : 1.0)
    }

    /// Guide dot diameter. A parent ring grows to hold its emoji or symbol at
    /// the same glyph size as a leaf dot without squeezing it against the
    /// stroke; plain parents keep the ring leaves never show.
    private var guideRingDiameter: CGFloat {
        if row.numberText != nil { return numberDiameter }
        guard row.node.hasChildren else { return 12 }
        let hasGlyph = GuideDot.shared.emoji(raw: item.guideDot) != nil || GuideDot.shared.symbolKey(raw: item.guideDot) != nil
        if hasGlyph { return 18 }
        return 12
    }

    /// Badge diameter for a numbered row. Grows with the digit count so 1..N
    /// stays centred without shrinking the glyph.
    private var numberDiameter: CGFloat {
        18
    }

    private var guideBaseColor: Color {
        nestedGuideBaseColor(row.depth, override: item.guideDotColor)
    }

    /// The guide dot / collapse glyph: a ring with a chevron, emoji, or symbol
    /// inside for parents, and the bare glyph or a small filled dot for leaves.
    private var guideDotGlyph: some View {
        Group {
            if let symbolKey = GuideDot.shared.symbolKey(raw: item.guideDot) {
                let glyph = Image(systemName: appSymbol(symbolKey))
                    .font(.system(size: 11))
                    .foregroundStyle(guideBaseColor)
                if row.node.hasChildren {
                    ZStack {
                        Circle()
                            .fill(item.collapsed
                                  ? nestedDotColor(guideBaseColor, emphasized: dotEmphasis).opacity(0.22)
                                  : Color.clear)
                        Circle()
                            .stroke(nestedDotColor(guideBaseColor, emphasized: dotEmphasis),
                                    lineWidth: dotEmphasis ? 1.0 : 0.5)
                        glyph
                    }
                    .frame(width: guideRingDiameter, height: guideRingDiameter)
                } else {
                    glyph
                }
            } else if let emoji = GuideDot.shared.emoji(raw: item.guideDot), !emoji.isEmpty {
                if row.node.hasChildren {
                    // Parents keep the ring (it is the collapse cue) and read
                    // as filled while collapsed.
                    ZStack {
                        Circle()
                            .fill(item.collapsed
                                  ? nestedDotColor(guideBaseColor, emphasized: dotEmphasis).opacity(0.22)
                                  : Color.clear)
                        Circle()
                            .stroke(nestedDotColor(guideBaseColor, emphasized: dotEmphasis),
                                    lineWidth: dotEmphasis ? 1.0 : 0.5)
                        Text(emoji)
                            .font(.system(size: 11))
                    }
                    .frame(width: guideRingDiameter, height: guideRingDiameter)
                } else {
                    Text(emoji)
                        .font(.system(size: 11))
                }
            } else if let number = row.numberText {
                // Numbered level: a filled badge for leaves, and the same
                // filled badge inside the parent ring so the collapse cue
                // (and the number) both survive collapsing.
                let isCapsule = number.count >= 4
                let width: CGFloat = {
                    if number.count >= 5 { return 30 }
                    if number.count == 4 { return 26 }
                    return numberDiameter
                }()
                let fontScale: CGFloat = number.count >= 5 ? 7.0 : (number.count == 4 ? 7.5 : (number.count == 3 ? 8.0 : (number.count == 2 ? 9.0 : 10.0)))

                ZStack {
                    if isCapsule {
                        RoundedRectangle(cornerRadius: 5)
                            .fill(guideBaseColor.opacity(dotEmphasis ? 0.30 : 0.16))
                        if row.node.hasChildren {
                            RoundedRectangle(cornerRadius: 5)
                                .stroke(
                                    nestedDotColor(guideBaseColor, emphasized: dotEmphasis),
                                    lineWidth: dotEmphasis ? 1.25 : 1.0
                                )
                        }
                    } else {
                        Circle()
                            .fill(guideBaseColor.opacity(dotEmphasis ? 0.30 : 0.16))
                        if row.node.hasChildren {
                            Circle()
                                .stroke(
                                    nestedDotColor(guideBaseColor, emphasized: dotEmphasis),
                                    lineWidth: dotEmphasis ? 1.25 : 1.0
                                )
                        }
                    }
                    Text(number)
                        .font(.system(size: fontScale, weight: .semibold))
                        .monospacedDigit()
                        .foregroundStyle(.primary)
                        .lineLimit(1)
                }
                .frame(width: width, height: numberDiameter)
            } else if row.node.hasChildren {
                ZStack {
                    Circle()
                        .stroke(nestedDotColor(guideBaseColor, emphasized: dotEmphasis), lineWidth: dotEmphasis ? 1.5 : 1.0)
                        .frame(width: 12, height: 12)
                    Image(systemName: item.collapsed ? "chevron.right" : "chevron.down")
                        .font(.system(size: 8, weight: .semibold))
                        .foregroundStyle(nestedDotColor(guideBaseColor, emphasized: dotEmphasis))
                }
            } else {
                Circle()
                    .fill(nestedDotColor(guideBaseColor, emphasized: dotEmphasis, isLeafDot: true))
                    .frame(width: 6, height: 6)
            }
        }
        .frame(width: 16, height: 24)
        .contentShape(Rectangle())
        .opacity(focusOpacity)
        .animation(.easeOut(duration: 0.15), value: dotEmphasis)
    }

    /// Bottom edge of the toggle cell (16pt slot, 2pt top padding, centred
    /// content), where the downward spine starts so it touches the ring.
    private var guideRingBottom: CGFloat { 14 + guideRingDiameter / 2 }

    /// The active row gets full-strength ink and selection chrome.
    private var isEmphasized: Bool { isSelected || isEditing }

    /// The row's dot/ring is drawn at full strength: selected, being edited, or
    /// the root of the selection's spine.
    private var dotEmphasis: Bool { isEmphasized || isSpineRoot }

    /// True for the effective branch root. A selected leaf promotes to its
    /// parent, whose downward guide should still read as the spine.
    private var isSpineRoot: Bool { selectionBranch?.rootId == item.id }

    /// Depth column carrying the selection branch's spine through its
    /// subtree. Nil on the root row itself (its own guides point up at
    /// ancestors, which stay quiet) and on rows outside the branch.
    private var selectedSpineLevel: Int? {
        guard let branch = selectionBranch,
              branch.rootId != item.id,
              branch.range.contains(row.index)
        else { return nil }
        return branch.depth
    }

    // MARK: - Today Focus wash

    private var isInTodayFocus: Bool {
        todayFocusRanges.contains { $0.contains(row.index) }
    }

    /// One slice of a Today Focus block. Rows are contiguous in a zero-spacing
    /// LazyVStack, so identical slices tile into a single band; only the first
    /// and last rows round their outer corners, which makes the subtree read
    /// as one shape without measuring row frames.
    @ViewBuilder
    private var todayFocusBand: some View {
        if isInTodayFocus {
            let radius: CGFloat = 6
            let isFirst = todayFocusRanges.contains { $0.lowerBound == row.index }
            let isLast = todayFocusRanges.contains { $0.upperBound == row.index }
            UnevenRoundedRectangle(
                topLeadingRadius: isFirst ? radius : 0,
                bottomLeadingRadius: isLast ? radius : 0,
                bottomTrailingRadius: isLast ? radius : 0,
                topTrailingRadius: isFirst ? radius : 0
            )
            .fill(palette.todayFocus.opacity(focusOpacity))
            .padding(.horizontal, 3)
        }
    }

    /// Resolved once into the row snapshot so every helper below reads the same
    /// frame without re-crossing the Kotlin bridge.
    private var visuals: EffectiveRowVisuals { row.visuals }

    private var calloutSpec: NestedCalloutSpec? { visuals.calloutSpec }

    private var isRailCallout: Bool { visuals.layout == NestedCalloutLayout.rail }

    private var isTabCallout: Bool { visuals.layout == NestedCalloutLayout.tab }

    private var effectiveTitlePlacement: NestedCalloutTitlePlacement {
        visuals.titlePlacementOrDefault
    }

    /// Mirrors `NestedCalloutLayout.headerGapDp()`: Tab needs a little more
    /// room under its chip than the eyebrow/inline treatments.
    private var calloutHeaderSpacing: CGFloat {
        guard calloutSpec != nil else { return 2 }
        return isTabCallout ? 4 : 3
    }

    private var effectiveShapeKind: NestedBorderShape { visuals.shape }

    private var effectiveBorderColorToken: NestedColorToken { visuals.borderToken }

    private var effectiveCalloutAccent: Color {
        let token = effectiveBorderColorToken
        return token == NestedColorToken.default_ ? .secondary : nestedTokenColor(token)
    }

    private var rowBackground: Color {
        // Quote blocks, rail callouts and filled paper styles paint their own
        // surface. The card background stays transparent in all these cases.
        if isQuoteBlock || isRailCallout || isPaperFillCard { return .clear }
        let token = visuals.bgToken
        if token != NestedColorToken.default_ {
            let alpha = nestedAdjustedBackgroundAlpha(token, base: Double(visuals.bgAlpha))
            return nestedTokenColor(token).opacity(alpha * focusOpacity)
        }
        return .clear
    }

    /// Selection and editing keep the chosen paper tint and mark the row
    /// with a border instead.
    private var stateBorderColor: Color? {
        if isEditing { return Color.accentColor.opacity(0.95 * focusOpacity) }
        if isSelected { return Color.accentColor.opacity(focusOpacity) }
        return nil
    }

    private var rowShape: NestedCardShape {
        NestedCardShape(kind: effectiveShapeKind)
    }

    /// Procedural Bullet Journal styles resolved once in shared Kotlin.
    private var isPaperFillCard: Bool { visuals.usesPaperFill }
    private var isPaperStrokeCard: Bool { visuals.usesPaperStroke }
    private var isPaperCard: Bool { visuals.usesPaperStyle }

    private var paperHorizontalPadding: CGFloat {
        if isPaperFillCard { return 14 }
        if effectiveBorderStyle == NestedBorderStyle.sketchbox { return 11 }
        return 8
    }

    private var highlighterSeed: Int32 { row.highlighterSeed }

    /// Mirrors Compose's `lerp(surface, highlighterInk, tintFraction)` for
    /// filled paper styles (`Highlighter` and `WashiTape`).
    private var paperFill: Color {
        let token = visuals.bgToken
        guard token != NestedColorToken.default_ else { return .clear }
        let fraction = effectiveBorderStyle == NestedBorderStyle.washitape
            ? Double(EffectiveRowVisuals.Companion.shared.WASHI_TAPE_TINT_FRACTION)
            : Double(EffectiveRowVisuals.Companion.shared.HIGHLIGHTER_TINT_FRACTION)
        return nestedHighlighterColor(token).opacity(fraction * focusOpacity)
    }

    /// Shape-specific breathing room: scallops/notches would otherwise run
    /// into the checkbox, text, and labels. Mirrors
    /// `NestedBorderShape.horizontalContentPadding()` in NestedRowShapes.kt.
    private var shapeExtraHorizontalPadding: CGFloat {
        if isPaperCard { return 0 }
        let extra: CGFloat
        switch effectiveShapeKind {
        case NestedBorderShape.cloud, NestedBorderShape.ticket, NestedBorderShape.ribbon: extra = 8
        case NestedBorderShape.hexagon: extra = 6
        case NestedBorderShape.cutcorner, NestedBorderShape.leaf: extra = 3
        default: extra = 0
        }
        // Quote blocks and rails draw into the leading edge, so keep content clear.
        if isQuoteBlock {
            return extra + 3 + 6
        }
        if isRailCallout {
            return extra + CGFloat(visuals.borderWidthDp) + 6
        }
        return extra
    }

    /// Mirrors `NestedBorderShape.verticalContentPadding()` in
    /// NestedRowShapes.kt.
    private var shapeExtraVerticalPadding: CGFloat {
        if isPaperCard { return 0 }
        switch effectiveShapeKind {
        case NestedBorderShape.cloud: return 5
        case NestedBorderShape.ticket: return 2
        default: return 0
        }
    }

    private var effectiveBorderStyle: NestedBorderStyle { visuals.borderStyle }

    private var rowBorderColor: Color {
        let token = effectiveBorderColorToken
        if token == NestedColorToken.default_ {
            return Color.secondary.opacity(0.55 * focusOpacity)
        }
        return nestedTokenColor(token).opacity(focusOpacity)
    }

    private func rowDash(_ style: NestedBorderStyle) -> [CGFloat] {
        switch style {
        case NestedBorderStyle.dashed: return [4.5, 3]
        case NestedBorderStyle.dotted: return [0.5, 2.8]
        case NestedBorderStyle.longdash: return [9, 4]
        case NestedBorderStyle.dashdot: return [9, 4, 1.5, 4]
        default: return []
        }
    }

    /// Dash lengths in points, matching `NestedBorderStyle.toStroke` in
    /// NestedRowShapes.kt (which converts the same dp values by density).
    private var rowBorderDash: [CGFloat] {
        rowDash(effectiveBorderStyle)
    }

    @ViewBuilder
    private var rowBorderOverlay: some View {
        ZStack {
            if isQuoteBlock {
                HStack(spacing: 0) {
                    Rectangle()
                        .fill(Color.secondary.opacity(0.55 * focusOpacity))
                        .frame(width: 3)
                    Spacer(minLength: 0)
                }
            } else if isRailCallout {
                HStack(spacing: 0) {
                    Rectangle()
                        .fill(effectiveCalloutAccent)
                        .frame(width: CGFloat(visuals.borderWidthDp))
                    Spacer(minLength: 0)
                }
                .opacity(focusOpacity)
            } else if !isEmphasized && !isPaperCard && effectiveBorderStyle != NestedBorderStyle.none {
                rowShape.strokeBorder(
                    rowBorderColor,
                    style: StrokeStyle(
                        lineWidth: CGFloat(visuals.borderWidthDp),
                        lineCap: .round,
                        dash: rowBorderDash
                    )
                )
            }
            // Row-local hover feedback: subtler accent border, with an
            // opacity floor inside Focus Selection so dimmed rows still respond.
            // Paper styles ignore the card shape, so feedback follows a soft
            // rounded rect like the Compose selection outline.
            if isPaperCard {
                RoundedRectangle(cornerRadius: 6)
                    .strokeBorder(Color.accentColor, lineWidth: 1.5)
                    .opacity(isHovering && !isEmphasized ? 0.45 * max(focusOpacity, 0.75) : 0)
            } else {
                rowShape.strokeBorder(Color.accentColor, lineWidth: 1.5)
                    .opacity(isHovering && !isEmphasized ? 0.45 * max(focusOpacity, 0.75) : 0)
            }
            if let stateBorderColor {
                if isPaperCard {
                    RoundedRectangle(cornerRadius: 6).strokeBorder(stateBorderColor, lineWidth: 2)
                } else {
                    rowShape.strokeBorder(stateBorderColor, lineWidth: 2)
                }
            }
        }
        .animation(.easeOut(duration: 0.12), value: isHovering)
    }

    @ViewBuilder
    private var metadata: some View {
        let summary = row.summary
        let progress = item.progressPercent?.int32Value
        let note = item.note
        let dateLabel = nestedDateLabel(
            startDays: item.startDate?.toEpochDays(),
            endDays: item.endDate?.toEpochDays(),
            hasMissedDeadline: item.hasMissedDeadlineToday()
        )
        // Android parity (NestedItemMetadataPreview): leaf items always show
        // their own tracked minutes; parents only when showTrackedMinutes.
        let isLeaf = !row.node.hasChildren
        let showTracked = isLeaf || item.showTrackedMinutes
        let visibleMetrics = item.manualMetrics.filter { $0.enabled && ($0.isCompleted || $0.isValidForSave()) }
        let hasNotePreview = note.map { !$0.isEmpty && noteLineLimit != 0 } ?? false
        let hasMetadataLine = dateLabel != nil
            || (summary?.totalTaskCount ?? 0) > 0
            || (showTracked && (summary?.trackedMinutes ?? 0) > 0)
            || (noteLineLimit == 0 && note?.isEmpty == false)
            || !item.tags.isEmpty
            || !visibleMetrics.isEmpty
        if progress != nil || hasMetadataLine || hasNotePreview {
            VStack(alignment: .leading, spacing: 2) {
                if let p = progress {
                    HStack(spacing: 6) {
                        GeometryReader { geo in
                            let ratio = Double(max(0, min(100, Int(p)))) / 100.0
                            ZStack(alignment: .leading) {
                                RoundedRectangle(cornerRadius: 1)
                                    .fill(Color.primary.opacity(0.06))
                                RoundedRectangle(cornerRadius: 1)
                                    .fill(Color.secondary.opacity(0.45))
                                    .frame(width: geo.size.width * ratio)
                            }
                        }
                        .frame(width: 90, height: 2)
                        Text("\(max(0, min(100, Int(p))))%")
                            .font(.system(size: 10, weight: .medium))
                            .foregroundStyle(Color.secondary.opacity(0.65))
                    }
                }
                if hasMetadataLine {
                    metadataLine(
                        summary: summary,
                        dateLabel: dateLabel,
                        showTracked: showTracked,
                        visibleMetrics: visibleMetrics,
                        note: note
                    )
                    .font(.system(size: 10.5, weight: .medium))
                    .lineLimit(1)
                    .truncationMode(.tail)
                }
                if let n = note, !n.isEmpty, noteLineLimit != 0 {
                    Text(renderInlineMarkdown(n))
                        .font(.caption)
                        .italic()
                        .foregroundStyle(.secondary.opacity(0.72))
                        .lineLimit(noteLineLimit > 0 ? noteLineLimit : nil)
                        .truncationMode(.tail)
                }
            }
        }
    }

    private func metadataLine(
        summary: NestedMetricSummary?,
        dateLabel: NestedDateLabel?,
        showTracked: Bool,
        visibleMetrics: [MetricItem],
        note: String?
    ) -> Text {
        var pieces: [Text] = []
        if let date = dateLabel {
            let color = date.isOverdue ? Color.red.opacity(0.75) : Color.secondary.opacity(0.65)
            pieces.append(Text(date.text).foregroundStyle(color))
        }
        if let s = summary, s.totalTaskCount > 0 {
            pieces.append(Text("\(s.doneTaskCount)/\(s.totalTaskCount) done").foregroundStyle(metadataColor))
        }
        if let s = summary, showTracked && s.trackedMinutes > 0 {
            pieces.append(Text("\(s.trackedMinutes) min").foregroundStyle(metadataColor))
        }
        for m in visibleMetrics {
            let overdue = m.isMetricOverdueToday()
            let prefix = m.isCompleted ? "✓ " : ""
            let color = overdue ? Color.red.opacity(0.75) : metadataColor
            pieces.append(Text(prefix + metricPlainText(m)).foregroundStyle(color))
        }
        if noteLineLimit == 0, let note, !note.isEmpty {
            pieces.append(Text(Image(systemName: "note.text")).foregroundStyle(metadataColor))
        }
        for tag in item.tags {
            pieces.append(Text("#\(tag.name)").foregroundStyle(metadataColor))
        }
        guard !pieces.isEmpty else { return Text("") }
        let separator = Text("  ·  ").foregroundStyle(Color.secondary.opacity(0.35))
        return pieces.dropFirst().reduce(pieces[0]) { result, piece in
            result + separator + piece
        }
    }

    private var metadataColor: Color {
        Color.secondary.opacity(0.65)
    }

    private func metricPlainText(_ m: MetricItem) -> String {
        var parts: [String] = []
        if !m.name.isEmpty {
            parts.append(m.name)
        }
        if m.isDateBased() {
            parts.append(m.dateBasedDisplayToday())
        } else {
            var value = m.value
            if let target = m.targetValue, !target.isEmpty {
                value += "/\(target)"
            }
            if !value.isEmpty {
                parts.append(value)
            }
            if let unit = m.displayUnit() {
                parts.append(unit)
            }
        }
        return parts.joined(separator: " ")
    }

    static func == (lhs: NestedRowView, rhs: NestedRowView) -> Bool {
        lhs.state === rhs.state
            && lhs.row == rhs.row
            && lhs.searchHighlight == rhs.searchHighlight
            && lhs.isEditing == rhs.isEditing
            && lhs.isSelected == rhs.isSelected
            && lhs.noteLineLimit == rhs.noteLineLimit
            && lhs.guidesHidden == rhs.guidesHidden
            && lhs.focusTier == rhs.focusTier
            && lhs.selectionBranch == rhs.selectionBranch
            && lhs.todayFocusRanges == rhs.todayFocusRanges
            && lhs.readingTheme == rhs.readingTheme
    }
}

// MARK: - Drop Indicator

struct DropIndicatorLine: View {
    @Environment(\.nestedReadingPalette) private var palette
    let depth: Int
    var guidesHidden: Bool = false
    var label: String? = nil
    var hint: String? = nil

    var body: some View {
        HStack(alignment: .center, spacing: 6) {
            HStack(alignment: .center, spacing: 0) {
                if guidesHidden {
                    Color.clear.frame(width: CGFloat(depth) * 16, height: 1)
                } else {
                    ForEach(0..<depth, id: \.self) { level in
                        Rectangle()
                            .fill(nestedGuideColor(level))
                            .frame(width: 1)
                            .padding(.leading, 10)
                            .frame(width: 16, alignment: .leading)
                    }
                }
                Circle()
                    .fill(Color.accentColor)
                    .frame(width: 7, height: 7)
                    .frame(width: 16)
                    .padding(.leading, 3)
                Capsule()
                    .fill(Color.accentColor)
                    .frame(height: 2.5)
                    .padding(.trailing, 6)
            }
            if let label {
                Text(label)
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
                    .truncationMode(.tail)
            }
            if let hint {
                Text(hint)
                    .font(.caption)
                    .foregroundStyle(.secondary.opacity(0.85))
                    .lineLimit(1)
            }
        }
        .frame(height: 14)
        .padding(.vertical, 1)
        .background(palette.canvas)
        .animation(.spring(response: 0.22, dampingFraction: 0.82), value: depth)
    }
}

// MARK: - Drop Delegates

/// Shared proposal for every outline drop view: a resolved target means a
/// move, an invalid/self target means forbidden (AppKit shows ❌).
private func nestedDropProposal(state: NestedEditorState) -> DropProposal {
    state.dropTarget != nil ? DropProposal(operation: .move) : DropProposal(operation: .forbidden)
}

/// Shared `performDrop` body: synchronously capture the release point in
/// `resolve`, then async-load the `nested:<id>` payload and always resolve
/// fresh from that point (never reuse a snapshot `dropTarget`, which can
/// lag fast drags). Returns `false` when no provider is present.
private func nestedPerformDrop(
    info: DropInfo,
    state: NestedEditorState,
    resolve: @escaping (String) -> NestedDropTarget?
) -> Bool {
    guard let provider = info.itemProviders(for: [.text]).first else {
        state.clearDropTarget()
        return false
    }
    _ = provider.loadObject(ofClass: NSString.self) { payload, _ in
        guard let s = payload as? String, s.hasPrefix("nested:") else {
            DispatchQueue.main.async { state.clearDropTarget() }
            return
        }
        let dragged = String(s.dropFirst("nested:".count))
        DispatchQueue.main.async {
            guard let target = resolve(dragged) else {
                state.clearDropTarget()
                return
            }
            state.executeDrop(target: target, draggedId: dragged)
        }
    }
    return true
}

struct NestedRowDropDelegate: DropDelegate {
    let row: NestedRow
    let state: NestedEditorState
    let rowHeight: CGFloat

    func validateDrop(info: DropInfo) -> Bool {
        info.hasItemsConforming(to: [.text])
    }

    func dropEntered(info: DropInfo) {
        updateTarget(info: info)
    }

    func dropUpdated(info: DropInfo) -> DropProposal? {
        updateTarget(info: info)
        return nestedDropProposal(state: state)
    }

    func dropExited(info: DropInfo) {
        if state.dropTarget?.displayRowId == row.id {
            state.clearDropTarget()
        }
    }

    func performDrop(info: DropInfo) -> Bool {
        // Fresh resolve at release (never a snapshotted `dropTarget`,
        // which can lag fast drags to the previous gap).
        let isBelow = isBelowTarget(locationY: info.location.y)
        let locX = info.location.x
        return nestedPerformDrop(info: info, state: state) { dragged in
            state.resolveDropTarget(hoveredRow: row, isBelow: isBelow, pointerX: locX, draggedItemId: dragged)
        }
    }

    /// Fixed-snapping with hysteresis + Tab-badge compensation. The raw
    /// half-height split would flicker on the boundary (and sit ~10pt high
    /// on Tab rows, whose top badges the measurement includes): keep the
    /// previous side inside the middle 30% so the line only flips when the
    /// pointer clearly crosses.
    private func isBelowTarget(locationY: CGFloat) -> Bool {
        let topReserve: CGFloat = (row.visuals.layout == NestedCalloutLayout.tab) ? nestedCalloutBadgeHeight / 2 : 0
        let effectiveHeight = max(1, rowHeight - topReserve)
        let half = topReserve + effectiveHeight / 2
        if let prev = state.dropTarget, prev.displayRowId == row.id {
            let low = topReserve + effectiveHeight * 0.35
            let high = topReserve + effectiveHeight * 0.65
            if locationY >= low, locationY <= high { return prev.below }
        }
        return locationY > half
    }

    private func updateTarget(info: DropInfo) {
        let isBelow = isBelowTarget(locationY: info.location.y)
        state.updateDropTarget(
            hoveredRow: row,
            isBelow: isBelow,
            pointerX: info.location.x,
            draggedItemId: nil
        )
    }
}

struct OutlineBottomDropDelegate: DropDelegate {
    let state: NestedEditorState

    func validateDrop(info: DropInfo) -> Bool {
        info.hasItemsConforming(to: [.text])
    }

    func dropEntered(info: DropInfo) {
        updateTarget(info: info)
    }

    func dropUpdated(info: DropInfo) -> DropProposal? {
        updateTarget(info: info)
        return nestedDropProposal(state: state)
    }

    func dropExited(info: DropInfo) {
        if state.dropTarget?.below == true {
            state.clearDropTarget()
        }
    }

    func performDrop(info: DropInfo) -> Bool {
        let locX = info.location.x
        return nestedPerformDrop(info: info, state: state) { dragged in
            guard let last = state.visibleRows.last else { return nil }
            return state.resolveDropTarget(hoveredRow: last, isBelow: true, pointerX: locX, draggedItemId: dragged)
        }
    }

    private func updateTarget(info: DropInfo) {
        guard let last = state.visibleRows.last else { return }
        state.updateDropTarget(
            hoveredRow: last,
            isBelow: true,
            pointerX: info.location.x,
            draggedItemId: nil
        )
    }
}

/// Drop delegate for the indicator line itself. The line is the gap the
/// row delegates only *visualize*: releasing exactly on the line (between
/// the two row frames) hit neither row delegate, so the session cancelled
/// and the line stayed stuck. `isBelow` is fixed by which gap the line
/// represents; only `pointerX` still selects depth.
struct GapDropDelegate: DropDelegate {
    let hoveredRow: NestedRow
    let isBelow: Bool
    let state: NestedEditorState

    func validateDrop(info: DropInfo) -> Bool {
        info.hasItemsConforming(to: [.text])
    }

    func dropEntered(info: DropInfo) {
        updateTarget(info: info)
    }

    func dropUpdated(info: DropInfo) -> DropProposal? {
        updateTarget(info: info)
        return nestedDropProposal(state: state)
    }

    func dropExited(info: DropInfo) {
        if state.dropTarget?.displayRowId == hoveredRow.id {
            state.clearDropTarget()
        }
    }

    func performDrop(info: DropInfo) -> Bool {
        let locX = info.location.x
        return nestedPerformDrop(info: info, state: state) { dragged in
            state.resolveDropTarget(hoveredRow: hoveredRow, isBelow: isBelow, pointerX: locX, draggedItemId: dragged)
        }
    }

    private func updateTarget(info: DropInfo) {
        state.updateDropTarget(
            hoveredRow: hoveredRow,
            isBelow: isBelow,
            pointerX: info.location.x,
            draggedItemId: nil
        )
    }
}

/// Catch-all for drags that leave the outline (inspector, sidebar,
/// toolbars, empty window canvas). Inner row/gap delegates win while the
/// pointer is over them; this delegate only receives events when the
/// pointer is outside all inner drop views — exactly the outside case
/// where the indicator previously stayed stranded. Dropping here is a
/// cancel (`.forbidden`), not a move.
struct OutlineOutsideDropDelegate: DropDelegate {
    let state: NestedEditorState

    func validateDrop(info: DropInfo) -> Bool {
        info.hasItemsConforming(to: [.text])
    }

    func dropEntered(info: DropInfo) {
        state.clearDropTarget()
    }

    func dropUpdated(info: DropInfo) -> DropProposal? {
        state.clearDropTarget()
        return DropProposal(operation: .forbidden)
    }

    func dropExited(info: DropInfo) {}

    func performDrop(info: DropInfo) -> Bool {
        state.clearDropTarget()
        state.draggedId = nil
        return false
    }
}

// MARK: - Paper card styles

/// Renders shared [NestedPaperGeometry] silhouettes (Highlighter, WashiTape,
/// SketchBox, Underline) in SwiftUI. Paths are cached per style + seed + 2pt
/// quantized size because `Shape.path(in:)` runs on every layout pass.
private struct NestedPaperShape: Shape {
    let style: NestedBorderStyle
    let seed: Int32

    private final class PathBox {
        let path: Path
        init(_ path: Path) { self.path = path }
    }

    private final class CacheKey: NSObject {
        let styleOrdinal: Int32
        let seed: Int32
        let widthBucket: UInt16
        let heightBucket: UInt16

        init(styleOrdinal: Int32, seed: Int32, widthBucket: UInt16, heightBucket: UInt16) {
            self.styleOrdinal = styleOrdinal
            self.seed = seed
            self.widthBucket = widthBucket
            self.heightBucket = heightBucket
        }

        override var hash: Int {
            var h = Int(seed)
            h = h &* 31 &+ Int(styleOrdinal)
            h = h &* 31 &+ Int(widthBucket)
            h = h &* 31 &+ Int(heightBucket)
            return h
        }

        override func isEqual(_ object: Any?) -> Bool {
            guard let other = object as? CacheKey else { return false }
            return styleOrdinal == other.styleOrdinal
                && seed == other.seed
                && widthBucket == other.widthBucket
                && heightBucket == other.heightBucket
        }
    }

    private static let cache: NSCache<CacheKey, PathBox> = {
        let cache = NSCache<CacheKey, PathBox>()
        cache.countLimit = 512
        return cache
    }()

    /// Quantize to 2pt buckets so live window resize triggers 4x fewer cache
    /// misses without any visible step on organic paper edges.
    private static func quantizedBucket(_ value: CGFloat) -> UInt16 {
        let bucket = max(1, Int((value / 2).rounded()))
        return UInt16(min(bucket, Int(UInt16.max)))
    }

    func path(in rect: CGRect) -> Path {
        guard rect.width >= 1, rect.height >= 1 else { return Path() }
        let widthBucket = Self.quantizedBucket(rect.width)
        let heightBucket = Self.quantizedBucket(rect.height)
        let key = CacheKey(
            styleOrdinal: style.ordinal,
            seed: seed,
            widthBucket: widthBucket,
            heightBucket: heightBucket
        )
        let cachedPath: Path
        if let cached = Self.cache.object(forKey: key) {
            cachedPath = cached.path
        } else {
            let width = Float(widthBucket) * 2
            let height = Float(heightBucket) * 2
            let data = NestedPaperGeometry.shared.pathData(
                style: style,
                width: width,
                height: height,
                seed: seed
            )
            let closeSubpaths = style.isClosedPaperFill()
            let coordinates = data.coordinates
            let offsets = data.contourOffsets
            var path = Path()
            let contourCount = max(0, Int(offsets.size) - 1)
            for contour in 0..<contourCount {
                let start = Int(offsets.get(index: Int32(contour)))
                let end = Int(offsets.get(index: Int32(contour + 1)))
                guard end > start else { continue }
                let first = Int32(start * 2)
                path.move(to: CGPoint(
                    x: CGFloat(coordinates.get(index: first)),
                    y: CGFloat(coordinates.get(index: first + 1))
                ))
                if end - start > 1 {
                    for point in (start + 1)..<end {
                        let index = Int32(point * 2)
                        path.addLine(to: CGPoint(
                            x: CGFloat(coordinates.get(index: index)),
                            y: CGFloat(coordinates.get(index: index + 1))
                        ))
                    }
                }
                if closeSubpaths {
                    path.closeSubpath()
                }
            }
            Self.cache.setObject(PathBox(path), forKey: key)
            cachedPath = path
        }
        return rect.origin == .zero
            ? cachedPath
            : cachedPath.applying(CGAffineTransform(translationX: rect.minX, y: rect.minY))
    }
}

/// Paper silhouettes already stay strictly inside the card bounds, so skipping
/// `clipShape` avoids an extra clip pass per row.
private struct NestedRowCardClip: ViewModifier {
    let isPaperStyle: Bool
    let shape: NestedCardShape

    @ViewBuilder
    func body(content: Content) -> some View {
        if isPaperStyle {
            content
        } else {
            content.clipShape(shape)
        }
    }
}

// MARK: - Row card shapes
//
// Mirrors NestedBorderShape / NestedBorderStyle in the shared domain. The
// geometry is authored against the row card bounds, so the same shape drives
// both the background fill and the inset border.

struct NestedCardShape: InsettableShape {
    let kind: NestedBorderShape
    var insetAmount: CGFloat = 0

    func inset(by amount: CGFloat) -> NestedCardShape {
        var copy = self
        copy.insetAmount += amount
        return copy
    }

    func path(in rect: CGRect) -> Path {
        let r = rect.insetBy(dx: insetAmount, dy: insetAmount)
        guard r.width > 0, r.height > 0 else { return Path() }
        switch kind {
        case NestedBorderShape.rectangle:
            var p = Path()
            p.addRect(r)
            return p
        case NestedBorderShape.pill:
            return Path(roundedRect: r, cornerRadius: min(r.width, r.height) / 2)
        case NestedBorderShape.cloud:
            return cloudCardPath(r)
        case NestedBorderShape.ticket:
            return ticketCardPath(r)
        case NestedBorderShape.cutcorner:
            return cutCornerCardPath(r)
        case NestedBorderShape.hexagon:
            return hexagonCardPath(r)
        case NestedBorderShape.leaf:
            return leafCardPath(r)
        case NestedBorderShape.ribbon:
            return ribbonCardPath(r)
        default:
            return Path(roundedRect: r, cornerRadius: min(6, min(r.width, r.height) / 2))
        }
    }
}

private func ticketCardPath(_ r: CGRect) -> Path {
    let radius = min(min(r.width, r.height) * 0.32, 12)
    let notch = min(r.height * 0.18, 9)
    let cy = r.midY
    let c = notch * 0.66
    var p = Path()
    p.move(to: CGPoint(x: r.minX + radius, y: r.minY))
    p.addLine(to: CGPoint(x: r.maxX - radius, y: r.minY))
    p.addQuadCurve(
        to: CGPoint(x: r.maxX, y: r.minY + radius),
        control: CGPoint(x: r.maxX, y: r.minY)
    )
    p.addLine(to: CGPoint(x: r.maxX, y: cy - notch))
    p.addCurve(
        to: CGPoint(x: r.maxX, y: cy + notch),
        control1: CGPoint(x: r.maxX - c, y: cy - c),
        control2: CGPoint(x: r.maxX - c, y: cy + c)
    )
    p.addLine(to: CGPoint(x: r.maxX, y: r.maxY - radius))
    p.addQuadCurve(
        to: CGPoint(x: r.maxX - radius, y: r.maxY),
        control: CGPoint(x: r.maxX, y: r.maxY)
    )
    p.addLine(to: CGPoint(x: r.minX + radius, y: r.maxY))
    p.addQuadCurve(
        to: CGPoint(x: r.minX, y: r.maxY - radius),
        control: CGPoint(x: r.minX, y: r.maxY)
    )
    p.addLine(to: CGPoint(x: r.minX, y: cy + notch))
    p.addCurve(
        to: CGPoint(x: r.minX, y: cy - notch),
        control1: CGPoint(x: r.minX + c, y: cy + c),
        control2: CGPoint(x: r.minX + c, y: cy - c)
    )
    p.addLine(to: CGPoint(x: r.minX, y: r.minY + radius))
    p.addQuadCurve(
        to: CGPoint(x: r.minX + radius, y: r.minY),
        control: CGPoint(x: r.minX, y: r.minY)
    )
    p.closeSubpath()
    return p
}

private func cutCornerCardPath(_ r: CGRect) -> Path {
    let cut = max(min(r.height * 0.36, r.width * 0.10), 2)
    var p = Path()
    p.move(to: CGPoint(x: r.minX, y: r.minY))
    p.addLine(to: CGPoint(x: r.maxX - cut, y: r.minY))
    p.addLine(to: CGPoint(x: r.maxX, y: r.minY + cut))
    p.addLine(to: CGPoint(x: r.maxX, y: r.maxY))
    p.addLine(to: CGPoint(x: r.minX, y: r.maxY))
    p.closeSubpath()
    return p
}

private func hexagonCardPath(_ r: CGRect) -> Path {
    let slant = max(min(r.height * 0.45, r.width * 0.09), 2)
    var p = Path()
    p.move(to: CGPoint(x: r.minX, y: r.midY))
    p.addLine(to: CGPoint(x: r.minX + slant, y: r.minY))
    p.addLine(to: CGPoint(x: r.maxX - slant, y: r.minY))
    p.addLine(to: CGPoint(x: r.maxX, y: r.midY))
    p.addLine(to: CGPoint(x: r.maxX - slant, y: r.maxY))
    p.addLine(to: CGPoint(x: r.minX + slant, y: r.maxY))
    p.closeSubpath()
    return p
}

private func leafCardPath(_ r: CGRect) -> Path {
    let big = min(r.width, r.height) / 2
    let small = min(6, min(r.width, r.height) / 2)
    var p = Path()
    p.move(to: CGPoint(x: r.minX + big, y: r.minY))
    p.addLine(to: CGPoint(x: r.maxX - small, y: r.minY))
    p.addQuadCurve(
        to: CGPoint(x: r.maxX, y: r.minY + small),
        control: CGPoint(x: r.maxX, y: r.minY)
    )
    p.addLine(to: CGPoint(x: r.maxX, y: r.maxY - big))
    p.addQuadCurve(
        to: CGPoint(x: r.maxX - big, y: r.maxY),
        control: CGPoint(x: r.maxX, y: r.maxY)
    )
    p.addLine(to: CGPoint(x: r.minX + small, y: r.maxY))
    p.addQuadCurve(
        to: CGPoint(x: r.minX, y: r.maxY - small),
        control: CGPoint(x: r.minX, y: r.maxY)
    )
    p.addLine(to: CGPoint(x: r.minX, y: r.minY + big))
    p.addQuadCurve(
        to: CGPoint(x: r.minX + big, y: r.minY),
        control: CGPoint(x: r.minX, y: r.minY)
    )
    p.closeSubpath()
    return p
}

private func ribbonCardPath(_ r: CGRect) -> Path {
    let radius = min(6, min(r.width, r.height) / 2)
    let notch = max(min(r.width * 0.12, 10), 4)
    let cy = r.midY
    var p = Path()
    p.move(to: CGPoint(x: r.minX + radius, y: r.minY))
    p.addLine(to: CGPoint(x: r.maxX, y: r.minY))
    p.addLine(to: CGPoint(x: r.maxX - notch, y: cy))
    p.addLine(to: CGPoint(x: r.maxX, y: r.maxY))
    p.addLine(to: CGPoint(x: r.minX + radius, y: r.maxY))
    p.addQuadCurve(
        to: CGPoint(x: r.minX, y: r.maxY - radius),
        control: CGPoint(x: r.minX, y: r.maxY)
    )
    p.addLine(to: CGPoint(x: r.minX, y: r.minY + radius))
    p.addQuadCurve(
        to: CGPoint(x: r.minX + radius, y: r.minY),
        control: CGPoint(x: r.minX, y: r.minY)
    )
    p.closeSubpath()
    return p
}

private func cloudCardPath(_ r: CGRect) -> Path {
    let depth = max(min(11, r.height * 0.20), 1.5)
    let left = r.minX + depth
    let top = r.minY + depth
    let right = r.maxX - depth
    let bottom = r.maxY - depth
    // Only slivers with no room for a body fall back to a plain card. The
    // scaled threshold that used to live here changed between the fill rect
    // and the half-stroke-inset border rect, so a Cloud fill could pair with
    // a non-cloud stroke on the same row.
    guard right - left > 1, bottom - top > 1 else {
        return Path(roundedRect: r, cornerRadius: min(r.width, r.height) * 0.2)
    }

    let corner = min(14, min(right - left, bottom - top) * 0.28)
    let horizontal = right - left - corner * 2
    let vertical = bottom - top - corner * 2
    let horizontalBumps = max(2, min(14, Int((horizontal / (depth * 3)).rounded())))
    let verticalBumps = max(1, min(5, Int((vertical / (depth * 3)).rounded())))
    let bumpW = horizontal / CGFloat(horizontalBumps)
    let bumpH = vertical / CGFloat(verticalBumps)
    let bulge = depth / 3

    var p = Path()
    p.move(to: CGPoint(x: left + corner, y: top))

    var x = left + corner
    for _ in 0..<horizontalBumps {
        p.addCurve(
            to: CGPoint(x: x + bumpW, y: top),
            control1: CGPoint(x: x + bumpW * 0.25, y: top - bulge),
            control2: CGPoint(x: x + bumpW * 0.75, y: top - bulge)
        )
        x += bumpW
    }
    p.addQuadCurve(
        to: CGPoint(x: right, y: top + corner),
        control: CGPoint(x: right, y: top)
    )

    var y = top + corner
    for _ in 0..<verticalBumps {
        p.addCurve(
            to: CGPoint(x: right, y: y + bumpH),
            control1: CGPoint(x: right + bulge, y: y + bumpH * 0.25),
            control2: CGPoint(x: right + bulge, y: y + bumpH * 0.75)
        )
        y += bumpH
    }
    p.addQuadCurve(
        to: CGPoint(x: right - corner, y: bottom),
        control: CGPoint(x: right, y: bottom)
    )

    x = right - corner
    for _ in 0..<horizontalBumps {
        p.addCurve(
            to: CGPoint(x: x - bumpW, y: bottom),
            control1: CGPoint(x: x - bumpW * 0.25, y: bottom + bulge),
            control2: CGPoint(x: x - bumpW * 0.75, y: bottom + bulge)
        )
        x -= bumpW
    }
    p.addQuadCurve(
        to: CGPoint(x: left, y: bottom - corner),
        control: CGPoint(x: left, y: bottom)
    )

    y = bottom - corner
    for _ in 0..<verticalBumps {
        p.addCurve(
            to: CGPoint(x: left, y: y - bumpH),
            control1: CGPoint(x: left - bulge, y: y - bumpH * 0.25),
            control2: CGPoint(x: left - bulge, y: y - bumpH * 0.75)
        )
        y -= bumpH
    }
    p.addQuadCurve(
        to: CGPoint(x: left + corner, y: top),
        control: CGPoint(x: left, y: top)
    )
    p.closeSubpath()
    return p
}

/// Subtle section-break rule: solid hairline, dashed, dotted, or a gently
/// hand-drawn line for SketchBox / Underline, matching the Compose divider.
private struct NestedDividerRule: View {
    let color: Color
    let lineWidth: CGFloat
    let style: NestedBorderStyle
    let seed: Int32

    var body: some View {
        Canvas { context, size in
            let y = size.height / 2
            switch style {
            case .dashed:
                var path = Path()
                var x: CGFloat = 0
                while x < size.width {
                    path.move(to: CGPoint(x: x, y: y))
                    path.addLine(to: CGPoint(x: min(x + 6, size.width), y: y))
                    x += 10
                }
                context.stroke(path, with: .color(color), style: StrokeStyle(lineWidth: lineWidth, lineCap: .round))
            case .dotted:
                var path = Path()
                var x: CGFloat = 0
                while x < size.width {
                    path.move(to: CGPoint(x: x, y: y))
                    path.addLine(to: CGPoint(x: min(x + 1.5, size.width), y: y))
                    x += 4.5
                }
                context.stroke(path, with: .color(color), style: StrokeStyle(lineWidth: lineWidth, lineCap: .round))
            case .sketchbox, .underline:
                var path = Path()
                let amplitude: CGFloat = 1.1
                let segments = 4
                let step = size.width / CGFloat(segments)
                path.move(to: CGPoint(x: 0, y: y))
                for i in 0..<segments {
                    let x0 = CGFloat(i) * step
                    let x1 = CGFloat(i + 1) * step
                    let direction: CGFloat = ((Int(seed) + i) & 1) == 0 ? 1 : -1
                    let control = CGPoint(x: x0 + step / 2, y: y + direction * amplitude)
                    path.addQuadCurve(to: CGPoint(x: x1, y: y), control: control)
                }
                context.stroke(path, with: .color(color), style: StrokeStyle(lineWidth: lineWidth, lineCap: .round))
            default:
                var path = Path()
                path.move(to: CGPoint(x: 0, y: y))
                path.addLine(to: CGPoint(x: size.width, y: y))
                context.stroke(path, with: .color(color), style: StrokeStyle(lineWidth: lineWidth, lineCap: .round))
            }
        }
        .frame(height: 18)
        .frame(maxWidth: .infinity)
    }
}
