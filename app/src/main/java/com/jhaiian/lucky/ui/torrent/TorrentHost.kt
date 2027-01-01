package com.jhaiian.lucky.ui.torrent

import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import com.jhaiian.lucky.R
import com.jhaiian.lucky.data.LuckyPrefs
import com.jhaiian.lucky.torrent.TorrentFailure
import com.jhaiian.lucky.torrent.TorrentFile
import com.jhaiian.lucky.torrent.TorrentGate
import com.jhaiian.lucky.torrent.TorrentLaunch
import com.jhaiian.lucky.torrent.TorrentState
import com.jhaiian.lucky.torrent.TorrentStreams
import com.jhaiian.lucky.ui.components.DialogButtonRole
import com.jhaiian.lucky.ui.components.DialogCard
import com.jhaiian.lucky.ui.components.LuckyDialog
import com.jhaiian.lucky.ui.components.LuckyTextButton
import com.jhaiian.lucky.ui.components.SettingsSwitchRow
import com.jhaiian.lucky.ui.findActivity
import com.jhaiian.lucky.ui.home.formatSize
import com.jhaiian.lucky.ui.player.rememberInPictureInPicture
import com.jhaiian.lucky.ui.settings.DialogActions
import com.jhaiian.lucky.ui.theme.LocalLuckyColors
import kotlinx.coroutines.delay

private const val OPENING_DELAY_MS = 300L

private enum class TorrentStep { FAILED, NOTICE, MOBILE_DATA, STORAGE, ALONE, VIDEOS, OPENING }

private fun TorrentState.step(): TorrentStep? = when {
    failure != null -> TorrentStep.FAILED
    gate == TorrentGate.NOTICE -> TorrentStep.NOTICE
    asksForMobileData -> TorrentStep.MOBILE_DATA
    gate == TorrentGate.STORAGE -> TorrentStep.STORAGE
    quiet -> TorrentStep.ALONE
    !opening || launch != null -> null
    details != null && video == null -> TorrentStep.VIDEOS
    else -> TorrentStep.OPENING
}

@Composable
fun TorrentHost(playing: String?, onPlay: (TorrentLaunch) -> Unit, onStop: () -> Unit, onLeave: () -> Unit) {
    val context = LocalContext.current
    val state by TorrentStreams.state.collectAsState()
    val inPip = rememberInPictureInPicture(remember(context) { context.findActivity() as? ComponentActivity })
    val step = state.step()
    var settled by remember { mutableStateOf(false) }
    val close: () -> Unit = {
        when {
            step == null -> Unit
            state.opening -> {
                val leave = state.external && playing == null
                TorrentStreams.cancel(context, playing)
                if (leave) onLeave()
            }
            else -> onStop()
        }
    }

    LaunchedEffect(playing) { TorrentStreams.watch(context, playing) }
    LaunchedEffect(state.launch) {
        state.launch?.let {
            TorrentStreams.launched()
            onPlay(it)
        }
    }
    LaunchedEffect(step == TorrentStep.OPENING) {
        settled = false
        if (step == TorrentStep.OPENING) {
            delay(OPENING_DELAY_MS)
            settled = true
        }
    }
    DisposableEffect(Unit) {
        onDispose { if (context.findActivity()?.isFinishing == true) TorrentStreams.close() }
    }
    LifecycleStartEffect(Unit) {
        TorrentStreams.setVisible(true)
        onStopOrDispose { TorrentStreams.setVisible(false) }
    }

    key(playing) {
        var shown by remember { mutableStateOf(state) }
        if (step != null) shown = state
        LuckyDialog(
            visible = step != null && !inPip && (step != TorrentStep.OPENING || settled),
            onDismiss = {
                when {
                    step == TorrentStep.ALONE -> TorrentStreams.keepWaiting()
                    step == TorrentStep.MOBILE_DATA && !state.opening -> TorrentStreams.declineMobileData()
                    else -> close()
                }
            }
        ) {
            when (shown.step()) {
                TorrentStep.NOTICE -> NoticeCard(onCancel = close)
                TorrentStep.MOBILE_DATA -> MobileDataCard(
                    size = shown.videos.firstOrNull { it.index == shown.video }?.length,
                    onDecline = { if (state.opening) close() else TorrentStreams.declineMobileData() }
                )
                TorrentStep.STORAGE -> StorageCard(state = shown, onCancel = close)
                TorrentStep.ALONE -> AloneCard(onClose = close)
                TorrentStep.VIDEOS -> VideosCard(videos = shown.videos, onClose = close)
                TorrentStep.OPENING -> OpeningCard(state = shown, onCancel = close)
                TorrentStep.FAILED -> FailedCard(failure = shown.failure, retryable = shown.hash != null, onClose = close)
                null -> Unit
            }
        }
    }
}

