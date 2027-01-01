package com.jhaiian.lucky.torrent

import android.content.Context
import com.jhaiian.lucky.engine.LuckyEngine
import java.io.File

internal object TorrentStorage {
    private const val FOLDER = "torrents"
    private const val LIMIT_BYTES = 5L * 1024 * 1024 * 1024

    fun prepare(context: Context): Boolean = LuckyEngine.prepareTorrents(File(context.noBackupFilesDir, FOLDER).path)

    fun trim(keep: String? = null) {
        val saved = parseSaved(LuckyEngine.savedTorrents())
        var total = saved.sumOf { it.bytes }
        for (torrent in saved.sortedBy { it.usedAt }) {
            if (total <= LIMIT_BYTES) return
            if (torrent.hash != keep && LuckyEngine.removeTorrent(torrent.hash, keepDetails = true)) total -= torrent.bytes
        }
    }

    fun makeRoom(keep: String): Boolean {
        val oldest = parseSaved(LuckyEngine.savedTorrents()).filter { it.hash != keep && it.bytes > 0L }.minByOrNull { it.usedAt } ?: return false
        return LuckyEngine.removeTorrent(oldest.hash, keepDetails = true)
    }
}
