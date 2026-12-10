package com.gbros.tabslite.data.servertypes

import kotlinx.serialization.Serializable

@Serializable
class SearchSuggestionType(var suggestions: List<String> = emptyList())
