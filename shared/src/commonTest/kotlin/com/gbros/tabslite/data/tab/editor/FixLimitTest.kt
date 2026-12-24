package com.gbros.tabslite.data.tab.editor

import com.gbros.tabslite.data.tab.Tab
import kotlin.test.Test
import kotlin.test.assertEquals

/** What a fix may change. `web/test/fixLimit.test.ts` has the same cases. */
class FixLimitTest {
    /** The limit for a tab with this many [votes] averaging [rating] */
    private fun limit(votes: Int, rating: Double, isAuthor: Boolean = false) = FixLimit.of(votes, rating, isAuthor)

    @Test
    fun theMoreRatingsTheLessAFixMayChange() {
        assertEquals(FixLimit.AnyMistake, limit(0, 0.0))
        assertEquals(FixLimit.AnyMistake, limit(9, 4.5))
        assertEquals(FixLimit.TextOnly, limit(10, 4.5))
        assertEquals(FixLimit.TextOnly, limit(99, 4.5))
        assertEquals(FixLimit.ObviousTypos, limit(100, 4.5))
        assertEquals(FixLimit.DetailsOnly, limit(100, 4.7))
    }

    @Test
    fun aLowAverageAllowsMoreAndAVeryHighOneLess() {
        assertEquals(FixLimit.AnyMistake, limit(50, 3.4))
        assertEquals(FixLimit.TextOnly, limit(500, 3.4))
        assertEquals(FixLimit.TextOnly, limit(5, 4.9))
        assertEquals(FixLimit.ObviousTypos, limit(50, 4.9))
        assertEquals(FixLimit.DetailsOnly, limit(5000, 5.0))
    }

    @Test
    fun theAuthorMayChangeMore() {
        assertEquals(FixLimit.AnyMistake, limit(50, 4.5, isAuthor = true))
        assertEquals(FixLimit.ObviousTypos, limit(100, 4.7, isAuthor = true))
        val tab = Tab(tabId = "t1", votes = 50, rating = 4.5, contributorUserId = "alice")
        assertEquals(FixLimit.AnyMistake, FixLimit.of(tab, uid = "alice", isModerator = false))
        assertEquals(FixLimit.TextOnly, FixLimit.of(tab, uid = null, isModerator = false))
    }

    @Test
    fun aModeratorsFixHasNoLimit() {
        assertEquals(FixLimit.NoLimit, FixLimit.of(Tab(tabId = "t1", votes = 5000, rating = 5.0), uid = "mod", isModerator = true))
    }
}
