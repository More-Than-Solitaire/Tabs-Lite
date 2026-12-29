package com.gbros.tabslite.data.firebase

import com.gbros.tabslite.data.filter.SearchScope
import com.gbros.tabslite.audio.ChordFollowCalibration
import com.gbros.tabslite.audio.ChordFollowCalibrationReport
import com.gbros.tabslite.audio.ChordFollowSessionReport
import com.gbros.tabslite.audio.ChordFollowTab
import com.gbros.tabslite.data.SearchSuggestions
import com.gbros.tabslite.data.chord.ChordTuning
import com.gbros.tabslite.data.chord.ChordVariation
import com.gbros.tabslite.data.proxy.TabViewBatch
import com.gbros.tabslite.data.proxy.TabsLiteApi
import com.gbros.tabslite.data.proxy.TabsLiteSearch
import com.gbros.tabslite.data.servertypes.FetchedDocuments
import com.gbros.tabslite.data.servertypes.SearchRequestType
import com.gbros.tabslite.data.servertypes.SongRequestType
import com.gbros.tabslite.data.servertypes.TabEditRequestType
import com.gbros.tabslite.data.servertypes.TabRequestType
import com.gbros.tabslite.data.servertypes.TabRequestTypeFields
import com.gbros.tabslite.data.sync.SharingRules
import com.gbros.tabslite.data.tab.ReviewResponse
import com.gbros.tabslite.data.tab.Tab
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.utilities.AccessDeniedException
import com.gbros.tabslite.utilities.AppLog
import com.gbros.tabslite.utilities.ChordFetchReports
import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.NotFoundException
import com.gbros.tabslite.utilities.OwnTabStatus
import com.gbros.tabslite.utilities.RatingResult
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.TabsBackend
import com.gbros.tabslite.utilities.TabsBackend.NoInternetException
import com.gbros.tabslite.utilities.TabsBackend.TabFetchException
import kotlin.concurrent.Volatile
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock

/**
 * Android and iOS implement the bridges over their Firebase SDKs, so both send the same Firestore
 * queries and writes (the backend's rules compatibility test replays every client's calls).
 */
