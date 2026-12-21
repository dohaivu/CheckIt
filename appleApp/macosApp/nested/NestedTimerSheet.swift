//
//  NestedTimerSheet.swift
//  macosApp — sheet for starting/stopping the selected item's timer
//

import SwiftUI
import AppKit
import Shared

struct NestedTimerSheet: View {
    let state: NestedEditorState
    @ObservedObject private var timer = NestedItemTimer.shared
    @Environment(\.dismiss) private var dismiss

    @State private var mode: NestedItemTimer.Mode = .countUp
    @State private var durationMinutes = 25

    private let presets = [5, 15, 25, 60]

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            if timer.isRunning {
                runningContent
            } else {
                idleContent
            }
        }
        .padding(20)
        .frame(width: 340)
    }

    private var runningContent: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Item Timer").font(.headline)
            Text(timer.itemText)
                .font(.callout)
                .foregroundStyle(.secondary)
                .lineLimit(2)
            HStack(spacing: 8) {
                Image(systemName: "timer")
                    .foregroundStyle(Color.accentColor)
                Text(timer.timeLabel)
                    .font(.system(size: 28, weight: .semibold, design: .monospaced))
                Text(timer.mode == .countDown ? "remaining" : "elapsed")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            HStack {
                Button("Stop", role: .destructive) {
                    timer.stop()
                    dismiss()
                }
                Spacer()
                Button("Close") { dismiss() }
                    .keyboardShortcut(.cancelAction)
            }
        }
    }

    @ViewBuilder
    private var idleContent: some View {
        Text("Item Timer").font(.headline)
        if let item = state.selectedItem {
            Text(item.text.isEmpty ? "Untitled item" : item.text)
                .font(.callout)
                .foregroundStyle(.secondary)
                .lineLimit(2)

            Picker("Mode", selection: $mode) {
                Text("Count up").tag(NestedItemTimer.Mode.countUp)
                Text("Count down").tag(NestedItemTimer.Mode.countDown)
            }
            .pickerStyle(.segmented)

            if mode == .countDown {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Duration").font(.caption).foregroundStyle(.secondary)
                    HStack(spacing: 6) {
                        ForEach(presets, id: \.self) { minutes in
                            Button("\(minutes)m") {
                                durationMinutes = minutes
                            }
                            .buttonStyle(.bordered)
                            .controlSize(.small)
                            .tint(durationMinutes == minutes ? .accentColor : nil)
                        }
                    }
                    HStack {
                        TextField("Minutes", value: $durationMinutes, format: .number)
                            .textFieldStyle(.roundedBorder)
                            .frame(width: 70)
                        Text("minutes").foregroundStyle(.secondary)
                    }
                }
            }

            HStack {
                Spacer()
                Button("Cancel") { dismiss() }
                    .keyboardShortcut(.cancelAction)
                Button("Start") {
                    guard let item = state.selectedItem else { return }
                    let started = timer.start(
                        itemId: item.id,
                        documentId: state.selectedDocId,
                        text: item.text,
                        mode: mode,
                        durationSeconds: mode == .countDown ? max(1, durationMinutes) * 60 : 0
                    )
                    if started { dismiss() }
                }
                .keyboardShortcut(.defaultAction)
                .disabled(mode == .countDown && durationMinutes <= 0)
            }
        } else {
            Text("Select an item in the outline first.")
                .font(.callout)
                .foregroundStyle(.secondary)
            HStack {
                Spacer()
                Button("Close") { dismiss() }
                    .keyboardShortcut(.cancelAction)
            }
        }
    }
}
