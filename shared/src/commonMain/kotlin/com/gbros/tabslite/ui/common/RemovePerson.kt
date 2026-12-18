package com.gbros.tabslite.ui.common

import com.gbros.tabslite.data.sync.SharingRules

/**
 * Invite links that still work would let the removed person come back, so if there are any, the
 * user picks what happens to them ([InviteLinksChoice]).
 */
data class RemovePersonUiState(
    /** Who would be removed */
    val person: SharingRules.Access,
    /** Null until that's known */
    val hasLiveInvites: Boolean? = null,
    /** Checking for invite links failed (offline, say), so it can't go ahead */
    val checkFailed: Boolean = false,
    /** Whether the user has Pro, so they can replace the links with a new one ([InviteLinksChoice.Replace]) */
    val canMakeNewLink: Boolean = false,
)

/** What happens to the invite links that still work when someone is removed */
enum class InviteLinksChoice {
    Cancel,
    Replace,
    Keep,
}
