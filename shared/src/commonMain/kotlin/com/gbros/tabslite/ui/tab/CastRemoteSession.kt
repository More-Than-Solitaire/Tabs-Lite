package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.data.AutoscrollMode
import com.gbros.tabslite.data.cast.CastCommand
import com.gbros.tabslite.data.cast.CastDeviceKind
import com.gbros.tabslite.data.cast.CastRepository
import com.gbros.tabslite.data.cast.CastTvMessage
import com.gbros.tabslite.data.cast.CastUiState
import com.gbros.tabslite.data.chord.ChordProfile
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.ui.common.UserMessage
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json

/** Whether this phone is connected to a TV or connecting to one, rather than waiting for a dropped link to come back */
private val CastUiState.isCasting: Boolean get() = this is CastUiState.Connecting || this is CastUiState.Connected

/** How many times the TV is asked to open a tab while it starts */
private const val OPEN_ON_TV_ATTEMPTS = 10
/** How long to wait after each ask for the TV to show the tab, in milliseconds */
private const val OPEN_ON_TV_WAIT_MS = 3_000L

/** How long a TV that's already running gets to say what it shows before it's asked to open a tab, in milliseconds */
private const val TV_STATE_WAIT_MS = 1_000L

/** How far the remote's page buttons scroll the TV, in screens: half a page, so the next lines are easy to follow */
private const val CAST_PAGE_FRACTION = 0.45f
/** How much bigger or smaller each zoom from the remote makes the TV's text */
private const val CAST_ZOOM_STEP = 1.1f

/**
 * The phone as a remote for the TV it casts to, for the tab screen's ViewModel: shows the tab on the TV and sends it what the
 * user does. Its functions are called on the main thread. A TV's own tab screen is told what to do by [TabViewModel.onRemoteCommand].
 */
