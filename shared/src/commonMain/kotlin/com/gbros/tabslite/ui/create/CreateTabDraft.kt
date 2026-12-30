package com.gbros.tabslite.ui.create

import com.gbros.tabslite.data.tab.GUITAR
import com.gbros.tabslite.data.tab.SongGenre
import com.gbros.tabslite.data.tab.TabDifficulty
import com.gbros.tabslite.data.tab.TabTuning
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.data.tab.editor.TabInstrument
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject

// Drafts saved on devices have this format: a field that's renamed, or added without a default, stops them from opening.

/** Reads and writes [Draft] and [UnansweredTab], ignoring fields it doesn't know */
private val draftJson = Json { ignoreUnknownKeys = true }

/** As the tab has them, to tell whether the user changed anything */
@Serializable
internal data class Original(
    /** The content markup */
    val content: String,
    /** The version description */
    val versionDescription: String,
    /** The difficulty */
    val difficulty: TabDifficulty,
    /** The tuning, or null if there's none */
    val tuning: TabTuning?,
    /** The capo fret */
    val capo: Int,
)

/** The tab's details that the form, the drafts and what the screen filled in all have, so they're copied as one */
@Serializable
internal data class TabFields(
    /** As [CreateTabUiState.type] */
    val type: TabType = TabType.Chords,
    /** As [CreateTabUiState.kind] */
    val kind: NewTabKind = NewTabKind.Chords,
    /** As [CreateTabUiState.instrumentId]; empty only in drafts from before it was kept, until [withInstrument] fills it in */
    val instrumentId: String = "",
    /** As [CreateTabUiState.difficulty] */
    val difficulty: TabDifficulty = TabDifficulty.NotSet,
    /** As [CreateTabUiState.tuning] */
    val tuning: TabTuning? = null,
    /** As [CreateTabUiState.capo] */
    val capo: Int = 0,
) {
    /** As [CreateTabUiState.tunings] */
    val tunings: List<TabTuning> get() = TabTuning.forInstrument(instrumentId)

    /** What the tab is written for */
    val instrument: TabInstrument get() = TabInstrument(kind, type, instrumentId, tuning)

    /** These for another [instrument] */
    fun writtenFor(instrument: TabInstrument) =
        copy(kind = instrument.kind, type = instrument.type, instrumentId = instrument.instrumentId, tuning = instrument.tuning)

    /** These with their instrument, which a draft without one has from its type */
    fun withInstrument() = if (instrumentId.isEmpty()) copy(instrumentId = if (kind.isTabs) kind.instrumentId else type.instrument ?: GUITAR) else this

    /** [filled], except in the fields that were changed since they were as [before] */
    fun filledIn(before: TabFields, filled: TabFields) = TabFields(
        type = if (type == before.type) filled.type else type,
        kind = if (kind == before.kind) filled.kind else kind,
        instrumentId = if (instrumentId == before.instrumentId) filled.instrumentId else instrumentId,
        difficulty = if (difficulty == before.difficulty) filled.difficulty else difficulty,
        tuning = if (tuning == before.tuning) filled.tuning else tuning,
        capo = if (capo == before.capo) filled.capo else capo,
    )
}

/**
 * A field added here is also read in `snapshotOf`, filled in by `fillIn` and `restore`, and goes in
 * `toOriginal` if a fix can change it. One added to [TabFields] only needs `toOriginal`, and its line in [TabFields.filledIn].
 */
@Serializable
internal data class Snapshot(
    /** The content markup */
    val content: String = "",
    /** The version description */
    val versionDescription: String = "",
    /** The summary of a fix */
    val summary: String = "",
    /** The type, tuning and so on; in a stored draft they're beside the others ([FlatSerializer]) */
    val fields: TabFields = TabFields(),
    /** The picked song, or null while none is picked or it's new */
    val songId: String? = null,
    /** Null unless the picked song is new */
    val newSongGenre: SongGenre? = null,
    /** The new song's name; null unless the picked song is new */
    val newSongName: String? = null,
    /** The new song's artist; null unless the picked song is new */
    val newSongArtist: String? = null,
)

/**
 * What the form and the drafts both have besides the [Snapshot], so it's copied as one. A field added here needs a
 * default, or drafts saved before it won't open.
 */
@Serializable
internal data class KeptFields(
    /** The picked song's name, or empty */
    val songName: String,
    /** The picked song's artist, or empty */
    val artistName: String,
    /** The new song's artist once known: found by the song picker, or added on submitting */
    val newSongArtistId: String?,
    /** As [CreateTabUiState.keepPrivate] */
    val keepPrivate: Boolean,
    /** As [CreateTabUiState.hasPendingFix] */
    val hasPendingFix: Boolean,
    /** As [CreateTabUiState.replacesEarlierFix] */
    val replacesEarlierFix: Boolean = false,
    /** As [CreateTabUiState.declinedReason] */
    val declinedReason: String? = null,
    /** As [CreateTabUiState.isOwnTabPrivate] */
    val isOwnTabPrivate: Boolean = false,
    /** As [CreateTabUiState.wasPublished] */
    val wasPublished: Boolean = false,
    /** As [CreateTabUiState.createdTabId] */
    val createdTabId: String?,
    /** Whether the server has this new tab, but not the latest changes: submitting them updates that tab */
    val partlySent: Boolean = false,
)

