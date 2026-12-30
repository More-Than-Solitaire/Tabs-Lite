// Swift mirrors of the Kotlin tuner, account and tab-creation types, and the message keys that replace
// string resource IDs in UI state.
import Foundation

// MARK: - Tuner

/// `com.gbros.tabslite.data.tuner.TunerInstrument`
public enum TunerInstrument: String, CaseIterable, Hashable, Sendable {
    case guitar, guitar12, guitar7, baritoneGuitar, bass, bass5, ukulele, banjo, tenorBanjo, mandolin, violin, viola, cello

    public var nameKey: String {
        switch self {
        case .guitar: "tuner_instrument_guitar"
        case .guitar12: "tuner_instrument_guitar_12"
        case .guitar7: "tuner_instrument_guitar_7"
        case .baritoneGuitar: "tuner_instrument_baritone_guitar"
        case .bass: "tuner_instrument_bass"
        case .bass5: "tuner_instrument_bass_5"
        case .ukulele: "tuner_instrument_ukulele"
        case .banjo: "tuner_instrument_banjo"
        case .tenorBanjo: "tuner_instrument_tenor_banjo"
        case .mandolin: "tuner_instrument_mandolin"
        case .violin: "tuner_instrument_violin"
        case .viola: "tuner_instrument_viola"
        case .cello: "tuner_instrument_cello"
        }
    }

    public var isPlus: Bool { [.guitar7, .baritoneGuitar, .mandolin, .violin, .viola, .cello].contains(self) }

    /// The tuner's instrument groups, as the tuning picker lists them (`tuner_group_*`)
    public static let groups: [(key: String, instruments: [TunerInstrument])] = [
        ("tuner_group_guitars", [.guitar, .baritoneGuitar, .guitar12, .guitar7]),
        ("tuner_group_basses", [.bass, .bass5]),
        ("tuner_group_folk", [.ukulele, .banjo, .tenorBanjo, .mandolin]),
        ("tuner_group_orchestral", [.violin, .viola, .cello]),
    ]
}

/// `com.gbros.tabslite.data.tuner.Tuning`: strings are MIDI note numbers, lowest string first
public struct Tuning: Identifiable, Hashable, Sendable {
    public var id: String
    public var instrument: TunerInstrument
    public var strings: [Int]
    public var isPlus: Bool
    /// The Android string resource name of the tuning's name (Kotlin's `nameRes`), or nil for custom tunings
    public var nameKey: String?
    public var customName: String?
    public var isCustom: Bool { customName != nil }
    /// `Tuning.isAvailable`: whether it can be used, with or without Pro (custom tunings always need Pro)
    public func isAvailable(isPlus: Bool) -> Bool { isPlus || (!self.isPlus && !instrument.isPlus) }

    public init(id: String, instrument: TunerInstrument, strings: [Int], isPlus: Bool = false, nameKey: String? = nil, customName: String? = nil) {
        self.id = id
        self.instrument = instrument
        self.strings = strings
        self.isPlus = isPlus
        self.nameKey = nameKey
        self.customName = customName
    }
}

/// `com.gbros.tabslite.data.tuner.Note`: naming MIDI notes
public enum Note {
    public static let defaultA4Hz = 440.0
    static let sharps = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"]
    static let flats = ["C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B"]

    /// The note's name without its octave, e.g. `E`
    public static func name(midi: Int, useFlats: Bool = false) -> String {
        let pitchClass = ((midi % 12) + 12) % 12
        return (useFlats ? flats : sharps)[pitchClass]
    }

    /// The note's octave in scientific pitch notation (MIDI 60 is C4)
    public static func octave(midi: Int) -> Int { midi / 12 - 1 }

    public static func frequency(midi: Int, a4Hz: Double = defaultA4Hz) -> Double {
        a4Hz * pow(2, Double(midi - 69) / 12)
    }
}

/// `com.gbros.tabslite.data.tuner.TunerMode`
public enum TunerMode: String, CaseIterable, Hashable, Sendable { case auto, manual, chromatic }

/// `com.gbros.tabslite.audio.TunerReading`: one pitch the tuner heard
public struct TunerReading: Hashable, Sendable {
    public var hz: Double
    public var targetMidi: Int
    public var cents: Double
    public var stringIndex: Int?
    public var inTune: Bool
    public init(hz: Double, targetMidi: Int, cents: Double, stringIndex: Int?, inTune: Bool) {
        self.hz = hz
        self.targetMidi = targetMidi
        self.cents = cents
        self.stringIndex = stringIndex
        self.inTune = inTune
    }

