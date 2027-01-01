package com.jhaiian.lucky.torrent

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.SystemClock
import androidx.core.content.edit
import com.jhaiian.lucky.data.LuckyPrefs
import com.jhaiian.lucky.data.PlayQueue
import com.jhaiian.lucky.engine.LuckyEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

enum class TorrentGate { NOTICE, VPN, OFFLINE, MOBILE_DATA }

data class TorrentLaunch(val uri: String, val title: String, val external: Boolean, val startPositionMs: Long?)

data class TorrentState(
    val hash: String? = null,
    val title: String? = null,
    val details: TorrentDetails? = null,
    val videos: List<TorrentFile> = emptyList(),
    val video: Int? = null,
    val status: TorrentStatus? = null,
    val opening: Boolean = false,
    val external: Boolean = false,
    val startPositionMs: Long? = null,
    val gate: TorrentGate? = null,
    val declined: Boolean = false,
    val quiet: Boolean = false,
    val failure: TorrentFailure? = null,
    val launch: TorrentLaunch? = null
) {
    val needsNetwork: Boolean
        get() = details == null || video != null && status?.isComplete(video) != true

    val asksForMobileData: Boolean
        get() = gate == TorrentGate.MOBILE_DATA && !declined

    val isAlone: Boolean
        get() {
            val current = status ?: return false
            val searching = current.phase == TorrentPhase.SEARCHING || current.phase == TorrentPhase.DETAILS || current.phase == TorrentPhase.LIVE
            return gate == null && needsNetwork && searching && current.peers == 0 && (details == null || current.waiting)
        }
}

object TorrentStreams {
    private const val POLL_MS = 500L
    private const val QUIET_MS = 60_000L
    private const val REST_MS = 5 * 60_000L
    private const val RELEASE_WAIT_MS = 10_000L
    private const val RELEASE_POLL_MS = 50L
    private const val AHEAD_MS = 2 * 60_000L
    private const val MIN_AHEAD_BYTES = 32L * 1024 * 1024
    private const val MAX_TORRENT_BYTES = 16 * 1024 * 1024
    private const val WHOLE_FILE = -1L
    private const val NO_VIDEO = -1

    private class Route(val vpn: Network?)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine = Executors.newSingleThreadExecutor { Thread(it, "torrent-control") }.asCoroutineDispatcher()
    private val current = MutableStateFlow(TorrentState())
    private val awake = MutableStateFlow(true)
    private val allowedOnMobile = mutableSetOf<String>()

    private lateinit var app: Context
    private var work: Job? = null
    private var restTimer: Job? = null
    private var network: TorrentNetwork? = null
    private var visible = false
    private var playing = false
    private var durationMs = 0L
    private var aloneSince = 0L

    private var route: Route? = null
    private var relay: TorrentTrackerRelay? = null

    val state: StateFlow<TorrentState> = current.asStateFlow()

    private inline fun update(change: TorrentState.() -> TorrentState) {
        current.value = current.value.change()
    }

    fun open(context: Context, source: Uri, title: String? = null, external: Boolean = false, startPositionMs: Long? = null) {
        val opening = TorrentState(
            title = title,
            video = TorrentLinks.indexOf(source),
            opening = true,
            external = external,
            startPositionMs = startPositionMs
        )
        start(context, opening, source)
    }

    fun watch(context: Context, uri: String?) {
        val known = current.value
        if (known.opening) return
        if (uri == null || !TorrentLinks.isTorrent(uri)) {
            close()
            return
        }
        val source = Uri.parse(uri)
        val index = TorrentLinks.indexOf(source)
        if (known.hash != TorrentLinks.hashOf(source)) {
            start(context, TorrentState(video = index), source)
        } else if (known.video != index) {
            pick(index)
        }
    }

    private fun start(context: Context, initial: TorrentState, source: Uri) {
        app = context.applicationContext
        work?.cancel()
        network = null
        durationMs = 0L
        aloneSince = 0L
        current.value = initial
        work = scope.launch {
            val opened = withContext(engine) {
                travel(null, emptyList())
                if (TorrentStorage.prepare(app)) load(source) else TorrentOpening("", null, TorrentFailure.BROKEN)
            }
            if (opened.failure != null) {
                update { copy(failure = opened.failure) }
                return@launch
            }
            update { copy(hash = opened.hash, title = title ?: opened.name) }
            launch {
                watchTorrentNetwork(app).collect {
                    network = it
                    settle()
                }
            }
            launch(engine) { TorrentStorage.trim(keep = opened.hash) }
            while (isActive) {
                awake.first { it }
                refresh()
                delay(POLL_MS)
            }
        }
    }

