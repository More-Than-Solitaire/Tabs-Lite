package com.gbros.tabslite.data

import com.gbros.tabslite.utilities.ErrorReports
import com.gbros.tabslite.utilities.TAG
import com.gbros.tabslite.utilities.UsageMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

/** A feature that needs Tabs Lite Pro, as the usage metrics name it; the website has the same names in `web/src/model/proMetrics.ts` */
enum class ProFeature(
    /** The `feature` attribute's value */
    val value: String,
) {
    /** Favorites, playlists, tags and saved searches on every device; used when a change made on another device arrives */
    Sync("sync"),

    /** Sharing a playlist with a link */
    SharePlaylist("share_playlist"),

    /** Inviting people to a playlist or private tab */
    Invite("invite"),

    /** Turning pages with a page turner, foot pedal or keyboard, and moving through a playlist from the keyboard */
    PageTurner("page_turner"),

    /** Chords for an instrument that needs Pro */
    ChordInstrument("chord_instrument"),

    /** Chords in an alternate tuning */
    ChordTuning("chord_tuning"),

    /** Choosing which kinds of chord Simplify keeps */
    Simplify("simplify"),

    /** A built-in tuning of the tuner that needs Pro, by itself or for its instrument */
    TunerTuning("tuner_tuning"),

    /** A tuning the user made for the tuner */
    CustomTuning("custom_tuning"),

    /** The tuner's A4 at another pitch */
    ReferencePitch("reference_pitch"),

    /** Hiding the system bars all the time */
    Immersive("immersive"),

    /** Changing how see-through the autoscroll button is */
    ButtonOpacity("button_opacity"),

    /** Showing tabs on a TV */
    Cast("cast"),

    /** Sending feedback with Pro, which is answered first */
    PrioritySupport("priority_support");

    companion object {
        /** The feature that the Apple apps' message [key] (a string resource's name) says needs Pro, or null for another message */
        fun ofMessage(key: String, inTuner: Boolean): ProFeature? = when (key) {
            "message_playlist_share_pro_needed" -> SharePlaylist
            "message_invite_pro_needed" -> Invite
            "message_page_turner_pro_needed" -> PageTurner
            "message_instrument_pro_needed" -> ChordInstrument
            "message_tuning_pro_needed" -> if (inTuner) TunerTuning else ChordTuning
            "simplify_plus_needed" -> Simplify
            "message_custom_tuning_pro_needed" -> CustomTuning
            "message_reference_pitch_pro_needed" -> ReferencePitch
            "message_immersive_pro_needed" -> Immersive
            "message_button_opacity_pro_needed" -> ButtonOpacity
            else -> null
        }
    }
}

/**
 * Records what leads people to Pro (`pro.offer`, `pro.purchase`) and which of its features they use (`pro.feature.used`).
 * What it remembers for that stays on this device; nothing sent says who it was, or links one sample to another.
 */
