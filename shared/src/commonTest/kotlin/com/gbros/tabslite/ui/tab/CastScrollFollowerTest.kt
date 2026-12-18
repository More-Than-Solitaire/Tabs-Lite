package com.gbros.tabslite.ui.tab

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tests of [CastScrollFollower] */
class CastScrollFollowerTest {
    @Test
    fun nothingToFollowBeforeTheTvSays() {
        assertNull(CastScrollFollower().target(0))
    }

    @Test
    fun aStillTvIsWhereItSays() {
        val follower = CastScrollFollower()
        follower.onTvPosition(4f, nowMs = 0, autoscrolling = false)
        assertEquals(4f, follower.target(500))
    }

    @Test
    fun anAutoscrollingTvIsFollowedBetweenItsUpdates() {
        val follower = CastScrollFollower()
        follower.onTvPosition(1f, nowMs = 0, autoscrolling = true)
        follower.onTvPosition(1.1f, nowMs = 100, autoscrolling = true)
        assertEquals(1.15f, follower.target(150)!!, 0.001f)
    }

    @Test
    fun theGuessStopsShortOfRunningAway() {
        val follower = CastScrollFollower(maxGuessMs = 400)
        follower.onTvPosition(1f, nowMs = 0, autoscrolling = true)
        follower.onTvPosition(1.1f, nowMs = 100, autoscrolling = true)
        assertEquals(1.5f, follower.target(10_000)!!, 0.001f)
    }

    @Test
    fun aJumpIsNotAutoscrollSpeed() {
        val follower = CastScrollFollower()
        follower.onTvPosition(1f, nowMs = 0, autoscrolling = true)
        follower.onTvPosition(1.1f, nowMs = 100, autoscrolling = true)
        follower.onTvPosition(9f, nowMs = 200, autoscrolling = true)
        assertEquals(9.05f, follower.target(250)!!, 0.001f)
    }

    @Test
    fun theUserLeadsUntilTheTvCatchesUp() {
        val follower = CastScrollFollower()
        follower.onTvPosition(1f, nowMs = 0, autoscrolling = false)
        follower.onUserScrolled(6f, nowMs = 100)
        assertTrue(follower.leading)
        assertNull(follower.target(100))
        // sent before the TV got the user's scrolling
        follower.onTvPosition(1.2f, nowMs = 150, autoscrolling = false)
        assertNull(follower.target(150))
        follower.onTvPosition(6.1f, nowMs = 300, autoscrolling = false)
        assertFalse(follower.leading)
        assertEquals(6.1f, follower.target(300))
    }

    @Test
    fun aTvThatNeverCatchesUpIsFollowedAgainAfterAWhile() {
        val follower = CastScrollFollower(graceMs = 1_000)
        follower.onUserScrolled(6f, nowMs = 0)
        follower.onTvPosition(2f, nowMs = 1_500, autoscrolling = false)
        assertNotNull(follower.target(1_500))
    }
}
