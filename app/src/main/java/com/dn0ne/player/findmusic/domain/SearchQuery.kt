package com.dn0ne.player.findmusic.domain

data class SearchQuery(
    val text: String,
    val field: SearchField = SearchField.All
)

enum class SearchField {
    All,
    Title,
    Artist,
    Album,
    Genre
}
