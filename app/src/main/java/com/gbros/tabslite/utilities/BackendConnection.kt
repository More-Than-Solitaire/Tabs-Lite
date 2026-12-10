package com.gbros.tabslite.utilities

import android.accounts.AuthenticatorException
import android.content.res.Resources.NotFoundException
import android.os.Build
import com.gbros.tabslite.data.DeviceId
import com.gbros.tabslite.data.SearchSuggestions
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.servertypes.ArtistRequestType
import com.gbros.tabslite.data.servertypes.SearchRequestType
import com.gbros.tabslite.data.servertypes.SearchSuggestionType
import com.gbros.tabslite.data.servertypes.ServerTimestampType
import com.gbros.tabslite.data.servertypes.SongRequestType
import com.gbros.tabslite.data.servertypes.TabEditRequestType
import com.gbros.tabslite.data.servertypes.TabRequestType
import com.gbros.tabslite.data.servertypes.TabRequestTypeFields
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.utilities.BackendConnection.apiKey
import com.gbros.tabslite.utilities.TabsBackend.NoInternetException
import com.gbros.tabslite.utilities.TabsBackend.SearchException
import com.gbros.tabslite.utilities.TabsBackend.TabFetchException
import com.gbros.tabslite.utilities.TabsBackend.UnavailableForLegalReasonsException
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.toObject
import com.google.firebase.functions.functions
import com.google.gson.Gson
import com.google.gson.JsonSyntaxException
import com.google.gson.reflect.TypeToken
import com.google.gson.stream.JsonReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.math.BigInteger
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * The ultimate-guitar.com search URL for [title], optionally limited to the artist [artistId], on
 * the 1-indexed [page], returning only [types]. The title and artist ID are URL-encoded, so a query
 * containing `&`, `#` or `+` is sent as typed.
 */
internal fun ugSearchUrl(title: String, artistId: String?, page: Int, types: Set<TabType>): String {
    require(types.isNotEmpty()) { "Search needs at least one tab type" }
    val artistQuery = artistId?.let {
        // search can't handle prefixed ids
        "&artist_id=${URLEncoder.encode(it.replace("7567-", ""), "utf-8")}"
    } ?: ""
    val typeQuery = types.sortedBy { it.ordinal }.joinToString("") { "&type[]=${it.ugId}" }
    return "https://api.ultimate-guitar.com/api/v1/tab/search?title=${ugEncode(title)}" +
        "&page=$page$artistQuery$typeQuery&official[]=0"
}

/** The ultimate-guitar.com search suggestions URL for [query], URL-encoded. */
internal fun ugSuggestionUrl(query: String): String =
    "https://api.ultimate-guitar.com/api/v1/tab/suggestion?q=${ugEncode(query)}"

/**
 * URL-encodes [value] with spaces as `%20`: the suggestion endpoint returns nothing for a `+`.
 * A `+` the user typed is still sent, as `%2B`.
 */
private fun ugEncode(value: String): String = URLEncoder.encode(value, "utf-8").replace("+", "%20")

/**
 * The API interface handling all API-specific logic to get data from the server (or send to the server)
 */
object BackendConnection : TabsBackend {
    //#region private data

    private val db = Firebase.firestore

    /** Firestore rejects 'in' queries with more than 30 comparison values */
    private const val FIRESTORE_MAX_IN_VALUES = 30

    private val gson = Gson()

    private var apiKey: String? = null

    private val apiKeyFetchLock: Mutex = Mutex(locked = false)

    //#endregion

    //#region public data

    /**
     * The client ID sent to ultimate-guitar.com. [com.gbros.tabslite.AppContainer] sets it to the
     * one saved in the database; until then, one is made up for this run.
     */
    @Volatile
    var deviceIdSource: DeviceId = DeviceId(load = { null }, save = {})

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
     * @param [tab] the tab to create. `id`, `artist_id`, `artist_name`, `song_genre`, `song_name` and `contributor` fields not respected.
     *
     * @return The ID of the created tab
     */
    override suspend fun createTab(tab: TabRequestType): Tab {
        // contributor names aren't shown, so only the uid is stored
        tab.contributor = TabRequestType.ContributorInfo(user_id = signedInUidForSubmitting(), username = "")

        // fetch song info to insert into tab
        val songDetails = db.collection("songs").document(tab.song_id).get().await().data
            ?: throw NotFoundException("Song ${tab.song_id} not found in database")

        tab.artist_id = songDetails["artist_id"] as String
        tab.artist_name = songDetails["artist_name"] as String
        tab.song_genre = songDetails["song_genre"] as String
        tab.song_name = songDetails["song_name"] as String

        // set the date to now as an int
        tab.date = System.currentTimeMillis()

        val newTabRef = db.collection("tabs").document()
        tab.id = newTabRef.id
        newTabRef.set(TabRequestTypeFields.toFields(tab)).await()
        AppLog.v(TAG, "Created tab ${newTabRef.id}")
        return tab.toTab()
    }

