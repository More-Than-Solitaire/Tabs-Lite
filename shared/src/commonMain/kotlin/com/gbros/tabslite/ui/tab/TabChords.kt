package com.gbros.tabslite.ui.tab

import com.gbros.tabslite.LoadingState
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.ProFeature
import com.gbros.tabslite.data.Settings
import com.gbros.tabslite.data.SettingsRepository
import com.gbros.tabslite.data.TabRepository
import com.gbros.tabslite.data.cast.CastCommand
import com.gbros.tabslite.data.chord.Chord
import com.gbros.tabslite.data.chord.ChordCustomization
import com.gbros.tabslite.data.chord.ChordLookup
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.chord.ChordProfile
import com.gbros.tabslite.data.chord.ChordQuality
import com.gbros.tabslite.data.chord.ChordSimplifier
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.chord.Instrument
import com.gbros.tabslite.data.chord.PianoChord
import com.gbros.tabslite.data.chord.PianoChordVoicing
import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * How the tab's chords are shown, for the tab screen's ViewModel: the instrument and tuning, the pinned diagrams, the chord sheet
 * and how far chords are simplified. Transposing is the ViewModel's. Its functions are called on the main thread.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class TabChords(
    /** The ViewModel's scope, which downloading shapes and saving settings run in */
    private val scope: CoroutineScope,
    /** Where shapes are downloaded and voicings worked out */
    private val ioDispatcher: CoroutineDispatcher,
    /** Loads and stores chord shapes */
    private val tabs: TabRepository,
    /** The user's settings */
    private val settings: SettingsRepository,
    /** Whether the user has Pro */
    private val account: AccountRepository,
    /** The ID of the tab the chords are in, or null until it's known */
    private val currentTabId: () -> String?,
    /** Simplifies chords this way on the TV this phone casts to, if that shows the tab */
    private val simplifyOnTv: (SimplifyChordsUiState) -> Unit,
) {
    /** What's kept here rather than stored */
    private data class ScreenState(
        /** The chord the chord sheet is open for, or null if it's closed */
        val tappedChord: TappedChord? = null,
        /** The instrument the user picked while viewing this tab, if they did */
        val instrumentChosenHere: Instrument? = null,
        /** On a TV, shown instead of the TV's own setting, which stays as it is, until it's changed on the TV */
        val phoneSimplify: PhoneSimplify? = null,
    )

    /** A chord the user tapped */
    private data class TappedChord(
        /** As it was shown */
        val chord: String,
        /** The chord the tab has there if a simpler one was shown, otherwise null */
        val original: String?,
        /** Whether the chord sheet was switched to [original] */
        val showOriginal: Boolean = false,
    ) {
        /** The same chord written with flats or sharps */
        fun respelled(useFlats: Boolean): TappedChord =
            copy(chord = Chord.transposeChord(chord, 0, useFlats), original = original?.let { Chord.transposeChord(it, 0, useFlats) })
    }

    /** How a phone simplifies chords, on a TV it casts to */
    private data class PhoneSimplify(val level: Int, val customization: ChordCustomization) {
        /** The chords [level] keeps with [customization], or null for every chord as written */
        val profile: ChordProfile? get() = ChordProfile.effective(level, customization)
    }

    /** What's kept here rather than stored */
    private val screen = MutableStateFlow(ScreenState())

    /** How a phone simplifies chords on this TV, or null */
    private val phoneSimplify: Flow<PhoneSimplify?> = screen.map { it.phoneSimplify }.distinctUntilChanged()

    /** How far chords are simplified, or null for every chord as written */
    val simplifyProfile: Flow<ChordProfile?> = combine(settings.settings, account.isPlus, phoneSimplify) { settings, isPlus, phone ->
        if (phone != null) phone.profile else settings.chordProfile(isPlus)
    }.distinctUntilChanged()

    /** The instrument chords are shown for, with the tuning chosen for it (null for piano) */
    private data class InstrumentChoice(val instrument: Instrument, val tuning: ChordTuning?)

    /** The user's instrument, never the tab's: a tab's instrument only labels it */
    private val instrument: Flow<InstrumentChoice> = combine(
        settings.settings,
        account.isPlus,
        screen.map { it.instrumentChosenHere }.distinctUntilChanged(),
    ) { settings, isPlus, chosenHere ->
        val preferred = chosenHere ?: settings.instrument
        val instrument = if (preferred.isPlus && !isPlus) Instrument.Guitar else preferred
        InstrumentChoice(instrument, settings.chordTuning(instrument, isPlus))
    }.distinctUntilChanged()

    /** The tuning chords are shown in, or null for piano */
    private val tuning: Flow<ChordTuning?> = instrument.map { it.tuning }.distinctUntilChanged()

    /** The pinned chord diagrams: shapes for a stringed instrument, voicings for piano */
    private data class PinnedChords(val variations: List<ChordVariation> = emptyList(), val pianoVoicings: List<PianoChordVoicing> = emptyList())

    /** The pinned chord diagrams for [shownChords], downloading shapes that aren't stored */
    private fun pinnedChords(shownChords: Flow<List<String>>): Flow<PinnedChords> = combine(
        shownChords,
        tuning,
    ) { chords, tuning -> chords to tuning }.flatMapLatest { (chords, tuning) ->
        if (tuning == null) {
            flowOf(PinnedChords(pianoVoicings = chords.mapNotNull { PianoChord.voicings(it)?.firstOrNull() }))
        } else {
            downloadChords(chords, tuning)
            tabs.observeFirstChordVariations(chords, tuning).map { PinnedChords(variations = it) }
        }
    }.flowOn(ioDispatcher) // working out every chord's piano voicing is too slow for the main thread

    /** The chord sheet, or null if it's closed */
    private val chordDetails: Flow<ChordDetailsUiState?> = combine(
        screen.map { it.tappedChord }.distinctUntilChanged(),
        simplifyProfile,
        tuning,
    ) { tapped, simplify, tuning -> tapped?.shown(simplify) to tuning }.distinctUntilChanged().flatMapLatest { (shown, tuning) ->
        val chord = shown?.chord
        when {
            chord == null -> flowOf(null)
            tuning == null -> flowOf(ChordDetailsUiState(chord, pianoVoicings = PianoChord.voicings(chord).orEmpty(), loadingState = LoadingState.Success))
            else -> fretted(chord, tuning)
        }.map { it?.copy(simplified = shown?.simplified) }
    }.flowOn(ioDispatcher)

    /** The chord the chord sheet shows, and what it can switch between if the tab has another one there */
    private data class ShownChord(val chord: String, val simplified: SimplifiedChordUiState?)

    /** What the chord sheet shows for this chord with chords simplified to [profile], which can change while it's open */
    private fun TappedChord.shown(profile: ChordProfile?): ShownChord {
        if (original == null) return ShownChord(chord, null)
        val simpler = if (profile == null) original else ChordSimplifier.simplify(original, profile)
        if (simpler == original) return ShownChord(original, null)
        return ShownChord(if (showOriginal) original else simpler, SimplifiedChordUiState(simpler, original, showOriginal))
    }

    /** The chord sheet for [chord] in [tuning]: loading, then its shapes, or a simpler chord's if there are none for it */
    private fun fretted(chord: String, tuning: ChordTuning): Flow<ChordDetailsUiState> = flow {
        val loading = ChordDetailsUiState(chord)
        emit(loading)
        val loaded = loading.copy(loadingState = LoadingState.Success)
        when (val shapes = fetchChords(listOf(chord), tuning)[chord]) {
            is TabRepository.ChordShapes.Found ->
                emitAll(tabs.observeChordVariations(shapes.name, tuning).map { loaded.copy(variations = it) })
            is TabRepository.ChordShapes.Missing -> {
                val missing = loaded.copy(simplerChord = shapes.simplerName, missingReported = ErrorReports.isReporting)
                if (shapes.simplerName == null) emit(missing)
                else emitAll(tabs.observeChordVariations(shapes.simplerName, tuning).map { missing.copy(variations = it) })
            }
            TabRepository.ChordShapes.Failed, null -> {
                // the tab's other chord lookups may still get them, e.g. once it's online again
                val failed = loading.copy(loadingState = LoadingState.Error(Message.ChordLoadFailed, chord))
                emitAll(tabs.observeChordVariations(ChordLookup.lookupName(chord), tuning).map { if (it.isEmpty()) failed else loaded.copy(variations = it) })
            }
        }
    }

    /** How chords are shown: everything about them but the chords themselves */
    val chordSettings: Flow<TabChordsUiState> = combine(
        settings.settings,
        instrument,
        account.isPlus,
        phoneSimplify,
    ) { settings, choice, isPlus, phoneSimplify ->
        TabChordsUiState(
            instrument = choice.instrument,
            tuning = choice.tuning,
            isPlus = isPlus,
            proAvailable = account.proAvailable,
            useFlats = settings.useFlats,
            chordNotation = settings.chordNotation,
            pinnedInPortrait = settings.pinChords,
            pinnedInLandscape = settings.pinChordsInLandscape,
            pinnedColumns = settings.pinnedChordColumns,
            pinnedRows = settings.pinnedChordRows,
            simplify = simplifyUiState(settings, isPlus, phoneSimplify),
        )
    }

    /** What the screen shows about chords, with the chord sheet if it's open */
    data class State(val chords: TabChordsUiState, val details: ChordDetailsUiState?)

    /** How chords are shown, with the pinned diagrams of [shownChords], and the chord sheet */
    fun stateFor(shownChords: Flow<List<String>>): Flow<State> = combine(chordSettings, pinnedChords(shownChords), chordDetails) { chords, pinned, details ->
        State(chords.copy(pinnedVariations = pinned.variations, pinnedPianoChords = pinned.pianoVoicings), details)
    }

    /**
     * Custom changes saved before the slider followed them (or by an older version) are shown at the
     * level they amount to.
     */
    private fun simplifyUiState(settings: Settings, isPlus: Boolean, phone: PhoneSimplify?): SimplifyChordsUiState {
        val (level, customization) = if (phone != null) {
            phone.level to phone.customization
        } else if (settings.chordSimplifyCustom && isPlus) {
            settings.chordCustomization.normalize(settings.chordSimplifyLevel)
        } else {
            settings.chordSimplifyLevel to settings.chordCustomization
        }
        return SimplifyChordsUiState(
            level = level,
            customize = if (phone != null) phone.customization != ChordCustomization() else settings.chordSimplifyCustom,
            customization = customization,
            isPlus = isPlus,
            proAvailable = account.proAvailable,
            notation = settings.chordNotation,
            fromPhone = phone != null,
        )
    }

    /** Makes sure the shapes of [chords] in [tuning] are stored, in the background */
    private fun downloadChords(chords: List<String>, tuning: ChordTuning) {
        if (chords.isEmpty()) return
        scope.launch(ioDispatcher) { fetchChords(chords, tuning) }
    }

    /** Nothing in the result if it failed */
    private suspend fun fetchChords(chords: List<String>, tuning: ChordTuning): Map<String, TabRepository.ChordShapes> = try {
        tabs.downloadChords(chords, tuning, currentTabId())
    } catch (ex: CancellationException) {
        throw ex
    } catch (ex: Exception) {
        AppLog.w(TAG, "Couldn't download chords $chords for ${tuning.instrument} in ${tuning.notes}", ex)
        emptyMap()
    }

    /** Shows the shapes of [chord] in the chord sheet, which can switch to [original] if [chord] is simplified ([ChordSpan.original]) */
    fun onChordClick(chord: String, original: String?) {
        screen.update { it.copy(tappedChord = TappedChord(chord, original)) }
    }

    /** Closes the chord sheet */
    fun onChordDetailsDismiss() {
        screen.update { it.copy(tappedChord = null) }
    }

    /** Switches the chord sheet to the chord the tab has ([showOriginal]) or back to the simpler one shown in its place */
    fun onChordDetailsOriginalChange(showOriginal: Boolean) {
        screen.update { it.copy(tappedChord = it.tappedChord?.copy(showOriginal = showOriginal)) }
    }

    /** Shows chords for [instrument], here and (as the new setting) in other tabs */
    fun onInstrumentSelected(instrument: Instrument) {
        screen.update { it.copy(instrumentChosenHere = instrument) }
        scope.launch { settings.setInstrument(instrument) }
        if (instrument.isPlus) account.onProFeatureUsed(ProFeature.ChordInstrument)
    }

    /** Shows chords for [tuning]'s instrument in [tuning], here and (as the new setting) in other tabs */
    fun onTuningSelected(tuning: ChordTuning) {
        screen.update { it.copy(instrumentChosenHere = tuning.instrument) }
        if (tuning.isPlus) account.onProFeatureUsed(ProFeature.ChordTuning)
        scope.launch {
            settings.setInstrument(tuning.instrument)
            settings.setChordTuning(tuning)
        }
    }

    /** Writes chords with flats, or sharps, in this tab and in other tabs; [from] is recorded to see which place people use */
    fun onUseFlatsToggled(useFlats: Boolean, from: UseFlatsToggleLocation) {
        UsageMetrics.tabUseFlatsToggled(useFlats, from.metricName)
        // transposing by 0 writes the chord with the right accidental
        screen.update { it.copy(tappedChord = it.tappedChord?.respelled(useFlats)) }
        scope.launch { settings.setUseFlats(useFlats) }
    }

    /** Shows chord and note names in [notation], in this tab and in other tabs */
    fun onChordNotationChange(notation: ChordNotation) {
        scope.launch { settings.setChordNotation(notation) }
    }

    /** Pins or unpins the chords in [landscape] or portrait, in this tab and in other tabs */
    fun onChordsPinnedToggled(pinChords: Boolean, landscape: Boolean) {
        scope.launch {
            if (landscape) settings.setPinChordsInLandscape(pinChords) else settings.setPinChords(pinChords)
        }
    }

    /** Makes the pinned chords [columns] chords wide in landscape, in this tab and in other tabs */
    fun onPinnedChordColumnsChange(columns: Int) {
        scope.launch { settings.setPinnedChordColumns(columns) }
    }

    /** Makes the pinned chords [rows] rows tall in portrait, in this tab and in other tabs */
    fun onPinnedChordRowsChange(rows: Int) {
        scope.launch { settings.setPinnedChordRows(rows) }
    }

    /** Any custom changes are cleared, so the Customize section shows the level's chords. */
    fun onSimplifyLevelChange(level: Int) {
        scope.launch {
            settings.setChordSimplify(level, ChordCustomization())
            screen.update { it.copy(phoneSimplify = null) }
            simplifyOnTvAsSaved()
        }
    }

    /** Simplifies chords on the TV as the settings just saved here do */
    private suspend fun simplifyOnTvAsSaved() = simplifyOnTv(simplifyUiState(settings.current(), account.isPlus.value, phone = null))

    /** On a TV, makes how the phone simplifies chords the TV's own setting, which is about to be changed here */
    private suspend fun takeOverPhoneSimplify() {
        val phone = screen.value.phoneSimplify ?: return
        settings.setChordSimplify(phone.level, phone.customization)
        settings.setChordSimplifyCustom(phone.customization != ChordCustomization())
        screen.update { it.copy(phoneSimplify = null) }
    }

    /**
     * The chords stay as they are until the slider is moved; only a Customize switch whose changes amount to one of
     * the slider's levels is turned off. It doesn't check Pro, which may not have loaded yet, so customized chords are never reset.
     */
    fun onSimplifyOpened() {
        scope.launch {
            val current = settings.current()
            if (!current.chordSimplifyCustom) return@launch
            val (level, customization) = current.chordCustomization.normalize(current.chordSimplifyLevel)
            if (customization.changes(level)) return@launch
            settings.setChordSimplify(level, ChordCustomization())
            settings.setChordSimplifyCustom(false)
        }
    }

    /** Anyone can open the user's changes to see what they'd do; they only apply with Tabs Lite Pro. */
    fun onSimplifyCustomizeToggled(customize: Boolean) {
        scope.launch {
            takeOverPhoneSimplify()
            settings.setChordSimplifyCustom(customize)
            simplifyOnTvAsSaved()
        }
    }

    /** Keeps chords of [quality] or not, on top of what the slider level keeps (Tabs Lite Pro) */
    fun onSimplifyQualityToggled(quality: ChordQuality, keep: Boolean) = customize { it.withQuality(quality, keep) }

    /** Keeps slash chords' bass notes or not, whatever the slider level does (Tabs Lite Pro) */
    fun onSimplifyKeepBassToggled(keep: Boolean) = customize { it.copy(keepBass = keep) }

    /** Keeps a chord that's the same as the one before it, rather than removing it (Tabs Lite Pro) */
    fun onSimplifyKeepRepeatsToggled(keep: Boolean) = customize { it.copy(keepRepeats = keep) }

    /** Changes what the slider's level keeps, moving the slider to the level the changes amount to; Pro only */
    private fun customize(change: (ChordCustomization) -> ChordCustomization) {
        if (!account.isPlus.value) return
        account.onProFeatureUsed(ProFeature.Simplify)
        scope.launch {
            takeOverPhoneSimplify()
            val current = settings.current()
            val (level, customization) = change(current.chordCustomization).normalize(current.chordSimplifyLevel)
            settings.setChordSimplify(level, customization)
            simplifyOnTvAsSaved()
        }
    }

    /** On a TV, simplifies chords as the phone asks, until that's changed on the TV */
    fun simplifyAsPhone(command: CastCommand.Simplify) {
        val simplify = if (command.enabled) {
            PhoneSimplify(
                level = (command.level ?: SIMPLIFY_START_LEVEL).coerceIn(0, ChordProfile.ORIGINAL_LEVEL),
                customization = Settings.parseChordCustomization(command.customization),
            )
        } else {
            PhoneSimplify(ChordProfile.ORIGINAL_LEVEL, ChordCustomization())
        }
        screen.update { it.copy(phoneSimplify = simplify) }
    }
}
