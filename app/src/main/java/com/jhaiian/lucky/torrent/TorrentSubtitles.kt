package com.jhaiian.lucky.torrent

import com.jhaiian.lucky.data.ShowMemory
import com.jhaiian.lucky.data.TrackLanguage
import com.jhaiian.lucky.data.VideoScanner
import java.util.Locale

internal object TorrentSubtitles {
    private const val MAX_BYTES = 10L * 1024 * 1024
    private const val MAX_FILES = 40
    private val betweenWords = Regex("""[^\p{L}]+""")

    fun of(details: TorrentDetails, videos: List<TorrentFile>, video: TorrentFile, locale: Locale): List<TorrentFile> {
        val found = details.files.filter { it.length in 1L..MAX_BYTES && VideoScanner.hasSubtitleExtension(it.name) }
        val order = compareBy<TorrentFile>(
            { if (speaks(it, video, locale)) 0 else if (speaks(it, video, Locale.ENGLISH)) 1 else 2 },
            { it.name.contains("forced", ignoreCase = true) },
            { it.name.lowercase(Locale.ROOT) }
        )
        return found.filter { belongsTo(it, video, videos) }.sortedWith(order).take(MAX_FILES)
    }

    private fun belongsTo(file: TorrentFile, video: TorrentFile, videos: List<TorrentFile>): Boolean {
        val home = video.path.substringBeforeLast(video.name)
        val alone = videos.none { it.index != video.index && it.path.startsWith(home) }
        if (videos.size == 1 || alone && file.path.startsWith(home)) return true
        val episode = ShowMemory.episodeNumber(video.title)
        return listOf(file.title, file.folder).any { name ->
            isNamedAfter(name, video.title) || episode != null && ShowMemory.episodeNumber(name) == episode
        }
    }

    private fun isNamedAfter(name: String, title: String): Boolean =
        name.startsWith(title, ignoreCase = true) && name.getOrNull(title.length)?.isLetterOrDigit() != true

    private fun speaks(file: TorrentFile, video: TorrentFile, locale: Locale): Boolean {
        val code = TrackLanguage.iso3(locale.language)
        val names = listOf(locale.getDisplayLanguage(Locale.ENGLISH), locale.getDisplayLanguage(locale))
        val label = if (isNamedAfter(file.title, video.title)) file.title.substring(video.title.length) else file.title
        return label.split(betweenWords).any { word ->
            names.any { it.equals(word, ignoreCase = true) } || word.length in 2..3 && TrackLanguage.iso3(word) == code
        }
    }
}
