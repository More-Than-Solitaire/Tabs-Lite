package com.gbros.tabslite.platform

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.View
import androidx.compose.ui.platform.ViewRootForTest
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.accessibility.AccessibilityNodeProviderCompat
import com.gbros.tabslite.utilities.AppLog

/**
 * Keeps an accessibility service asking where a text's characters are from crashing the app, which Compose does for some
 * right-to-left text (https://issuetracker.google.com/issues/600429826): the service gets no positions instead.
 */
object AccessibilityCrashGuard {
    /** The log tag */
    private const val TAG = "AccessibilityCrashGuard"

    /** Guards every Compose view created from now on, including those of dialogs, sheets and menus */
    @SuppressLint("VisibleForTests") // the only hook that sees every window's Compose view, and tests replace it with theirs
    fun install() {
        val next = ViewRootForTest.onViewCreatedCallback
        ViewRootForTest.onViewCreatedCallback = { root ->
            next?.invoke(root)
            guard(root.view)
        }
    }

    /** Guards the answers of [view]'s accessibility delegate, if it has one */
    internal fun guard(view: View) {
        val delegate = ViewCompat.getAccessibilityDelegate(view) ?: return
        ViewCompat.setAccessibilityDelegate(view, object : AccessibilityDelegateCompat() {
            /** Kept, since Android asks for the provider again for every question */
            private var guarded: Pair<AccessibilityNodeProviderCompat, AccessibilityNodeProviderCompat>? = null

            override fun getAccessibilityNodeProvider(host: View): AccessibilityNodeProviderCompat? {
                val provider = delegate.getAccessibilityNodeProvider(host) ?: return null
                guarded?.let { (from, guard) -> if (from === provider) return guard }
                return GuardedProvider(provider).also { guarded = provider to it }
            }
        })
    }

    /** [provider], except that failing to add extra data (the characters' positions) adds none */
    private class GuardedProvider(private val provider: AccessibilityNodeProviderCompat) : AccessibilityNodeProviderCompat() {
        override fun createAccessibilityNodeInfo(virtualViewId: Int): AccessibilityNodeInfoCompat? = provider.createAccessibilityNodeInfo(virtualViewId)

        override fun performAction(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean = provider.performAction(virtualViewId, action, arguments)

        override fun findAccessibilityNodeInfosByText(text: String, virtualViewId: Int): List<AccessibilityNodeInfoCompat>? =
            provider.findAccessibilityNodeInfosByText(text, virtualViewId)

        override fun findFocus(focus: Int): AccessibilityNodeInfoCompat? = provider.findFocus(focus)

        override fun addExtraDataToAccessibilityNodeInfo(virtualViewId: Int, info: AccessibilityNodeInfoCompat, extraDataKey: String, arguments: Bundle?) {
            try {
                provider.addExtraDataToAccessibilityNodeInfo(virtualViewId, info, extraDataKey, arguments)
            } catch (ex: IllegalArgumentException) {
                AppLog.w(TAG, "Couldn't tell an accessibility service the $extraDataKey", ex)
            }
        }
    }
}
