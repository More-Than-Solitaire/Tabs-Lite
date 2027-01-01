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
            biggerText: { viewModel.stepTextSize(bigger: true) },
            smallerText: { viewModel.stepTextSize(bigger: false) },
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
    /// Whether Tab was pressed here, which page turners and foot pedals don't have
    @State private var usesKeyboard = false

    private var state: TabUiState { viewModel.state }

    func body(content: Content) -> some View {
        // it yields, as picking songs in the list beside the tab takes the keyboard
        content.background {
            KeyHolder(yields: true, onRepeat: { _ = onKey($0, isRepeat: true) }) { onKey($0, isRepeat: false) }
                .accessibilityHidden(true)
        }
    }

    /// Does what a key is for on a tab, or returns false if that's nothing. `isRepeat`: the key is being held down
    private func onKey(_ key: HeldKey, isRepeat: Bool) -> Bool {
        switch key {
        case .escape:
            // it only gets here while a chord is open if that's in the panel beside the tab
            if !isRepeat { if state.chordDetails != nil { viewModel.onChordDetailsDismiss() } else { router.escape() } }
            return true
        case .forward, .pageDown, .back, .pageUp:
            return takesPageTurner && pageTurner(key, isRepeat: isRepeat)
        case .tab:
            // only a keyboard has Tab, so its keys aren't a page turner's from then on
            usesKeyboard = true
            return false
        case .selectAll, .delete:
            return false
        }
    }

    /// Whether a page turner press does something, if only saying that it needs Pro
    private var takesPageTurner: Bool { state.pageTurnerMode != .off || state.pageTurnerNeedsPro }

    /// A Bluetooth page turner, foot pedal or keyboard press (`PageTurnerKeys.kt`), or false if it did nothing
    private func pageTurner(_ key: HeldKey, isRepeat: Bool) -> Bool {
        let forward = key == .forward || key == .pageDown
        if state.pageTurnerNeedsPro && usesKeyboard {
            // Page Up and Page Down scroll without Pro on a keyboard, as anywhere
            guard key == .pageUp || key == .pageDown else { return false }
            autoscroll.scroll(by: forward ? autoscroll.pageHeight : -autoscroll.pageHeight)
            return true
        }
        if state.pageTurnerNeedsPro {
            // a held key repeats, and would bring the message back as soon as it's gone
            if !isRepeat { viewModel.onPageTurnerNeedsPro() }
            return false
        }
        switch state.pageTurnerMode {
        case .off:
            return false
        case .autoscroll:
            if forward { viewModel.onAutoscrollButtonClick() } else { autoscroll.scroll(by: -autoscroll.pageHeight / 4) }
        case .pageDown:
            autoscroll.scroll(by: forward ? autoscroll.pageHeight : -autoscroll.pageHeight)
        case .lineDown:
            autoscroll.scroll(by: forward ? state.fontSizeSp * 2.4 : -state.fontSizeSp * 2.4)
        }
        if !isRepeat { ProReports.pageTurnerUsed() }
        return true
    }
}
