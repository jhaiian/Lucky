package com.jhaiian.lucky.engine

import android.os.ParcelFileDescriptor
import android.view.Surface
import org.json.JSONObject

object LuckyEngine {

    private val loadFailure: Throwable? = try {
        System.loadLibrary("lucky")
        null
    } catch (error: Throwable) {
        error
    }

    val isAvailable: Boolean
        get() = loadFailure == null

    fun engineInfo(): EngineInfo? {
        if (!isAvailable) return null
        return runCatching { EngineInfo.fromJson(JSONObject(nativeEngineInfo())) }.getOrNull()
    }

    fun probe(detachedFd: Int): ProbeResult {
        if (!isAvailable) {
            ParcelFileDescriptor.adoptFd(detachedFd).close()
            return ProbeResult.Failure(null)
        }
        return runCatching {
            val json = JSONObject(nativeProbe(detachedFd))
            val media = json.optJSONObject("media")
            if (media != null) {
                ProbeResult.Success(MediaInfo.fromJson(media))
            } else {
                ProbeResult.Failure(json.stringOrNull("error"))
            }
        }.getOrElse { ProbeResult.Failure(it.message) }
    }

    internal fun createPlayer(detachedFd: Int, sink: AudioSink?, preferHardware: Boolean, renderer: Int, autoplay: Boolean, preload: Boolean): Long {
        if (!isAvailable) {
            ParcelFileDescriptor.adoptFd(detachedFd).close()
            return 0L
        }
        return nativePlayerCreate(detachedFd, sink, preferHardware, renderer, autoplay, preload)
    }

    internal fun createStreamPlayer(
        url: String,
        userAgent: String?,
        referer: String?,
        headers: String?,
        caFile: String?,
        sink: AudioSink?,
        preferHardware: Boolean,
        renderer: Int,
        autoplay: Boolean,
        preload: Boolean
    ): Long {
        if (!isAvailable) return 0L
        return nativePlayerCreateStream(url, userAgent, referer, headers, caFile, sink, preferHardware, renderer, autoplay, preload)
    }

    internal fun createTorrentPlayer(
        hash: String,
        file: Int,
        sink: AudioSink?,
        preferHardware: Boolean,
        renderer: Int,
        autoplay: Boolean,
        preload: Boolean
    ): Long = nativePlayerCreateTorrent(hash, file, sink, preferHardware, renderer, autoplay, preload)

    internal fun prepareTorrents(root: String): Boolean = isAvailable && nativeTorrentPrepare(root)

    internal fun openMagnet(link: String): String = nativeTorrentOpenMagnet(link)

    internal fun openTorrentFile(content: ByteArray): String = nativeTorrentOpenFile(content)

    internal fun torrentDetails(): String = nativeTorrentDetails()

    internal fun torrentStatus(file: Int): String = nativeTorrentStatus(file)

    internal fun connectTorrent(trackers: String, relay: String?) = nativeTorrentConnect(trackers, relay)

    internal fun chooseTorrentFiles(files: IntArray, subtitles: IntArray, ahead: Long) = nativeTorrentChoose(files, subtitles, ahead)

    internal fun disconnectTorrent() = nativeTorrentDisconnect()

    internal fun closeTorrent() {
        if (isAvailable) nativeTorrentClose()
    }

    internal fun isTorrentIdle(): Boolean = nativeTorrentIdle()

    internal fun forgetTorrentFiles(hash: String, files: IntArray): Boolean = nativeTorrentForget(hash, files)

    internal fun clearTorrents(keep: String?) {
        if (isAvailable) nativeTorrentClear(keep)
    }

    internal fun createThumbnailer(detachedFd: Int): Long {
        if (!isAvailable) {
            ParcelFileDescriptor.adoptFd(detachedFd).close()
            return 0L
        }
        return nativeThumbnailerCreate(detachedFd)
    }

    internal fun thumbnailerFrame(handle: Long, positionMs: Long, maxWidth: Int, maxHeight: Int): IntArray? =
        nativeThumbnailerFrame(handle, positionMs, maxWidth, maxHeight)

    internal fun releaseThumbnailer(handle: Long) = nativeThumbnailerRelease(handle)

