package com.jhaiian.lucky.ui.player

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jhaiian.lucky.R
import com.jhaiian.lucky.data.Moment
import com.jhaiian.lucky.data.Moments
import com.jhaiian.lucky.engine.LuckyPlayer
import com.jhaiian.lucky.ui.home.formatDuration
import com.jhaiian.lucky.ui.library.VideoThumbnail
import com.jhaiian.lucky.ui.library.noteActionRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

private const val PICTURE_SIDE = 512

@Stable
internal class PlayerMoments(private val context: Context, private val uri: String) {
    private var saving = false
    private var interrupted: LuckyPlayer? = null

    var saved by mutableStateOf<Moment?>(null)
    var editing by mutableStateOf<Moment?>(null)
        private set

    suspend fun save(player: LuckyPlayer, title: String, positionMs: Long, note: String, pictured: Boolean) {
        if (saving) return
        saving = true
        try {
            withContext(NonCancellable) {
                val frame = if (pictured) player.screenshot() else null
                val picture = frame?.let { withContext(Dispatchers.Default) { screenshotPreview(it, PICTURE_SIDE) } }
                saved = Moments.add(context, uri, title, positionMs, note, picture)
            }
        } finally {
            saving = false
        }
    }

    fun undo() {
        saved?.let { Moments.remove(context, it.id) }
        saved = null
    }

    fun edit(moment: Moment, playing: LuckyPlayer?) {
        interrupted = playing
        playing?.pause()
        saved = null
        editing = moment
    }

    fun finishEditing() {
        editing = null
        interrupted?.play()
        interrupted = null
    }
}

@Composable
internal fun MomentNoticeCard(moment: Moment, onUndo: () -> Unit, onNote: () -> Unit, modifier: Modifier = Modifier) {
    SavedNoticeCard(
        title = stringResource(R.string.player_moment_saved),
        detail = listOf(formatDuration(moment.positionMs), moment.note).filter { it.isNotEmpty() }.joinToString(" · "),
        firstAction = stringResource(R.string.player_subtitle_sync_undo),
        onFirstAction = onUndo,
        secondAction = stringResource(noteActionRes(moment)),
        onSecondAction = onNote,
        modifier = modifier
    ) { picture ->
        VideoThumbnail(uri = moment.thumbnail, corner = 10.dp, fallbackIcon = Icons.Rounded.Bookmark, modifier = picture)
    }
}
