package com.gbros.tabslite.scenarios

import com.gbros.tabslite.ui.common.Message
import com.gbros.tabslite.data.AccountRepository
import com.gbros.tabslite.data.ProPlan
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.StoreRestoreResult
import com.gbros.tabslite.testing.TestApp
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Signing in and out on the account screen, and getting, keeping and losing Tabs Lite Pro. */
@RunWith(RobolectricTestRunner::class)
class AccountTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    @Test
    fun aFreshInstallOffersSigningIn() = app.scenario {
        val state = newAccountScreen().state.shown()

        assertFalse(state.isSignedIn)
        assertFalse(state.isPlus)
        assertFalse(state.isBusy)
        assertFalse(state.needsEmailToFinishSignIn)
        assertFalse(state.hasUnlinkedPurchase)
        assertNull(state.error)
        assertEquals(AccountRepository.LinkState.Idle, state.linkState)
    }

    @Test
    fun signingInWithGoogleShowsTheAccount() = app.scenario {
        googleAccounts.account = "player@example.com"
        val screen = newAccountScreen()

        screen.signInWithGoogle()

        val state = screen.state.shown()
        assertTrue(state.isSignedIn)
        assertEquals("player@example.com", state.signedInEmail)
        assertTrue(state.signedInHere)
        assertFalse(state.isPlus)
        assertNull(state.error)
    }

    @Test
    fun aPasskeyAddedToTheAccountSignsInToIt() = app.scenario {
        signIn("player")
        val screen = newAccountScreen()
        assertEquals(emptyList<Any>(), screen.state.shown().passkeys)

        screen.addPasskey()
        assertEquals(listOf("Test Phone"), screen.state.shown().passkeys?.map { it.name })
        screen.addPasskey()
        assertEquals(Message.PasskeyAlreadyAdded, screen.state.shown().error)
        assertEquals(1, screen.state.shown().passkeys?.size)

        screen.signOut()
        assertFalse(screen.state.shown().isSignedIn)
        assertNull(screen.state.shown().passkeys)
        screen.signInWithPasskey()

        val state = screen.state.shown()
        assertEquals("player@example.com", state.signedInEmail)
        assertTrue(state.signedInHere)
        assertEquals(1, state.passkeys?.size)
        assertNull(state.error)
    }

    @Test
    fun addingAPasskeyWithoutAScreenLockSaysOneIsNeeded() = app.scenario {
        signIn("player")
        devicePasskeys.hasScreenLock = false
        val screen = newAccountScreen()

        screen.addPasskey()

        assertEquals(Message.PasskeyNeedsScreenLock, screen.state.shown().error)
        assertEquals(emptyList<Any>(), screen.state.shown().passkeys)
    }

    @Test
    fun aRemovedPasskeyNoLongerSignsIn() = app.scenario {
        signIn("player")
        accountServer.addPasskeyElsewhere("player", "laptop", "Laptop")
        val screen = newAccountScreen()
        screen.addPasskey()
        val (laptop, phone) = screen.state.shown().passkeys.orEmpty()
        assertEquals("Laptop", laptop.name)

        screen.removePasskey(phone.id)
        assertEquals(listOf(laptop), screen.state.shown().passkeys)
        screen.signOut()
        assertFalse(screen.state.shown().isSignedIn)
        screen.signInWithPasskey()

        assertFalse(screen.state.shown().isSignedIn)
        assertEquals(Message.PasskeyNotWorking, screen.state.shown().error)
    }

    @Test
    fun signingInWithoutAPasskeySaysSoAndClosingThePromptDoesnt() = app.scenario {
        val screen = newAccountScreen()

        screen.signInWithPasskey()
        assertEquals(Message.PasskeyNotFound, screen.state.shown().error)

        devicePasskeys.userCancels = true
        screen.signInWithPasskey()
        assertNull(screen.state.shown().error)
        assertFalse(screen.state.shown().isSignedIn)
    }

    @Test
    fun addingAPasskeyLongAfterSigningInAsksToSignInAgain() = app.scenario {
        signIn("player")
        accountServer.signInIsOld = true
        val screen = newAccountScreen()

        screen.addPasskey()

        assertEquals(Message.PasskeySignInAgain, screen.state.shown().error)
        assertEquals(emptyList<String>(), devicePasskeys.saved)
    }

    @Test
    fun passkeysThatCouldntLoadAreAllThereOnceOneIsAdded() = app.scenario {
        signIn("player")
        accountServer.addPasskeyElsewhere("player", "laptop", "Laptop")
        accountServer.unreachable = true
        val screen = newAccountScreen()
        assertTrue(screen.state.shown().passkeysFailed)

        accountServer.unreachable = false
        screen.addPasskey()

        assertEquals(listOf("Laptop", "Test Phone"), screen.state.shown().passkeys?.map { it.name })
        assertFalse(screen.state.shown().passkeysFailed)
    }

    @Test
    fun signingInAnotherWayIsntSignedInHere() = app.scenario {
        val screen = newAccountScreen()

        signIn("player")

        val state = screen.state.shown()
        assertTrue(state.isSignedIn)
        assertFalse(state.signedInHere)
    }

    @Test
    fun closingTheAccountPickerStaysSignedOut() = app.scenario {
        googleAccounts.userCancels = true
        val screen = newAccountScreen()

        screen.signInWithGoogle()

        val state = screen.state.shown()
        assertFalse(state.isSignedIn)
        assertNull(state.error)
    }

    @Test
    fun withoutAGoogleAccountSigningInExplainsWhy() = app.scenario {
        googleAccounts.account = null
        val screen = newAccountScreen()

        screen.signInWithGoogle()

        val state = screen.state.shown()
        assertFalse(state.isSignedIn)
        assertEquals(Message.GoogleSignInNoAccount, state.error)
    }

    @Test
    fun aFailedSignInWithAppleSaysSoUnlessItWasCancelled() = app.scenario {
        val screen = newAccountScreen()

        screen.failAppleSignIn(code = null)
        assertNull(screen.state.shown().error)

        screen.failAppleSignIn(code = "APPLE_1000")
        val state = screen.state.shown()
        assertEquals(Message.SignInFailed, state.error)
        assertFalse(state.isBusy)
        assertFalse(state.signedInHere)
    }

    @Test
    fun signingOutShowsSigningInAgain() = app.scenario {
        val screen = newAccountScreen()
        screen.signInWithGoogle()
        screen.state.shown()

        screen.signOut()

        val state = screen.state.shown()
        assertFalse(state.isSignedIn)
        assertNull(state.signedInEmail)
    }

    @Test
    fun anAccountWithCurrentProShowsProUntilItsEndDate() = app.scenario {
        val endsAt = nowMs + 30L * 24 * 60 * 60 * 1000
        accountServer.grantPro("pro-user", expiresAtMs = endsAt)

        signIn("pro-user")

        val state = newAccountScreen().state.shown()
        assertTrue(state.isPlus)
        assertEquals(endsAt, state.plusExpiresAt?.toEpochMilliseconds())
        assertTrue(newHome().state.shown().isPlus)
    }

    @Test
    fun anExpiredSubscriptionIsNotPro() = app.scenario {
        accountServer.grantPro("lapsed-user", expiresAtMs = System.currentTimeMillis() - 1000)

        signIn("lapsed-user")

        val state = newAccountScreen().state.shown()
        assertTrue(state.isSignedIn)
        assertFalse(state.isPlus)
        assertFalse(newHome().state.shown().isPlus)
    }

    @Test
    fun proEndsWhileTheAppIsOpen() = app.scenario {
        signInWithPro("pro-user")
        val screen = newAccountScreen()
        assertTrue(screen.state.shown().isPlus)

        losePro()

        assertFalse(screen.state.shown().isPlus)
        assertTrue(screen.state.shown().isSignedIn)
    }

    @Test
    fun proGrantedUntilADateEndsThenWhileTheAppIsOpen() = app.scenario {
        // a manual grant with an end date, which gets no write when it ends
        accountServer.grantPro("pro-user", expiresAtMs = nowMs + 60L * 60 * 1000)
        signIn("pro-user")
        val screen = newAccountScreen()
        assertTrue(screen.state.shown().isPlus)

        passMinutesWhileOpen(59)
        assertTrue(screen.state.shown().isPlus)

        passMinutesWhileOpen(2)
        assertFalse(screen.state.shown().isPlus)
        assertTrue(screen.state.shown().isSignedIn)
    }

    @Test
    fun proThatEndedWhileTheDeviceSleptEndsWhenTheAppComesBack() = app.scenario {
        accountServer.grantPro("pro-user", expiresAtMs = nowMs + 60L * 60 * 1000)
        signIn("pro-user")
        val screen = newAccountScreen()

        // asleep, the app's timers don't run
        passHours(2)
        settle()
        comeToForeground()

        assertFalse(screen.state.shown().isPlus)
    }

    @Test
    fun aSubscriptionRenewedALittleLateStaysPro() = app.scenario {
        accountServer.grantPro("pro-user", expiresAtMs = nowMs + 60L * 60 * 1000, source = "google_play")
        signIn("pro-user")
        val screen = newAccountScreen()
        val shown = mutableListOf<Boolean>()
        val watching = TestScope(dispatcher).launch { screen.state.collect { shown += it.isPlus } }

        // Play renews it a few minutes after it ended
        passMinutesWhileOpen(63)
        accountServer.grantPro("pro-user", expiresAtMs = nowMs + 30L * 24 * 60 * 60 * 1000, source = "google_play")
        settle()

        assertTrue(screen.state.shown().isPlus)
        assertFalse("Pro went off while the renewal was on its way: $shown", false in shown)
        watching.cancel()
    }

    @Test
    fun aSubscriptionThatIsntRenewedEnds() = app.scenario {
        accountServer.grantPro("pro-user", expiresAtMs = nowMs + 60L * 60 * 1000, source = "google_play")
        signIn("pro-user")
        val screen = newAccountScreen()

        passMinutesWhileOpen(60 + 11)

        assertFalse(screen.state.shown().isPlus)
    }

    @Test
    fun signingOutEndsPro() = app.scenario {
        signInWithPro("pro-user")
        val screen = newAccountScreen()
        assertTrue(screen.state.shown().isPlus)

        screen.signOut()

        assertFalse(screen.state.shown().isPlus)
        assertFalse(newHome().state.shown().isPlus)
    }

    @Test
    fun theStoresPriceIsShown() = app.scenario {
        val state = newAccountScreen().state.shown()
        assertEquals("$9.99", state.plusPrice)
        assertEquals("$1.99", state.plusMonthlyPrice)
    }

    @Test
    fun aStoreWithoutTheMonthlyPlanStillSellsTheYearlyOne() = app.scenario {
        playStore.stopSellingMonthly()

        val state = newAccountScreen().state.shown()
        assertEquals("$9.99", state.plusPrice)
        assertNull(state.plusMonthlyPrice)
    }

    @Test
    fun payingMonthlyGivesTheAccountPro() = app.scenario {
        signIn("buyer")
        val screen = newAccountScreen()

        screen.subscribe(ProPlan.Monthly)

        assertTrue(screen.state.shown().isPlus)
        assertEquals(listOf("tabslite_plus_monthly"), accountServer.linkedPlayProductIds)
        assertEquals("tabslite_plus_monthly", screen.state.shown().playProductId)
    }

    @Test
    fun withoutTheStoreProIsBoughtOnTheWebsite() = app.scenario {
        playStore.uninstall()

        val state = newAccountScreen().state.shown()
        assertNull(state.plusPrice)
        assertTrue(state.offersWebPurchase)
    }

    @Test
    fun anAppWithoutAStoreDoesntPointToTheWebsite() = app.scenario {
        playStore.neverSellsPro()

        val state = newAccountScreen().state.shown()
        assertTrue(state.proNotSoldHere)
        assertFalse(state.offersWebPurchase)
    }

    @Test
    fun aStoreThatCantSellProDoesntPointToTheWebsite() = app.scenario {
        playStore.stopSelling()

        val state = newAccountScreen().state.shown()
        assertNull(state.plusPrice)
        assertFalse(state.offersWebPurchase)
    }

    @Test
    fun buyingProGivesTheAccountPro() = app.scenario {
        signIn("buyer")
        val screen = newAccountScreen()
        assertFalse(screen.state.shown().isPlus)

        screen.subscribe()

        val state = screen.state.shown()
        assertTrue(state.isPlus)
        assertTrue(state.hasPlaySubscription)
        assertEquals(AccountRepository.LinkState.Linked, state.linkState)
        assertFalse(state.hasUnlinkedPurchase)
        assertNotNull(state.plusExpiresAt)
    }

    @Test
    fun closingThePurchaseSheetDoesntGivePro() = app.scenario {
        playStore.userCancels = true
        signIn("buyer")
        val screen = newAccountScreen()

        screen.subscribe()

        val state = screen.state.shown()
        assertFalse(state.isPlus)
        assertFalse(state.purchaseFailed)
        assertEquals(AccountRepository.LinkState.Idle, state.linkState)
    }

    @Test
    fun aFailedPurchaseIsShownWithoutPointingToTheWebsite() = app.scenario {
        playStore.purchasesFail = true
        signIn("buyer")
        val screen = newAccountScreen()

        screen.subscribe()

        val state = screen.state.shown()
        assertFalse(state.isPlus)
        assertTrue(state.purchaseFailed)
        assertFalse(state.offersWebPurchase)
    }

    @Test
    fun anAppStorePurchaseIsLinkedAsOne() = app.scenario {
        playStore.alreadyBought("signed-transaction", ProPurchases.Store.AppStore)
        val screen = newAccountScreen()

        signIn("buyer")

        val state = screen.state.shown()
        assertTrue(state.isPlus)
        assertTrue(state.hasAppStoreSubscription)
        assertFalse(state.hasPlaySubscription)
    }

    @Test
    fun aPurchaseMadeBeforeSigningInIsLinkedOnSignIn() = app.scenario {
        playStore.alreadyBought("earlier-purchase")
        val screen = newAccountScreen()
        assertTrue(screen.state.shown().hasUnlinkedPurchase)

        signIn("buyer")

        val state = screen.state.shown()
        assertTrue(state.isPlus)
        assertEquals(AccountRepository.LinkState.Linked, state.linkState)
    }

    @Test
    fun aPurchaseLinkedToAnotherAccountIsntMoved() = app.scenario {
        accountServer.linkedPurchase("earlier-purchase", uid = "someone-else")
        playStore.alreadyBought("earlier-purchase")

        signIn("buyer")

        val state = newAccountScreen().state.shown()
        assertFalse(state.isPlus)
        assertEquals(AccountRepository.LinkState.BelongsToAnotherAccount, state.linkState)
    }

    @Test
    fun aPurchaseMadeFromAnotherAccountIsntLinked() = app.scenario {
        accountServer.boughtBy("earlier-purchase", uid = "someone-else")
        playStore.alreadyBought("earlier-purchase")

        signIn("buyer")

        val state = newAccountScreen().state.shown()
        assertFalse(state.isPlus)
        assertEquals(AccountRepository.LinkState.BelongsToAnotherAccount, state.linkState)
    }

    @Test
    fun leavingWhileTheAccountIsDeletedStillSignsOut() = app.scenario {
        signIn("player")
        val screen = newAccountScreen()
        screen.state.shown()

        screen.deleteAccount()
        dispatcher.scheduler.runCurrent()
        assertTrue("player" in accountServer.deletedAccounts)
        close(screen)
        settle()

        assertFalse(newAccountScreen().state.shown().isSignedIn)
    }

    @Test
    fun aDeletedAccountDoesntGetThisDevicesPlaylistsOrPurchaseAgain() = app.scenario {
        accountServer.linkedPurchase("purchase", uid = "player")
        playStore.alreadyBought("purchase")
        signInWithPro("player")
        newHome().createPlaylist("Road trip")
        settle()
        assertEquals(setOf("Road trip"), remotePlaylists.playlistTitles("player"))

        newAccountScreen().deleteAccount()
        dispatcher.scheduler.runCurrent()
        // the server deletes the playlists before the entitlement that allows writing them
        remotePlaylists.loseDocument("player", "Road trip")
        settle()

        assertEquals(emptySet<String>(), remotePlaylists.playlistTitles("player"))
        assertFalse(accountServer.hasPro("player"))
        assertFalse(newAccountScreen().state.shown().isSignedIn)
        assertEquals(listOf("Road trip"), newHome().state.shown().playlists.map { it.title })
    }

    @Test
    fun syncCarriesOnWhenDeletingTheAccountFails() = app.scenario {
        signInWithPro("player")
        accountServer.unreachable = true
        newAccountScreen().deleteAccount()
        settle()
        accountServer.unreachable = false

        newHome().createPlaylist("Road trip")
        settle()

        assertEquals(setOf("Road trip"), remotePlaylists.playlistTitles("player"))
    }

    @Test
    fun restoringFindsAnEarlierPurchase() = app.scenario {
        playStore.earlierPurchase = ProPurchases.Purchase("signed-transaction", ProPurchases.Store.AppStore)
        val screen = newAccountScreen()
        signIn("buyer")
        assertFalse(screen.state.shown().isPlus)

        screen.restorePurchases()

        val state = screen.state.shown()
        assertTrue(state.isPlus)
        assertFalse(state.nothingToRestore)
        assertFalse(state.isBusy)
    }

    @Test
    fun restoringSaysWhenThereIsNothingToRestore() = app.scenario {
        val screen = newAccountScreen()
        signIn("buyer")

        screen.restorePurchases()
        assertTrue(screen.state.shown().nothingToRestore)

        screen.dismissError()
        assertFalse(screen.state.shown().nothingToRestore)
    }

    @Test
    fun closingTheStoresSignInWhileRestoringSaysNothing() = app.scenario {
        playStore.restoreResult = StoreRestoreResult.Cancelled
        val screen = newAccountScreen()

        screen.restorePurchases()

        val state = screen.state.shown()
        assertFalse(state.nothingToRestore)
        assertNull(state.error)
    }
}
