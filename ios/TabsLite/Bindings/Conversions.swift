// Converts the Kotlin types from `Shared` to the Swift mirrors the screens use (`SharedStubs`), and back for
// the values screens pass to the ViewModels. Most names exist in both modules, so every type here is
// qualified with its module. See INTEGRATION.md, section 3.
import Foundation
import Shared
import SharedStubs

// MARK: - Enums

extension CaseIterable where Self: Equatable, AllCases == [Self] {
    /// The case at the same position in `Other`, an enum with the same cases in the same order: a Kotlin enum
    /// (as SKIE exports it) and its Swift mirror
    func sameCase<Other: CaseIterable>(in _: Other.Type) -> Other where Other.AllCases == [Other] {
        let index = Self.allCases.firstIndex(of: self)!
        assert(Self.allCases.count == Other.allCases.count, "\(Self.self) and \(Other.self) have different cases")
        return Other.allCases[index]
    }
}

extension SharedStubs.MessageKey {
    init(_ message: Shared.Message) { self.init(rawValue: message.key) }
}

extension SharedStubs.UseFlatsToggleLocation {
    var kotlin: Shared.UseFlatsToggleLocation {
        switch self {
        case .chordSheet: .chordSheet
        case .menu: .menu
        case .remote: .remote
        }
    }
}

// MARK: - Loading and messages

extension SharedStubs.LoadingState {
    init(_ state: Shared.LoadingState) {
        switch onEnum(of: state) {
        case .notStarted: self = .notStarted
        case .loading: self = .loading
        case .success: self = .success
        case .error(let error): self = .error(message: SharedStubs.MessageKey(error.message), errorDetails: error.errorDetails)
        }
    }
}

extension SharedStubs.UserMessage {
    init(_ message: Shared.UserMessage) {
        // the Kotlin ID is unique for the life of the process, so the same message keeps the same Swift ID
        let id = withUnsafeBytes(of: message.id.bigEndian) { bytes in
            UUID(uuid: (0, 0, 0, 0, 0, 0, 0, 0, bytes[0], bytes[1], bytes[2], bytes[3], bytes[4], bytes[5], bytes[6], bytes[7]))
        }
        self.init(
            SharedStubs.MessageKey(message.message),
            formatArgs: message.formatArgs,
            isError: message.isError,
            action: message.action?.sameCase(in: SharedStubs.UserMessage.Action.self),
            secondaryAction: message.secondaryAction?.sameCase(in: SharedStubs.UserMessage.Action.self),
            id: id
        )
    }
}

extension SharedStubs.ChordCalibrationUiState {
    init(_ state: Shared.ChordCalibrationUiState) {
        self.init(
            eventIndex: Int(state.eventIndex),
            chord: state.chord,
            nextChord: state.nextChord,
            chordChanges: Int(state.chordChanges),
            minChordChanges: Int(state.minChordChanges),
            canFinish: state.canFinish,
            fitting: state.fitting
        )
    }
}

// MARK: - Tabs

extension SharedStubs.Tab {
    init(_ tab: Shared.Tab) {
        self.init(
            tabId: tab.tabId, songId: tab.songId, songName: tab.songName, artistName: tab.artistName, artistId: tab.artistId,
            type: tab.type, instrument: tab.instrument, version: Int(tab.version), votes: Int(tab.votes), rating: tab.rating, date: tab.date, status: tab.status,
            tonalityName: tab.tonalityName, versionDescription: tab.versionDescription, versionsCount: Int(tab.versionsCount),
            difficulty: tab.difficulty, tuning: tab.tuning, capo: Int(tab.capo), contributorUserId: tab.contributorUserId,
            contributorUserName: tab.contributorUserName, content: tab.content
        )
        songGenre = tab.songGenre
        part = tab.part
        tabAccessType = tab.tabAccessType
        isVerified = tab.isVerified
        isTabMl = tab.isTabMl
        recommended = tab.recommended.compactMap { $0 as? String }
        readers = tab.readers
    }
}

extension SharedStubs.SongSearchResult {
    init(_ result: Shared.SongSearchResult) {
        self.init(song: SharedStubs.Tab(result.song), typeCounts: typeCountsFrom(result.typeCounts))
    }
}

/// A Kotlin `Map<TabType, Int>`
func typeCountsFrom(_ counts: [Shared.TabType: KotlinInt]) -> [SharedStubs.TabType: Int] {
    Dictionary(uniqueKeysWithValues: counts.map { ($0.key.sameCase(in: SharedStubs.TabType.self), Int($0.value.intValue)) })
}

extension SharedStubs.TabContentBlock {
    init(_ block: Shared.TabContentBlock) {
        let chords = block.content.chords.map { span in
            SharedStubs.TabSpan(start: Int(span.start), end: Int(span.end), kind: .chord(name: span.chord, inline: span.inline, original: span.original))
        }
        let links = block.content.links.map { span in
            SharedStubs.TabSpan(start: Int(span.start), end: Int(span.end), kind: .link(url: span.url))
        }
        self.init(
            text: block.content.text,
            spans: (chords + links).sorted { $0.start < $1.start },
            tab: block.tab,
            monospace: block.monospace,
            spaceBefore: block.spaceBefore
        )
    }
}

