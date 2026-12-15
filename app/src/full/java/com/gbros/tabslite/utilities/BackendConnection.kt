package com.gbros.tabslite.utilities

import com.gbros.tabslite.data.DeviceId
import com.gbros.tabslite.data.SearchSuggestions
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.servertypes.ArtistRequestType
import com.gbros.tabslite.data.servertypes.SearchRequestType
import com.gbros.tabslite.data.servertypes.ServerTimestampType
import com.gbros.tabslite.data.servertypes.SongRequestType
import com.gbros.tabslite.data.servertypes.TabEditRequestType
import com.gbros.tabslite.data.servertypes.TabRequestType
import com.gbros.tabslite.data.servertypes.TabRequestTypeFields
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.platform.firestoreCall
import com.gbros.tabslite.platform.toPlain
import com.google.firebase.Timestamp
import java.util.Date
import com.gbros.tabslite.utilities.TabsBackend.NoInternetException
import com.gbros.tabslite.utilities.TabsBackend.SearchException
import com.gbros.tabslite.utilities.TabsBackend.TabFetchException
import com.gbros.tabslite.utilities.TabsBackend.UnavailableForLegalReasonsException
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Filter
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.toObject
import com.google.firebase.functions.functions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlin.time.Clock
import kotlinx.serialization.SerializationException

/**
 * The API interface handling all API-specific logic to get data from the server (or send to the server)
 */
object BackendConnection : TabsBackend {
    //#region private data

    private val db = Firebase.firestore

    /** Firestore rejects 'in' queries with more than 30 comparison values */
    private const val FIRESTORE_MAX_IN_VALUES = 30

    /** The statuses of tabs anyone can read */
    private val PUBLIC_STATUSES = listOf("approved", Tab.STATUS_PENDING)

    /**
     * How many tabs one query fetches when nobody is signed in: two disjunctions per tab (approved
     * or pending), and Firestore allows 30
     */
    private const val SIGNED_OUT_TABS_PER_QUERY = 15

    //#endregion

    //#region public data

    /**
     * The client ID sent to ultimate-guitar.com (see [UltimateGuitarApi.deviceIdSource])
     */
    var deviceIdSource: DeviceId
        get() = UltimateGuitarApi.deviceIdSource
        set(value) { UltimateGuitarApi.deviceIdSource = value }

    /**
     * Keep Firestore's cache in memory instead of on disk, for when the device storage is full
     * (Firestore stops the app when it can't write its disk cache). Only works before Firestore is
     * first used.
     */
    fun keepCacheInMemory() {
        try {
            db.firestoreSettings = FirebaseFirestoreSettings.Builder(db.firestoreSettings)
                .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                .build()
        } catch (ex: IllegalStateException) {
            AppLog.w(TAG, "Firestore was already used, so its cache stays on disk", ex)
        }
    }

    //#endregion

    //#region public methods

    // search, suggestions and Popular come from ultimate-guitar.com, in the shared module

    override suspend fun searchSuggest(query: String): SearchSuggestions? = UltimateGuitarApi.searchSuggest(query)

    override suspend fun search(title: String, artistId: String?, page: Int, types: Set<TabType>): SearchRequestType =
        UltimateGuitarApi.search(title, artistId, page, types)

    override suspend fun fetchTopTabs(): List<Tab> = UltimateGuitarApi.fetchTopTabs()

    /**
     * Create a new song in the database, as the signed in user.
     *
     * @param [song] the song to create.
     *
     * @return The ID of the created song
     */
    override suspend fun createSong(song: SongRequestType): String {
        val uid = signedInUidForSubmitting()
        require(song.song_name.isNotBlank()) { "Song name cannot be blank" }
        require(song.artist_name.isNotBlank()) { "Artist name cannot be blank" }
        require(song.artist_id.isNotBlank()) { "Artist ID cannot be blank - ensure the artist has been created first." }
        require(song.song_genre.isNotBlank()) { "Song genre cannot be blank" }

        // check if an existing song exists with the same name and artist
        val query = db.collection("songs")
            .whereEqualTo("song_name", song.song_name)
            .whereEqualTo("artist_name", song.artist_name)
            .whereEqualTo("artist_id", song.artist_id)
            .whereEqualTo("song_genre", song.song_genre)
            .limit(1)
        val querySnapshot = query.get().await()
        if (!querySnapshot.isEmpty) {
            return querySnapshot.documents[0].id
        }

        val newSongRef = db.collection("songs").document()
        song.song_id = newSongRef.id
        song.created_by = uid
        newSongRef.set(song).await()
        AppLog.v(TAG, "Created song ${newSongRef.id}")
        return newSongRef.id
    }