    /// `TunerReading.almostInTune`; `KotlinMirrorAgreementTests` checks the threshold against Kotlin's
    public static let almostInTuneCents = 5.0
    public var almostInTune: Bool { !inTune && abs(cents) <= Self.almostInTuneCents }
}

/// A sample of `TuningPresets` for the fakes, each instrument's standard tuning first. The app lists Kotlin's
/// presets (`TuningPickerUiState.presets`), which has more; it only uses `guitarStandard` from here.
public enum TuningPresets {
    public static let guitarStandard = Tuning(id: "guitar_standard", instrument: .guitar, strings: [40, 45, 50, 55, 59, 64], nameKey: "tuner_tuning_standard")
    public static let all: [Tuning] = [
        guitarStandard,
        Tuning(id: "guitar_drop_d", instrument: .guitar, strings: [38, 45, 50, 55, 59, 64], nameKey: "tuner_tuning_drop_d"),
        Tuning(id: "guitar_half_step_down", instrument: .guitar, strings: [39, 44, 49, 54, 58, 63], isPlus: true, nameKey: "tuner_tuning_half_step_down"),
        Tuning(id: "guitar_dadgad", instrument: .guitar, strings: [38, 45, 50, 55, 57, 62], isPlus: true, nameKey: "tuner_tuning_dadgad"),
        Tuning(id: "guitar_open_g", instrument: .guitar, strings: [38, 43, 50, 55, 59, 62], isPlus: true, nameKey: "tuner_tuning_open_g"),
        Tuning(id: "guitar12_standard", instrument: .guitar12, strings: [40, 45, 50, 55, 59, 64], nameKey: "tuner_tuning_standard"),
        Tuning(id: "guitar7_standard", instrument: .guitar7, strings: [35, 40, 45, 50, 55, 59, 64], isPlus: true, nameKey: "tuner_tuning_standard"),
        Tuning(id: "baritone_b_standard", instrument: .baritoneGuitar, strings: [35, 40, 45, 50, 54, 59], isPlus: true, nameKey: "tuner_tuning_b_standard"),
        Tuning(id: "baritone_a_standard", instrument: .baritoneGuitar, strings: [33, 38, 43, 48, 52, 57], isPlus: true, nameKey: "tuner_tuning_a_standard"),
        Tuning(id: "baritone_c_standard", instrument: .baritoneGuitar, strings: [36, 41, 46, 51, 55, 60], isPlus: true, nameKey: "tuner_tuning_c_standard"),
        Tuning(id: "bass_standard", instrument: .bass, strings: [28, 33, 38, 43], nameKey: "tuner_tuning_standard"),
        Tuning(id: "bass_drop_d", instrument: .bass, strings: [26, 33, 38, 43], nameKey: "tuner_tuning_drop_d"),
        Tuning(id: "bass5_standard", instrument: .bass5, strings: [23, 28, 33, 38, 43], nameKey: "tuner_tuning_standard"),
        Tuning(id: "ukulele_standard", instrument: .ukulele, strings: [67, 60, 64, 69], nameKey: "tuner_tuning_standard"),
        Tuning(id: "ukulele_low_g", instrument: .ukulele, strings: [55, 60, 64, 69], isPlus: true, nameKey: "tuner_tuning_low_g"),
        Tuning(id: "banjo_open_g", instrument: .banjo, strings: [67, 50, 55, 59, 62], nameKey: "tuner_tuning_open_g"),
        Tuning(id: "tenor_banjo_standard", instrument: .tenorBanjo, strings: [48, 55, 62, 69], nameKey: "tuner_tuning_standard"),
        Tuning(id: "mandolin_standard", instrument: .mandolin, strings: [55, 62, 69, 76], isPlus: true, nameKey: "tuner_tuning_standard"),
        Tuning(id: "violin_standard", instrument: .violin, strings: [55, 62, 69, 76], isPlus: true, nameKey: "tuner_tuning_standard"),
        Tuning(id: "viola_standard", instrument: .viola, strings: [48, 55, 62, 69], isPlus: true, nameKey: "tuner_tuning_standard"),
        Tuning(id: "cello_standard", instrument: .cello, strings: [36, 43, 50, 57], isPlus: true, nameKey: "tuner_tuning_standard"),
    ]