// MARK: - Playlists

extension SharedStubs.Playlist {
    init(_ playlist: Shared.Playlist) {
        self.init(
            playlistId: Int(playlist.playlistId), userCreated: playlist.userCreated, title: playlist.title,
            dateCreated: playlist.dateCreated, dateModified: playlist.dateModified, description: playlist.description_,
            syncId: playlist.syncId
        )
    }

    var kotlin: Shared.Playlist {
        Shared.Playlist(
            playlistId: Int32(playlistId), userCreated: userCreated, title: title, dateCreated: dateCreated,
            dateModified: dateModified, description: description, syncId: syncId
        )
    }
}

extension SharedStubs.PlaylistEntry {
    init(_ entry: Shared.PlaylistEntry) {
        self.init(
            entryId: Int(entry.entryId), playlistId: Int(entry.playlistId), tabId: entry.tabId,
            nextEntryId: entry.nextEntryId.map { Int($0.intValue) }, prevEntryId: entry.prevEntryId.map { Int($0.intValue) },
            dateAdded: entry.dateAdded, transpose: Int(entry.transpose)
        )
    }

    var kotlin: Shared.PlaylistEntry {
        Shared.PlaylistEntry(
            entryId: Int32(entryId), playlistId: Int32(playlistId), tabId: tabId,
            nextEntryId: nextEntryId.map { KotlinInt(int: Int32($0)) }, prevEntryId: prevEntryId.map { KotlinInt(int: Int32($0)) },
            dateAdded: dateAdded, transpose: Int32(transpose)
        )
    }
}

extension SharedStubs.PlaylistTab {
    init(_ playlistTab: Shared.PlaylistTab) {
        self.init(tab: SharedStubs.Tab(playlistTab.tab), entry: SharedStubs.PlaylistEntry(playlistTab.entry))
    }
}

extension SharedStubs.TabSuggestion {
    init(_ suggestion: Shared.TabSuggestion) {
        self.init(
            tab: SharedStubs.Tab(suggestion.tab),
            entryId: suggestion.entryId.map { Int($0.intValue) },
            playlistId: suggestion.playlistId.map { Int($0.intValue) },
            isInUserPlaylist: suggestion.isInUserPlaylist
        )
    }
}

// MARK: - Chords

extension SharedStubs.ChordVariation {
    init(_ variation: Shared.ChordVariation) {
        self.init(
            varId: variation.varId,
            chordId: variation.chordId,
            noteChordMarkers: variation.noteChordMarkers.compactMap { $0 as? Shared.ChordMarkerNote }.map {
                SharedStubs.ChordMarker.Note(fret: Int($0.fret), string: Int($0.string), finger: $0.finger.sameCase(in: SharedStubs.Finger.self))
            },
            openChordMarkers: variation.openChordMarkers.compactMap { $0 as? Shared.ChordMarkerOpen }.map {
                SharedStubs.ChordMarker.Open(string: Int($0.string))
            },
            mutedChordMarkers: variation.mutedChordMarkers.compactMap { $0 as? Shared.ChordMarkerMuted }.map {
                SharedStubs.ChordMarker.Muted(string: Int($0.string))
            },
            barChordMarkers: variation.barChordMarkers.compactMap { $0 as? Shared.ChordMarkerBar }.map {
                SharedStubs.ChordMarker.Bar(fret: Int($0.fret), startString: Int($0.startString), endString: Int($0.endString), finger: $0.finger.sameCase(in: SharedStubs.Finger.self))
            },
            instrument: variation.instrument.sameCase(in: SharedStubs.Instrument.self),
            tuning: variation.tuning
        )
    }
}

extension SharedStubs.ChordTuning {
    init(_ tuning: Shared.ChordTuning) {
        self.init(
            instrument: tuning.instrument.sameCase(in: SharedStubs.Instrument.self),
            notes: tuning.notes,
            isPlus: tuning.isPlus,
            nameKey: tuning.name?.key
        )
    }

    var kotlin: Shared.ChordTuning {
        let instrument = instrument.sameCase(in: Shared.Instrument.self)
        return Shared.ChordTuning.companion.find(instrument: instrument, notes: notes)
            ?? Shared.ChordTuning(instrument: instrument, notes: notes, isPlus: isPlus, name: nil)
    }
}

extension SharedStubs.PianoChordVoicing {
    /// `useFlats`: whether its notes are named with flats rather than sharps
    init(_ voicing: Shared.PianoChordVoicing, useFlats: Bool) {
        self.init(
            chordId: voicing.chordId,
            keys: voicing.keys.map { Int($0.intValue) },
            bassKey: voicing.bassKey.map { Int($0.intValue) },
            inversion: Int(voicing.inversion)
        )
        for key in allKeys { noteNames[key] = Shared.PianoChord.shared.noteName(key: Int32(key), useFlats: useFlats) }
    }
}

