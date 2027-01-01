package com.gbros.tabslite.testing

import com.gbros.tabslite.data.cast.CastCommand
import com.gbros.tabslite.data.cast.CastConnection
import com.gbros.tabslite.data.cast.CastDevice
import com.gbros.tabslite.data.cast.CastDeviceKind
import com.gbros.tabslite.data.cast.CastFailure
import com.gbros.tabslite.data.cast.CastProtocol
import com.gbros.tabslite.data.cast.CastTransport
import com.gbros.tabslite.data.cast.CastTvMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The TVs of [SampleApp]: two on the network and a browser showing [CODE], which connect at once and do what the phone says */
internal class SampleTv(
    /** Where somebody picks a tab on the TV */
    private val scope: CoroutineScope,
    /** The name of the song of the tab with this ID, or null if there's no such tab */
    private val songName: (String) -> String?,
) : CastTransport {
    override val connection = MutableStateFlow<CastConnection>(CastConnection.Disconnected)

    override val devices: StateFlow<List<CastDevice>> = MutableStateFlow(
        listOf(CastDevice("living-room", LIVING_ROOM, CastDeviceKind.GOOGLE_CAST), CastDevice("bedroom", "Bedroom", CastDeviceKind.GOOGLE_CAST)),
    )

    override val connectsWithCode: Boolean = true

    /** What the TV shows, or null while it hasn't shown anything */
    private val shown = MutableStateFlow<CastTvMessage.State?>(null)

    // from a state, as what the TV says before the phone listens would be lost
    override val incoming: Flow<String> = shown.filterNotNull().map { CastProtocol.encode(it) }

    /** The tab somebody at the TV picks whenever the phone opens another there, or null if nobody does */
    private var pickedTabId: String? = null

    /** Connects to the TV in the living room, where somebody picked the tab [tabId] and does again if the phone opens another, unless it's null */
    fun start(tabId: String?) {
        pickedTabId = tabId
        connect(LIVING_ROOM, CastDeviceKind.GOOGLE_CAST)
        if (tabId != null) show(CastCommand.OpenTab(tabId))
    }

    override suspend fun connect(deviceId: String) = connect(devices.value.first { it.id == deviceId }.name, CastDeviceKind.GOOGLE_CAST)

    override suspend fun connectWithCode(code: String) {
        if (code == CODE) {
            connect("TV", CastDeviceKind.TV_BROWSER)
        } else {
            connection.value = CastConnection.Failed("No TV shows this code", CastFailure.CODE_NOT_FOUND, CastDeviceKind.TV_BROWSER)
        }
    }

    /** Connects to the TV called [name], which shows nothing yet */
    private fun connect(name: String, kind: CastDeviceKind) {
        shown.value = null
        connection.value = CastConnection.Connected(name, kind)
    }

    override fun disconnect(stopTvApp: Boolean) {
        connection.value = CastConnection.Disconnected
        shown.value = null
    }

    override suspend fun send(message: String) {
        when (val command = CastProtocol.decodeCommand(message)) {
            is CastCommand.OpenTab -> {
                show(command)
                val picked = pickedTabId?.takeIf { it != command.tabId } ?: return
                scope.launch {
                    // long enough for the phone to see that its own tab was opened
                    delay(500)
                    if (shown.value?.tabId == command.tabId) show(CastCommand.OpenTab(picked))
                }
            }
            is CastCommand.Transpose -> shown.update { it?.copy(transpose = command.steps) }
            is CastCommand.Simplify -> shown.update { it?.copy(simplify = command.enabled, simplifyLevel = command.level.takeIf { command.enabled }) }
            is CastCommand.UseFlats -> shown.update { it?.copy(useFlats = command.enabled) }
            is CastCommand.Autoscroll -> shown.update { it?.copy(autoscroll = command.running ?: it.autoscroll, autoscrollSpeed = command.speed ?: it.autoscrollSpeed) }
            is CastCommand.ScrollBy -> shown.update { it?.copy(progress = (it.progress + command.pages * PAGE).coerceIn(0f, 1f), position = null) }
            is CastCommand.SeekTo -> shown.update { it?.copy(progress = command.percent, position = command.position) }
            is CastCommand.Zoom -> shown.update { it?.copy(fontSizeSp = command.fontSizeSp) }
            else -> Unit
        }
    }

    /** Shows the tab [open] asks for, scrolled down a little so the remote's progress bar has something to show */
    private fun show(open: CastCommand.OpenTab) {
        shown.value = CastTvMessage.State(
            tabId = open.tabId, title = songName(open.tabId), transpose = open.transpose, simplify = open.simplify, progress = 0.35f, fontSizeSp = 32f,
            autoscrollSpeed = 0.5f, useFlats = open.useFlats, simplifyLevel = open.simplifyLevel.takeIf { open.simplify },
        )
    }

    private companion object {
        /** The name of the TV [start] connects to */
        const val LIVING_ROOM = "Living Room TV"

        /** The code the browser shows */
        const val CODE = "ABC234"

        /** How much of a tab fits on the TV */
        const val PAGE = 0.25f
    }
}
