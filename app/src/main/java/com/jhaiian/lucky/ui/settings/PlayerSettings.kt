package com.jhaiian.lucky.ui.settings

import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.widget.Toast
import android.view.accessibility.CaptioningManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.BorderStyle
import androidx.compose.material.icons.rounded.Brightness4
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.FormatColorFill
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatColorText
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TimerOff
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jhaiian.lucky.R
import com.jhaiian.lucky.data.LuckyPrefs
import com.jhaiian.lucky.data.SubtitleFonts
import com.jhaiian.lucky.engine.FitMode
import com.jhaiian.lucky.ui.components.ChoiceRow
import com.jhaiian.lucky.ui.components.ChoiceTiles
import com.jhaiian.lucky.ui.components.IconTileIcon
import com.jhaiian.lucky.ui.components.LuckySwitch
import com.jhaiian.lucky.ui.components.RowDivider
import com.jhaiian.lucky.ui.components.SettingsRow
import com.jhaiian.lucky.ui.components.SettingsSwitchRow
import com.jhaiian.lucky.ui.components.SubPage
import com.jhaiian.lucky.ui.components.settingsSpotlight
import com.jhaiian.lucky.ui.components.rememberHaptics
import com.jhaiian.lucky.ui.components.section
import com.jhaiian.lucky.ui.library.rememberPreferences
import com.jhaiian.lucky.ui.player.ControlsTimeouts
import com.jhaiian.lucky.ui.player.FitModeLabels
import com.jhaiian.lucky.ui.player.OrientationMode
import com.jhaiian.lucky.ui.player.PlayerLook
import com.jhaiian.lucky.ui.player.PlayerLookPreview
import com.jhaiian.lucky.ui.player.QuickButton
import com.jhaiian.lucky.ui.player.RepeatMode
import com.jhaiian.lucky.ui.player.SubtitleBoxColor
import com.jhaiian.lucky.ui.player.SubtitleBoxOpacities
import com.jhaiian.lucky.ui.player.SubtitleColor
import com.jhaiian.lucky.ui.player.SubtitleDimStrengths
import com.jhaiian.lucky.ui.player.SubtitleEdge
import com.jhaiian.lucky.ui.player.SubtitleEdgeStrengths
import com.jhaiian.lucky.ui.player.SubtitleLineSpacings
import com.jhaiian.lucky.ui.player.SubtitleLook
import com.jhaiian.lucky.ui.player.SubtitlePosition
import com.jhaiian.lucky.ui.player.SubtitleSizes
import com.jhaiian.lucky.ui.player.TopButton
import com.jhaiian.lucky.ui.theme.LocalLuckyColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class PlayerDialog { FIT, ORIENTATION, TIMEOUT, COLOR, EDGE, REPEAT, FONT, BOX_COLOR }

@Composable
internal fun rememberFloatPref(key: String, default: Float): PrefState<Float> =
    rememberPref(key, default, { getFloat(key, default) }, { putFloat(key, it) })

private val QuickButtonIcons: Map<QuickButton, ImageVector> = mapOf(
    QuickButton.LOCK to Icons.Rounded.Lock,
    QuickButton.ASPECT to Icons.Rounded.AspectRatio,
    QuickButton.ROTATE to Icons.Rounded.ScreenRotation,
    QuickButton.SPEED to Icons.Rounded.Speed,
    QuickButton.REPEAT to Icons.Rounded.Repeat,
    QuickButton.MIRROR to Icons.Rounded.Flip,
    QuickButton.PIP to Icons.Rounded.PictureInPictureAlt,
    QuickButton.BACKGROUND to Icons.Rounded.Headphones,
    QuickButton.MOTION to Icons.Rounded.AutoAwesomeMotion,
    QuickButton.LOOP to Icons.Rounded.Loop,
    QuickButton.SCREENSHOT to Icons.Rounded.PhotoCamera,
    QuickButton.SCRIPT to Icons.AutoMirrored.Rounded.ListAlt,
    QuickButton.MOMENT to Icons.Rounded.BookmarkAdd
)

private val TopButtonIcons: Map<TopButton, ImageVector> = mapOf(
    TopButton.CHAPTERS to Icons.Rounded.Bookmarks,
    TopButton.SUBTITLES to Icons.Rounded.ClosedCaption,
    TopButton.AUDIO to Icons.Rounded.Audiotrack,
    TopButton.STATS to Icons.Rounded.Info
)

