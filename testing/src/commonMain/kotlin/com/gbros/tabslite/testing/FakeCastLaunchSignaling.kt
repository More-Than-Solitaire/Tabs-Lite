package com.gbros.tabslite.testing

import com.gbros.tabslite.data.cast.CastAnswerSignaling
import com.gbros.tabslite.data.cast.CastCodeNotFoundException
import com.gbros.tabslite.data.cast.CastLaunchId
import com.gbros.tabslite.data.cast.CastLaunchSignaling
import kotlinx.coroutines.CompletableDeferred

/** The pairing documents between a phone and the TV app it launches, both sides of them, kept in memory */
class FakeCastLaunchSignaling : CastLaunchSignaling, CastAnswerSignaling {
    /** The offers waiting or answered, by launch ID; one is gone once its phone has the answer or gave up */
    val offers = mutableMapOf<String, String>()

    /** The answers TVs wrote, by launch ID; stays after the phone has it */
    val answers = mutableMapOf<String, CompletableDeferred<String>>()

    override suspend fun offer(offer: String, launch: suspend (launchId: String) -> Unit): String {
        val id = CastLaunchId.new()
        offers[id] = offer
        try {
            launch(id)
            return answers.getOrPut(id) { CompletableDeferred() }.await()
        } finally {
            offers -= id
        }
    }

    override suspend fun offer(launchId: String): String = offers[launchId] ?: throw CastCodeNotFoundException("There's no offer")

    override suspend fun answer(launchId: String, answer: String) {
        answers.getOrPut(launchId) { CompletableDeferred() }.complete(answer)
    }
}
