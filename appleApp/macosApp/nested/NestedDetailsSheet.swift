//
//  NestedDetailsSheet.swift
//  macosApp — note editor, item details (metrics/progress), formatting bar.
//

import SwiftUI
import AppKit
import Combine
import Shared
import SwiftEmojiPicker

/// Shared character budget for item notes and item text editors.
let nestedTextMaxLength = 5_000

// MARK: - Text editor (shared by sheets + inspector)

/// True when the draft differs from the persisted value, ignoring outer
/// whitespace so trimming on save does not count as an edit.
private func nestedTextIsDirty(_ text: String, baseline: String) -> Bool {
    let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
    let baselineTrimmed = baseline.trimmingCharacters(in: .whitespacesAndNewlines)
    return trimmed != baselineTrimmed
}

/// Caps text by UTF-16 code units, matching shared Kotlin `String.length`
/// and `.take(maxLength)`. Walks grapheme clusters so it never splits a
/// surrogate pair or combining sequence.
private func nestedTextLimited(_ value: String, maxLength: Int) -> String {
    guard maxLength > 0 else { return "" }
    guard value.utf16.count > maxLength else { return value }
    var result = ""
    var used = 0
    for character in value {
        let width = character.utf16.count
        if used + width > maxLength { break }
        result.append(character)
        used += width
    }
    return result
}

/// Generic markdown text editor layout used for item notes and item text.
/// The parent owns the `text` state and the save policy: the sheet saves on
/// an explicit button, the inspector saves on focus loss. `focused` is a
/// plain binding (not `@FocusState`) because the editor lives in an AppKit
/// `NSViewRepresentable` that reports focus itself; the inspector observes
/// blur to commit. The Edit/Preview toggle renders the text read-only via
/// `MarkdownBodyView` (shared block parser, real tables).
struct NestedTextEditor: View {
    private enum Mode: Equatable {
        case edit
        case preview
    }

    @Binding var text: String
    /// Persisted value used to derive the unsaved-changes hint.
    var baselineText: String = ""
    @Binding var focused: Bool
    var placeholder: String = "Write text…"
    var maxLength: Int = nestedTextMaxLength
    var startsInPreview: Bool = false
    /// Opt-in preview shortcut so a sheet and the inspector behind it do not
    /// register duplicate ⌘⇧P buttons at the same time.
    var previewShortcut: KeyboardShortcut? = nil
    /// Whether the current text is valid to save (item text cannot be blank).
    var canSave: Bool = true
    /// Saves the current draft without closing the editor; nil hides the Save
    /// button next to the unsaved-changes hint.
    var onSave: (() -> Void)? = nil

    @State private var mode: Mode

    init(
        text: Binding<String>,
        baselineText: String = "",
        focused: Binding<Bool>,
        startsInPreview: Bool = false,
        placeholder: String = "Write text…",
        maxLength: Int = nestedTextMaxLength,
        previewShortcut: KeyboardShortcut? = nil,
        canSave: Bool = true,
        onSave: (() -> Void)? = nil
    ) {
        self._text = text
        self.baselineText = baselineText
        self._focused = focused
        self.startsInPreview = startsInPreview
        self.placeholder = placeholder
        self.maxLength = maxLength
        self.previewShortcut = previewShortcut
        self.canSave = canSave
        self.onSave = onSave
        self._mode = State(initialValue: startsInPreview ? .preview : .edit)
    }

    private var isPreview: Bool { mode == .preview }

    private var isDirty: Bool {
        nestedTextIsDirty(text, baseline: baselineText)
    }

    private var limitedTextBinding: Binding<String> {
        Binding(
            get: { text },
            set: { text = nestedTextLimited($0, maxLength: maxLength) }
        )
    }

    private var counterColor: Color {
        let count = text.utf16.count
        if count >= maxLength { return .red }
        if maxLength > 0, count >= maxLength * 9 / 10 { return .orange }
        return .secondary
    }

    private func setPreview(_ preview: Bool) {
        let next: Mode = preview ? .preview : .edit
        guard mode != next else { return }
        // Editor → preview: the AppKit editor is swapped out without a
        // `textDidEndEditing` (and a plain macOS button never takes first
        // responder), so signal blur explicitly for the inspector's
        // focus-loss commit. Preview → editor: request focus before mount;
        // MarkdownTextView takes first responder once it is in a window.
        focused = !preview
        mode = next
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Group {
                if isPreview {
                    ScrollView {
                        Group {
                            if text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                                Text(placeholder)
                                    .font(.body)
                                    .foregroundStyle(.tertiary)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                            } else {
                                MarkdownBodyView(markdown: text)
                                    .textSelection(.enabled)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                            }
                        }
                        .padding(.horizontal, 10)
                        .padding(.vertical, 8)
                    }
                    .padding(6)
                } else {
                    MarkdownTextField(
                        text: limitedTextBinding,
                        focused: $focused,
                        placeholder: placeholder
                    )
                    .padding(6)
                }
            }
            .frame(minHeight: 200, maxHeight: .infinity, alignment: .top)
            .overlay(RoundedRectangle(cornerRadius: 6).stroke(Color.secondary.opacity(0.2)))

            HStack(spacing: 8) {
                if isDirty {
                    Text("Unsaved changes")
                        .font(.caption).foregroundStyle(.secondary)
                    if let onSave {
                        Button("Save") {
                            onSave()
                        }
                        .font(.caption)
                        .buttonStyle(.plain)
                        .foregroundStyle(Color.accentColor)
                        .disabled(!canSave)
                        .help("Save changes without closing")
                    }
                }
                Spacer()
                // UTF-16 count matches shared Kotlin String.length / .take.
                Text("\(text.utf16.count)/\(maxLength.formatted())")
                    .font(.caption).foregroundStyle(counterColor)
                NestedTextPreviewToggle(
                    isPreview: isPreview,
                    shortcut: previewShortcut,
                    onToggle: { setPreview(!isPreview) }
                )
            }
        }
        .onChange(of: startsInPreview) { _, newValue in
            setPreview(newValue)
        }
    }
}

/// Small edit/preview switcher with an opt-in keyboard shortcut.
private struct NestedTextPreviewToggle: View {
    let isPreview: Bool
    let shortcut: KeyboardShortcut?
    let onToggle: () -> Void

    var body: some View {
        if let shortcut {
            button.keyboardShortcut(shortcut)
        } else {
            button
        }
    }

    private var button: some View {
        Button(action: onToggle) {
            Text(isPreview ? "Edit" : "Preview")
                .font(.caption)
                .foregroundStyle(isPreview ? Color.accentColor : Color.secondary)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(isPreview ? "Show editor" : "Preview text")
        .help(helpText)
    }

    private var helpText: String {
        let suffix = shortcut == nil ? "" : " (⌘⇧P)"
        return isPreview ? "Back to editing\(suffix)" : "Preview formatting\(suffix)"
    }
}

// MARK: - Text sheet

/// Shared markdown editor sheet for item notes and item text. The parent
/// supplies the title/copy and owns the save policy via `onSave`.
struct NestedTextSheet: View {
    let title: String
    let initialText: String
    var placeholder: String = "Write text…"
    var maxLength: Int = nestedTextMaxLength
    /// N opens the note sheet in read-only preview; ⌃N opens the editor.
    var startsInPreview: Bool = false
    /// Notes may be cleared; item text must not be blank.
    var allowBlank: Bool = true
    let onSave: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var text: String = ""
    @State private var savedText: String? = nil
    @State private var focused = false
    @State private var showDiscardConfirm = false

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(title).font(.headline)
            NestedTextEditor(
                text: $text,
                baselineText: baselineText,
                focused: $focused,
                startsInPreview: startsInPreview,
                placeholder: placeholder,
                maxLength: maxLength,
                previewShortcut: KeyboardShortcut("p", modifiers: [.command, .shift]),
                canSave: canSave,
                onSave: {
                    onSave(text)
                    savedText = text.trimmingCharacters(in: .whitespacesAndNewlines)
                }
            )
            HStack {
                Spacer()
                Button("Cancel") {
                    if isDirty {
                        showDiscardConfirm = true
                    } else {
                        dismiss()
                    }
                }
                .keyboardShortcut(.cancelAction)
                Button(isDirty ? "Save" : "Close") {
                    if isDirty {
                        onSave(text)
                    }
                    dismiss()
                }
                .keyboardShortcut(.defaultAction)
                .disabled(isDirty && !canSave)
            }
        }
        .padding()
        .frame(minWidth: 900, idealWidth: 1120, maxWidth: .infinity, minHeight: 560, idealHeight: 760, maxHeight: .infinity)
        .alert("Discard changes?", isPresented: $showDiscardConfirm) {
            Button("Discard", role: .destructive) { dismiss() }
            Button("Keep Editing", role: .cancel) {}
        } message: {
            Text("Your changes will be lost.")
        }
        .interactiveDismissDisabled(isDirty)
        .onAppear {
            text = initialText
            savedText = initialText
            // MarkdownTextView takes first responder when it mounts in a
            // window and this binding is true. Preview mode is read-only, so
            // it never grabs focus.
            if !startsInPreview {
                focused = true
            }
        }
    }

    private var baselineText: String {
        savedText ?? initialText
    }

    private var canSave: Bool {
        allowBlank || !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    /// True when the draft differs from the persisted value (drives the hint
    /// and the discard confirmation).
    private var isDirty: Bool {
        nestedTextIsDirty(text, baseline: baselineText)
    }
}

