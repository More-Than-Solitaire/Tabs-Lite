package com.gbros.tabslite

import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import com.gbros.tabslite.data.TvSignIn
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Which tabslite.com links the manifest says the app opens: the rest are the browser's. */
@RunWith(RobolectricTestRunner::class)
class WebLinksTest {
    /** Whether the app offers to open [link] tapped in another app */
    private fun opensInApp(link: String): Boolean {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent(Intent.ACTION_VIEW, link.toUri()).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(context.packageName)
        return context.packageManager.queryIntentActivities(intent, 0).isNotEmpty()
    }

    @Test
    fun theAppOpensLinksItHasAScreenFor() {
        val links = listOf(
            "https://tabslite.com/tab/7567-1234",
            "https://tabslite.com/tab/abc?invite=secret",
            "https://tabslite.com/playlist/abc123",
            "https://tabslite.com/playlist/abc123?invite=secret",
            TvSignIn.APPROVE_URL,
            TvSignIn.approveLink("ABCD-EFGH"),
            // the app's home, which the website's Open in app also uses (web/src/views/links.ts)
            "https://tabslite.com",
            "https://tabslite.com/",
        )
        assertEquals(links, links.filter(::opensInApp))
    }

    @Test
    fun theBrowserOpensTheRestOfTheWebsite() {
        val links = listOf("/dmca", "/privacy", "/account", "/search?q=wonderwall", "/tv/cast", "/tabs", "/playlists").map { "https://tabslite.com$it" }
        assertEquals(emptyList<String>(), links.filter(::opensInApp))
    }
}
