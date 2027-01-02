//
//  NestedReadingTheme.swift
//  macosApp — reading background palettes for the nested outline editor.
//

import SwiftUI

enum NestedReadingTheme: String, CaseIterable, Identifiable {
    case `default` = "default"
    case paper = "paper"
    case sepia = "sepia"
    case white = "white"
    case gray = "gray"
    case darkPaper = "dark_paper"

    var id: String { rawValue }

    var title: String {
        switch self {
        case .default: return "Default"
        case .paper: return "Paper"
        case .sepia: return "Sepia"
        case .white: return "White"
        case .gray: return "Gray"
        case .darkPaper: return "Dark paper"
        }
    }

    var subtitle: String {
        switch self {
        case .default: return "Current app theme"
        case .paper: return "Neutral light paper"
        case .sepia: return "Warm beige, lower glare"
        case .white: return "Clean white"
        case .gray: return "Quiet dark gray"
        case .darkPaper: return "Warm charcoal for low light"
        }
    }

    var palette: NestedReadingPalette {
        switch self {
        case .default:
            return NestedReadingPalette(
                canvas: Color(nestedHex: "F7F3EA")!,
                header: Color(nestedHex: "F2EDE2")!,
                ink: Color(nestedHex: "2E2A26")!,
                accent: .accentColor,
                isDark: false
            )
        case .paper:
            // Apple Books Paper (light): neutral page, warm-black ink.
            return NestedReadingPalette(
                canvas: Color(nestedHex: "EEEDED")!,
                header: Color(nestedHex: "E5E2E2")!,
                ink: Color(nestedHex: "201C1C")!,
                accent: .accentColor,
                isDark: false
            )
        case .sepia:
            // Apple Books Calm (light): warm beige.
            return NestedReadingPalette(
                canvas: Color(nestedHex: "F1E2C9")!,
                header: Color(nestedHex: "E7D7BA")!,
                ink: Color(nestedHex: "372D24")!,
                accent: .accentColor,
                isDark: false
            )
        case .white:
            // Apple Books Original (light): clean white with black ink.
            return NestedReadingPalette(
                canvas: Color(nestedHex: "FFFFFF")!,
                header: Color(nestedHex: "F5F5F5")!,
                ink: Color(nestedHex: "000000")!,
                accent: .accentColor,
                isDark: false
            )
        case .gray:
            // Apple Books Quiet: dark gray page with soft light ink.
            return NestedReadingPalette(
                canvas: Color(nestedHex: "4A4A4D")!,
                header: Color(nestedHex: "555559")!,
                ink: Color(nestedHex: "EBEBF5")!,
                accent: .accentColor,
                isDark: true
            )
        case .darkPaper:
            // Apple Books Focus (dark): warm near-black paper.
            return NestedReadingPalette(
                canvas: Color(nestedHex: "18160C")!,
                header: Color(nestedHex: "221F13")!,
                ink: Color(nestedHex: "FFF9EB")!,
                accent: Color(nestedHex: "D9A86C")!,
                isDark: true
            )
        }
    }
}

struct NestedReadingPalette: Equatable {
    let canvas: Color
    let header: Color
    let ink: Color
    let accent: Color
    let isDark: Bool

    var selected: Color { accent.opacity(0.42) }
    var editing: Color { accent.opacity(0.18) }
    var todayFocus: Color { accent.opacity(0.10) }
    var separator: Color { ink.opacity(0.16) }
}

private struct NestedReadingPaletteKey: EnvironmentKey {
    static let defaultValue = NestedReadingTheme.default.palette
}

extension EnvironmentValues {
    var nestedReadingPalette: NestedReadingPalette {
        get { self[NestedReadingPaletteKey.self] }
        set { self[NestedReadingPaletteKey.self] = newValue }
    }
}

/// Sheet opened from the editor bar's More menu.
struct NestedReadingThemeSheet: View {
    @Binding var selection: NestedReadingTheme
    @Binding var paperBackground: NestedPaperBackground
    @Environment(\.dismiss) private var dismiss

    private let columns = [GridItem(.adaptive(minimum: 148), spacing: 12)]

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            VStack(alignment: .leading, spacing: 4) {
                Text("Reading Theme")
                    .font(.title3.weight(.semibold))
                Text("Changes the background of the nested editor, sidebar, and inspector.")
                    .font(.callout)
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }

            LazyVGrid(columns: columns, spacing: 12) {
                ForEach(NestedReadingTheme.allCases) { theme in
                    themeCard(theme)
                }
            }

            Divider()

            VStack(alignment: .leading, spacing: 8) {
                Text("Paper Background")
                    .font(.headline)
                Picker("Paper Background", selection: $paperBackground) {
                    ForEach(NestedPaperBackground.allCases) { bg in
                        Text(bg.title).tag(bg)
                    }
                }
                .pickerStyle(.segmented)
                .labelsHidden()
            }