class BridgedTabsBackend internal constructor(
    /** Runs the Firestore reads and writes */
    private val firestore: FirestoreBridge,
    /** Calls the Cloud Functions */
    private val functions: FunctionsBridge,
    /** The signed-in account's uid, or null if nobody is signed in */
    private val signedInUid: () -> String?,
    /** Answers search, suggestions and Popular, and takes the view counts */
    api: TabsLiteApi,
) : TabsBackend {
    constructor(firestore: FirestoreBridge, functions: FunctionsBridge, signedInUid: () -> String?) :
        this(firestore, functions, signedInUid, TabsLiteApi())

    /** Answers search, suggestions and Popular */
    private val tabsLiteSearch = TabsLiteSearch(api)

    /** The songs opened and not counted yet */
    private val views = TabViewBatch(api)

    override suspend fun searchSuggest(query: String, scope: SearchScope?): SearchSuggestions? = tabsLiteSearch.searchSuggest(query, scope)

    override suspend fun search(title: String, artistId: String?, page: Int, types: Set<TabType>): SearchRequestType =
        tabsLiteSearch.search(title, artistId, page, types)

    override suspend fun fetchTopTabs(page: Int): SearchRequestType = tabsLiteSearch.fetchTopTabs(page)

    override suspend fun recordTabView(songId: String) = views.add(songId)

    override suspend fun flushTabViews() = views.flush()

    override suspend fun createSong(song: SongRequestType): String {
        val uid = signedInUidForSubmitting()
        require(song.song_name.isNotBlank()) { "Song name cannot be blank" }
        require(song.artist_name.isNotBlank()) { "Artist name cannot be blank" }
        require(song.artist_id.isNotBlank()) { "Artist ID cannot be blank - ensure the artist has been created first." }

        val existing = lookUp(
            FirestoreQuery(
                SONGS,
                FirestoreFilter.And(
                    listOf(
                        FirestoreFilter.EqualTo("song_name", song.song_name),
                        FirestoreFilter.EqualTo("artist_name", song.artist_name),
                        FirestoreFilter.EqualTo("artist_id", song.artist_id),
                        FirestoreFilter.EqualTo("song_genre", song.song_genre),
                    ),
                ),
                limit = 1,
            ),
        )
        existing.documents.firstOrNull()?.let { return it.id }

        val id = firestore.autoId(SONGS)
        song.song_id = id
        song.created_by = uid
        firestore.set("$SONGS/$id", songFields(song))
        AppLog.v(TAG, "Created song $id")
        return id
    }

    /**
     * Server only, for checks before adding something: offline, Firestore's cache would look like it doesn't exist
     * yet, and a duplicate would be queued. Throws [NoInternetException] offline.
     */
    private suspend fun lookUp(query: FirestoreQuery): FirestoreQuerySnapshot = firestoreCall { firestore.get(query, serverOnly = true) }

    override suspend fun fetchArtistId(artistName: String): String {
        if (artistName.isBlank()) return ""
        val found = lookUp(FirestoreQuery(ARTISTS, FirestoreFilter.EqualTo("artist_name", artistName), limit = 1))
        return found.documents.firstOrNull()?.id ?: throw NotFoundException("Artist $artistName not found in database")
    }

    override suspend fun fetchSongDetails(songId: String): SongRequestType? {
        if (songId.isBlank()) return null
        return firestore.get("$SONGS/$songId")?.fields?.let(FetchedDocuments::song)
    }

    override suspend fun createArtist(artistName: String): String {
        val uid = signedInUidForSubmitting()
        val id = firestore.autoId(ARTISTS)
        firestore.set("$ARTISTS/$id", mapOf("artist_id" to id, "artist_name" to artistName, "status" to "pending", "created_by" to uid))
        return id
    }

    override suspend fun createTab(tab: TabRequestType, isPrivate: Boolean): Tab {
        val uid = signedInUidForSubmitting()
        // contributor names aren't shown, so only the uid is stored
        tab.contributor = TabRequestType.ContributorInfo(user_id = uid, username = "")
        // a private tab starts readable by its author only; a pending one has no readers
        tab.status = if (isPrivate) Tab.STATUS_PRIVATE else Tab.STATUS_PENDING
        tab.readers = if (isPrivate) listOf(uid) else emptyList()
        tab.shared_via = emptyList()

        // from the server, so offline it fails now and nothing is queued
        val song = firestoreCall { firestore.get("$SONGS/${tab.song_id}", serverOnly = true) }?.fields ?: throw NotFoundException("Song ${tab.song_id} not found in database")
        tab.artist_id = song["artist_id"] as String
        tab.artist_name = song["artist_name"] as String
        tab.song_genre = song["song_genre"] as String
        tab.song_name = song["song_name"] as String
        tab.date = Clock.System.now().toEpochMilliseconds()

        // the app chooses the ID before sending it, so sending it again after the answer was lost doesn't add another
        val chosenId = tab.id.isNotEmpty()
        val id = tab.id.ifEmpty { firestore.autoId(TABS) }
        tab.id = id
        try {
            firestore.set("$TABS/$id", TabRequestTypeFields.toFields(tab))
        } catch (ex: FirebaseBridgeException) {
            if (!chosenId || ex.code != FirebaseBridgeException.PERMISSION_DENIED) throw ex
            // the rules refuse creating it: maybe an earlier try did arrive, so bring it up to date instead
            try {
                firestore.update(
                    "$TABS/$id",
                    ownTabFields(
                        TabEditRequestType(
                            tab_id = id,
                            content = tab.content,
                            version_description = tab.version_description.orEmpty(),
                            difficulty = tab.difficulty,
                            tuning = tab.tuning,
                            capo = tab.capo,
                        )
                    ) + mapOf(
                        // the user may have changed these since, and the tuning has to fit the instrument
                        "type" to tab.type,
                        "part" to tab.part,
                        "instrument" to (TabRequestTypeFields.toFields(tab)["instrument"] ?: FirestoreFieldValue.Delete),
                    ),
                )
                AppLog.i(TAG, "Tab $id was already created")
            } catch (updateFailed: FirebaseBridgeException) {
                // or it was even published, which takes it out of the user's hands
                if (isPublished(tab, uid)) return tab.also { it.status = Tab.STATUS_APPROVED }.toTab()
                // it wasn't there, or isn't the user's to change: why creating it was refused
                AppLog.i(TAG, "Couldn't update tab $id after creating it was refused", updateFailed)
                throw ex
            }
        }
        AppLog.v(TAG, "Created ${tab.status} tab $id")
        return tab.toTab()
    }

    /** Whether [uid]'s [tab] is online as it is, approved */
    private suspend fun isPublished(tab: TabRequestType, uid: String): Boolean {
        val online = firestore.get("$TABS/${tab.id}", serverOnly = true)?.fields ?: return false
        return online["status"] == Tab.STATUS_APPROVED && online["content"] == tab.content && (online["contributor"] as? Map<*, *>)?.get("user_id") == uid
    }

    override suspend fun updateOwnTab(update: TabEditRequestType, resubmit: Boolean, forgetAnswer: Boolean) {
        signedInUidForSubmitting()
        val path = "$TABS/${update.tab_id}"
        val fields = if (resubmit) ownTabFields(update) + ("status" to Tab.STATUS_PENDING) else ownTabFields(update)
        if (forgetAnswer) {
            firestore.batch(FirestoreWrite.Update(path, fields), FirestoreWrite.Delete(myReviewResponse(update.tab_id, isFix = false)))
        } else {
            firestore.update(path, fields)
        }
        AppLog.v(TAG, "Updated own tab ${update.tab_id}")
    }

    /** The fields [update] writes to the user's own tab */
    private fun ownTabFields(update: TabEditRequestType): Map<String, Any?> = mapOf(
        "content" to update.content,
        "version_description" to update.version_description,
        "difficulty" to update.difficulty,
        "tuning" to update.tuning,
        "capo" to update.capo,
        // the rules need it, so reviewers can see when a tab changed during review
        "updated_at" to FirestoreFieldValue.ServerTimestamp,
    )

    override suspend fun publishSubmission(tabId: String, isFix: Boolean): Boolean {
        signedInUidForSubmitting()
        val data = functions.call("publishSubmission", mapOf("kind" to if (isFix) "fix" else "tab", "tabId" to tabId)) as? Map<*, *>
            ?: throw IllegalStateException("publishSubmission returned no data")
        return data["published"] == true
    }

    override suspend fun setOwnTabStatus(tabId: String, status: OwnTabStatus) {
        val uid = signedInUidForSubmitting()
        val fields = mutableMapOf<String, Any?>(
            "status" to status.serverName,
            "updated_at" to FirestoreFieldValue.ServerTimestamp,
        )
        // the author must be a reader of a private tab; one created pending has no readers yet
        if (status == OwnTabStatus.Private) fields["readers"] = FirestoreFieldValue.ArrayUnion(listOf(uid))
        firestore.batch(FirestoreWrite.Update("$TABS/$tabId", fields), FirestoreWrite.Delete(myReviewResponse(tabId, isFix = false)))
        AppLog.v(TAG, "Set own tab $tabId to ${status.serverName}")
    }

    override suspend fun deleteOwnTab(tabId: String) {
        signedInUidForSubmitting()
        firestoreCall {
            // the rules for these need the tab to exist, so they go first
            deleteAll(FirestoreQuery(tabAccess(tabId), ALL_ACCESS, limit = SharingRules.MAX_READERS))
            deleteAll(FirestoreQuery(tabInvites(tabId), ALL_INVITES, limit = INVITES_PER_QUERY))
            firestore.batch(FirestoreWrite.Delete("$TABS/$tabId"))
        }
        AppLog.v(TAG, "Deleted own tab $tabId")
    }

    override suspend fun fetchChordVariations(chordIds: List<String>, tuning: ChordTuning, tabId: String?): Map<String, List<ChordVariation>> {
        // piano chords are generated locally (PianoChord), so they have no Firestore id
        val instrumentPath = tuning.instrument.firestoreId
        if (chordIds.isEmpty() || instrumentPath == null) return emptyMap()
        val collection = "chordVariations/$instrumentPath/${tuning.notes}"

        // Firestore 'in' queries support at most 30 comparison values, so query in chunks
        val fetched = mutableSetOf<String>() // found or not
        val documents = chordIds.distinct().chunked(FIRESTORE_MAX_IN_VALUES).flatMap { chunk ->
            try {
                // only the server: offline, Firestore's (usually empty) cache would look like it has no such chords
                val query = FirestoreQuery(collection, FirestoreFilter.InArray("chord", chunk), limit = chunk.size)
                firestore.get(query, serverOnly = true).documents.also { fetched += chunk }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                AppLog.w(TAG, "Failed to fetch chord variations for $chunk.", ex)
                ChordFetchReports.queryFailed(chunk, tuning, tabId, ex)
                emptyList()
            }
        }

        return FetchedDocuments.chordVariations(documents, fetched, tuning, tabId, TAG)
    }

    /**
     * Set once Firestore refuses the combined query (by the rules, or as a query it can't run; not
     * for a passing failure), so later fetches go straight to [fetchReadableTabsSeparately]
     */
    @Volatile
    private var combinedQueryRejected = false

    /**
     * Server only: offline, the default falls back to Firestore's (usually empty) cache, which looks
     * like the tabs don't exist rather than like there's no internet
     */
    private suspend fun serverDocuments(query: FirestoreQuery, tabIds: List<String>): List<FirestoreDocument> = try {
        firestore.get(query, serverOnly = true).documents
    } catch (ex: FirebaseBridgeException) {
        if (ex.isUnavailable) throw NoInternetException("Can't fetch tabs (${tabIds.joinToString()}). No internet access.", ex)
        throw ex
    }

    /** The `id` fields of these tab documents */
    private fun List<FirestoreDocument>.tabIds(): Set<String> = mapNotNull { it.fields["id"] as? String }.toSet()

    /** The approved and pending tabs among [tabIds], which anyone can read */
    private suspend fun fetchPublicTabs(tabIds: List<String>): List<FirestoreDocument> = serverDocuments(
        FirestoreQuery(
            TABS,
            FirestoreFilter.And(
                listOf(
                    // must filter so the rules know the query is allowed
                    FirestoreFilter.InArray("status", PUBLIC_STATUSES),
                    FirestoreFilter.InArray("id", tabIds),
                ),
            ),
            // one document per ID
            limit = tabIds.size,
        ),
        tabIds,
    )

    /** One query, with three disjunctions per tab */
    private suspend fun fetchReadableTabs(tabIds: List<String>, uid: String): List<FirestoreDocument> {
        if (!combinedQueryRejected) {
            try {
                return serverDocuments(
                    FirestoreQuery(
                        TABS,
                        FirestoreFilter.And(
                            listOf(
                                FirestoreFilter.InArray("id", tabIds),
                                FirestoreFilter.Or(
                                    listOf(
                                        FirestoreFilter.InArray("status", PUBLIC_STATUSES),
                                        FirestoreFilter.And(
                                            listOf(
                                                FirestoreFilter.EqualTo("status", Tab.STATUS_PRIVATE),
                                                FirestoreFilter.ArrayContains("readers", uid),
                                            ),
                                        ),
                                    ),
                                ),
                            ),
                        ),
                        limit = tabIds.size,
                    ),
                    tabIds,
                )
            } catch (ex: NoInternetException) {
                throw ex
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: FirebaseBridgeException) {
                if (ex.isRefused) {
                    // the query itself is refused, and would be every time
                    combinedQueryRejected = true
                    ErrorReports.unexpected(TAG, "The query for public and private tabs was rejected; querying them separately", ex, "tab.fetch_combined")
                } else {
                    // a passing failure (a timeout, a server error): this once, try them separately
                    AppLog.w(TAG, "The query for public and private tabs failed (${ex.code}); querying them separately this time", ex)
                }
            }
        }
        return fetchReadableTabsSeparately(tabIds, uid)
    }

    /** [fetchReadableTabs] as two queries, public tabs then the private ones still missing; if the second fails, only the public ones */
    private suspend fun fetchReadableTabsSeparately(tabIds: List<String>, uid: String): List<FirestoreDocument> {
        val public = fetchPublicTabs(tabIds)
        val missing = tabIds - public.tabIds()
        if (missing.isEmpty()) return public
        val private = try {
            serverDocuments(
                FirestoreQuery(
                    TABS,
                    FirestoreFilter.And(
                        listOf(
                            FirestoreFilter.EqualTo("status", Tab.STATUS_PRIVATE),
                            FirestoreFilter.ArrayContains("readers", uid),
                            FirestoreFilter.InArray("id", missing),
                        ),
                    ),
                    limit = missing.size,
                ),
                missing,
            )
        } catch (ex: FirebaseBridgeException) {
            AppLog.w(TAG, "Couldn't fetch private tabs (${ex.code})", ex)
            emptyList()
        }
        return public + private
    }

    /** Declined and taken-down tabs are readable by their author only */
    private suspend fun fetchOwnHiddenTabs(tabIds: List<String>): List<FirestoreDocument> {
        val uid = signedInUid()
        if (tabIds.isEmpty() || uid == null) return emptyList()
        return try {
            firestore.get(
                FirestoreQuery(
                    TABS,
                    FirestoreFilter.And(
                        listOf(
                            FirestoreFilter.InArray("status", listOf(Tab.STATUS_REJECTED, Tab.STATUS_TAKEDOWN)),
                            FirestoreFilter.EqualTo("contributor.user_id", uid),
                            FirestoreFilter.InArray("id", tabIds),
                        ),
                    ),
                    limit = tabIds.size,
                ),
                serverOnly = true,
            ).documents
        } catch (ex: FirebaseBridgeException) {
            // offline is reported by the public query
            AppLog.w(TAG, "Couldn't check for the user's declined and taken-down tabs (${ex.code})", ex)
            emptyList()
        }
    }

    override suspend fun fetchTabAsAdmin(tabId: String): Tab {
        val query = FirestoreQuery(
            TABS,
            FirestoreFilter.And(
                listOf(
                    // must filter so the rules know the query is allowed
                    FirestoreFilter.InArray("status", listOf(Tab.STATUS_PRIVATE, Tab.STATUS_TAKEDOWN)),
                    FirestoreFilter.InArray("id", listOf(tabId)),
                ),
            ),
            limit = 1,
        )
        val documents = try {
            serverDocuments(query, listOf(tabId))
        } catch (ex: FirebaseBridgeException) {
            // refused once they're no longer an admin
            if (ex.isRefused) throw NotFoundException("Tab $tabId isn't readable as an admin (${ex.code})", ex)
            throw ex
        }
        if (documents.isEmpty()) throw NotFoundException("Tab $tabId isn't a private or taken-down tab")
        return FetchedDocuments.tabs(documents, "from Firestore as an admin", TAG).first()
    }

    override suspend fun fetchHiddenTabsBySongId(songId: String): List<Tab> {
        val query = FirestoreQuery(
            TABS,
            FirestoreFilter.And(
                listOf(
                    // must filter so the rules know the query is allowed
                    FirestoreFilter.InArray("status", listOf(Tab.STATUS_PRIVATE, Tab.STATUS_TAKEDOWN)),
                    FirestoreFilter.EqualTo("song_id", songId),
                ),
            ),
            limit = HIDDEN_VERSIONS_LIMIT,
        )
        return try {
            val documents = firestoreCall { firestore.get(query, serverOnly = true) }.documents
            // most songs have none, which FetchedDocuments.tabs would throw for
            if (documents.isEmpty()) emptyList() else FetchedDocuments.tabs(documents, "hidden ones for songId $songId", TAG)
        } catch (ex: AccessDeniedException) {
            AppLog.i(TAG, "The user isn't an admin any more, so song $songId's hidden versions aren't listed", ex)
            emptyList()
        }
    }

    override suspend fun fetchTabs(tabIds: List<String>): List<Tab> {
        AppLog.v(TAG, "Loading tabs ${tabIds.joinToString()}.")
        val uid = signedInUid()
        val documents = tabIds.distinct().chunked(if (uid == null) SIGNED_OUT_TABS_PER_QUERY else TabsBackend.MAX_TABS_PER_FETCH).flatMap { chunk ->
            val readable = if (uid == null) fetchPublicTabs(chunk) else fetchReadableTabs(chunk, uid)
            readable + fetchOwnHiddenTabs(chunk - readable.tabIds())
        }
        if (documents.isEmpty()) throw NotFoundException("Tabs (${tabIds.joinToString()}) not found in database")
        return FetchedDocuments.tabs(documents, "from Firestore", TAG)
    }

    override suspend fun fetchTabsBySongId(songId: String): List<Tab> = fetchTabsWithContent(
        FirestoreQuery(
            TABS,
            FirestoreFilter.And(listOf(FirestoreFilter.EqualTo("status", Tab.STATUS_APPROVED), FirestoreFilter.EqualTo("song_id", songId))),
            limit = 150,
        ),
        "for songId $songId",
    )

    override suspend fun fetchTabsBySongName(songName: String, allowPending: Boolean): List<Tab> = fetchTabsWithContent(
        FirestoreQuery(
            TABS,
            FirestoreFilter.And(
                listOf(
                    FirestoreFilter.InArray("status", if (allowPending) PUBLIC_STATUSES else listOf(Tab.STATUS_APPROVED)),
                    FirestoreFilter.EqualTo("song_name", songName),
                ),
            ),
            limit = 20,
        ),
        "by song name",
    )

    /**
     * The tabs [query] finds, leaving out ones that can't be parsed or have blank content; throws [NoInternetException]
     * offline (Firestore's cache would answer with only some of them, or none) and [TabFetchException] if the query fails
     */
    private suspend fun fetchTabsWithContent(query: FirestoreQuery, what: String): List<Tab> {
        val documents = try {
            firestoreCall { firestore.get(query, serverOnly = true) }.documents
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: NoInternetException) {
            throw ex
        } catch (ex: Exception) {
            throw TabFetchException("Error fetching tabs $what from Firestore.", ex)
        }
        return FetchedDocuments.tabsWithContent(documents, what, TAG)
    }

    override suspend fun claimTabs(tabIds: List<String>): List<String> {
        val data = functions.call("claimTabs", mapOf("tabIds" to tabIds)) as? Map<*, *>
            ?: throw IllegalStateException("claimTabs returned no data")
        return (data["claimed"] as List<*>).filterIsInstance<String>()
    }

    override suspend fun rateTab(tabId: String, stars: Int, canAskForReview: Boolean): RatingResult {
        val request = mapOf("tabId" to tabId, "stars" to stars) + if (canAskForReview) mapOf("canAskForReview" to true) else emptyMap()
        val data = functions.call("rateTab", request) as? Map<*, *>
            ?: throw IllegalStateException("rateTab returned no data")
        return RatingResult(
            rating = (data["rating"] as Number).toDouble(),
            votes = (data["votes"] as Number).toInt(),
            stars = (data["stars"] as Number).toInt(),
            // missing from servers older than the review prompt
            askForReview = data["askForReview"] == true,
        )
    }

    override suspend fun fetchMyRating(tabId: String): Int? {
        val uid = signedInUid() ?: return null
        return (firestore.get("ratings/$uid/tabs/$tabId")?.fields?.get("stars") as? Number)?.toInt()
    }

    /** The path of the signed-in user's note on [tabId]; throws [IllegalStateException] if nobody is signed in */
    private fun myNotePath(tabId: String): String {
        val uid = signedInUid() ?: throw IllegalStateException("Sign in to write notes")
        return "notes/$uid/tabs/$tabId"
    }

    override suspend fun fetchMyNote(tabId: String): String? {
        if (signedInUid() == null) return null
        // falls back to Firestore's local cache when offline, which includes notes saved offline
        return firestore.get(myNotePath(tabId))?.fields?.get("text") as? String
    }

    override suspend fun saveMyNote(tabId: String, text: String) {
        val path = myNotePath(tabId)
        if (text.isBlank()) {
            firestore.delete(path)
        } else {
            firestore.set(path, mapOf("text" to text, "updatedAt" to FirestoreFieldValue.ServerTimestamp))
        }
    }

    /** The path of the signed-in user's suggested fix to [tabId]; throws [IllegalStateException] if nobody is signed in */
    private fun myEditPath(tabId: String): String = "$TABS/$tabId/edits/${signedInUidForSubmitting()}"

    override suspend fun submitTabEdit(edit: TabEditRequestType) {
        val fields = mapOf(
            "tab_id" to edit.tab_id,
            "content" to edit.content,
            "version_description" to edit.version_description,
            "difficulty" to edit.difficulty,
            "tuning" to edit.tuning,
            "capo" to edit.capo,
            "summary" to edit.summary,
            "status" to "pending",
            "updated_at" to FirestoreFieldValue.ServerTimestamp,
        )
        firestore.batch(FirestoreWrite.Set(myEditPath(edit.tab_id), fields, merge = false), FirestoreWrite.Delete(myReviewResponse(edit.tab_id, isFix = true)))
        AppLog.v(TAG, "Suggested an edit to tab ${edit.tab_id}")
    }

    override suspend fun fetchMyTabEdit(tabId: String): TabEditRequestType? {
        if (signedInUid() == null) return null
        return firestore.get(myEditPath(tabId))?.fields?.let { tabEdit(tabId, it) }
    }

    /** The suggested fix to [tabId] stored as [fields] */
    private fun tabEdit(tabId: String, fields: Map<String, Any?>) = TabEditRequestType(
        tab_id = tabId,
        content = fields.string("content"),
        version_description = fields.string("version_description"),
        difficulty = fields.string("difficulty"),
        tuning = fields.string("tuning"),
        capo = (fields["capo"] as? Number)?.toInt() ?: 0,
        summary = fields.string("summary"),
    )

    /** The path of the moderators' answer about the user's own tab [tabId], or their fix to it if [isFix]; throws [IllegalStateException] if nobody is signed in */
    private fun myReviewResponse(tabId: String, isFix: Boolean): String {
        val uid = signedInUidForSubmitting()
        return "$TABS/$tabId/$RESPONSES/${if (isFix) uid else AUTHOR_RESPONSE}"
    }

    override suspend fun fetchReviewResponses(): List<ReviewResponse> {
        val uid = signedInUid() ?: return emptyList()
        val query = FirestoreQuery(RESPONSES, FirestoreFilter.EqualTo("uid", uid), limit = MAX_REVIEW_RESPONSES, isCollectionGroup = true)
        val responses = firestoreCall { firestore.get(query, serverOnly = true) }.documents.map { document ->
            val fields = document.fields
            val tabId = fields.string("tab_id")
            @Suppress("UNCHECKED_CAST")
            val fix = fields["fix"] as? Map<String, Any?>
            ReviewResponse(
                tabId = tabId,
                accountUid = uid,
                isFix = fields["kind"] == "fix",
                isApproved = fields["decision"] == DECISION_APPROVE,
                isEscalated = fields["decision"] == DECISION_ESCALATE,
                reason = fields.string("reason"),
                reviewedAt = (fields["reviewed_at"] as? Number)?.toLong() ?: 0,
                isRead = fields["read"] == true,
                songName = fields.string("song_name"),
                artistName = fields.string("artist_name"),
                fix = fix?.let { tabEdit(tabId, it) },
            )
        }
        // an author can have one about their tab and one about their own fix to it, but only the latest is shown
        return responses.groupBy { it.tabId }.values.map { sameTab -> sameTab.maxBy { it.reviewedAt } }
    }

    override suspend fun markReviewResponseRead(tabId: String, isFix: Boolean) = firestore.update(myReviewResponse(tabId, isFix), mapOf("read" to true))

    override suspend fun deleteReviewResponse(tabId: String, isFix: Boolean) = firestore.delete(myReviewResponse(tabId, isFix))

    /** The path of [tabId]'s invite with [secret] */
    private fun tabInvite(tabId: String, secret: String) = "$TABS/$tabId/${SharingRules.INVITES_COLLECTION}/$secret"

    /** The path of [tabId]'s collection of access records */
    private fun tabAccess(tabId: String) = "$TABS/$tabId/${SharingRules.ACCESS_COLLECTION}"

    /** The path of [tabId]'s collection of invites */
    private fun tabInvites(tabId: String) = "$TABS/$tabId/${SharingRules.INVITES_COLLECTION}"

    /** Batches of [DELETE_BATCH_SIZE] to stay under the rules' limit on document reads */
    private suspend fun deleteAll(query: FirestoreQuery) {
        do {
            val found = firestore.get(query, serverOnly = true).documents
            for (chunk in found.chunked(DELETE_BATCH_SIZE)) {
                firestore.batch(*chunk.map { FirestoreWrite.Delete("${query.collectionPath}/${it.id}") }.toTypedArray())
            }
        } while (found.size >= query.limit)
    }


    override suspend fun createTabInvite(tabId: String, secret: String, invite: SharingRules.Invite) {
        firestoreCall {
            firestore.set(tabInvite(tabId, secret), mapOf("by" to invite.by, "expiresAt" to FirestoreFieldValue.Timestamp(invite.expiresAtMs)))
        }
        AppLog.v(TAG, "Created an invite to tab $tabId")
    }

    override suspend fun fetchTabInvite(tabId: String, secret: String): SharingRules.Invite? = firestoreCall {
        SharingRules.parseInvite(firestore.get(tabInvite(tabId, secret), serverOnly = true)?.fields)
    }

    override suspend fun joinTab(tabId: String, uid: String, access: Map<String, Any>) {
        firestoreCall {
            firestore.batch(
                FirestoreWrite.Set("${tabAccess(tabId)}/$uid", access + ("joinedAt" to FirestoreFieldValue.ServerTimestamp), merge = false),
                FirestoreWrite.Update("$TABS/$tabId", mapOf(SharingRules.READERS_FIELD to FirestoreFieldValue.ArrayUnion(listOf(uid)))),
            )
        }
        AppLog.v(TAG, "Joined tab $tabId")
    }

    override suspend fun removeTabReader(tabId: String, uid: String) {
        val me = signedInUidForSubmitting()
        // a reader leaving changes only the readers; the author's changes also say when they made them
        val change = if (uid == me) {
            mapOf<String, Any?>(SharingRules.READERS_FIELD to FirestoreFieldValue.ArrayRemove(listOf(uid)))
        } else {
            mapOf(SharingRules.READERS_FIELD to FirestoreFieldValue.ArrayRemove(listOf(uid)), "updated_at" to FirestoreFieldValue.ServerTimestamp)
        }
        firestoreCall {
            firestore.batch(FirestoreWrite.Update("$TABS/$tabId", change), FirestoreWrite.Delete("${tabAccess(tabId)}/$uid"))
        }
        AppLog.v(TAG, "Removed a reader from tab $tabId")
    }

    override suspend fun hasLiveTabInvites(tabId: String, nowMs: Long): Boolean = firestoreCall {
        firestore.get(FirestoreQuery(tabInvites(tabId), liveInvites(nowMs), limit = 1), serverOnly = true).documents.isNotEmpty()
    }

    override suspend fun cancelTabInvites(tabId: String, nowMs: Long) {
        firestoreCall { deleteAll(FirestoreQuery(tabInvites(tabId), liveInvites(nowMs), limit = INVITES_PER_QUERY)) }
        AppLog.v(TAG, "Cancelled the invites to tab $tabId")
    }

    override suspend fun cancelTabInvitesBy(tabId: String, uid: String) {
        firestoreCall { deleteAll(FirestoreQuery(tabInvites(tabId), FirestoreFilter.EqualTo("by", uid), limit = INVITES_PER_QUERY)) }
    }

    override suspend fun fetchTabAccess(tabId: String): List<SharingRules.Access> = firestoreCall {
        firestore.get(FirestoreQuery(tabAccess(tabId), ALL_ACCESS, limit = SharingRules.MAX_READERS), serverOnly = true).documents.map { SharingRules.parseAccess(it.id, it.fields) }
    }

    override suspend fun fetchTabAccess(tabId: String, uid: String): SharingRules.Access? = firestoreCall {
        firestore.get("${tabAccess(tabId)}/$uid", serverOnly = true)?.let { SharingRules.parseAccess(uid, it.fields) }
    }

    override suspend fun shareTabVia(tabId: String, playlistId: String) {
        signedInUidForSubmitting()
        firestoreCall {
            firestore.update(
                "$TABS/$tabId",
                mapOf(
                    SharingRules.SHARED_VIA_FIELD to FirestoreFieldValue.ArrayUnion(listOf(playlistId)),
                    "updated_at" to FirestoreFieldValue.ServerTimestamp,
                ),
            )
        }
        AppLog.v(TAG, "Shared tab $tabId through playlist $playlistId")
    }

    override suspend fun addChordFollowCalibration(report: ChordFollowCalibrationReport) {
        firestore.set(
            "$CHORD_FOLLOW_CALIBRATIONS/${firestore.autoId(CHORD_FOLLOW_CALIBRATIONS)}",
            mapOf(
                "defaultsVersion" to report.defaultsVersion,
                "calibration" to report.calibration.toFields(),
                "applied" to report.applied,
                "accuracyBefore" to report.accuracyBefore,
                "accuracyDefault" to report.accuracyDefault,
                "accuracyAfter" to report.accuracyAfter,
                "capo" to report.capo,
                "keyOffset" to report.keyOffset,
                "soundSeconds" to report.soundSeconds,
                "frames" to report.frames,
                "chordChanges" to report.chordChanges,
                "rmsPercentiles" to report.rmsPercentiles,
                "flatnessPercentiles" to report.flatnessPercentiles,
                "bestMatchPercentiles" to report.bestMatchPercentiles,
                "playedMatchPercentiles" to report.playedMatchPercentiles,
                "chords" to report.chords.map {
                    mapOf(
                        "name" to it.name,
                        "frames" to it.frames,
                        "chroma" to it.chroma,
                        "defaultAccuracy" to it.defaultAccuracy,
                        "fittedAccuracy" to it.fittedAccuracy,
                    )
                },
                "defaultReplay" to report.defaultReplay.toFields(),
                "fittedReplay" to report.fittedReplay.toFields(),
                "tappedPositions" to report.tappedPositions,
                "chordSecondsPercentiles" to report.chordSecondsPercentiles,
                "tabChords" to report.tabChords,
                "distinctChords" to report.distinctChords,
                "sampleRate" to report.sampleRate,
                "instrument" to report.instrument,
                "pitchRange" to report.pitchRange.toFields(),
                *report.tab.toFields(),
                "createdAt" to FirestoreFieldValue.ServerTimestamp,
            ),
        )
    }

    override suspend fun addChordFollowSession(report: ChordFollowSessionReport) {
        firestore.set(
            "$CHORD_FOLLOW_SESSIONS/${firestore.autoId(CHORD_FOLLOW_SESSIONS)}",
            mapOf(
                "defaultsVersion" to report.defaultsVersion,
                "calibration" to report.calibration.toFields(),
                "calibrated" to report.calibrated,
                "capo" to report.capo,
                "keyOffset" to report.keyOffset,
                "keyFromCalibration" to report.keyFromCalibration,
                "sampleRate" to report.sampleRate,
                "instrument" to report.instrument,
                "tabChords" to report.tabChords,
                "distinctChords" to report.distinctChords,
                "chordChanges" to report.chordChanges,
                "durationSeconds" to report.durationSeconds,
                "soundSeconds" to report.soundSeconds,
                "droppedSilent" to report.droppedSilent,
                "droppedNoise" to report.droppedNoise,
                "droppedNoMatch" to report.droppedNoMatch,
                "keyFoundSeconds" to report.keyFoundSeconds,
                "listeningSeconds" to report.listeningSeconds,
                "followingSeconds" to report.followingSeconds,
                "lostSeconds" to report.lostSeconds,
                "struggled" to report.struggled,
                "strugglingSeconds" to report.strugglingSeconds,
                "corrections" to report.corrections.map { mapOf("atSeconds" to it.atSeconds, "from" to it.from, "to" to it.to) },
                "calibrationOffered" to report.calibrationOffered,
                "calibrationStarted" to report.calibrationStarted,
                "positions" to report.positions,
                "pitchRange" to report.pitchRange.toFields(),
                *report.tab.toFields(),
                "createdAt" to FirestoreFieldValue.ServerTimestamp,
            ),
        )
    }

    /** The tab a chord following report is about as its top-level Firestore fields; none when it isn't known */
    private fun ChordFollowTab?.toFields(): Array<Pair<String, Any?>> = if (this == null) {
        emptyArray()
    } else {
        arrayOf("tabId" to tabId, "transpose" to transpose, "simplified" to simplified)
    }

    /** This calibration as Firestore fields, as firestore.rules' `isChordFollowCalibration` expects */
    private fun ChordFollowCalibration.toFields(): Map<String, Any?> = mapOf(
        "minRms" to minRms,
        "maxFlatness" to maxFlatness,
        "minMatch" to minMatch,
        "sharpness" to sharpness,
        "rootWeight" to rootWeight,
        "toneWeight" to toneWeight,
        "extensionWeight" to extensionWeight,
        "fifthAboveWeight" to fifthAboveWeight,
        "majorThirdAboveWeight" to majorThirdAboveWeight,
    )

    /** This pitch range as Firestore fields */
    private fun ChordFollowCalibrationReport.PitchRange.toFields(): Map<String, Any?> = mapOf(
        "octaveEnergy" to octaveEnergy,
        "lowestHzPercentiles" to lowestHzPercentiles,
        "highestHzPercentiles" to highestHzPercentiles,
    )

    /** This replay as Firestore fields, as firestore.rules' `isChordFollowReplay` expects */
    private fun ChordFollowCalibrationReport.Replay.toFields(): Map<String, Any?> = mapOf(
        "accuracy" to accuracy,
        "droppedSilent" to droppedSilent,
        "droppedNoise" to droppedNoise,
        "droppedNoMatch" to droppedNoMatch,
        "keyFoundSeconds" to keyFoundSeconds,
        "landingSecondsPercentiles" to landingSecondsPercentiles,
        "missedChanges" to missedChanges,
        "positions" to positions,
    )

    /** @throws IllegalStateException if nobody is signed in */
    private fun signedInUidForSubmitting(): String =
        signedInUid() ?: throw IllegalStateException("Sign in to submit songs, tabs and edits")

    /** The text field [name], or empty if it's missing or not text */
    private fun Map<String, Any?>.string(name: String): String = this[name] as? String ?: ""

    internal companion object {
        /** The tabs collection */
        const val TABS = "tabs"
        /** The songs collection */
        const val SONGS = "songs"
        /** The artists collection */
        const val ARTISTS = "artists"
        /** Chord following calibrations, which only the backend's maintainers read */
        const val CHORD_FOLLOW_CALIBRATIONS = "chordFollowCalibrations"
        /** How chord following went in real use, which only the backend's maintainers read */
        const val CHORD_FOLLOW_SESSIONS = "chordFollowSessions"

        /** The collection under each tab with the moderators' answers: [AUTHOR_RESPONSE], and one named by the uid of each user who suggested a fix */
        private const val RESPONSES = "responses"

        /** The answer about the tab itself, which its author reads */
        private const val AUTHOR_RESPONSE = "author"

        /** The `decision` of a tab or fix moderators approved */
        private const val DECISION_APPROVE = "approve"

        /** The `decision` of one that a person still has to decide about */
        private const val DECISION_ESCALATE = "escalate"

        /** The most answers fetched; there's one for each tab the user hasn't finished with, so far fewer in practice */
        private const val MAX_REVIEW_RESPONSES = 50

        /** Firestore rejects 'in' queries with more than 30 comparison values */
        const val FIRESTORE_MAX_IN_VALUES = 30

        /** How many documents under a tab one batch deletes: firestore.rules reads the tab for each */
        const val DELETE_BATCH_SIZE = 10

        /** As the website's `cancelInvites` */
        const val INVITES_PER_QUERY = 100

        /** Invites that haven't expired by [nowMs], in epoch milliseconds */
        fun liveInvites(nowMs: Long): FirestoreFilter = FirestoreFilter.GreaterThan("expiresAt", FirestoreFieldValue.Timestamp(nowMs))

        /** The rules make each access record have a `joinedAt` time, so this filters nothing out, but every query has a where clause */
        val ALL_ACCESS: FirestoreFilter = FirestoreFilter.GreaterThan("joinedAt", FirestoreFieldValue.Timestamp(0))

        /** Expired or not: the rules make each invite have an `expiresAt` time */
        val ALL_INVITES: FirestoreFilter = FirestoreFilter.GreaterThan("expiresAt", FirestoreFieldValue.Timestamp(0))

        /** The statuses of tabs anyone can read */
        val PUBLIC_STATUSES = listOf(Tab.STATUS_APPROVED, Tab.STATUS_PENDING)

        /** Two disjunctions per tab (approved or pending) when nobody is signed in; Firestore allows 30 */
        const val SIGNED_OUT_TABS_PER_QUERY = 15

        /** The most private and taken-down versions of a song listed for admins */
        private const val HIDDEN_VERSIONS_LIMIT = 50

        /** The fields written for a new `songs` document */
        fun songFields(song: SongRequestType): Map<String, Any?> = with(song) {
            mapOf(
                "song_id" to song_id,
                "song_name" to song_name,
                "artist_name" to artist_name,
                "artist_id" to artist_id,
                "song_genre" to song_genre,
                "total_votes" to total_votes,
                "versions_count" to versions_count,
                "status" to status,
                "created_by" to created_by,
            )
        }
    }
}
