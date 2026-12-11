package com.gbros.tabslite.ui

import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tuner.TunerInstrument
import com.gbros.tabslite.data.tuner.Tuning
import com.gbros.tabslite.ui.tab.TabUiState
import com.gbros.tabslite.ui.tuner.TuningPickerUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What the screens show with and without accounts, for states the scenario tests can't reach in an
 * edition without them (nobody can open a private tab or save a custom tuning there)
 */
class EditionUiStateTest {
    private val privateTab = Tab(tabId = "t1", songId = "s1", status = Tab.STATUS_PRIVATE)

    @Test
    fun aPrivateTabIsSharedWithPeopleOnlyWithAccounts() {
        val withAccounts = TabUiState(tab = privateTab, accountsAvailable = true)
        assertTrue(withAccounts.sharesPrivateTab)
        assertFalse(withAccounts.showRating)

        val withoutAccounts = TabUiState(tab = privateTab, accountsAvailable = false)
        assertFalse(withoutAccounts.sharesPrivateTab)
        assertFalse(withoutAccounts.showRating)
    }

    @Test
    fun editingOpensTheWebsiteOnlyWithoutAccounts() {
        val tab = Tab(tabId = "t 1", songId = "s/1")
        assertNull(TabUiState(tab = tab, accountsAvailable = true).newVersionOnWebUrl)
        assertEquals("https://tabslite.com/create/tab?song=s%2F1&from=t%201", TabUiState(tab = tab, accountsAvailable = false).newVersionOnWebUrl)
        assertEquals("https://tabslite.com/create/tab?song=s%2F1&fix=t%201", TabUiState(tab = tab, accountsAvailable = false).suggestFixOnWebUrl)
        // nothing to edit until the tab loads
        assertNull(TabUiState(accountsAvailable = false).newVersionOnWebUrl)
    }

    @Test
    fun customTuningsAreLeftOutWithoutPro() {
        val custom = Tuning("custom_1", TunerInstrument.Guitar, listOf(40, 45, 50, 55, 59, 62), isPlus = true, customName = "Double drop D")

        val withPro = TuningPickerUiState(customTunings = listOf(custom), proAvailable = true)
        assertEquals(listOf(custom), withPro.customTuningsFor(TunerInstrument.Guitar))
        assertEquals(withPro.presetsFor(TunerInstrument.Guitar).size + 1, withPro.tuningCount(TunerInstrument.Guitar))

        val withoutPro = TuningPickerUiState(customTunings = listOf(custom), proAvailable = false)
        assertEquals(emptyList(), withoutPro.customTuningsFor(TunerInstrument.Guitar))
        assertEquals(withoutPro.presetsFor(TunerInstrument.Guitar).size, withoutPro.tuningCount(TunerInstrument.Guitar))
    }

    @Test
    fun anInviteIsOnlyJoinedWithAccounts() {
        val secret = SharingRules.newSecret()
        assertEquals(secret, SharingRules.inviteToJoin(secret, accountsAvailable = true))
        assertNull(SharingRules.inviteToJoin(secret, accountsAvailable = false))
        assertNull(SharingRules.inviteToJoin("not-a-secret", accountsAvailable = true))
        assertNull(SharingRules.inviteToJoin(null, accountsAvailable = true))
    }
}
