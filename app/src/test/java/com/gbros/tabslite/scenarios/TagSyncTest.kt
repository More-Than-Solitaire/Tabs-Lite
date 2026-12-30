package com.gbros.tabslite.scenarios

import com.gbros.tabslite.data.tag.TagColor
import com.gbros.tabslite.data.tag.TagRepository.Change
import com.gbros.tabslite.data.tag.TagRepository.NewTag
import com.gbros.tabslite.testing.TestApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Syncing the user's tags with a Tabs Lite Pro account */
@RunWith(RobolectricTestRunner::class)
class TagSyncTest {
    /** The freshly installed app this test runs on. */
    @get:Rule
    val app = TestApp()

    /** Puts [change] on the tab [tabId] here */
    private fun TestApp.change(tabId: String, change: Change) {
        newTabScreen(tabId).onTagsChanged(change)
        settle()
    }

    /** The tags on this device with the number of songs they have */
    private fun TestApp.tagsHere(): Map<String, Int> = newManageTags().also { settle() }.state.shown().tags.associate { it.tag.name to it.songCount }

    @Test
    fun tagsMadeHereReachTheAccountWithPro() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", artistName = "Oasis")
        change(tab.tabId, Change(create = listOf(NewTag("Campfire"))))
        signIn("player")
        settle()
        assertEquals("Without Pro, tags stay on the device", emptyMap<String, Any>(), remoteTags.tags("player"))

        signInWithPro("pro-user")
        settle()
        assertEquals(mapOf("Campfire" to setOf(tab.tabId)), remoteTags.tags("pro-user"))
    }

    @Test
    fun changesOnAnotherDeviceShowUpHere() = app.scenario {
        val wonderwall = backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId
        val creep = backend.addTab(songName = "Creep", artistName = "Radiohead").tabId
        signInWithPro("pro-user")

        remoteTags.saveOnAnotherDevice("pro-user", "Campfire", listOf(wonderwall, creep))
        settle()
        assertEquals(mapOf("Campfire" to 2), tagsHere())

        remoteTags.saveOnAnotherDevice("pro-user", "Campfire", listOf(creep))
        settle()
        assertEquals(mapOf("Campfire" to 1), tagsHere())

        remoteTags.deleteOnAnotherDevice("pro-user", "Campfire")
        settle()
        assertEquals(emptyMap<String, Int>(), tagsHere())
        assertEquals("It isn't uploaded again", emptyMap<String, Any>(), remoteTags.tags("pro-user"))
    }

    @Test
    fun aColorChangedOnEitherDeviceReachesTheOther() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId
        signInWithPro("pro-user")
        change(tab, Change(create = listOf(NewTag("Campfire", TagColor.Orange.hex))))
        settle()
        assertEquals(mapOf("Campfire" to TagColor.Orange.hex), remoteTags.colors("pro-user"))

        remoteTags.saveOnAnotherDevice("pro-user", "Campfire", listOf(tab), color = "#123ABC")
        settle()
        val manage = newManageTags().also { settle() }
        assertEquals(listOf("#123ABC"), manage.state.shown().tags.map { it.tag.color })

        manage.update("Campfire", "Campfire", TagColor.Teal.hex)
        settle()
        assertEquals(mapOf("Campfire" to TagColor.Teal.hex), remoteTags.colors("pro-user"))
    }

    @Test
    fun renamingAndDeletingHereReachTheAccount() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId
        signInWithPro("pro-user")
        change(tab, Change(create = listOf(NewTag("Campfire"))))
        settle()
        val manage = newManageTags().also { settle() }

        manage.update("Campfire", "Easy")
        settle()
        assertEquals(mapOf("Easy" to setOf(tab)), remoteTags.tags("pro-user"))

        manage.delete("Easy")
        settle()
        assertEquals(emptyMap<String, Any>(), remoteTags.tags("pro-user"))
        assertEquals(emptyMap<String, Int>(), tagsHere())
    }

    @Test
    fun songsTaggedOnTwoDevicesAtOnceAreAllKept() = app.scenario {
        val (first, second, third) = listOf("First", "Second", "Third").map { backend.addTab(songName = it, artistName = "Band").tabId }
        signInWithPro("pro-user")
        change(second, Change(create = listOf(NewTag("Campfire"))))
        settle()

        remoteTags.refuseWrites = true
        change(first, Change(create = listOf(NewTag("Campfire"))))
        remoteTags.refuseWrites = false
        remoteTags.saveOnAnotherDevice("pro-user", "Campfire", listOf(second, third))
        settle()

        assertEquals(mapOf("Campfire" to setOf(first, second, third)), remoteTags.tags("pro-user"))
        assertEquals(mapOf("Campfire" to 3), tagsHere())
    }

    @Test
    fun twoTagsOfTheSameNameBecomeTheOneWithTheLowerId() = app.scenario {
        val here = backend.addTab(songName = "Here", artistName = "Band").tabId
        val there = backend.addTab(songName = "There", artistName = "Band").tabId
        for ((uid, id, kept) in listOf(Triple("low", "0".repeat(32), true), Triple("high", "f".repeat(32), false))) {
            change(here, Change(create = listOf(NewTag("Campfire"))))
            remoteTags.saveOnAnotherDevice(uid, "campfire", listOf(there), id)

            signInWithPro(uid)
            settleFor(60_000)

            assertEquals(1, remoteTags.ids(uid).size)
            assertEquals(kept, id in remoteTags.ids(uid))
            assertEquals(setOf(here, there), remoteTags.tags(uid).values.single())
            assertEquals(listOf(2), tagsHere().values.toList())

            newManageTags().also { settle() }.delete(tagsHere().keys.single())
            settle()
        }
    }

    @Test
    fun switchingToAnotherAccountAndBackDoesntDuplicateTags() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId
        signInWithPro("first")
        change(tab, Change(create = listOf(NewTag("Campfire"))))
        settle()

        signInWithPro("second")
        signInWithPro("first")
        settle()

        assertEquals(mapOf("Campfire" to 1), tagsHere())
        assertEquals(1, remoteTags.ids("first").size)
        assertEquals(1, remoteTags.ids("second").size)
    }

    @Test
    fun tagsStayHereWhenProEnds() = app.scenario {
        val tab = backend.addTab(songName = "Wonderwall", artistName = "Oasis").tabId
        signInWithPro("pro-user")
        change(tab, Change(create = listOf(NewTag("Campfire"))))
        settle()

        newAccountScreen().signOut()
        settle()

        assertEquals(mapOf("Campfire" to 1), tagsHere())
        assertEquals(mapOf("Campfire" to setOf(tab)), remoteTags.tags("pro-user"))
    }
}
