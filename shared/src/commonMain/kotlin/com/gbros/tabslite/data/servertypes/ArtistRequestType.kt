package com.gbros.tabslite.data.servertypes

/**
 * A new artist, submitted by the signed in user with uid [created_by]
 */
data class ArtistRequestType(val artist_id: String = "", val artist_name: String = "", val status: String = "pending", val created_by: String = "")