    private fun load(source: Uri): TorrentOpening {
        val hash = TorrentLinks.hashOf(source)
        if (hash != null) return parseOpening(LuckyEngine.openMagnet(TorrentLinks.magnetFor(hash)))
        val link = TorrentLinks.findMagnet(source.toString())
        if (link != null) return parseOpening(LuckyEngine.openMagnet(link))
        val content = runCatching { app.contentResolver.openInputStream(source)?.use { it.readAtMost(MAX_TORRENT_BYTES) } }.getOrNull()
        return if (content == null) TorrentOpening("", null, TorrentFailure.UNREADABLE) else parseOpening(LuckyEngine.openTorrentFile(content))
    }

    private suspend fun refresh() {
        val hash = current.value.hash ?: return
        if (current.value.details == null) {
            val details = withContext(engine) { parseDetails(LuckyEngine.torrentDetails()) }
            if (current.value.hash != hash) return
            if (details != null && details.hash == hash) learn(details)
        }
        val index = current.value.video ?: NO_VIDEO
        val polled = withContext(engine) { readStatus(hash, index) }
        val recovered = polled?.failure == TorrentFailure.STORAGE_FULL && withContext(engine) { makeRoom(hash) }
        if (current.value.hash != hash || index != (current.value.video ?: NO_VIDEO)) return
        val status = if (recovered) polled?.copy(failure = null) else polled
        update { copy(status = status, failure = failure ?: status?.failure) }
        settle()
    }

    private fun readStatus(hash: String, index: Int): TorrentStatus? {
        val status = parseStatus(LuckyEngine.torrentStatus(index))
        if (status?.hash == hash) return status
        LuckyEngine.openMagnet(TorrentLinks.magnetFor(hash))
        return parseStatus(LuckyEngine.torrentStatus(index))
    }

    private fun makeRoom(hash: String): Boolean {
        travel(null, emptyList())
        return TorrentStorage.makeRoom(hash)
    }

    private fun learn(details: TorrentDetails) {
        val videos = TorrentVideos.of(details)
        update {
            copy(
                title = title ?: details.name,
                details = details,
                videos = videos,
                video = (videos.firstOrNull { it.index == video } ?: videos.singleOrNull())?.index,
                failure = failure ?: TorrentFailure.NO_VIDEO.takeIf { videos.isEmpty() }
            )
        }
    }

    private fun settle() {
        val reach = network ?: return
        val hash = current.value.hash ?: return
        if (current.value.status == null || !awake.value) return
        if (reach.online && !reach.metered) allowedOnMobile.clear()
        val vpnOnly = LuckyPrefs.torrentVpnOnly(app)
        val barrier = when {
            !LuckyPrefs.torrentNoticeSeen(app) -> TorrentGate.NOTICE
            vpnOnly && reach.vpn == null -> TorrentGate.VPN
            !reach.online -> TorrentGate.OFFLINE
            reach.metered && hash !in allowedOnMobile && !LuckyPrefs.torrentMobileData(app) -> TorrentGate.MOBILE_DATA
            else -> null
        }
        update {
            val gate = barrier.takeIf { it == TorrentGate.NOTICE || needsNetwork }
            copy(gate = gate, declined = declined && gate == TorrentGate.MOBILE_DATA)
        }
        watchForPeople()
        launchWhenReady(hash)
        travelTo(if (barrier == null && current.value.failure == null) Route(reach.vpn.takeIf { vpnOnly }) else null)
        chooseFiles(reach.metered)
    }

    private fun watchForPeople() {
        val now = SystemClock.elapsedRealtime()
        val alone = current.value.isAlone
        if (!alone || aloneSince == 0L) aloneSince = now
        update { copy(quiet = alone && now - aloneSince >= QUIET_MS) }
    }

    private fun launchWhenReady(hash: String) {
        val ready = current.value
        val held = ready.gate == TorrentGate.NOTICE || ready.gate == TorrentGate.MOBILE_DATA || ready.failure != null
        if (!ready.opening || ready.launch != null || held) return
        val video = ready.videos.firstOrNull { it.index == ready.video } ?: return
        PlayQueue.set(TorrentVideos.queue(hash, ready.videos))
        update { copy(launch = TorrentLaunch(TorrentLinks.videoUri(hash, video.index), video.title, external, startPositionMs)) }
    }