// MARK: - Details (time, rollup, progress, custom metrics)

struct NestedMetricDraft: Identifiable {
    let id = UUID()
    var name = ""
    var value = ""
    var target = ""
    var unit: MetricUnit = .none
    var customUnit = ""
    var completed = false
    var dueDate: Date? = nil
    var dueTimeMinutes: Int? = nil
}

/// Mirrors shared `applyUnitChange`: date-based units gain a due date and
/// drop value/target; other units clear the date fields.
private func applyMetricUnitDefault(draft: inout NestedMetricDraft, unit: MetricUnit) {
    if unit == .countdown || unit == .duedate {
        if draft.dueDate == nil { draft.dueDate = Calendar.current.startOfDay(for: Date()) }
        draft.value = ""
        draft.target = ""
        if unit == .countdown { draft.dueTimeMinutes = nil }
    } else {
        draft.dueDate = nil
        draft.dueTimeMinutes = nil
    }
}

/// Pure-calendar day difference (no UTC truncation): negative means overdue.
private func daysFromToday(to date: Date) -> Int {
    let cal = Calendar.current
    let comps = cal.dateComponents([.day], from: cal.startOfDay(for: Date()), to: cal.startOfDay(for: date))
    return comps.day ?? 0
}

private func countdownPreview(dueDate: Date?) -> String {
    guard let due = dueDate else { return "No date" }
    let r = daysFromToday(to: due)
    if r > 1 { return "\(r) days left" }
    if r == 1 { return "1 day left" }
    if r == 0 { return "Due today" }
    if r == -1 { return "Overdue by 1 day" }
    return "Overdue by \(-r) days"
}

private func countdownOverdue(dueDate: Date?, completed: Bool) -> Bool {
    guard !completed, let due = dueDate else { return false }
    return daysFromToday(to: due) < 0
}

private func combineDateAndMinutes(date: Date, minutes: Int) -> Date {
    let cal = Calendar.current
    let start = cal.startOfDay(for: date)
    return cal.date(byAdding: .minute, value: minutes, to: start) ?? start
}

private func minutesSinceMidnight(of date: Date) -> Int {
    let comps = Calendar.current.dateComponents([.hour, .minute], from: date)
    return (comps.hour ?? 0) * 60 + (comps.minute ?? 0)
}

/// Display order for the unit picker comes from shared `MetricUnit.entries`;
/// labels and names stay in shared Kotlin.

/// Draft state for the details form. Hoisted to the parent view so the
/// commit buttons own the save; shared by the sheet and the inspector.
@MainActor
final class NestedDetailsDraft: ObservableObject {
    @Published var minutes = ""
    @Published var policy = "IncludeChildren"
    @Published var showTracked = false
    @Published var showProgress = false
    @Published var progress = 0.0
    @Published var metrics: [NestedMetricDraft] = []

    /// (Re)initialise from the persisted item.
    func load(from item: NestedListItem) {
        minutes = item.actualMinutes > 0 ? String(item.actualMinutes) : ""
        policy = item.metricRollupPolicy.name
        showTracked = item.showTrackedMinutes
        if let p = item.progressPercent?.int32Value {
            showProgress = true
            progress = Double(max(0, min(100, Int(p))))
        } else {
            showProgress = false
            progress = 0
        }
        metrics = item.manualMetrics.map {
            NestedMetricDraft(
                name: $0.name,
                value: $0.value,
                target: $0.targetValue ?? "",
                unit: $0.unit,
                customUnit: $0.customUnit ?? "",
                completed: $0.isCompleted,
                dueDate: $0.dueDateEpochDays.map { nestedDate(fromEpochDays: Int64($0.int32Value)) },
                dueTimeMinutes: $0.dueTimeMinutes.map { Int($0.int32Value) }
            )
        }
    }

    func save(state: NestedEditorState, itemId: String) {
        let mins = Int32(minutes.trimmingCharacters(in: .whitespaces)) ?? 0
        state.updateMetricsSettings(id: itemId, minutes: mins, policy: policy, show: showTracked)
        state.updateProgress(id: itemId, value: showProgress ? Int32(progress.rounded()) : nil)
        // Encode as MetricItem JSON for the shared decoder.
        // Date-based units carry no value/target; the shared bridge
        // (isValidForSave) keeps them when a due date is set.
        let arr: [[String: Any]] = metrics.map { m in
            let isDate = (m.unit == .countdown || m.unit == .duedate)
            var d: [String: Any] = [
                "name": m.name,
                "value": isDate ? "" : m.value,
                "sortOrder": 0,
                "enabled": true,
                "unit": m.unit.name,
                "isCompleted": m.completed,
            ]
            d["targetValue"] = (isDate || m.target.isEmpty) ? NSNull() : m.target
            d["customUnit"] = m.customUnit.isEmpty ? NSNull() : m.customUnit
            d["dueDateEpochDays"] = m.dueDate.map { Int(nestedEpochDays(from: $0)) } ?? NSNull()
            d["dueTimeMinutes"] = m.dueTimeMinutes ?? NSNull()
            return d
        }
        if let data = try? JSONSerialization.data(withJSONObject: arr),
           let json = String(data: data, encoding: .utf8)
        {
            state.replaceMetrics(id: itemId, json: json)
        }
    }
}

/// Details body (overview stats, time & rollup, progress, custom metrics).
/// The parent owns the draft and supplies the commit buttons, so the same
/// form backs both the sheet and the inspector.
struct NestedDetailsForm: View {
    @ObservedObject var draft: NestedDetailsDraft
    let state: NestedEditorState
    let item: NestedListItem

