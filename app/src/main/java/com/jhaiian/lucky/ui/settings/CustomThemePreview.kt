package com.jhaiian.lucky.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jhaiian.lucky.R
import com.jhaiian.lucky.customtheme.CustomPalette
import com.jhaiian.lucky.customtheme.ThemeSlot
import com.jhaiian.lucky.customtheme.contrastRatio
import com.jhaiian.lucky.customtheme.toLuckyColors
import com.jhaiian.lucky.data.LuckyPrefs
import com.jhaiian.lucky.ui.AppTab
import com.jhaiian.lucky.ui.LuckyNavigationBar
import com.jhaiian.lucky.ui.components.ChoiceRow
import com.jhaiian.lucky.ui.components.ChoiceTiles
import com.jhaiian.lucky.ui.components.LocalBottomContentPadding
import com.jhaiian.lucky.ui.components.LocalSettingsPage
import com.jhaiian.lucky.ui.components.LuckyTextButton
import com.jhaiian.lucky.ui.components.DialogButtonRole
import com.jhaiian.lucky.ui.components.DialogCard
import com.jhaiian.lucky.ui.components.PageHeader
import com.jhaiian.lucky.ui.components.RowDivider
import com.jhaiian.lucky.ui.components.SectionHeader
import com.jhaiian.lucky.ui.components.SettingsSection
import com.jhaiian.lucky.ui.components.SettingsSwitchRow
import com.jhaiian.lucky.ui.components.luckyChoice
import com.jhaiian.lucky.ui.glass.LocalGlassStyle
import com.jhaiian.lucky.ui.glass.LocalInsideGlass
import com.jhaiian.lucky.ui.home.formatDuration
import com.jhaiian.lucky.ui.library.ActionRow
import com.jhaiian.lucky.ui.library.CarouselCard
import com.jhaiian.lucky.ui.library.Carousel
import com.jhaiian.lucky.ui.library.CategoryRow
import com.jhaiian.lucky.ui.library.HomeSection
import com.jhaiian.lucky.ui.library.LibraryCategory
import com.jhaiian.lucky.ui.library.LibraryHeader
import com.jhaiian.lucky.ui.library.StreamField
import com.jhaiian.lucky.ui.library.VideoActionMenuCard
import com.jhaiian.lucky.ui.library.VideoThumbnailFrame
import com.jhaiian.lucky.ui.library.rememberPreferences
import com.jhaiian.lucky.ui.player.MiniPlayerCard
import com.jhaiian.lucky.ui.player.PlayerLook
import com.jhaiian.lucky.ui.player.PlayerLookPreview
import com.jhaiian.lucky.ui.player.QuickButton
import com.jhaiian.lucky.ui.theme.LocalLuckyColors
import com.jhaiian.lucky.ui.theme.LuckyColors
import com.jhaiian.lucky.ui.theme.ProvideLuckyColors

private enum class PreviewScreen(val titleRes: Int) {
    LIBRARY(R.string.nav_library),
    PLAYER(R.string.custom_theme_preview_screen_player),
    MENU(R.string.custom_theme_preview_screen_menu),
    SETTINGS(R.string.nav_settings),
    DIALOG(R.string.custom_theme_preview_screen_dialog),
    ERROR(R.string.custom_theme_preview_screen_error)
}

private class ContrastPair(val labelRes: Int, val foreground: ThemeSlot, val background: ThemeSlot)

private val ContrastPairs = listOf(
    ContrastPair(R.string.custom_theme_contrast_text_background, ThemeSlot.ON_SURFACE, ThemeSlot.BACKGROUND),
    ContrastPair(R.string.custom_theme_contrast_secondary_background, ThemeSlot.SECONDARY_TEXT, ThemeSlot.BACKGROUND),
    ContrastPair(R.string.custom_theme_contrast_text_card, ThemeSlot.ON_SURFACE, ThemeSlot.CARD_BACKGROUND),
    ContrastPair(R.string.custom_theme_contrast_on_primary, ThemeSlot.ON_PRIMARY, ThemeSlot.PRIMARY),
    ContrastPair(R.string.custom_theme_contrast_button, ThemeSlot.BUTTON_TEXT, ThemeSlot.BUTTON_BACKGROUND),
    ContrastPair(R.string.custom_theme_contrast_popup, ThemeSlot.POPUP_TEXT, ThemeSlot.POPUP_BACKGROUND),
    ContrastPair(R.string.custom_theme_contrast_error, ThemeSlot.ON_ERROR_CONTAINER, ThemeSlot.ERROR_CONTAINER)
)