    /**
     * Get the artist ID of the artist with the passed name.
     *
     * @param [artistName] the name of the artist
     *
     * @return The ID of the artist with the passed name
     *
     * @throws NotFoundException if the artist with the passed name is not found in the database
     */
    override suspend fun fetchArtistId(artistName: String): String {
        if (artistName.isBlank()) return ""

        val artistCollectionRef = db.collection("artists")
        val query = artistCollectionRef
            .whereEqualTo("artist_name", artistName)
            .limit(1)
        val querySnapshot = query.get().await()
        if (querySnapshot.isEmpty) {
            throw NotFoundException("Artist $artistName not found in database")
        }

        return querySnapshot.documents[0].id
    }

    override suspend fun fetchSongDetails(songId: String): SongRequestType? {
        if (songId.isBlank()) return null

        val songRef = db.collection("songs").document(songId)
        val song = songRef.get().await()
        if (!song.exists()) {
            return null
        }

        return song.toObject<SongRequestType>()
    }

    /**
     * Create a new artist in the database, as the signed in user.
     *
     * @param [artistName] the name of the artist
     *
     * @return The ID of the created artist
     */
    override suspend fun createArtist(artistName: String): String {
        val uid = signedInUidForSubmitting()
        val newArtistRef = db.collection("artists").document()
        val newArtist = ArtistRequestType(artist_name = artistName, artist_id = newArtistRef.id, created_by = uid)
        newArtistRef.set(newArtist).await()
        return newArtistRef.id
    }

    /**
     * Create a new tab in the database, as the signed in user. Fetches song info to insert into tab.
     *
     * @param [tab] the tab to create. `id`, `artist_id`, `artist_name`, `song_genre`, `song_name`, `status`, `readers`
     * and `contributor` fields not respected.
     *
     * @return The ID of the created tab
     */
    override suspend fun createTab(tab: TabRequestType, isPrivate: Boolean): Tab {
        val uid = signedInUidForSubmitting()
        // contributor names aren't shown, so only the uid is stored
        tab.contributor = TabRequestType.ContributorInfo(user_id = uid, username = "")
        // a private tab starts readable by its author only; a pending one has no readers
        tab.status = if (isPrivate) Tab.STATUS_PRIVATE else Tab.STATUS_PENDING
        tab.readers = if (isPrivate) listOf(uid) else emptyList()
        tab.shared_via = emptyList()

        // fetch song info to insert into tab
        val songDetails = db.collection("songs").document(tab.song_id).get().await().data
            ?: throw NotFoundException("Song ${tab.song_id} not found in database")

        tab.artist_id = songDetails["artist_id"] as String
        tab.artist_name = songDetails["artist_name"] as String
        tab.song_genre = songDetails["song_genre"] as String
        tab.song_name = songDetails["song_name"] as String

        // set the date to now as an int
        tab.date = Clock.System.now().toEpochMilliseconds()

        val newTabRef = db.collection("tabs").document()
        tab.id = newTabRef.id
        newTabRef.set(TabRequestTypeFields.toFields(tab)).await()
        AppLog.v(TAG, "Created ${tab.status} tab ${newTabRef.id}")
        return tab.toTab()
    }

    override suspend fun updateOwnTab(update: TabEditRequestType) = withContext(Dispatchers.IO) {
        signedInUidForSubmitting()
        db.collection("tabs").document(update.tab_id).update(
            mapOf(
                "content" to update.content,
                "version_description" to update.version_description,
                "difficulty" to update.difficulty,
                "tuning" to update.tuning,
                "capo" to update.capo,
                // the rules need it, so reviewers can see when a tab changed during review
                "updated_at" to FieldValue.serverTimestamp(),
            )
        ).await()
        AppLog.v(TAG, "Updated own tab ${update.tab_id}")
        Unit
    }

