package com.gbros.tabslite

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The emailed sign-in links the full edition's manifest says the app opens. */
@RunWith(RobolectricTestRunner::class)
class SignInLinksTest {
    @Test
    fun theAppOpensEmailedSignInLinks() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // straight from the email, and handed over by the website's sign-in page (web/src/views/SignInPage.tsx)
        for (link in listOf("https://tabslite.firebaseapp.com/__/auth/links?link=x", "https://tabslite.com/sign-in/?oobCode=x")) {
            val intent = Intent(Intent.ACTION_VIEW, link.toUri()).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(context.packageName)
            assertTrue(link, context.packageManager.queryIntentActivities(intent, 0).isNotEmpty())
        }
    }
}
