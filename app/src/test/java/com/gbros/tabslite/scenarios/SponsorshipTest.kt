package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.OwnSponsorship
import com.gbros.tabslite.data.PageTurnerMode
import com.gbros.tabslite.data.SponsorPlan
import com.gbros.tabslite.data.SponsorshipRepository.LinkState
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Pro that someone sponsors for everyone: the notice about who does, and sponsoring it through the store. */
@RunWith(RobolectricTestRunner::class)
class SponsorshipTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** The end of the sponsorships in these tests, on the app's clock */
    private val endsAt = app.nowMs + 200 * DAY_MS

    /** Choose something only Pro has, and return the notice it brings up, or null */
    private fun TestApp.useProFeature() = run {
        newAdvancedSettings().setPageTurnerMode(PageTurnerMode.PageDown)
        settle()
        sponsorships.notice.value
    }

    /** "Sam" sponsors Pro as [id], with their name approved */
    private fun TestApp.sponsoredBySam(id: String = "s1") {
        accountServer.sponsorPro(id, endsAt)
        accountServer.approveSponsor(id, "Sam")
    }

    @Test
    fun everyAccountHasProAndTheFirstProFeatureSaysWhoFrom() = app.scenario {
        sponsoredBySam()
        signIn("player")

        assertTrue(newHome().state.shown().isPlus)
        assertNull(sponsorships.notice.value)

        val notice = useProFeature()
        assertEquals(listOf("Sam"), notice?.names)
        assertEquals(endsAt, notice?.until?.toEpochMilliseconds())
        assertEquals(1, metrics.named("sponsor.notice_shown").size)

        thankSponsors()
        assertNull(sponsorships.notice.value)
        assertEquals(setOf("player"), accountServer.thanks["s1"])
        assertNull(useProFeature())
    }

    @Test
    fun dismissingItDoesntThankAnyoneAndIsRemembered() = app.scenario {
        sponsoredBySam()
        signIn("player")
        assertNotNull(useProFeature())

        dismissSponsorNotice()

        assertTrue(accountServer.thanks.isEmpty())
        assertNull(useProFeature())
        // nor after a restart
        restart()
        assertNull(useProFeature())
    }

    @Test
    fun nothingShowsUntilTheNameIsApproved() = app.scenario {
        accountServer.sponsorPro("s1", endsAt)
        signIn("player")

        assertTrue(newHome().state.shown().isPlus)
        assertNull(useProFeature())

        accountServer.approveSponsor("s1", "Sam")
        passHours(7)  // who sponsors Pro is read again every few hours
        assertEquals(listOf("Sam"), useProFeature()?.names)
    }

    @Test
    fun aSecondSponsorShowsItAgainWithBothNames() = app.scenario {
        sponsoredBySam()
        signIn("player")
        useProFeature()
        thankSponsors()

        val laterEnd = endsAt + 30 * DAY_MS
        accountServer.sponsorPro("s2", laterEnd)
        passHours(7)
        assertNull(useProFeature())

        accountServer.approveSponsor("s2", "Kim")
        passHours(7)
        val notice = useProFeature()
        assertEquals(setOf("Sam", "Kim"), notice?.names?.toSet())
        assertEquals(laterEnd, notice?.until?.toEpochMilliseconds())
        thankSponsors()
        assertEquals(setOf("player"), accountServer.thanks["s2"])
    }

    @Test
    fun aRenewalDoesntShowItAgain() = app.scenario {
        accountServer.sponsorPro("s1", endsAt, renews = true)
        accountServer.approveSponsor("s1", "Sam")
        signIn("player")
        assertNotNull(useProFeature())
        thankSponsors()

        accountServer.sponsorPro("s1", endsAt + 365 * DAY_MS, renews = true)
        passHours(7)

        assertNull(useProFeature())
    }

    @Test
    fun subscribersAndSponsorsDontSeeIt() = app.scenario {
        accountServer.grantPro("subscriber", source = "google_play")
        sponsoredBySam()
        signIn("subscriber")
        assertNull(useProFeature())

        signIn("sponsor-s1")
        assertTrue(newHome().state.shown().isPlus)
        assertNull(useProFeature())
    }

    @Test
    fun someoneWhoseOwnSubscriptionEndedSeesIt() = app.scenario {
        accountServer.grantPro("lapsed", expiresAtMs = nowMs - DAY_MS, source = "google_play")
        sponsoredBySam()
        signIn("lapsed")

        assertEquals(listOf("Sam"), useProFeature()?.names)
    }

    @Test
    fun proSponsoredForOneAccountSaysWhoItsFromWhenTheAppOpens() = app.scenario {
        signIn("player")
        assertNull(sponsorships.notice.value)

        // the name is in the entitlement, so nothing needs to be read for it
        val reads = accountServer.sponsorshipReads
        restart(whileClosed = { accountServer.sponsorAccount("player", "a1", endsAt) })
        assertTrue(newHome().state.shown().isPlus)
        val notice = sponsorships.notice.value
        assertEquals(listOf("Tabs Lite staff"), notice?.names)
        assertEquals(endsAt, notice?.until?.toEpochMilliseconds())
        assertTrue(notice?.isForAccount == true)
        assertEquals(reads, accountServer.sponsorshipReads)

        thankSponsors()
        assertEquals(setOf("a1"), accountServer.accountThanks["player"])
        assertTrue(accountServer.thanks.isEmpty())
        restart()
        assertNull(sponsorships.notice.value)
        assertNull(useProFeature())

        // sponsored again later
        accountServer.sponsorAccount("player", "a2", endsAt + DAY_MS)
        settle()
        assertNotNull(sponsorships.notice.value)
        assertEquals(2, metrics.named("sponsor.notice_shown").size)

        // it was for that account only
        signIn("other")
        assertNull(sponsorships.notice.value)
    }

    @Test
    fun anAccountSponsoredBothWaysSeesItsOwnSponsorFirst() = app.scenario {
        accountServer.sponsorAccount("player", "a1", endsAt + DAY_MS)
        sponsoredBySam()
        signIn("player")

        assertEquals(listOf("Tabs Lite staff"), sponsorships.notice.value?.names)
        dismissSponsorNotice()
        assertNull(sponsorships.notice.value)
        val second = useProFeature()
        assertEquals(listOf("Sam"), second?.names)
        assertFalse(second?.isForAccount == true)

        val state = newAccountScreen().state.shown()
        assertEquals(listOf("Tabs Lite staff"), state.proSponsors)
        assertTrue(state.isProSponsoredForAccount)
        assertEquals(endsAt + DAY_MS, state.proSponsoredUntil?.toEpochMilliseconds())
    }

    @Test
    fun proSponsoredForOneAccountIsQuietWithoutANameOrWithTheirOwnPro() = app.scenario {
        accountServer.sponsorAccount("player", "a1", endsAt, name = null)
        signIn("player")
        assertNull(useProFeature())
        val state = newAccountScreen().state.shown()
        assertTrue(state.isProSponsoredForAccount)
        assertTrue(state.proSponsors.isEmpty())

        accountServer.grantPro("subscriber", source = "google_play")
        accountServer.sponsorAccount("subscriber", "a2", endsAt)
        signIn("subscriber")
        assertNull(useProFeature())
        assertNull(newAccountScreen().state.shown().proSponsoredUntil)
    }

    @Test
    fun offlineItWaitsForAnotherTime() = app.scenario {
        sponsoredBySam()
        signIn("player")
        restart(whileClosed = { accountServer.unreachable = true })
        assertTrue(newHome().state.shown().isPlus)
        assertNull(useProFeature())

        accountServer.unreachable = false
        passHours(1)
        assertNotNull(useProFeature())
    }

    @Test
    fun signedOutThereIsNoProAndNoNotice() = app.scenario {
        sponsoredBySam()

        val state = newAccountScreen().state.shown()

        assertFalse(state.isPlus)
        assertEquals(endsAt, state.proSponsoredUntil?.toEpochMilliseconds())
        assertNull(useProFeature())
        // the notice doesn't outlast its account either
        signIn("player")
        assertNotNull(useProFeature())
        signIn(null)
        assertNull(sponsorships.notice.value)
    }

    @Test
    fun whoSponsorsProIsReadRarely() = app.scenario {
        accountServer.sponsorPro("s1", endsAt)
        signIn("player")
        val reads = accountServer.sponsorshipReads

        repeat(20) { useProFeature() }

        assertEquals(reads, accountServer.sponsorshipReads)
    }

    @Test
    fun theAccountScreenSaysWhoSponsorsPro() = app.scenario {
        sponsoredBySam()
        signIn("player")

        val state = newAccountScreen().state.shown()

        assertEquals(listOf("Sam"), state.proSponsors)
        assertEquals(endsAt, state.proSponsoredUntil?.toEpochMilliseconds())
        assertFalse(state.canSponsorPro)  // the store doesn't sell it (yet)

        accountServer.grantPro("subscriber", source = "google_play")
        signIn("subscriber")
        assertNull(newAccountScreen().state.shown().proSponsoredUntil)
    }

    @Test
    fun sponsoringOnceGivesEveryoneProAndCanBeDoneAgain() = app.scenario {
        playStore.sellSponsorships()
        signIn("sponsor")
        assertTrue(newAccountScreen().state.shown().canSponsorPro)
        val screen = newSponsorScreen()
        assertEquals(SponsorPlan.Once, screen.state.shown().plan)
        assertFalse(screen.state.shown().isReadyToBuy)

        screen.typeName("spam.com")
        assertTrue(screen.state.shown().isNameUnusable)
        assertFalse(screen.state.shown().isReadyToBuy)
        screen.typeName(" Sam ")
        assertTrue(screen.state.shown().isReadyToBuy)
        screen.buy()

        val state = screen.state.shown()
        assertEquals(LinkState.Linked, state.linkState)
        assertEquals(listOf("tabslite_sponsor_once" to "Sam"), accountServer.linkedSponsorships)
        assertEquals(OwnSponsorship.NameStatus.Waiting, state.own.single().nameStatus)
        assertTrue(state.canBuy)
        signIn("player")
        assertTrue(newHome().state.shown().isPlus)
    }

    @Test
    fun aYearlySponsorshipIsLinkedOnceAndNotSoldTwice() = app.scenario {
        playStore.sellSponsorships()
        signIn("sponsor")
        val screen = newSponsorScreen()
        screen.typeName("Sam")
        screen.choosePlan(SponsorPlan.Yearly)
        screen.state.shown()
        screen.buy()

        val state = screen.state.shown()
        assertTrue(state.own.single().renews)
        assertFalse(state.canBuy)
        // the store still lists the subscription each time the app starts
        restart()
        assertEquals(1, accountServer.linkedSponsorships.size)
    }

    @Test
    fun aPaymentMadeLaterKeepsItsNameAcrossARestart() = app.scenario {
        playStore.sellSponsorships()
        playStore.paysInAShop = true
        signIn("sponsor")
        val screen = newSponsorScreen()
        screen.typeName("Sam")
        screen.state.shown()
        screen.buy()
        assertTrue(screen.state.shown().isPaymentPending)
        assertTrue(accountServer.linkedSponsorships.isEmpty())

        restart()
        playStore.paymentArrives()
        settle()

        assertEquals(listOf("tabslite_sponsor_once" to "Sam"), accountServer.linkedSponsorships.distinct())
    }

    @Test
    fun aPurchaseThatCouldntBeLinkedIsTriedAgain() = app.scenario {
        playStore.sellSponsorships()
        signIn("sponsor")
        val screen = newSponsorScreen()
        screen.typeName("Sam")
        screen.state.shown()
        accountServer.unreachable = true
        screen.buy()
        assertEquals(LinkState.Failed, screen.state.shown().linkState)

        accountServer.unreachable = false
        screen.retryLink()

        assertEquals(LinkState.Linked, screen.state.shown().linkState)
        assertEquals("Sam", accountServer.linkedSponsorships.single().second)
    }

    @Test
    fun cancelledAndFailedPurchasesLinkNothing() = app.scenario {
        playStore.sellSponsorships()
        signIn("sponsor")
        val screen = newSponsorScreen()
        screen.typeName("Sam")
        screen.state.shown()

        playStore.userCancels = true
        screen.buy()
        assertFalse(screen.state.shown().purchaseFailed)

        playStore.userCancels = false
        playStore.purchasesFail = true
        screen.buy()
        assertTrue(screen.state.shown().purchaseFailed)
        assertTrue(accountServer.linkedSponsorships.isEmpty())
    }

    private companion object {
        /** A day, in ms */
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}