@Composable
private fun OrderArrow(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = LocalLuckyColors.current
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .alpha(if (enabled) 1f else 0.3f)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = colors.secondaryText, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun QuickButtonRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?
) {
    val colors = LocalLuckyColors.current
    val haptics = rememberHaptics()
    Row(
        Modifier
            .fillMaxWidth()
            .settingsSpotlight(title)
            .clickable {
                haptics.toggle(!checked)
                onCheckedChange(!checked)
            }
            .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconTileIcon(icon)
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurface,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = 14.dp, end = 4.dp)
        )
        if (onMoveUp != null && onMoveDown != null) {
            OrderArrow(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.settings_move_up), canMoveUp, onMoveUp)
            OrderArrow(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.settings_move_down), canMoveDown, onMoveDown)
            Spacer(Modifier.width(6.dp))
        }
        LuckySwitch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun timeoutLabel(seconds: Int): String =
    if (seconds <= 0) stringResource(R.string.player_timeout_never) else pluralStringResource(R.plurals.player_timeout_seconds, seconds, seconds)

@Composable
internal fun PlayerSettings(
    onBack: () -> Unit,
    onOpenLook: () -> Unit,
    onOpenGestures: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val defaultFit = rememberStringPref(LuckyPrefs.PLAYER_DEFAULT_FIT, FitMode.FIT.name)
    val orientation = rememberStringPref(LuckyPrefs.PLAYER_ORIENTATION, OrientationMode.VIDEO.key)
    val timeout = rememberIntPref(LuckyPrefs.PLAYER_CONTROLS_TIMEOUT, 4)
    val seekButtons = rememberBooleanPref(LuckyPrefs.PLAYER_SEEK_BUTTONS, true)
    val showRemaining = rememberBooleanPref(LuckyPrefs.PLAYER_SHOW_REMAINING, false)
    val showClock = rememberBooleanPref(LuckyPrefs.PLAYER_SHOW_CLOCK, false)
    val quickButtons = rememberPref(
        LuckyPrefs.PLAYER_QUICK_BUTTONS,
        QuickButton.defaults,
        { QuickButton.read(this) },
        { putStringSet(LuckyPrefs.PLAYER_QUICK_BUTTONS, HashSet(it)).putBoolean(LuckyPrefs.PLAYER_QUICK_MOTION, true).putBoolean(LuckyPrefs.PLAYER_QUICK_BACKGROUND, true) }
    )
    val quickOrder = rememberPref(
        LuckyPrefs.PLAYER_QUICK_ORDER,
        QuickButton.entries.toList(),
        { QuickButton.order(this) },
        { putString(LuckyPrefs.PLAYER_QUICK_ORDER, QuickButton.encodeOrder(it)) }
    )
    val topButtons = rememberPref(
        LuckyPrefs.PLAYER_TOP_BUTTONS,
        TopButton.defaults,
        { TopButton.read(this) },
        { putStringSet(LuckyPrefs.PLAYER_TOP_BUTTONS, HashSet(it)) }
    )
    val look = PlayerLook.from(rememberPreferences())
    val autoplayNext = rememberBooleanPref(LuckyPrefs.PLAYER_AUTOPLAY_NEXT, true)
    val findIntros = rememberBooleanPref(LuckyPrefs.PLAYER_FIND_INTROS, true)
    val autoSkipIntros = rememberBooleanPref(LuckyPrefs.PLAYER_AUTO_SKIP_INTROS, false)
    val repeat = rememberStringPref(LuckyPrefs.PLAYER_REPEAT, RepeatMode.OFF.key)
    val autoPip = rememberBooleanPref(LuckyPrefs.PLAYER_AUTO_PIP, true)
    val backgroundPlay = rememberBooleanPref(LuckyPrefs.PLAYER_BACKGROUND_PLAY, false)
    val rememberBrightness = rememberBooleanPref(LuckyPrefs.PLAYER_REMEMBER_BRIGHTNESS, false)
    val rememberSpeed = rememberBooleanPref(LuckyPrefs.PLAYER_REMEMBER_SPEED, false)
    val rememberVolume = rememberBooleanPref(LuckyPrefs.PLAYER_REMEMBER_VOLUME, true)
    val subtitleSize = rememberIntPref(LuckyPrefs.SUBTITLE_SIZE, 100)
    val subtitleColor = rememberStringPref(LuckyPrefs.SUBTITLE_COLOR, SubtitleColor.WHITE.key)
    val subtitleEdge = rememberStringPref(LuckyPrefs.SUBTITLE_EDGE, SubtitleEdge.OUTLINE.key)
    val subtitleBold = rememberBooleanPref(LuckyPrefs.SUBTITLE_BOLD, false)
    val subtitlePosition = rememberStringPref(LuckyPrefs.SUBTITLE_POSITION, SubtitlePosition.NORMAL.key)
    val subtitleSystem = rememberBooleanPref(LuckyPrefs.SUBTITLE_SYSTEM_STYLE, false)
    val subtitleLibass = rememberBooleanPref(LuckyPrefs.SUBTITLE_LIBASS, true)
    val subtitleFont = rememberStringPref(LuckyPrefs.SUBTITLE_FONT, SubtitleFonts.DEFAULT_KEY)
    val subtitleEdgeStrength = rememberIntPref(LuckyPrefs.SUBTITLE_EDGE_STRENGTH, 100)
    val subtitleBoxColor = rememberStringPref(LuckyPrefs.SUBTITLE_BOX_COLOR, SubtitleBoxColor.BLACK.key)
    val subtitleBoxOpacity = rememberIntPref(LuckyPrefs.SUBTITLE_BOX_OPACITY, 60)
    val subtitleLineSpacing = rememberIntPref(LuckyPrefs.SUBTITLE_LINE_SPACING, 0)
    val subtitleDarkDim = rememberBooleanPref(LuckyPrefs.SUBTITLE_DARK_DIM, true)
    val subtitleDarkDimStrength = rememberIntPref(LuckyPrefs.SUBTITLE_DARK_DIM_STRENGTH, 40)
    val scope = rememberCoroutineScope()
    var fontsVersion by remember { mutableIntStateOf(0) }
    val fonts by produceState(emptyList<SubtitleFonts.Entry>(), fontsVersion) {
        value = withContext(Dispatchers.IO) { SubtitleFonts.list(context) }
    }
    val importFont = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val result = withContext(Dispatchers.IO) { SubtitleFonts.import(context, uri) }
                fontsVersion++
                val message = when (result) {
                    SubtitleFonts.ImportResult.ADDED -> R.string.settings_player_subtitle_font_added
                    SubtitleFonts.ImportResult.TOO_LARGE -> R.string.settings_player_subtitle_font_too_large
                    SubtitleFonts.ImportResult.TOO_MANY -> R.string.settings_player_subtitle_font_too_many
                    SubtitleFonts.ImportResult.UNREADABLE -> R.string.settings_player_subtitle_font_unreadable
                }
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    }
    val pipAvailable = remember {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }
    var dialog by remember { mutableStateOf<PlayerDialog?>(null) }

    val fit = FitMode.parse(defaultFit.value)
    val orientationMode = OrientationMode.parse(orientation.value)
    val repeatMode = RepeatMode.parse(repeat.value)
    val color = SubtitleColor.parse(subtitleColor.value)
    val edge = SubtitleEdge.parse(subtitleEdge.value)
    val position = SubtitlePosition.parse(subtitlePosition.value)
    val boxColor = SubtitleBoxColor.parse(subtitleBoxColor.value)
    val selectedFont = fonts.firstOrNull { it.key == subtitleFont.value }
    val fontAvailable = !subtitleSystem.value && subtitleLibass.value
    val edgeAdjustable = !subtitleSystem.value && (edge == SubtitleEdge.OUTLINE || edge == SubtitleEdge.SHADOW)
    val boxAdjustable = !subtitleSystem.value && edge == SubtitleEdge.BOX
    val previewFont = remember(selectedFont, fontAvailable) {
        selectedFont?.takeIf { fontAvailable }?.let { runCatching { FontFamily(Typeface.createFromFile(it.file)) }.getOrNull() }
    }
    val subtitleLook = SubtitleLook(
        sizePercent = subtitleSize.value,
        color = color,
        edge = edge,
        bold = subtitleBold.value,
        position = position,
        followSystem = subtitleSystem.value,
        fontKey = subtitleFont.value,
        edgeStrength = subtitleEdgeStrength.value,
        boxColor = boxColor,
        boxOpacity = subtitleBoxOpacity.value,
        lineSpacing = subtitleLineSpacing.value
    )
    val movable = quickOrder.value.filter { it != QuickButton.LOCK && (it != QuickButton.PIP || pipAvailable) }
    val moveQuick: (QuickButton, Int) -> Unit = { button, delta ->
        val from = movable.indexOf(button)
        val to = from + delta
        if (from >= 0 && to in movable.indices) {
            haptics.tick()
            val list = quickOrder.value.toMutableList()
            val other = movable[to]
            val a = list.indexOf(button)
            val b = list.indexOf(other)
            list[a] = other
            list[b] = button
            quickOrder.update(list)
        }
    }

    val pageTitle = stringResource(R.string.settings_player)
    val displayTitle = stringResource(R.string.settings_player_display)
    val controlsTitle = stringResource(R.string.settings_player_controls)
    val lookTitle = stringResource(R.string.settings_player_look)
    val buttonsTitle = stringResource(R.string.settings_player_quick_buttons)
    val buttonsNote = stringResource(R.string.settings_player_quick_buttons_order_note)
    val topTitle = stringResource(R.string.settings_player_top_buttons)
    val topNote = stringResource(R.string.settings_player_top_buttons_note)
    val lookSummary = listOf(
        stringResource(look.layout.labelRes),
        stringResource(look.buttonStyle.labelRes),
        stringResource(look.seekStyle.labelRes)
    ).joinToString(" · ")
    val subtitlesTitle = stringResource(R.string.settings_player_subtitles)
    val skipTitle = stringResource(R.string.settings_player_skip)
    val behaviorTitle = stringResource(R.string.settings_player_behavior)
    val subtitleSizeLabels = SubtitleSizes.map { "$it%" }
    val positionLabels = SubtitlePosition.entries.map { stringResource(it.labelRes) }
    val edgeStrengthLabels = SubtitleEdgeStrengths.map { "$it%" }
    val boxOpacityLabels = SubtitleBoxOpacities.map { "$it%" }
    val lineSpacingLabels = SubtitleLineSpacings.map { "$it%" }
    val dimStrengthLabels = listOf(
        stringResource(R.string.settings_player_subtitle_dark_dim_gentle),
        stringResource(R.string.settings_player_subtitle_dark_dim_balanced),
        stringResource(R.string.settings_player_subtitle_dark_dim_strong)
    )

    Box(modifier.fillMaxSize()) {
        SubPage(title = pageTitle, onBack = onBack) {
            section(key = "player_display", title = displayTitle) {
                SettingsRow(
                    icon = Icons.Rounded.AspectRatio,
                    title = stringResource(R.string.settings_player_default_fit),
                    subtitle = stringResource(FitModeLabels.getValue(fit)),
                    onClick = { dialog = PlayerDialog.FIT }
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.ScreenRotation,
                    title = stringResource(R.string.settings_player_orientation),
                    subtitle = stringResource(orientationMode.labelRes),
                    onClick = { dialog = PlayerDialog.ORIENTATION }
                )
            }
            section(key = "player_gestures", title = null) {
                SettingsRow(
                    icon = Icons.Rounded.TouchApp,
                    title = stringResource(R.string.settings_player_gestures_page),
                    subtitle = stringResource(R.string.settings_player_gestures_page_summary),
                    onClick = onOpenGestures
                )
            }
            section(key = "player_controls", title = controlsTitle) {
                SettingsRow(
                    icon = Icons.Rounded.Timer,
                    title = stringResource(R.string.settings_player_controls_timeout),
                    subtitle = timeoutLabel(timeout.value),
                    onClick = { dialog = PlayerDialog.TIMEOUT }
                )
                RowDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.Forward10,
                    title = stringResource(R.string.settings_player_seek_buttons),
                    subtitle = stringResource(R.string.settings_player_seek_buttons_summary),
                    checked = seekButtons.value,
                    onCheckedChange = { seekButtons.update(it) }
                )
                RowDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.TimerOff,
                    title = stringResource(R.string.settings_player_show_remaining),
                    subtitle = stringResource(R.string.settings_player_show_remaining_summary),
                    checked = showRemaining.value,
                    onCheckedChange = { showRemaining.update(it) }
                )
                RowDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.Schedule,
                    title = stringResource(R.string.settings_player_show_clock),
                    subtitle = stringResource(R.string.settings_player_show_clock_summary),
                    checked = showClock.value,
                    onCheckedChange = { showClock.update(it) }
                )
            }
            section(key = "player_look", title = lookTitle) {
                PlayerLookPreview(
                    look = look,
                    quickButtons = quickButtons.value,
                    quickOrder = quickOrder.value,
                    onClick = onOpenLook,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 12.dp)
                )
                SettingsRow(
                    icon = Icons.Rounded.Palette,
                    title = stringResource(R.string.settings_player_look_page),
                    subtitle = lookSummary,
                    onClick = onOpenLook
                )
            }
            section(key = "player_buttons", title = buttonsTitle, note = buttonsNote) {
                QuickButtonRow(
                    icon = QuickButtonIcons.getValue(QuickButton.LOCK),
                    title = stringResource(QuickButton.LOCK.labelRes),
                    checked = QuickButton.LOCK.key in quickButtons.value,
                    onCheckedChange = { checked ->
                        quickButtons.update(if (checked) quickButtons.value + QuickButton.LOCK.key else quickButtons.value - QuickButton.LOCK.key)
                    },
                    canMoveUp = false,
                    canMoveDown = false,
                    onMoveUp = null,
                    onMoveDown = null
                )
                movable.forEachIndexed { index, button ->
                    RowDivider()
                    QuickButtonRow(
                        icon = QuickButtonIcons.getValue(button),
                        title = stringResource(button.labelRes),
                        checked = button.key in quickButtons.value,
                        onCheckedChange = { checked ->
                            quickButtons.update(if (checked) quickButtons.value + button.key else quickButtons.value - button.key)
                        },
                        canMoveUp = index > 0,
                        canMoveDown = index < movable.lastIndex,
                        onMoveUp = { moveQuick(button, -1) },
                        onMoveDown = { moveQuick(button, 1) }
                    )
                }
            }
            section(key = "player_top_buttons", title = topTitle, note = topNote) {
                TopButton.entries.forEachIndexed { index, button ->
                    if (index > 0) RowDivider()
                    SettingsSwitchRow(
                        icon = TopButtonIcons.getValue(button),
                        title = stringResource(button.labelRes),
                        checked = button.key in topButtons.value,
                        onCheckedChange = { checked ->
                            topButtons.update(if (checked) topButtons.value + button.key else topButtons.value - button.key)
                        }
                    )
                }
            }
            section(key = "player_subtitles", title = subtitlesTitle) {
                SubtitlePreview(look = subtitleLook, fontFamily = previewFont)
                SettingsSwitchRow(
                    icon = Icons.Rounded.ClosedCaption,
                    title = stringResource(R.string.settings_player_subtitle_system),
                    subtitle = stringResource(R.string.settings_player_subtitle_system_summary),
                    checked = subtitleSystem.value,
                    onCheckedChange = { subtitleSystem.update(it) }
                )
                RowDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.Subtitles,
                    title = stringResource(R.string.settings_player_subtitle_libass),
                    subtitle = stringResource(R.string.settings_player_subtitle_libass_summary),
                    checked = subtitleLibass.value,
                    onCheckedChange = { subtitleLibass.update(it) }
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.TextFields,
                    title = stringResource(R.string.settings_player_subtitle_font),
                    subtitle = if (fontAvailable) {
                        selectedFont?.family ?: stringResource(R.string.settings_player_subtitle_font_default)
                    } else {
                        stringResource(R.string.settings_player_subtitle_font_unavailable)
                    },
                    onClick = { dialog = PlayerDialog.FONT },
                    enabled = fontAvailable
                )
                RowDivider()
                val sizeLabel = stringResource(R.string.settings_player_subtitle_size)
                Text(
                    sizeLabel,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = LocalLuckyColors.current.onSurface,
                    modifier = Modifier
                        .settingsSpotlight(sizeLabel)
                        .padding(start = 20.dp, end = 20.dp, top = 14.dp)
                )
                ChoiceTiles(
                    options = subtitleSizeLabels,
                    selected = SubtitleSizes.indexOf(subtitleSize.value).coerceAtLeast(0),
                    onSelect = { index ->
                        haptics.tick()
                        subtitleSize.update(SubtitleSizes[index])
                    },
                    modifier = Modifier.padding(12.dp)
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.FormatColorText,
                    title = stringResource(R.string.settings_player_subtitle_color),
                    subtitle = stringResource(color.labelRes),
                    onClick = { dialog = PlayerDialog.COLOR },
                    enabled = !subtitleSystem.value
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.BorderStyle,
                    title = stringResource(R.string.settings_player_subtitle_edge),
                    subtitle = stringResource(edge.labelRes),
                    onClick = { dialog = PlayerDialog.EDGE },
                    enabled = !subtitleSystem.value
                )
                RowDivider()
                SubtitleTilesRow(
                    title = stringResource(R.string.settings_player_subtitle_edge_strength),
                    options = edgeStrengthLabels,
                    selected = SubtitleEdgeStrengths.indexOf(subtitleEdgeStrength.value).coerceAtLeast(0),
                    onSelect = { index ->
                        haptics.tick()
                        subtitleEdgeStrength.update(SubtitleEdgeStrengths[index])
                    },
                    enabled = edgeAdjustable
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.FormatColorFill,
                    title = stringResource(R.string.settings_player_subtitle_box_color),
                    subtitle = stringResource(boxColor.labelRes),
                    onClick = { dialog = PlayerDialog.BOX_COLOR },
                    enabled = boxAdjustable
                )
                RowDivider()
                SubtitleTilesRow(
                    title = stringResource(R.string.settings_player_subtitle_box_opacity),
                    options = boxOpacityLabels,
                    selected = SubtitleBoxOpacities.indexOf(subtitleBoxOpacity.value).coerceAtLeast(0),
                    onSelect = { index ->
                        haptics.tick()
                        subtitleBoxOpacity.update(SubtitleBoxOpacities[index])
                    },
                    enabled = boxAdjustable
                )
                RowDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.FormatBold,
                    title = stringResource(R.string.settings_player_subtitle_bold),
                    checked = subtitleBold.value,
                    onCheckedChange = { subtitleBold.update(it) }
                )
                RowDivider()
                SubtitleTilesRow(
                    title = stringResource(R.string.settings_player_subtitle_line_spacing),
                    options = lineSpacingLabels,
                    selected = SubtitleLineSpacings.indexOf(subtitleLineSpacing.value).coerceAtLeast(0),
                    onSelect = { index ->
                        haptics.tick()
                        subtitleLineSpacing.update(SubtitleLineSpacings[index])
                    },
                    enabled = !subtitleSystem.value
                )
                RowDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.Brightness4,
                    title = stringResource(R.string.settings_player_subtitle_dark_dim),
                    subtitle = stringResource(R.string.settings_player_subtitle_dark_dim_summary),
                    checked = subtitleDarkDim.value,
                    onCheckedChange = { subtitleDarkDim.update(it) }
                )
                RowDivider()
                SubtitleTilesRow(
                    title = stringResource(R.string.settings_player_subtitle_dark_dim_strength),
                    options = dimStrengthLabels,
                    selected = SubtitleDimStrengths.indexOf(subtitleDarkDimStrength.value).coerceAtLeast(0),
                    onSelect = { index ->
                        haptics.tick()
                        subtitleDarkDimStrength.update(SubtitleDimStrengths[index])
                    },
                    enabled = subtitleDarkDim.value
                )
                RowDivider()
                val positionLabel = stringResource(R.string.settings_player_subtitle_position)
                Text(
                    positionLabel,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = LocalLuckyColors.current.onSurface,
                    modifier = Modifier
                        .settingsSpotlight(positionLabel)
                        .padding(start = 20.dp, end = 20.dp, top = 14.dp)
                )
                ChoiceTiles(
                    options = positionLabels,
                    selected = SubtitlePosition.entries.indexOf(position),
                    onSelect = { index ->
                        haptics.tick()
                        subtitlePosition.update(SubtitlePosition.entries[index].key)
                    },
                    modifier = Modifier.padding(12.dp)
                )
            }
            section(key = "player_skip", title = skipTitle) {
                SettingsSwitchRow(
                    icon = Icons.Rounded.GraphicEq,
                    title = stringResource(R.string.settings_player_find_intros),
                    subtitle = stringResource(R.string.settings_player_find_intros_summary),
                    checked = findIntros.value,
                    onCheckedChange = { findIntros.update(it) }
                )
                RowDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.SkipNext,
                    title = stringResource(R.string.settings_player_auto_skip_intros),
                    subtitle = stringResource(R.string.settings_player_auto_skip_intros_summary),
                    checked = autoSkipIntros.value,
                    onCheckedChange = { autoSkipIntros.update(it) }
                )
            }
            section(key = "player_behavior", title = behaviorTitle) {
                SettingsSwitchRow(
                    icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                    title = stringResource(R.string.settings_player_autoplay_next),
                    subtitle = stringResource(R.string.settings_player_autoplay_next_summary),
                    checked = autoplayNext.value,
                    onCheckedChange = { autoplayNext.update(it) }
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.Repeat,
                    title = stringResource(R.string.player_button_repeat),
                    subtitle = stringResource(repeatMode.labelRes),
                    onClick = { dialog = PlayerDialog.REPEAT }
                )
                if (pipAvailable) {
                    RowDivider()
                    SettingsSwitchRow(
                        icon = Icons.Rounded.PictureInPictureAlt,
                        title = stringResource(R.string.settings_player_auto_pip),
                        subtitle = stringResource(R.string.settings_player_auto_pip_summary),
                        checked = autoPip.value,
                        onCheckedChange = { autoPip.update(it) }
                    )
                }
                RowDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.Headphones,
                    title = stringResource(R.string.settings_player_background_play),
                    subtitle = stringResource(R.string.settings_player_background_play_summary),
                    checked = backgroundPlay.value,
                    onCheckedChange = { backgroundPlay.update(it) }
                )
                RowDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.Brightness6,
                    title = stringResource(R.string.settings_player_remember_brightness),
                    subtitle = stringResource(R.string.settings_player_remember_brightness_summary),
                    checked = rememberBrightness.value,
                    onCheckedChange = { rememberBrightness.update(it) }
                )
                RowDivider()
                SettingsSwitchRow(
                    icon = Icons.Rounded.Speed,
                    title = stringResource(R.string.settings_player_remember_speed),
                    subtitle = stringResource(R.string.settings_player_remember_speed_summary),
                    checked = rememberSpeed.value,
                    onCheckedChange = { rememberSpeed.update(it) }
                )
                RowDivider()
                SettingsSwitchRow(
                    icon = Icons.AutoMirrored.Rounded.VolumeUp,
                    title = stringResource(R.string.settings_player_remember_volume),
                    subtitle = stringResource(R.string.settings_player_remember_volume_summary),
                    checked = rememberVolume.value,
                    onCheckedChange = { rememberVolume.update(it) }
                )
            }
        }

        val choose: (() -> Unit) -> Unit = { action ->
            haptics.tick()
            action()
            dialog = null
        }
        SettingsDialog(
            visible = dialog == PlayerDialog.FIT,
            icon = Icons.Rounded.AspectRatio,
            title = stringResource(R.string.settings_player_default_fit),
            onDismiss = { dialog = null }
        ) {
            FitMode.entries.forEach { mode ->
                ChoiceRow(stringResource(FitModeLabels.getValue(mode)), mode == fit, onClick = { choose { defaultFit.update(mode.name) } })
            }
        }
        SettingsDialog(
            visible = dialog == PlayerDialog.ORIENTATION,
            icon = Icons.Rounded.ScreenRotation,
            title = stringResource(R.string.settings_player_orientation),
            header = stringResource(R.string.settings_player_orientation_hint),
            onDismiss = { dialog = null }
        ) {
            OrientationMode.entries.forEach { mode ->
                ChoiceRow(stringResource(mode.labelRes), mode == orientationMode, onClick = { choose { orientation.update(mode.key) } })
            }
        }
        SettingsDialog(
            visible = dialog == PlayerDialog.TIMEOUT,
            icon = Icons.Rounded.Timer,
            title = stringResource(R.string.settings_player_controls_timeout),
            onDismiss = { dialog = null }
        ) {
            ControlsTimeouts.forEach { seconds ->
                ChoiceRow(timeoutLabel(seconds), seconds == timeout.value, onClick = { choose { timeout.update(seconds) } })
            }
        }
        SettingsDialog(
            visible = dialog == PlayerDialog.COLOR,
            icon = Icons.Rounded.FormatColorText,
            title = stringResource(R.string.settings_player_subtitle_color),
            onDismiss = { dialog = null }
        ) {
            SubtitleColor.entries.forEach { option ->
                ChoiceRow(stringResource(option.labelRes), option == color, onClick = { choose { subtitleColor.update(option.key) } })
            }
        }
        SettingsDialog(
            visible = dialog == PlayerDialog.EDGE,
            icon = Icons.Rounded.BorderStyle,
            title = stringResource(R.string.settings_player_subtitle_edge),
            onDismiss = { dialog = null }
        ) {
            SubtitleEdge.entries.forEach { option ->
                ChoiceRow(stringResource(option.labelRes), option == edge, onClick = { choose { subtitleEdge.update(option.key) } })
            }
        }
        SubtitleFontDialog(
            visible = dialog == PlayerDialog.FONT,
            fonts = fonts,
            selectedKey = subtitleFont.value,
            onSelect = { key -> choose { subtitleFont.update(key) } },
            onRemove = { entry ->
                haptics.tick()
                if (subtitleFont.value == entry.key) subtitleFont.update(SubtitleFonts.DEFAULT_KEY)
                scope.launch {
                    withContext(Dispatchers.IO) { SubtitleFonts.remove(context, entry.key) }
                    fontsVersion++
                }
            },
            onImport = { importFont.launch(arrayOf("*/*")) },
            onDismiss = { dialog = null }
        )
        SubtitleBoxColorDialog(
            visible = dialog == PlayerDialog.BOX_COLOR,
            selected = boxColor,
            onSelect = { option -> choose { subtitleBoxColor.update(option.key) } },
            onDismiss = { dialog = null }
        )
        SettingsDialog(
            visible = dialog == PlayerDialog.REPEAT,
            icon = Icons.Rounded.Repeat,
            title = stringResource(R.string.player_button_repeat),
            onDismiss = { dialog = null }
        ) {
            RepeatMode.entries.forEach { mode ->
                ChoiceRow(stringResource(mode.labelRes), mode == repeatMode, onClick = { choose { repeat.update(mode.key) } })
            }
        }
    }
}

