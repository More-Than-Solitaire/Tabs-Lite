package com.gbros.tabslite.data.tab.editor

import com.gbros.tabslite.data.tab.Tab

/**
 * What moderators approve in a fix to a tab: less the more people rely on it. The backend decides (`strictness` in its
 * `moderation.ts`), and the website has the same rules in `web/src/model/fixLimit.ts`: change all three together.
 */
enum class FixLimit {
    /** Typos, misplaced or clearly wrong chords, and the tuning, capo or difficulty (the backend's strictness 1 and 2) */
    AnyMistake,

    /** Typos, spacing, and moving notes to the description (3) */
    TextOnly,

    /** Obvious lyric typos, a tuning or capo that doesn't match the tab, and moving notes to the description (4) */
    ObviousTypos,

    /** As [ObviousTypos], without the lyrics (5) */
    DetailsOnly,

    /** Anything: a moderator's fix isn't reviewed */
    NoLimit;

    companion object {
        /** What a fix to [tab] by the user with [uid] (null when signed out) may change */
        fun of(tab: Tab, uid: String?, isModerator: Boolean): FixLimit =
            if (isModerator) NoLimit else of(tab.votes, tab.rating, isAuthor = tab.isWrittenBy(uid))

        /** What a fix to a tab with this many [votes], averaging [rating] stars, may change; [isAuthor] if it's by who wrote the tab */
        fun of(votes: Int, rating: Double, isAuthor: Boolean): FixLimit {
            var strictness = when {
                votes <= 0 -> 1
                votes < 10 -> 2
                votes < 100 -> 3
                rating >= 4.7 -> 5
                else -> 4
            }
            if (votes > 0 && rating < 3.5) strictness--
            if (rating >= 4.9) strictness++
            if (isAuthor) strictness--
            return when {
                strictness <= 2 -> AnyMistake
                strictness == 3 -> TextOnly
                strictness == 4 -> ObviousTypos
                else -> DetailsOnly
            }
        }
    }
}
