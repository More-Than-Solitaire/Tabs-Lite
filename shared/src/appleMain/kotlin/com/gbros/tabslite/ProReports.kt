package com.gbros.tabslite

import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.ProFeature

/** What the Apple apps' views tell the usage metrics about Pro themselves, where no ViewModel hears of it; nothing with `-fakes` */
object ProReports {
    /** The account that offers and uses of Pro are recorded for, or null to record nothing */
    internal var account: AccountRepository? = null

    /** An alert or view says that something needs Pro, in the message with the key [message]; [inTuner] if it's one of the tuner's */
    fun promptShown(message: String, inTuner: Boolean) {
        ProFeature.ofMessage(message, inTuner)?.let { account?.onProPromptShown(it) }
    }

    /** A page turner turned the page or started autoscroll, or the keyboard moved to another song in the playlist */
    fun pageTurnerUsed() {
        account?.onProFeatureInUse(ProFeature.PageTurner)
    }
}
