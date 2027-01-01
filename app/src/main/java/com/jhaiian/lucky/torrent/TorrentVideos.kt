package com.jhaiian.lucky.torrent

import com.jhaiian.lucky.data.QueueItem
import com.jhaiian.lucky.data.VideoScanner
import java.text.Collator

internal object TorrentVideos {
    private val sample = Regex("""(^|[^a-z])sample([^a-z]|$)""", RegexOption.IGNORE_CASE)
    private val parts = Regex("""[0-9]+|[^0-9]+""")
    private val collator: Collator = Collator.getInstance().apply { strength = Collator.SECONDARY }

    private val naturally = Comparator<String> { first, second ->
        val left = parts.findAll(first).iterator()
        val right = parts.findAll(second).iterator()
        var order = 0
        while (order == 0 && left.hasNext() && right.hasNext()) order = compareParts(left.next().value, right.next().value)
        if (order != 0) order else left.hasNext().compareTo(right.hasNext())
    }

    private fun compareParts(first: String, second: String): Int {
        if (first[0] !in '0'..'9' || second[0] !in '0'..'9') return collator.compare(first, second)
        return compareValuesBy(first.trimStart('0'), second.trimStart('0'), { it.length }, { it })
    }

    fun of(details: TorrentDetails): List<TorrentFile> {
        val videos = details.files.filter { it.length > 0L && VideoScanner.hasVideoExtension(it.name) }
        val full = videos.filterNot { sample.containsMatchIn(it.path.substringBeforeLast('.')) }
        return full.ifEmpty { videos }.sortedWith(compareBy(naturally) { it.path })
    }

    fun queue(hash: String, videos: List<TorrentFile>): List<QueueItem> =
        videos.map { QueueItem(TorrentLinks.videoUri(hash, it.index), it.title) }
}