            HStack {
                Spacer()
                Button("Done") { dismiss() }
                    .keyboardShortcut(.defaultAction)
            }
        }
        .padding(20)
        .frame(width: 520)
    }

    private func themeCard(_ theme: NestedReadingTheme) -> some View {
        let palette = theme.palette
        let isSelected = selection == theme
        return Button {
            selection = theme
        } label: {
            VStack(alignment: .leading, spacing: 8) {
                ZStack(alignment: .topLeading) {
                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                        .fill(palette.canvas)
                    VStack(alignment: .leading, spacing: 5) {
                        HStack(spacing: 5) {
                            Circle()
                                .fill(palette.accent)
                                .frame(width: 7, height: 7)
                            sampleLine(width: 68, color: palette.ink.opacity(0.88))
                        }
                        HStack(spacing: 5) {
                            Spacer().frame(width: 12)
                            Circle()
                                .fill(palette.accent.opacity(0.55))
                                .frame(width: 6, height: 6)
                            sampleLine(width: 78, color: palette.ink.opacity(0.72))
                        }
                        HStack(spacing: 5) {
                            Spacer().frame(width: 12)
                            sampleLine(width: 50, color: palette.ink.opacity(0.45))
                        }
                    }
                    .padding(12)
                }
                .frame(height: 82)
                .overlay(
                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                        .stroke(
                            isSelected ? Color.accentColor : Color.secondary.opacity(0.25),
                            lineWidth: isSelected ? 2 : 1
                        )
                )

                HStack(spacing: 6) {
                    Text(theme.title)
                        .font(.callout.weight(isSelected ? .semibold : .regular))
                    Spacer(minLength: 0)
                    if isSelected {
                        Image(systemName: "checkmark.circle.fill")
                            .foregroundStyle(Color.accentColor)
                    }
                }
                Text(theme.subtitle)
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .lineLimit(2)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(8)
            .background(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .fill(isSelected ? Color.accentColor.opacity(0.10) : Color.clear)
            )
            .contentShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    private func sampleLine(width: CGFloat, color: Color) -> some View {
        Capsule()
            .fill(color)
            .frame(width: width, height: 5)
    }
}

/// Local view-only notebook page backdrop for the outline viewport.
/// Stored in `UserDefaults` (`nested.paperBackground`) and never synced.
enum NestedPaperBackground: String, CaseIterable, Identifiable {
    case plain = "plain"
    case warmPaper = "warm_paper"
    case dotGrid = "dot_grid"
    case ruled = "ruled"

    var id: String { rawValue }

    var title: String {
        switch self {
        case .plain: return "Plain"
        case .warmPaper: return "Warm paper"
        case .dotGrid: return "Dot grid"
        case .ruled: return "Ruled"
        }
    }
}

/// Renders the selected notebook page backdrop across the visible outline
/// viewport using `Canvas` so there is zero per-row cost.
struct NestedPaperBackgroundView: View {
    let style: NestedPaperBackground
    let palette: NestedReadingPalette

    private static let warmPaperLight = Color(nestedHex: "FAF8F3")!
    private static let warmPaperDark = Color(nestedHex: "1C1B19")!

    var body: some View {
        let baseColor: Color = {
            switch style {
            case .warmPaper:
                return palette.isDark ? Self.warmPaperDark : Self.warmPaperLight
            case .plain, .dotGrid, .ruled:
                return palette.canvas
            }
        }()

        ZStack {
            baseColor
            if style == .dotGrid || style == .ruled {
                Canvas { context, size in
                    switch style {
                    case .dotGrid:
                        let step: CGFloat = 20
                        let radius: CGFloat = 1
                        let dotColor = palette.ink.opacity(palette.isDark ? 0.16 : 0.15)
                        var y = step * 0.5
                        while y < size.height {
                            var x = step * 0.5
                            while x < size.width {
                                let rect = CGRect(
                                    x: x - radius,
                                    y: y - radius,
                                    width: radius * 2,
                                    height: radius * 2
                                )
                                context.fill(Path(ellipseIn: rect), with: .color(dotColor))
                                x += step
                            }
                            y += step
                        }
                    case .ruled:
                        let step: CGFloat = 28
                        let ruleColor = palette.ink.opacity(palette.isDark ? 0.11 : 0.10)
                        var path = Path()
                        var y = step
                        while y < size.height {
                            path.move(to: CGPoint(x: 0, y: y))
                            path.addLine(to: CGPoint(x: size.width, y: y))
                            y += step
                        }
                        context.stroke(path, with: .color(ruleColor), lineWidth: 0.75)
                    case .plain, .warmPaper:
                        break
                    }
                }
                .allowsHitTesting(false)
            }
        }
    }
}