    internal fun createFingerprinter(detachedFd: Int): Long {
        if (!isAvailable) {
            ParcelFileDescriptor.adoptFd(detachedFd).close()
            return 0L
        }
        return nativeFingerprinterCreate(detachedFd)
    }

    internal fun fingerprinterSeek(handle: Long, positionMs: Long): Long = nativeFingerprinterSeek(handle, positionMs)

    internal fun fingerprinterRead(handle: Long, durationMs: Long): IntArray? = nativeFingerprinterRead(handle, durationMs)

    internal fun releaseFingerprinter(handle: Long) = nativeFingerprinterRelease(handle)

    internal fun sharedRun(first: IntArray, second: IntArray): IntArray? = if (isAvailable) nativeSharedRun(first, second) else null

    internal fun createSpeechListener(detachedFd: Int, audioTrack: Int): Long {
        if (!isAvailable) {
            ParcelFileDescriptor.adoptFd(detachedFd).close()
            return 0L
        }
        return nativeSpeechListenerCreate(detachedFd, audioTrack)
    }

    internal fun speechListenerListen(handle: Long, positionMs: Long) = nativeSpeechListenerListen(handle, positionMs)

    internal fun speechListenerAlign(handle: Long, lines: IntArray): IntArray? = nativeSpeechListenerAlign(handle, lines)

    internal fun releaseSpeechListener(handle: Long) = nativeSpeechListenerRelease(handle)

    internal fun createScriptReader(detachedFd: Int, track: Int, positionMs: Long): Long {
        if (!isAvailable) {
            ParcelFileDescriptor.adoptFd(detachedFd).close()
            return 0L
        }
        return nativeScriptReaderCreate(detachedFd, track, positionMs)
    }

    internal fun scriptReaderRead(handle: Long): String? = nativeScriptReaderRead(handle)

    internal fun stopScriptReader(handle: Long) = nativeScriptReaderStop(handle)

    internal fun releaseScriptReader(handle: Long) = nativeScriptReaderRelease(handle)

    internal fun play(handle: Long) = nativePlayerPlay(handle)

    internal fun activate(handle: Long) = nativePlayerActivate(handle)

    internal fun pause(handle: Long) = nativePlayerPause(handle)

    internal fun seek(handle: Long, positionMs: Long, exact: Boolean) = nativePlayerSeek(handle, positionMs, exact)

    internal fun stepFrame(handle: Long, forward: Boolean) = nativePlayerStepFrame(handle, forward)

    internal fun requestScreenshot(handle: Long): Long = nativePlayerRequestScreenshot(handle)

    internal fun pollScreenshot(handle: Long, ticket: Long): IntArray? = nativePlayerPollScreenshot(handle, ticket)

    internal fun setLoopRange(handle: Long, startMs: Long, endMs: Long) = nativePlayerSetLoopRange(handle, startMs, endMs)

    internal fun clearLoopRange(handle: Long) = nativePlayerClearLoopRange(handle)

    internal fun setSurface(handle: Long, surface: Surface?) = nativePlayerSetSurface(handle, surface)

    internal fun redraw(handle: Long) = nativePlayerRedraw(handle)

    internal fun status(handle: Long): String = nativePlayerStatus(handle)

    internal fun media(handle: Long): String = nativePlayerMedia(handle)

    internal fun release(handle: Long) = nativePlayerRelease(handle)

    internal fun selectAudio(handle: Long, index: Int) = nativePlayerSelectAudio(handle, index)

    internal fun selectSubtitle(handle: Long, index: Int) = nativePlayerSelectSubtitle(handle, index)

    internal fun subtitles(handle: Long, afterId: Long): String = nativePlayerSubtitles(handle, afterId)

    internal fun subtitleBitmap(handle: Long, id: Long, rect: Int): IntArray? = nativePlayerSubtitleBitmap(handle, id, rect)

    internal fun setViewTransform(handle: Long, fit: Int, aspect: Float, zoom: Float, zoomX: Float, zoomY: Float, panX: Float, panY: Float, turns: Int, mirror: Boolean) =
        nativePlayerSetViewTransform(handle, fit, aspect, zoom, zoomX, zoomY, panX, panY, turns, mirror)

    internal fun setSpeed(handle: Long, speed: Float) = nativePlayerSetSpeed(handle, speed)

    internal fun setScaler(handle: Long, mode: Int) = nativePlayerSetScaler(handle, mode)

