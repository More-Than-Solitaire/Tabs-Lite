import Foundation
import SharedStubs
import SwiftUI

/// The shared `Tab` model, not SwiftUI's `Tab` (a tab bar item, iOS 18)
typealias Tab = SharedStubs.Tab

/// Strings from `Localizable.xcstrings`, whose keys are the Android string names (`res/values/strings.xml`),
/// so both apps share translations. iOS-only strings start with `ios_`.
enum L {
    static func s(_ key: String) -> String {
        Bundle.main.localizedString(forKey: key, value: nil, table: "Localizable")
    }

    static func s(_ key: String, _ args: CVarArg...) -> String {
        String(format: s(key), locale: Locale.current, arguments: args)
    }

    /// A string with bold text: `generate-strings.mjs` turns the Android string's `<b>` tags into `**`, which this
    /// reads itself (Markdown wouldn't bold a part that starts with punctuation right after a letter, like D**/F#**)
    static func styled(_ key: String) -> AttributedString {
        var result = AttributedString()
        for (index, part) in s(key).components(separatedBy: "**").enumerated() {
            var piece = AttributedString(part)
            if index % 2 == 1 { piece.inlinePresentationIntent = .stronglyEmphasized }
            result.append(piece)
        }
        return result
    }

    /// `capo_*`: "2nd Fret"
    static func capo(_ capo: Int) -> String {
        if capo == 0 { return s("capo_zero") }
        let key: String
        switch (capo % 100, capo % 10) {
        case (11, _): key = "capo_11"
        case (12, _): key = "capo_12"
        case (13, _): key = "capo_13"
        case (_, 1): key = "capo_number_ending_in_1"
        case (_, 2): key = "capo_number_ending_in_2"
        case (_, 3): key = "capo_number_ending_in_3"
        default: key = "capo_generic"
        }
        return s(key, String(capo))
    }

    /// A plural string (`<plurals>` on Android), e.g. "Shared with 2 people"
    static func plural(_ key: String, _ count: Int) -> String {
        String.localizedStringWithFormat(s(key), count)
    }

    /// A plural string that also has a name in it, e.g. "2 tab files in “Gig”"
    static func plural(_ key: String, _ count: Int, _ name: String) -> String {
        String.localizedStringWithFormat(s(key), count, name)
    }

    /// A plural string that starts with what it's about, e.g. "A2, 2 cents flat"
    static func plural(_ key: String, of name: String, _ count: Int) -> String {
        String.localizedStringWithFormat(s(key), name, count)
    }

    static func message(_ message: UserMessage) -> String {
        String(format: s(message.message.rawValue), locale: Locale.current, arguments: message.formatArgs.map { $0 as CVarArg })
    }

    /// The text of a message's button
    static func actionLabel(_ action: UserMessage.Action) -> String {
        switch action {
        case .calibrateChordFollowing: s("chord_follow_calibrate")
        case .undoReloadReset, .undoDelete: s("generic_action_undo")
        case .turnOffVolumeKeys, .turnOffPageTurner: s("volume_keys_turn_off")
        case .getPro: s("plus_action_get")
        }
    }

    /// The text for a failed `LoadingState`, or nil if it didn't fail
    static func error(_ state: LoadingState) -> String? {
        guard case .error(let message, let details) = state else { return nil }
        return s(message.rawValue, details)
    }
}

extension SortBy {
    var label: String {
        switch self {
        case .dateAdded: L.s("sort_by_date_added")
        case .name: L.s("sort_by_title")
        case .artistName: L.s("sort_by_artist_name")
        case .popularity: L.s("sort_by_popularity")
        case .notPlayedRecently: L.s("sort_by_not_played_recently")
        case .mostPlayed: L.s("sort_by_most_played")
        case .newlyAdded: L.s("sort_by_newly_added")
        case .playlistOrder: L.s("sort_by_playlist_order")
        }
    }
}

extension PlaylistsSortBy {
    var label: String {
        switch self {
        case .name: L.s("sort_by_title")
        case .dateAdded: L.s("sort_by_date_added")
        case .dateModified: L.s("sort_by_date_modified")
        }
    }
}

extension ThemeSelection {
    var label: String {
        switch self {
        case .system: L.s("ios_appearance_automatic")
        case .forceDark: L.s("ios_appearance_dark")
        case .forceLight: L.s("ios_appearance_light")
        }
    }

    var colorScheme: ColorScheme? {
        switch self {
        case .system: nil
        case .forceDark: .dark
        case .forceLight: .light
        }
    }
}

extension FontStyle {
    var label: String { self == .mono ? L.s("font_style_selection_mono") : L.s("font_style_selection_modern") }
}