    override suspend fun setOwnTabStatus(tabId: String, status: OwnTabStatus) = withContext(Dispatchers.IO) {
        val uid = signedInUidForSubmitting()
        val fields = mutableMapOf<String, Any>(
            "status" to status.serverName,
            "updated_at" to FieldValue.serverTimestamp(),
        )
        // the author must be a reader of a private tab; one created pending has no readers yet
        if (status == OwnTabStatus.Private) fields["readers"] = FieldValue.arrayUnion(uid)
        db.collection("tabs").document(tabId).update(fields).await()
        AppLog.v(TAG, "Set own tab $tabId to ${status.serverName}")
        Unit
    }

    override suspend fun deleteOwnTab(tabId: String) = withContext(Dispatchers.IO) {
        signedInUidForSubmitting()
        firestoreCall {
            // the rules for these need the tab to exist, so they go first; ten at a time, to stay
            // under the rules' limit on document reads
            val children = listOf(tabAccess(tabId), tabInvites(tabId)).flatMap { collection ->
                collection.get(Source.SERVER).await().documents.map { it.reference }
            }
            for (chunk in children.chunked(10)) {
                db.batch().also { batch -> chunk.forEach { batch.delete(it) } }.commit().await()
            }
            db.collection("tabs").document(tabId).delete().await()
        }
        AppLog.v(TAG, "Deleted own tab $tabId")
        Unit
    }

    //#region sharing private tabs with people

    private fun tabInvites(tabId: String) = db.collection("tabs").document(tabId).collection(SharingRules.INVITES_COLLECTION)

    private fun tabAccess(tabId: String) = db.collection("tabs").document(tabId).collection(SharingRules.ACCESS_COLLECTION)

    override suspend fun createTabInvite(tabId: String, secret: String, invite: SharingRules.Invite) = withContext(Dispatchers.IO) {
        firestoreCall {
            tabInvites(tabId).document(secret).set(mapOf("by" to invite.by, "expiresAt" to Timestamp(Date(invite.expiresAtMs)))).await()
        }
        AppLog.v(TAG, "Created an invite to tab $tabId")
        Unit
    }

    override suspend fun fetchTabInvite(tabId: String, secret: String): SharingRules.Invite? = withContext(Dispatchers.IO) {
        firestoreCall { SharingRules.parseInvite(tabInvites(tabId).document(secret).get(Source.SERVER).await().data?.toPlain()) }
    }

    override suspend fun joinTab(tabId: String, uid: String, access: Map<String, Any>) = withContext(Dispatchers.IO) {
        firestoreCall {
            db.batch()
                .set(tabAccess(tabId).document(uid), access + ("joinedAt" to FieldValue.serverTimestamp()))
                .update(db.collection("tabs").document(tabId), SharingRules.READERS_FIELD, FieldValue.arrayUnion(uid))
                .commit().await()
        }
        AppLog.v(TAG, "Joined tab $tabId")
        Unit
    }

    override suspend fun removeTabReader(tabId: String, uid: String) = withContext(Dispatchers.IO) {
        val me = signedInUidForSubmitting()
        // a reader leaving changes only the readers; the author's changes also say when they made them
        val change = if (uid == me) {
            mapOf<String, Any>(SharingRules.READERS_FIELD to FieldValue.arrayRemove(uid))
        } else {
            mapOf(SharingRules.READERS_FIELD to FieldValue.arrayRemove(uid), "updated_at" to FieldValue.serverTimestamp())
        }
        firestoreCall {
            db.batch()
                .update(db.collection("tabs").document(tabId), change)
                .delete(tabAccess(tabId).document(uid))
                .commit().await()
        }
        AppLog.v(TAG, "Removed a reader from tab $tabId")
        Unit
    }

    override suspend fun fetchTabAccess(tabId: String): List<SharingRules.Access> = withContext(Dispatchers.IO) {
        firestoreCall {
            tabAccess(tabId).get(Source.SERVER).await().documents.map { document -> SharingRules.parseAccess(document.id, document.data.orEmpty().toPlain()) }
        }
    }

