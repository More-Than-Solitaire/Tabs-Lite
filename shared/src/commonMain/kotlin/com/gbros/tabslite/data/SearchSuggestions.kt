package com.gbros.tabslite.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** The searches suggested for a query, as stored in the local database */
@Entity(tableName = "search_suggestions")
data class SearchSuggestions(
    /** The search query these suggestions are for */
    @PrimaryKey val query: String,
    /** The suggested searches for [query] */
    @ColumnInfo(name = "suggested_searches") val suggestedSearches: List<String>
)