extension SharedStubs.ChordEvent {
    init(_ event: Shared.ChordEvent) {
        self.init(index: Int(event.index), blockIndex: Int(event.blockIndex), charOffset: Int(event.charOffset), name: event.name)
    }
}

extension SharedStubs.ChordSequence {
    init(_ sequence: Shared.ChordSequence) {
        self.init(events: sequence.events.map(SharedStubs.ChordEvent.init), sectionStarts: sequence.sectionStarts.map { Int($0.intValue) })
    }
}

// MARK: - UI states

extension SharedStubs.PlaylistChecklistUiState {
    init(_ state: Shared.PlaylistChecklistUiState) {
        self.init(
            playlists: state.playlists.map(SharedStubs.Playlist.init),
            withAll: Set(state.withAll.map { Int($0.intValue) }),
            withSome: Set(state.withSome.map { Int($0.intValue) })
        )
    }
}

extension SharedStubs.SongTag {
    init(_ tag: Shared.SongTag) {
        self.init(tagId: Int(tag.tagId), name: tag.name, color: tag.color)
    }
}

extension SharedStubs.TagChecklistUiState {
    init(_ state: Shared.TagChecklistUiState) {
        self.init(
            tags: state.tags.map(SharedStubs.SongTag.init),
            withAll: Set(state.withAll.map { Int($0.intValue) }),
            withSome: Set(state.withSome.map { Int($0.intValue) })
        )
    }
}

extension TagChange {
    var kotlin: Shared.TagRepository.Change {
        Shared.TagRepository.Change(
            add: Set(add.map { KotlinInt(int: Int32($0)) }),
            remove: Set(remove.map { KotlinInt(int: Int32($0)) }),
            create: create.map { Shared.TagRepository.NewTag(name: $0.name, color: $0.color) }
        )
    }
}

extension SharedStubs.SearchDefinition {
    init(_ definition: Shared.SearchDefinition) {
        self.init(
            query: definition.query,
            kinds: definition.kinds.map { Set($0.map { $0.sameCase(in: SharedStubs.TabType.self) }) },
            tagIds: Set(definition.tagIds.map { Int($0.intValue) }),
            recent: definition.recent?.sameCase(in: SharedStubs.Recent.self)
        )
    }

    var kotlin: Shared.SearchDefinition {
        Shared.SearchDefinition(
            query: query,
            kinds: kinds.map { Set($0.map { $0.sameCase(in: Shared.TabType.self) }) },
            tagIds: Set(tagIds.map { KotlinInt(int: Int32($0)) }),
            recent: recent?.sameCase(in: Shared.Recent.self)
        )
    }
}

extension SharedStubs.SavedSearchDetails {
    init(_ details: Shared.SavedSearchDetails) {
        self.init(id: Int(details.id), name: details.search.name, definition: SharedStubs.SearchDefinition(details.definition), tagNames: details.tagNames)
    }
}

extension SharedStubs.PlaylistsItem {
    init(_ item: any Shared.PlaylistsItem) {
        self = switch onEnum(of: item) {
        case .ofPlaylist(let item): .ofPlaylist(SharedStubs.Playlist(item.playlist))
        case .ofSearch(let item): .ofSearch(SharedStubs.SavedSearchDetails(item.details))
        }
    }
}

extension SharedStubs.SearchTagsUiState {
    init(_ state: Shared.SearchTagsUiState) {
        self.init(tags: state.tags.map { Item(tag: SharedStubs.SongTag($0.tag), songCount: Int($0.songCount), picked: $0.picked) })
    }
}

extension SharedStubs.ManageTagsUiState {
    init(_ state: Shared.ManageTagsUiState) {
        self.init(tags: state.tags.map { Item(tag: SharedStubs.SongTag($0.tag), songCount: Int($0.songCount)) }, isLoading: state.isLoading)
    }
}

extension SharedStubs.SongSelectionUiState {
    init(_ state: Shared.SongSelectionUiState) {
        self.init(
            selectedEntryIds: Set(state.selectedEntryIds.map { Int($0.intValue) }),
            checklist: SharedStubs.PlaylistChecklistUiState(state.checklist),
            tagChecklist: SharedStubs.TagChecklistUiState(state.tagChecklist),
            canAddToFavorites: state.canAddToFavorites,
            canRemove: state.canRemove
        )
    }
}

extension SharedStubs.SongListUiState {
    init(_ state: Shared.SongListUiState) {
        self.init(
            songs: state.songs.map(SharedStubs.PlaylistTab.init),
            sortBy: state.sortBy.sameCase(in: SharedStubs.SortBy.self),
            sortOptions: state.sortOptions.map { $0.sameCase(in: SharedStubs.SortBy.self) },
            lastPlayed: state.lastPlayed.map { played in played.mapValues { Date(timeIntervalSince1970: Double($0.int64Value) / 1000) } },
            timesPlayed: state.timesPlayed.map { times in times.mapValues { $0.intValue } },
            filter: state.filter.map(SharedStubs.SongFilterUiState.init),
            more: state.more.map(SharedStubs.MoreSongsUiState.init),
            isLoading: state.isLoading
        )
    }
}

