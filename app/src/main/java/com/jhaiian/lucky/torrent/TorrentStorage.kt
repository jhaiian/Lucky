package com.jhaiian.lucky.torrent

import android.content.Context
import android.net.Uri
import android.system.Os
import com.jhaiian.lucky.data.NetworkStreams
import com.jhaiian.lucky.data.WatchHistory
import com.jhaiian.lucky.engine.LuckyEngine
import java.io.File

internal object TorrentStorage {
    private const val FOLDER = "torrents"
    private const val VIDEOS = "data"
    private const val DETAILS = "details"
    private const val RESERVED_BYTES = 256L * 1024 * 1024
    private const val BLOCK_BYTES = 512L

    private fun folder(context: Context, name: String) = File(context.noBackupFilesDir, "$FOLDER/$name")

    fun prepare(context: Context): Boolean = LuckyEngine.prepareTorrents(File(context.noBackupFilesDir, FOLDER).path)

    fun file(context: Context, hash: String, path: String): File = File(folder(context, VIDEOS), "$hash/$path")

    fun room(context: Context, hash: String): Long {
        val leaving = folder(context, VIDEOS).listFiles().orEmpty().filter { it.name != hash }
        val freed = leaving.sumOf { video -> video.walk().filter { it.isFile }.sumOf { Os.stat(it.path).st_blocks * BLOCK_BYTES } }
        return context.noBackupFilesDir.usableSpace + freed - RESERVED_BYTES
    }

    fun clearLeftovers(context: Context) {
        if (!folder(context, VIDEOS).list().isNullOrEmpty() && prepare(context)) LuckyEngine.clearTorrents(keep = null)
    }

    fun forgetDetails(context: Context, hash: String) {
        File(folder(context, DETAILS), "$hash${TorrentLinks.FILE_EXTENSION}").delete()
    }

    fun dropUnlistedDetails(context: Context, keep: String?) {
        val listed = NetworkStreams.recent(context).value.map { it.url } + WatchHistory.entries(context).value.keys
        val hashes = listed.mapNotNull { TorrentLinks.hashOf(Uri.parse(it)) } + listOfNotNull(keep)
        folder(context, DETAILS).listFiles().orEmpty().filter { it.nameWithoutExtension !in hashes }.forEach { it.delete() }
    }
}
