package com.jhaiian.lucky.engine

import android.content.Context
import android.net.Uri

data class SubtitleTiming(val offsetMs: Long, val speed: Double) {
    fun subtitleTime(positionMs: Long): Long = ((positionMs - offsetMs) / speed).toLong()

    fun videoTime(subtitleMs: Long): Long = (subtitleMs * speed).toLong() + offsetMs
}

class SpeechListener private constructor(private val handle: Long) : AutoCloseable {

    fun listen(positionMs: Long) = LuckyEngine.speechListenerListen(handle, positionMs)

    fun align(lines: IntArray): SubtitleTiming? {
        val found = LuckyEngine.speechListenerAlign(handle, lines)?.takeIf { it.size == 3 } ?: return null
        return SubtitleTiming(found[0].toLong(), found[1].toDouble() / found[2])
    }

    override fun close() = LuckyEngine.releaseSpeechListener(handle)

    companion object {
        private const val BEST_TRACK = -1

        fun open(context: Context, uri: Uri, audioTrack: Int?): SpeechListener? {
            if (!LuckyEngine.isAvailable) return null
            val descriptor = runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull() ?: return null
            val handle = LuckyEngine.createSpeechListener(descriptor.detachFd(), audioTrack ?: BEST_TRACK)
            return if (handle != 0L) SpeechListener(handle) else null
        }
    }
}
