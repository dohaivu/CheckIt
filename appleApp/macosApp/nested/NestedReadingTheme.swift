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
        case .default: return "Current warm paper look"
        case .paper: return "Warm cream paper"
        case .sepia: return "Warmer tan, lower glare"
        case .white: return "Clean white"
        case .gray: return "Neutral light gray"
        case .darkPaper: return "Warm charcoal for low light"
        }
    }

    var palette: NestedReadingPalette {
        switch self {
        case .default, .paper:
            return NestedReadingPalette(
                canvas: Color(nestedHex: "F7F3EA")!,
                header: Color(nestedHex: "F2EDE2")!,
                ink: Color(nestedHex: "2E2A26")!,
                accent: .accentColor,
                isDark: false
            )
        case .sepia:
            return NestedReadingPalette(
                canvas: Color(nestedHex: "F0E4CE")!,
                header: Color(nestedHex: "E9DABF")!,
                ink: Color(nestedHex: "3A2E20")!,
                accent: .accentColor,
                isDark: false
            )
        case .white:
            return NestedReadingPalette(
                canvas: Color(nestedHex: "FFFFFF")!,
                header: Color(nestedHex: "F5F5F5")!,
                ink: Color(nestedHex: "1D1D1D")!,
                accent: .accentColor,
                isDark: false
            )
        case .gray:
            return NestedReadingPalette(
                canvas: Color(nestedHex: "ECEFF1")!,
                header: Color(nestedHex: "E4E8EB")!,
                ink: Color(nestedHex: "20262B")!,
                accent: .accentColor,
                isDark: false
            )
        case .darkPaper:
            return NestedReadingPalette(
                canvas: Color(nestedHex: "1E1B17")!,
                header: Color(nestedHex: "25211C")!,
                ink: Color(nestedHex: "E8E1D5")!,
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
    @Environment(\.dismiss) private var dismiss

    private let columns = [GridItem(.adaptive(minimum: 148), spacing: 12)]

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            VStack(alignment: .leading, spacing: 4) {
                Text("Reading Theme")
                    .font(.title3.weight(.semibold))
                Text("Changes the background of the nested outline editor. Sidebar and inspector keep the native macOS appearance.")
                    .font(.callout)
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }

            LazyVGrid(columns: columns, spacing: 12) {
                ForEach(NestedReadingTheme.allCases) { theme in
                    themeCard(theme)
                }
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
