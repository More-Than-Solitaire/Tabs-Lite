package com.gbros.tabslite.platform

import android.content.Context
import com.gbros.tabslite.data.StoreReview
import com.gbros.tabslite.data.UiHost
import com.gbros.tabslite.utilities.AppLog
import com.google.android.gms.tasks.Task
import com.google.android.play.core.review.ReviewManagerFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Google Play's in-app review sheet; Play shows it at most a few times a year, and never says whether it did */
class PlayStoreReview(context: Context) : StoreReview {
    /** Play's review client */
    private val manager = ReviewManagerFactory.create(context.applicationContext)

    override val available = true

    override suspend fun request(host: UiHost) {
        try {
            val info = manager.requestReviewFlow().await()
            manager.launchReviewFlow(host.activity, info).await()
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            // Play missing, or an install that didn't come from Play: there's nothing for the user to do
            AppLog.w(TAG, "Couldn't show the Play review sheet", ex)
        }
    }

    private companion object {
        /** The log tag */
        const val TAG = "PlayStoreReview"
    }
}

/** The task's result once it completes, or its exception thrown; review-ktx has this, but R8 fails on a Play services class it uses */
private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { continuation ->
    addOnCompleteListener { task ->
        val ex = task.exception
        if (ex != null) continuation.resumeWithException(ex) else continuation.resume(task.result)
    }
}
