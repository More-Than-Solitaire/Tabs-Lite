package com.gbros.tabslite.ui.cast

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gbros.tabslite.data.cast.CastCode
import com.gbros.tabslite.data.cast.CastDevice
import com.gbros.tabslite.data.cast.CastFailure
import com.gbros.tabslite.data.cast.CastRepository
import com.gbros.tabslite.data.cast.CastUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Why the code typed didn't connect, for the picker to say */
enum class CastCodeError {
    /** It isn't 6 of the characters TV pages show, or no TV shows it */
    NOT_FOUND,

    /** The TV didn't answer */
    TIMED_OUT,

    /** Something else went wrong */
    FAILED,
}

/** The cast picker: the TVs to cast to, and the code of a TV browser */
data class CastPickerUiState(
    /** The TVs found, in the order the transports list them */
    val devices: List<CastDevice> = emptyList(),
    /** Whether this phone is casting, and to what */
    val cast: CastUiState = CastUiState.Idle,
    /** Whether a TV browser can be connected to with its code */
    val connectsWithCode: Boolean = false,
    /** The code as typed */
    val code: String = "",
    /** Whether [code] could be a code, so connecting with it can be tried */
    val codeComplete: Boolean = false,
    /** Why the last code didn't connect, or null */
    val codeError: CastCodeError? = null,
)

/** Picks a TV to cast to, connects with a TV browser's code, or stops casting */
class CastPickerViewModel(private val cast: CastRepository) : ViewModel() {
    /** Backs the code fields of [state] */
    private val typed = MutableStateFlow(Typed())

    /** What the picker shows */
    val state: StateFlow<CastPickerUiState> = combine(cast.devices, cast.uiState, typed) { devices, ui, typed ->
        val failure = (ui as? CastUiState.Error)?.takeIf { typed.tried }
        CastPickerUiState(
            devices = devices,
            cast = ui,
            connectsWithCode = cast.connectsWithCode,
            code = typed.code,
            codeComplete = CastCode.normalize(typed.code) != null,
            codeError = failure?.let {
                when (it.reason) {
                    CastFailure.CODE_NOT_FOUND -> CastCodeError.NOT_FOUND
                    CastFailure.TIMED_OUT -> CastCodeError.TIMED_OUT
                    CastFailure.OTHER -> CastCodeError.FAILED
                }
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CastPickerUiState(connectsWithCode = cast.connectsWithCode))

    /** The picker opened: search for TVs, and start with an empty code */
    fun opened() {
        typed.value = Typed()
        cast.discover(true)
    }

    /** The picker closed: stop searching, which costs battery */
    fun closed() = cast.discover(false)

    /** The user typed [code]; a failure shown for the last one goes away */
    fun onCodeChanged(code: String) = typed.update { Typed(code.take(MAX_TYPED)) }

    /** Connects to the TV page showing the code typed */
    fun connectWithCode() {
        val code = typed.value.code
        typed.update { it.copy(tried = true) }
        viewModelScope.launch { cast.connectWithCode(code) }
    }

    /** Connects to [device], ending any other session */
    fun connect(device: CastDevice) {
        typed.update { it.copy(tried = false) }
        viewModelScope.launch { cast.connect(device.id) }
    }

    /** Tells the TV to stop, then ends the session */
    fun stop() {
        viewModelScope.launch { cast.stop() }
    }

    /** The code field: what's typed, and whether connecting with it was tried, so its failure is shown */
    private data class Typed(val code: String = "", val tried: Boolean = false)

    private companion object {
        /** A code with a few spaces or dashes typed in it, at most */
        const val MAX_TYPED = CastCode.LENGTH * 2
    }
}