extension SharedStubs.MoreSongsUiState {
    init(_ more: Shared.MoreSongsUiState) {
        self.init(loadingState: SharedStubs.LoadingState(more.loadingState), loadsAtEnd: more.loadsAtEnd)
    }
}

extension SharedStubs.SongFilterUiState {
    init(_ state: Shared.SongFilterUiState) {
        self.init()
        text = state.text
        options = Dictionary(uniqueKeysWithValues: state.options.map { group, options in
            (group.sameCase(in: SharedStubs.FilterGroup.self), options.map(SharedStubs.FilterOption.init))
        })
        playlistTitles = Dictionary(uniqueKeysWithValues: state.playlistTitles.map { (Int($0.key.intValue), $0.value) })
        // not through the dictionary's own keys: Swift copies one of only objects, which makes its KotlinInts plain numbers, and reading those crashes
        tags = Dictionary(uniqueKeysWithValues: (state.tags as NSDictionary).allValues.compactMap { $0 as? Shared.SongTag }.map { (Int($0.tagId), SharedStubs.SongTag($0)) })
        shownCount = Int(state.shownCount)
        totalCount = Int(state.totalCount)
        moreInPlaylist = state.moreInPlaylist.map { MoreInPlaylist(playlistId: Int($0.playlistId), title: $0.title, count: Int($0.count)) }
    }
}

extension SharedStubs.FilterOption {
    init(_ option: Shared.FilterOption) {
        self.init(value: SharedStubs.FilterValue(option.value), count: Int(option.count), picked: option.picked)
    }
}

extension SharedStubs.FilterValue {
    init(_ value: any Shared.FilterValue) {
        switch onEnum(of: value) {
        case .withTag(let value): self = .withTag(Int(value.tagId))
        case .inPlaylist(let value): self = .inPlaylist(Int(value.playlistId))
        case .ofKind(let value): self = .ofKind(value.type.sameCase(in: SharedStubs.TabType.self))
        case .ofDifficulty(let value): self = .ofDifficulty(value.difficulty.sameCase(in: SharedStubs.TabDifficulty.self))
        case .withCapo(let value): self = .withCapo(Int(value.fret))
        case .inTuning(let value): self = .inTuning(value.notes)
        }
    }

    var kotlin: any Shared.FilterValue {
        switch self {
        case .withTag(let tagId): Shared.FilterValueWithTag(tagId: Int32(tagId))
        case .inPlaylist(let playlistId): Shared.FilterValueInPlaylist(playlistId: Int32(playlistId))
        case .ofKind(let type): Shared.FilterValueOfKind(type: type.sameCase(in: Shared.TabType.self))
        case .ofDifficulty(let difficulty): Shared.FilterValueOfDifficulty(difficulty: difficulty.sameCase(in: Shared.TabDifficulty.self))
        case .withCapo(let fret): Shared.FilterValueWithCapo(fret: Int32(fret))
        case .inTuning(let notes): Shared.FilterValueInTuning(notes: notes)
        }
    }
}

extension SharedStubs.HomeUiState {
    init(_ state: Shared.HomeUiState) {
        self.init()
        favorites = SharedStubs.SongListUiState(state.favorites)
        popular = SharedStubs.SongListUiState(state.popular)
        playlists = state.playlists.map(SharedStubs.Playlist.init)
        playlistQuery = state.playlistQuery
        playlistItems = state.playlistItems.map { SharedStubs.PlaylistsItem($0) }
        playlistCount = Int(state.playlistCount)
        savedSearchCount = Int(state.savedSearchCount)
        playlistsSortBy = state.playlistsSortBy.sameCase(in: SharedStubs.PlaylistsSortBy.self)
        sharedPlaylistSyncIds = state.sharedPlaylistSyncIds
        playlistsSharedWithPeople = state.playlistsSharedWithPeople
        appTheme = state.appTheme.sameCase(in: SharedStubs.ThemeSelection.self)
        fontStyle = state.fontStyle.sameCase(in: SharedStubs.FontStyle.self)
        accountEmail = state.accountEmail
        isPlus = state.isPlus
        importProgress = Double(state.importProgress)
        askToRestoreSettings = state.askToRestoreSettings
        userMessage = state.userMessage.map(SharedStubs.UserMessage.init)
        selection = SharedStubs.SongSelectionUiState(state.selection)
        favoriteTabIds = state.favoriteTabIds
        storageFull = state.storageFull
        proAvailable = state.proAvailable
        newResponses = state.newResponses.map(SharedStubs.ReviewResponse.init)
        tagsOfTabs = state.tagsOfTabs.mapValues { $0.map(SharedStubs.SongTag.init) }
        draftCount = Int(state.draftCount)
        isSignedIn = state.isSignedIn
        folderImport = SharedStubs.FolderImportState(state.folderImport)
    }
}