@Composable
private fun TorrentCard(icon: ImageVector, title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    DialogCard(
        icon = icon,
        title = title,
        onClose = onClose,
        modifier = Modifier
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(vertical = 16.dp),
        content = content
    )
}

@Composable
private fun CardText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = LocalLuckyColors.current.secondaryText,
        modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 16.dp)
    )
}

@Composable
private fun NoticeCard(onCancel: () -> Unit) {
    val context = LocalContext.current
    var vpnOnly by rememberSaveable { mutableStateOf(LuckyPrefs.torrentVpnOnly(context)) }
    TorrentCard(Icons.Rounded.PrivacyTip, stringResource(R.string.torrent_notice_title), onCancel) {
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
        ) {
            CardText(stringResource(R.string.torrent_notice_address))
            CardText(stringResource(R.string.torrent_notice_upload))
            SettingsSwitchRow(
                icon = Icons.Rounded.VpnLock,
                title = stringResource(R.string.torrent_vpn_only_title),
                subtitle = stringResource(R.string.torrent_vpn_only_summary),
                checked = vpnOnly,
                onCheckedChange = { vpnOnly = it }
            )
        }
        DialogActions {
            LuckyTextButton(stringResource(R.string.settings_action_cancel), onCancel, DialogButtonRole.SECONDARY)
            LuckyTextButton(stringResource(R.string.torrent_notice_continue), { TorrentStreams.acceptNotice(vpnOnly) })
        }
    }
}

@Composable
private fun MobileDataCard(size: Long?, onDecline: () -> Unit) {
    val context = LocalContext.current
    var always by rememberSaveable { mutableStateOf(false) }
    TorrentCard(Icons.Rounded.SignalCellularAlt, stringResource(R.string.torrent_mobile_title), onDecline) {
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
        ) {
            CardText(stringResource(R.string.torrent_mobile_message))
            if (size != null) CardText(stringResource(R.string.torrent_mobile_size, formatSize(context, size)))
            SettingsSwitchRow(
                icon = Icons.Rounded.SignalCellularAlt,
                title = stringResource(R.string.torrent_mobile_always),
                checked = always,
                onCheckedChange = { always = it }
            )
        }
        DialogActions {
            LuckyTextButton(stringResource(R.string.torrent_mobile_decline), onDecline, DialogButtonRole.SECONDARY)
            LuckyTextButton(stringResource(R.string.torrent_mobile_allow), { TorrentStreams.allowMobileData(always) })
        }
    }
}

@Composable
private fun StorageCard(state: TorrentState, onCancel: () -> Unit) {
    val context = LocalContext.current
    val size = state.videos.firstOrNull { it.index == state.video }?.length ?: 0L
    val room = (state.room ?: 0L).coerceAtLeast(0L)
    TorrentCard(Icons.Rounded.Storage, stringResource(R.string.torrent_storage_title), onCancel) {
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
        ) {
            CardText(stringResource(R.string.torrent_storage_message, formatSize(context, size), formatSize(context, room)))
            CardText(stringResource(R.string.torrent_storage_hint))
        }
        DialogActions {
            LuckyTextButton(stringResource(R.string.settings_action_cancel), onCancel, DialogButtonRole.SECONDARY)
            LuckyTextButton(stringResource(R.string.torrent_storage_play), TorrentStreams::acceptRoom)
        }
    }
}