    var body: some View {
        let node = state.indexById[item.id]
        let children = node?.children ?? []
        let isLeaf = children.isEmpty
        let directChildCount = children.count
        let totalChildCount = state.descendantCount(for: item.id)
        let summary = state.summary(for: item.id)
        let doneTaskCount = summary?.doneTaskCount ?? 0
        let totalTaskCount = summary?.totalTaskCount ?? 0
        let totalTrackedMinutes = summary?.trackedMinutes ?? 0
        return ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                // Overview stat cards (Android Section 1 parity)
                HStack(spacing: 6) {
                    statCard(
                        title: "Children",
                        value: directChildCount == totalChildCount
                            ? "\(totalChildCount)" : "\(directChildCount) (\(totalChildCount))",
                        subtitle: totalChildCount > 0
                            ? (totalTaskCount > 0 ? "\(doneTaskCount)/\(totalTaskCount) done" : "No checkboxes")
                            : "Leaf item"
                    )
                    statCard(
                        title: "Actual time",
                        value: "\(item.actualMinutes)m",
                        subtitle: (!isLeaf && totalTrackedMinutes != Int(item.actualMinutes))
                            ? "Total: \(totalTrackedMinutes)m" : "Direct time"
                    )
                }
                // Time & rollup
                section("Time & rollup") {
                    HStack {
                        TextField("0", text: $draft.minutes)
                            .textFieldStyle(.roundedBorder)
                            .frame(width: 70)
                        Text("min").foregroundStyle(.secondary)
                        Picker("", selection: $draft.policy) {
                            Text("Include children").tag("IncludeChildren")
                            Text("Own item only").tag("OwnOnly")
                            Text("Exclude from parent").tag("ExcludeFromParent")
                        }
                        .pickerStyle(.menu)
                        .labelsHidden()
                    }
                    if !isLeaf {
                        Toggle(isOn: $draft.showTracked) {
                            VStack(alignment: .leading, spacing: 1) {
                                Text("Show tracked minutes on row")
                                Text("\(totalTrackedMinutes) min total rollup")
                                    .font(.caption).foregroundStyle(.secondary)
                            }
                        }
                    }
                }
                // Progress
                section("Progress") {
                    Toggle("Show progress", isOn: $draft.showProgress)
                    if draft.showProgress {
                        HStack {
                            Slider(value: $draft.progress, in: 0...100)
                            Text("\(Int(draft.progress))%")
                                .font(.callout).bold()
                                .foregroundStyle(Color.accentColor)
                                .frame(width: 44, alignment: .trailing)
                        }
                    }
                }
                // Custom metrics
                section("Custom metrics") {
                    ForEach($draft.metrics) { $m in
                            VStack(alignment: .leading, spacing: 6) {
                                HStack {
                                    Toggle("", isOn: $m.completed).labelsHidden()
                                    TextField("Metric name", text: $m.name)
                                        .textFieldStyle(.roundedBorder)
                                    Button {
                                        draft.metrics.removeAll { $0.id == m.id }
                                    } label: {
                                        Image(systemName: "trash").foregroundStyle(.red)
                                    }
                                    .buttonStyle(.plain)
                                }
                                if $m.wrappedValue.unit == .countdown || $m.wrappedValue.unit == .duedate {
                                    HStack {
                                        DatePicker(
                                            "Due",
                                            selection: Binding(
                                                get: { $m.wrappedValue.dueDate ?? Calendar.current.startOfDay(for: Date()) },
                                                set: { $m.wrappedValue.dueDate = $0 }
                                            ),
                                            displayedComponents: .date
                                        )
                                        .labelsHidden()
                                        .frame(width: 120)
                                        if $m.wrappedValue.unit == .countdown {
                                            Text(countdownPreview(dueDate: $m.wrappedValue.dueDate))
                                                .font(.caption)
                                                .foregroundStyle(countdownOverdue(dueDate: $m.wrappedValue.dueDate, completed: $m.wrappedValue.completed) ? .red : .secondary)
                                        } else {
                                            Toggle("Time", isOn: Binding(
                                                get: { $m.wrappedValue.dueTimeMinutes != nil },
                                                set: { $m.wrappedValue.dueTimeMinutes = $0 ? ($m.wrappedValue.dueTimeMinutes ?? 540) : nil }
                                            ))
                                            if $m.wrappedValue.dueTimeMinutes != nil {
                                                DatePicker(
                                                    "",
                                                    selection: Binding(
                                                        get: {
                                                            combineDateAndMinutes(
                                                                date: $m.wrappedValue.dueDate ?? Calendar.current.startOfDay(for: Date()),
                                                                minutes: $m.wrappedValue.dueTimeMinutes ?? 540
                                                            )
                                                        },
                                                        set: { $m.wrappedValue.dueTimeMinutes = minutesSinceMidnight(of: $0) }
                                                    ),
                                                    displayedComponents: .hourAndMinute
                                                )
                                                .labelsHidden()
                                            }
                                        }
                                        Spacer()
                                        unitPicker(for: $m)
                                    }
                                } else {
                                    HStack {
                                        TextField("Value", text: $m.value)
                                            .textFieldStyle(.roundedBorder)
                                        TextField("Target", text: $m.target)
                                            .textFieldStyle(.roundedBorder)
                                        Spacer()
                                        unitPicker(for: $m)
                                    }
                                    if m.unit == .custom {
                                        TextField("Custom unit (e.g. kg, pts)", text: $m.customUnit)
                                            .textFieldStyle(.roundedBorder)
                                    }
                                }
                            }
                            .padding(6)
                            .background(Color.secondary.opacity(0.08), in: RoundedRectangle(cornerRadius: 6))
                        }
                        Button {
                            draft.metrics.append(NestedMetricDraft())
                        } label: {
                            Label("Add metric", systemImage: "plus")
                        }
                        .buttonStyle(.link)
                    }
                }
            }
    }

    /// Android Section parity: all-caps header in the highlight color over
    /// a soft container, mirroring NestedItemDetailsDialog.
    private func section<Content: View>(
        _ title: String,
        @ViewBuilder content: () -> Content
    ) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title.uppercased())
                .font(.caption).bold()
                .foregroundStyle(Color.accentColor)
            content()
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 10).padding(.vertical, 8)
        .background(Color.secondary.opacity(0.08), in: RoundedRectangle(cornerRadius: 8))
    }

    private func statCard(title: String, value: String, subtitle: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title).font(.caption).foregroundStyle(.secondary)
            Text(value).font(.headline).bold()
            Text(subtitle).font(.caption).foregroundStyle(.secondary).lineLimit(1)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 10).padding(.vertical, 8)
        .background(Color.secondary.opacity(0.12), in: RoundedRectangle(cornerRadius: 8))
    }

    @ViewBuilder
    private func unitPicker(for metric: Binding<NestedMetricDraft>) -> some View {
        Picker("", selection: Binding(
            get: { metric.wrappedValue.unit },
            set: { u in
                var d = metric.wrappedValue
                d.unit = u
                applyMetricUnitDefault(draft: &d, unit: u)
                metric.wrappedValue = d
            }
        )) {
            ForEach(MetricUnit.entries, id: \.self) { u in
                Text(u.displayName(customUnit: nil)).tag(u)
            }
        }
        .pickerStyle(.menu)
        .frame(width: 120)
    }
}

// MARK: - Details sheet

struct NestedDetailsSheet: View {
    let state: NestedEditorState
    let item: NestedListItem
    @Environment(\.dismiss) private var dismiss
    @StateObject private var draft = NestedDetailsDraft()

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Item details").font(.headline)
            Text(item.text.isEmpty ? "Untitled item" : item.text)
                .foregroundStyle(.secondary).lineLimit(2)
            if let ms = item.completedAtMillis?.int64Value {
                Text("Completed · \(Date(timeIntervalSince1970: TimeInterval(ms) / 1000).formatted(date: .abbreviated, time: .shortened))")
                    .font(.caption).foregroundStyle(.secondary)
            }
            NestedDetailsForm(draft: draft, state: state, item: item)
            HStack {
                Spacer()
                Button("Cancel") { dismiss() }.keyboardShortcut(.cancelAction)
                Button("Save") {
                    draft.save(state: state, itemId: item.id)
                    dismiss()
                }
                .keyboardShortcut(.defaultAction)
            }
        }
        .padding()
        .frame(width: 460, height: 560)
        .onAppear { draft.load(from: item) }
    }
}

// MARK: - Formatting bar (selected row)

struct NestedFormattingBar: View {
    let state: NestedEditorState
    let item: NestedListItem

    @Environment(\.nestedReadingPalette) private var readingPalette
    @State private var showDates = false
    @State private var showLabel = false
    @State private var showTags = false
    @State private var showTextStyle = false
    @State private var showPriority = false
    @State private var showCalloutTitle = false
    @State private var showEmojiPicker = false
    @State private var showBorderPicker = false
    @State private var showCalloutPicker = false
    @State private var showGuidePicker = false
    @State private var showSymbolPicker = false
    @State private var showColorPicker = false

    /// Toggleable style flags and text sizes in picker order.
    private let styleFlags: [NestedTextStyleFlag] = [
        .bold, .italic, .strikethrough, .underline
    ]
    private let fontFamilies: [NestedFontFamily] = [
        .default_, .serif, .mono, .hand
    ]
    private let textSizes: [NestedTextSize] = [
        .small, .normal, .medium, .large, .extralarge, .huge
    ]

    /// Row block shapes in picker order.
    private let blocks: [NestedBlockKind] = [.outline, .paragraph, .quote, .divider]

    /// Filled-flag tint from the shared TaskPriority palette (None → secondary).
    private func priorityTint(_ priority: TaskPriority) -> Color {
        if let hex = priority.priorityHex(), let color = Color(nestedHex: hex) {
            return color
        }
        return .secondary
    }

    /// Writes straight through to the shared use case, so the picker's
    /// binding is the source of truth (no draft state to commit).
    private var guideEmojiBinding: Binding<String> {
        Binding(
            get: { GuideDot.shared.emoji(raw: item.guideDot) ?? "" },
            set: { state.updateGuideDot(id: item.id, emoji: $0) }
        )
    }

