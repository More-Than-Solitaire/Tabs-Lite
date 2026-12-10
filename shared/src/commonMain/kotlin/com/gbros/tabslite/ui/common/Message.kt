package com.gbros.tabslite.ui.common

/**
 * What a ViewModel tells the user, in a [UserMessage] or a [com.gbros.tabslite.LoadingState.Error]. It holds no
 * platform types: each platform's UI turns it into text. On Android, [stringRes] gives the string resource named
 * [key], so Crowdin's translations still apply; other platforms can look the text up by [key].
 *
 * @param key The name of the message's Android string resource
 */
enum class Message(val key: String) {
    ArtistNameNotFound("message_artist_name_not_found"),
    ChordFollowMicrophoneError("message_chord_follow_microphone_error"),
    ChordFollowNeedsMicrophone("message_chord_follow_needs_microphone"),
    ErrorCreatingArtist("message_error_creating_artist"),
    ErrorCreatingSong("message_error_creating_song"),
    ErrorFetchingArtistId("message_error_fetching_artist_id"),
    ExportFailed("message_export_failed"),
    ExportSuccess("message_export_success"),
    FeedbackSent("message_feedback_sent"),
    FixFailed("message_fix_failed"),
    ImportFailed("message_import_failed"),
    NoteFailed("message_note_failed"),
    PdfExportFailed("message_pdf_export_failed"),
    PdfExportSuccess("message_pdf_export_success"),
    PlaylistExportSuccess("message_playlist_export_success"),
    PlaylistImportDelayedInternetAccess("message_playlist_import_delayed_internet_access"),
    PlaylistImportEmptyFile("message_playlist_import_empty_file"),
    PlaylistImportExportUnexpectedError("message_playlist_import_export_unexpected_error"),
    PlaylistImportNotABackup("message_playlist_import_not_a_backup"),
    PlaylistImportNothingFound("message_playlist_import_nothing_found"),
    PlaylistImportPartialFailure("message_playlist_import_partial_failure"),
    PlaylistImportSuccess("message_playlist_import_success"),
    PlaylistImportUnreadable("message_playlist_import_unreadable"),
    PrefillingTabFailed("message_prefilling_tab_failed"),
    PrivateTabInSharedPlaylist("message_private_tab_in_shared_playlist"),
    RatingFailed("message_rating_failed"),
    SearchNoInternet("message_search_no_internet"),
    SearchTimeout("message_search_timeout"),
    SearchUnexpectedError("message_search_unexpected_error"),
    SongsAddedToPlaylist("message_songs_added_to_playlist"),
    StorageStillFull("message_storage_still_full"),
    TabAccessLost("message_tab_access_lost"),
    TabCreationFailed("message_tab_creation_failed"),
    TabCreationFailedMissingArguments("message_tab_creation_failed_missing_arguments"),
    TabLoadFromPlaylistUnexpectedError("message_tab_load_from_playlist_unexpected_error"),
    TabLoadNoInternet("message_tab_load_no_internet"),
    TabLoadUnexpectedError("message_tab_load_unexpected_error"),
    TabNotFound("message_tab_not_found"),
    TabPlaylistEntryNotFound("message_tab_playlist_entry_not_found"),
    TabSaveFailed("message_tab_save_failed"),
    TabStatusChangeFailed("message_tab_status_change_failed"),
    TabUnavailableForLegalReasons("message_tab_unavailable_for_legal_reasons"),
}
