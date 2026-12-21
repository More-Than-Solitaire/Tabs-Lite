package com.gbros.tabslite.platform

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await

/**
 * The Firebase the TV answers phones through: signed in anonymously, in a Firebase app of its own, so the rest of the
 * app never sees that as somebody's account (as on tabslite.com/tv/cast).
 */
internal class CastSignalingFirebase(context: Context) {
    /** The Firebase app, made the first time a phone casts */
    private val app: FirebaseApp by lazy {
        FirebaseApp.initializeApp(context.applicationContext, FirebaseApp.getInstance().options, "tv-cast")
    }

    /** Its Firestore */
    fun firestore(): FirebaseFirestore = FirebaseFirestore.getInstance(app)

    /** The anonymous account's uid, signing in the first time; the account is kept, so there's one per TV */
    suspend fun signIn(): String {
        val auth = FirebaseAuth.getInstance(app)
        val user = auth.currentUser ?: auth.signInAnonymously().await().user
        return checkNotNull(user) { "Anonymous sign-in gave no user" }.uid
    }
}