@Composable
private fun AloneCard(onClose: () -> Unit) {
    TorrentCard(Icons.Rounded.Groups, stringResource(R.string.torrent_alone_title), TorrentStreams::keepWaiting) {
        CardText(stringResource(R.string.torrent_alone_message))
        DialogActions {
            LuckyTextButton(stringResource(R.string.playback_close), onClose, DialogButtonRole.SECONDARY)
            LuckyTextButton(stringResource(R.string.torrent_alone_wait), TorrentStreams::keepWaiting)
        }
    }
}

@Composable
private fun OpeningCard(state: TorrentState, onCancel: () -> Unit) {
    val colors = LocalLuckyColors.current
    TorrentCard(Icons.Rounded.Link, stringResource(R.string.torrent_opening_title), onCancel) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 4.dp)
        ) {
            CircularProgressIndicator(color = colors.primary, strokeWidth = 3.dp, modifier = Modifier.size(24.dp))
            Column(Modifier.padding(start = 16.dp)) {
                Text(
                    torrentProgressText(state),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurface
                )
                state.title?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.secondaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }
        DialogActions {
            LuckyTextButton(stringResource(R.string.settings_action_cancel), onCancel, DialogButtonRole.SECONDARY)
        }
    }
}

@Composable
private fun VideosCard(videos: List<TorrentFile>, onClose: () -> Unit) {
    TorrentCard(Icons.Rounded.VideoLibrary, stringResource(R.string.torrent_videos_title), onClose) {
        LazyColumn(
            contentPadding = PaddingValues(vertical = 8.dp),
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
        ) {
            items(videos, key = { it.index }) { video -> VideoRow(video) { TorrentStreams.pick(video.index) } }
        }
        DialogActions {
            LuckyTextButton(stringResource(R.string.settings_action_cancel), onClose, DialogButtonRole.SECONDARY)
        }
    }
}

@Composable
private fun VideoRow(video: TorrentFile, onClick: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalLuckyColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 10.dp)
    ) {
        Icon(Icons.Rounded.PlayCircleOutline, contentDescription = null, tint = colors.primary, modifier = Modifier.size(24.dp))
        Column(Modifier.padding(start = 14.dp)) {
            Text(
                video.title,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                listOf(video.folder, formatSize(context, video.length)).filter { it.isNotEmpty() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = colors.secondaryText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

@StringRes
private fun failureMessage(failure: TorrentFailure?): Int = when (failure) {
    TorrentFailure.INVALID -> R.string.torrent_failed_invalid
    TorrentFailure.NEWER_FORMAT -> R.string.torrent_failed_newer_format
    TorrentFailure.STORAGE_FULL -> R.string.torrent_failed_storage
    TorrentFailure.NO_VIDEO -> R.string.torrent_failed_no_video
    TorrentFailure.UNREADABLE -> R.string.torrent_failed_unreadable
    TorrentFailure.BROKEN, null -> R.string.torrent_failed_broken
}

@Composable
private fun FailedCard(failure: TorrentFailure?, retryable: Boolean, onClose: () -> Unit) {
    val storageFull = failure == TorrentFailure.STORAGE_FULL
    TorrentCard(
        icon = if (storageFull) Icons.Rounded.Storage else Icons.Rounded.ErrorOutline,
        title = stringResource(if (storageFull) R.string.torrent_failed_storage_title else R.string.torrent_failed_title),
        onClose = onClose
    ) {
        CardText(stringResource(failureMessage(failure)))
        DialogActions {
            LuckyTextButton(stringResource(R.string.playback_close), onClose, DialogButtonRole.SECONDARY)
            if (retryable && (storageFull || failure == TorrentFailure.BROKEN)) {
                LuckyTextButton(stringResource(R.string.torrent_try_again), TorrentStreams::retry)
            }
        }
    }
}
