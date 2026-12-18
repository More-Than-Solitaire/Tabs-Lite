package com.gbros.tabslite.data

import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlin.time.Duration.Companion.seconds

/** Codes and links for signing in on a TV, which shows a code the user approves where they're signed in */
object TvSignIn {
    /** Where a TV's code is approved, on the website or in the app */
    const val APPROVE_URL = "https://tabslite.com/tv"

    /** [APPROVE_URL] with the code, as the deep link pattern of the app's approval screen */
    const val APPROVE_LINK_PATTERN = "$APPROVE_URL?code={code}"

    /** How many letters a TV's code has */
    private const val CODE_LENGTH = 8

    /** It doesn't approve by itself */
    fun approveLink(userCode: String): String = "$APPROVE_URL?code=$userCode"

    /** Whether [link] is [APPROVE_URL], with or without a code */
    fun isApproveLink(link: String): Boolean = link.substringBefore('?').trimEnd('/') == APPROVE_URL

    /** In two halves, which are easier to read across a room */
    fun formatCode(userCode: String): String =
        if (userCode.length == CODE_LENGTH) userCode.take(CODE_LENGTH / 2) + "-" + userCode.drop(CODE_LENGTH / 2) else userCode

    /** The code in what the user typed or scanned: its letters A to Z, upper-cased, at most 8 */
    fun normalizeCode(typed: String): String = typed.uppercase().filter { it in 'A'..'Z' }.take(CODE_LENGTH)

    /** Whether [code] has all 8 letters once normalized */
    fun isComplete(code: String): Boolean = normalizeCode(code).length == CODE_LENGTH
}

/** What a TV shows while it waits to be signed in */
sealed interface TvSignInState {
    /** Getting the first code */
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

/** Log tag */
private const val LOG_TAG = "tabslite.TvSignIn"

/** How long to wait before trying again after failing to get a code or to sign in */
private val RETRY_DELAY = 10.seconds

/**
 * Collect it only while it's on screen: it asks the backend every few seconds. Ends once signed in,
 * or after [TvSignInState.Paused].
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

/** A new code from the backend, or null if it couldn't get one */
private suspend fun startOrNull(functions: AccountFunctions): TvSignInCode? = try {
    functions.startTvSignIn()
} catch (ex: CancellationException) {
    throw ex
} catch (ex: Exception) {
    AppLog.w(LOG_TAG, "Couldn't get a code to sign in on this TV", ex)
    null
}

/** Polls until [code] is approved or expires; a poll that fails is retried at the next interval */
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
