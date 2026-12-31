package com.dn0ne.player.findmusic.data.provider

internal fun String.containsAllWordsOf(query: String): Boolean =
    query.split(' ').filter { it.isNotBlank() }.all { contains(it, ignoreCase = true) }