    override suspend fun fetchTabAccess(tabId: String, uid: String): SharingRules.Access? = withContext(Dispatchers.IO) {
        firestoreCall { tabAccess(tabId).document(uid).get(Source.SERVER).await().data?.let { SharingRules.parseAccess(uid, it.toPlain()) } }
    }

    override suspend fun shareTabVia(tabId: String, playlistId: String) = withContext(Dispatchers.IO) {
        signedInUidForSubmitting()
        firestoreCall {
            db.collection("tabs").document(tabId).update(
                mapOf(
                    SharingRules.SHARED_VIA_FIELD to FieldValue.arrayUnion(playlistId),
                    "updated_at" to FieldValue.serverTimestamp(),
                )
            ).await()
        }
        AppLog.v(TAG, "Shared tab $tabId through playlist $playlistId")
        Unit
    }

    //#endregion

    /**
     * Retrieves chord charts for the passed list of chords from the internet API, and returns a map
     * from each chord name passed to the list of chord charts
     *
     * @param chordIds: List of chord names to fetch.  E.g. A#m7, Gsus, A
     * @param tuning: The instrument and tuning to fetch chords for.
     * @param tabId: The tab the chords are on, if any, for reports of missing shapes.
     *
     * @return Map from chord ID to the list of [ChordVariation] for that chord
     */
    override suspend fun fetchChordVariations(
        chordIds: List<String>,
        tuning: ChordTuning,
        tabId: String?,
    ): Map<String, List<ChordVariation>> = withContext(Dispatchers.IO) {
        // piano chords are generated locally (PianoChord), so they have no Firestore id
        val instrumentPath = tuning.instrument.firestoreId
        if (chordIds.isEmpty() || instrumentPath == null) {
            return@withContext emptyMap()
        }

        val chordVariationsCollection = db.collection("chordVariations")
            .document(instrumentPath)
            .collection(tuning.notes)

        // Firestore 'in' queries support at most 30 comparison values, so query in chunks
        val fetched = mutableSetOf<String>() // chords whose query succeeded, found or not
        val allChords = chordIds.map { it.toString() }.distinct().chunked(FIRESTORE_MAX_IN_VALUES).flatMap { chunk ->
            try {
                chordVariationsCollection.whereIn("chord", chunk).get().await().toList().also { fetched += chunk }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Failed to fetch chord variations for $chunk.", ex)
                ChordFetchReports.queryFailed(chunk, tuning, tabId, ex)
                emptyList()
            }
        }

        val resultMap = mutableMapOf<String, List<ChordVariation>>()

        for (documentSnapshot in allChords) {
            try {
                val chordDoc = TabRequestTypeFields.chord(documentSnapshot.data.orEmpty())
                resultMap[chordDoc.chord] = chordDoc.variations.map { variation -> variation.toChordVariation(chordDoc.chord, tuning) }
            } catch (ex: Exception) {
                // Log the exception and continue to the next chord
                AppLog.e(TAG, "Failed to fetch chord variation for '${documentSnapshot.id}'.", ex)
                ChordFetchReports.unreadable(documentSnapshot.id, tuning, tabId, ex)
            }
        }

        // the server has no shapes for these chords in this tuning. They're fetched again next
        // time, since nothing is stored for them.
        val notFound = fetched.filter { it !in resultMap }
        if (notFound.isNotEmpty()) {
            AppLog.w(TAG, "No chord variations for $notFound on ${tuning.instrument} in ${tuning.notes} (tab $tabId)")
            notFound.forEach { ChordFetchReports.notFound(it, tuning, tabId) }
        }

        return@withContext resultMap
    }

