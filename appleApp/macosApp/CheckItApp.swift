//
//  CheckItApp.swift
//  CheckIt
//
//  Created by DO HAI VU on 10/9/26.
//

import SwiftUI
import Shared
import FirebaseCore

@main
struct CheckItApp: App {
    @NSApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate

    init() {
        QuickNoteAppleBridge.shared.ensureKoin()
        QuickNoteNotificationScheduler.configure()
        configureFirebase()
        QuickNoteGoogleSignIn.shared.start()
        QuickNoteFirestoreSync.shared.start()
        NestedFirestoreSync.shared.start()
    }

    // Menu-bar-only app (LSUIElement): AppDelegate owns the NSStatusItem.
    // No window scenes here; the popover hosts QuickNoteMenuView. The Settings
    // scene is what the standard macOS menu (and ⌘,) opens, so it must host the
    // same view as the status menu's Settings window.
    var body: some Scene {
        Settings {
            SettingsView()
        }
    }

    /// Requires GoogleService-Info.plist in the macosApp target (Firebase
    /// console → add a macOS app with this target's bundle ID). Without it
    /// the app keeps working offline and sync reports "not configured".
    private func configureFirebase() {
        if FirebaseApp.app() != nil {
            print("[QuickNoteSync] Firebase already configured.")
            return
        }
        guard let path = Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist") else {
            print("[QuickNoteSync] GoogleService-Info.plist missing from bundle; sync disabled until added.")
            return
        }
        FirebaseApp.configure()
        print("[QuickNoteSync] Firebase configured (plist: \(path), app: \(FirebaseApp.app() != nil ? "ready" : "nil")).")
    }
}
