package com.gbros.tabslite.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class StrictModeReportsTest {
    private class DiskReadViolation : Throwable()

    private class NetworkViolation : Throwable()

    private val reported = mutableListOf<Pair<String, String>>()

    private fun reports(sampleRate: Double = 1.0, maxReports: Int = StrictModeReports.MAX_REPORTS, random: Random = Random(0)) =
        StrictModeReports(sampleRate, report = { what, _, culprit -> reported += what to culprit }, random = random, maxReports = maxReports)

    /**
     * A violation thrown from [frames] (outermost last), under StrictMode's own frames
     */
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
    fun violationsAreSampled() {
        val reports = reports(sampleRate = 0.1, maxReports = Int.MAX_VALUE, random = Random(42))

        repeat(1000) { reports.onViolation(StrictModeReports.THREAD, DiskReadViolation().at("com.gbros.tabslite.Site$it.call")) }

        assertTrue("${reported.size} reported", reported.size in 50..150)
    }

    @Test
    fun knownLibrariesAndThePlatformAreIgnored() {
        val reports = reports()

        assertFalse(reports.onViolation(StrictModeReports.THREAD, DiskReadViolation().at("com.google.android.gms.common.internal.LibraryVersion.getVersion", "com.gbros.tabslite.Foo.start")))
        assertFalse(reports.onViolation(StrictModeReports.THREAD, DiskReadViolation().at("com.samsung.android.rune.InputRune.<clinit>")))
        assertFalse(reports.onViolation(StrictModeReports.THREAD, DiskReadViolation().at("android.app.ActivityThread.main")))

        assertEquals(emptyList<Pair<String, String>>(), reported)
    }
}
