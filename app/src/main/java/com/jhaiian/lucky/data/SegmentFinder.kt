package com.jhaiian.lucky.data

import android.content.Context
import android.net.Uri
import android.os.Process
import com.jhaiian.lucky.engine.Fingerprinter
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

object SegmentFinder {
    private const val STEP_MS = 20_000L
    private const val MAX_CACHED = 6
    private const val MAX_PEERS = 3
    private const val MIN_EPISODE_MS = 4 * 60_000L
    private const val OPENING_SHARE = 0.35
    private const val OPENING_LIMIT_MS = 12 * 60_000L
    private const val ENDING_SHARE = 0.25
    private const val ENDING_LIMIT_MS = 6 * 60_000L

    private data class CacheKey(val uri: String, val size: Long, val part: EpisodePart)

    private class Fingerprint(val startMs: Long, val hashes: IntArray)

    private val dashedEpisode = Regex("[\\s_]-[\\s_](\\d{1,4})(?:v\\d)?(?=[\\s_.\\[(]|$)")
    private val episodeOrder = compareBy<VideoItem>({ numberOf(it) ?: Long.MAX_VALUE }, { it.name.lowercase() })
    private val cache = LinkedHashMap<CacheKey, Fingerprint>(MAX_CACHED, 0.75f, true)
    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            task.run()
        }, "lucky-segments").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    suspend fun find(context: Context, uri: String, videos: List<VideoItem>, parts: List<EpisodePart>) {
        withContext(worker) {
            val episodes = episodesOf(uri, videos)
            val current = episodes.indexOfFirst { it.uri == uri }
            if (current < 0) return@withContext
            for (index in current..minOf(current + 1, episodes.lastIndex)) {
                for (part in parts) search(context, episodes, index, part)
            }
        }
    }

    private fun seriesOf(video: VideoItem): String? =
        ShowMemory.keyFor(video.name)
            ?: dashedEpisode.find(video.name)?.let { video.folderId + video.name.take(it.range.first).lowercase() }

    private fun numberOf(video: VideoItem): Long? =
        if (ShowMemory.keyFor(video.name) != null) {
            ShowMemory.episodeNumber(video.name)
        } else {
            dashedEpisode.find(video.name)?.groupValues?.get(1)?.toLong()
        }

    private fun episodesOf(uri: String, videos: List<VideoItem>): List<VideoItem> {
        val series = videos.firstOrNull { it.uri == uri }?.let { seriesOf(it) } ?: return emptyList()
        return videos.filter { it.durationMs >= MIN_EPISODE_MS && seriesOf(it) == series }.sortedWith(episodeOrder)
    }

    private fun peersOf(episodes: List<VideoItem>, index: Int): List<VideoItem> {
        val number = numberOf(episodes[index])
        return episodes.indices
            .filter { it != index && (number == null || numberOf(episodes[it]) != number) }
            .sortedBy { if (it > index) 2 * (it - index) - 1 else 2 * (index - it) }
            .take(MAX_PEERS)
            .map { episodes[it] }
    }

    private suspend fun search(context: Context, episodes: List<VideoItem>, index: Int, part: EpisodePart) {
        val video = episodes[index]
        for (peer in peersOf(episodes, index)) {
            val known = EpisodeSegments.get(context, video)?.search(part)
            if (known?.range != null) return
            if (known != null && peer.uri in known.compared) continue
            val first = fingerprint(context, video, part) ?: return
            val second = fingerprint(context, peer, part)
            currentCoroutineContext().ensureActive()
            val run = second?.let { Fingerprinter.sharedRun(first.hashes, it.hashes) }
            val range = run?.let { first.startMs + it.firstStartMs..first.startMs + it.firstEndMs }
            EpisodeSegments.record(context, video, part, peer.uri, range)
            if (second != null) {
                val peerRange = run?.let { second.startMs + it.secondStartMs..second.startMs + it.secondEndMs }
                EpisodeSegments.record(context, peer, part, video.uri, peerRange)
            }
        }
    }

    private fun regionOf(part: EpisodePart, durationMs: Long): LongRange = when (part) {
        EpisodePart.OPENING -> 0L..minOf((durationMs * OPENING_SHARE).toLong(), OPENING_LIMIT_MS)
        EpisodePart.ENDING -> durationMs - minOf((durationMs * ENDING_SHARE).toLong(), ENDING_LIMIT_MS)..durationMs
    }

    private suspend fun fingerprint(context: Context, video: VideoItem, part: EpisodePart): Fingerprint? {
        val key = CacheKey(video.uri, video.size, part)
        cache[key]?.let { return it }
        val region = regionOf(part, video.durationMs)
        val opened = Fingerprinter.open(context, Uri.parse(video.uri)) ?: return null
        val fingerprint = opened.use { reader ->
            val startMs = reader.seek(region.first) ?: return null
            val pieces = ArrayList<IntArray>()
            var position = startMs
            while (position < region.last) {
                currentCoroutineContext().ensureActive()
                pieces.add(reader.read(minOf(STEP_MS, region.last - position)) ?: break)
                position += STEP_MS
            }
            Fingerprint(startMs, joined(pieces))
        }
        cache[key] = fingerprint
        while (cache.size > MAX_CACHED) cache.remove(cache.keys.first())
        return fingerprint
    }

    private fun joined(pieces: List<IntArray>): IntArray {
        val all = IntArray(pieces.sumOf { it.size })
        var offset = 0
        for (piece in pieces) {
            piece.copyInto(all, offset)
            offset += piece.size
        }
        return all
    }
}
