package com.jhaiian.lucky.engine

import android.content.Context
import android.net.Uri

class SharedRun(val firstStartMs: Long, val firstEndMs: Long, val secondStartMs: Long, val secondEndMs: Long)

class Fingerprinter private constructor(private val handle: Long) : AutoCloseable {

    fun seek(positionMs: Long): Long? = LuckyEngine.fingerprinterSeek(handle, positionMs).takeIf { it >= 0L }

    fun read(durationMs: Long): IntArray? = LuckyEngine.fingerprinterRead(handle, durationMs)?.takeIf { it.isNotEmpty() }

    override fun close() = LuckyEngine.releaseFingerprinter(handle)

    companion object {
        fun open(context: Context, uri: Uri): Fingerprinter? {
            if (!LuckyEngine.isAvailable) return null
            val descriptor = runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull() ?: return null
            val handle = LuckyEngine.createFingerprinter(descriptor.detachFd())
            return if (handle != 0L) Fingerprinter(handle) else null
        }

        fun sharedRun(first: IntArray, second: IntArray): SharedRun? {
            val run = LuckyEngine.sharedRun(first, second)?.takeIf { it.size == 4 } ?: return null
            return SharedRun(run[0].toLong(), run[1].toLong(), run[2].toLong(), run[3].toLong())
        }
    }
}
