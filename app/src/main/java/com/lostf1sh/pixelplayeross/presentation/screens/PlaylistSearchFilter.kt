package com.lostf1sh.pixelplayeross.presentation.screens

import com.lostf1sh.pixelplayeross.data.model.Song
import java.text.Normalizer
import java.util.Locale

/**
 * Filters playlist entries by title, artist or album, ignoring case and
 * diacritics. Every whitespace-separated token must match somewhere.
 *
 * The original [IndexedValue] entries are returned untouched, so duplicate
 * songs keep their occurrence identity and the playlist order is preserved.
 */
internal fun filterPlaylistEntries(
    entries: List<IndexedValue<Song>>,
    query: String
): List<IndexedValue<Song>> {
    val tokens = normalizeForPlaylistSearch(query)
        .split(WHITESPACE)
        .filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return entries
    return entries.filter { entry ->
        val song = entry.value
        val haystack = normalizeForPlaylistSearch(
            listOfNotNull(song.title, song.displayArtist, song.albumArtist, song.album)
                .joinToString(" ")
        )
        tokens.all { it in haystack }
    }
}

private val WHITESPACE = "\\s+".toRegex()

private fun normalizeForPlaylistSearch(text: String): String {
    val decomposed = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
    return decomposed.replace("\\p{InCombiningDiacriticalMarks}+".toRegex(), "").trim()
}
