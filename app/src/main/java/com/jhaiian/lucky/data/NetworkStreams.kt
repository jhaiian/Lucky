package com.jhaiian.lucky.data

import android.content.Context
import android.net.Uri
import android.os.Build
import com.jhaiian.lucky.BuildConfig
import com.jhaiian.lucky.torrent.TorrentLinks
import com.jhaiian.lucky.torrent.TorrentStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class NetworkStream(
    val url: String,
    val title: String?,
    val userAgent: String? = null,
    val referer: String? = null,
    val headers: String? = null,
    val usedAt: Long = System.currentTimeMillis()
) {
    val hasOptions: Boolean
        get() = userAgent != null || referer != null || headers != null
}

object NetworkStreams {
    private const val LIMIT = 25
    private val SCHEMES = setOf("http", "https")
    private val GENERIC_NAMES = setOf(
        "index", "master", "playlist", "manifest", "stream", "live", "video", "chunklist", "prog_index", "main", "mono", "media", "play"
    )

    private val lock = Any()
    private val state = MutableStateFlow<List<NetworkStream>>(emptyList())

    @Volatile
    private var loaded = false

    fun isNetwork(uri: Uri): Boolean = uri.scheme?.lowercase(Locale.ROOT) in SCHEMES

    fun isNetwork(uri: String): Boolean = runCatching { isNetwork(Uri.parse(uri)) }.getOrDefault(false)

    fun normalize(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null
        val spaced = trimmed.replace(Regex("\\s+"), "%20")
        val candidate = if ("://" in spaced) spaced else "https://$spaced"
        val uri = runCatching { Uri.parse(candidate) }.getOrNull() ?: return null
        val scheme = uri.scheme ?: return null
        if (!isNetwork(uri) || uri.host.isNullOrBlank()) return null
        val lower = scheme.lowercase(Locale.ROOT)
        return if (scheme == lower) candidate else lower + candidate.substring(scheme.length)
    }

    fun titleFor(url: String): String {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return url
        val last = uri.lastPathSegment
            ?.substringBeforeLast('.')
            ?.trim()
            ?.takeIf { it.isNotEmpty() && it.lowercase(Locale.ROOT) !in GENERIC_NAMES }
        return last ?: uri.host?.removePrefix("www.") ?: url
    }

    fun defaultUserAgent(): String = "Lucky/${BuildConfig.VERSION_NAME} (Linux; Android ${Build.VERSION.RELEASE})"

    fun recent(context: Context): StateFlow<List<NetworkStream>> {
        ensureLoaded(context)
        return state.asStateFlow()
    }

    fun find(context: Context, url: String): NetworkStream? {
        ensureLoaded(context)
        return state.value.firstOrNull { it.url == url }
    }

    fun remember(context: Context, stream: NetworkStream) {
        ensureLoaded(context)
        update(context) { current ->
            listOf(stream.copy(usedAt = System.currentTimeMillis())) + current.filterNot { it.url == stream.url }
        }
    }

    fun touch(context: Context, url: String, title: String?) {
        val existing = find(context, url)
        remember(context, existing?.copy(title = existing.title ?: title) ?: NetworkStream(url, title))
    }

    fun remove(context: Context, url: String) {
        ensureLoaded(context)
        update(context) { current -> current.filterNot { it.url == url } }
        forgetTorrent(context, url)
    }

    fun clear(context: Context) {
        ensureLoaded(context)
        val cleared = state.value
        update(context) { emptyList() }
        cleared.forEach { forgetTorrent(context, it.url) }
    }

    private fun forgetTorrent(context: Context, url: String) {
        TorrentLinks.hashOf(Uri.parse(url))?.let { TorrentStorage.forgetDetails(context, it) }
    }

    private fun update(context: Context, change: (List<NetworkStream>) -> List<NetworkStream>) {
        synchronized(lock) {
            val next = change(state.value).take(LIMIT)
            state.value = next
            persist(context, next)
        }
    }

    private fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            state.value = read(context)
            loaded = true
        }
    }

    private fun read(context: Context): List<NetworkStream> {
        val raw = LuckyPrefs.get(context).getString(LuckyPrefs.NETWORK_STREAMS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val json = array.optJSONObject(i) ?: continue
                    val url = json.optString("url").takeIf { it.isNotBlank() } ?: continue
                    add(
                        NetworkStream(
                            url = url,
                            title = json.text("title"),
                            userAgent = json.text("userAgent"),
                            referer = json.text("referer"),
                            headers = json.text("headers"),
                            usedAt = json.optLong("usedAt")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persist(context: Context, streams: List<NetworkStream>) {
        val array = JSONArray()
        streams.forEach { stream ->
            array.put(
                JSONObject()
                    .put("url", stream.url)
                    .put("title", stream.title.orEmpty())
                    .put("userAgent", stream.userAgent.orEmpty())
                    .put("referer", stream.referer.orEmpty())
                    .put("headers", stream.headers.orEmpty())
                    .put("usedAt", stream.usedAt)
            )
        }
        LuckyPrefs.get(context).edit().putString(LuckyPrefs.NETWORK_STREAMS, array.toString()).apply()
    }

    private fun JSONObject.text(key: String): String? = optString(key).takeIf { it.isNotBlank() }
}