    /**
     * The signed-in user's own tabs among [tabIds] that were taken down after a copyright notice
     * (status `takedown`): the Firestore rules keep them readable by their author only, as private
     * tabs, so the public status filter never returns them
     */
    private suspend fun fetchOwnTakenDownTabs(tabIds: List<String>): List<DocumentSnapshot> {
        val uid = Firebase.auth.currentUser?.uid
        if (tabIds.isEmpty() || uid == null) return emptyList()
        return try {
            db.collection("tabs")
                .whereEqualTo("status", "takedown")
                .whereEqualTo("contributor.user_id", uid)
                .whereIn("id", tabIds)
                .get(Source.SERVER).await().documents
        } catch (ex: FirebaseFirestoreException) {
            // denied before the rules allowing this are live; offline is reported by the public query
            AppLog.w(TAG, "Couldn't check for the user's taken-down tabs (${ex.code})", ex)
            emptyList()
        }
    }

    /**
     * Set once Firestore rejects the signed-in query for public and private tabs at once (a missing
     * index, or rules that don't allow it), so later fetches go straight to [fetchReadableTabsSeparately]
     */
    @Volatile
    private var combinedQueryRejected = false

    /**
     * Run [query] on the server only: offline, the default falls back to Firestore's (usually
     * empty) cache, which looks like the tabs don't exist rather than like there's no internet
     *
     * @throws NoInternetException if the server can't be reached
     */
    private suspend fun serverDocuments(query: Query, tabIds: List<String>): List<DocumentSnapshot> = try {
        query.get(Source.SERVER).await().documents
    } catch (ex: FirebaseFirestoreException) {
        if (ex.code == FirebaseFirestoreException.Code.UNAVAILABLE) {
            throw NoInternetException("Can't fetch tabs (${tabIds.joinToString()}). No internet access.", ex)
        }
        throw ex
    }

    private fun List<DocumentSnapshot>.tabIds(): Set<String> = mapNotNull { it.getString("id") }.toSet()

    /**
     * The approved and pending tabs among [tabIds], which anyone can read
     */
    private suspend fun fetchPublicTabs(tabIds: List<String>): List<DocumentSnapshot> = serverDocuments(
        db.collection("tabs")
            .whereIn("status", PUBLIC_STATUSES) // must filter so firestore rules know that this is a valid query
            .whereIn("id", tabIds),
        tabIds,
    )

    /**
     * The tabs among [tabIds] that the user with [uid] can read: public ones, and private ones that
     * list them as a reader. One query, with three disjunctions per tab.
     */
    private suspend fun fetchReadableTabs(tabIds: List<String>, uid: String): List<DocumentSnapshot> {
        if (!combinedQueryRejected) {
            try {
                return serverDocuments(
                    db.collection("tabs").where(
                        Filter.and(
                            Filter.inArray("id", tabIds),
                            Filter.or(
                                Filter.inArray("status", PUBLIC_STATUSES),
                                Filter.and(Filter.equalTo("status", Tab.STATUS_PRIVATE), Filter.arrayContains("readers", uid)),
                            ),
                        )
                    ),
                    tabIds,
                )
            } catch (ex: NoInternetException) {
                throw ex
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                // FirebaseFirestoreException from the server, or IllegalArgumentException if the SDK refuses the shape
                combinedQueryRejected = true
                ErrorReports.unexpected(TAG, "The query for public and private tabs was rejected; querying them separately", ex, "tab.fetch_combined")
            }
        }
        return fetchReadableTabsSeparately(tabIds, uid)
    }

    /**
     * [fetchReadableTabs] as two queries: the public tabs, then the private ones still missing
     */
    private suspend fun fetchReadableTabsSeparately(tabIds: List<String>, uid: String): List<DocumentSnapshot> {
        val public = fetchPublicTabs(tabIds)
        val missing = tabIds - public.tabIds()
        if (missing.isEmpty()) return public
        val private = try {
            serverDocuments(
                db.collection("tabs")
                    .whereEqualTo("status", Tab.STATUS_PRIVATE)
                    .whereArrayContains("readers", uid)
                    .whereIn("id", missing),
                missing,
            )
        } catch (ex: FirebaseFirestoreException) {
            // denied before the rules allowing private tabs are live
            AppLog.w(TAG, "Couldn't fetch private tabs (${ex.code})", ex)
            emptyList()
        }
        return public + private
    }

