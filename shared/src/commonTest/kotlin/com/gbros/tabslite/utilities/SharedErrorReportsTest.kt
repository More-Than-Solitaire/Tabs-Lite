package com.gbros.tabslite.utilities

import com.gbros.tabslite.data.firebase.FirebaseBridgeException
import com.gbros.tabslite.data.proxy.TabsLiteApiException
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
    fun searchRefusedByTabsliteComIsReported() {
        // the server answered, so these aren't the device being offline
        for (status in listOf(400, 403)) {
            assertFalse(ErrorReports.isExpected(TabsLiteApiException(status)))
            assertFalse(ErrorReports.isExpected(SearchException("Couldn't fetch search results", TabsLiteApiException(status))))
        }
    }
}
