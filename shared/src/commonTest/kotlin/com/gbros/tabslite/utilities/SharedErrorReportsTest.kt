package com.gbros.tabslite.utilities

import com.gbros.tabslite.data.firebase.FirebaseBridgeException
import com.gbros.tabslite.utilities.TabsBackend.SearchException
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Tests of which failures [ErrorReports.isExpected] counts as expected */
class SharedErrorReportsTest {
    @Test
    fun firebaseBeingUnreachableOnIosIsExpected() {
        assertTrue(ErrorReports.isExpected(FirebaseBridgeException(FirebaseBridgeException.UNAVAILABLE, "offline")))
        assertTrue(ErrorReports.isExpected(IllegalStateException("wrapped", FirebaseBridgeException(FirebaseBridgeException.UNAVAILABLE, "offline"))))
    }

    @Test
    fun otherFirebaseErrorsOnIosAreReported() {
        assertFalse(ErrorReports.isExpected(FirebaseBridgeException(FirebaseBridgeException.PERMISSION_DENIED, "rules")))
    }

    @Test
    fun ultimateGuitarErrorStatusesAreReported() {
        // the server answered, so these aren't the device being offline
        for (status in listOf(403, 429, 500, 503)) {
            assertFalse(ErrorReports.isExpected(UgHttpException(status, "HTTP $status")))
            assertFalse(ErrorReports.isExpected(SearchException("Couldn't fetch search results", UgHttpException(status, "HTTP $status"))))
        }
    }
}
