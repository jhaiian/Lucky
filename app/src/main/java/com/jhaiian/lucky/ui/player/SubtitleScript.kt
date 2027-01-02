package com.jhaiian.lucky.ui.player

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jhaiian.lucky.R
import com.jhaiian.lucky.engine.LuckyPlayer
import com.jhaiian.lucky.engine.ScriptLine
import com.jhaiian.lucky.engine.ScriptReader
import com.jhaiian.lucky.engine.TrackInfo
import com.jhaiian.lucky.ui.settings.SearchFolded
import com.jhaiian.lucky.ui.settings.fold
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val LONGEST_LINE_MS = 10_000L
private const val TOUCHING_MS = 100L
private val PictureCodecs = setOf("hdmv_pgs_subtitle", "dvd_subtitle", "dvb_subtitle", "xsub")

internal enum class ScriptProblem(@StringRes val messageRes: Int) {
    NO_TRACK(R.string.player_script_none),
    PICTURES(R.string.player_script_pictures),
    ONLINE(R.string.player_script_online),
    UNREADABLE(R.string.player_script_unreadable)
}

@Immutable
internal data class ScriptRow(val startMs: Long, val endMs: Long, val text: String) {
    val key = "$startMs $text"
    val folded: SearchFolded by lazy(LazyThreadSafetyMode.NONE) { fold(text) }
}

internal class LineLoop(val row: ScriptRow, val startMs: Long, val endMs: Long)

private fun arrange(lines: List<ScriptLine>): List<ScriptRow> {
    val sorted = lines
        .filterNot { it.placed }
        .ifEmpty { lines }
        .sortedBy { it.startMs }
        .distinctBy { it.startMs to it.text }
    val rows = ArrayList<ScriptRow>(sorted.size)
    sorted.forEachIndexed { index, line ->
        val endMs = line.endMs ?: run {
            val longest = line.startMs + LONGEST_LINE_MS
            val next = (index + 1 until sorted.size).firstOrNull { sorted[it].startMs > line.startMs }
            minOf(longest, next?.let { sorted[it].startMs } ?: longest)
        }
        val previous = rows.lastOrNull()
        if (previous != null && previous.text == line.text && line.startMs <= previous.endMs + TOUCHING_MS) {
            rows[rows.lastIndex] = previous.copy(endMs = maxOf(previous.endMs, endMs))
        } else {
            rows += ScriptRow(line.startMs, endMs, line.text)
        }
    }
    return rows
}

@Stable
internal class SubtitleScript(private val context: Context, private val uri: Uri, private val isStream: Boolean) {
    private var source: Pair<LuckyPlayer, Int?>? = null
    private var job: Job? = null

    var rows by mutableStateOf<List<ScriptRow>>(emptyList())
        private set
    var reading by mutableStateOf(false)
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    var problem by mutableStateOf<ScriptProblem?>(null)
        private set
    var target by mutableStateOf<ScriptRow?>(null)
    var loop by mutableStateOf<LineLoop?>(null)

    fun rowAt(timeMs: Long): ScriptRow? {
        val after = -rows.binarySearch { if (it.startMs <= timeMs) -1 else 1 } - 1
        return rows.getOrNull(after - 1)
    }

    fun load(scope: CoroutineScope, player: LuckyPlayer, track: TrackInfo?, positionMs: Long) {
        val wanted = player to track?.index
        if (source == wanted) return
        source = wanted
        job?.cancel()
        rows = emptyList()
        progress = 0f
        target = null
        problem = when {
            track == null -> ScriptProblem.NO_TRACK
            track.codec in PictureCodecs -> ScriptProblem.PICTURES
            isStream && !track.external -> ScriptProblem.ONLINE
            else -> null
        }
        reading = problem == null
        if (track == null || problem != null) return
        job = scope.launch {
            if (track.external) {
                rows = withContext(Dispatchers.Default) { arrange(player.subtitleScript(track.index)) }
            } else {
                readTrack(track.index, positionMs)
            }
            reading = false
            if (rows.isEmpty()) problem = ScriptProblem.UNREADABLE
        }
    }

    private suspend fun readTrack(track: Int, positionMs: Long) {
        val found = ArrayList<ScriptLine>()
        ScriptReader.read(context, uri, track, positionMs) { batch ->
            found += batch.lines
            val arranged = if (batch.lines.isEmpty()) null else arrange(found)
            withContext(Dispatchers.Main) {
                if (arranged != null) rows = arranged
                progress = batch.progress
            }
        }
    }
}