    /// `TuningPresets.current`: the saved tuning, or a free one in its place when it needs Pro the user doesn't have
    public static func current(savedId: String?, customTunings: [Tuning], isPlus: Bool) -> Tuning {
        let saved = all.first { $0.id == savedId } ?? customTunings.first { $0.id == savedId } ?? guitarStandard
        return saved.isAvailable(isPlus: isPlus) ? saved : freeFallback(saved)
    }

    /// `TuningPresets.freeFallback`: the instrument's first free tuning, or 6-string guitar standard if the
    /// instrument needs Pro
    public static func freeFallback(_ selected: Tuning) -> Tuning {
        if selected.instrument.isPlus { return guitarStandard }
        return all.first { $0.instrument == selected.instrument && !$0.isPlus } ?? guitarStandard
    }
}

// MARK: - Account

/// `AccountRepository.LinkState`: linking a store purchase to the signed in account
public enum LinkState: Hashable, Sendable { case idle, linking, linked, failed, belongsToAnotherAccount }

// MARK: - Creating tabs

/// `com.gbros.tabslite.ui.create.CreateTabMode`
public enum CreateTabMode: String, Hashable, Sendable { case newTab, newVersion, suggestFix, editOwn }

/// `com.gbros.tabslite.ui.create.NewTabKind`: chords, or tablature for an instrument (Ukulele Chords isn't offered)
public enum NewTabKind: String, CaseIterable, Hashable, Sendable {
    case chords, guitarTabs, sevenStringGuitarTabs, bassTabs, ukuleleTabs, banjoTabs, tenorBanjoTabs, drumTabs

    /// `NewTabKind.type`: instruments without a type of their own are plain Tabs
    public var type: TabType {
        switch self {
        case .chords: .chords
        case .guitarTabs, .sevenStringGuitarTabs, .ukuleleTabs, .banjoTabs, .tenorBanjoTabs: .tabs
        case .bassTabs: .bass
        case .drumTabs: .drums
        }
    }

    /// `NewTabKind.instrumentId`
    public var instrumentId: String {
        switch self {
        case .chords, .guitarTabs: "guitar"
        case .sevenStringGuitarTabs: "7-string guitar"
        case .bassTabs: "bass"
        case .ukuleleTabs: "ukulele"
        case .banjoTabs: "banjo"
        case .tenorBanjoTabs: "tenor banjo"
        case .drumTabs: "drums"
        }
    }

    /// `NewTabKind.instrument`: nil for drums, which have no chords
    public var instrument: Instrument? {
        switch self {
        case .chords, .guitarTabs: .guitar
        case .sevenStringGuitarTabs: .sevenStringGuitar
        case .bassTabs: .bass
        case .ukuleleTabs: .ukulele
        case .banjoTabs: .banjo
        case .tenorBanjoTabs: .tenorBanjo
        case .drumTabs: nil
        }
    }

    /// `NewTabKind.tunings`
    public var tunings: [TabTuning] { TabTuning.forInstrument(instrumentId) }

    /// Whether it's tablature, for which the form also asks the instrument
    public var isTabs: Bool { self != .chords }

    /// `NewTabKind.of`
    public static func of(_ type: TabType?, instrumentId: String = "") -> NewTabKind {
        switch type {
        case .chords, .ukulele, nil: return .chords
        case .tabs, .bass, .drums:
            let id = instrumentId.isEmpty ? type?.instrument ?? "guitar" : instrumentId.lowercased()
            return allCases.first { $0.isTabs && $0.instrumentId == id } ?? .guitarTabs
        }
    }
}

/// `com.gbros.tabslite.ui.create.SubmitProblem`
public enum SubmitProblem: String, CaseIterable, Hashable, Sendable {
    case songNotLoaded, noContent, noDifficulty, noTuning, tuningDoesNotFitType, capoOutOfRange, noDescription, descriptionTooLong, summaryTooLong, nothingChanged, tabNotLoaded, noSong