extension SharedStubs.FolderImportState {
    init(_ state: Shared.FolderImportState) {
        self.init()
        stage = state.stage.sameCase(in: SharedStubs.FolderImportState.Stage.self)
        name = state.name
        fileCount = Int(state.fileCount)
        skippedCount = Int(state.skippedCount)
        doneCount = Int(state.doneCount)
        importedCount = Int(state.importedCount)
        failedFiles = state.failedFiles
        isCancelled = state.isCancelled
        isOffline = state.isOffline
        playlistId = state.playlistId.map { Int($0.intValue) }
    }
}

extension SharedStubs.PlaylistExportState {
    init(_ state: Shared.PlaylistExportState) {
        self.init()
        stage = state.stage.sameCase(in: SharedStubs.PlaylistExportState.Stage.self)
        playlistTitle = state.playlistTitle
        songCount = Int(state.songCount)
        doneCount = Int(state.doneCount)
        exportedCount = Int(state.exportedCount)
        failedSongs = state.failedSongs
        isCancelled = state.isCancelled
        isOffline = state.isOffline
        couldNotWrite = state.couldNotWrite
    }
}

extension SharedStubs.DraftSummary {
    init(_ draft: Shared.DraftSummary) {
        self.init(
            editor: draft.editor,
            kind: draft.kind.sameCase(in: SharedStubs.DraftKind.self),
            startedFrom: draft.startedFrom,
            songId: draft.songId,
            songName: draft.songName,
            artistName: draft.artistName,
            firstLine: draft.firstLine,
            editedAt: draft.editedAt.map { Date(timeIntervalSince1970: $0.doubleValue / 1000) }
        )
    }

    /// The Kotlin draft this mirrors
    var kotlin: Shared.DraftSummary {
        Shared.DraftSummary(
            editor: editor, songId: songId, songName: songName, artistName: artistName, firstLine: firstLine,
            editedAt: editedAt.map { KotlinLong(longLong: Int64($0.timeIntervalSince1970 * 1000)) }
        )
    }
}

extension SharedStubs.DraftsUiState {
    init(_ state: Shared.DraftsUiState) {
        self.init(drafts: state.drafts.map(SharedStubs.DraftSummary.init), isLoading: state.isLoading, userMessage: state.userMessage.map(SharedStubs.UserMessage.init))
    }
}

extension SharedStubs.ReviewResponse {
    init(_ response: Shared.ReviewResponse) {
        self.init(
            tabId: response.tabId,
            outcome: response.outcome.sameCase(in: SharedStubs.ReviewOutcome.self),
            reason: response.reason,
            isRead: response.isRead,
            songName: response.songName,
            artistName: response.artistName
        )
    }
}

extension SharedStubs.ReviewResponsesUiState {
    init(_ state: Shared.ReviewResponsesUiState) {
        self.init(responses: state.responses.map(SharedStubs.ReviewResponse.init), isLoading: state.isLoading)
    }
}

extension SharedStubs.SearchSuggestionsUiState {
    init(_ state: Shared.SearchSuggestionsUiState) {
        self.init(tabs: state.tabs.map(SharedStubs.TabSuggestion.init), searches: state.searches.map { SharedStubs.SuggestedSearch(query: $0.query, label: $0.label) })
    }
}

extension SharedStubs.SearchUiState {
    init(_ state: Shared.SearchUiState) {
        self.init(
            query: state.query,
            results: state.results.map(SharedStubs.SongSearchResult.init),
            selectedTypes: state.selectedTypes.map { Set($0.map { $0.sameCase(in: SharedStubs.TabType.self) }) },
            loadingState: SharedStubs.LoadingState(state.loadingState),
            allResultsLoaded: state.allResultsLoaded
        )
        tags = state.tags.map(SharedStubs.SongTag.init)
        recent = state.recent?.sameCase(in: SharedStubs.Recent.self)
        localResults = state.localResults.map { found in
            SharedStubs.FoundTab(tab: SharedStubs.Tab(found.tab), at: found.at.map { Date(timeIntervalSince1970: $0.doubleValue / 1000) })
        }
        isLocal = state.isLocal
        saved = state.saved.map {
            SharedStubs.SavedSearchUiState(id: Int($0.id), name: $0.name, isChanged: $0.isChanged, hasMissingTag: $0.hasMissingTag)
        }
        canSave = state.canSave
        explainSavedSearches = state.explainSavedSearches
        isDeleted = state.isDeleted
        keepPlayHistory = state.keepPlayHistory
        userMessage = state.userMessage.map(SharedStubs.UserMessage.init)
    }
}

extension SharedStubs.SongVersionUiState {
    init(_ state: Shared.SongVersionUiState) {
        self.init(
            songName: state.songName,
            typeCounts: typeCountsFrom(state.typeCounts),
            selectedType: state.selectedType.map { $0.sameCase(in: SharedStubs.TabType.self) },
            versions: state.versions.map(SharedStubs.Tab.init),
            loadingState: SharedStubs.LoadingState(state.loadingState)
        )
        newResponseTabIds = state.newResponseTabIds
    }
}