    private func barBtn(
        _ system: String,
        tint: Color = .secondary,
        help: String,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Image(systemName: system)
                .imageScale(.medium)
                .foregroundStyle(tint)
                .frame(width: 28, height: 28)
        }
        .buttonStyle(.borderless)
        .accessibilityLabel(help)
        .help(help)
    }

    var body: some View {
        let hasChildren = !(state.indexById[item.id]?.children.isEmpty ?? true)
        HStack(spacing: 6) {
            // Text style popover: style rows plus checkbox actions.
            Button {
                showTextStyle.toggle()
            } label: {
                NestedMenuTrigger(
                    symbol: "textformat.size",
                    tint: (item.textStyle.isNormal && item.textSize == .normal && item.fontFamily == .default_ && item.block == NestedBlockKind.outline)
                        ? .secondary : .accentColor
                )
            }
            .buttonStyle(.borderless)
            .accessibilityLabel("Text style")
            .help("Text style")
            .popover(isPresented: $showTextStyle, arrowEdge: .bottom) {
                NestedTextStylePickerView(
                    item: item,
                    hasChildren: hasChildren,
                    blocks: blocks,
                    styleFlags: styleFlags,
                    fontFamilies: fontFamilies,
                    textSizes: textSizes,
                    onApplyPreset: { preset in
                        state.applyPreset(id: item.id, preset: preset)
                    },
                    onBlock: { block in
                        state.updateBlock(id: item.id, block: block)
                    },
                    onToggleStyleFlag: { flag in
                        state.toggleTextStyleFlag(id: item.id, flag: flag)
                    },
                    onClearTextStyle: {
                        state.clearTextStyle(id: item.id)
                    },
                    onFontFamily: { family in
                        state.updateFontFamily(id: item.id, fontFamily: family)
                    },
                    onTextSize: { size in
                        state.updateTextSize(id: item.id, size: size)
                    },
                    onToggleCheckbox: {
                        state.setCheckboxEnabled(id: item.id, enabled: !item.checkboxEnabled)
                    },
                    onAddChildCheckboxes: {
                        state.enableCheckboxForChildren(id: item.id)
                    }
                )
            }
            // Text + background color in one popover (Text | Background side
            // by side). The popover stays open while picking so both colors
            // can be tuned in one pass; clicking outside dismisses.
            Button {
                showColorPicker.toggle()
            } label: {
                NestedMenuTrigger(
                    symbol: "paintpalette",
                    tint: (item.textColor == NestedColorToken.default_ && item.backgroundColor == NestedColorToken.default_)
                        ? .secondary
                        : .accentColor
                )
            }
            .buttonStyle(.borderless)
            .accessibilityLabel("Text and background color")
            .help("Text and background color")
            .popover(isPresented: $showColorPicker, arrowEdge: .bottom) {
                NestedColorPickerView(
                    item: item,
                    onTextColor: { color in
                        state.updateTextColor(id: item.id, color: color)
                    },
                    onBackgroundColor: { color in
                        state.updateBackgroundColor(id: item.id, color: color)
                    }
                )
            }
            // Border: Style + Width + Shape + Color side by side so the 4
            // groups do not stack into a 38-row menu. NSMenu is strictly
            // vertical, so this uses a SwiftUI popover with a horizontal
            // 4-column layout (mirrors Android's chip FlowRow sections).
            Button {
                showBorderPicker.toggle()
            } label: {
                NestedMenuTrigger(
                    symbol: "square.dashed",
                    tint: item.borderStyle == NestedBorderStyle.none ? .secondary : .accentColor
                )
            }
            .buttonStyle(.borderless)
            .accessibilityLabel("Border")
            .help("Border")
            .popover(isPresented: $showBorderPicker, arrowEdge: .bottom) {
                NestedBorderPickerView(
                    item: item,
                    onShape: { state.updateBorderShape(id: item.id, shape: $0) },
                    onStyle: { state.updateBorderStyle(id: item.id, style: $0) },
                    onWidth: { state.updateBorderWidth(id: item.id, width: $0) },
                    onColor: { state.updateBorderColor(id: item.id, color: $0) }
                )
            }
            // Callout: a visual frame that owns the row's card and can carry
            // a custom title (defaults to the style name). Side-by-side
            // popover (Callout | Layout/Actions) instead of a 21-row menu.
            Button {
                showCalloutPicker.toggle()
            } label: {
                NestedMenuTrigger(
                    symbol: "text.bubble",
                    tint: item.callout == NestedCalloutStyle.none
                        ? .secondary
                        : nestedTokenColor(item.callout.spec()?.accent ?? NestedColorToken.default_)
                )
            }
            .buttonStyle(.borderless)
            .accessibilityLabel("Callout")
            .help("Callout")
            .popover(isPresented: $showCalloutPicker, arrowEdge: .bottom) {
                NestedCalloutPickerView(
                    item: item,
                    onCallout: { style in
                        state.updateCalloutStyle(id: item.id, style: style)
                    },
                    onLayout: { layout in
                        state.updateCalloutLayout(id: item.id, layout: layout)
                    },
                    onShowTitleEditor: {
                        showCalloutPicker = false
                        DispatchQueue.main.async { showCalloutTitle = true }
                    },
                    onReset: {
                        state.resetCalloutToDefaults(id: item.id)
                    }
                )
            }
            // Guide dot + color in one popover (Dot | Color side by side).
            // The emoji popover is presented after the guide popover is
            // dismissed to avoid presenting one popover from another.
            Button {
                showGuidePicker.toggle()
            } label: {
                NestedMenuTrigger(
                    symbol: GuideDot.shared.isNoDot(raw: item.guideDot)
                        ? "nosign"
                        : GuideDot.shared.symbolKey(raw: item.guideDot).map { appSymbol($0) } ?? "smallcircle.filled.circle",
                    emoji: GuideDot.shared.emoji(raw: item.guideDot),
                    tint: {
                        if let color = item.guideDotColor {
                            return nestedTokenColor(color)
                        }
                        return item.guideDot == nil ? .secondary : .accentColor
                    }()
                )
            }
            .buttonStyle(.borderless)
            .disabled(state.cleanModeEnabled)
            .accessibilityLabel("Guide dot, line and color")
            .help(state.cleanModeEnabled ? "Guide dot, line and color (hidden in Clean mode)" : "Guide dot, line and color")
            .popover(isPresented: $showGuidePicker, arrowEdge: .bottom) {
                NestedGuidePickerView(
                    item: item,
                    onGuideDot: { emoji in
                        state.updateGuideDot(id: item.id, emoji: emoji)
                    },
                    onGuideDotColor: { color in
                        state.updateGuideDotColor(id: item.id, color: color)
                    },
                    onGuideStyle: { style in
                        state.updateGuideStyle(id: item.id, style: style)
                    },
                    onNumberingStyle: { styleKey in
                        state.setNumberingStyle(id: item.id, styleKey: styleKey)
                    },
                    onShowEmojiPicker: {
                        showGuidePicker = false
                        DispatchQueue.main.async { showEmojiPicker = true }
                    },
                    onShowSymbolPicker: {
                        showGuidePicker = false
                        DispatchQueue.main.async { showSymbolPicker = true }
                    }
                )
            }
            .popover(isPresented: $showEmojiPicker, arrowEdge: .bottom) {
                EmojiPickerView(
                    selectedEmoji: guideEmojiBinding,
                    selectedEmojiCategoryTintColor: .accentColor
                )
                .frame(width: 340, height: 420)
            }
            .popover(isPresented: $showSymbolPicker, arrowEdge: .bottom) {
                NestedGuideSymbolPicker(selectedKey: GuideDot.shared.symbolKey(raw: item.guideDot)) { key in
                    state.updateGuideDot(id: item.id, emoji: GuideDot.shared.fromSymbolKey(key: key))
                    showSymbolPicker = false
                }
                .frame(width: 300, height: 420)
            }
            // Priority popover.
            Button {
                showPriority.toggle()
            } label: {
                NestedMenuTrigger(
                    symbol: item.priority == TaskPriority.none ? "flag" : "flag.fill",
                    tint: priorityTint(item.priority)
                )
            }
            .buttonStyle(.borderless)
            .accessibilityLabel("Priority")
            .help("Priority")
            .popover(isPresented: $showPriority, arrowEdge: .bottom) {
                NestedPriorityPickerView(item: item) { priority in
                    state.updatePriority(id: item.id, priority: priority)
                }
            }
            // Label popover.
            barBtn(
                item.label?.isEmpty == false ? "bookmark.fill" : "bookmark",
                tint: item.label?.isEmpty == false ? Color.accentColor : .secondary,
                help: "Label"
            ) {
                showLabel = true
            }
            .popover(isPresented: $showLabel, arrowEdge: .bottom) {
                NestedLabelEditor(
                    initialLabel: item.label,
                    predefined: state.predefinedLabels,
                    onSave: { label in
                        state.updateLabel(id: item.id, label: label)
                        showLabel = false
                    },
                    onClear: {
                        state.updateLabel(id: item.id, label: nil)
                        showLabel = false
                    }
                )
            }
            // Tags: multi-select popover; toggles stay open like Android's
            // TagOptionMenu so several tags can be applied in one pass.
            barBtn(
                item.tags.isEmpty ? "tag" : "tag.fill",
                tint: item.tags.isEmpty ? .secondary : Color.accentColor,
                help: "Tags"
            ) {
                showTags = true
            }
            .popover(isPresented: $showTags, arrowEdge: .bottom) {
                NestedTagPickerView(
                    tags: state.availableTags,
                    selectedTagIds: Set(item.tags.map(\.id)),
                    onToggle: { tagId in
                        state.toggleTag(id: item.id, tagId: tagId)
                    }
                )
            }
            // Dates
            barBtn(
                "calendar",
                tint: (item.startDate != nil || item.endDate != nil) ? Color.accentColor : .secondary,
                help: "Date range"
            ) {
                showDates = true
            }
            .popover(isPresented: $showDates, arrowEdge: .bottom) {
                // A dedicated child seeded from the item's dates: popover
                // content is built separately from the bar, so keeping the
                // draft in the bar's @State left the first render stale.
                NestedDateRangePopover(
                    startEpochDays: item.startDate?.toEpochDays(),
                    endEpochDays: item.endDate?.toEpochDays(),
                    onSave: { start, end in
                        state.updateDates(id: item.id, start: start, end: end)
                        showDates = false
                    },
                    onClear: {
                        state.updateDates(id: item.id, start: nil, end: nil)
                        showDates = false
                    }
                )
            }
            // Item text
            barBtn(
                "pencil",
                help: "Edit text (E)"
            ) {
                state.showItemTextSheet = true
            }
            // Note
            barBtn(
                "note.text",
                tint: (item.note?.isEmpty ?? true) ? .secondary : Color.accentColor,
                help: "Edit note (N)"
            ) {
                state.showNoteSheet = true
            }
            // Check
            barBtn(
                item.checked ? "checkmark.circle.fill" : "checkmark.circle",
                tint: item.checked ? Color.accentColor : .secondary,
                help: item.checked ? "Uncheck" : "Check off"
            ) {
                state.setCheckedExact(id: item.id, checked: !item.checked)
            }
            // Details
            barBtn("info.circle", help: "Item details (D)") {
                state.showDetailsSheet = true
            }
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .frame(maxWidth: .infinity, alignment: .center)
        .background(readingPalette.header)
        .sheet(isPresented: $showCalloutTitle) {
            NestedCalloutTitleSheet(
                initialTitle: item.calloutTitle,
                initialIcon: item.calloutIcon,
                defaultTitle: item.callout.displayName(),
                defaultIconKey: item.callout.spec()?.iconKey ?? "info",
                onSave: { title, icon in
                    state.updateCalloutTitle(id: item.id, title: title, icon: icon)
                    showCalloutTitle = false
                },
                onUseDefault: {
                    state.updateCalloutTitle(id: item.id, title: nil, icon: nil)
                    showCalloutTitle = false
                },
                onCancel: { showCalloutTitle = false }
            )
        }
    }
}

