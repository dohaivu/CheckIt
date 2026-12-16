//
//  NestedItemTimer.swift
//  macosApp — one in-memory count-up/count-down timer for a nested item
//
//  Mirrors QuickNoteCountdown: lives in the menu bar while running, ticks from
//  date anchors, and is dropped on app quit. Stopping or finishing adds the
//  elapsed minutes to the item's actualMinutes through the shared bridge.
//

import AppKit
import Combine
import UserNotifications
import Shared

extension Notification.Name {
    /// Posted (main thread) on start, every tick, and stop/finish.
    static let nestedItemTimerChanged = Notification.Name("checkit.nestedItemTimerChanged")
}

@MainActor
final class NestedItemTimer: ObservableObject {
    static let shared = NestedItemTimer()

    enum Mode: Hashable {
        case countUp
        case countDown
    }

    @Published private(set) var isRunning = false
    @Published private(set) var mode: Mode = .countUp
    @Published private(set) var elapsedSeconds = 0
    @Published private(set) var remainingSeconds = 0
    @Published private(set) var itemText = ""
    @Published private(set) var itemId = ""
    @Published private(set) var documentId = ""
    @Published private(set) var durationSeconds = 0

    private var timer: Timer?
    private var startedAt = Date()
    private var endsAt = Date()

    /// Current timer display: elapsed for count-up, remaining for count-down.
    var timeLabel: String {
        Self.clockLabel(mode == .countDown ? remainingSeconds : elapsedSeconds)
    }

    /// "12:34 Item text" for the menu bar / sheet.
    var displayText: String {
        let title = itemText.isEmpty ? "Untitled item" : itemText
        return "\(timeLabel) \(title)"
    }

    /// Starts counting up or down. If a timer is already running, stop it first.
    @discardableResult
    func start(
        itemId: String,
        documentId: String,
        text: String,
        mode: Mode,
        durationSeconds: Int = 0
    ) -> Bool {
        guard !isRunning, !itemId.isEmpty else { return false }
        if mode == .countDown, durationSeconds <= 0 { return false }

        let firstLine = text.split(whereSeparator: { $0.isNewline }).first.map(String.init) ?? ""
        let trimmed = firstLine.trimmingCharacters(in: .whitespacesAndNewlines)
        itemText = String((trimmed.isEmpty ? "Untitled item" : trimmed).prefix(30))
        self.itemId = itemId
        self.documentId = documentId
        self.mode = mode
        self.durationSeconds = mode == .countDown ? durationSeconds : 0
        startedAt = Date()
        endsAt = startedAt.addingTimeInterval(TimeInterval(self.durationSeconds))
        elapsedSeconds = 0
        remainingSeconds = self.durationSeconds
        isRunning = true
        updateDisplay()
        scheduleTimer()
        notifyChanged()
        return true
    }

    /// Stops the running timer and adds elapsed minutes to the item.
    func stop() {
        guard isRunning else { return }
        let elapsed = max(0, Int(Date().timeIntervalSince(startedAt)))
        let targetItemId = itemId
        stopInternal()
        recordMinutes(for: targetItemId, elapsedSeconds: elapsed)
        notifyChanged()
    }

    private func scheduleTimer() {
        timer?.invalidate()
        let timer = Timer(timeInterval: 1, repeats: true) { [weak self] _ in
            Task { @MainActor [weak self] in self?.tick() }
        }
        timer.tolerance = 0.1
        RunLoop.main.add(timer, forMode: .common)
        self.timer = timer
    }

    private func tick() {
        guard isRunning else { return }
        updateDisplay()
        notifyChanged()
        if mode == .countDown, remainingSeconds == 0 {
            finish()
        }
    }

    private func updateDisplay() {
        switch mode {
        case .countUp:
            elapsedSeconds = max(0, Int(Date().timeIntervalSince(startedAt)))
            remainingSeconds = 0
        case .countDown:
            elapsedSeconds = max(0, Int(Date().timeIntervalSince(startedAt)))
            remainingSeconds = max(0, Int(endsAt.timeIntervalSinceNow.rounded(.up)))
        }
    }

    private func finish() {
        let finishedItemId = itemId
        let finishedText = itemText
        let completedSeconds = durationSeconds > 0
            ? durationSeconds
            : max(0, Int(Date().timeIntervalSince(startedAt)))
        stopInternal()
        recordMinutes(for: finishedItemId, elapsedSeconds: completedSeconds)
        notifyChanged()
        postFinishedNotification(text: finishedText)
    }

    private func stopInternal() {
        timer?.invalidate()
        timer = nil
        isRunning = false
        mode = .countUp
        elapsedSeconds = 0
        remainingSeconds = 0
        itemText = ""
        itemId = ""
        documentId = ""
        durationSeconds = 0
    }

    private func recordMinutes(for itemId: String, elapsedSeconds: Int) {
        guard !itemId.isEmpty, elapsedSeconds > 0 else { return }
        let minutes = max(1, Int((Double(elapsedSeconds) / 60.0).rounded()))
        NestedAppleBridge.shared.ensureKoin()
        NestedAppleBridge.shared.helper().addNestedItemActualMinutes(
            itemId: itemId,
            deltaMinutes: Int32(minutes)
        )
    }

    private func postFinishedNotification(text: String) {
        let content = UNMutableNotificationContent()
        content.title = "Time's up"
        content.body = text.isEmpty ? "Countdown finished." : text
        content.sound = .default
        let request = UNNotificationRequest(
            identifier: "nested-item-timer",
            content: content,
            trigger: nil
        )
        UNUserNotificationCenter.current().add(request)
    }

    private func notifyChanged() {
        NotificationCenter.default.post(name: .nestedItemTimerChanged, object: nil)
    }

    static func clockLabel(_ totalSeconds: Int) -> String {
        let hours = totalSeconds / 3600
        let minutes = (totalSeconds % 3600) / 60
        let seconds = totalSeconds % 60
        if hours > 0 {
            return String(format: "%d:%02d:%02d", hours, minutes, seconds)
        }
        return String(format: "%02d:%02d", minutes, seconds)
    }
}