extension SharedStubs.TabRemoteUiState {
    init(_ remote: Shared.TabRemoteUiState) {
        self.init(tvName: remote.tvName)
        isConnecting = remote.connecting
        isReconnecting = remote.reconnecting
        problem = remote.problem.map { SharedStubs.MessageKey($0) }
        canRetry = remote.canRetry
        guard let tv = remote.tv else { return }
        shownTabId = tv.tabId
        title = tv.title
        transpose = Int(tv.transpose)
        isSimplified = tv.simplify
        simplifyLevel = tv.simplifyLevel.map { Int($0.int32Value) }
        isAutoscrolling = tv.autoscroll
        autoscrollSpeed = tv.autoscrollSpeed.map { Double($0.floatValue) }
        progress = Double(tv.progress)
        position = tv.position.map { Double($0.floatValue) }
        useFlats = tv.useFlats?.boolValue
        hasChords = tv.chords.map { !$0.isEmpty }
    }
}

extension SharedStubs.SponsorNoticeUiState {
    init(_ state: Shared.SponsorNoticeUiState) {
        self.init()
        notice = state.notice.map {
            SharedStubs.SponsorNotice(
                names: $0.names, until: Date(timeIntervalSince1970: Double($0.until.toEpochMilliseconds()) / 1000), isForAccount: $0.isForAccount
            )
        }
    }
}

extension SharedStubs.CastBarUiState {
    init(_ state: Shared.CastBarUiState) {
        self.init()
        isVisible = state.visible
        tvName = state.tvName
        title = state.title
        isConnecting = state.connecting
        isReconnecting = state.reconnecting
        tabId = state.tabId
        entryId = state.entryId.map { Int($0.int32Value) }
    }
}

extension SharedStubs.CastPickerUiState {
    init(_ state: Shared.CastPickerUiState) {
        self.init()
        devices = state.devices.map { Device(id: $0.id, name: $0.name) }
        session = switch onEnum(of: state.cast) {
        case .idle: .idle
        case .connecting(let cast): .connecting(tvName: cast.tvName)
        case .connected(let cast): .connected(tvName: cast.tvName)
        case .reconnecting(let cast): .reconnecting(tvName: cast.tvName)
        case .error: .failed
        }
        connectsWithCode = state.connectsWithCode
        code = state.code
        codeRevision = Int(state.codeRevision)
        codeComplete = state.codeComplete
        codeError = state.codeError?.sameCase(in: SharedStubs.CastCodeError.self)
    }
}

extension SharedStubs.KeyChoice {
    init(_ choice: Shared.KeyChoice) {
        self.init(transpose: Int(choice.transpose), key: choice.key, chords: choice.chords, harderChords: choice.harderChords, capo: Int(choice.capo))
    }
}

extension SharedStubs.KeyChoices {
    init(_ keys: Shared.KeyChoices) {
        self.init(
            written: SharedStubs.KeyChoice(keys.written), current: SharedStubs.KeyChoice(keys.current),
            easier: keys.easier.map(SharedStubs.KeyChoice.init), every: keys.every.map(SharedStubs.KeyChoice.init)
        )
    }
}

extension SharedStubs.KeyCalculator {
    init(_ calculator: Shared.KeyCalculator) {
        func key(_ key: Shared.MusicalKey) -> SharedStubs.MusicalKey {
            SharedStubs.MusicalKey(note: key.note(useFlats: calculator.useFlats), isMinor: key.isMinor)
        }
        let chordsKeys = calculator.chordsKeys
        self.init(
            written: calculator.written.map(key),
            tabCapo: Int(calculator.tabCapo),
            transpose: Int(calculator.transpose),
            chords: calculator.chords,
            writtenChordsKey: calculator.writtenChordsKey.map(key),
            writtenChordsKeyWithCapo: calculator.writtenChordsKey.map { key($0.plus(halfSteps: calculator.tabCapo)) },
            chordsKeys: chordsKeys.map(key),
            isGuess: calculator.isGuess,
            isWrittenKeyWrong: calculator.isWrittenKeyWrong,
            shapes: key(calculator.shapes),
            fitsRelativeOfShapes: chordsKeys.first == calculator.shapes.relative,
            capoForOriginalKey: Int(calculator.capoForOriginalKey),
            keysByCapo: (0..<12).map { key(calculator.sounding(capo: Int32($0))) }
        )
    }
}