    internal fun setDownscaler(handle: Long, mode: Int) = nativePlayerSetDownscaler(handle, mode)

    internal fun setAntiring(handle: Long, strength: Float) = nativePlayerSetAntiring(handle, strength)

    internal fun setSmoothMotion(handle: Long, mode: Int) = nativePlayerSetSmoothMotion(handle, mode)

    internal fun setAudioEffects(
        handle: Long,
        delayMs: Int,
        gain: Float,
        night: Boolean,
        dialogue: Boolean,
        channels: Int,
        balance: Float,
        normalize: Boolean,
        bands: FloatArray
    ) = nativePlayerSetAudioEffects(handle, delayMs, gain, night, dialogue, channels, balance, normalize, bands)

    internal fun setAudioOutput(handle: Long, mode: Int, passthrough: Int) = nativePlayerSetAudioOutput(handle, mode, passthrough)

    internal fun beginAudio(handle: Long) = nativePlayerBeginAudio(handle)

    internal fun audioRouteChanged(handle: Long) = nativePlayerAudioRouteChanged(handle)

    internal fun setMotion(
        handle: Long,
        level: Int,
        target: Int,
        fps: Int,
        anime: Boolean,
        lowFpsOnly: Boolean,
        learned: Int
    ) = nativePlayerSetMotion(handle, level, target, fps, anime, lowFpsOnly, learned)

    internal fun setPerformance(handle: Long, autoQuality: Boolean, fastDecode: Boolean, softwareFallback: Boolean, learnedCost: Float) =
        nativePlayerSetPerformance(handle, autoQuality, fastDecode, softwareFallback, learnedCost)

    internal fun setDeinterlace(handle: Long, mode: Int) = nativePlayerSetDeinterlace(handle, mode)

    internal fun setDisplay(
        handle: Long,
        hdr: Boolean,
        wideColor: Boolean,
        adaptive: Boolean,
        sdrBoost: Int,
        hdrLift: Int,
        sdrLift: Int,
        toneStyle: Int,
        maxNits: Float,
        averageNits: Float,
        minNits: Float,
        headroom: Float,
        calibrationBlack: Float,
        calibrationWhite: Float,
        calibrationGamma: Float
    ) = nativePlayerSetDisplay(
        handle, hdr, wideColor, adaptive, sdrBoost, hdrLift, sdrLift, toneStyle, maxNits, averageNits, minNits, headroom,
        calibrationBlack, calibrationWhite, calibrationGamma
    )

    internal fun addSubtitle(handle: Long, fd: Int, name: String): Int = nativePlayerAddSubtitle(handle, fd, name)

    internal fun subtitleLines(handle: Long, id: Int): IntArray? = nativePlayerSubtitleLines(handle, id)

    internal fun subtitleScript(handle: Long, id: Int): String? = nativePlayerSubtitleScript(handle, id)

    internal fun renderSubtitles(handle: Long, timeMs: Long, width: Int, height: Int, scale: Float, lift: Float, force: Boolean): IntArray? =
        nativePlayerRenderSubtitles(handle, timeMs, width, height, scale, lift, force)

    internal fun setSubtitleStyle(
        handle: Long,
        font: String,
        size: Float,
        primary: Int,
        outline: Int,
        back: Int,
        bold: Boolean,
        outlineWidth: Float,
        shadow: Float,
        margin: Float,
        boxed: Boolean,
        lineSpacing: Float
    ) = nativePlayerSetSubtitleStyle(handle, font, size, primary, outline, back, bold, outlineWidth, shadow, margin, boxed, lineSpacing)

    internal fun addSubtitleFont(handle: Long, name: String, path: String): Boolean = nativePlayerAddSubtitleFont(handle, name, path)

    internal fun setTextSubtitles(handle: Long, libass: Boolean) = nativePlayerSetTextSubtitles(handle, libass)

    @JvmStatic
    private external fun nativeEngineInfo(): String

    @JvmStatic
    private external fun nativeProbe(fd: Int): String

    @JvmStatic
    private external fun nativePlayerCreate(fd: Int, sink: AudioSink?, preferHardware: Boolean, renderer: Int, autoplay: Boolean, preload: Boolean): Long

