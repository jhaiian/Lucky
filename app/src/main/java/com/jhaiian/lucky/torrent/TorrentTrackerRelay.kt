package com.jhaiian.lucky.torrent

import android.net.Network
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import javax.net.ssl.HttpsURLConnection
import kotlin.concurrent.thread

internal fun InputStream.readAtMost(limit: Int): ByteArray? {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
        val count = read(buffer)
        if (count < 0) return output.toByteArray()
        if (output.size() + count > limit) return null
        output.write(buffer, 0, count)
    }
}

internal class TorrentTrackerRelay private constructor(private val server: ServerSocket, private val network: Network?) : Closeable {
    private val token = UUID.randomUUID().toString()
    private val workers: ExecutorService = Executors.newFixedThreadPool(WORKERS)

    val prefix = "http://$LOOPBACK:${server.localPort}/announce?$TOKEN_KEY=$token&$TRACKER_KEY="

    private class Request(val target: String, val userAgent: String?)

    init {
        thread(name = "torrent-trackers", isDaemon = true) { accept() }
    }

    private fun accept() {
        while (!server.isClosed) {
            val client = try {
                server.accept()
            } catch (_: IOException) {
                break
            }
            try {
                workers.execute { serve(client) }
            } catch (_: RejectedExecutionException) {
                client.close()
            }
        }
    }

    private fun serve(client: Socket) {
        try {
            client.use {
                it.soTimeout = TIMEOUT_MS
                val body = read(it.getInputStream())?.let(::announce)
                val output = it.getOutputStream()
                val status = if (body == null) "502 Bad Gateway" else "200 OK"
                output.write("HTTP/1.1 $status\r\nContent-Length: ${body?.size ?: 0}\r\nConnection: close\r\n\r\n".toByteArray())
                if (body != null) output.write(body)
                output.flush()
            }
        } catch (error: IOException) {
            Log.w(TAG, "Tracker request dropped: ${error.message}")
        }
    }

    private fun read(input: InputStream): Request? {
        val reader = input.bufferedReader(Charsets.ISO_8859_1)
        val line = reader.readLine() ?: return null
        var userAgent: String? = null
        while (true) {
            val header = reader.readLine()
            if (header.isNullOrEmpty()) break
            if (header.startsWith(USER_AGENT, ignoreCase = true)) userAgent = header.substringAfter(':').trim()
        }
        val query = line.substringAfter(' ').substringBeforeLast(' ').substringAfter('?', "")
        val (own, forwarded) = query.split('&').partition { it.startsWith("$TOKEN_KEY=") || it.startsWith("$TRACKER_KEY=") }
        if ("$TOKEN_KEY=$token" !in own) return null
        val tracker = own.firstOrNull { it.startsWith("$TRACKER_KEY=") }?.substringAfter('=') ?: return null
        val address = URLDecoder.decode(tracker, "UTF-8")
        val separator = if ('?' in address) '&' else '?'
        return Request(address + separator + forwarded.joinToString("&"), userAgent)
    }

    private fun announce(request: Request): ByteArray? {
        try {
            val url = URL(request.target)
            val addresses = network?.getAllByName(url.host) ?: InetAddress.getAllByName(url.host)
            if (addresses.any { it.isLoopbackAddress || it.isAnyLocalAddress }) return null
            val connection = (network?.openConnection(url) ?: url.openConnection()) as? HttpsURLConnection ?: return null
            try {
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                request.userAgent?.let { connection.setRequestProperty(USER_AGENT, it) }
                if (connection.responseCode != HttpsURLConnection.HTTP_OK) return null
                return connection.inputStream.use { it.readAtMost(MAX_RESPONSE) }
            } finally {
                connection.disconnect()
            }
        } catch (error: IOException) {
            Log.w(TAG, "Tracker did not answer: ${error.message}")
            return null
        }
    }

    override fun close() {
        server.close()
        workers.shutdownNow()
    }

    companion object {
        private const val TAG = "TorrentTrackerRelay"
        private const val LOOPBACK = "127.0.0.1"
        private const val TOKEN_KEY = "t"
        private const val TRACKER_KEY = "u"
        private const val USER_AGENT = "User-Agent"
        private const val WORKERS = 4
        private const val BACKLOG = 16
        private const val TIMEOUT_MS = 15_000
        private const val MAX_RESPONSE = 1 shl 20

        fun start(network: Network?): TorrentTrackerRelay? = try {
            TorrentTrackerRelay(ServerSocket(0, BACKLOG, InetAddress.getByName(LOOPBACK)), network)
        } catch (error: IOException) {
            Log.w(TAG, "Secure trackers are not available: ${error.message}")
            null
        }
    }
}
