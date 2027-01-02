package com.jhaiian.lucky.engine

import android.content.Context
import android.net.Uri
import android.os.Process
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class ScriptLine(val startMs: Long, val endMs: Long?, val text: String, val placed: Boolean) {
    companion object {
        fun listFrom(array: JSONArray?): List<ScriptLine> = buildList {
            if (array == null) return@buildList
            for (index in 0 until array.length()) {
                val line = array.optJSONObject(index) ?: continue
                val text = line.stringOrNull("text") ?: continue
                add(ScriptLine(line.optLong("startMs"), line.longOrNull("endMs"), text, line.optBoolean("placed")))
            }
        }
    }
}

class ScriptBatch(val lines: List<ScriptLine>, val progress: Float)

class ScriptReader private constructor(private val handle: Long) : AutoCloseable {

    private fun next(): ScriptBatch? {
        val thread = Process.myTid()
        val usualPriority = Process.getThreadPriority(thread)
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
        val json = try {
            LuckyEngine.scriptReaderRead(handle)
        } finally {
            Process.setThreadPriority(usualPriority)
        }
        val batch = JSONObject(json ?: return null)
        return ScriptBatch(ScriptLine.listFrom(batch.optJSONArray("lines")), batch.optDouble("progress", 0.0).toFloat())
    }

    private fun stop() = LuckyEngine.stopScriptReader(handle)

    override fun close() = LuckyEngine.releaseScriptReader(handle)

    companion object {
        private fun open(context: Context, uri: Uri, track: Int, positionMs: Long): ScriptReader? {
            if (!LuckyEngine.isAvailable) return null
            val descriptor = runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull() ?: return null
            val handle = LuckyEngine.createScriptReader(descriptor.detachFd(), track, positionMs)
            return if (handle != 0L) ScriptReader(handle) else null
        }

        suspend fun read(context: Context, uri: Uri, track: Int, positionMs: Long, onBatch: suspend (ScriptBatch) -> Unit) {
            withContext(Dispatchers.IO) {
                open(context, uri, track, positionMs)?.use { reader ->
                    coroutineScope {
                        val stopper = launch(start = CoroutineStart.UNDISPATCHED) {
                            try {
                                awaitCancellation()
                            } finally {
                                reader.stop()
                            }
                        }
                        while (true) {
                            val batch = reader.next() ?: break
                            ensureActive()
                            onBatch(batch)
                        }
                        stopper.cancel()
                    }
                }
            }
        }
    }
}