extension TabViewMode {
    var label: String {
        switch self {
        case .default: L.s("tab_view_mode_default")
        case .lyricsOnly: L.s("tab_view_mode_lyrics_only")
        case .chordMap: L.s("tab_view_mode_chord_map")
        }
    }

    /// What this mode shows, or why it can't be picked for a tab it isn't available for
    func detail(isAvailable: Bool) -> String {
        switch self {
        case .default: L.s("tab_view_mode_default_description")
        case .lyricsOnly: L.s(isAvailable ? "tab_view_mode_lyrics_only_description" : "tab_view_mode_lyrics_only_unavailable")
        case .chordMap: L.s(isAvailable ? "tab_view_mode_chord_map_description" : "tab_view_mode_chord_map_unavailable")
        }
    }
}

extension AutoscrollMode {
    var label: String { self == .timed ? L.s("autoscroll_mode_timed") : L.s("autoscroll_mode_follow_chords") }
    var detail: String { self == .timed ? L.s("autoscroll_mode_timed_description") : L.s("autoscroll_mode_follow_chords_description") }
}

extension ImmersiveMode {
    var label: String {
        switch self {
        case .off: L.s("immersive_mode_off")
        case .whileAutoscrolling: L.s("immersive_mode_while_autoscrolling")
        case .always: L.s("immersive_mode_always")
        }
    }
}

extension PageTurnerMode {
    var label: String {
        switch self {
        case .off: L.s("page_turner_selection_off")
        case .autoscroll: L.s("page_turner_selection_autoscroll")
        case .pageDown: L.s("page_turner_selection_page")
        case .lineDown: L.s("page_turner_selection_line")
        }
    }
}

extension ChordNotation {
    var label: String {
        switch self {
        case .english: L.s("chord_notation_selection_english")
        case .german: L.s("chord_notation_selection_german")
        case .solfege: L.s("chord_notation_selection_solfege")
        }
    }
}

extension TabType {
    var label: String { L.s("tab_type_" + rawValue) }

    /// What a tab of this type is, with its `instrument`'s ID if that has no type of its own (`tabKindLabel`)
    func kindLabel(instrument: String) -> String {
        let kind = NewTabKind.of(self, instrumentId: instrument)
        return self == .tabs && kind != .guitarTabs ? kind.label : label
    }
}

extension NewTabKind {
    /// The instrument a kind of tablature is for, to pick
    var instrumentLabel: String { instrument?.label ?? L.s("create_tab_instrument_drums") }

    /// What a tab of this kind is called ("Banjo tabs")
    var label: String {
        switch self {
        case .chords: L.s("tab_type_chords")
        case .guitarTabs: L.s("create_tab_kind_guitar_tabs")
        case .sevenStringGuitarTabs: L.s("create_tab_kind_seven_string_guitar_tabs")
        case .bassTabs: L.s("create_tab_kind_bass_tabs")
        case .ukuleleTabs: L.s("create_tab_kind_ukulele_tabs")
        case .banjoTabs: L.s("create_tab_kind_banjo_tabs")
        case .tenorBanjoTabs: L.s("create_tab_kind_tenor_banjo_tabs")
        case .drumTabs: L.s("create_tab_kind_drum_tabs")
        }
    }
}

extension Tab {
    /// The tab's kind, with its instrument if that has no type of its own (`tabKindLabel`); empty if the app can't show it
    var kindLabel: String { tabType?.kindLabel(instrument: instrument) ?? "" }

    /// The version's number in the version menu, with the instrument of chords that aren't for guitar, which are numbered separately
    var versionMenuTitle: String {
        [L.s("tab_version_number", version), chordsInstrument?.label].compactMap { $0 }.joined(separator: " · ")
    }
}

extension TabDifficulty {
    var label: String { self == .notSet ? L.s("action_set_difficulty") : L.s("difficulty_" + rawValue) }
    /// What this difficulty means, for choosing one
    var details: String { L.s("description_difficulty_" + rawValue) }
}

extension FilterGroup {
    var label: String {
        switch self {
        case .tags: L.s("title_tags")
        case .playlists: L.s("title_add_to_playlist_dialog")
        case .kind: L.s("filter_kind")
        case .difficulty: L.s("label_create_tab_difficulty")
        case .capo: L.s("label_create_tab_capo")
        case .tuning: L.s("label_create_tab_tuning")
        }
    }
}

extension FilterValue {
    /// The value's name; `filter` has those of the user's tags and playlists
    func label(in filter: SongFilterUiState) -> String {
        switch self {
        case .withTag(let tagId): filter.tags[tagId]?.name ?? ""
        case .inPlaylist(let playlistId): filter.playlistTitles[playlistId] ?? ""
        case .ofKind(let type): type.label
        case .ofDifficulty(let difficulty): difficulty.label
        case .withCapo(let fret): fret == 0 ? L.s("filter_no_capo") : L.s("song_version_capo", fret)
        case .inTuning(let notes): TabTuning.allCases.first { $0.notes == notes }?.label ?? notes
        }
    }

