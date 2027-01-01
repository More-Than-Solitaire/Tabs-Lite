import SharedStubs
import SwiftUI

extension TabCommands {
    /// The Tab menu's keyboard shortcuts (`AppCommands`) for a tab. Moving through the playlist from the keyboard goes
    /// with the page turner as a Tabs Lite Pro feature; the buttons on screen are for everyone.
    @MainActor static func forTab(_ viewModel: any TabViewModeling, router: Router) -> TabCommands {
        let state = viewModel.state
        let playlist = state.chords.isPlus ? state.playlist : nil
        return TabCommands(
            id: TabCommands.ID(
                viewModel: ObjectIdentifier(viewModel),
                canTranspose: state.showsChords,
                nextEntryId: playlist?.nextEntryId,
                previousEntryId: playlist?.previousEntryId
            ),
            biggerText: { viewModel.onZoom(zoomFactor: 1.1); viewModel.onZoomFinished() },
            smallerText: { viewModel.onZoom(zoomFactor: 1 / 1.1); viewModel.onZoomFinished() },
            resetText: { viewModel.onZoomReset() },
            transposeUp: state.showsChords ? { viewModel.onTransposeUpClick() } : nil,
            transposeDown: state.showsChords ? { viewModel.onTransposeDownClick() } : nil,
            toggleAutoscroll: { viewModel.onAutoscrollButtonClick() },
            stepAutoscrollSpeed: { viewModel.onKeyboardSpeedStep(faster: $0) },
            toggleFavorite: { viewModel.onFavoriteButtonClick() },
            nextSong: playlist?.nextEntryId.map { id in { ProReports.pageTurnerUsed(); router.openPlaylistEntry(entryId: id) } },
            previousSong: playlist?.previousEntryId.map { id in { ProReports.pageTurnerUsed(); router.openPlaylistEntry(entryId: id) } }
        )
    }
}

/// Takes the keys of a page turner, foot pedal or keyboard while the tab screen is open (`PageTurnerKeys.kt`)
struct TabKeyHandling: ViewModifier {
    let viewModel: any TabViewModeling
    /// Scrolls the tab when a page is turned
    let autoscroll: AutoscrollDriver
    @Environment(Router.self) private var router
    @FocusState private var focused: Bool
    /// Whether Tab was pressed here, which page turners and foot pedals don't have
    @State private var usesKeyboard = false

    private var state: TabUiState { viewModel.state }

    func body(content: Content) -> some View {
        content
        .background {
            if !takesPageTurner {
                KeyHolder { key in
                    guard key == .escape else { return false }
                    router.escape()
                    return true
                }
                .accessibilityHidden(true)
            }
        }
        .focusable(takesPageTurner)
        .focused($focused)
        .focusEffectDisabled()
        .onKeyPress(keys: [.downArrow, .rightArrow, .pageDown, .space]) { pageTurner(forward: true, press: $0) }
        .onKeyPress(keys: [.upArrow, .leftArrow, .pageUp]) { pageTurner(forward: false, press: $0) }
        // only a keyboard has Tab, so its keys aren't a page turner's from then on
        .onKeyPress(.tab) {
            usesKeyboard = true
            return .ignored
        }
        .onKeyPress(keys: HeldKey.escapeKeys) { _ in
            router.escape()
            return .handled
        }
        // picking songs in the list beside the tab took the keyboard
        .onReceive(NotificationCenter.default.publisher(for: .keyHolderLeft)) { _ in
            if takesPageTurner { updateFocus() }
        }
        // the page turner mode is loaded after the screen appears, and can change in settings
        .onChange(of: takesPageTurner, initial: true) { updateFocus() }
    }

    /// Takes the keyboard for a page turner, or lets go of it. Not at once, as the update that makes this focusable has to end
    /// first, and again later, as the `KeyHolder` of the screen before goes on trying to take it for as long.
    private func updateFocus() {
        for delay in KeyHolder.retryDelays {
            DispatchQueue.main.asyncAfter(deadline: .now() + delay) { takeOrLeaveFocus() }
        }
    }

    /// `updateFocus`, once; leaves the keyboard with a text field or a sheet over the tab
    private func takeOrLeaveFocus() {
        guard takesPageTurner else {
            focused = false
            return
        }
        if UIResponder.isTyping || KeyWindow.current?.rootViewController?.presentedViewController != nil { return }
        guard focused, UIResponder.current is any HoldsKeyboard else {
            focused = true
            return
        }
        // SwiftUI doesn't know that a `KeyHolder` took the keyboard, and setting what it already has does nothing
        focused = false
        DispatchQueue.main.async { focused = true }
    }

    /// Whether a page turner press does something, if only saying that it needs Pro
    private var takesPageTurner: Bool { state.pageTurnerMode != .off || state.pageTurnerNeedsPro }

    /// A Bluetooth page turner, foot pedal or keyboard press (`PageTurnerKeys.kt`)
    private func pageTurner(forward: Bool, press: KeyPress) -> KeyPress.Result {
        // ⌘, ⌥ or ⌃ with an arrow is a keyboard shortcut (`AppCommands`), not a page turner press
        if !press.modifiers.isDisjoint(with: [.command, .option, .control]) { return .ignored }
        if state.pageTurnerNeedsPro && usesKeyboard {
            // Page Up and Page Down scroll without Pro on a keyboard, as anywhere
            guard press.key == .pageUp || press.key == .pageDown else { return .ignored }
            autoscroll.scroll(by: forward ? autoscroll.pageHeight : -autoscroll.pageHeight)
            return .handled
        }
        if state.pageTurnerNeedsPro {
            // a held key repeats, and would bring the message back as soon as it's gone
            if press.phase == .down { viewModel.onPageTurnerNeedsPro() }
            return .ignored
        }
        switch state.pageTurnerMode {
        case .off:
            return .ignored
        case .autoscroll:
            if forward { viewModel.onAutoscrollButtonClick() } else { autoscroll.scroll(by: -autoscroll.pageHeight / 4) }
        case .pageDown:
            autoscroll.scroll(by: forward ? autoscroll.pageHeight : -autoscroll.pageHeight)
        case .lineDown:
            autoscroll.scroll(by: forward ? state.fontSizeSp * 2.4 : -state.fontSizeSp * 2.4)
        }
        if press.phase == .down { ProReports.pageTurnerUsed() }
        return .handled
    }
}