    override suspend fun fetchTabs(
        tabIds: List<String>,
    ): List<Tab> = withContext(Dispatchers.IO) {
        AppLog.v(TAG, "Loading tabs ${tabIds.joinToString()}.")

        val uid = Firebase.auth.currentUser?.uid
        val tabDocs = tabIds.distinct().chunked(if (uid == null) SIGNED_OUT_TABS_PER_QUERY else TabsBackend.MAX_TABS_PER_FETCH).flatMap { chunk ->
            val readable = if (uid == null) fetchPublicTabs(chunk) else fetchReadableTabs(chunk, uid)
            readable + fetchOwnTakenDownTabs(chunk - readable.tabIds())
        }
        if (tabDocs.isEmpty()) {
            throw NotFoundException("Tabs (${tabIds.joinToString()}) not found in database")
        }
        try {
            val requestResponse = tabDocs.mapNotNull { document -> document.data?.let(TabRequestTypeFields::tab) }
            AppLog.v(TAG, "Parsed response for tabs ${requestResponse.joinToString { tab -> "${tab.id} (${tab.song_name})" }}")

            return@withContext requestResponse.map { requestType -> requestType.toTab() }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            throw TabFetchException("Error parsing tabs from firestore", ex)
        }
    }


    /**
     * Fetch all tabs from Firestore with the passed songId. This is useful for search results to ensure
     * that user-generated tabs are included in the song version list.
     *
     * @param songId The ID of the song to fetch tabs for
     */
    override suspend fun fetchTabsBySongId(songId: String): List<Tab> = withContext(Dispatchers.IO) {
        val tabCollectionRef = db.collection("tabs")
        val query = tabCollectionRef
                        .whereEqualTo("status", "approved")
                        .whereEqualTo("song_id", songId)
                        .limit(150)

        try {
            val querySnapshot = query.get().await()
            if (querySnapshot.isEmpty) {
                AppLog.i(TAG, "No tabs found for songId: $songId")
                return@withContext emptyList() // No tabs found, so we're done.
            }

            val tabs = querySnapshot.documents.mapNotNull { document ->
                try {
                    val tabRequest = document.data?.let(TabRequestTypeFields::tab)
                    val tab = tabRequest?.toTab()
                    if (tab?.content?.isBlank() == false) {
                        tab
                    } else {
                        AppLog.w(TAG, "Fetched tab ${document.id} for song $songId couldn't be parsed, or has blank content. Skipping.")
                        null
                    }
                } catch (ex: Exception) {
                    ErrorReports.unexpected(TAG, "Error processing a tab document (${document.id}) for songId $songId", ex, "tab.parse", mapOf("tab_id" to document.id))
                    null // Continue processing other tabs
                }
            }
            return@withContext tabs
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            throw TabFetchException("Error fetching tabs for songId $songId from Firestore.", ex)
        }
    }

    /**
     * Fetch all tabs from Firestore with the passed song name.
     */
    override suspend fun fetchTabsBySongName(songName: String, allowPending: Boolean): List<Tab> = withContext(Dispatchers.IO) {
        val tabCollectionRef = db.collection("tabs")
        val allowedStatuses = if (allowPending) listOf("approved", "pending") else listOf("approved")
        val query = tabCollectionRef
            .whereIn("status", allowedStatuses)
            .whereEqualTo("song_name", songName)
            .limit(20)

        try {
            val querySnapshot = query.get().await()
            if (querySnapshot.isEmpty) {
                AppLog.d(TAG, "No tabs found for that song name")
                return@withContext emptyList() // No tabs found, so we're done.
            }

            val tabs = querySnapshot.documents.mapNotNull { document ->
                try {
                    val tabRequest = document.data?.let(TabRequestTypeFields::tab)
                    val tab = tabRequest?.toTab()
                    if (tab?.content?.isBlank() == false) {
                        tab
                    } else {
                        AppLog.w(TAG, "Fetched tab ${document.id} couldn't be parsed, or has blank content. Skipping.")
                        null
                    }
                } catch (ex: Exception) {
                    ErrorReports.unexpected(TAG, "Error processing a tab document (${document.id})", ex, "tab.parse", mapOf("tab_id" to document.id))
                    null // Continue processing other tabs
                }
            }
            return@withContext tabs
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Exception) {
            throw TabFetchException("Error fetching tabs by song name from Firestore.", ex)
        }
    }