    /// The color of the tag this filters by, as `filter` has it, or nil if it's something else
    func tagColor(in filter: SongFilterUiState) -> String? {
        if case .withTag(let tagId) = self { filter.tags[tagId]?.color } else { nil }
    }
}

extension SearchTextButton {
    var label: String {
        switch self {
        case .song: L.s("search_text_song")
        case .artist: L.s("search_text_artist")
        case .lyrics: L.s("search_text_lyrics")
        case .phrase: L.s("search_text_phrase")
        case .leaveOut: L.s("search_text_leave_out")
        }
    }
}

extension TabTuning {
    var label: String {
        switch self {
        case .standard: L.s("tuner_tuning_standard")
        case .dropD: L.s("tuner_tuning_drop_d")
        case .celtic: L.s("tuner_tuning_dadgad")
        case .openG, .banjoOpenG: L.s("tuner_tuning_open_g")
        case .openD, .banjoOpenD: L.s("tuner_tuning_open_d")
        case .halfStepDown: L.s("tuner_tuning_half_step_down")
        case .doubleDropD: L.s("tuning_double_drop_d")
        case .openC: L.s("tuning_open_c")
        case .openE: L.s("tuner_tuning_open_e")
        case .dropC, .banjoDropC: L.s("tuner_tuning_drop_c")
        case .cSharpStandard: L.s("tuner_tuning_c_sharp_standard")
        case .cStandard: L.s("tuner_tuning_c_standard")
        case .bStandard: L.s("tuner_tuning_b_standard")
        case .dropB: L.s("tuner_tuning_drop_b")
        case .dropBFlat: L.s("tuner_tuning_drop_b_flat")
        case .bassStandard, .ukuleleStandard, .sevenStringStandard, .tenorBanjoStandard: L.s("tuner_tuning_standard")
        case .bassDropD: L.s("tuner_tuning_drop_d")
        case .bassHalfStepDown: L.s("tuner_tuning_half_step_down")
        case .bassDropC: L.s("tuner_tuning_drop_c")
        case .ukuleleBaritone: L.s("tuner_tuning_baritone")
        case .sevenStringDropA: L.s("tuner_tuning_drop_a")
        case .sevenStringFullStepDown: L.s("tuner_tuning_full_step_down")
        case .sevenStringLowC: L.s("tuner_tuning_low_c")
        case .sevenStringRussianOpenG: L.s("tuner_tuning_russian_open_g")
        case .banjoDoubleC: L.s("tuner_tuning_double_c")
        case .banjoSawmill: L.s("tuner_tuning_sawmill")
        case .banjoDoubleD: L.s("tuner_tuning_double_d")
        case .tenorBanjoIrish: L.s("tuner_tuning_irish")
        }
    }
}

extension SongGenre {
    /// Genres aren't translated on Android either; "rAndBFunkAndSoul" -> "R&B, Funk & Soul"
    var label: String {
        switch self {
        case .hipHop: "Hip Hop"
        case .newAge: "New Age"
        case .rAndBFunkAndSoul: "R&B, Funk & Soul"
        case .reggaeAndSka: "Reggae & Ska"
        case .religiousMusic: "Religious Music"
        case .worldMusic: "World Music"
        default: rawValue.prefix(1).uppercased() + String(rawValue.dropFirst())
        }
    }
}

extension TunerMode {
    var label: String { L.s("tuner_mode_" + rawValue) }
}

extension ChordFollowStatus {
    var label: String { L.s("chord_follow_status_" + rawValue) }
}

extension Instrument {
    var label: String { L.s(nameKey) }
}

extension TunerInstrument {
    var label: String { L.s(nameKey) }
}

extension Tuning {
    var label: String { customName ?? nameKey.map { L.s($0) } ?? "" }

    /// E.g. "Guitar · Drop D"
    var labelWithInstrument: String { L.s("tuner_tuning_label", instrument.label, label) }

    /// The strings' notes as `notation` writes them, e.g. "E A D G B E"
    func notes(useFlats: Bool, notation: ChordNotation) -> String {
        strings.map { Note.name(midi: $0, useFlats: useFlats, notation: notation) }.joined(separator: " ")
    }
}

extension ChordTuning {
    var label: String {
        guard let nameKey else { return notes }
        return L.s("chord_tuning_name_with_notes", L.s(nameKey), notes)
    }
}

extension Tab {
    /// "Amazing Grace by John Newton"
    var title: String { L.s("tab_title", songName, artistName) }

    var difficultyLabel: String {
        TabDifficulty(rawValue: difficulty).map { $0 == .notSet ? difficulty : $0.label } ?? difficulty
    }
}