private const val MIN_CONTRAST = 4.5f
private val PhoneWidth = 340.dp
private val PhoneHeight = 640.dp

@Composable
internal fun ThemePreviewPage(themeName: String, palette: CustomPalette, isLight: Boolean) {
    val previewColors = remember(palette, isLight) { palette.toLuckyColors(isLight) }
    var screen by remember { mutableStateOf(PreviewScreen.LIBRARY) }
    CompositionLocalProvider(
        LocalSettingsPage provides null,
        LocalBottomContentPadding provides 0.dp
    ) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 8.dp)
            ) {
                SectionHeader(stringResource(R.string.custom_theme_preview_title))
                Text(
                    stringResource(R.string.custom_theme_preview_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalLuckyColors.current.secondaryText,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp)
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PreviewScreen.entries.forEach { entry ->
                        PreviewTab(
                            label = stringResource(entry.titleRes),
                            selected = entry == screen,
                            onClick = { screen = entry }
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            ProvideLuckyColors(previewColors) {
                CompositionLocalProvider(LocalGlassStyle provides null, LocalInsideGlass provides false) {
                    if (screen == PreviewScreen.PLAYER) {
                        PlayerPreview()
                    } else {
                        PhoneFrame(previewColors, statusLight = palette.color(ThemeSlot.STATUS_BAR).luminance() > 0.5f) {
                            ScreenPreview(screen, themeName)
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            ContrastCard(palette)
        }
    }
}

@Composable
private fun PreviewTab(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalLuckyColors.current
    Box(
        Modifier
            .luckyChoice(selected, chip = true)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) colors.primary else colors.onSurface,
            maxLines = 1
        )
    }
}

@Composable
private fun PlayerPreview() {
    val prefs = rememberPreferences()
    val colors = LocalLuckyColors.current
    PlayerLookPreview(
        look = PlayerLook.from(prefs),
        quickButtons = QuickButton.read(prefs),
        quickOrder = QuickButton.order(prefs),
        modifier = Modifier
            .widthIn(max = 680.dp)
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(18.dp))
            .border(2.dp, colors.divider, RoundedCornerShape(18.dp))
    )
}

@Composable
private fun PhoneFrame(colors: LuckyColors, statusLight: Boolean, content: @Composable BoxScope.() -> Unit) {
    val appColors = LocalLuckyColors.current
    val shape = RoundedCornerShape(28.dp)
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val width = minOf(maxWidth - 40.dp, PhoneWidth)
        Column(
            Modifier
                .width(width)
                .height(PhoneHeight)
                .clip(shape)
                .background(colors.background)
                .border(2.dp, appColors.divider, shape)
        ) {
            StatusStrip(iconTint = if (statusLight) Color.Black else Color.White)
            Box(Modifier.weight(1f).fillMaxWidth(), content = content)
        }
    }
}

@Composable
private fun StatusStrip(iconTint: Color) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(26.dp)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.SignalCellularAlt, contentDescription = null, tint = iconTint, modifier = Modifier.size(14.dp))
        Icon(Icons.Rounded.Wifi, contentDescription = null, tint = iconTint, modifier = Modifier.size(14.dp))
        Icon(Icons.Rounded.BatteryFull, contentDescription = null, tint = iconTint, modifier = Modifier.size(14.dp))
    }
}

@Composable
private fun ScreenPreview(screen: PreviewScreen, themeName: String) {
    val inLibrary = screen == PreviewScreen.LIBRARY || screen == PreviewScreen.MENU
    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (inLibrary) LibraryPreview() else SettingsPreview(screen, themeName)
        }
        LuckyNavigationBar(
            selected = if (inLibrary) AppTab.LIBRARY else AppTab.SETTINGS,
            onSelect = {},
            windowInsets = WindowInsets(0, 0, 0, 0)
        )
    }
    when (screen) {
        PreviewScreen.MENU -> Overlay { MenuPreview() }
        PreviewScreen.DIALOG -> Overlay { SurfaceDialogPreview() }
        PreviewScreen.ERROR -> Overlay { ErrorDialogPreview() }
        else -> Unit
    }
}

