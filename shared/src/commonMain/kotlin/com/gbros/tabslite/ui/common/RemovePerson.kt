package com.gbros.tabslite.ui.common

import com.gbros.tabslite.data.sync.SharingRules

/**
 * Asking before removing someone from a private tab or playlist, as the website's
 * `RemovePersonDialog`. Invite links that still work would let them come back, so if there are
 * any, the user picks what happens to them ([InviteLinksChoice]).
 *
 * @property person Who would be removed
 * @property hasLiveInvites Whether there are invite links that still work, or null until that's known
 * @property checkFailed Whether checking for invite links failed (offline, say), so it can't go ahead
 * @property canMakeNewLink Whether the user can make a new invite link to send instead (Pro)
 */
data class RemovePersonUiState(
    val person: SharingRules.Access,
    val hasLiveInvites: Boolean? = null,
    val checkFailed: Boolean = false,
    val canMakeNewLink: Boolean = false,
)

/**
 * What happens to the invite links that still work when someone is removed
 */
enum class InviteLinksChoice {
    /** Cancel them, so nobody else can join with them */
    Cancel,

    /** Cancel them and make a new link, to send to the people still to be invited (Pro) */
    Replace,

    /** Leave them working */
    Keep,
}