/** Stores the fields of the object named [group] beside the others, as drafts had them before they were grouped: saved ones must still open */
internal abstract class FlatSerializer<T : Any>(serializer: KSerializer<T>, private val group: String) : JsonTransformingSerializer<T>(serializer) {
    override fun transformSerialize(element: JsonElement) = buildJsonObject {
        for ((name, value) in element.jsonObject) {
            if (name == group) value.jsonObject.forEach { (field, fieldValue) -> put(field, fieldValue) } else put(name, value)
        }
    }

    // each side ignores the fields it doesn't know, so both can read the whole object
    override fun transformDeserialize(element: JsonElement) = JsonObject(element.jsonObject + (group to element))
}

/** Stores a [Snapshot] with its [Snapshot.fields] beside the others */
internal object FlatSnapshotSerializer : FlatSerializer<Snapshot>(Snapshot.serializer(), "fields")

/** Stores a [Draft] with its [Draft.kept] beside the others; [Draft.serializer] alone would write another format */
private object FlatDraftSerializer : FlatSerializer<Draft>(Draft.serializer(), "kept")

/** The server may still get it, so submitting again sends it with the same ID rather than adding another. */
@Serializable
internal data class UnansweredTab(val id: String, val songId: String, val isPrivate: Boolean) {
    /** This as [decode] reads it */
    fun encode(): String = draftJson.encodeToString(serializer(), this)

    companion object {
        /** The tab stored as [encoded]; throws an exception if it can't be read */
        fun decode(encoded: String): UnansweredTab = draftJson.decodeFromString(serializer(), encoded)
    }
}

/** What's kept of a tab being written, made by [of]. Tabs can be long, so each content is only stored where it differs. */
@Serializable
internal data class Draft(
    /** The fields as they are now */
    @Serializable(with = FlatSnapshotSerializer::class)
    val editing: Snapshot,
    /** The fields as the screen filled them in, without the content: read [fullBaseline] instead */
    @Serializable(with = FlatSnapshotSerializer::class)
    val baseline: Snapshot,
    /** The baseline's content, or null if it's the same as [editing]'s */
    val baselineContent: String?,
    /** The fields as the tab being changed has them, without the content: read [fullOriginal] instead */
    val original: Original?,
    /** The original's content, or null if it's the same as the baseline's */
    val originalContent: String?,
    /** The song, privacy and so on; stored beside the others ([FlatSerializer]) */
    val kept: KeptFields,
    /** Whether the tab was submitted successfully */
    val submitted: Boolean,
    /** Whether the user saved it, rather than it being kept in case the app's process is stopped */
    val isSavedDraft: Boolean = false,
    /** The tab that was sent without an answer, read only from a draft the user saved */
    val unansweredTab: UnansweredTab? = null,
    /** The editor the user saved it under; null if they didn't, and in saved drafts from before there could be several */
    val savedDraftEditor: String? = null,
    /** Whether [editing] is as in the draft the user saved */
    val asSaved: Boolean = false,
) {
    /** The fields as the screen filled them in */
    val fullBaseline: Snapshot get() = baseline.copy(content = baselineContent ?: editing.content)

    /** The fields as the tab being changed has them, or null if it hadn't loaded or this is a new tab */
    val fullOriginal: Original? get() = original?.copy(content = originalContent ?: fullBaseline.content)

    /** This as [decode] reads it */
    fun encode(): String = draftJson.encodeToString(FlatDraftSerializer, this)

    companion object {
        /** A draft of these fields, with [baseline] and [original] as [fullBaseline] and [fullOriginal] return them */
        fun of(
            editing: Snapshot,
            baseline: Snapshot,
            original: Original?,
            kept: KeptFields,
            submitted: Boolean = false,
            isSavedDraft: Boolean = false,
            unansweredTab: UnansweredTab? = null,
            savedDraftEditor: String? = null,
            asSaved: Boolean = false,
        ) = Draft(
            editing = editing,
            baseline = baseline.copy(content = ""),
            baselineContent = baseline.content.takeIf { it != editing.content },
            original = original?.copy(content = ""),
            originalContent = original?.content?.takeIf { it != baseline.content },
            kept = kept,
            submitted = submitted,
            isSavedDraft = isSavedDraft,
            unansweredTab = unansweredTab,
            savedDraftEditor = savedDraftEditor,
            asSaved = asSaved,
        )

        /** The draft stored as [encoded]; throws an exception if it can't be read */
        fun decode(encoded: String): Draft = draftJson.decodeFromString(FlatDraftSerializer, encoded).let {
            it.copy(
                editing = it.editing.copy(fields = it.editing.fields.withInstrument()),
                baseline = it.baseline.copy(fields = it.baseline.fields.withInstrument()),
            )
        }
    }
}