    private fun travelTo(target: Route?) {
        val trackers = if (current.value.details?.isPrivate == true) emptyList() else TorrentTrackers.defaults
        scope.launch(engine) { travel(target, trackers) }
    }

    private fun travel(target: Route?, trackers: List<String>) {
        val active = route
        if (active != null && (target == null || active.vpn != target.vpn)) leave(active)
        if (target == null) return
        if (route == null) {
            if (target.vpn != null && !connectivity().bindProcessToNetwork(target.vpn)) return
            route = target
            relay = TorrentTrackerRelay.start(target.vpn)
        }
        LuckyEngine.connectTorrent(trackers.joinToString("\n"), relay?.prefix)
    }

    private fun leave(active: Route) {
        LuckyEngine.disconnectTorrent()
        relay?.close()
        relay = null
        if (active.vpn != null) {
            val deadline = SystemClock.elapsedRealtime() + RELEASE_WAIT_MS
            while (!LuckyEngine.isTorrentIdle() && SystemClock.elapsedRealtime() < deadline) Thread.sleep(RELEASE_POLL_MS)
            connectivity().bindProcessToNetwork(null)
        }
        route = null
    }

    private fun connectivity(): ConnectivityManager = app.getSystemService(ConnectivityManager::class.java)

    private fun chooseFiles(metered: Boolean) {
        val known = current.value
        val position = known.videos.indexOfFirst { it.index == known.video }
        if (position < 0) return
        val video = known.videos[position]
        val files = when {
            metered -> emptyList()
            known.status?.isComplete(video.index) == true -> listOfNotNull(video, known.videos.getOrNull(position + 1))
            else -> listOf(video)
        }
        val planned = if (durationMs > 0L) video.length * AHEAD_MS / durationMs else 0L
        val ahead = if (metered) maxOf(planned, MIN_AHEAD_BYTES) else WHOLE_FILE
        scope.launch(engine) { LuckyEngine.chooseTorrentFiles(files.map { it.index }.toIntArray(), ahead) }
    }

    fun pick(index: Int?) {
        durationMs = 0L
        update { copy(video = index, status = null) }
        scope.launch { refresh() }
    }

    fun launched() = update { copy(opening = false, launch = null) }

    fun cancel(context: Context, playing: String?) {
        if (!current.value.opening) return
        update { copy(opening = false) }
        watch(context, playing)
    }

    fun acceptNotice(vpnOnly: Boolean) {
        LuckyPrefs.get(app).edit {
            putBoolean(LuckyPrefs.TORRENT_NOTICE_SEEN, true)
            putBoolean(LuckyPrefs.TORRENT_VPN_ONLY, vpnOnly)
        }
        settle()
    }

    fun allowMobileData(always: Boolean) {
        current.value.hash?.let(allowedOnMobile::add)
        if (always) LuckyPrefs.get(app).edit { putBoolean(LuckyPrefs.TORRENT_MOBILE_DATA, true) }
        settle()
    }

    fun declineMobileData() = update { copy(declined = true) }

    fun keepWaiting() {
        aloneSince = 0L
        update { copy(quiet = false) }
    }

    fun retry() {
        aloneSince = 0L
        update { copy(failure = null) }
        settle()
    }

    fun setVisible(value: Boolean) {
        visible = value
        updateRest()
    }

    fun setPlayback(value: Boolean, stalled: Boolean, duration: Long?) {
        playing = value
        if (duration != null) durationMs = duration
        if (stalled) update { copy(declined = false) }
        updateRest()
    }

    private fun updateRest() {
        restTimer?.cancel()
        if (visible || playing) {
            awake.value = true
            return
        }
        if (work == null) return
        restTimer = scope.launch {
            delay(REST_MS)
            awake.value = false
            travelTo(null)
        }
    }

    fun close() {
        if (work == null) return
        work?.cancel()
        work = null
        restTimer?.cancel()
        network = null
        allowedOnMobile.clear()
        current.value = TorrentState()
        scope.launch(engine) {
            travel(null, emptyList())
            LuckyEngine.closeTorrent()
            TorrentStorage.trim()
        }
    }
}
