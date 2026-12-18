package com.gbros.tabslite.data

import kotlinx.coroutines.test.runTest
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.test.Test
import kotlinx.io.IOException
import kotlin.random.Random

/** Tests of [DeviceId] */
class DeviceIdTest {
    /** Stands in for the preferences table, which outlives each app run */
    private class Storage {
        /** The saved device ID, null until one is saved */
        var saved: String? = null
        /** Whether loading and saving throw an `IOException`, like a full disk */
        var failing = false

        /** A [DeviceId] for a new app run, loading and saving [saved] */
        fun newRun() = DeviceId(
            load = { if (failing) throw IOException("disk full") else saved },
            save = { if (failing) throw IOException("disk full") else saved = it },
        )
    }

    @Test
    fun theDeviceIdStaysTheSameBetweenAppRuns() = runTest {
        val storage = Storage()

        val firstRun = storage.newRun().get()
        val secondRun = storage.newRun().get()

        assertTrue(DeviceId.isValid(firstRun))
        assertEquals(firstRun, secondRun)
    }

    @Test
    fun theDeviceIdStaysTheSameWithinOneRun() = runTest {
        val deviceId = Storage().newRun()

        assertEquals(deviceId.get(), deviceId.get())
    }

    @Test
    fun anUnreadableSavedIdIsReplaced() = runTest {
        val storage = Storage().apply { saved = "not a device id" }

        val id = storage.newRun().get()

        assertTrue(DeviceId.isValid(id))
        assertEquals(id, storage.saved)
    }

    @Test
    fun withoutStorageTheIdStillStaysTheSameForTheRun() = runTest {
        val deviceId = Storage().apply { failing = true }.newRun()

        val id = deviceId.get()

        assertTrue(DeviceId.isValid(id))
        assertEquals(id, deviceId.get())
    }

    @Test
    fun newIdsUseEveryHexDigit() {
        val random = Random(79)
        val digits = (1..100).flatMap { DeviceId.generate(random).toList() }.toSet()

        assertEquals("0123456789abcdef".toSet(), digits)
        assertNotEquals(DeviceId.generate(random), DeviceId.generate(random))
    }
}
