package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.data.cast.CastCommand
import com.gbros.tabslite.data.cast.CastReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Scrolls the tab a TV shows, as the phone asks; called on the scope's dispatcher */
interface TvTabScroller {
    /** Scrolls by [pages] screens and [lines] lines, up if negative */
    fun scrollBy(pages: Float, lines: Int)

    /** Scrolls to the content [position] ([contentPosition]), or if it's null to [percent] (0 to 1) of the way */
    fun seekTo(percent: Float, position: Float?)
}

/**
 * Lets the phone control [viewModel]'s tab on this TV ([tabId], whether or not it loads) and tells it what the screen
 * shows, until [close]. The Android TV app makes one in `rememberTvRemote`, the Apple TV app in `TVTabModel`.
 */
class TvTabRemote(
    /** The TV's end of casting */
    private val receiver: CastReceiver,
    /** The tab the screen was opened for, or null for a playlist entry, whose tab a phone didn't ask for */
    private val tabId: String?,
    /** The tab screen's ViewModel */
    private val viewModel: TabViewModel,
    /** The screen's scrolling */
    private val scroller: TvTabScroller,
    scope: CoroutineScope,
) {
    /** Runs on the main thread */
    constructor(receiver: CastReceiver, tabId: String?, viewModel: TabViewModel, scroller: TvTabScroller) :
        this(receiver, tabId, viewModel, scroller, MainScope())

    /** How far through the tab the screen is scrolled, 0 to 1, and its content position */
    private val scroll = MutableStateFlow(0f to null as Float?)

    /** What this screen tells the phone */
    private val screen = receiver.screenOpened()

    /** Everything this does, until [close] */
    private val job = scope.launch {
        launch {
            receiver.commands.collect { command ->
                when (command) {
                    is CastCommand.ScrollBy -> scroller.scrollBy(command.pages, command.lines)
                    is CastCommand.SeekTo -> scroller.seekTo(command.percent, command.position)
                    else -> viewModel.onRemoteCommand(command)
                }
            }
        }
        launch {
            // the screen may open after the command to open the tab arrived
            val loaded = viewModel.state.map { it.tab?.tabId }.distinctUntilChanged()
            combine(receiver.pendingOpen, loaded) { open, loadedId -> open?.takeIf { it.tabId == loadedId } }.filterNotNull().collect {
                viewModel.onRemoteOpen(it)
                receiver.openApplied(it)
            }
        }
        launch {
            // a tab this TV can't load may come from the phone, each time it asks for it
            viewModel.state.map { it.tab == null && it.loadingState.phoneMayHaveTab() }.distinctUntilChanged().collectLatest { missing ->
                if (!missing || tabId == null) return@collectLatest
                if (receiver.pendingOpen.value?.tabId == tabId) receiver.requestContent(tabId)
                receiver.commands.collect { if (it is CastCommand.OpenTab && it.tabId == tabId) receiver.requestContent(tabId) }
            }
        }
        launch {
            combine(viewModel.state, scroll) { state, (progress, position) -> state.takeIf { it.tab != null }?.toCastState(progress, position) }
                .filterNotNull()
                .collect { screen.publish(it) }
        }
    }

    /** The screen is scrolled [progress] (0 to 1) of the way, to the content [position] ([contentPosition]) */
    fun onScrolled(progress: Float, position: Float) {
        scroll.value = progress to position
    }

    /** The screen is scrolled [progress] (0 to 1) of the way, with nothing at its top to say the content position of */
    fun onScrolled(progress: Float) {
        scroll.value = progress to null
    }

    /** The screen closed: the TV shows no tab, unless another screen has opened since */
    fun close() {
        job.cancel()
        screen.close()
    }
}

/** What a TV app outside its tab screen does when a phone casts to it; called on the main thread */
interface TvCastListener {
    /** Show the tab [tabId], unless it's shown already */
    fun onOpenTab(tabId: String)

    /** The phone stopped casting: go back to the home screen */
    fun onStop()
}

/** Tells [listener] what the phone asks [receiver] for, for as long as the app runs */
fun listenForCasts(receiver: CastReceiver, listener: TvCastListener) {
    MainScope().launch(Dispatchers.Main.immediate) {
        // a phone may have asked for its tab before this collects
        receiver.commands.onSubscription { receiver.pendingOpen.value?.let { emit(it) } }.collect { command ->
            when (command) {
                is CastCommand.OpenTab -> listener.onOpenTab(command.tabId)
                CastCommand.Stop -> listener.onStop()
                else -> Unit
            }
        }
    }
}
