package com.gbros.tabslite.data.servertypes

/** The fields of a new `artists` document ([created_by] is the creator's uid); not used by the app's code */
data class ArtistRequestType(val artist_id: String = "", val artist_name: String = "", val status: String = "pending", val created_by: String = "")