    /// The Android string resource name describing the problem
    public var messageKey: String {
        switch self {
        case .songNotLoaded: "problem_song_not_loaded"
        case .noContent: "problem_no_content"
        case .noDifficulty: "problem_no_difficulty"
        case .noTuning: "problem_no_tuning"
        case .tuningDoesNotFitType: "problem_tuning_does_not_fit_type"
        case .capoOutOfRange: "problem_capo_out_of_range"
        case .noDescription: "problem_no_description"
        case .descriptionTooLong: "problem_description_too_long"
        case .summaryTooLong: "problem_summary_too_long"
        case .nothingChanged: "problem_nothing_changed"
        case .tabNotLoaded: "problem_tab_not_loaded"
        case .noSong: "problem_no_song"
        }
    }
}

/// `com.gbros.tabslite.data.tab.TabFileFormat`: the formats a tab can be exported as
public enum TabFileFormat: String, CaseIterable, Hashable, Sendable {
    case pdf, chordPro, ultimateGuitar, plainText
    public var fileExtension: String {
        switch self {
        case .pdf: "pdf"
        case .chordPro: "cho"
        case .ultimateGuitar, .plainText: "txt"
        }
    }
}

/// `com.gbros.tabslite.data.PlaylistExportFormat`: what a playlist can be exported as, a file for each tab except for
/// `songList`, one file with each song's title and artist
public enum PlaylistExportFormat: CaseIterable, Hashable, Sendable {
    case pdf, chordPro, ultimateGuitar, plainText, songList
}

// MARK: - Messages