    /**
     * Get search suggestions for the given query.
     *
     * @param [query]: The query to fetch search suggestions for
     *
     * @return The suggested searches, keyed by the first 5 characters of [query] (the most the API
     * accepts), or null if no suggestions could be found.
     */
    override suspend fun searchSuggest(query: String): SearchSuggestions? = withContext(Dispatchers.IO) {
        val q = query
        // fetch search suggestions from the internet
        try {
            var apiQuery = q
            if (q.length > 5) { // ug api only allows a max of 5 chars for search suggestion requests.  rest of processing is done in app
                apiQuery = q.slice(0 until 5)
            }

            val connection = URL(ugSuggestionUrl(apiQuery)).openConnection() as HttpURLConnection
            val suggestions = connection.inputStream.use {inputStream ->
                val jsonReader = JsonReader(inputStream.reader())
                val searchSuggestionTypeToken = object : TypeToken<SearchSuggestionType>() {}.type
                gson.fromJson<SearchSuggestionType>(jsonReader, searchSuggestionTypeToken).suggestions
            }
            UsageMetrics.searchSuggestionsRequested(
                q.length,
                if (suggestions.isNotEmpty()) UsageMetrics.SearchOutcome.RESULTS else UsageMetrics.SearchOutcome.NO_RESULTS,
            )

            return@withContext if (suggestions.isNotEmpty()) SearchSuggestions(query = apiQuery, suggestions) else null
        } catch (_: FileNotFoundException) {
            // no search suggestions for this query
            UsageMetrics.searchSuggestionsRequested(q.length, UsageMetrics.SearchOutcome.NO_RESULTS)
            return@withContext null
        } catch (ex: UnknownHostException) {
            // no internet access
            throw NoInternetException("No internet access to fetch search suggestions", ex)
        } catch (ex: Exception) {
            UsageMetrics.searchSuggestionsRequested(q.length, UsageMetrics.SearchOutcome.ERROR)
            val message = "SearchSuggest ${ex.javaClass.canonicalName} while finding search suggestions. Probably no internet; no search suggestions added"
            AppLog.e(TAG, message, ex)
            throw SearchException(message, ex)
        }
    }

    /**
     * Perform a search for the given query, and get the tabs that match that search query.
     *
     * @param [title] The search term to find
     * @param [artistId] (Optional) The ID of the artist to filter search results to. Can be paired with the [title] set to an empty string to perform an artist song list. If null or 0, this parameter will be ignored
     * @param [page] The 1-indexed page of the search results to fetch
     *
     * @return A [SearchRequestType] with the search results, or an empty [SearchRequestType] if there are no search results on that page
     */
    override suspend fun search(title: String, artistId: String?, page: Int, types: Set<TabType>): SearchRequestType = withContext(Dispatchers.IO) {
        val url = ugSearchUrl(title, artistId, page, types)

        val inputStream: InputStream?
        try {
            inputStream = authenticatedStream(url)
        } catch (_: NotFoundException) {
            // end of search results
            return@withContext SearchRequestType()
        } catch (ex: NoInternetException) {
            throw ex  // pass through NoInternetExceptions
        } catch (ex: Exception) {
            AppLog.w(TAG, "Unexpected exception reading search results for page $page", ex)
            throw SearchException("Couldn't fetch search results for page $page", ex)
        }

        var result: SearchRequestType
        val jsonReader = JsonReader(inputStream.reader())

        try {
            val searchResultTypeToken = object : TypeToken<SearchRequestType>() {}.type
            result = gson.fromJson(jsonReader, searchResultTypeToken)
            AppLog.v(TAG, "Search page $page success.")
        } catch (syntaxException: JsonSyntaxException) {
            // usually this block happens when the end of the exact query is reached and a 'did you mean' suggestion is available
            try {
                val stringTypeToken = object : TypeToken<String>() {}.type
                val suggestedSearch: String = gson.fromJson(jsonReader, stringTypeToken)

                result = SearchRequestType(suggestedSearch)
            } catch (_: IllegalStateException) {
                inputStream.close()
                val message = "Search illegal state exception!  Check SearchRequestType for consistency with data.  Page $page"
                AppLog.w(TAG, message, syntaxException)
                throw SearchException(message, syntaxException)
            }
        } finally {
            inputStream.close()
        }

        return@withContext result
    }

