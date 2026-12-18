package com.gbros.tabslite.data.servertypes

import kotlinx.serialization.Serializable

/** UG's response to a search suggestion request: the suggested searches */
@Serializable
class SearchSuggestionType(var suggestions: List<String> = emptyList())