internal class CastRemoteSession(
    /** The ViewModel's scope, so closing the screen stops everything here but not the cast */
    private val scope: CoroutineScope,
    /** The link to the TV, or null if this build can't cast, when nothing is ever sent */
    private val cast: CastRepository?,
    /** Whether the user is looking at this screen, rather than at another one on top of it or another app */
    private val screenShown: StateFlow<Boolean>,
    /** This screen's tab, or null until it's loaded */
    private val currentTab: () -> Tab?,
    /** The ID of [currentTab] as it changes */
    private val currentTabId: Flow<String?>,
    /** The playlist entry the tab is shown as, or null */
    private val currentEntryId: () -> Int?,
    /** How this phone shows chords */
    private val chordSettings: Flow<TabChordsUiState>,
    /** How this phone simplifies chords, as the screen shows it */
    private val shownSimplify: () -> SimplifyChordsUiState,
    /** Half steps the tab is transposed by on this phone */
    private val currentTranspose: () -> Int,
    /** Transposes the tab on this phone by a number of half steps and saves it */
    private val transposeHere: (Int) -> Unit,
    /** The autoscroll mode in effect on this phone */
    private val autoscrollMode: StateFlow<AutoscrollMode>,
    /** Whether this phone's own autoscroll is paused */
    private val isPausedHere: () -> Boolean,
    /** Starts or pauses this phone's own autoscroll */
    private val runAutoscrollHere: (Boolean) -> Unit,
    /** Saves the autoscroll mode the user picked; returns false if they have to sign in for it first */
    private val changeAutoscrollMode: (AutoscrollMode) -> Boolean,
    /** Records that the user plays the tab */
    private val onPlaying: () -> Unit,
    /** Shows a message to the user */
    private val showMessage: (UserMessage) -> Unit,
) {
    /** Why the TV doesn't show this tab, once waiting for it has been given up */
    private val problem = MutableStateFlow<Message?>(null)

    /** The TV this phone controls while connecting or connected, or null */
    val remote: Flow<TabRemoteUiState?> = if (cast == null) {
        flowOf(null)
    } else {
        combine(cast.uiState, cast.tvState, problem) { ui, tv, problem ->
            when (ui) {
                // the remote opens at once, rather than after the seconds the TV app takes to open
                is CastUiState.Connecting -> TabRemoteUiState(ui.tvName, connecting = true, waitingForApp = ui.waitingForApp)
                is CastUiState.Connected -> TabRemoteUiState(ui.tvName, tv, problem = problem)
                is CastUiState.Reconnecting -> TabRemoteUiState(ui.tvName, tv, reconnecting = true)
                else -> null
            }
        }
    }

    /** How many times the user asked to try again to show the tab on the TV */
    private val retries = MutableStateFlow(0)

    /** Kept until the TV says it has it, so quick taps add up */
    private var askedTranspose: Pair<String?, Int>? = null

    /** The speed the volume keys last asked the TV for, kept until the TV says it has it, so quick presses add up */
    private var askedSpeed: Float? = null

    /** Shows this screen's tab on the TV whenever one is connected and the user is looking at it, and follows what the TV says */
    fun start() {
        val cast = cast ?: return
        scope.launch {
            // while connected, show this tab on the TV. Only the screen the user is looking at does:
            // the ones behind it stay open too, and would each ask for their own tab.
            var retriesDone = 0
            val connected = cast.uiState.map { it is CastUiState.Connected }.distinctUntilChanged()
            combine(connected, screenShown, retries) { isConnected, isShown, retries -> retries.takeIf { isConnected && isShown } }
                .collectLatest { retries ->
                    if (retries == null) return@collectLatest
                    val retry = retries > retriesDone
                    retriesDone = retries
                    currentTabId.filterNotNull().distinctUntilChanged().collectLatest { showOnTv(cast, it, retry) }
                }
        }
        scope.launch {
            cast.tvMessages.collect {
                when (it) {
                    is CastTvMessage.NeedsContent -> sendContentToTv(cast, it.tabId)
                    CastTvMessage.NotInstalled -> problem.value = Message.CastAppMissing
                    else -> Unit
                }
            }
        }
        scope.launch {
            // the TV autoscrolls, and the phone follows it, so its own autoscroll (or listening for chords) stops;
            // but Smart Scroll carries on when a dropped link comes back, as the TV was following it
            var before: CastUiState = CastUiState.Idle
            cast.uiState.collect { now ->
                val starts = now.isCasting && !before.isCasting
                val linkReturned = now is CastUiState.Connected && before is CastUiState.Reconnecting
                before = now
                if (starts && !(linkReturned && autoscrollMode.value == AutoscrollMode.FollowChords)) runAutoscrollHere(false)
            }
        }
        scope.launch {
            // Smart Scroll on the phone and the TV's own autoscroll would pull the tab two ways, so the TV's started last wins
            cast.tvState.map { it?.autoscroll == true }.distinctUntilChanged().collect { tvRuns ->
                if (tvRuns && tvShowingThisTab() != null) runAutoscrollHere(false)
            }
        }
        scope.launch { screenShown.collect { cast.tabScreenShown(this@CastRemoteSession, it) } }
        scope.launch {
            cast.tvState.collect { tv -> if (tv == null || askedTranspose?.second?.let { sameKey(it, tv.transpose) } == true) askedTranspose = null }
        }
        scope.launch {
            cast.tvState.collect { tv -> if (tv == null || tv.autoscrollSpeed?.let { said -> askedSpeed?.let { abs(it - said) < 0.01f } } == true) askedSpeed = null }
        }
        scope.launch {
            // only a connection that fails now: the last error stays the state until the next try
            cast.uiState.drop(1).collect { ui ->
                // a code that didn't connect is explained in the picker, where it was typed
                val shownInPicker = ui is CastUiState.Error && ui.kind == CastDeviceKind.TV_BROWSER
                if (ui is CastUiState.Error && !shownInPicker && screenShown.value) showMessage(UserMessage(Message.CastFailed, isError = true))
            }
        }
    }

    /** The screen is closed; the cast goes on */
    fun close() {
        cast?.tabScreenShown(this, false)
    }

    /**
     * Not if the TV shows [tabId] already (this phone reconnected, or the app came back to the front),
     * or, unless [retry], somebody has since picked another tab on the TV.
     */
    private suspend fun showOnTv(cast: CastRepository, tabId: String, retry: Boolean) {
        problem.value = null
        val shownOnTv = withTimeoutOrNull(TV_STATE_WAIT_MS) { cast.tvState.filterNotNull().first() }?.tabId
        when {
            shownOnTv == tabId -> cast.follow(tabId, currentEntryId())
            shownOnTv != null && cast.requestedTabId == tabId && !retry -> Unit
            else -> openOnTv(cast, tabId)
        }
    }

    /** Only the tab on screen: the TV can't ask for any other. */
    private suspend fun sendContentToTv(cast: CastRepository, tabId: String) {
        val tab = currentTab()?.takeIf { it.tabId == tabId && it.content.isNotEmpty() }
        if (tab == null || !screenShown.value) return
        val sent = cast.sendContent(
            CastCommand.ContentFallback(
                tabId = tab.tabId,
                markup = tab.content,
                songName = tab.songName,
                artistName = tab.artistName,
                tabType = tab.type,
                tabInstrument = tab.instrument,
                tuning = tab.tuning,
                capo = tab.capo,
            )
        )
        if (!sent) problem.value = Message.CastTabTooLong
    }

    /**
     * The TV app may still be starting (Cast launches it), so the request is repeated until the TV
     * says it shows the tab, or that it can't.
     */
    private suspend fun openOnTv(cast: CastRepository, tabId: String) {
        // not from the screen's state, which a screen that has just opened hasn't worked out yet
        val shown = chordSettings.first()
        // what was changed on the remote carries over to the next tab
        val onTv = cast.tvState.value?.takeIf { cast.requestedTabId != null && it.tabId != null }
        val open = CastCommand.OpenTab(
            tabId = tabId,
            transpose = currentTranspose(),
            instrument = shown.instrument.firestoreId,
            tuning = shown.tuning?.notes,
            simplify = onTv?.simplify ?: shown.simplify.active,
            useFlats = onTv?.useFlats ?: shown.useFlats,
            simplifyLevel = levelFor(shown.simplify),
            simplifyCustomization = customizationFor(shown.simplify),
        )
        repeat(OPEN_ON_TV_ATTEMPTS) {
            if (problem.value != null) return@repeat
            cast.open(open, currentEntryId())
            val shownOrProblem = combine(cast.tvState, problem) { tv, problem -> tv?.tabId == tabId || problem != null }
            withTimeoutOrNull(OPEN_ON_TV_WAIT_MS) { shownOrProblem.first { it } }
            if (cast.tvState.value?.tabId == tabId) {
                UsageMetrics.castTabOpened(UsageMetrics.Outcome.SUCCESS)
                return
            }
        }
        AppLog.w(TAG, "The TV didn't show tab $tabId")
        val given = problem.updateAndGet { it ?: Message.CastTabNotShown }
        UsageMetrics.castTabOpened(if (given == Message.CastTabNotShown) UsageMetrics.Outcome.ERROR else UsageMetrics.Outcome.UNAVAILABLE)
    }

    /** What feedback sent from the remote says about casting; nothing while not casting */
    fun feedbackTags(): Array<Pair<String, Any?>> {
        val cast = cast ?: return emptyArray()
        val castState = when (cast.uiState.value) {
            is CastUiState.Connected -> "connected"
            is CastUiState.Reconnecting -> "reconnecting"
            else -> return emptyArray()
        }
        return arrayOf(
            CastRepository.SESSION_TAG to cast.sessionId,
            "cast_state" to castState,
            "cast_tv_tab_id" to cast.tvState.value?.tabId,
            "cast_problem" to problem.value?.name,
        )
    }

    /** What the TV says it shows, if it's connected and shows this screen's tab */
    fun tvShowingThisTab(): CastTvMessage.State? {
        val cast = cast ?: return null
        if (cast.uiState.value !is CastUiState.Connected) return null
        return cast.tvState.value?.takeIf { it.shows(currentTab()?.tabId) }
    }

    /** Sends [command] to the TV, if this build can cast */
    fun send(command: CastCommand) {
        scope.launch { cast?.send(command) }
    }

    /** The user asked to try again to show the tab on the TV */
    fun onRetry() = retries.update { it + 1 }

    /** Ends the cast session from the phone */
    fun onStop() {
        scope.launch { cast?.stop() }
    }

    /** If the TV shows this tab, it's transposed and saved here too, as the TV doesn't save it. */
    fun onTranspose(halfSteps: Int) {
        val tv = cast?.tvState?.value ?: return
        val here = currentTranspose().takeIf { tv.shows(currentTab()?.tabId) }
        val shown = askedTranspose?.takeIf { it.first == tv.tabId }?.second ?: tvTranspose(tv.transpose, here)
        transposeTo((shown + halfSteps) % 12)
    }

    /** Transposes the tab on the TV to [steps] from how it's written, and here too if it's this one */
    fun transposeTo(steps: Int) {
        val tv = cast?.tvState?.value ?: return
        askedTranspose = tv.tabId to steps
        // not tvShowingThisTab, which would lose a tap made just as the link drops
        if (tv.shows(currentTab()?.tabId)) transposeHere(steps - currentTranspose())
        send(CastCommand.Transpose(steps))
    }

    /** Turns simplifying chords on the TV on or off, as far as this phone simplifies them */
    fun onSimplify(enabled: Boolean) = send(simplifyCommand(enabled, shownSimplify()))

    /** Simplifies chords on the TV as [simplify] says, or not if it's off */
    fun simplifyAs(simplify: SimplifyChordsUiState) = send(simplifyCommand(simplify.active, simplify))

    /** The command to simplify chords on the TV as [simplify] says, or not to */
    private fun simplifyCommand(enabled: Boolean, simplify: SimplifyChordsUiState): CastCommand =
        if (enabled) CastCommand.Simplify(true, levelFor(simplify), customizationFor(simplify)) else CastCommand.Simplify(false)

    /** How far this phone simplifies chords, or would once it's turned on */
    private fun levelFor(simplify: SimplifyChordsUiState): Int = if (simplify.active) simplify.level else SIMPLIFY_START_LEVEL

    /** This phone's changes to that level, as JSON, or null without any that apply */
    private fun customizationFor(simplify: SimplifyChordsUiState): String? =
        simplify.takeIf { it.isCustom }?.let { Json.encodeToString(it.customization) }

    /** Simplifies the TV's chords to [level] as it is, without the phone's changes; [ChordProfile.ORIGINAL_LEVEL] shows them as written */
    fun onSimplifyLevel(level: Int) {
        send(if (level >= ChordProfile.ORIGINAL_LEVEL) CastCommand.Simplify(false) else CastCommand.Simplify(true, level.coerceAtLeast(0)))
    }

    /**
     * Starts or pauses autoscroll on the TV, or with Smart Scroll ([AutoscrollMode.FollowChords]) on this phone, which
     * listens and the TV follows, since a TV has no microphone to listen with
     */
    fun onAutoscroll(running: Boolean) {
        if (running) onPlaying()
        if (autoscrollMode.value != AutoscrollMode.FollowChords || tvShowingThisTab() == null) {
            send(CastCommand.Autoscroll(running = running))
            return
        }
        // the TV's own autoscroll would pull it away from the lines the phone follows
        if (cast?.tvState?.value?.autoscroll == true) send(CastCommand.Autoscroll(running = false))
        runAutoscrollHere(running)
    }

    /** As [TabUiState.castAutoscrollRunning], for [tv] showing this tab */
    fun isAutoscrollRunning(tv: CastTvMessage.State): Boolean =
        tv.autoscroll || (autoscrollMode.value == AutoscrollMode.FollowChords && !isPausedHere())

    /** Picks timed autoscroll on the TV or Smart Scroll on this phone from the remote, carrying on in the new one if it was running */
    fun onAutoscrollModeChange(mode: AutoscrollMode) {
        // before the change, which pauses autoscroll here if it asks to sign in
        val tv = tvShowingThisTab()
        val wasFollowing = autoscrollMode.value == AutoscrollMode.FollowChords
        val running = tv != null && isAutoscrollRunning(tv)
        if (!changeAutoscrollMode(mode)) return
        if (tv == null || !running || (mode == AutoscrollMode.FollowChords) == wasFollowing) return
        if (mode == AutoscrollMode.FollowChords) {
            send(CastCommand.Autoscroll(running = false))
            runAutoscrollHere(true)
        } else {
            runAutoscrollHere(false)
            send(CastCommand.Autoscroll(running = true))
        }
    }

    /** [speed] is from 0 (slowest) to 1 (fastest) */
    fun onAutoscrollSpeed(speed: Float) = send(CastCommand.Autoscroll(speed = speed))

    /** Changes the TV's autoscroll speed a step; does nothing if it doesn't show this tab or say its speed */
    fun stepAutoscrollSpeed(faster: Boolean) {
        val tv = tvShowingThisTab() ?: return
        val speed = autoscrollSpeedStep(askedSpeed ?: tv.autoscrollSpeed ?: return, faster)
        askedSpeed = speed
        onAutoscrollSpeed(speed)
    }

    /** Scrolls the tab on the TV a page down, or up */
    fun onScrollPage(forward: Boolean) = send(CastCommand.ScrollBy(pages = if (forward) CAST_PAGE_FRACTION else -CAST_PAGE_FRACTION))

    /**
     * The user scrolled the phone's tab to the content [position] ([contentPosition]), [percent] (0..1) of the way
     * through, so the TV goes there too; sent at most every so often while they scroll
     */
    fun onScrolledTo(position: Float, percent: Float) {
        cast?.seekTo(percent, position)
    }

    /** Makes the tab's text on the TV bigger or smaller */
    fun onZoom(bigger: Boolean) {
        val current = cast?.tvState?.value?.fontSizeSp?.takeIf { it > 0f } ?: return
        send(CastCommand.Zoom(current * if (bigger) CAST_ZOOM_STEP else 1 / CAST_ZOOM_STEP))
    }
}