/// The messages ViewModels show, replacing Android string resource IDs (`R.string.*`) in UI state. Each raw
/// value is the Android string's name, which is also its key in `Localizable.xcstrings`.
public enum MessageKey: String, CaseIterable, Hashable, Sendable {
    case messageAccountDeleteFailed = "message_account_delete_failed"
    case messageEmailInvalid = "message_email_invalid"
    case messageSignInEmailFailed = "message_sign_in_email_failed"
    case messageSignInFailed = "message_sign_in_failed"
    case messageSignInLinkExpired = "message_sign_in_link_expired"
    case messageSignInLinkOtherAddress = "message_sign_in_link_other_address"
    case messageTooManyAttempts = "message_too_many_attempts"
    case messageAccessRemoveFailed = "message_access_remove_failed"
    case messageAddToPlaylistFailed = "message_add_to_playlist_failed"
    case messageCastAppMissing = "message_cast_app_missing"
    case messageCastFailed = "message_cast_failed"
    case messageCastTabNotShown = "message_cast_tab_not_shown"
    case messageCastTabTooLong = "message_cast_tab_too_long"
    case messageChordFollowCalibrated = "message_chord_follow_calibrated"
    case messageChordFollowCalibrationNotBetter = "message_chord_follow_calibration_not_better"
    case messageChordFollowCalibrationTooShort = "message_chord_follow_calibration_too_short"
    case messageChordFollowMicrophoneError = "message_chord_follow_microphone_error"
    case messageChordFollowNeedsMicrophone = "message_chord_follow_needs_microphone"
    case messageChordFollowStruggling = "message_chord_follow_struggling"
    case messageChordFollowTapTip = "message_chord_follow_tap_tip"
    case messageChordLoadFailed = "message_chord_load_failed"
    case messageErrorCreatingSong = "message_error_creating_song"
    case messageExportFailed = "message_export_failed"
    case messageExportSuccess = "message_export_success"
    case messageFeedbackFailed = "message_feedback_failed"
    case messageFeedbackSent = "message_feedback_sent"
    case messageFixFailed = "message_fix_failed"
    case messageImportFailed = "message_import_failed"
    case messageInviteExpired = "message_invite_expired"
    case messageInviteFailed = "message_invite_failed"
    case messageInviteNotShareable = "message_invite_not_shareable"
    case messageInviteNotWorking = "message_invite_not_working"
    case messageInviteProNeeded = "message_invite_pro_needed"
    case messageJoinFailed = "message_join_failed"
    case messageNoteFailed = "message_note_failed"
    case messagePasskeyAlreadyAdded = "message_passkey_already_added"
    case messagePasskeyFailed = "message_passkey_failed"
    case messagePasskeyNeedsScreenLock = "message_passkey_needs_screen_lock"
    case messagePasskeyNotFound = "message_passkey_not_found"
    case messagePasskeyNotWorking = "message_passkey_not_working"
    case messagePasskeySignInAgain = "message_passkey_sign_in_again"
    case messagePasskeyTooMany = "message_passkey_too_many"
    case messagePdfExportFailed = "message_pdf_export_failed"
    case messagePdfExportSuccess = "message_pdf_export_success"
    case messagePeopleLoadFailed = "message_people_load_failed"
    case messageBackupNewerVersion = "message_backup_newer_version"
    case messageBackupSettingsNeedPro = "message_backup_settings_need_pro"
    case messagePlaylistsChanged = "message_playlists_changed"
    case messagePlaylistsChangeFailed = "message_playlists_change_failed"
    case messageTagsChanged = "message_tags_changed"
    case messageTagsChangeFailed = "message_tags_change_failed"
    case messageTagsFull = "message_tags_full"
    case messagePlaylistExportSuccess = "message_playlist_export_success"
    case messagePlaylistImportDelayedInternetAccess = "message_playlist_import_delayed_internet_access"
    case messagePlaylistImportEmptyFile = "message_playlist_import_empty_file"
    case messagePlaylistImportExportUnexpectedError = "message_playlist_import_export_unexpected_error"
    case messagePlaylistImportNotABackup = "message_playlist_import_not_a_backup"
    case messagePlaylistImportNothingFound = "message_playlist_import_nothing_found"
    case messagePlaylistImportPartialFailure = "message_playlist_import_partial_failure"
    case messagePlaylistImportSuccess = "message_playlist_import_success"
    case messagePlaylistImportUnreadable = "message_playlist_import_unreadable"
    case messagePlaylistSharedWithLink = "message_playlist_shared_with_link"
    case messagePlaylistSharedWithPeople = "message_playlist_shared_with_people"
    case messagePlaylistNotShareable = "message_playlist_not_shareable"
    case messagePlaylistShareFailed = "message_playlist_share_failed"
    case messagePlaylistShareProNeeded = "message_playlist_share_pro_needed"
    case messagePlaylistShareSignInNeeded = "message_playlist_share_sign_in_needed"
    case messagePlaylistSaveFailed = "message_playlist_save_failed"
    case messagePlaylistUnshareFailed = "message_playlist_unshare_failed"
    case messagePrefillingTabFailed = "message_prefilling_tab_failed"
    case messagePrivateTabInSharedPlaylist = "message_private_tab_in_shared_playlist"
    case messageRatingFailed = "message_rating_failed"
    case messageSearchNoInternet = "message_search_no_internet"
    case messageSavedSearchDeleted = "message_saved_search_deleted"
    case messageSavedSearchesFull = "message_saved_searches_full"
    case messageSearchSaved = "message_search_saved"
    case messageSearchSaveFailed = "message_search_save_failed"
    case messageSearchTimeout = "message_search_timeout"
    case messageSearchUnexpectedError = "message_search_unexpected_error"
    case messageSharingNoInternet = "message_sharing_no_internet"
    case messageSharingQueued = "message_sharing_queued"
    case messageSongsAddedToFavorites = "message_songs_added_to_favorites"
    case messageSongsAddedToPlaylist = "message_songs_added_to_playlist"
    case messageSongsRemovedFromPlaylist = "message_songs_removed_from_playlist"
    case messageStorageStillFull = "message_storage_still_full"
    case messageDraftDeleted = "message_draft_deleted"
    case messageTablatureDeleted = "message_tablature_deleted"
    case messageTabAccessLost = "message_tab_access_lost"
    case messageTabCreationFailed = "message_tab_creation_failed"
    case messageTabCreationFailedMissingArguments = "message_tab_creation_failed_missing_arguments"
    case messageTabJoinToOpen = "message_tab_join_to_open"
    case messageTabDeleteFailed = "message_tab_delete_failed"
    case messageTabImported = "message_tab_imported"
    case messageTabLoadFromPlaylistUnexpectedError = "message_tab_load_from_playlist_unexpected_error"
    case messageTabLoadNoInternet = "message_tab_load_no_internet"
    case messageTabLoadUnexpectedError = "message_tab_load_unexpected_error"
    case messageTabNotFound = "message_tab_not_found"
    case messageTabNotOnTv = "message_tab_not_on_tv"
    case messageTabNotPublished = "message_tab_not_published"
    case messageTabPlaylistEntryNotFound = "message_tab_playlist_entry_not_found"
    case messageTabReloaded = "message_tab_reloaded"
    case messageTabSentWithoutChanges = "message_tab_sent_without_changes"
    case messageTabReloadedResetZoom = "message_tab_reloaded_reset_zoom"
    case messageTabReloadedResetSpeed = "message_tab_reloaded_reset_speed"
    case messageTabReloadedResetTranspose = "message_tab_reloaded_reset_transpose"
    case messageTabReloadedResetZoomSpeed = "message_tab_reloaded_reset_zoom_speed"
    case messageTabReloadedResetZoomTranspose = "message_tab_reloaded_reset_zoom_transpose"
    case messageTabReloadedResetSpeedTranspose = "message_tab_reloaded_reset_speed_transpose"
    case messageTabReloadedResetAll = "message_tab_reloaded_reset_all"
    case messageTabDraftSaved = "message_tab_draft_saved"
    case messageTabSaveFailed = "message_tab_save_failed"
    case messageTabStatusChangeFailed = "message_tab_status_change_failed"
    case messageTabUnavailableForLegalReasons = "message_tab_unavailable_for_legal_reasons"
    case messageTuningDeleted = "message_tuning_deleted"
    case messagePageTurnerProNeeded = "message_page_turner_pro_needed"
    case messageSmartScrollNeedsAccount = "message_smart_scroll_needs_account"
    case messageVolumeKeysTip = "message_volume_keys_tip"
    case messageAlreadySignedIn = "message_already_signed_in"
    case messageGoogleSignInFailed = "message_google_sign_in_failed"
    case messageGoogleSignInNoAccount = "message_google_sign_in_no_account"
    case messageGoogleSignInUnavailable = "message_google_sign_in_unavailable"
    case messageSignInLinkUsed = "message_sign_in_link_used"
    case messageStorePurchaseFailed = "message_store_purchase_failed"
    case messageStoreUnreachable = "message_store_unreachable"
}