extension SharedStubs.TabUiState {
    init(_ state: Shared.TabUiState) {
        self.init()
        castAvailable = state.cast.available
        castRemote = state.cast.remote.map { SharedStubs.TabRemoteUiState($0) }
        // some TVs say 1 down as 11
        castRemote?.transpose = Int(state.castTranspose)
        castFollowsChords = state.castFollowsChords
        castAutoscrollRunning = state.castAutoscrollRunning
        loadingState = SharedStubs.LoadingState(state.loadingState)
        canReportLink = state.canReportLink
        isReloading = state.isReloading
        tab = state.tab.map(SharedStubs.Tab.init)
        content = state.content.map(SharedStubs.TabContentBlock.init)
        viewMode = state.viewMode.sameCase(in: SharedStubs.TabViewMode.self)
        availableViewModes = Set(state.availableViewModes.map { $0.sameCase(in: SharedStubs.TabViewMode.self) })
        hasChords = state.hasChords
        showsChords = state.showsChords
        transpose = Int(state.transpose)
        keys = state.keys.map(SharedStubs.KeyChoices.init)
        keyChoices = state.keyChoices.map(SharedStubs.KeyChoice.init)
        if state.hasNoEasierKey, let keys = state.keys { keysWithNoneEasier = keys.all.map(SharedStubs.KeyChoice.init) }
        keyCalculator = state.keyCalculator.map(SharedStubs.KeyCalculator.init)
        isFavorite = state.isFavorite
        isCopyFromPhone = state.isCopyFromPhone
        versionGroups = state.versionGroups.map {
            SharedStubs.VersionGroup(kind: $0.kind.sameCase(in: SharedStubs.NewTabKind.self), versions: $0.versions.map(SharedStubs.Tab.init))
        }
        versionMarks = state.versionMarks.mapValues {
            SharedStubs.VersionMarks(isOwn: $0.isOwn, isFavorite: $0.isFavorite, inPlaylist: $0.inPlaylist, hasNewResponse: $0.hasNewResponse)
        }
        playlist = state.playlist.map { playlist in
            SharedStubs.TabPlaylistUiState(
                title: playlist.title,
                nextEntryId: playlist.nextEntryId.map { Int($0.intValue) },
                previousEntryId: playlist.previousEntryId.map { Int($0.intValue) }
            )
        }
        myRating = state.myRating.map { Int($0.intValue) }
        canRate = state.canRate
        signInPrompt = state.signInFor.map { reason in
            switch reason {
            case .rate: "sign_in_prompt_rate"
            case .smartScroll: "smart_scroll_sign_in_prompt"
            case .syncNote: "sign_in_prompt_note"
            }
        }
        myNote = state.myNote
        noteState = state.noteState.sameCase(in: SharedStubs.NoteState.self)
        drafts = state.drafts.map(SharedStubs.DraftSummary.init)
        leftoverNote = state.leftoverNote
        canEditOwn = state.canEditOwn
        fixLimit = state.fixLimit.map { $0.sameCase(in: SharedStubs.FixLimit.self) }
        isOwnTab = state.isOwnTab
        isAdmin = state.isAdmin
        isSeenAsAdmin = state.isSeenAsAdmin
        isChangingStatus = state.isChangingStatus
        isTabDeleted = state.isTabDeleted
        ownFix = state.ownFix.map { $0.sameCase(in: SharedStubs.OwnFixStatus.self) }
        isReviewSlow = state.isReviewSlow
        reviewCard = state.reviewCard.map {
            SharedStubs.ReviewCardUiState(outcome: $0.outcome.sameCase(in: SharedStubs.ReviewOutcome.self), reason: $0.reason)
        }
        fontSizeSp = Double(state.fontSizeSp)
        fontStyle = state.fontStyle.sameCase(in: SharedStubs.FontStyle.self)
        fitSongOnPage = state.fitSongOnPage
        songTooLongToFit = state.songTooLongToFit
        songColumns = state.songColumns.sameCase(in: SharedStubs.SongColumns.self)
        compactSpacing = state.compactSpacing
        immersiveMode = state.immersiveMode.sameCase(in: SharedStubs.ImmersiveMode.self)
        pageTurnerMode = state.pageTurnerMode.sameCase(in: SharedStubs.PageTurnerMode.self)
        pageTurnerNeedsPro = state.pageTurnerNeedsPro

        var autoscroll = SharedStubs.AutoscrollUiState()
        autoscroll.paused = state.autoscroll.paused
        autoscroll.sliderPosition = Double(state.autoscroll.sliderPosition)
        autoscroll.mode = state.autoscroll.mode.sameCase(in: SharedStubs.AutoscrollMode.self)
        autoscroll.canFollowChords = state.autoscroll.canFollowChords
        autoscroll.followChordsNeedsSignIn = state.autoscroll.followChordsNeedsSignIn
        autoscroll.followStatus = state.autoscroll.followStatus.map { $0.sameCase(in: SharedStubs.ChordFollowStatus.self) }
        autoscroll.buttonOpacity = Double(state.autoscroll.buttonOpacity)
        autoscroll.delayMs = state.autoscroll.delayMs.map { Double($0.floatValue) }
        autoscroll.shownDelayMs = state.autoscroll.shownDelayMs.map { Double($0.floatValue) }
        self.autoscroll = autoscroll

        var chords = SharedStubs.TabChordsUiState()
        chords.instrument = state.chords.instrument.sameCase(in: SharedStubs.Instrument.self)
        chords.tuning = state.chords.tuning.map(SharedStubs.ChordTuning.init)
        chords.useFlats = state.chords.useFlats
        chords.chordNotation = state.chords.chordNotation.sameCase(in: SharedStubs.ChordNotation.self)
        chords.isPlus = state.chords.isPlus
        chords.proAvailable = state.chords.proAvailable
        chords.pinnedInPortrait = state.chords.pinnedInPortrait
        chords.pinnedInLandscape = state.chords.pinnedInLandscape
        chords.pinnedColumns = state.chords.pinnedColumns.map { Int($0.intValue) }
        chords.pinnedRows = state.chords.pinnedRows.map { Int($0.intValue) }
        chords.pinnedVariations = state.chords.pinnedVariations.map(SharedStubs.ChordVariation.init)
        chords.pinnedPianoChords = state.chords.pinnedPianoChords.map { SharedStubs.PianoChordVoicing($0, useFlats: state.chords.useFlats) }
        chords.instrumentOptions = state.chords.instrumentOptions.map { $0.sameCase(in: SharedStubs.Instrument.self) }
        chords.tuningOptions = state.chords.tuningOptions.map(SharedStubs.ChordTuning.init)
        var simplify = SharedStubs.SimplifyChordsUiState()
        simplify.level = Int(state.chords.simplify.level)
        simplify.customize = state.chords.simplify.customize
        // without Pro the options show what the level keeps, which is what applies, as on Android
        let profile = state.chords.simplify.isPlus ? state.chords.simplify.customProfile : Shared.ChordProfile.companion.forLevel(level: state.chords.simplify.level)
        simplify.kept = Set(profile.kept.map { $0.sameCase(in: SharedStubs.ChordQuality.self) })
        simplify.keepsBass = profile.keepBass
        simplify.keepsRepeats = !profile.removeRepeats
        simplify.isPlus = state.chords.simplify.isPlus
        simplify.proAvailable = state.chords.simplify.proAvailable
        simplify.notation = state.chords.simplify.notation.sameCase(in: SharedStubs.ChordNotation.self)
        simplify.isCustom = state.chords.simplify.isCustom
        simplify.active = state.chords.simplify.active
        simplify.showCustomize = state.chords.simplify.showCustomize
        chords.simplify = simplify
        self.chords = chords

        chordDetails = state.chordDetails.map { details in
            SharedStubs.ChordDetailsUiState(
                chord: details.chord,
                variations: details.variations.map(SharedStubs.ChordVariation.init),
                simplerChord: details.simplerChord,
                missingReported: details.missingReported,
                pianoVoicings: details.pianoVoicings.map { SharedStubs.PianoChordVoicing($0, useFlats: state.chords.useFlats) },
                loadingState: SharedStubs.LoadingState(details.loadingState),
                simplified: details.simplified.map { SharedStubs.SimplifiedChordUiState(simpler: $0.simpler, original: $0.original, showsOriginal: $0.showsOriginal) }
            )
        }
        playlistChecklist = SharedStubs.PlaylistChecklistUiState(state.playlistChecklist)
        tagChecklist = SharedStubs.TagChecklistUiState(state.tagChecklist)
        chordSequence = SharedStubs.ChordSequence(state.chordSequence)
        currentChord = state.currentChord.map(SharedStubs.ChordEvent.init)
        openPlaylistEntry = state.openPlaylistEntry.map { Int($0.int32Value) }
        calibration = state.calibration.map(SharedStubs.ChordCalibrationUiState.init)
        userMessage = state.userMessage.map(SharedStubs.UserMessage.init)
        wantsMicrophone = state.wantsMicrophone
        showRating = state.showRating
        sharesPrivateTab = state.sharesPrivateTab
        offersPrivateSharing = state.offersPrivateSharing
    }
}

