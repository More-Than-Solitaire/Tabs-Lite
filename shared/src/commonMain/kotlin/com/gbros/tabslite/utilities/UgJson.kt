package com.gbros.tabslite.utilities

import com.gbros.tabslite.data.servertypes.SearchRequestType
import com.gbros.tabslite.data.servertypes.SearchSuggestionType
import com.gbros.tabslite.data.servertypes.ServerTimestampType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive

/**
 * Reads ultimate-guitar.com API responses. As Gson did before, it skips fields the app doesn't use,
 * accepts numbers where text is expected (and the reverse), and keeps the default for a null value.
 */
internal object UgJson {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    fun searchSuggestions(text: String): List<String> = json.decodeFromString<SearchSuggestionType>(text).suggestions

    /**
     * A page of search results. When the query has no exact results, UG answers with just a JSON
     * string: a suggested search ("did you mean").
     */
    fun searchPage(text: String): SearchRequestType {
        val element = json.parseToJsonElement(text)
        if (element is JsonPrimitive && element.isString) return SearchRequestType(element.content)
        return json.decodeFromJsonElement(SearchRequestType.serializer(), element)
    }

    fun topTabs(text: String): List<SearchRequestType.SearchResultTab> = json.decodeFromString(text)

    fun serverTimestamp(text: String): ServerTimestampType = json.decodeFromString(text)
}
