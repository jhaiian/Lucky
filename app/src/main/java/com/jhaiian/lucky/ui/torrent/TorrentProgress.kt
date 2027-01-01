package com.jhaiian.lucky.ui.torrent

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jhaiian.lucky.R
import com.jhaiian.lucky.torrent.TorrentGate
import com.jhaiian.lucky.torrent.TorrentPhase
import com.jhaiian.lucky.torrent.TorrentState
import com.jhaiian.lucky.torrent.TorrentStatus
import com.jhaiian.lucky.torrent.TorrentStreams
import com.jhaiian.lucky.ui.home.formatSize
import com.jhaiian.lucky.ui.player.overlaySurface

private fun percent(fraction: Float): Int = (fraction * 100f).toInt().coerceIn(0, 100)

@Composable
internal fun torrentProgressText(state: TorrentState): String {
    val status = state.status
    return when {
        state.gate == TorrentGate.VPN -> stringResource(R.string.torrent_waiting_vpn)
        state.gate == TorrentGate.OFFLINE -> stringResource(R.string.torrent_waiting_internet)
        state.gate == TorrentGate.MOBILE_DATA -> stringResource(R.string.torrent_waiting_wifi)
        status?.phase == TorrentPhase.DETAILS -> stringResource(R.string.torrent_getting_details)
        status?.phase == TorrentPhase.CHECKING -> stringResource(R.string.torrent_checking, percent(status.checked))
        status?.phase == TorrentPhase.LIVE && (status.peers > 0 || status.buffered > 0f) ->
            stringResource(R.string.torrent_buffering, percent(status.buffered))
        else -> stringResource(R.string.torrent_finding_people)
    }
}

@Composable
internal fun torrentSpeedText(bytesPerSecond: Long): String =
    stringResource(R.string.update_download_speed, formatSize(LocalContext.current, bytesPerSecond))

@Composable
internal fun torrentPeopleText(status: TorrentStatus): String = pluralStringResource(R.plurals.torrent_people, status.peers, status.peers)

@Composable
internal fun TorrentLoadingStatus() {
    val state by TorrentStreams.state.collectAsState()
    val live = state.status?.takeIf { state.gate == null && it.phase == TorrentPhase.LIVE && it.peers > 0 }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        val roomy = maxHeight >= 480.dp
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(if (roomy) Alignment.Center else Alignment.TopCenter)
                .padding(top = if (roomy) 164.dp else 72.dp, start = 24.dp, end = 24.dp)
                .widthIn(max = 420.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .overlaySurface(RoundedCornerShape(20.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(
                    torrentProgressText(state),
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    textAlign = TextAlign.Center
                )
                if (live != null) {
                    Text(
                        "${torrentSpeedText(live.download)} · ${torrentPeopleText(live)}",
                        color = Color.White.copy(alpha = 0.75f),
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center
                    )
                }
            }
            if (state.gate == TorrentGate.MOBILE_DATA) {
                Text(
                    stringResource(R.string.torrent_use_mobile_data),
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(top = 10.dp)
                        .overlaySurface(RoundedCornerShape(24.dp))
                        .clickable(role = Role.Button) { TorrentStreams.allowMobileData(always = false) }
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                )
            }
        }
    }
}