extension SharedStubs.PlaylistUiState {
    init(_ state: Shared.PlaylistUiState) {
        self.init()
        title = state.title
        description = state.description_
        list = SharedStubs.SongListUiState(state.list)
        newResponseTabIds = state.newResponseTabIds
        tagsOfTabs = state.tagsOfTabs.mapValues { $0.map(SharedStubs.SongTag.init) }
        favoriteTabIds = state.favoriteTabIds
        isPlus = state.isPlus
        isCheckingPro = state.isCheckingPro
        shareLink = state.shareLink
        isUpdatingShare = state.isUpdatingShare
        shareError = state.shareError.map(SharedStubs.MessageKey.init)
        memberCount = Int(state.memberCount)
        inviteLink = state.inviteLink
        isCreatingInvite = state.isCreatingInvite
        people = state.people?.map(SharedStubs.SharingRules.Access.init)
        isLoadingPeople = state.isLoadingPeople
        peopleError = state.peopleError.map(SharedStubs.MessageKey.init)
        removingMembers = state.removingMembers
        confirmingRemoval = state.confirmingRemoval.map(SharedStubs.RemovePersonUiState.init)
        selection = SharedStubs.SongSelectionUiState(state.selection)
        userMessage = state.userMessage.map(SharedStubs.UserMessage.init)
        canShare = state.canShare
        canExport = state.canExport
        songExport = SharedStubs.PlaylistExportState(state.songExport)
    }
}
