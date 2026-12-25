package com.gbros.tabslite.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which StrictMode violations [StrictModeReports] reports, and the call site it names */
class StrictModeReportsTest {
    /** One kind of violation */
    private class DiskReadViolation : Throwable()

    /** Another kind of violation */
    private class NetworkViolation : Throwable()

    /** Each report, as the policy ([StrictModeReports.THREAD] or [StrictModeReports.VM]) and the call site, oldest first */
    private val reported = mutableListOf<Pair<String, String>>()

    /** A [StrictModeReports] adding to [reported], with at most [maxReports] and [reportedToday] if given */
    private fun reports(maxReports: Int = StrictModeReports.MAX_REPORTS, reportedToday: ((String) -> Boolean)? = null) =
        StrictModeReports(report = { what, _, culprit -> reported += what to culprit }, reportedToday = reportedToday, maxReports = maxReports)

    /** This violation, thrown from [frames] (outermost last) under StrictMode's own frames */
    private fun <T : Throwable> T.at(vararg frames: String): T = apply {
        stackTrace = (listOf("android.os.StrictMode\$AndroidBlockGuardPolicy.onReadFromDisk", "java.io.File.exists") + frames)
            .map { StackTraceElement(it.substringBeforeLast('.'), it.substringAfterLast('.'), null, 0) }
            .toTypedArray()
    }

    @Test
    fun aViolationIsReportedAtTheAppsCallSite() {
        val reports = reports()

        assertTrue(reports.onViolation(StrictModeReports.THREAD, DiskReadViolation().at("com.gbros.tabslite.data.Foo.load", "android.app.Activity.onCreate")))

        assertEquals(listOf(StrictModeReports.THREAD to "com.gbros.tabslite.data.Foo.load"), reported)
    }

    @Test
    fun eachCallSiteIsReportedOnce() {
        val reports = reports()

        repeat(50) { reports.onViolation(StrictModeReports.THREAD, DiskReadViolation().at("com.gbros.tabslite.data.Foo.load")) }
        reports.onViolation(StrictModeReports.THREAD, DiskReadViolation().at("com.gbros.tabslite.data.Bar.save"))
        reports.onViolation(StrictModeReports.THREAD, NetworkViolation().at("com.gbros.tabslite.data.Foo.load"))

        assertEquals(3, reported.size)
    }

    @Test
    fun aProcessReportsAtMostAFew() {
        val reports = reports(maxReports = 2)

        repeat(10) { reports.onViolation(StrictModeReports.VM, DiskReadViolation().at("com.gbros.tabslite.Site$it.call")) }

        assertEquals(2, reported.size)
    }

    @Test
    fun eachCallSiteIsReportedOnceADay() {
        // what this install reported today, kept across processes
        val today = mutableSetOf<String>()
        val firstProcess = reports(reportedToday = { !today.add(it) })
        firstProcess.onViolation(StrictModeReports.THREAD, DiskReadViolation().at("com.gbros.tabslite.data.Foo.load"))

        val nextProcess = reports(reportedToday = { !today.add(it) })
        nextProcess.onViolation(StrictModeReports.THREAD, DiskReadViolation().at("com.gbros.tabslite.data.Foo.load"))
        nextProcess.onViolation(StrictModeReports.THREAD, DiskReadViolation().at("com.gbros.tabslite.data.Bar.save"))

        assertEquals(listOf("com.gbros.tabslite.data.Foo.load", "com.gbros.tabslite.data.Bar.save"), reported.map { it.second })
    }

    @Test
    fun knownLibrariesAndThePlatformAreIgnored() {
        val reports = reports()

        assertFalse(reports.onViolation(StrictModeReports.THREAD, DiskReadViolation().at("com.google.android.gms.common.internal.LibraryVersion.getVersion", "com.gbros.tabslite.Foo.start")))
        assertFalse(reports.onViolation(StrictModeReports.THREAD, DiskReadViolation().at("com.samsung.android.rune.InputRune.<clinit>")))
        assertFalse(reports.onViolation(StrictModeReports.THREAD, DiskReadViolation().at("io.sentry.android.core.Installation.id", "com.gbros.tabslite.platform.SentryErrorReporter.captureWarning")))
        assertFalse(reports.onViolation(StrictModeReports.THREAD, DiskReadViolation().at("android.app.ActivityThread.main")))

        assertEquals(emptyList<Pair<String, String>>(), reported)
    }

    @Test
    fun phoneMakersFrameworksAreIgnoredButNotTheAppCodeTheyCall() {
        val reports = reports()

        for (caller in listOf(
            "com.mediatek.boostfwk.utils.Util.isGameApp",
            "miui.util.font.FontSettings.checkUsingThemeFont",
            "com.vivo.services.freezer.FreezeRecord.checkUidForPid",
            "vivo.content.res.VivoThemeZipFile.isFileExist",
            "com.miui.base.MiuiStubRegistry.collectStubProviders",
            "com.oplus.uifirst.Utils.writeProcNode",
            "com.transsion.scaler.view.SurfaceFactory.<clinit>",
            "com.hihonor.systemserver.contentrecognizer.database.HnDragDatabaseHelper.getWhiteListItem",
        )) {
            assertFalse(reports.onViolation(StrictModeReports.THREAD, DiskReadViolation().at(caller, "com.gbros.tabslite.HomeActivity.onCreate")))
        }
        assertEquals(emptyList<Pair<String, String>>(), reported)

        assertTrue(reports.onViolation(StrictModeReports.THREAD, DiskReadViolation().at("com.gbros.tabslite.data.Foo.load", "miui.contentcatcher.InterceptorProxy.create")))
        assertEquals(listOf("com.gbros.tabslite.data.Foo.load"), reported.map { it.second })
    }
}
