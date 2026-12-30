package com.jhaiian.lucky.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.jhaiian.lucky.data.EpisodePart
import com.jhaiian.lucky.data.EpisodeSegments
import com.jhaiian.lucky.data.LibraryStore
import com.jhaiian.lucky.data.SegmentFinder
import com.jhaiian.lucky.data.VideoSegments
import com.jhaiian.lucky.engine.PlayerStatus
import kotlinx.coroutines.delay

private const val SEARCH_DELAY_MS = 5_000L
private const val LAST_PART_MARGIN_MS = 15_000L

private val EpisodePart.kind: SkipKind
    get() = when (this) {
        EpisodePart.OPENING -> SkipKind.INTRO
        EpisodePart.ENDING -> SkipKind.CREDITS
    }

private fun detectedSegmentAt(segments: VideoSegments, parts: List<EpisodePart>, positionMs: Long, durationMs: Long?): SkipSegment? {
    for (part in parts) {
        val range = segments.search(part).range ?: continue
        if (positionMs !in range || range.last - positionMs < MIN_REMAINING_MS) continue
        val last = part == EpisodePart.ENDING && durationMs != null && durationMs - range.last < LAST_PART_MARGIN_MS
        return SkipSegment(part.kind, range.last.takeIf { !last }, last)
    }
    return null
}

@Composable
internal fun rememberSkipSegment(uri: String, status: PlayerStatus, detect: Boolean, search: Boolean): SkipSegment? {
    val context = LocalContext.current
    val parts = remember(status.chapters, detect) {
        val named = if (status.chapters.size < 2) emptySet() else status.chapters.mapNotNull { skipKind(it.title) }.toSet()
        EpisodePart.entries.filter { detect && it.kind !in named }
    }
    val videos = LibraryStore.videos
    val video = remember(uri, videos) { videos.firstOrNull { it.uri == uri } }
    val found by EpisodeSegments.entries(context).collectAsState()
    LaunchedEffect(video, parts, search) {
        if (!search || video == null || parts.isEmpty()) return@LaunchedEffect
        delay(SEARCH_DELAY_MS)
        SegmentFinder.find(context.applicationContext, uri, LibraryStore.videos, parts)
    }
    skipSegmentAt(status.chapters, status.positionMs, status.durationMs)?.let { return it }
    val segments = found[uri]?.takeIf { it.size == video?.size } ?: return null
    return detectedSegmentAt(segments, parts, status.positionMs, status.durationMs)
}

@Composable
internal fun AutoSkipIntro(segment: SkipSegment?, enabled: Boolean, onSkip: (Long) -> Unit) {
    val skipped = remember { mutableSetOf<Long>() }
    val latestOnSkip by rememberUpdatedState(onSkip)
    val target = segment?.takeIf { enabled && it.kind == SkipKind.INTRO }?.endMs
    LaunchedEffect(target) {
        if (target != null && skipped.add(target)) latestOnSkip(target)
    }
}
