package com.jhaiian.lucky.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.VolunteerActivism
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jhaiian.lucky.R
import com.jhaiian.lucky.ui.components.RowDivider
import com.jhaiian.lucky.ui.components.SettingsRow
import com.jhaiian.lucky.ui.components.SubPage
import com.jhaiian.lucky.ui.components.section
import com.jhaiian.lucky.ui.components.settingsSpotlight
import com.jhaiian.lucky.ui.glass.GlassSurface
import com.jhaiian.lucky.ui.glass.luckySurface
import com.jhaiian.lucky.ui.theme.LocalLuckyColors

private class DonationLink(
    val icon: ImageVector,
    @StringRes val name: Int,
    @StringRes val summary: Int,
    val url: String
)

private val DonationLinks = listOf(
    DonationLink(Icons.Rounded.Favorite, R.string.settings_support_patreon, R.string.settings_support_patreon_url, "https://patreon.com/Jhaiian"),
    DonationLink(Icons.Rounded.LocalCafe, R.string.settings_support_kofi, R.string.settings_support_kofi_url, "https://ko-fi.com/jhaiian"),
    DonationLink(Icons.Rounded.Coffee, R.string.settings_support_bmc, R.string.settings_support_bmc_url, "https://buymeacoffee.com/jhaiian"),
    DonationLink(Icons.Rounded.Payments, R.string.settings_support_paypal, R.string.settings_support_paypal_url, "https://paypal.me/jhaiian"),
    DonationLink(Icons.Rounded.QrCode2, R.string.settings_support_instapay, R.string.settings_support_instapay_summary, "https://github.com/jhaiian/jhaiian/blob/main/docs/Insta%20Pay.jpg")
)

@Composable
internal fun SupportCard(onClick: () -> Unit) {
    val colors = LocalLuckyColors.current
    val title = stringResource(R.string.settings_support_title)
    Box(
        Modifier
            .widthIn(max = 680.dp)
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, bottom = 16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .luckySurface(GlassSurface.SETTINGS_CARDS, RoundedCornerShape(24.dp), lerp(colors.cardBackground, colors.primary, 0.16f))
                .settingsSpotlight(title)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(16.dp)
        ) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(colors.primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.VolunteerActivism,
                    contentDescription = null,
                    tint = colors.onPrimary,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = 16.dp, end = 8.dp)
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                Text(
                    stringResource(R.string.settings_support_summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.secondaryText,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Icon(
                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
internal fun SupportSettings(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val pageTitle = stringResource(R.string.settings_support_title)
    val donateTitle = stringResource(R.string.settings_support_section_donate)

    SubPage(title = pageTitle, onBack = onBack, modifier = modifier) {
        item(key = "support_header") { SupportHeader() }
        section(key = "support_donate", title = donateTitle) {
            DonationLinks.forEachIndexed { index, link ->
                if (index > 0) RowDivider(startInset = 16.dp)
                SettingsRow(
                    icon = link.icon,
                    title = stringResource(link.name),
                    subtitle = stringResource(link.summary),
                    onClick = { openExternalLink(context, link.url) },
                    trailing = { OpenInNewIcon() }
                )
            }
        }
    }
}

@Composable
private fun SupportHeader() {
    val colors = LocalLuckyColors.current
    Column(
        Modifier
            .widthIn(max = 680.dp)
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp)
    ) {
        Box(
            Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(colors.primary),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.VolunteerActivism,
                contentDescription = null,
                tint = colors.onPrimary,
                modifier = Modifier.size(32.dp)
            )
        }
        Text(
            stringResource(R.string.settings_support_heading),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
            modifier = Modifier.padding(top = 16.dp)
        )
        Text(
            stringResource(R.string.settings_support_text),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.secondaryText,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

@Composable
private fun OpenInNewIcon() {
    Icon(
        Icons.AutoMirrored.Rounded.OpenInNew,
        contentDescription = null,
        tint = LocalLuckyColors.current.secondaryText,
        modifier = Modifier.size(20.dp)
    )
}