// MARK: - Date range popover

/// Draft date-range editor for the formatting bar. State is seeded from the
/// item's stored dates at construction, so the toggles and pickers always
/// match the item on the popover's first render.
struct NestedDateRangePopover: View {
    private let initialStartEpochDays: Int64?
    private let initialEndEpochDays: Int64?
    let onSave: (Int64?, Int64?) -> Void
    let onClear: () -> Void

    @State private var startDate: Date
    @State private var endDate: Date
    @State private var hasStart: Bool
    @State private var hasEnd: Bool

    init(
        startEpochDays: Int64?,
        endEpochDays: Int64?,
        onSave: @escaping (Int64?, Int64?) -> Void,
        onClear: @escaping () -> Void
    ) {
        initialStartEpochDays = startEpochDays
        initialEndEpochDays = endEpochDays
        self.onSave = onSave
        self.onClear = onClear
        _startDate = State(initialValue: Self.draftDate(startEpochDays))
        _endDate = State(initialValue: Self.draftDate(endEpochDays))
        _hasStart = State(initialValue: startEpochDays != nil)
        _hasEnd = State(initialValue: endEpochDays != nil)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            // Two columns keep the longer labels ("Yesterday", "Tomorrow")
            // from truncating inside the 240pt popover.
            LazyVGrid(
                columns: [
                    GridItem(.flexible(), spacing: 6),
                    GridItem(.flexible(), spacing: 6)
                ],
                spacing: 6
            ) {
                ForEach(nestedDatePresetOptions) { preset in
                    Button(preset.label) { applyDatePreset(preset) }
                        .buttonStyle(.bordered)
                        .controlSize(.small)
                        .frame(maxWidth: .infinity)
                        .focusable(false)
                        .focusEffectDisabled()
                }
            }
            Toggle("Start", isOn: Binding(get: { hasStart }, set: setStartEnabled))
            DatePicker("", selection: $startDate, displayedComponents: .date)
                .labelsHidden().disabled(!hasStart)
                .onChange(of: startDate) { _, _ in reorderDateRange(changedStart: true) }
            Toggle("End", isOn: Binding(get: { hasEnd }, set: setEndEnabled))
            DatePicker("", selection: $endDate, displayedComponents: .date)
                .labelsHidden().disabled(!hasEnd)
                .onChange(of: endDate) { _, _ in reorderDateRange(changedStart: false) }
            HStack {
                Button("Clear") { onClear() }
                    .foregroundStyle(.red)
                Spacer()
                Button("Done") {
                    onSave(
                        hasStart ? nestedEpochDays(from: startDate) : nil,
                        hasEnd ? nestedEpochDays(from: endDate) : nil
                    )
                }
            }
        }
        .padding()
        .frame(width: 240)
        .onAppear { resetDraft() }
        .focusable(false)
        .focusEffectDisabled()
    }

    /// Re-seeds the draft when SwiftUI reuses the popover content for a new
    /// presentation, or when the item's dates changed while it was open.
    private func resetDraft() {
        startDate = Self.draftDate(initialStartEpochDays)
        endDate = Self.draftDate(initialEndEpochDays)
        hasStart = initialStartEpochDays != nil
        hasEnd = initialEndEpochDays != nil
    }

    /// Enabling a side keeps the other side: clamp the newly enabled value
    /// into the existing range instead of switching the other toggle off.
    private func setStartEnabled(_ enabled: Bool) {
        hasStart = enabled
        if enabled, hasEnd, startDate > endDate { startDate = endDate }
    }

    private func setEndEnabled(_ enabled: Bool) {
        hasEnd = enabled
        if enabled, hasStart, endDate < startDate { endDate = startDate }
    }

    /// Snaps the draft range to a shared calendar preset. Values stay local
    /// until Done.
    private func applyDatePreset(_ preset: NestedDatePresetOption) {
        let today = Int32(nestedEpochDays(from: Date()))
        guard let window = NestedAppleBridge.shared.datePresetWindow(
            presetName: preset.name,
            todayEpochDays: today
        ) else { return }
        hasStart = true
        hasEnd = true
        startDate = Self.draftDate(Int64(window.startEpochDays))
        endDate = Self.draftDate(Int64(window.endEpochDays))
    }

    /// Orders the draft through the shared Kotlin helpers so macOS matches
    /// Android: picking a start after the end clears the end, and picking an
    /// end before the start clears the start. `Int32.min` marks an unset side.
    private func reorderDateRange(changedStart: Bool) {
        let range = changedStart
            ? NestedAppleBridge.shared.orderedRangeForStart(
                startEpochDays: startEpochDays,
                endEpochDays: endEpochDays
            )
            : NestedAppleBridge.shared.orderedRangeForEnd(
                startEpochDays: startEpochDays,
                endEpochDays: endEpochDays
            )
        hasStart = range.startEpochDays != Int32.min
        hasEnd = range.endEpochDays != Int32.min
        if hasStart { startDate = Self.draftDate(Int64(range.startEpochDays)) }
        if hasEnd { endDate = Self.draftDate(Int64(range.endEpochDays)) }
    }

    private var startEpochDays: Int32 {
        hasStart ? Int32(nestedEpochDays(from: startDate)) : Int32.min
    }

    private var endEpochDays: Int32 {
        hasEnd ? Int32(nestedEpochDays(from: endDate)) : Int32.min
    }

    /// Epoch days for the draft; nil keeps today's date so an enabled picker
    /// always has a value to show.
    private static func draftDate(_ epochDays: Int64?) -> Date {
        epochDays.map { nestedDate(fromEpochDays: $0) } ?? Date()
    }
}