@Composable
private fun Overlay(content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.5f)),
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
private fun LibraryPreview() {
    val prefs = rememberPreferences()
    val cornerScale = LuckyPrefs.cornerScale(prefs.getString(LuckyPrefs.LIBRARY_CORNERS, "rounded") ?: "rounded")
    val corner = (16 * cornerScale).dp
    val firstTitle = stringResource(R.string.settings_preview_title)
    val details = "${stringResource(R.string.settings_preview_duration)} • ${stringResource(R.string.settings_preview_resolution)}"
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.verticalScroll(rememberScrollState(), enabled = false)) {
            LibraryHeader(
                subtitle = pluralStringResource(R.plurals.library_video_count, 24, 24),
                onStream = {},
                onFolders = {}
            )
            Carousel(stringResource(R.string.library_category_continue)) {
                item {
                    PreviewCarouselCard(
                        title = firstTitle,
                        subtitle = stringResource(R.string.library_time_left, formatDuration(1_450_000L)),
                        progress = 0.45f,
                        corner = corner
                    )
                }
                item {
                    PreviewCarouselCard(
                        title = stringResource(R.string.custom_theme_preview_video_second),
                        subtitle = details,
                        progress = 0.2f,
                        corner = corner
                    )
                }
                item {
                    PreviewCarouselCard(
                        title = stringResource(R.string.custom_theme_preview_video_third),
                        subtitle = details,
                        progress = 0f,
                        corner = corner
                    )
                }
            }
            HomeSection(stringResource(R.string.library_section_browse)) {
                CategoryRow(LibraryCategory.VIDEOS, pluralStringResource(R.plurals.library_video_count, 24, 24), {})
                RowDivider()
                CategoryRow(LibraryCategory.FOLDERS, pluralStringResource(R.plurals.library_folder_count, 3, 3), {})
            }
        }
        MiniPlayerCard(
            title = firstTitle,
            detail = "${formatDuration(724_000L)} / ${formatDuration(5_532_000L)}",
            playing = true,
            progress = 0.13f,
            onExpand = {},
            onPlayPause = {},
            onClose = {},
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            thumbnail = { thumbModifier ->
                VideoThumbnailFrame(image = null, loading = false, watched = false, corner = 10.dp, modifier = thumbModifier)
            }
        )
    }
}

@Composable
private fun PreviewCarouselCard(title: String, subtitle: String, progress: Float, corner: Dp) {
    CarouselCard(
        title = title,
        subtitle = subtitle,
        width = 168.dp,
        corner = corner,
        onClick = {},
        thumbnail = { thumbModifier ->
            VideoThumbnailFrame(
                image = null,
                loading = false,
                watched = false,
                corner = corner,
                modifier = thumbModifier,
                progress = progress
            )
        }
    )
}

@Composable
private fun MenuPreview() {
    val details = "${stringResource(R.string.settings_preview_duration)} • ${stringResource(R.string.settings_preview_resolution)}"
    VideoActionMenuCard(
        title = stringResource(R.string.settings_preview_title),
        meta = details,
        modifier = Modifier.padding(horizontal = 20.dp),
        thumbnail = { thumbModifier ->
            VideoThumbnailFrame(image = null, loading = false, watched = false, corner = 12.dp, modifier = thumbModifier, progress = 0.45f)
        }
    ) {
        ActionRow(Icons.Rounded.PlayArrow, stringResource(R.string.player_play)) {}
        ActionRow(Icons.Rounded.DoneAll, stringResource(R.string.video_action_mark_watched)) {}
        ActionRow(Icons.Rounded.Share, stringResource(R.string.video_action_share)) {}
        ActionRow(Icons.Rounded.DriveFileRenameOutline, stringResource(R.string.video_action_rename)) {}
        ActionRow(Icons.Rounded.Info, stringResource(R.string.video_action_properties)) {}
        ActionRow(Icons.Rounded.Delete, stringResource(R.string.video_action_delete), destructive = true) {}
    }
}

