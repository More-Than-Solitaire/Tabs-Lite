package com.gbros.tabslite.ui.common

import androidx.annotation.StringRes
import com.gbros.tabslite.R

/**
 * The string resource for this message; one with a `%s` placeholder is given its value as
 * [UserMessage.formatArgs] or [com.gbros.tabslite.LoadingState.Error.errorDetails].
 */
@StringRes
fun Message.stringRes(): Int = when (this) {
    Message.AddToPlaylistFailed -> R.string.message_add_to_playlist_failed
    Message.ChordFollowCalibrated -> R.string.message_chord_follow_calibrated
    Message.ChordFollowCalibrationNotBetter -> R.string.message_chord_follow_calibration_not_better
    Message.ChordFollowCalibrationTooShort -> R.string.message_chord_follow_calibration_too_short
    Message.ChordFollowMicrophoneError -> R.string.message_chord_follow_microphone_error
    Message.ChordFollowNeedsMicrophone -> R.string.message_chord_follow_needs_microphone
    Message.ChordFollowStruggling -> R.string.message_chord_follow_struggling
    Message.ChordFollowTapTip -> R.string.message_chord_follow_tap_tip
    Message.ChordLoadFailed -> R.string.message_chord_load_failed
    Message.ErrorCreatingSong -> R.string.message_error_creating_song
    Message.ExportFailed -> R.string.message_export_failed
    Message.ExportSuccess -> R.string.message_export_success
    Message.CastAppMissing -> R.string.message_cast_app_missing
    Message.CastFailed -> R.string.message_cast_failed
    Message.CastTabNotShown -> R.string.message_cast_tab_not_shown
    Message.CastTabTooLong -> R.string.message_cast_tab_too_long
    Message.FeedbackFailed -> R.string.message_feedback_failed
    Message.FeedbackSent -> R.string.message_feedback_sent
    Message.FixFailed -> R.string.message_fix_failed
    Message.ImportFailed -> R.string.message_import_failed
    Message.NoteFailed -> R.string.message_note_failed
    Message.PdfExportFailed -> R.string.message_pdf_export_failed
    Message.PdfExportSuccess -> R.string.message_pdf_export_success
    Message.BackupNewerVersion -> R.string.message_backup_newer_version
    Message.BackupSettingsNeedPro -> R.string.message_backup_settings_need_pro
    Message.PlaylistExportSuccess -> R.string.message_playlist_export_success
    Message.PlaylistImportDelayedInternetAccess -> R.string.message_playlist_import_delayed_internet_access
    Message.PlaylistImportEmptyFile -> R.string.message_playlist_import_empty_file
    Message.PlaylistImportExportUnexpectedError -> R.string.message_playlist_import_export_unexpected_error
    Message.PlaylistImportNotABackup -> R.string.message_playlist_import_not_a_backup
    Message.PlaylistImportNothingFound -> R.string.message_playlist_import_nothing_found
    Message.PlaylistImportPartialFailure -> R.string.message_playlist_import_partial_failure
    Message.PlaylistImportSuccess -> R.string.message_playlist_import_success
    Message.PlaylistImportUnreadable -> R.string.message_playlist_import_unreadable
    Message.PrefillingTabFailed -> R.string.message_prefilling_tab_failed
    Message.PrivateTabInSharedPlaylist -> R.string.message_private_tab_in_shared_playlist
    Message.RatingFailed -> R.string.message_rating_failed
    Message.SearchNoInternet -> R.string.message_search_no_internet
    Message.SearchTimeout -> R.string.message_search_timeout
    Message.SearchUnexpectedError -> R.string.message_search_unexpected_error
    Message.SongsAddedToFavorites -> R.string.message_songs_added_to_favorites
    Message.SongsAddedToPlaylist -> R.string.message_songs_added_to_playlist
    Message.SongsRemovedFromPlaylist -> R.string.message_songs_removed_from_playlist
    Message.PlaylistsChanged -> R.string.message_playlists_changed
    Message.PlaylistsChangeFailed -> R.string.message_playlists_change_failed
    Message.SavedSearchDeleted -> R.string.message_saved_search_deleted
    Message.SavedSearchesFull -> R.string.message_saved_searches_full
    Message.SearchSaved -> R.string.message_search_saved
    Message.SearchSaveFailed -> R.string.message_search_save_failed
    Message.StorageStillFull -> R.string.message_storage_still_full
    Message.TablatureDeleted -> R.string.message_tablature_deleted
    Message.TabAccessLost -> R.string.message_tab_access_lost
    Message.TabCreationFailed -> R.string.message_tab_creation_failed
    Message.TabCreationFailedMissingArguments -> R.string.message_tab_creation_failed_missing_arguments
    Message.TabNotPublished -> R.string.message_tab_not_published
    Message.TabDeleteFailed -> R.string.message_tab_delete_failed
    Message.TabLoadFromPlaylistUnexpectedError -> R.string.message_tab_load_from_playlist_unexpected_error
    Message.TabLoadNoInternet -> R.string.message_tab_load_no_internet
    Message.TabLoadUnexpectedError -> R.string.message_tab_load_unexpected_error
    Message.TabNotFound -> R.string.message_tab_not_found
    Message.TabNotOnTv -> R.string.message_tab_not_on_tv
    Message.TagsChanged -> R.string.message_tags_changed
    Message.TagsChangeFailed -> R.string.message_tags_change_failed
    Message.TagsFull -> R.string.message_tags_full
    Message.TabPlaylistEntryNotFound -> R.string.message_tab_playlist_entry_not_found
    Message.DraftDeleted -> R.string.message_draft_deleted
    Message.TabSentWithoutChanges -> R.string.message_tab_sent_without_changes
    Message.TabReloaded -> R.string.message_tab_reloaded
    Message.TabReloadedResetZoom -> R.string.message_tab_reloaded_reset_zoom
    Message.TabReloadedResetSpeed -> R.string.message_tab_reloaded_reset_speed
    Message.TabReloadedResetTranspose -> R.string.message_tab_reloaded_reset_transpose
    Message.TabReloadedResetZoomSpeed -> R.string.message_tab_reloaded_reset_zoom_speed
    Message.TabReloadedResetZoomTranspose -> R.string.message_tab_reloaded_reset_zoom_transpose
    Message.TabReloadedResetSpeedTranspose -> R.string.message_tab_reloaded_reset_speed_transpose
    Message.TabReloadedResetAll -> R.string.message_tab_reloaded_reset_all
    Message.TabDraftSaved -> R.string.message_tab_draft_saved
    Message.TabSaveFailed -> R.string.message_tab_save_failed
    Message.TabStatusChangeFailed -> R.string.message_tab_status_change_failed
    Message.TabUnavailableForLegalReasons -> R.string.message_tab_unavailable_for_legal_reasons
    Message.AccessRemoveFailed -> R.string.message_access_remove_failed
    Message.InviteExpired -> R.string.message_invite_expired
    Message.InviteFailed -> R.string.message_invite_failed
    Message.InviteNotShareable -> R.string.message_invite_not_shareable
    Message.InviteNotWorking -> R.string.message_invite_not_working
    Message.InviteProNeeded -> R.string.message_invite_pro_needed
    Message.JoinFailed -> R.string.message_join_failed
    Message.PeopleLoadFailed -> R.string.message_people_load_failed
    Message.PlaylistSharedWithLink -> R.string.message_playlist_shared_with_link
    Message.PlaylistSharedWithPeople -> R.string.message_playlist_shared_with_people
    Message.PlaylistNotShareable -> R.string.message_playlist_not_shareable
    Message.PlaylistSaveFailed -> R.string.message_playlist_save_failed
    Message.PlaylistShareFailed -> R.string.message_playlist_share_failed
    Message.PlaylistShareProNeeded -> R.string.message_playlist_share_pro_needed
    Message.PlaylistShareSignInNeeded -> R.string.message_playlist_share_sign_in_needed
    Message.PlaylistUnshareFailed -> R.string.message_playlist_unshare_failed
    Message.SharingNoInternet -> R.string.message_sharing_no_internet
    Message.SharingQueued -> R.string.message_sharing_queued
    Message.TabJoinToOpen -> R.string.message_tab_join_to_open
    Message.TuningDeleted -> R.string.message_tuning_deleted
    Message.PageTurnerProNeeded -> R.string.message_page_turner_pro_needed
    Message.VolumeKeysTip -> R.string.message_volume_keys_tip
    Message.AccountError -> R.string.account_error
    Message.AlreadySignedIn -> R.string.message_already_signed_in
    Message.GoogleSignInFailed -> R.string.message_google_sign_in_failed
    Message.GoogleSignInNoAccount -> R.string.message_google_sign_in_no_account
    Message.GoogleSignInUnavailable -> R.string.message_google_sign_in_unavailable
    Message.PasskeyAlreadyAdded -> R.string.message_passkey_already_added
    Message.PasskeyFailed -> R.string.message_passkey_failed
    Message.PasskeyNeedsScreenLock -> R.string.message_passkey_needs_screen_lock
    Message.PasskeyNotFound -> R.string.message_passkey_not_found
    Message.PasskeyNotWorking -> R.string.message_passkey_not_working
    Message.PasskeySignInAgain -> R.string.message_passkey_sign_in_again
    Message.PasskeyTooMany -> R.string.message_passkey_too_many
    Message.SignInLinkUsed -> R.string.message_sign_in_link_used
    Message.StorePurchaseFailed -> R.string.message_store_purchase_failed
    Message.StoreUnreachable -> R.string.message_store_unreachable
}
