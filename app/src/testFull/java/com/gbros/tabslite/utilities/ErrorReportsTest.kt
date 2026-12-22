package com.gbros.tabslite.utilities

import com.gbros.tabslite.platform.SentryErrorReporter
import com.gbros.tabslite.utilities.TabsBackend.NoInternetException
import com.gbros.tabslite.utilities.TabsBackend.SearchException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.util.network.UnresolvedAddressException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Which failures [ErrorReports] treats as expected, and what it scrubs from reports */
class ErrorReportsTest {
    /** Reports through [SentryErrorReporter], which knows Firebase's offline errors, unlike the shared code */
    @Before
    fun useTheAppsReporter() {
        ErrorReports.reporter = SentryErrorReporter
    }

    /** Puts back [ErrorReporter.None]: the reporter is global, so later tests in this JVM must not report through it */
    @After
    fun resetTheReporter() {
        ErrorReports.reporter = ErrorReporter.None
    }

    @Test
    fun offlineAndCancelledAreExpected() {
        assertTrue(ErrorReports.isExpected(NoInternetException()))
        assertTrue(ErrorReports.isExpected(UnknownHostException("api.ultimate-guitar.com")))
        assertTrue(ErrorReports.isExpected(SocketTimeoutException()))
        assertTrue(ErrorReports.isExpected(CancellationException("left the screen")))
        assertTrue(ErrorReports.isExpected(FirebaseNetworkException("offline")))
        assertTrue(ErrorReports.isExpected(FirebaseFirestoreException("offline", FirebaseFirestoreException.Code.UNAVAILABLE)))
    }

    @Test
    fun ktorsOfflineFailuresAreExpected() {
        assertTrue(ErrorReports.isExpected(ConnectException("refused")))
        assertTrue(ErrorReports.isExpected(UnresolvedAddressException()))
        assertTrue(ErrorReports.isExpected(ConnectTimeoutException("connect timeout")))
        assertTrue(ErrorReports.isExpected(io.ktor.client.network.sockets.SocketTimeoutException("read timeout")))
        assertTrue(ErrorReports.isExpected(HttpRequestTimeoutException("https://api.ultimate-guitar.com/", 5_000L)))
        assertTrue(ErrorReports.isExpected(SearchException("wrapped", ConnectTimeoutException("connect timeout"))))
    }

    @Test
    fun anExpectedCauseMakesTheWrapperExpected() {
        assertTrue(ErrorReports.isExpected(SearchException("Couldn't fetch search results", UnknownHostException())))
        assertTrue(ErrorReports.isExpected(IllegalStateException("outer", IOException("middle", SocketTimeoutException()))))
    }

    @Test
    fun bugsAreNotExpected() {
        assertFalse(ErrorReports.isExpected(IllegalStateException("broken")))
        assertFalse(ErrorReports.isExpected(SearchException("parse failed", IllegalStateException())))
        assertFalse(ErrorReports.isExpected(FirebaseFirestoreException("rules", FirebaseFirestoreException.Code.PERMISSION_DENIED)))
    }

    @Test
    fun aCauseLoopIsNotFollowedForever() {
        val first = IOException("first")
        val second = IOException("second", first)
        first.initCause(second)
        assertFalse(ErrorReports.isExpected(first))
    }

    @Test
    fun searchQueriesAreScrubbedFromUrls() {
        assertEquals(
            "FileNotFoundException: https://tabslite.com/api/v1/search?q=[query]&page=2&kinds=Chords",
            ErrorReports.scrub("FileNotFoundException: https://tabslite.com/api/v1/search?q=wonder%20wall&page=2&kinds=Chords"),
        )
        assertEquals(
            "https://tabslite.com/api/v1/suggest?q=[query] failed",
            ErrorReports.scrub("https://tabslite.com/api/v1/suggest?q=wonde failed"),
        )
        assertEquals("Couldn't load tab 12345", ErrorReports.scrub("Couldn't load tab 12345"))
    }

    /** The website's scrub.test.ts has the same cases */
    @Test
    fun accountIdsAreScrubbedFromFirestorePathsAndQueries() {
        val uid = "aB3dE5fG7hI9jK1lM3nO5pQ7rS9t"
        assertEquals("Write failed at entitlements/[account]: PERMISSION_DENIED", ErrorReports.scrub("Write failed at entitlements/$uid: PERMISSION_DENIED"))
        assertEquals("Write failed at tabs/t1/edits/[account]", ErrorReports.scrub("Write failed at tabs/t1/edits/$uid"))
        assertEquals("Listen for Query(notes/[account]/tabs/t1) failed", ErrorReports.scrub("Listen for Query(notes/$uid/tabs/t1) failed"))
        assertEquals("Couldn't load tabs/t1 or playlists/p1", ErrorReports.scrub("Couldn't load tabs/t1 or playlists/p1"))

        // a query doesn't say what's an ID, but the accounts signed in here are known, also after signing out
        ErrorReports.setAccount(uid)
        ErrorReports.setAccount(null)
        assertEquals("Listen for Query(playlists where ownerUid==[account]) failed", ErrorReports.scrub("Listen for Query(playlists where ownerUid==$uid) failed"))
    }

    @Test
    fun nullTagsAreLeftOut() {
        assertEquals(mapOf("tab_id" to "7"), ErrorReports.tags("tab_id" to 7, "entry_id" to null))
    }
}
