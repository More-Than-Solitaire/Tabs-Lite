package com.gbros.tabslite.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "search_suggestions")
data class SearchSuggestions(
    @PrimaryKey val query: String,
    @ColumnInfo(name = "suggested_searches") val suggestedSearches: List<String>
)
