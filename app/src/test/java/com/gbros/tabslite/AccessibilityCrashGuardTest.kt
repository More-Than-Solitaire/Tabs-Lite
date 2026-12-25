package com.gbros.tabslite

import android.os.Bundle
import android.view.View
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.accessibility.AccessibilityNodeProviderCompat
import com.gbros.tabslite.platform.AccessibilityCrashGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** That [AccessibilityCrashGuard] takes the crash out and passes everything else on */
@RunWith(RobolectricTestRunner::class)
class AccessibilityCrashGuardTest {
    @Test
    fun failingToFindCharactersDoesntCrashAndTheRestStillWorks() {
        val node = AccessibilityNodeInfoCompat.obtain()
        val asked = mutableListOf<String>()
        val provider = object : AccessibilityNodeProviderCompat() {
            override fun createAccessibilityNodeInfo(virtualViewId: Int) = node
            override fun performAction(virtualViewId: Int, action: Int, arguments: Bundle?) = action == 7
            override fun addExtraDataToAccessibilityNodeInfo(virtualViewId: Int, info: AccessibilityNodeInfoCompat, extraDataKey: String, arguments: Bundle?) {
                asked += extraDataKey
                throw IllegalArgumentException()
            }
        }
        val view = View(RuntimeEnvironment.getApplication())
        ViewCompat.setAccessibilityDelegate(view, object : AccessibilityDelegateCompat() {
            override fun getAccessibilityNodeProvider(host: View) = provider
        })

        AccessibilityCrashGuard.guard(view)

        // as Android asks it
        val guarded = checkNotNull(view.accessibilityNodeProvider)
        guarded.addExtraDataToAccessibilityNodeInfo(1, node.unwrap(), "positions", null)
        assertEquals(listOf("positions"), asked)
        assertSame(node.unwrap(), guarded.createAccessibilityNodeInfo(1))
        assertTrue(guarded.performAction(1, 7, null))
    }
}
