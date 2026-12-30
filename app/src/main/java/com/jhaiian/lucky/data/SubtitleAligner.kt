package com.jhaiian.lucky.data

import android.content.Context
import android.net.Uri
import com.jhaiian.lucky.engine.SpeechListener
import com.jhaiian.lucky.engine.SubtitleTiming
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

object SubtitleAligner {
    private const val CLIP_MS = 60_000L
    private const val MAX_CLIPS = 40
    private const val FIRST_CLIP_SHARE = 0.04
    private const val LAST_CLIP_SHARE = 0.94
    private const val GOLDEN_RATIO = 0.6180339887498949

    private val checkpoints = setOf(10, 15, 20, 30)

    suspend fun align(
        context: Context,
        uri: Uri,
        audioTrack: Int?,
        durationMs: Long,
        lines: IntArray,
        onProgress: suspend (Float) -> Unit
    ): SubtitleTiming? = withContext(Dispatchers.IO) {
        val startMs = (durationMs * FIRST_CLIP_SHARE).toLong()
        val room = ((durationMs * LAST_CLIP_SHARE).toLong() - startMs) / CLIP_MS
        val clips = spreadOut(room.toInt())
        val listener = SpeechListener.open(context, uri, audioTrack) ?: return@withContext null
        listener.use {
            clips.forEachIndexed { index, clip ->
                ensureActive()
                listener.listen(startMs + clip * CLIP_MS)
                onProgress((index + 1f) / clips.size)
                if (index + 1 in checkpoints || index == clips.lastIndex) {
                    listener.align(lines)?.let { return@withContext it }
                }
            }
        }
        null
    }

    private fun spreadOut(room: Int): List<Int> =
        generateSequence(1) { it + 1 }
            .map { (it * GOLDEN_RATIO % 1.0 * room).toInt() }
            .distinct()
            .take(minOf(room, MAX_CLIPS))
            .toList()
}
