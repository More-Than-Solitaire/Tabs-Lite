package com.gbros.tabslite.platform

import android.content.Context
import android.os.Build
import android.os.StrictMode
import android.provider.Settings
import androidx.core.content.edit
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ErrorReports
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Reports slow work on the main thread and leaked resources that [StrictMode] finds to Sentry, from a tenth of
 * release installs ([isSampled]) and at most once a day per violation ([StrictModeReports]); debug builds log them.
 */
object StrictModeWatcher {
    /** The log tag */
    private const val TAG = "StrictModeWatcher"

    /**
     * Out of how many installs one watches, in release builds
     */
    private const val SAMPLE_ONE_IN = 10

    /** The preferences file [DailyReportLog] keeps today's reports in */
    private const val PREFERENCES = "strictmode_reports"

    /** The tag naming the code that did the slow work, as `class.method` */
    const val CULPRIT_TAG = "culprit"

    /** Sentry drops tag values longer than this many characters */
    private const val MAX_TAG_LENGTH = 200

    /** A day, in ms */
    private const val DAY_MS = 24 * 60 * 60 * 1000L

    /**
     * Starts watching the calling (main) thread and the whole process. StrictMode's listener only exists from
     * Android 9 (API 28); below that, release builds don't watch and debug builds log to logcat.
     */
    fun start(context: Context, debuggable: Boolean) {
        if (!debuggable && !isSampled(context)) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            if (debuggable) {
                StrictMode.setThreadPolicy(threadPolicy().penaltyLog().build())
                StrictMode.setVmPolicy(vmPolicy(debuggable = true).penaltyLog().build())
            }
            return
        }
        val reports = StrictModeReports(
            reportedToday = if (debuggable) null else DailyReportLog(context.applicationContext),
            report = { what, violation, culprit ->
                if (debuggable) {
                    AppLog.w(TAG, "StrictMode: ${violation.javaClass.simpleName} at $culprit", violation)
                } else {
                    // the culprit is often in a library, whose frames Sentry folds away, so it's a tag too
                    val tags = mapOf("violation" to violation.javaClass.simpleName, CULPRIT_TAG to culprit.take(MAX_TAG_LENGTH))
                    ErrorReports.unexpected(TAG, "StrictMode: ${violation.javaClass.simpleName} at $culprit", violation, what, tags)
                }
            },
        )
        // reported off the main thread, since sending to Sentry and the daily log write to disk
        val executor = Executors.newSingleThreadExecutor { runnable -> Thread(runnable, "StrictModeWatcher").apply { isDaemon = true } }
        StrictMode.setThreadPolicy(threadPolicy().penaltyListener(executor) { reports.onViolation(StrictModeReports.THREAD, it) }.build())
        StrictMode.setVmPolicy(vmPolicy(debuggable).penaltyListener(executor) { reports.onViolation(StrictModeReports.VM, it) }.build())
    }

    /**
     * Whether this install watches, from its Android ID (the same for this app on this device), so the same
     * installs watch on every start. The ID is only hashed here, never sent.
     */
    private fun isSampled(context: Context): Boolean {
        val id = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: return false
        return Math.floorMod(id.hashCode(), SAMPLE_ONE_IN) == 0
    }

    /** The main thread's checks, built from the current policy to keep what Android turned on (death on network, ...) */
    private fun threadPolicy() = StrictMode.ThreadPolicy.Builder(StrictMode.getThreadPolicy())
        .detectDiskReads()
        .detectDiskWrites()
        .detectNetwork()
        .detectCustomSlowCalls()

    /** The process's checks, built from the current policy; the costly ones only if [debuggable] */
    private fun vmPolicy(debuggable: Boolean) = StrictMode.VmPolicy.Builder(StrictMode.getVmPolicy())
        // these only cost something when they find a leak or a URI is shared
        .detectLeakedRegistrationObjects()
        .detectFileUriExposure()
        .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) detectContentUriWithoutPermission() }
        .apply {
            if (debuggable) {
                // these cost every user: CloseGuard records a stack trace for every cursor and
                // stream, and activity leak checks force garbage collection on the main thread
                detectLeakedClosableObjects()
                detectLeakedSqlLiteObjects()
                detectActivityLeaks()
            }
        }

    /**
     * Which violations this install has reported today, in its own preferences file, read and
     * written on the reporting thread
     */
    private class DailyReportLog(private val context: Context) : (String) -> Boolean {
        /** Each violation key reported, with the UTC day (days since the epoch) it was last reported */
        private val preferences by lazy { context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE) }

        override fun invoke(key: String): Boolean {
            val today = (System.currentTimeMillis() / DAY_MS).toString() // the UTC day
            if (preferences.getString(key, null) == today) return true
            preferences.edit {
                // forget the other days' reports, so the file stays small
                preferences.all.filterValues { it != today }.keys.forEach { remove(it) }
                putString(key, today)
            }
            return false
        }
    }
}

/**
 * Decides which StrictMode violations are reported: each kind at each call site once per process (and, with
 * [reportedToday], once a day), at most [maxReports] in all, and none from [IGNORED_CALLERS]
 */
class StrictModeReports(
    /** Sends a violation of [THREAD] or [VM], with its culprit's class and method */
    private val report: (what: String, violation: Throwable, culprit: String) -> Unit,
    /**
     * Whether a violation (by its key) was already reported today, recording that it is now if not
     */
    private val reportedToday: ((String) -> Boolean)? = null,
    /** At most this many reports in all */
    private val maxReports: Int = MAX_REPORTS,
) {
    /** The keys of the violations seen so far */
    private val seen = ConcurrentHashMap.newKeySet<String>()
    /** How many violations have been reported (or were about to be, past [maxReports]) */
    private val reported = AtomicInteger()

    /**
     * Handle a [violation] of [what] ([THREAD] or [VM]); returns whether it was reported
     */
    fun onViolation(what: String, violation: Throwable): Boolean {
        val culprit = culprit(violation) ?: return false
        if (IGNORED_CALLERS.any { culprit.startsWith(it) }) return false
        val key = "$what ${violation.javaClass.name} $culprit"
        if (!seen.add(key)) return false
        if (reported.get() >= maxReports) return false
        if (reportedToday?.invoke(key) == true) return false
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
        /** A thread policy violation (slow work on the main thread), as its reports are tagged */
        const val THREAD = "strictmode.thread"
        /** A VM policy violation (a leak, a URI exposed), as its reports are tagged */
        const val VM = "strictmode.vm"

        /**
         * At most this many reports per process, whatever else is found
         */
        const val MAX_REPORTS = 5

        /** Code that isn't a violation's culprit: Android's, the standard libraries' and this watcher's */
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
            // MediaTek's framework checks what kind of app this is as the user scrolls (ScrollIdentify)
            "com.mediatek.",
            // Xiaomi's framework looks for theme fonts as an activity opens and text is first drawn (FontSettings)
            "miui.",
            // Vivo's framework checks the process as it freezes background apps (FreezeRecord)
            "com.vivo.",
            // The other packages of Vivo's (theme files) and Xiaomi's (service loading) frameworks
            "vivo.",
            "com.miui.",
            // Oppo's framework raises the main thread's priority through a file in /proc (OplusUIFirstManager)
            "com.oplus.",
            // Tecno and Infinix's framework reads its screen and memory settings (SurfaceFactory, TranMemcgComponentImpl)
            "com.transsion.",
            // Honor's framework looks up which apps can drag content (HnDragDatabaseHelper)
            "com.hihonor.",
            // Sentry reads its installation ID as it sends the first report made on the main thread
            "io.sentry.",
        )
    }
}
