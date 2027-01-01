package com.jhaiian.lucky.torrent

import org.json.JSONArray
import org.json.JSONObject

data class TorrentFile(val index: Int, val path: String, val length: Long) {
    val name: String
        get() = path.substringAfterLast('/')
    val title: String
        get() = name.substringBeforeLast('.').ifBlank { name }
}

data class TorrentDetails(
    val hash: String,
    val name: String,
    val isPrivate: Boolean,
    val files: List<TorrentFile>
)

enum class TorrentPhase {
    OFFLINE,
    SEARCHING,
    DETAILS,
    CHECKING,
    LIVE,
    FAILED;

    companion object {
        fun parse(value: String): TorrentPhase = entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: OFFLINE
    }
}

enum class TorrentFailure {
    INVALID,
    NEWER_FORMAT,
    STORAGE_FULL,
    BROKEN,
    NO_VIDEO,
    UNREADABLE;

    companion object {
        fun parse(value: String): TorrentFailure? = when (value) {
            "" -> null
            "invalid" -> INVALID
            "newerFormat" -> NEWER_FORMAT
            "storageFull" -> STORAGE_FULL
            else -> BROKEN
        }
    }
}

data class TorrentFileProgress(val index: Int, val have: Long, val length: Long) {
    val complete: Boolean
        get() = have >= length
}

data class TorrentStatus(
    val hash: String,
    val phase: TorrentPhase,
    val failure: TorrentFailure?,
    val peers: Int,
    val download: Long,
    val upload: Long,
    val checked: Float,
    val waiting: Boolean,
    val buffered: Float,
    val files: List<TorrentFileProgress>
) {
    fun isComplete(index: Int): Boolean = files.any { it.index == index && it.complete }
}

internal data class TorrentOpening(val hash: String, val name: String?, val failure: TorrentFailure?)

internal data class SavedTorrent(val hash: String, val bytes: Long, val usedAt: Long)

private inline fun <T> JSONArray.mapObjects(transform: (JSONObject) -> T): List<T> = List(length()) { transform(getJSONObject(it)) }

internal fun parseOpening(json: String): TorrentOpening {
    if (json.isEmpty()) return TorrentOpening("", null, TorrentFailure.BROKEN)
    val opened = JSONObject(json)
    return TorrentOpening(
        hash = opened.optString("hash"),
        name = if (opened.isNull("name")) null else opened.getString("name").ifBlank { null },
        failure = TorrentFailure.parse(opened.optString("failure"))
    )
}

internal fun parseDetails(json: String): TorrentDetails? {
    if (json.isEmpty()) return null
    val details = JSONObject(json)
    return TorrentDetails(
        hash = details.getString("hash"),
        name = details.getString("name"),
        isPrivate = details.getBoolean("private"),
        files = details.getJSONArray("files").mapObjects { file ->
            TorrentFile(file.getInt("index"), file.getString("path"), file.getLong("length"))
        }
    )
}

internal fun parseStatus(json: String): TorrentStatus? {
    if (json.isEmpty()) return null
    val status = JSONObject(json)
    return TorrentStatus(
        hash = status.getString("hash"),
        phase = TorrentPhase.parse(status.getString("phase")),
        failure = TorrentFailure.parse(status.optString("failure")),
        peers = status.getInt("peers"),
        download = status.getLong("download"),
        upload = status.getLong("upload"),
        checked = status.getDouble("checked").toFloat(),
        waiting = status.getBoolean("waiting"),
        buffered = status.getDouble("buffered").toFloat(),
        files = status.getJSONArray("files").mapObjects { file ->
            TorrentFileProgress(file.getInt("index"), file.getLong("have"), file.getLong("length"))
        }
    )
}

internal fun parseSaved(json: String): List<SavedTorrent> {
    if (json.isEmpty()) return emptyList()
    return JSONArray(json).mapObjects { SavedTorrent(it.getString("hash"), it.getLong("bytes"), it.getLong("usedAt")) }
}
