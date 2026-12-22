package com.gbros.tabslite.data

import com.gbros.tabslite.ui.common.Message

/** Why something on the account screen failed */
data class AccountError(
    /** What to tell the user; [Message.AccountError]'s text takes [details] */
    val message: Message,
    /** What the platform or server said, which isn't always in the user's language; null if [message] says it all */
    val details: String? = null,
) {
    constructor(ex: Exception) : this(Message.AccountError, ex.message ?: ex.toString())
}