@Composable
private fun SettingsPreview(screen: PreviewScreen, themeName: String) {
    val accentName = themeName.ifBlank { stringResource(R.string.custom_themes_title) }
    val colors = LocalLuckyColors.current
    Column(Modifier.verticalScroll(rememberScrollState(), enabled = false)) {
        if (screen == PreviewScreen.ERROR) {
            ErrorPage()
        } else {
            PageHeader(title = stringResource(R.string.settings_look_and_feel), onBack = {})
            SettingsSection(title = stringResource(R.string.settings_section_theme)) {
                ChoiceTiles(
                    options = ThemeOptions.map { stringResource(it.label) },
                    selected = if (colors.isLight) 1 else 2,
                    onSelect = {},
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }
            SettingsSection(title = stringResource(R.string.settings_section_colors)) {
                LookColorRows(
                    accentName = accentName,
                    intensityName = stringResource(IntensityOptions[1].label),
                    intensitySupported = false,
                    customSummary = stringResource(R.string.custom_themes_row_active, accentName),
                    onAccent = {},
                    onSurface = {},
                    onCustomThemes = {}
                )
            }
            SettingsSection(title = stringResource(R.string.settings_section_system_bars)) {
                SettingsSwitchRow(
                    icon = Icons.Rounded.VisibilityOff,
                    title = stringResource(R.string.settings_hide_status_bar),
                    subtitle = stringResource(R.string.settings_hide_status_bar_summary),
                    checked = true,
                    onCheckedChange = {}
                )
            }
        }
    }
}

@Composable
private fun ErrorPage() {
    val colors = LocalLuckyColors.current
    PageHeader(title = stringResource(R.string.stream_dialog_title), onBack = {})
    StreamField(label = stringResource(R.string.stream_url_label), error = true) {
        Text(
            stringResource(R.string.custom_theme_preview_url_sample),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurface,
            maxLines = 1,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 14.dp)
        )
    }
    Text(
        stringResource(R.string.stream_invalid_url),
        style = MaterialTheme.typography.bodySmall,
        color = colors.colorError,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 6.dp, bottom = 16.dp)
    )
    SettingsSection(title = null) {
        DestructiveRow(
            icon = Icons.Rounded.Delete,
            title = stringResource(R.string.video_action_delete),
            subtitle = null,
            onClick = {}
        )
    }
}

@Composable
private fun SurfaceDialogPreview() {
    SettingsDialogCard(
        icon = Icons.Rounded.Gradient,
        title = stringResource(R.string.settings_surface),
        onDismiss = {}
    ) {
        IntensityOptions.take(3).forEachIndexed { index, option ->
            ChoiceRow(
                label = stringResource(option.label),
                selected = index == 1,
                onClick = {},
                detail = stringResource(option.lightDescription)
            )
        }
    }
}

@Composable
private fun ErrorDialogPreview() {
    val colors = LocalLuckyColors.current
    DialogCard(
        icon = Icons.Rounded.ErrorOutline,
        title = stringResource(R.string.video_error_delete_title),
        onClose = {}
    ) {
        Text(
            stringResource(R.string.video_error_generic),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.secondaryText,
            modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 6.dp)
        )
        DialogActions {
            LuckyTextButton(label = stringResource(R.string.update_ok), role = DialogButtonRole.MAIN, onClick = {})
        }
    }
}

@Composable
private fun ContrastCard(palette: CustomPalette) {
    val colors = LocalLuckyColors.current
    SettingsSection(
        title = stringResource(R.string.custom_theme_contrast_title),
        note = stringResource(R.string.custom_theme_contrast_subtitle)
    ) {
        ContrastPairs.forEachIndexed { index, pair ->
            if (index > 0) RowDivider(startInset = 74.dp)
            val foreground = palette.color(pair.foreground)
            val background = palette.color(pair.background)
            val ratio = contrastRatio(foreground, background)
            val good = ratio >= MIN_CONTRAST
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(background)
                        .border(BorderStroke(1.dp, colors.divider), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        stringResource(R.string.custom_theme_contrast_sample),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = foreground
                    )
                }
                Column(
                    Modifier
                        .weight(1f)
                        .padding(start = 14.dp)
                ) {
                    Text(
                        stringResource(pair.labelRes),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurface
                    )
                    Text(
                        "${String.format("%.1f", ratio)}:1 • ${stringResource(if (good) R.string.custom_theme_contrast_good else R.string.custom_theme_contrast_low)}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = if (good) colors.primary else colors.colorError,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }
    }
}
