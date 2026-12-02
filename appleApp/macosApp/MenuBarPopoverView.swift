//
//  MenuBarPopoverView.swift
//  macosApp — root of the menu-bar popover.
//
//  Quick Note owns the top slice (capture-first, compact) and the Nested
//  Focus section takes the remaining height, so the high-priority subtrees
//  stay readable instead of being squeezed below the note list.
//

import AppKit
import SwiftUI

struct MenuBarPopoverView: View {
    static let defaultSize = NSSize(width: 380, height: 760)

    @StateObject private var focusState = NestedFocusMenuState()

    var body: some View {
        VStack(spacing: 0) {
            // Wraps its measured content; the focus list takes the remainder.
            QuickNoteMenuView()

            Divider()

            NestedFocusMenuView(
                state: focusState,
                onOpenDocument: { documentId in
                    NestedNavigation.shared.open(documentId: documentId)
                    NotificationCenter.default.post(name: .quickNoteCloseMenu, object: nil)
                },
                onOpenEditor: {
                    NestedNavigation.shared.openEditor()
                    NotificationCenter.default.post(name: .quickNoteCloseMenu, object: nil)
                }
            )
            .padding(.horizontal, 16)
            .padding(.top, 8)
            .padding(.bottom, 12)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        }
        .frame(width: Self.defaultSize.width, height: Self.defaultSize.height)
        .onAppear {
            focusState.start()
        }
        .onDisappear {
            focusState.stop()
        }
        .onReceive(NotificationCenter.default.publisher(for: .quickNoteMenuOpened)) { _ in
            focusState.start()
        }
        .onReceive(NotificationCenter.default.publisher(for: .quickNoteMenuClosed)) { _ in
            focusState.stop()
        }
    }
}
