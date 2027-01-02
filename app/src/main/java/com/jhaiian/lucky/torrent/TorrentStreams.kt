package com.jhaiian.lucky.torrent

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.SystemClock
import androidx.core.content.edit
import com.jhaiian.lucky.data.LuckyPrefs
import com.jhaiian.lucky.data.NetworkStream
import com.jhaiian.lucky.data.NetworkStreams
import com.jhaiian.lucky.data.PlayQueue
import com.jhaiian.lucky.engine.LuckyEngine
import com.jhaiian.lucky.util.LocaleHelper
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

enum class TorrentGate { NOTICE, VPN, OFFLINE, MOBILE_DATA, STORAGE }

data class TorrentLaunch(val uri: String, val title: String, val external: Boolean, val startPositionMs: Long?, val fromMoment: Boolean)

data class TorrentState(
    val hash: String? = null,
    val title: String? = null,
    val details: TorrentDetails? = null,
    val videos: List<TorrentFile> = emptyList(),
    val video: Int? = null,
    val status: TorrentStatus? = null,
    val room: Long? = null,
    val roomAccepted: Boolean = false,
    val opening: Boolean = false,
    val external: Boolean = false,
    val startPositionMs: Long? = null,
    val fromMoment: Boolean = false,
    val gate: TorrentGate? = null,
    val declined: Boolean = false,
    val quiet: Boolean = false,
    val failure: TorrentFailure? = null,
    val launch: TorrentLaunch? = null
) {
    val needsNetwork: Boolean
        get() = details == null || video != null && status?.isComplete(video) != true

    val lacksRoom: Boolean
        get() {
            val wanted = videos.firstOrNull { it.index == video } ?: return false
            val missing = wanted.length - (status?.have(wanted.index) ?: 0L)
            return opening && !roomAccepted && room != null && missing > room
        }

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
    private val watched = mutableSetOf<Int>()
    private val subtitleFiles = mutableMapOf<Int, List<TorrentFile>>()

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

    fun open(
        context: Context,
        source: Uri,
        title: String? = null,
        external: Boolean = false,
        startPositionMs: Long? = null,
        fromMoment: Boolean = false
    ) {
        val opening = TorrentState(
            title = title,
            video = TorrentLinks.indexOf(source),
            opening = true,
            external = external,
            startPositionMs = startPositionMs,
            fromMoment = fromMoment
        )
        start(context, opening, source)
    }

    fun watch(context: Context, uri: String?) {
        val known = current.value
        if (known.opening) return
        if (uri == null || !TorrentLinks.isTorrent(uri)) {
            if (work == null) scope.launch(engine) { TorrentStorage.clearLeftovers(context.applicationContext) } else close()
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
        val previous = current.value
        if (previous.hash == null || previous.hash != TorrentLinks.hashOf(source)) watched.clear() else previous.video?.let(watched::add)
        subtitleFiles.clear()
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
            if (!initial.opening) launch(engine) { tidy(keep = opened.hash) }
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
        val (polled, room) = withContext(engine) { readStatus(hash, index) to TorrentStorage.room(app, hash) }
        val recovered = polled?.failure == TorrentFailure.STORAGE_FULL && dropWatched(hash)
        if (current.value.hash != hash || index != (current.value.video ?: NO_VIDEO)) return
        val status = if (recovered) polled.copy(failure = null) else polled
        update { copy(status = status, room = room, failure = failure ?: status?.failure) }
        settle()
        val reach = network
        if (status?.isComplete(index) == true && reach != null && reach.online && !reach.metered) dropWatched(hash)
    }

    private fun readStatus(hash: String, index: Int): TorrentStatus? {
        val status = parseStatus(LuckyEngine.torrentStatus(index))
        if (status?.hash == hash) return status
        LuckyEngine.openMagnet(TorrentLinks.magnetFor(hash))
        return parseStatus(LuckyEngine.torrentStatus(index))
    }

    private suspend fun dropWatched(hash: String): Boolean {
        val known = current.value
        val next = known.videos.getOrNull(known.videos.indexOfFirst { it.index == known.video } + 1)?.index
        val finished = watched.filter { it != known.video && it != next }
        if (finished.isEmpty()) return false
        watched -= finished.toSet()
        return withContext(engine) {
            travel(null, emptyList())
            LuckyEngine.forgetTorrentFiles(hash, finished.toIntArray())
        }
    }

    private fun tidy(keep: String?) {
        LuckyEngine.clearTorrents(keep)
        TorrentStorage.dropUnlistedDetails(app, keep)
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
            current.value.lacksRoom -> TorrentGate.STORAGE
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
        val asking = ready.gate == TorrentGate.NOTICE || ready.gate == TorrentGate.MOBILE_DATA || ready.gate == TorrentGate.STORAGE
        if (!ready.opening || ready.launch != null || asking || ready.failure != null) return
        val video = ready.videos.firstOrNull { it.index == ready.video } ?: return
        PlayQueue.set(TorrentVideos.queue(hash, ready.videos))
        if (LuckyPrefs.watchHistoryEnabled(app)) {
            val name = ready.details?.name?.ifBlank { null } ?: ready.title
            NetworkStreams.remember(app, NetworkStream(TorrentLinks.torrentUri(hash), name))
        }
        update { copy(launch = TorrentLaunch(TorrentLinks.videoUri(hash, video.index), video.title, external, startPositionMs, fromMoment)) }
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
        val next = known.videos.getOrNull(position + 1)?.takeIf { !metered && canPrefetch(it) }
        val wanted = listOfNotNull(video, next)
        val files = if (metered) emptyList() else wanted
        val subtitles = wanted.flatMap(::subtitlesOf)
        val planned = if (durationMs > 0L) video.length * AHEAD_MS / durationMs else 0L
        val ahead = if (metered) maxOf(planned, MIN_AHEAD_BYTES) else WHOLE_FILE
        scope.launch(engine) { LuckyEngine.chooseTorrentFiles(indicesOf(files), indicesOf(subtitles), ahead) }
    }

    private fun canPrefetch(next: TorrentFile): Boolean {
        val known = current.value
        val status = known.status ?: return false
        val video = known.video ?: return false
        return status.isComplete(video) && next.length - status.have(next.index) < (known.room ?: 0L)
    }

    private fun indicesOf(files: List<TorrentFile>): IntArray = files.map { it.index }.toIntArray()

    private fun subtitlesOf(video: TorrentFile): List<TorrentFile> {
        val known = current.value
        val details = known.details ?: return emptyList()
        return subtitleFiles.getOrPut(video.index) {
            TorrentSubtitles.of(details, known.videos, video, LocaleHelper.resolveEffectiveLocale(app))
        }
    }

    internal suspend fun subtitles(uri: Uri): List<TorrentFile> {
        val hash = TorrentLinks.hashOf(uri)
        val index = TorrentLinks.indexOf(uri)
        val ready = current.first { it.hash == hash && it.details != null }
        return ready.videos.firstOrNull { it.index == index }?.let(::subtitlesOf).orEmpty()
    }

    internal suspend fun fetched(uri: Uri, file: TorrentFile): Uri {
        val hash = TorrentLinks.hashOf(uri)
        val ready = current.first { it.hash == hash && it.status?.isComplete(file.index) == true }
        return Uri.fromFile(TorrentStorage.file(app, ready.hash.orEmpty(), file.path))
    }

    fun pick(index: Int?) {
        durationMs = 0L
        current.value.video?.takeIf { it != index }?.let(watched::add)
        update { copy(video = index, status = null) }
        scope.launch { refresh() }
    }

    fun launched() {
        update { copy(opening = false, launch = null) }
        val hash = current.value.hash
        scope.launch(engine) { tidy(keep = hash) }
    }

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

    fun acceptRoom() {
        update { copy(roomAccepted = true) }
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
        watched.clear()
        current.value = TorrentState()
        scope.launch(engine) {
            travel(null, emptyList())
            LuckyEngine.closeTorrent()
            tidy(keep = null)
        }
    }
}