// MARK: - Picker primitives

/// Shared section header for the horizontal picker popovers (Border,
/// Callout). Keeps the columns visually consistent without duplicating
/// the text style in each picker.
struct NestedPickerHeader: View {
    let title: String

    var body: some View {
        Text(title)
            .font(.caption)
            .fontWeight(.bold)
            .foregroundStyle(.secondary)
    }
}

/// One tappable option row inside a picker column: checkmark (or clear
/// placeholder) + optional icon + title, with no focus ring so the
/// popover never flashes a "focused" rectangle on the first row.
struct NestedPickerRow: View {
    let title: String
    var icon: NSImage? = nil
    var selected: Bool
    var titleFont: Font? = nil
    var action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 4) {
                if selected {
                    Image(systemName: "checkmark")
                        .font(.system(size: 10, weight: .semibold))
                } else {
                    Color.clear.frame(width: 12, height: 12)
                }
                if let icon {
                    Image(nsImage: icon)
                        .resizable()
                        .frame(width: 16, height: 16)
                }
                Text(title)
                    .font(titleFont ?? .system(size: 12))
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 6)
            .padding(.vertical, 3)
            .background(selected ? Color.accentColor.opacity(0.12) : Color.clear, in: RoundedRectangle(cornerRadius: 6))
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .focusable(false)
        .opacity(selected ? 1 : 0.75)
    }
}

/// One horizontal section column: header on top, options below. Pass a
/// `width` for columns whose longest label would otherwise truncate
/// (e.g. Shape's "Cut corner").
struct NestedPickerColumn<Content: View>: View {
    let title: String
    var width: CGFloat? = nil
    @ViewBuilder let content: () -> Content

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            NestedPickerHeader(title: title)
            content()
        }
        .frame(width: width, alignment: .leading)
    }
}

/// Shared 2-column color dots used by the Border, Guide, and Text/Background pickers.
/// `selected` is the concrete token (`.default_` means theme-following
/// hollow ring); callers map to/from their nullable storage.
struct NestedColorSwatchGrid: View {
    let selected: NestedColorToken
    let onSelect: (NestedColorToken) -> Void

    var body: some View {
        LazyVGrid(columns: [GridItem(.fixed(92), alignment: .leading), GridItem(.fixed(92), alignment: .leading)], spacing: 6) {
            ForEach(NestedColorToken.entries, id: \.self) { t in
                let isSelected = t == selected
                Button {
                    onSelect(t)
                } label: {
                    HStack(spacing: 6) {
                        Group {
                            if t == NestedColorToken.default_ {
                                Circle()
                                    .strokeBorder(Color.secondary, lineWidth: 1.5)
                                    .background(Circle().fill(Color.clear))
                            } else {
                                Circle()
                                    .fill(nestedTokenColor(t))
                                    .strokeBorder(Color.secondary.opacity(0.4), lineWidth: 1)
                            }
                        }
                        .frame(width: 16, height: 16)
                        .contentShape(Circle())
                        .overlay {
                            if isSelected {
                                Circle()
                                    .strokeBorder(Color.accentColor, lineWidth: 2)
                                    .frame(width: 22, height: 22)
                            }
                        }
                        Text(t.name)
                            .font(.system(size: 12))
                            .foregroundStyle(isSelected ? Color.accentColor : Color.primary)
                            .lineLimit(1)
                    }
                    .padding(.horizontal, 6)
                    .padding(.vertical, 3)
                    .background(isSelected ? Color.accentColor.opacity(0.12) : Color.clear, in: RoundedRectangle(cornerRadius: 6))
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .focusable(false)
                .help(t.name)
                .accessibilityLabel(t.name)
            }
        }
        .padding(.top, 2)
    }
}

// MARK: - Border picker (horizontal sections)

/// Border controls shown side by side in a popover instead of one tall
/// `NSMenu` (Style 6 + Width 5 + Shape 9 + Color 14 = 38 rows). The
/// columns stay open while picking so Style, Width, Shape and Color can
/// be tuned in one pass; clicking outside dismisses.
struct NestedBorderPickerView: View {
    let item: NestedListItem
    let onShape: (NestedBorderShape) -> Void
    let onStyle: (NestedBorderStyle) -> Void
    let onWidth: (NestedBorderWidth?) -> Void
    let onColor: (NestedColorToken) -> Void

    var body: some View {
        HStack(alignment: .top, spacing: 16) {
            NestedPickerColumn(title: "Style") {
                ForEach(NestedBorderStyle.entries, id: \.self) { s in
                    NestedPickerRow(title: s.displayName(), selected: s == item.borderStyle) {
                        onStyle(s)
                    }
                }
            }
            // Filled paper styles (Highlighter, WashiTape) ignore width, shape
            // and border color, reading their paint from Background instead.
            // Open pen styles (SketchBox, Underline) use width and border color
            // while ignoring card shape.
            if !item.borderStyle.isClosedPaperFill() {
                NestedPickerColumn(title: "Width") {
                    NestedPickerRow(title: "Inherit", selected: item.borderWidth == nil) {
                        onWidth(nil)
                    }
                    ForEach(NestedBorderWidth.entries, id: \.self) { w in
                        NestedPickerRow(title: w.displayName(), selected: w == item.borderWidth) {
                            onWidth(w)
                        }
                    }
                }
                if !item.borderStyle.isOpenPaperStroke() {
                    NestedPickerColumn(title: "Shape", width: 100) {
                        ForEach(NestedBorderShape.entries, id: \.self) { s in
                            NestedPickerRow(title: s.displayName(), selected: s == item.borderShape) {
                                onShape(s)
                            }
                        }
                    }
                }
                NestedPickerColumn(title: "Color") {
                    NestedColorSwatchGrid(selected: item.borderColor) { t in
                        onColor(t)
                    }
                }
            }
        }
        .padding(10)
    }
}

// MARK: - Callout picker (horizontal sections)

/// Callout controls shown side by side in a popover instead of one tall
/// `NSMenu` (Callout 11 + Layout 4 + Title & Reset = 21 rows). Layout and
/// actions sit beside the style list; the popover stays open while picking
/// and dismisses on click outside.
struct NestedCalloutPickerView: View {
    let item: NestedListItem
    let onCallout: (NestedCalloutStyle) -> Void
    let onLayout: (NestedCalloutLayout?) -> Void
    let onShowTitleEditor: () -> Void
    let onReset: () -> Void