    @JvmStatic
    private external fun nativePlayerCreateStream(
        url: String,
        userAgent: String?,
        referer: String?,
        headers: String?,
        caFile: String?,
        sink: AudioSink?,
        preferHardware: Boolean,
        renderer: Int,
        autoplay: Boolean,
        preload: Boolean
    ): Long

    @JvmStatic
    private external fun nativePlayerCreateTorrent(
        hash: String,
        file: Int,
        sink: AudioSink?,
        preferHardware: Boolean,
        renderer: Int,
        autoplay: Boolean,
        preload: Boolean
    ): Long

    @JvmStatic
    private external fun nativeTorrentPrepare(root: String): Boolean

    @JvmStatic
    private external fun nativeTorrentOpenMagnet(link: String): String

    @JvmStatic
    private external fun nativeTorrentOpenFile(content: ByteArray): String

    @JvmStatic
    private external fun nativeTorrentDetails(): String

    @JvmStatic
    private external fun nativeTorrentStatus(file: Int): String

    @JvmStatic
    private external fun nativeTorrentConnect(trackers: String, relay: String?)

    @JvmStatic
    private external fun nativeTorrentChoose(files: IntArray, subtitles: IntArray, ahead: Long)

    @JvmStatic
    private external fun nativeTorrentDisconnect()

    @JvmStatic
    private external fun nativeTorrentClose()

    @JvmStatic
    private external fun nativeTorrentIdle(): Boolean

    @JvmStatic
    private external fun nativeTorrentForget(hash: String, files: IntArray): Boolean

    @JvmStatic
    private external fun nativeTorrentClear(keep: String?)

    @JvmStatic
    private external fun nativePlayerPlay(handle: Long)

    @JvmStatic
    private external fun nativePlayerActivate(handle: Long)

    @JvmStatic
    private external fun nativePlayerPause(handle: Long)

    @JvmStatic
    private external fun nativePlayerSeek(handle: Long, positionMs: Long, exact: Boolean)

    @JvmStatic
    private external fun nativePlayerStepFrame(handle: Long, forward: Boolean)

    @JvmStatic
    private external fun nativePlayerRequestScreenshot(handle: Long): Long

    @JvmStatic
    private external fun nativePlayerPollScreenshot(handle: Long, ticket: Long): IntArray?

    @JvmStatic
    private external fun nativePlayerSetLoopRange(handle: Long, startMs: Long, endMs: Long)

    @JvmStatic
    private external fun nativePlayerClearLoopRange(handle: Long)

    @JvmStatic
    private external fun nativePlayerSetSurface(handle: Long, surface: Surface?)

    @JvmStatic
    private external fun nativePlayerRedraw(handle: Long)

    @JvmStatic
    private external fun nativePlayerStatus(handle: Long): String

    @JvmStatic
    private external fun nativePlayerMedia(handle: Long): String

    @JvmStatic
    private external fun nativePlayerRelease(handle: Long)

    @JvmStatic
    private external fun nativePlayerSelectAudio(handle: Long, index: Int)

    @JvmStatic
    private external fun nativePlayerSelectSubtitle(handle: Long, index: Int)

    @JvmStatic
    private external fun nativePlayerSubtitles(handle: Long, afterId: Long): String

    @JvmStatic
    private external fun nativePlayerSubtitleBitmap(handle: Long, id: Long, rect: Int): IntArray?

    @JvmStatic
    private external fun nativePlayerSetViewTransform(handle: Long, fit: Int, aspect: Float, zoom: Float, zoomX: Float, zoomY: Float, panX: Float, panY: Float, turns: Int, mirror: Boolean)

    @JvmStatic
    private external fun nativePlayerSetSpeed(handle: Long, speed: Float)

    @JvmStatic
    private external fun nativePlayerSetScaler(handle: Long, mode: Int)

    @JvmStatic
    private external fun nativePlayerSetDownscaler(handle: Long, mode: Int)

    @JvmStatic
    private external fun nativePlayerSetPerformance(handle: Long, autoQuality: Boolean, fastDecode: Boolean, softwareFallback: Boolean, learnedCost: Float)

    @JvmStatic
    private external fun nativePlayerSetSmoothMotion(handle: Long, mode: Int)

