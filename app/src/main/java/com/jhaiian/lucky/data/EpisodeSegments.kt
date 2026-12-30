package com.jhaiian.lucky.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class EpisodePart(val key: String) {
    OPENING("opening"),
    ENDING("ending")
}

data class PartSearch(val range: LongRange? = null, val compared: Set<String> = emptySet())

data class VideoSegments(val size: Long, val updatedAt: Long, val parts: Map<EpisodePart, PartSearch>) {
    fun search(part: EpisodePart): PartSearch = parts[part] ?: PartSearch()
}

object EpisodeSegments {
    private const val FILE_NAME = "episode_segments.json"
    private const val MAX_ENTRIES = 1_000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val writeLock = Any()
    private var loaded = false
    private val state = MutableStateFlow<Map<String, VideoSegments>>(emptyMap())

    fun entries(context: Context): StateFlow<Map<String, VideoSegments>> {
        ensureLoaded(context)
        return state.asStateFlow()
    }

    fun get(context: Context, video: VideoItem): VideoSegments? {
        ensureLoaded(context)
        return state.value[video.uri]?.takeIf { it.size == video.size }
    }

    fun record(context: Context, video: VideoItem, part: EpisodePart, peerUri: String, range: LongRange?) {
        ensureLoaded(context)
        synchronized(lock) {
            val entry = state.value[video.uri]?.takeIf { it.size == video.size }
            val previous = entry?.search(part) ?: PartSearch()
            val search = PartSearch(previous.range ?: range, previous.compared + peerUri)
            val updated = VideoSegments(video.size, System.currentTimeMillis(), entry?.parts.orEmpty() + (part to search))
            state.value = trimmed(state.value + (video.uri to updated))
        }
        persist(context)
    }

    fun remove(context: Context, uri: String) {
        ensureLoaded(context)
        synchronized(lock) {
            if (uri !in state.value) return
            state.value = state.value - uri
        }
        persist(context)
    }

    fun rename(context: Context, from: String, to: String) {
        if (from == to) return
        ensureLoaded(context)
        synchronized(lock) {
            val entry = state.value[from] ?: return
            state.value = (state.value - from) + (to to entry)
        }
        persist(context)
    }

    fun clear(context: Context) {
        synchronized(lock) {
            state.value = emptyMap()
            loaded = true
        }
        persist(context)
    }

    private fun trimmed(entries: Map<String, VideoSegments>): Map<String, VideoSegments> {
        if (entries.size <= MAX_ENTRIES) return entries
        val oldest = entries.entries.sortedBy { it.value.updatedAt }.take(entries.size - MAX_ENTRIES).map { it.key }
        return entries - oldest.toSet()
    }

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE_NAME)

    private fun searchJson(search: PartSearch): JSONObject {
        val json = JSONObject().put("compared", JSONArray(search.compared))
        search.range?.let { json.put("start", it.first).put("end", it.last) }
        return json
    }

    private fun searchFrom(json: JSONObject): PartSearch {
        val start = json.optLong("start", -1L)
        val end = json.optLong("end", -1L)
        val compared = json.optJSONArray("compared")
        return PartSearch(
            range = if (start in 0L until end) start..end else null,
            compared = if (compared == null) emptySet() else (0 until compared.length()).map { compared.optString(it) }.toSet()
        )
    }

    private fun ensureLoaded(context: Context) {
        synchronized(lock) {
            if (loaded) return
            loaded = true
            val source = file(context)
            if (!source.exists()) return
            runCatching {
                val array = JSONArray(source.readText())
                state.value = buildMap {
                    for (index in 0 until array.length()) {
                        val json = array.optJSONObject(index) ?: continue
                        val uri = json.optString("uri").takeIf { it.isNotEmpty() } ?: continue
                        val parts = EpisodePart.entries.mapNotNull { part -> json.optJSONObject(part.key)?.let { part to searchFrom(it) } }.toMap()
                        put(uri, VideoSegments(json.optLong("size"), json.optLong("updated"), parts))
                    }
                }
            }.onFailure {
                Log.w("EpisodeSegments", "Could not read saved intros and credits", it)
            }
        }
    }

    private fun persist(context: Context) {
        val target = file(context)
        scope.launch {
            synchronized(writeLock) {
                runCatching {
                    val array = JSONArray()
                    state.value.forEach { (uri, entry) ->
                        val json = JSONObject()
                            .put("uri", uri)
                            .put("size", entry.size)
                            .put("updated", entry.updatedAt)
                        entry.parts.forEach { (part, search) -> json.put(part.key, searchJson(search)) }
                        array.put(json)
                    }
                    val temp = File(target.parentFile, "$FILE_NAME.tmp")
                    temp.writeText(array.toString())
                    if (!temp.renameTo(target)) {
                        target.writeText(array.toString())
                        temp.delete()
                    }
                }.onFailure {
                    Log.w("EpisodeSegments", "Could not save intros and credits", it)
                }
            }
        }
    }
}