    var body: some View {
        HStack(alignment: .top, spacing: 16) {
            NestedPickerColumn(title: "Callout", width: 120) {
                ForEach(NestedCalloutStyle.entries, id: \.self) { s in
                    NestedPickerRow(title: s.displayName(), icon: nestedCalloutMenuImage(s), selected: s == item.callout) {
                        onCallout(s)
                    }
                }
            }
            if item.callout != NestedCalloutStyle.none {
                VStack(alignment: .leading, spacing: 2) {
                    NestedPickerHeader(title: "Layout")
                    ForEach(NestedCalloutLayout.entries, id: \.self) { l in
                        let activeLayout = item.calloutLayout ?? item.callout.spec()?.layout
                        let defaultLayout = item.callout.spec()?.layout
                        NestedPickerRow(title: l.name, selected: l == activeLayout) {
                            onLayout(l == defaultLayout ? nil : l)
                        }
                    }
                    NestedPickerHeader(title: "Title & icon")
                        .padding(.top, 6)
                    NestedPickerRow(title: "Custom title & icon…", selected: item.calloutTitle != nil || item.calloutIcon != nil) {
                        onShowTitleEditor()
                    }
                    Divider()
                        .padding(.vertical, 4)
                    NestedPickerRow(title: "Reset to callout defaults", selected: false) {
                        onReset()
                    }
                }
                .frame(width: 180, alignment: .leading)
            }
        }
        .padding(10)
    }
}

// MARK: - Guide picker (horizontal sections)

/// Dot + color controls shown side by side in a popover instead of two
/// `NSMenu`s. The emoji and symbol pickers are deliberately *not* nested:
/// tapping either row dismisses this popover first, then the caller presents
/// the second popover from the toolbar button's anchor.
struct NestedGuidePickerView: View {
    let item: NestedListItem
    let onGuideDot: (String?) -> Void
    let onGuideDotColor: (NestedColorToken?) -> Void
    let onGuideStyle: (NestedGuideStyle) -> Void
    let onNumberingStyle: (String) -> Void
    let onShowEmojiPicker: () -> Void
    let onShowSymbolPicker: () -> Void

    var body: some View {
        HStack(alignment: .top, spacing: 16) {
            NestedPickerColumn(title: "Dot") {
                NestedPickerRow(title: "Default dot", selected: item.guideDot == nil) {
                    onGuideDot(nil)
                }
                NestedPickerRow(title: "No leaf dot", selected: GuideDot.shared.isNoDot(raw: item.guideDot)) {
                    onGuideDot(GuideDot.shared.NoDot)
                }
                NestedPickerRow(title: GuideDot.shared.emoji(raw: item.guideDot) == nil ? "Choose emoji…" : "Change emoji…", selected: GuideDot.shared.emoji(raw: item.guideDot) != nil) {
                    onShowEmojiPicker()
                }
                NestedPickerRow(title: GuideDot.shared.symbolKey(raw: item.guideDot) == nil ? "Choose symbol…" : "Change symbol…", selected: GuideDot.shared.symbolKey(raw: item.guideDot) != nil) {
                    onShowSymbolPicker()
                }
            }
            NestedPickerColumn(title: "Line") {
                ForEach(NestedGuideStyle.entries, id: \.self) { style in
                    NestedPickerRow(title: style.displayName(), selected: item.guideStyle == style) {
                        onGuideStyle(style)
                    }
                }
            }
            NestedPickerColumn(title: "Children") {
                ForEach(NestedNumberingStyle.entries, id: \.self) { style in
                    NestedPickerRow(title: style.label, selected: item.numberingStyle == style) {
                        onNumberingStyle(style.key)
                    }
                }
            }
            NestedPickerColumn(title: "Color") {
                NestedColorSwatchGrid(selected: item.guideDotColor ?? NestedColorToken.default_) { t in
                    onGuideDotColor(t == NestedColorToken.default_ ? nil : t)
                }
            }
        }
        .padding(10)
    }
}

/// Grid of every registered AppSymbols key, used to pick the guide-dot glyph.
struct NestedGuideSymbolPicker: View {
    let selectedKey: String?
    let onSelect: (String) -> Void

    private static let symbolKeys: [String] = AppSymbols.shared.allSymbolKeys

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Choose symbol")
                .font(.headline)
            ScrollView {
                LazyVGrid(
                    columns: [GridItem(.adaptive(minimum: 30), spacing: 6)],
                    spacing: 6
                ) {
                    ForEach(Self.symbolKeys, id: \.self) { key in
                        let selected = key == selectedKey
                        Button {
                            onSelect(key)
                        } label: {
                            Image(systemName: appSymbol(key))
                                .font(.system(size: 14))
                                .frame(width: 30, height: 30)
                                .background(
                                    selected
                                        ? Color.accentColor.opacity(0.22)
                                        : Color.secondary.opacity(0.10),
                                    in: RoundedRectangle(cornerRadius: 7)
                                )
                        }
                        .buttonStyle(.plain)
                        .focusable(false)
                        .help(key)
                        .accessibilityLabel(key)
                    }
                }
                .padding(.vertical, 2)
            }
        }
        .padding(10)
    }
}

// MARK: - Color picker (horizontal sections)

/// Text + background color controls shown side by side in a popover
/// instead of two `NSMenu`s. The columns stay open while picking so both
/// colors can be tuned in one pass; clicking outside dismisses.
struct NestedColorPickerView: View {
    let item: NestedListItem
    let onTextColor: (NestedColorToken) -> Void
    let onBackgroundColor: (NestedColorToken) -> Void

    var body: some View {
        HStack(alignment: .top, spacing: 16) {
            NestedPickerColumn(title: "Text") {
                NestedColorSwatchGrid(selected: item.textColor) { t in
                    onTextColor(t)
                }
            }
            NestedPickerColumn(title: "Background") {
                NestedColorSwatchGrid(selected: item.backgroundColor) { t in
                    onBackgroundColor(t)
                }
            }
        }
        .padding(10)
    }
}

// MARK: - Text style and priority pickers

/// Text style controls shown side by side in a 3-column popover (Style,
/// Size, and Block plus checkbox actions). Replaces the former tall single-
/// column layout and mirrors the other horizontal formatting pickers.
struct NestedTextStylePickerView: View {
    let item: NestedListItem
    let hasChildren: Bool
    let blocks: [NestedBlockKind]
    let styleFlags: [NestedTextStyleFlag]
    let fontFamilies: [NestedFontFamily]
    let textSizes: [NestedTextSize]
    let onApplyPreset: (NestedRowPreset) -> Void
    let onBlock: (NestedBlockKind) -> Void
    let onToggleStyleFlag: (NestedTextStyleFlag) -> Void
    let onClearTextStyle: () -> Void
    let onFontFamily: (NestedFontFamily) -> Void
    let onTextSize: (NestedTextSize) -> Void
    let onToggleCheckbox: () -> Void
    let onAddChildCheckboxes: () -> Void

    private func isFlagActive(_ flag: NestedTextStyleFlag) -> Bool {
        switch flag {
        case .bold: return item.textStyle.bold
        case .italic: return item.textStyle.italic
        case .strikethrough: return item.textStyle.strikethrough
        case .underline: return item.textStyle.underline
        default: return false
        }
    }

    private func familyPreviewFont(_ family: NestedFontFamily) -> Font {
        switch family {
        case .hand: return .custom("Bradley Hand", size: 13)
        case .serif: return .system(size: 12, design: .serif)
        case .mono: return .system(size: 12, design: .monospaced)
        default: return .system(size: 12, design: .default)
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
        NestedPickerColumn(title: "Presets") {
            HStack(spacing: 4) {
                ForEach(NestedRowPreset.entries, id: \.self) { preset in
                    Button {
                        onApplyPreset(preset)
                    } label: {
                        Text(preset.displayName())
                            .font(.system(size: 11, weight: .medium))
                            .lineLimit(1)
                            .padding(.horizontal, 7)
                            .padding(.vertical, 4)
                            .background(Color.secondary.opacity(0.12), in: Capsule())
                            .contentShape(Capsule())
                    }
                    .buttonStyle(.plain)
                    .focusable(false)
                    .help(preset.displayName())
                }
            }
        }
        HStack(alignment: .top, spacing: 16) {
            NestedPickerColumn(title: "Font") {
                ForEach(fontFamilies, id: \.self) { family in
                    NestedPickerRow(
                        title: family.name,
                        selected: family == item.fontFamily,
                        titleFont: familyPreviewFont(family)
                    ) {
                        onFontFamily(family)
                    }
                }
            }
            NestedPickerColumn(title: "Style") {
                NestedPickerRow(title: "Normal", selected: item.textStyle.isNormal) {
                    onClearTextStyle()
                }
                ForEach(styleFlags, id: \.self) { flag in
                    NestedPickerRow(title: flag.name, selected: isFlagActive(flag)) {
                        onToggleStyleFlag(flag)
                    }
                }
            }
            NestedPickerColumn(title: "Size") {
                ForEach(textSizes, id: \.self) { size in
                    NestedPickerRow(title: size.name, selected: size == item.textSize) {
                        onTextSize(size)
                    }
                }
            }
            NestedPickerColumn(title: "Block") {
                ForEach(blocks, id: \.self) { block in
                    NestedPickerRow(title: block.name, selected: block == item.block) {
                        onBlock(block)
                    }
                }
                Divider()
                    .padding(.vertical, 4)
                NestedPickerHeader(title: "Checkbox")
                NestedPickerRow(
                    title: item.checkboxEnabled ? "Hide checkbox" : "Show checkbox",
                    selected: item.checkboxEnabled
                ) {
                    onToggleCheckbox()
                }
                NestedPickerRow(title: "Add checkbox for children", selected: false) {
                    onAddChildCheckboxes()
                }
                .disabled(!hasChildren)
                .opacity(hasChildren ? 1 : 0.4)
            }
        }
        }
        .padding(10)
    }
}