    /**
     * Retrieves chord charts for the passed list of chords from the internet API, and returns a map
     * from each chord name passed to the list of chord charts
     *
     * @param chordIds: List of chord names to fetch.  E.g. A#m7, Gsus, A
     * @param tuning: The instrument and tuning to fetch chords for.
     *
     * @return Map from chord ID to the list of [ChordVariation] for that chord
     */
    override suspend fun fetchChordVariations(
        chordIds: List<CharSequence>,
        tuning: ChordTuning,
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
                ChordFetchReports.queryFailed(chunk, tuning, ex)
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
                ChordFetchReports.unreadable(documentSnapshot.id, tuning, ex)
            }
        }

        // the server has no shapes for these chords in this tuning. They're fetched again next
        // time, since nothing is stored for them.
        val notFound = fetched.filter { it !in resultMap }
        if (notFound.isNotEmpty()) {
            AppLog.w(TAG, "No chord variations for $notFound on ${tuning.instrument} in ${tuning.notes}")
            notFound.forEach { ChordFetchReports.notFound(it, tuning) }
        }

        return@withContext resultMap
    }

    /**
     * Today's most popular tabs
     */
    override suspend fun fetchTopTabs(): List<Tab> = withContext(Dispatchers.IO) {
        // 'type[]=300' means just chords (all instruments? use 300, 400, 700, and 800)
        // 'order=hits_daily' means get top tabs today not overall.  For overall use 'hits'
        val topTabSearchResults = authenticatedStream("https://api.ultimate-guitar.com/api/v1/tab/explore?date=0&genre=0&level=0&order=hits_daily&page=1&type=0&official=0").use { inputStream ->
            val jsonReader = JsonReader(inputStream.reader())
            val typeToken = object : TypeToken<List<SearchRequestType.SearchResultTab>>() {}.type

             return@use (gson.fromJson(
                jsonReader,
                typeToken
            ) as List<SearchRequestType.SearchResultTab>)
        }
        return@withContext topTabSearchResults.map { t -> t.toTab() }
    }

    /**
     * Download the passed tabs (at most 15, see the Firestore disjunction limit) without storing
     * them. Callers are responsible for saving the result, e.g. with
     * [com.gbros.tabslite.data.AppDatabase.upsertTabs].
     */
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

    override suspend fun fetchTabs(
        tabIds: List<String>,
    ): List<Tab> = withContext(Dispatchers.IO) {
        AppLog.v(TAG, "Loading tabs ${tabIds.joinToString()}.")

        val tabCollection = db.collection("tabs")
        val tabQuery = tabCollection
            .whereIn("status", listOf("approved", "pending")) // must filter so firestore rules know that this is a valid query
            .whereIn("id", tabIds)
        // from the server only: offline, the default falls back to Firestore's (usually empty) cache,
        // which looks like the tabs don't exist rather than like there's no internet
        val publicDocs = try {
            tabQuery.get(Source.SERVER).await()
        } catch (ex: FirebaseFirestoreException) {
            if (ex.code == FirebaseFirestoreException.Code.UNAVAILABLE) {
                throw NoInternetException("Can't fetch tabs (${tabIds.joinToString()}). No internet access.", ex)
            }
            throw ex
        }
        val missing = tabIds - publicDocs.documents.mapNotNull { it.getString("id") }.toSet()
        val tabDocs = publicDocs.documents + fetchOwnTakenDownTabs(missing)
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

    //#region private methods

    /**
     * Gets an authenticated input stream for the passed API URL, updating the API key if needed
     *
     * @param url: The UG API url to start an authenticated InputStream with
     *
     * @return An [InputStream], authenticated with a valid API key
     *
     * @throws NoInternetException if no internet access
     * @throws Exception if an unknown error occurs (could still be an internet access issue)
     */
    private suspend fun authenticatedStream(url: String): InputStream = withContext(Dispatchers.IO) {
        AppLog.v(TAG, "Getting authenticated stream for url: $url.")
        val deviceId = deviceIdSource.get()
        try {
            apiKeyFetchLock.lock()

            if (apiKey == null) {
                updateApiKey()
            }
        } catch (ex: NoInternetException) {
            throw NoInternetException("Can't fetch $url. No internet access.", ex)
        } catch (ex: Exception) {
            throw Exception("Unexpected API Key initialization failure while fetching $url! Maybe an internet issue?", ex)
        } finally {
            apiKeyFetchLock.unlock()
        }

        // api key is not null
        AppLog.v(TAG, "Api key: $apiKey, device id: $deviceId.")

        var responseCode = 0
        try {
            var numTries = 0
            do {
                numTries++
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.setRequestProperty("Accept-Charset", "utf-8")
                conn.setRequestProperty("Accept", "application/json")
                conn.setRequestProperty(
                    "User-Agent",
                    "UGT_ANDROID/5.10.12 ("
                )  // actual value UGT_ANDROID/5.10.11 (ONEPLUS A3000; Android 10)
                conn.setRequestProperty(
                    "x-ug-client-id",
                    deviceId
                )             // stays constant over time; api key and client id are related to each other.
                conn.setRequestProperty(
                    "x-ug-api-key",
                    apiKey
                )                 // updates periodically.
                conn.connectTimeout = (5000)  // timeout of 5 seconds
                conn.readTimeout = 6000
                responseCode = conn.responseCode
                AppLog.v(TAG, "Retrieved URL with response code $responseCode.")

                if (responseCode == 498 && numTries == 1) {  // don't bother the second time through
                    AppLog.i(
                        TAG,
                        "498 response code for old api key $apiKey and device id $deviceId.  Refreshing api key"
                    )
                    conn.disconnect()

                    try {
                        updateApiKey()
                        AppLog.v(TAG, "Got new api key ($apiKey)")
                    } catch (ex: Exception) {
                        // we don't have an internet connection.  Strange, because we shouldn't have gotten a 498 error code if we had no internet.
                        val msg =
                            "498 response code, but api key update returned null! Generally this means we don't have an internet connection.  Strange, because we shouldn't have gotten a 498 error code if we had no internet.  Either precisely perfect timing or something's wrong."
                        throw Exception(msg, ex)
                    }
                } else {
                    AppLog.v(TAG, "Fetch attempt $numTries - valid token or max retries reached.")
                    AppLog.v(TAG, "Response code $responseCode on try $numTries for url $url (${conn.requestMethod}).")

                    if (responseCode == 498) {
                        // read response content if our api level includes the function
                        var content = ""
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            try {
                                content = conn.inputStream.readAllBytes().toString()
                            } catch (_: Exception) { }
                        }
                        throw AuthenticatorException("Couldn't fetch authenticated stream (498: bad token).  Response code: $responseCode, content: \n$content")
                    } else if (responseCode == 451) {
                        // read response content if our api level includes the function
                        var content = ""
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            try {
                                content = conn.inputStream.readAllBytes().toString()
                            } catch (_: Exception) { }
                        }

                        AppLog.i(TAG, "Url not available (451: unavailable for legal reasons). content: \n$content")
                        throw UnavailableForLegalReasonsException("Url '$url' unavailable for legal reasons: 451.\n$content")
                    } else {
                        return@withContext conn.inputStream
                    }
                }
            } while (true)

            throw Exception("Unreachable: Could not create authenticated stream.")  // shouldn't get here
        } catch (ex: UnavailableForLegalReasonsException) {
            throw ex  // pass through UnavailableForLegalReasonsExceptions
        }
        catch (ex: FileNotFoundException) {
            throw NotFoundException("NOT FOUND during fetch of url $url. Response code $responseCode.", ex)
        } catch (ex: ConnectException) {
            throw NoInternetException("Could not fetch $url. ConnectException (no internet access)", ex)
        } catch (ex: NoInternetException) {
            throw NoInternetException("Could not fetch $url. No internet.", ex)
        } catch (ex: SocketTimeoutException) {
            throw NoInternetException("Could not fetch $url. Socket timeout (no internet access).", ex)
        } catch (ex: IOException) {
            throw NoInternetException("Could not fetch $url. IOException (no internet access). ${ex.message}", ex)
        } catch (ex: Exception) {
            throw Exception("Unexpected exception during fetch of url $url with parameters apiKey: " +
                    "$apiKey and deviceId: $deviceId.  Response code $responseCode", ex)
        }
    }

    /**
     * Sets an updated [apiKey], based on the most recent server time.  This needs to be called
     * whenever we get a 498 response code
     *
     * @throws NoInternetException if no internet access
     * @throws Exception if api key could not be updated for an unknown reason
     */
    private suspend fun updateApiKey() {
        apiKey = null
        val simpleDateFormat = SimpleDateFormat("yyyy-MM-dd:H", Locale.US)
        simpleDateFormat.timeZone = TimeZone.getTimeZone("UTC")
        val stringBuilder = StringBuilder(deviceIdSource.get())

        val serverTime = fetchServerTime()
        stringBuilder.append(serverTime)
        stringBuilder.append("createLog()")
        apiKey = getMd5(stringBuilder.toString())

        if (apiKey.isNullOrBlank()) {
            throw Exception("API key update completed without fetching API key.  Server time: $serverTime.  API key: $apiKey")
        }
    }

    /**
     * Gets the current server time, for use in API calls
     *
     * @return The current time according to the server
     *
     * @throws NoInternetException if not connected to the internet
     * @throws Exception if time fetch could not be completed for an unknown reason
     */
    private suspend fun fetchServerTime(): String = withContext(Dispatchers.IO) {
        val devId = deviceIdSource.get()
        val lastResult: ServerTimestampType
        val conn = URL("https://api.ultimate-guitar.com/api/v1/common/hello").openConnection() as HttpURLConnection
        conn.setRequestProperty("Accept", "application/json")
        conn.setRequestProperty("User-Agent", "UGT_ANDROID/5.10.12 (")  // actual value "UGT_ANDROID/5.10.11 (ONEPLUS A3000; Android 10)". 5.10.11 is the app version.
        conn.setRequestProperty("x-ug-client-id", devId)                // stays constant over time; api key and client id are related to each other.

        val serverTimestamp = try {
            conn.inputStream.use {inputStream ->
                val jsonReader = JsonReader(inputStream.reader())
                val serverTimestampTypeToken = object : TypeToken<ServerTimestampType>() {}.type
                lastResult = Gson().fromJson(jsonReader, serverTimestampTypeToken)
                lastResult
            }
        } catch (ex: IllegalStateException) {
            throw IllegalStateException("Error converting types while performing hello handshake. Check proguard rules.", ex)
        } catch (ex: UnknownHostException) {
            throw NoInternetException("Unknown host while performing hello handshake. Probably not connected to the internet.", ex)
        } catch (ex: Exception) {
            throw Exception( "Unexpected error getting hello handshake (server time). We may not be connected to the internet.", ex)
        }

        // read server time into our date type of choice
        val simpleDateFormat = SimpleDateFormat("yyyy-MM-dd:H", Locale.US)
        simpleDateFormat.timeZone = TimeZone.getTimeZone("UTC")
        val formattedDateString = simpleDateFormat.format(serverTimestamp.getServerTime().time)

        AppLog.i(TAG, "Fetched server time: $formattedDateString}")
        return@withContext formattedDateString
    }

    /**
     * Hash a string using the MD5 algorithm
     *
     * @param [stringToHash]: The string to hash using the MD5 algorithm
     *
     * @return The MD5-hashed version of [stringToHash]
     *
     * @throws NoSuchAlgorithmException if the MD5 algorithm doesn't exist on this device
     */
    private fun getMd5(stringToHash: String): String {
        var ret = stringToHash

        ret = BigInteger(1, MessageDigest.getInstance("MD5").digest(ret.toByteArray())).toString(16)
        while (ret.length < 32) {
            val stringBuilder = java.lang.StringBuilder()
            stringBuilder.append("0")
            stringBuilder.append(ret)
            ret = stringBuilder.toString()
        }
        return ret
    }

    //#endregion
}
