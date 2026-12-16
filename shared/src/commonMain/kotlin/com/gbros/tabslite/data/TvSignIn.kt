package com.gbros.tabslite.data

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlin.time.Duration.Companion.seconds

/**
 * Signing in on a TV without typing on it: the TV shows a code, and the user approves it on a phone or
 * computer where they're signed in (the app's approval screen, or tabslite.com/tv).
 */
object TvSignIn {
    /** Where a code is approved: the website, or this app on a phone that has it */
    const val APPROVE_URL = "https://tabslite.com/tv"

    const val APPROVE_LINK_PATTERN = "$APPROVE_URL?code={code}"

    private const val CODE_LENGTH = 8

    /** The link in the QR code, which opens the approval page with the code filled in. It doesn't approve by itself. */
    fun approveLink(userCode: String): String = "$APPROVE_URL?code=$userCode"

    fun isApproveLink(link: String): Boolean = link.substringBefore('?').trimEnd('/') == APPROVE_URL

    /** [userCode] as shown: in two halves, which are easier to read across a room */
    fun formatCode(userCode: String): String =
        if (userCode.length == CODE_LENGTH) userCode.take(CODE_LENGTH / 2) + "-" + userCode.drop(CODE_LENGTH / 2) else userCode

    /** The code in what the user typed or scanned: its letters, without the dash or spaces */
    fun normalizeCode(typed: String): String = typed.uppercase().filter { it in 'A'..'Z' }.take(CODE_LENGTH)

    fun isComplete(code: String): Boolean = normalizeCode(code).length == CODE_LENGTH
}

/**
 * What a TV shows while it waits to be signed in
 */
sealed interface TvSignInState {
    data object Starting : TvSignInState

    /** Waiting for [userCode] to be approved */
    data class ShowCode(val userCode: String) : TvSignInState

    /** The backend can't be reached; trying again by itself */
    data object Offline : TvSignInState

    /** Nobody used the codes for a while, so no more are made until the user asks */
    data object Paused : TvSignInState
}

/** What came of approving a TV's code */
enum class TvApproval {
    Approved,

    /** No TV is waiting with this code: it's wrong, expired or already used */
    WrongCode,

    /** It was approved already; the TV signs in by itself in a few seconds */
    AlreadyApproved,
    Failed,
}

/** How many codes in a row run out (10 minutes each) before a TV left on this screen stops making them */
private const val MAX_UNUSED_CODES = 3

private const val LOG_TAG = "tabslite.TvSignIn"

private val RETRY_DELAY = 10.seconds

/**
 * Sign in on this TV, showing the states it goes through. Collect it only while it's on screen: it asks
 * the backend every few seconds. Ends once signed in, or after [TvSignInState.Paused].
 */
internal fun tvSignIn(functions: AccountFunctions, auth: AccountAuth): Flow<TvSignInState> = flow {
    emit(TvSignInState.Starting)
    var unusedCodes = 0
    while (unusedCodes < MAX_UNUSED_CODES) {
        val code = startOrNull(functions)
        if (code == null) {
            emit(TvSignInState.Offline)
            delay(RETRY_DELAY)
            continue
        }
        emit(TvSignInState.ShowCode(code.userCode))
        when (val result = awaitApproval(functions, code)) {
            is TvSignInPoll.Approved -> {
                try {
                    auth.signInWithCustomToken(result.token)
                    UsageMetrics.signInFinished("tv_code", UsageMetrics.Outcome.SUCCESS)
                    return@flow
                } catch (ex: CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    // the token was the only one for this code, so start over with another
                    ErrorReports.unexpected(LOG_TAG, "Signing in with an approved TV code failed", ex, "account.sign_in.tv_code")
                    UsageMetrics.signInFinished("tv_code", if (ErrorReports.isExpected(ex)) UsageMetrics.Outcome.OFFLINE else UsageMetrics.Outcome.ERROR)
                    emit(TvSignInState.Offline)
                    delay(RETRY_DELAY)
                }
            }
            else -> unusedCodes++
        }
    }
    emit(TvSignInState.Paused)
}

private suspend fun startOrNull(functions: AccountFunctions): TvSignInCode? = try {
    functions.startTvSignIn()
} catch (ex: CancellationException) {
    throw ex
} catch (ex: Exception) {
    AppLog.w(LOG_TAG, "Couldn't get a code to sign in on this TV", ex)
    null
}

/** Ask until [code] is approved or runs out. An answer that doesn't arrive is asked for again: the backend keeps the approval. */
private suspend fun awaitApproval(functions: AccountFunctions, code: TvSignInCode): TvSignInPoll {
    val interval = code.pollIntervalSeconds.coerceAtLeast(1)
    var waited = 0L
    while (waited < code.expiresInSeconds) {
        delay(interval.seconds)
        waited += interval
        try {
            val result = functions.pollTvSignIn(code.secret)
            if (result != TvSignInPoll.Pending) return result
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            AppLog.w(LOG_TAG, "Couldn't ask whether the TV's code was approved", ex)
        }
    }
    return TvSignInPoll.Expired
}