    @JvmStatic
    private external fun nativePlayerSetAudioEffects(
        handle: Long,
        delayMs: Int,
        gain: Float,
        night: Boolean,
        dialogue: Boolean,
        channels: Int,
        balance: Float,
        normalize: Boolean,
        bands: FloatArray
    )

    @JvmStatic
    private external fun nativePlayerSetAudioOutput(handle: Long, mode: Int, passthrough: Int)

    @JvmStatic
    private external fun nativePlayerBeginAudio(handle: Long)

    @JvmStatic
    private external fun nativePlayerAudioRouteChanged(handle: Long)

    @JvmStatic
    private external fun nativePlayerSetMotion(
        handle: Long,
        level: Int,
        target: Int,
        fps: Int,
        anime: Boolean,
        lowFpsOnly: Boolean,
        learned: Int
    )

    @JvmStatic
    private external fun nativePlayerSetAntiring(handle: Long, strength: Float)

    @JvmStatic
    private external fun nativePlayerSetDeinterlace(handle: Long, mode: Int)

    @JvmStatic
    private external fun nativePlayerSetDisplay(
        handle: Long,
        hdr: Boolean,
        wideColor: Boolean,
        adaptive: Boolean,
        sdrBoost: Int,
        hdrLift: Int,
        sdrLift: Int,
        toneStyle: Int,
        maxNits: Float,
        averageNits: Float,
        minNits: Float,
        headroom: Float,
        calibrationBlack: Float,
        calibrationWhite: Float,
        calibrationGamma: Float
    )

    @JvmStatic
    private external fun nativePlayerAddSubtitle(handle: Long, fd: Int, name: String): Int

    @JvmStatic
    private external fun nativePlayerSubtitleLines(handle: Long, id: Int): IntArray?

    @JvmStatic
    private external fun nativePlayerSubtitleScript(handle: Long, id: Int): String?

    @JvmStatic
    private external fun nativePlayerRenderSubtitles(
        handle: Long,
        timeMs: Long,
        width: Int,
        height: Int,
        scale: Float,
        lift: Float,
        force: Boolean
    ): IntArray?

    @JvmStatic
    private external fun nativePlayerSetSubtitleStyle(
        handle: Long,
        font: String,
        size: Float,
        primary: Int,
        outline: Int,
        back: Int,
        bold: Boolean,
        outlineWidth: Float,
        shadow: Float,
        margin: Float,
        boxed: Boolean,
        lineSpacing: Float
    )

    @JvmStatic
    private external fun nativePlayerAddSubtitleFont(handle: Long, name: String, path: String): Boolean

    @JvmStatic
    private external fun nativePlayerSetTextSubtitles(handle: Long, libass: Boolean)

    @JvmStatic
    private external fun nativeThumbnailerCreate(fd: Int): Long

    @JvmStatic
    private external fun nativeThumbnailerFrame(handle: Long, positionMs: Long, maxWidth: Int, maxHeight: Int): IntArray?

    @JvmStatic
    private external fun nativeThumbnailerRelease(handle: Long)

    @JvmStatic
    private external fun nativeFingerprinterCreate(fd: Int): Long

    @JvmStatic
    private external fun nativeFingerprinterSeek(handle: Long, positionMs: Long): Long

    @JvmStatic
    private external fun nativeFingerprinterRead(handle: Long, durationMs: Long): IntArray?

    @JvmStatic
    private external fun nativeFingerprinterRelease(handle: Long)

    @JvmStatic
    private external fun nativeSharedRun(first: IntArray, second: IntArray): IntArray?

    @JvmStatic
    private external fun nativeSpeechListenerCreate(fd: Int, audioTrack: Int): Long

    @JvmStatic
    private external fun nativeSpeechListenerListen(handle: Long, positionMs: Long)

    @JvmStatic
    private external fun nativeSpeechListenerAlign(handle: Long, lines: IntArray): IntArray?

    @JvmStatic
    private external fun nativeSpeechListenerRelease(handle: Long)

    @JvmStatic
    private external fun nativeScriptReaderCreate(fd: Int, track: Int, positionMs: Long): Long

    @JvmStatic
    private external fun nativeScriptReaderRead(handle: Long): String?

    @JvmStatic
    private external fun nativeScriptReaderStop(handle: Long)

    @JvmStatic
    private external fun nativeScriptReaderRelease(handle: Long)
}
