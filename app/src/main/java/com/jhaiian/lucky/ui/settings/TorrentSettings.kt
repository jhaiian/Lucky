package com.jhaiian.lucky.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.jhaiian.lucky.R
import com.jhaiian.lucky.data.LuckyPrefs
import com.jhaiian.lucky.ui.components.RowDivider
import com.jhaiian.lucky.ui.components.SettingsSwitchRow
import com.jhaiian.lucky.ui.components.SubPage
import com.jhaiian.lucky.ui.components.section

@Composable
internal fun TorrentSettings(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val mobileData = rememberBooleanPref(LuckyPrefs.TORRENT_MOBILE_DATA, false)
    val vpnOnly = rememberBooleanPref(LuckyPrefs.TORRENT_VPN_ONLY, false)
    val note = stringResource(R.string.settings_torrents_note)

    SubPage(title = stringResource(R.string.settings_torrents), onBack = onBack, modifier = modifier) {
        section(key = "torrents_main", title = null, note = note) {
            SettingsSwitchRow(
                icon = Icons.Rounded.SignalCellularAlt,
                title = stringResource(R.string.torrent_mobile_always),
                subtitle = stringResource(R.string.torrent_mobile_always_summary),
                checked = mobileData.value,
                onCheckedChange = { mobileData.update(it) }
            )
            RowDivider()
            SettingsSwitchRow(
                icon = Icons.Rounded.VpnLock,
                title = stringResource(R.string.torrent_vpn_only_title),
                subtitle = stringResource(R.string.torrent_vpn_only_summary),
                checked = vpnOnly.value,
                onCheckedChange = { vpnOnly.update(it) }
            )
        }
    }
}
