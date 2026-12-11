package com.gbros.tabslite.platform

import android.os.Build
import android.os.StrictMode
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/**
 * Watches for slow work on the main thread (disk, network) and leaked resources with
 * [StrictMode], and reports what it finds to Sentry as `strictmode.thread` and `strictmode.vm`
 * issues. Only the full edition, which has Sentry, starts it.
 *
 * Reports are deduplicated (one per kind of violation and call site per process), sampled, and
 * capped per process, so a violation on a hot path can't flood Sentry. Debug builds log every new
 * violation instead of reporting it, so working on the app doesn't fill Sentry with issues.
 */
object StrictModeWatcher {
    private const val TAG = "StrictModeWatcher"

    /**
     * The share of release-build installs that report a violation they see, enough to find the
     * common ones without spending the error quota on them
     */
    private const val RELEASE_SAMPLE_RATE = 0.1

    /**
     * Start watching the calling (main) thread and the whole process. StrictMode's listener only
     * exists from Android 9 (API 28); below that, release builds don't watch and debug builds log
     * to logcat.
     */
    fun start(debuggable: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            if (debuggable) {
                StrictMode.setThreadPolicy(threadPolicy().penaltyLog().build())
                StrictMode.setVmPolicy(vmPolicy().penaltyLog().build())
            }
            return
        }
        val reports = StrictModeReports(
            sampleRate = if (debuggable) 1.0 else RELEASE_SAMPLE_RATE,
            report = { what, violation, culprit ->
                if (debuggable) {
                    AppLog.w(TAG, "StrictMode: ${violation.javaClass.simpleName} at $culprit", violation)
                } else {
                    ErrorReports.unexpected(TAG, "StrictMode: ${violation.javaClass.simpleName}", violation, what, mapOf("violation" to violation.javaClass.simpleName))
                }
            },
        )
        // reported off the main thread, since sending to Sentry writes to disk
        val executor = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "StrictModeWatcher").apply { isDaemon = true } }
        StrictMode.setThreadPolicy(threadPolicy().penaltyListener(executor) { reports.onViolation(StrictModeReports.THREAD, it) }.build())
        StrictMode.setVmPolicy(vmPolicy().penaltyListener(executor) { reports.onViolation(StrictModeReports.VM, it) }.build())
    }

    private fun threadPolicy() = StrictMode.ThreadPolicy.Builder()
        .detectDiskReads()
        .detectDiskWrites()
        .detectNetwork()
        .detectCustomSlowCalls()

    private fun vmPolicy() = StrictMode.VmPolicy.Builder()
        .detectLeakedClosableObjects()
        .detectLeakedRegistrationObjects()
        .detectLeakedSqlLiteObjects()
        .detectActivityLeaks()
        .detectFileUriExposure()
        .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) detectContentUriWithoutPermission() }
}

/**
 * Decides which StrictMode violations are reported: each kind of violation at each call site once
 * per process, at most [maxReports] in all, [sampleRate] of them, and none from the libraries in
 * [IGNORED_CALLERS].
 */
class StrictModeReports(
    private val sampleRate: Double,
    private val report: (what: String, violation: Throwable, culprit: String) -> Unit,
    private val random: Random = Random.Default,
    private val maxReports: Int = MAX_REPORTS,
) {
    private val seen = ConcurrentHashMap.newKeySet<String>()
    private val reported = AtomicInteger()

    /**
     * Handle a [violation] of [what] ([THREAD] or [VM]); returns whether it was reported
     */
    fun onViolation(what: String, violation: Throwable): Boolean {
        val culprit = culprit(violation) ?: return false
        if (IGNORED_CALLERS.any { culprit.startsWith(it) }) return false
        // decided once per call site, so a frequent violation isn't more likely to be sampled in
        if (!seen.add("$what ${violation.javaClass.name} $culprit")) return false
        if (random.nextDouble() >= sampleRate) return false
        if (reported.incrementAndGet() > maxReports) return false
        report(what, violation, culprit)
        return true
    }

    /**
     * The first frame of [violation]'s stack outside Android and the standard libraries, which
     * is the code that did the slow work; null if there isn't one (the platform's own work)
     */
    private fun culprit(violation: Throwable): String? = violation.stackTrace
        .firstOrNull { frame -> PLATFORM_PACKAGES.none { frame.className.startsWith(it) } }
        ?.let { "${it.className}.${it.methodName}" }

    companion object {
        const val THREAD = "strictmode.thread"
        const val VM = "strictmode.vm"

        /**
         * At most this many reports per process, whatever else is found
         */
        const val MAX_REPORTS = 5

        private val PLATFORM_PACKAGES = listOf(
            "android.", "androidx.core.", "com.android.", "dalvik.", "java.", "javax.", "jdk.", "kotlin.", "kotlinx.", "libcore.", "sun.",
            "com.gbros.tabslite.platform.StrictModeWatcher",
        )

        /**
         * Code whose violations are known and that the app can't change. Their reads happen once
         * and are small.
         */
        val IGNORED_CALLERS = listOf(
            // Play services reads its version from a properties file in the APK the first time
            // Firebase starts (LibraryVersion.getVersion)
            "com.google.android.gms.",
            // Samsung's framework loads its own settings on the first touch (InputRune.<clinit>)
            "com.samsung.android.",
        )
    }
}