/// `data.tab.ReviewOutcome`: what moderators decided about a tab the user submitted or a fix they suggested
public enum ReviewOutcome: String, CaseIterable, Hashable, Sendable {
    case tabApproved, tabDeclined, fixApproved, fixDeclined

    public var isApproved: Bool { self == .tabApproved || self == .fixApproved }
}

/// `data.tab.DraftKind`: what an unfinished tab will be once it's finished
public enum DraftKind: String, CaseIterable, Hashable, Sendable {
    case newTab, newVersion, fix, ownTab
}

/// `data.tab.DraftSummary`: what a list of drafts shows about one
public struct DraftSummary: Hashable, Sendable, Identifiable {
    /// What the draft is saved under, which opens it
    public var editor: String
    public var kind: DraftKind
    /// The song (for a new tab) or the tab (otherwise) the editor was open for; nil for a new tab started without a song
    public var startedFrom: String?
    /// nil if no song is picked, or it's a new one that hasn't been added yet
    public var songId: String?
    /// Empty if no song is picked, or its name hadn't loaded
    public var songName: String
    public var artistName: String
    /// The first line of what's written, as plain text; may be empty
    public var firstLine: String
    /// When it was last saved; nil if that was before the app kept it
    public var editedAt: Date?
    public var id: String { editor }

    public init(editor: String, kind: DraftKind, startedFrom: String? = nil, songId: String? = nil, songName: String = "", artistName: String = "", firstLine: String = "", editedAt: Date? = nil) {
        self.editor = editor
        self.kind = kind
        self.startedFrom = startedFrom
        self.songId = songId
        self.songName = songName
        self.artistName = artistName
        self.firstLine = firstLine
        self.editedAt = editedAt
    }
}

/// `data.tab.ReviewResponse`: the moderators' latest answer about one of the user's tabs or fixes
public struct ReviewResponse: Hashable, Sendable, Identifiable {
    public var tabId: String
    public var outcome: ReviewOutcome
    /// Why it was declined; empty for an approval
    public var reason: String
    public var isRead: Bool
    public var songName: String
    public var artistName: String
    public var id: String { tabId }

    public init(tabId: String, outcome: ReviewOutcome, reason: String = "", isRead: Bool = false, songName: String, artistName: String) {
        self.tabId = tabId
        self.outcome = outcome
        self.reason = reason
        self.isRead = isRead
        self.songName = songName
        self.artistName = artistName
    }
}
