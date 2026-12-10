package com.gbros.tabslite

import com.gbros.tabslite.audio.AudioInput
import com.gbros.tabslite.audio.AudioOutput
import com.gbros.tabslite.data.AccountAuth
import com.gbros.tabslite.data.AccountFunctions
import com.gbros.tabslite.data.AccountUser
import com.gbros.tabslite.data.EntitlementSource
import com.gbros.tabslite.data.GoogleSignIn
import com.gbros.tabslite.data.ProPurchases
import com.gbros.tabslite.data.UiHost
import com.gbros.tabslite.data.chord.ChordNotation
import com.gbros.tabslite.data.sync.RemotePlaylistStore
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.ui.tab.TabPdfWriter
import com.gbros.tabslite.utilities.DocumentFiles
import com.gbros.tabslite.utilities.FeedbackSender
import com.gbros.tabslite.utilities.Screenshot
import com.gbros.tabslite.utilities.UserFeedback
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf

// Stand-ins for the platform services the iOS app doesn't implement yet, so it can run on the
// shared data layer in the meantime: nobody is signed in, Pro can't be bought, and there's no
// microphone, speaker, files or PDF. Each is replaced by a real implementation as it's bound (see
// ios/INTEGRATION.md, "Status"), and deleted once nothing uses it.

/**
 * Nobody is signed in, and signing in isn't possible
 */
object SignedOutAccountAuth : AccountAuth {
    override val currentUser: StateFlow<AccountUser?> = MutableStateFlow(null)

    override suspend fun signInWithGoogleIdToken(idToken: String) = unavailable()

    override suspend fun sendSignInLinkToEmail(email: String, continueUrl: String) = unavailable()

    override fun isSignInWithEmailLink(link: String): Boolean = false

    override suspend fun signInWithEmailLink(email: String, link: String) = unavailable()

    override fun signOut() = Unit

    private fun unavailable(): Nothing = throw UnsupportedOperationException("Signing in isn't available in this build")
}

object NoGoogleSignIn : GoogleSignIn {
    override val isAvailable: Boolean = false

    override suspend fun requestIdToken(host: UiHost): GoogleSignIn.Result = GoogleSignIn.Result.NoAccount

    override suspend fun clearCredentials() = Unit
}

object NoEntitlements : EntitlementSource {
    override fun observe(uid: String): Flow<EntitlementSource.Update> = flowOf(EntitlementSource.Update.Loaded(null))
}

object NoAccountFunctions : AccountFunctions {
    override suspend fun linkPlayPurchase(purchaseToken: String, productId: String) = unavailable()

    override suspend fun deleteAccount() = unavailable()

    private fun unavailable(): Nothing = throw AccountFunctions.FunctionException("UNAVAILABLE", "Not available in this build")
}

/**
 * A store with no Pro subscription to sell
 */
object NoProPurchases : ProPurchases {
    override val product: StateFlow<ProPurchases.Product?> = MutableStateFlow(null)
    override val purchase: StateFlow<ProPurchases.Purchase?> = MutableStateFlow(null)
    override val purchaseFailed: StateFlow<Boolean> = MutableStateFlow(false)

    override fun start() = Unit

    override fun launchPurchase(host: UiHost, obfuscatedAccountId: String): Boolean = false
}

/**
 * Playlists aren't synced, since nobody can sign in
 */
object NoRemotePlaylists : RemotePlaylistStore {
    override fun observeOwned(uid: String): Flow<RemotePlaylistStore.Snapshot> = emptyFlow()

    override suspend fun getOrCreateFavoritesId(uid: String, newId: () -> String): String = unavailable()

    override fun merge(id: String, fields: Map<String, Any>, onRejected: (Exception) -> Unit) = Unit

    override suspend fun mergeAndWait(id: String, fields: Map<String, Any>) = unavailable()

    override suspend fun update(id: String, field: String, value: Any) = unavailable()

    override suspend fun existsOnServer(id: String): Boolean = unavailable()

    override suspend fun read(id: String): Map<String, Any?>? = unavailable()

    override suspend fun readInvite(id: String, secret: String): SharingRules.Invite? = unavailable()

    override suspend fun createInvite(id: String, secret: String, invite: SharingRules.Invite) = unavailable()

    override suspend fun join(id: String, uid: String, access: Map<String, Any>) = unavailable()

    override suspend fun removeMember(id: String, uid: String) = unavailable()

    override suspend fun readAccess(id: String): List<SharingRules.Access> = unavailable()

    override suspend fun readAccess(id: String, uid: String): SharingRules.Access? = unavailable()

    private fun unavailable(): Nothing = throw UnsupportedOperationException("Playlist sync isn't available in this build")
}

/**
 * A microphone that hears nothing
 */
object NoAudioInput : AudioInput {
    override val sampleRate: Int = 44_100

    override fun windows(windowSize: Int, hopSize: Int): Flow<FloatArray> = emptyFlow()
}

fun noAudioOutput(): AudioOutput = AudioOutput.None

object NoDocumentFiles : DocumentFiles {
    override fun readText(document: String): String? = null

    override fun write(document: String, bytes: ByteArray) = throw UnsupportedOperationException("Files aren't available in this build")

    override fun delete(document: String) = Unit
}

object NoTabPdfWriter : TabPdfWriter {
    override fun write(title: String, transposedContent: String, notation: ChordNotation): ByteArray =
        throw UnsupportedOperationException("PDF export isn't available in this build")
}

object NoFeedback : FeedbackSender {
    override fun send(feedback: UserFeedback, screenshot: Screenshot?) = Unit
}
