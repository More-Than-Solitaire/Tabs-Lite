package com.gbros.tabslite.platform

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.RequiresApi
import com.gbros.tabslite.data.cast.PeerPage
import com.gbros.tabslite.data.cast.ScriptPage
import com.gbros.tabslite.data.cast.ScriptPageFactory
import com.gbros.tabslite.data.cast.ScriptPageListener
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.TAG

/** Makes [WebViewScriptPage]s; only where the device [hasWebView] */
class WebViewScriptPages(context: Context) : ScriptPageFactory {
    /** The application context, which outlives every screen */
    private val app = context.applicationContext

    override fun create(): ScriptPage = WebViewScriptPage(app)

    companion object {
        /** Whether the device has a web view, which some leave out */
        fun hasWebView(context: Context): Boolean = context.packageManager.hasSystemFeature(PackageManager.FEATURE_WEBVIEW)
    }
}

/** A [ScriptPage] in a WebView that's on no screen. Everything happens on the main thread, which a WebView needs. */
private class WebViewScriptPage(private val app: Context) : ScriptPage {
    /** The main thread, which keeps the calls in order */
    private val main = Handler(Looper.getMainLooper())

    /** The WebView while there's one; only used on the main thread */
    private var web: WebView? = null

    /** Whether [close] was called; only used on the main thread */
    private var closed = false

    /** The page's script is the app's own, and nothing else can be loaded */
    @SuppressLint("SetJavaScriptEnabled")
    override fun load(html: String, listener: ScriptPageListener) {
        main.post {
            if (closed) return@post
            try {
                web = WebView(app).apply {
                    settings.javaScriptEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.blockNetworkLoads = true
                    webViewClient = Client(listener)
                    addJavascriptInterface(Poster(listener), PeerPage.APP_NAME)
                    loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
                }
            } catch (ex: RuntimeException) {
                // the web view is switched off, or being updated right now
                AppLog.w(TAG, "Couldn't make a WebView", ex)
                listener.onGone()
            }
        }
    }

    override fun run(script: String) {
        main.post { web?.evaluateJavascript(script, null) }
    }

    override fun close() {
        main.post {
            if (closed) return@post
            closed = true
            main.postDelayed({
                web?.destroy()
                web = null
            }, CLOSE_DELAY_MS)
        }
    }

    /** What the page's script posts with; called on the WebView's own thread */
    private class Poster(private val listener: ScriptPageListener) {
        /** Hands [text] to the app */
        @JavascriptInterface
        fun post(text: String) = listener.onPosted(text)
    }

    /** Keeps the page where it is, and the app alive when the system ends the WebView's process */
    private inner class Client(private val listener: ScriptPageListener) : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

        // unhandled, it ends the app too
        @RequiresApi(Build.VERSION_CODES.O)
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            AppLog.w(TAG, "The WebView's process ended${if (detail.didCrash()) " in a crash" else ""}")
            view.destroy()
            if (web === view) web = null
            listener.onGone()
            return true
        }
    }

    private companion object {
        /** How long the page has to say goodbye to the TV before it's destroyed, in ms */
        const val CLOSE_DELAY_MS = 500L
    }
}