/// Priority rows with the same tinted flags as the toolbar trigger.
struct NestedPriorityPickerView: View {
    let item: NestedListItem
    let onPriority: (TaskPriority) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            NestedPickerHeader(title: "Priority")
            ForEach(TaskPriority.entries, id: \.self) { priority in
                NestedPickerRow(
                    title: priority.name,
                    icon: nestedPriorityFlag(priority),
                    selected: priority == item.priority
                ) {
                    onPriority(priority)
                }
            }
        }
        .padding(10)
    }
}

// MARK: - Tag picker (multi-select popover)

/// Tag chip grid for the selected row. Mirrors Android's `TagOptionMenu`:
/// tapping a chip toggles it and leaves the popover open so several tags can
/// be applied in one pass.
struct NestedTagPickerView: View {
    let tags: [TagItem]
    let selectedTagIds: Set<String>
    let onToggle: (String) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            NestedPickerHeader(title: "Tags")
            if tags.isEmpty {
                Text("No tags yet. Tags sync from Android.")
                    .font(.system(size: 12))
                    .foregroundStyle(.secondary)
            } else {
                VStack(alignment: .leading, spacing: 4) {
                    ForEach(tags, id: \.id) { tag in
                        let selected = selectedTagIds.contains(tag.id)
                        let tagColor = Color(nestedHex: tag.color) ?? .accentColor
                        Button {
                            onToggle(tag.id)
                        } label: {
                            HStack(spacing: 5) {
                                Image(systemName: "tag.fill")
                                    .font(.system(size: 10))
                                    .foregroundStyle(tagColor)
                                Text(tag.name)
                                    .font(.system(size: 12))
                                    .lineLimit(1)
                                if selected {
                                    Image(systemName: "checkmark")
                                        .font(.system(size: 10, weight: .semibold))
                                        .foregroundStyle(tagColor)
                                }
                            }
                            .padding(.horizontal, 8)
                            .padding(.vertical, 5)
                            .background(
                                selected ? tagColor.opacity(0.15) : Color.clear,
                                in: RoundedRectangle(cornerRadius: 6)
                            )
                            .overlay {
                                RoundedRectangle(cornerRadius: 6)
                                    .strokeBorder(
                                        selected ? tagColor.opacity(0.55) : Color.secondary.opacity(0.25),
                                        lineWidth: 1
                                    )
                            }
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .focusable(false)
                        .help(tag.name)
                        .accessibilityLabel(tag.name)
                    }
                }
            }
        }
        .padding(10)
    }
}

// MARK: - Label editor (popover)

struct NestedLabelEditor: View {
    let predefined: [String]
    let onSave: (String?) -> Void
    let onClear: () -> Void

    @State private var text: String

    init(
        initialLabel: String?,
        predefined: [String],
        onSave: @escaping (String?) -> Void,
        onClear: @escaping () -> Void
    ) {
        self.predefined = predefined
        self.onSave = onSave
        self.onClear = onClear
        _text = State(initialValue: initialLabel ?? "")
    }

    private var trimmed: String {
        text.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Label")
                .font(.headline)
            TextField("Add a label", text: $text)
                .textFieldStyle(.roundedBorder)
                .onSubmit { save() }
            LazyVGrid(
                columns: [GridItem(.adaptive(minimum: 100), spacing: 6, alignment: .leading)],
                alignment: .leading,
                spacing: 6
            ) {
                ForEach(predefined, id: \.self) { label in
                    let selected = trimmed == label
                    Button {
                        text = selected ? "" : label
                    } label: {
                        Text(label)
                            .font(.caption.weight(.semibold))
                            .padding(.horizontal, 10)
                            .padding(.vertical, 5)
                            .background(
                                selected
                                    ? Color.accentColor.opacity(0.20)
                                    : Color.secondary.opacity(0.12),
                                in: Capsule()
                            )
                    }
                    .buttonStyle(.plain)
                }
            }
            HStack {
                Button("Clear") { onClear() }
                    .foregroundStyle(.red)
                Spacer()
                Button("Save") { save() }
                    .keyboardShortcut(.defaultAction)
            }
        }
        .padding(10)
        .frame(minWidth: 260)
    }

    private func save() {
        onSave(trimmed.isEmpty ? nil : trimmed)
    }
}

// MARK: - Callout title sheet

struct NestedCalloutTitleSheet: View {
    let defaultTitle: String
    let defaultIconKey: String
    let onSave: (String?, String?) -> Void
    let onUseDefault: () -> Void
    let onCancel: () -> Void

    @State private var text: String
    @State private var selectedIcon: String?

    /// Every callout-capable key in the shared AppSymbols registry.
    private static let symbolKeys: [String] = AppSymbols.shared.calloutIconKeys

    init(
        initialTitle: String?,
        initialIcon: String?,
        defaultTitle: String,
        defaultIconKey: String,
        onSave: @escaping (String?, String?) -> Void,
        onUseDefault: @escaping () -> Void,
        onCancel: @escaping () -> Void
    ) {
        self.defaultTitle = defaultTitle
        self.defaultIconKey = defaultIconKey
        self.onSave = onSave
        self.onUseDefault = onUseDefault
        self.onCancel = onCancel
        _text = State(initialValue: initialTitle ?? "")
        _selectedIcon = State(initialValue: initialIcon)
    }

    private var trimmed: String {
        text.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Callout title & icon")
                .font(.headline)
            TextField(defaultTitle, text: $text)
                .textFieldStyle(.roundedBorder)
                .onSubmit { save() }
            Text("Leave empty to show \"\(defaultTitle)\".")
                .font(.caption)
                .foregroundStyle(.secondary)
            Text("Icon")
                .font(.caption.weight(.semibold))
            HStack(spacing: 8) {
                iconChip(
                    title: "Default",
                    symbol: appSymbol(defaultIconKey),
                    selected: selectedIcon == nil
                ) {
                    selectedIcon = nil
                }
                iconChip(title: "No icon", symbol: nil, selected: selectedIcon == "") {
                    selectedIcon = ""
                }
            }
            ScrollView {
                LazyVGrid(
                    columns: [GridItem(.adaptive(minimum: 30), spacing: 6)],
                    spacing: 6
                ) {
                    ForEach(Self.symbolKeys, id: \.self) { key in
                        let selected = selectedIcon == key
                        Button {
                            selectedIcon = key
                        } label: {
                            Image(systemName: appSymbol(key))
                                .font(.system(size: 14))
                                .frame(width: 30, height: 30)
                                .background(
                                    selected
                                        ? Color.accentColor.opacity(0.22)
                                        : Color.secondary.opacity(0.10),
                                    in: RoundedRectangle(cornerRadius: 7)
                                )
                        }
                        .buttonStyle(.plain)
                        .help(key)
                        .accessibilityLabel(key)
                    }
                }
                .padding(.vertical, 2)
            }
            .frame(height: 168)
            HStack {
                Button("Use defaults") { onUseDefault() }
                Spacer()
                Button("Cancel") { onCancel() }
                    .keyboardShortcut(.cancelAction)
                Button("Save") { save() }
                    .keyboardShortcut(.defaultAction)
            }
        }
        .padding(20)
        .frame(width: 420)
    }

    private func iconChip(
        title: String,
        symbol: String?,
        selected: Bool,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            HStack(spacing: 4) {
                if let symbol {
                    Image(systemName: symbol)
                        .font(.system(size: 12))
                }
                Text(title)
                    .font(.caption)
            }
            .padding(.horizontal, 9)
            .padding(.vertical, 5)
            .background(
                selected
                    ? Color.accentColor.opacity(0.22)
                    : Color.secondary.opacity(0.10),
                in: Capsule()
            )
        }
        .buttonStyle(.plain)
    }

    private func save() {
        onSave(trimmed.isEmpty ? nil : trimmed, selectedIcon)
    }
}