@Composable
private fun SubtitlePreview(look: SubtitleLook, fontFamily: FontFamily?) {
    val context = LocalContext.current
    val followSystem = look.followSystem
    val systemStyle = remember(followSystem) {
        if (followSystem) context.getSystemService(CaptioningManager::class.java)?.takeIf { it.isEnabled }?.userStyle else null
    }
    val foreground = if (followSystem) {
        systemStyle?.takeIf { it.hasForegroundColor() }?.let { Color(it.foregroundColor) } ?: Color.White
    } else {
        look.color.color
    }
    val effectiveEdge = if (followSystem) SubtitleEdge.OUTLINE else look.edge
    val strength = if (followSystem) 1f else look.edgeStrength / 100f
    val spacing = if (followSystem) 0f else look.lineSpacing / 100f
    val fontSize = (16f * look.sizePercent / 100f).sp
    val base = TextStyle(
        fontSize = fontSize,
        lineHeight = fontSize * (1.2f + spacing),
        textAlign = TextAlign.Center,
        fontWeight = if (look.bold) FontWeight.Bold else FontWeight.Medium,
        fontFamily = fontFamily
    )
    val sample = stringResource(R.string.settings_player_subtitle_sample).let { "$it\n$it" }
    Box(
        Modifier
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)
            .fillMaxWidth()
            .height(120.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF2B3A55), Color(0xFF6B4E71), Color(0xFFB0735A)))),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            Modifier
                .padding(bottom = 14.dp, start = 12.dp, end = 12.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(if (effectiveEdge == SubtitleEdge.BOX) look.boxColor.color.copy(alpha = look.boxOpacity / 100f) else Color.Transparent)
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            when (effectiveEdge) {
                SubtitleEdge.OUTLINE -> {
                    Text(sample, style = base.copy(color = Color.Black, drawStyle = Stroke(width = fontSize.value * 0.3f * strength)))
                    Text(sample, style = base.copy(color = foreground))
                }
                SubtitleEdge.SHADOW -> Text(
                    sample,
                    style = base.copy(color = foreground, shadow = Shadow(Color.Black, Offset(2f * strength, 2f * strength), 4f * strength))
                )
                else -> Text(sample, style = base.copy(color = foreground))
            }
        }
    }
}
