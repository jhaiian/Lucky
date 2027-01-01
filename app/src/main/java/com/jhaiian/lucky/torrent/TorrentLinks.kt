package com.jhaiian.lucky.torrent

import android.net.Uri

object TorrentLinks {
    const val MIME_TYPE = "application/x-bittorrent"
    const val FILE_EXTENSION = ".torrent"
    private const val SCHEME = "lucky-torrent"
    private val magnet = Regex("""magnet:\?[^\s"<>]+""", RegexOption.IGNORE_CASE)

    fun findMagnet(text: String): String? {
        val trimmed = text.trim()
        return if (trimmed.startsWith("magnet:?", ignoreCase = true)) trimmed.lineSequence().first() else magnet.find(text)?.value
    }

    fun isMagnet(uri: Uri): Boolean = uri.scheme.equals("magnet", ignoreCase = true)

    fun isTorrent(uri: String): Boolean = uri.startsWith("$SCHEME://")

    fun isTorrent(uri: Uri): Boolean = uri.scheme == SCHEME

    fun torrentUri(hash: String): String = "$SCHEME://$hash"

    fun videoUri(hash: String, index: Int): String = "${torrentUri(hash)}/$index"

    fun canPreload(next: String, playing: String): Boolean =
        !isTorrent(next) || next.substringBeforeLast('/') == playing.substringBeforeLast('/')

    fun hashOf(uri: Uri): String? = uri.takeIf { isTorrent(it) }?.host

    fun indexOf(uri: Uri): Int? = uri.takeIf { isTorrent(it) }?.lastPathSegment?.toIntOrNull()

    fun magnetFor(hash: String): String = "magnet:?xt=urn:btih:$hash"
}
