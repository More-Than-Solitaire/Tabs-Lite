package com.gbros.tabslite.data

import kotlin.time.Instant

/** Someone paying for Tabs Lite Pro for every account (`sponsorships/{id}`) */
data class Sponsorship(
    /** The same for every year of a sponsorship that renews */
    val id: String,
    /** Null until the maintainer has approved it */
    val name: String?,
    /** The end of the last year paid for */
    val endsAt: Instant,
    /** When everyone's Pro from it stops, a few days after [endsAt] while it renews */
    val proUntil: Instant,
) {
    companion object {
        /** Reads the document [id], with times in epoch milliseconds; null if it's incomplete */
        fun fromDocument(id: String, fields: Map<String, Any?>): Sponsorship? {
            fun time(field: String) = (fields[field] as? Number)?.toLong()?.let(Instant::fromEpochMilliseconds)
            return Sponsorship(id, name = fields["name"] as? String, endsAt = time("endsAt") ?: return null, proUntil = time("proUntil") ?: return null)
        }

        /** The backend shows no longer name (`MAX_SPONSOR_NAME`) */
        const val MAX_NAME_LENGTH = 40

        /** A link, an email address, or a character that breaks the line or hides text, as the backend's `cleanSponsorName` refuses */
        private val UNUSABLE = Regex("""://|www\.|@|\S\.\p{L}{2,}|[\p{Cc}\p{Cf}\p{Zl}\p{Zp}]""", RegexOption.IGNORE_CASE)

        /** Whether [name] can be shown as a sponsor's name once it's approved */
        fun isUsableName(name: String): Boolean = name.isNotBlank() && name.trim().length <= MAX_NAME_LENGTH && !UNUSABLE.containsMatchIn(name.trim())
    }
}

/** Pro an admin sponsors for one account, from its entitlement */
data class AccountSponsorship(
    /** Different each time the account is sponsored */
    val id: String,
    /** Who to say it's from ("Tabs Lite staff"), or null to say nothing */
    val name: String?,
    /** When it ends */
    val until: Instant,
)

/** The ways to sponsor Pro for everyone; [productId] is the Google Play product */
enum class SponsorPlan(val productId: String) {
    /** One year, paid once */
    Once("tabslite_sponsor_once"),

    /** A subscription that renews every year */
    Yearly("tabslite_sponsor_yearly"),
    ;

    companion object {
        /** Null for another product's ID */
        fun fromProductId(productId: String): SponsorPlan? = entries.firstOrNull { it.productId == productId }
    }
}

/** A sponsorship the signed in account paid for, as the backend's `mySponsorship` returns it */
data class OwnSponsorship(
    /** [Sponsorship.id] */
    val id: String,
    /** The end of the last year paid for */
    val endsAt: Instant,
    /** Whether everyone has Pro from it now */
    val isActive: Boolean,
    /** Whether another year will be charged at [endsAt] */
    val renews: Boolean,
    /** Whether it was bought through Google Play, which also manages it; otherwise it was bought on tabslite.com */
    val isFromGooglePlay: Boolean,
    /** The name the sponsor gave, shown to others or not; null if none can be shown */
    val name: String?,
    /** Whether others see [name] */
    val nameStatus: NameStatus,
    /** How many accounts said thanks */
    val thanks: Int,
) {
    /** Where the sponsor's name stands */
    enum class NameStatus {
        /** Waits for the maintainer */
        Waiting,

        /** Shown to everyone */
        Approved,

        /** The maintainer didn't show it, or there's none */
        NotShown,
    }

    companion object {
        /** Reads one of `mySponsorship`'s, with times in epoch milliseconds */
        fun fromMap(fields: Map<*, *>) = OwnSponsorship(
            id = fields["id"] as String,
            endsAt = Instant.fromEpochMilliseconds((fields["endsAt"] as Number).toLong()),
            isActive = fields["active"] == true,
            renews = fields["autoRenewing"] == true,
            isFromGooglePlay = fields["store"] == "google_play",
            name = fields["name"] as? String,
            nameStatus = when (fields["nameStatus"]) {
                "waiting" -> NameStatus.Waiting
                "approved" -> NameStatus.Approved
                else -> NameStatus.NotShown
            },
            thanks = (fields["thanks"] as? Number)?.toInt() ?: 0,
        )
    }
}

/** Who sponsors Pro for everyone now, from the backend, and thanking sponsors */
interface SponsorshipSource {
    /**
     * The sponsorships that give everyone Pro at [now]; empty if nobody does
     * @throws Exception if the server can't be reached: what it last said may be out of date
     */
    suspend fun active(now: Instant): List<Sponsorship>

    /** Thanks a sponsor as the account [uid], counted once however often it's said. Offline, it's sent once back online. */
    suspend fun thank(sponsorshipId: String, uid: String)

    /** Thanks whoever sponsors Pro for only the account [uid] ([AccountSponsorship]), otherwise as [thank] */
    suspend fun thankForAccount(sponsorshipId: String, uid: String)
}

/** Nobody sponsors Pro, for an edition without it */
object NoSponsorships : SponsorshipSource {
    override suspend fun active(now: Instant): List<Sponsorship> = emptyList()

    override suspend fun thank(sponsorshipId: String, uid: String) = Unit

    override suspend fun thankForAccount(sponsorshipId: String, uid: String) = Unit
}
