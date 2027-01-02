package com.jhaiian.lucky.ui.player

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jhaiian.lucky.R
import com.jhaiian.lucky.data.SubtitleAligner
import com.jhaiian.lucky.data.SubtitleTimings
import com.jhaiian.lucky.engine.LuckyPlayer
import com.jhaiian.lucky.engine.PlayerStatus
import com.jhaiian.lucky.engine.SubtitleTiming
import com.jhaiian.lucky.ui.components.LuckyTextButton
import com.jhaiian.lucky.ui.theme.LocalLuckyColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_OFFSET_MS = 180_000L

internal val PlayerStatus.externalSubtitleName: String?
    get() = subtitleTracks.firstOrNull { it.external && it.index == selectedSubtitle }?.title

@Stable
internal class SubtitleSync(private val context: Context, private val uri: String, private val saves: Boolean) {
    private val timings = mutableStateMapOf<String, SubtitleTiming>()
    private var subtitle by mutableStateOf<String?>(null)
    private var job: Job? = null

    var progress by mutableStateOf<Float?>(null)
        private set
    var unclear by mutableStateOf(false)
        private set
    val timing: SubtitleTiming?
        get() = subtitle?.let { timings[it] }

    fun subtitleTime(positionMs: Long, delayMs: Long): Long = timing?.subtitleTime(positionMs) ?: (positionMs - delayMs)

    fun videoTime(subtitleMs: Long, delayMs: Long): Long = timing?.videoTime(subtitleMs) ?: (subtitleMs + delayMs)

    fun select(name: String?) {
        if (name == subtitle) return
        cancel()
        unclear = false
        if (name != null && saves && name !in timings) {
            SubtitleTimings.get(context, uri, name)?.let { timings[name] = it }
        }
        subtitle = name
    }

    fun start(scope: CoroutineScope, player: LuckyPlayer, status: PlayerStatus, onFinished: (Boolean) -> Unit) {
        val name = subtitle ?: return
        val track = status.selectedSubtitle ?: return
        val durationMs = status.durationMs ?: return
        cancel()
        unclear = false
        progress = 0f
        job = scope.launch {
            val lines = withContext(Dispatchers.Default) { player.subtitleLines(track) }
            val found = lines?.let {
                SubtitleAligner.align(context, Uri.parse(uri), status.selectedAudio, durationMs, it) { share ->
                    withContext(Dispatchers.Main) { progress = share }
                }
            }
            progress = null
            unclear = found == null
            if (found != null) store(name, found)
            onFinished(found != null)
        }
    }

    fun cancel() {
        job?.cancel()
        progress = null
    }

    fun adjust(offsetMs: Long) {
        val name = subtitle ?: return
        val current = timings[name] ?: return
        store(name, current.copy(offsetMs = offsetMs.coerceIn(-MAX_OFFSET_MS, MAX_OFFSET_MS)))
    }

    fun undo() {
        subtitle?.let { store(it, null) }
    }

    private fun store(name: String, timing: SubtitleTiming?) {
        if (timing != null) timings[name] = timing else timings.remove(name)
        if (saves) SubtitleTimings.save(context, uri, name, timing)
    }
}

internal data class SubtitleSyncControls(
    val progress: Float?,
    val synced: Boolean,
    val unclear: Boolean,
    val onStart: () -> Unit,
    val onCancel: () -> Unit,
    val onUndo: () -> Unit
)

@Composable
internal fun SubtitleSyncRow(controls: SubtitleSyncControls) {
    val colors = LocalLuckyColors.current
    val progress = controls.progress
    when {
        progress != null -> Column(Modifier.padding(bottom = 8.dp)) {
            SyncMessage(
                text = stringResource(R.string.player_subtitle_sync_listening),
                action = stringResource(R.string.settings_action_cancel),
                onAction = controls.onCancel
            )
            LinearProgressIndicator(
                progress = { progress },
                color = colors.primary,
                trackColor = colors.primary.copy(alpha = 0.16f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(2.dp))
            )
        }
        controls.synced -> SyncMessage(
            text = stringResource(R.string.player_subtitle_synced),
            action = stringResource(R.string.player_subtitle_sync_undo),
            onAction = controls.onUndo
        )
        else -> Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = controls.onStart)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = colors.primary)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.player_subtitle_sync),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = colors.primary
                )
                Text(
                    stringResource(if (controls.unclear) R.string.player_subtitle_sync_unclear else R.string.player_subtitle_sync_summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryText,
                    modifier = Modifier.semantics { if (controls.unclear) liveRegion = LiveRegionMode.Polite }
                )
            }
        }
    }
}

@Composable
private fun SyncMessage(text: String, action: String, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = LocalLuckyColors.current.secondaryText,
            modifier = Modifier
                .weight(1f)
                .semantics { liveRegion = LiveRegionMode.Polite }
        )
        LuckyTextButton(action, onAction)
    }
}