class ProMetrics(
    /** Keeps what was last reported, and the last locked feature run into */
    private val dataAccess: DataAccess,
    /** Runs the recording, which reads and writes [dataAccess] */
    private val scope: CoroutineScope,
    /** Tells which UTC day it is */
    private val clock: Clock,
    /** [AccountRepository.proSource] */
    private val proSource: () -> String,
) {
    /** Keeps two records from reading the same state */
    private val mutex = Mutex()

    /** The key and day of what was reported since the app started, so a page turner's every press doesn't read the database */
    private val reportedNow = mutableSetOf<Pair<String, LocalDate>>()

    /** Whether [purchaseFound] already counted the purchase whose result is still to come */
    private var countedPending = false

    /** The user ran into [feature] without Pro, and was told it needs it */
    fun promptShown(feature: ProFeature) = record {
        dataAccess.upsert(Preference(Preference.LAST_PRO_PROMPT, "${feature.value}=${today()}"))
        reportOffer("prompt", feature.value)
    }

    /** The account screen offered Pro */
    fun pageShown() = record { reportOffer("page", ledBy()) }

    /** The store's purchase sheet was opened for Pro */
    fun checkoutStarted() = record { reportOffer("checkout", ledBy()) }

    /** The store said how a purchase of [plan] went. A pending one is remembered, as it may be paid while the app isn't running. */
    fun purchaseFinished(plan: ProPlan, outcome: UsageMetrics.Outcome) = record {
        val alreadyCounted = outcome == UsageMetrics.Outcome.SUCCESS && countedPending
        countedPending = false
        if (alreadyCounted) return@record
        // a pending purchase stays pending while another try is cancelled or fails
        when (outcome) {
            UsageMetrics.Outcome.PENDING -> dataAccess.upsert(Preference(Preference.PENDING_PRO_PURCHASE, "${plan.name}=${ledBy()}"))
            UsageMetrics.Outcome.SUCCESS -> dataAccess.upsert(Preference(Preference.PENDING_PRO_PURCHASE, ""))
            else -> {}
        }
        UsageMetrics.proPurchaseFinished(plan.name.lowercase(), outcome, ledBy())
    }

    /** The store has a completed purchase: counts it if it was pending when the app last heard of it */
    fun purchaseFound() = record {
        val (plan, feature) = dataAccess.getPreferenceValue(Preference.PENDING_PRO_PURCHASE)?.split('=')?.takeIf { it.size == 2 } ?: return@record
        dataAccess.upsert(Preference(Preference.PENDING_PRO_PURCHASE, ""))
        countedPending = true
        UsageMetrics.proPurchaseFinished(plan.lowercase(), UsageMetrics.Outcome.SUCCESS, feature)
    }

    /** Someone with Pro used [feature] */
    fun used(feature: ProFeature) = record {
        for (period in duePeriods("used:${feature.value}")) UsageMetrics.proFeatureUsed(feature.value, period, proSource())
    }

    /** Reports that Pro was offered at [step] because of [feature], unless it already was today */
    private suspend fun reportOffer(step: String, feature: String) {
        for (period in duePeriods("$step:$feature")) UsageMetrics.proOffered(step, feature, period)
    }

    /** The last locked feature the user ran into in the past [PROMPT_COUNTS_DAYS] days, or [NO_FEATURE] */
    private suspend fun ledBy(): String {
        val (feature, day) = parseDays(dataAccess.getPreferenceValue(Preference.LAST_PRO_PROMPT)).entries.firstOrNull() ?: return NO_FEATURE
        return if (day.daysUntil(today()) in 0..PROMPT_COUNTS_DAYS) feature else NO_FEATURE
    }

    /** The periods [key] is to be reported for now ([duePeriods]), which are then counted as reported */
    private suspend fun duePeriods(key: String): List<String> {
        val today = today()
        if (!reportedNow.add(key to today)) return emptyList()
        val days = parseDays(dataAccess.getPreferenceValue(Preference.PRO_REPORT_DAYS))
        val due = duePeriods(days[key], today)
        if (due.isNotEmpty()) {
            dataAccess.upsert(Preference(Preference.PRO_REPORT_DAYS, (days + (key to today)).entries.joinToString(",") { "${it.key}=${it.value}" }))
        }
        return due
    }

    /** Runs [action] by itself, after those before it; a failure is reported, since metrics mustn't get in the user's way */
    private fun record(action: suspend () -> Unit) {
        scope.launch {
            try {
                mutex.withLock { action() }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                ErrorReports.unexpected(TAG, "Couldn't record the use of Pro: ${ex.message}", ex, "metrics.pro")
            }
        }
    }

    /** Today's date in UTC, as [UsageReporter]'s */
    private fun today(): LocalDate = clock.now().toLocalDateTime(TimeZone.UTC).date

    private companion object {
        /** How many days after running into a locked feature a purchase still counts as led by it */
        const val PROMPT_COUNTS_DAYS = 7

        /** The `feature` of an offer no locked feature led to, such as one opened from the menu */
        const val NO_FEATURE = "none"

        /** Reads `key=day` pairs separated by commas, leaving out any that can't be read */
        fun parseDays(stored: String?): Map<String, LocalDate> = stored.orEmpty().split(',').mapNotNull { pair ->
            val (key, day) = pair.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
            runCatching { LocalDate.parse(day) }.getOrNull()?.let { key to it }
        }.toMap()
    }
}
