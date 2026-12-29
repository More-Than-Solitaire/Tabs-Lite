package com.gbros.tabslite.scenarios

import androidx.lifecycle.SavedStateHandle
import com.gbros.tabslite.data.TvApproval
import com.gbros.tabslite.data.TvSignIn
import com.gbros.tabslite.data.TvSignInState
import com.gbros.tabslite.testing.TestApp
import com.gbros.tabslite.ui.account.AccountViewModel
import com.gbros.tabslite.ui.account.TvApprovalViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Signing in on a TV with the code it shows, and approving it on another device */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class TvSignInTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Every TV sign-in state the TV's account screen has shown, in order. */
    private val statesShown = mutableListOf<TvSignInState>()

    /** The TV's account screen, for as long as the returned job runs */
    private fun TestApp.showOnTv(): Pair<AccountViewModel, Job> {
        val viewModel = AccountViewModel(account, sponsorships, feedback = { _, _ -> true })
        val job = TestScope(dispatcher).launch { viewModel.tvSignIn.collect { statesShown += it } }
        pass(seconds = 1)
        return viewModel to job
    }

    /** Lets [seconds] of the app's time pass, running what's due. */
    private fun TestApp.pass(seconds: Long) {
        dispatcher.scheduler.advanceTimeBy(seconds * 1000)
        dispatcher.scheduler.runCurrent()
    }

    @Test
    fun aTvSignsInOnceItsCodeIsApprovedElsewhere() = app.scenario {
        val (_, screen) = showOnTv()
        val code = accountServer.tvCodes.single()
        assertEquals(TvSignInState.ShowCode(code), statesShown.last())
        assertNull(account.currentUser.value)

        accountServer.approveTvElsewhere(code, uid = "pro-user")
        pass(seconds = 6)

        assertEquals("pro-user", account.currentUser.value?.uid)
        screen.cancel()
    }

    @Test
    fun aTvShowsANewCodeWhenOneRunsOutButNotForever() = app.scenario {
        val (viewModel, screen) = showOnTv()
        pass(seconds = 601)
        assertEquals(2, accountServer.tvCodes.size)

        pass(seconds = 3600)
        assertEquals(3, accountServer.tvCodes.size)
        assertEquals(TvSignInState.Paused, statesShown.last())

        viewModel.onNewTvCode()
        pass(seconds = 1)
        assertEquals(TvSignInState.ShowCode(accountServer.tvCodes.last()), statesShown.last())
        assertEquals(4, accountServer.tvCodes.size)
        screen.cancel()
    }

    @Test
    fun aTvAsksForNothingOnceItsScreenCloses() = app.scenario {
        val (_, screen) = showOnTv()
        screen.cancel()
        pass(seconds = 3600)
        assertEquals(1, accountServer.tvCodes.size)
    }

    @Test
    fun aTvWithoutInternetKeepsTryingAndKeepsAnApproval() = app.scenario {
        accountServer.unreachable = true
        val (_, screen) = showOnTv()
        assertEquals(TvSignInState.Offline, statesShown.last())

        accountServer.unreachable = false
        pass(seconds = 11)
        val code = accountServer.tvCodes.single()

        // approved while the TV can't ask
        accountServer.unreachable = true
        accountServer.approveTvElsewhere(code, uid = "pro-user")
        pass(seconds = 30)
        assertNull(account.currentUser.value)
        accountServer.unreachable = false
        pass(seconds = 6)
        assertEquals("pro-user", account.currentUser.value?.uid)
        screen.cancel()
    }

    /** Opens and closes the TV's account screen; returns the code it was given. */
    private fun TestApp.waitingTv(): String {
        val (_, screen) = showOnTv()
        screen.cancel()
        return accountServer.tvCodes.last()
    }

    @Test
    fun openingTheLinkDoesntApproveByItself() = app.scenario {
        val code = waitingTv()
        signIn("me")
        val phone = TvApprovalViewModel(account, linkCode = code)
        settle()
        assertEquals(code, phone.state.shown().code)
        assertTrue(phone.state.shown().canApprove)
        assertNull(phone.state.shown().result)

        phone.approve()
        settle()
        assertEquals(TvApproval.Approved, phone.state.shown().result)
        assertFalse(phone.state.shown().canApprove)
    }

    @Test
    fun aCodeCanBeTypedAsItsShown() = app.scenario {
        val code = waitingTv()
        signIn("me")
        val phone = TvApprovalViewModel(account, linkCode = null)
        phone.onCodeChange(TvSignIn.formatCode(code).lowercase() + " ")
        phone.approve()
        settle()
        assertEquals(TvApproval.Approved, phone.state.shown().result)
    }

    @Test
    fun anEditedCodeIsStillTheOneApprovedAfterTheProcessWasStopped() = app.scenario {
        val code = waitingTv()
        signIn("me")
        val saved = SavedStateHandle()
        TvApprovalViewModel(account, linkCode = "ZZZZZZZZ", savedState = saved).onCodeChange(code)

        val restored = TvApprovalViewModel(account, linkCode = "ZZZZZZZZ", savedState = saved)
        assertEquals(code, restored.state.shown().code)
    }

    @Test
    fun aWrongOrUsedCodeSaysSo() = app.scenario {
        val code = waitingTv()
        signIn("me")
        val phone = TvApprovalViewModel(account, linkCode = "ZZZZZZZZ")
        phone.approve()
        settle()
        assertEquals(TvApproval.WrongCode, phone.state.shown().result)

        accountServer.approveTvElsewhere(code, uid = "someone")
        phone.onCodeChange(code)
        assertNull(phone.state.shown().result)
        phone.approve()
        settle()
        assertEquals(TvApproval.AlreadyApproved, phone.state.shown().result)
    }

    @Test
    fun aPhoneThatIsntSignedInCantApprove() = app.scenario {
        assertFalse(TvApprovalViewModel(account, linkCode = "BCDFGHJK").state.shown().canApprove)
    }

    @Test
    fun linksAndCodesReadBack() {
        assertEquals("BCDF-GHJK", TvSignIn.formatCode("BCDFGHJK"))
        assertEquals("https://tabslite.com/tv?code=BCDFGHJK", TvSignIn.approveLink("BCDFGHJK"))
        assertTrue(TvSignIn.isApproveLink(TvSignIn.approveLink("BCDFGHJK")))
        assertTrue(TvSignIn.isApproveLink("https://tabslite.com/tv/"))
        assertFalse(TvSignIn.isApproveLink("https://tabslite.com/tvs"))
        assertFalse(TvSignIn.isApproveLink("https://tabslite.com/tab/123"))
    }
}
