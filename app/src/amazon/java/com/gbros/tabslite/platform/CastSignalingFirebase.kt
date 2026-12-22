package com.gbros.tabslite.platform

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import kotlinx.coroutines.tasks.await

/**
 * The Firebase the TV answers phones through: signed in anonymously, in a Firebase app of its own, so the rest of the
 * app never sees that as somebody's account (as on tabslite.com/cast).
 */
internal class CastSignalingFirebase(context: Context) {
    /** The Firebase app, made the first time a phone casts */
    private val app: FirebaseApp by lazy {
        FirebaseApp.initializeApp(context.applicationContext, FirebaseApp.getInstance().options, "tv-cast")
    }

    /** Its Firestore, set up the first time as settings can't change once it's used */
    private val firestore: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(app).apply {
            // offers and answers are read once, and a disk cache would fail when the TV's storage is full
            firestoreSettings = FirebaseFirestoreSettings.Builder(firestoreSettings).setLocalCacheSettings(MemoryCacheSettings.newBuilder().build()).build()
        }
    }

    /** Its Firestore, which caches nothing on disk */
    fun firestore(): FirebaseFirestore = firestore

    /** The anonymous account's uid, signing in the first time; the account is kept, so there's one per TV */
    suspend fun signIn(): String {
        val auth = FirebaseAuth.getInstance(app)
        val user = auth.currentUser ?: auth.signInAnonymously().await().user
        return checkNotNull(user) { "Anonymous sign-in gave no user" }.uid
    }
}