    //#endregion

    //#region ratings

    override suspend fun rateTab(tabId: String, stars: Int): RatingResult = withContext(Dispatchers.IO) {
        val result = Firebase.functions.getHttpsCallable("rateTab")
            .call(mapOf("tabId" to tabId, "stars" to stars))
            .await()
        val data = result.getData() as? Map<*, *> ?: throw IllegalStateException("rateTab returned no data")
        RatingResult(
            rating = (data["rating"] as Number).toDouble(),
            votes = (data["votes"] as Number).toInt(),
            stars = (data["stars"] as Number).toInt(),
        )
    }

    override suspend fun fetchMyRating(tabId: String): Int? = withContext(Dispatchers.IO) {
        val uid = Firebase.auth.currentUser?.uid ?: return@withContext null
        val snapshot = db.collection("ratings").document(uid).collection("tabs").document(tabId).get().await()
        snapshot.getLong("stars")?.toInt()
    }

    //#endregion

    //#region notes

    private fun myNoteDocument(tabId: String): DocumentReference {
        val uid = Firebase.auth.currentUser?.uid ?: throw IllegalStateException("Sign in to write notes")
        return db.collection("notes").document(uid).collection("tabs").document(tabId)
    }

    override suspend fun fetchMyNote(tabId: String): String? = withContext(Dispatchers.IO) {
        if (Firebase.auth.currentUser == null) return@withContext null
        // Falls back to Firestore's local cache when offline, which includes notes saved offline
        myNoteDocument(tabId).get().await().getString("text")
    }

    override suspend fun saveMyNote(tabId: String, text: String) = withContext(Dispatchers.IO) {
        val document = myNoteDocument(tabId)
        // Firestore applies the write to its local cache at once and sends it when online, so it isn't
        // lost if the screen closes or the device is offline. Awaiting only reports a rejection.
        val write = if (text.isBlank()) {
            document.delete()
        } else {
            document.set(mapOf("text" to text, "updatedAt" to FieldValue.serverTimestamp()))
        }
        write.await()
        Unit
    }

    //#endregion

    //#region suggested edits

    private fun myEditDocument(tabId: String): DocumentReference =
        db.collection("tabs").document(tabId).collection("edits").document(signedInUidForSubmitting())

    override suspend fun submitTabEdit(edit: TabEditRequestType) = withContext(Dispatchers.IO) {
        myEditDocument(edit.tab_id).set(
            mapOf(
                "tab_id" to edit.tab_id,
                "content" to edit.content,
                "version_description" to edit.version_description,
                "difficulty" to edit.difficulty,
                "tuning" to edit.tuning,
                "capo" to edit.capo,
                "summary" to edit.summary,
                "status" to "pending",
                "updated_at" to FieldValue.serverTimestamp(),
            )
        ).await()
        AppLog.v(TAG, "Suggested an edit to tab ${edit.tab_id}")
        Unit
    }

    override suspend fun fetchMyTabEdit(tabId: String): TabEditRequestType? = withContext(Dispatchers.IO) {
        if (Firebase.auth.currentUser == null) return@withContext null
        val snapshot = myEditDocument(tabId).get().await()
        if (!snapshot.exists()) return@withContext null
        TabEditRequestType(
            tab_id = tabId,
            content = snapshot.getString("content").orEmpty(),
            version_description = snapshot.getString("version_description").orEmpty(),
            difficulty = snapshot.getString("difficulty").orEmpty(),
            tuning = snapshot.getString("tuning").orEmpty(),
            capo = snapshot.getLong("capo")?.toInt() ?: 0,
            summary = snapshot.getString("summary").orEmpty(),
        )
    }

    /**
     * The signed in user's uid, which new songs, artists, tabs and edits are submitted under
     *
     * @throws IllegalStateException if nobody is signed in
     */
    private fun signedInUidForSubmitting(): String =
        Firebase.auth.currentUser?.uid ?: throw IllegalStateException("Sign in to submit songs, tabs and edits")

    //#endregion
}
