package com.gbros.tabslite.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProFeatureTest {
    @Test
    fun theAppleMessagesSayWhichFeatureTheyAreAbout() {
        assertEquals(ProFeature.ChordTuning, ProFeature.ofMessage("message_tuning_pro_needed", inTuner = false))
        assertEquals(ProFeature.TunerTuning, ProFeature.ofMessage("message_tuning_pro_needed", inTuner = true))
        assertEquals(ProFeature.Invite, ProFeature.ofMessage("message_invite_pro_needed", inTuner = false))
        assertNull(ProFeature.ofMessage("message_something_else", inTuner = false))
    }

    @Test
    fun onlySettingsThatNeedProAreInEffect() {
        assertEquals(emptyList(), Settings().proFeaturesInEffect())
        assertEquals(listOf(ProFeature.ButtonOpacity, ProFeature.Simplify), Settings(autoscrollButtonOpacity = 0.9f, chordSimplifyCustom = true).proFeaturesInEffect())
    }
}
