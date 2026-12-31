package com.gbros.tabslite.ui.common

import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.ProFeature
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.Screenshot
import com.gbros.tabslite.utilities.UserFeedback
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Sends the feedback the user wrote on a screen, tagged with [extraTags] besides the account's, and tells [showMessage]
 * whether it was sent; does nothing if [message] is blank. Sending blocks, so it runs on [ioDispatcher].
 */
internal fun CoroutineScope.launchFeedback(
    sender: FeedbackSender,
    account: AccountRepository,
    ioDispatcher: CoroutineDispatcher,
    message: String,
    email: String?,
    screenshot: Screenshot?,
    vararg extraTags: Pair<String, Any?>,
    showMessage: (UserMessage) -> Unit,
) {
    if (message.isBlank()) return
    val tags = UserFeedback.tags(signedIn = account.signedInUid.value != null, pro = account.isPlus.value, *extraTags)
    launch {
        account.onProFeatureInUse(ProFeature.PrioritySupport)
        val sent = withContext(ioDispatcher) { sender.send(UserFeedback(message, email, tags), screenshot) }
        showMessage(UserMessage(if (sent) Message.FeedbackSent else Message.FeedbackFailed))
    }
}
