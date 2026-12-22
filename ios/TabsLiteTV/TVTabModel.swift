// Apart from the screen, as most of the Kotlin types have a Swift mirror of the same name, which the screen uses
import Shared
import SharedStubs

/// What a tab screen keeps while it's open: its ViewModel, its scrolling, and the phone's hold on both
@MainActor
final class TVTabModel {
    let viewModel: any TabViewModeling
    let scroller = TVTabScroller()
    private let makeRemote: ((TVTabScroller) -> Shared.TvTabRemote)?
    private var remote: Shared.TvTabRemote?

    /// `makeRemote` lets a phone control the tab; nil on the fakes
    init(viewModel: any TabViewModeling, makeRemote: ((TVTabScroller) -> Shared.TvTabRemote)? = nil) {
        self.viewModel = viewModel
        self.makeRemote = makeRemote
    }

    func opened() {
        viewModel.onScreenShown()
        guard remote == nil, let remote = makeRemote?(scroller) else { return }
        self.remote = remote
        scroller.onScrolled = { progress, position in remote.onScrolled(progress: progress, position: position) }
    }

    func closed() {
        viewModel.onScreenHidden()
        scroller.driver.stop()
        scroller.onScrolled = nil
        remote?.close()
        remote = nil
    }
}
