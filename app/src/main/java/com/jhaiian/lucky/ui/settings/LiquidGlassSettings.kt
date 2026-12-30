package com.jhaiian.lucky.ui.settings

import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Looks
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.WebAsset
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jhaiian.lucky.R
import com.jhaiian.lucky.data.LuckyPrefs
import com.jhaiian.lucky.ui.components.ChoiceRow
import com.jhaiian.lucky.ui.components.DialogButtonRole
import com.jhaiian.lucky.ui.components.DialogCard
import com.jhaiian.lucky.ui.components.LuckyDialog
import com.jhaiian.lucky.ui.components.LuckyTextButton
import com.jhaiian.lucky.ui.components.RowDivider
import com.jhaiian.lucky.ui.components.SettingsRow
import com.jhaiian.lucky.ui.components.SettingsSwitchRow
import com.jhaiian.lucky.ui.components.SubPage
import com.jhaiian.lucky.ui.components.rememberHaptics
import com.jhaiian.lucky.ui.components.section
import com.jhaiian.lucky.ui.components.settingsSpotlight
import com.jhaiian.lucky.ui.glass.GlassLevel
import com.jhaiian.lucky.ui.glass.GlassLook
import com.jhaiian.lucky.ui.glass.GlassSupport
import com.jhaiian.lucky.ui.glass.GlassSurface
import com.jhaiian.lucky.ui.glass.LocalGlassStyle
import com.jhaiian.lucky.ui.glass.rememberGlassLook
import com.jhaiian.lucky.ui.player.LabeledSlider
import com.jhaiian.lucky.ui.theme.LocalLuckyColors
import kotlin.math.roundToInt

private fun surfaceIcon(surface: GlassSurface): ImageVector = when (surface) {
    GlassSurface.NAVIGATION -> Icons.Rounded.Explore
    GlassSurface.TOP_BARS -> Icons.Rounded.WebAsset
    GlassSurface.MINI_PLAYER -> Icons.Rounded.Movie
    GlassSurface.DIALOGS -> Icons.Rounded.ViewAgenda
    GlassSurface.PLAYER_CONTROLS -> Icons.Rounded.PlayCircle
    GlassSurface.THUMBNAILS -> Icons.Rounded.Image
    GlassSurface.LIST_CARDS -> Icons.Rounded.VideoLibrary
    GlassSurface.SETTINGS_CARDS -> Icons.Rounded.Settings
}

private fun resetGlass(store: SharedPreferences) {
    val keys = store.all.keys.filter { it.startsWith(LuckyPrefs.GLASS_PREFIX) && it != LuckyPrefs.GLASS_ENABLED }
    store.edit().apply { keys.forEach { remove(it) } }.apply()
}

@Composable
internal fun LiquidGlassSettings(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val store = remember(context) { LuckyPrefs.get(context) }
    val look = rememberGlassLook()
    val saving = LocalGlassStyle.current?.live == false
    var confirmReset by remember { mutableStateOf(false) }
    val putBoolean: (String, Boolean) -> Unit = { key, value -> store.edit().putBoolean(key, value).apply() }
    val putInt: (String, Int) -> Unit = { key, value -> store.edit().putInt(key, value).apply() }

    val pageTitle = stringResource(R.string.glass_title)
    val levelTitle = stringResource(R.string.glass_section_level)
    val finishTitle = stringResource(R.string.glass_section_finish)
    val finishNote = joinedNote(R.string.glass_finish_hint, R.string.glass_blur_unsupported.takeUnless { GlassSupport.blur })
    val surfacesTitle = stringResource(R.string.glass_section_surfaces)
    val backgroundTitle = stringResource(R.string.glass_section_background)
    val backgroundNote = stringResource(R.string.glass_ambient_hint)
    val powerTitle = stringResource(R.string.glass_section_power)
    val powerNote = joinedNote(R.string.glass_saver_hint, R.string.glass_saver_active.takeIf { saving })

    Box(modifier.fillMaxSize()) {
        SubPage(title = pageTitle, onBack = onBack) {
            section(key = "glass_main", title = null) {
                SettingsSwitchRow(
                    icon = Icons.Rounded.BubbleChart,
                    title = stringResource(R.string.glass_enable_title),
                    subtitle = stringResource(R.string.glass_enable_summary),
                    checked = look.enabled,
                    onCheckedChange = { putBoolean(LuckyPrefs.GLASS_ENABLED, it) }
                )
            }
            if (look.enabled) {
                section(key = "glass_level", title = levelTitle) {
                    GlassLevel.entries.forEach { level ->
                        val label = stringResource(level.labelRes)
                        ChoiceRow(
                            label = label,
                            detail = stringResource(if (level.supported) level.summaryRes else R.string.glass_level_liquid_unsupported),
                            selected = level == look.level.shown,
                            enabled = level.supported,
                            onClick = {
                                if (level != look.level) {
                                    haptics.tick()
                                    store.edit().putString(LuckyPrefs.GLASS_LEVEL, level.key).apply()
                                }
                            },
                            modifier = Modifier
                                .padding(horizontal = 8.dp)
                                .settingsSpotlight(label)
                        )
                    }
                }
                section(key = "glass_finish", title = finishTitle, note = finishNote) {
                    SliderGroup {
                        if (GlassSupport.blur) {
                            GlassSlider(R.string.glass_blur_title, look.blur, max = GlassLook.MAX_BLUR, unit = "") { putInt(LuckyPrefs.GLASS_BLUR, it) }
                        }
                        GlassSlider(R.string.glass_tint_title, look.tint) { putInt(LuckyPrefs.GLASS_TINT, it) }
                        GlassSlider(R.string.glass_highlight_title, look.highlight) { putInt(LuckyPrefs.GLASS_HIGHLIGHT, it) }
                        GlassSlider(R.string.glass_shadow_title, look.shadow) { putInt(LuckyPrefs.GLASS_SHADOW, it) }
                        if (look.isLiquid) {
                            GlassSlider(R.string.glass_refraction_title, look.refraction) { putInt(LuckyPrefs.GLASS_REFRACTION, it) }
                        }
                    }
                    if (look.isLiquid) {
                        RowDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Layers,
                            title = stringResource(R.string.glass_depth_title),
                            subtitle = stringResource(R.string.glass_depth_summary),
                            checked = look.depth,
                            onCheckedChange = { putBoolean(LuckyPrefs.GLASS_DEPTH, it) }
                        )
                        RowDivider()
                        SettingsSwitchRow(
                            icon = Icons.Rounded.Looks,
                            title = stringResource(R.string.glass_fringe_title),
                            subtitle = stringResource(R.string.glass_fringe_summary),
                            checked = look.fringe,
                            onCheckedChange = { putBoolean(LuckyPrefs.GLASS_FRINGE, it) }
                        )
                    }
                }
                section(key = "glass_surfaces", title = surfacesTitle) {
                    GlassSurface.entries.forEachIndexed { index, surface ->
                        if (index > 0) RowDivider()
                        SettingsSwitchRow(
                            icon = surfaceIcon(surface),
                            title = stringResource(surface.labelRes),
                            subtitle = stringResource(surface.summaryRes),
                            checked = surface in look.surfaces,
                            onCheckedChange = { putBoolean(surface.pref, it) }
                        )
                    }
                }
                section(key = "glass_background", title = backgroundTitle, note = backgroundNote) {
                    SettingsSwitchRow(
                        icon = Icons.Rounded.Gradient,
                        title = stringResource(R.string.glass_ambient_title),
                        subtitle = stringResource(R.string.glass_ambient_summary),
                        checked = look.ambient,
                        onCheckedChange = { putBoolean(LuckyPrefs.GLASS_AMBIENT, it) }
                    )
                    if (look.ambient) {
                        RowDivider()
                        SliderGroup {
                            GlassSlider(R.string.glass_ambient_strength_title, look.ambientStrength) {
                                putInt(LuckyPrefs.GLASS_AMBIENT_STRENGTH, it)
                            }
                        }
                    }
                }
                if (GlassSupport.blur) {
                    section(key = "glass_power", title = powerTitle, note = powerNote) {
                        SettingsSwitchRow(
                            icon = Icons.Rounded.BatterySaver,
                            title = stringResource(R.string.glass_saver_title),
                            subtitle = stringResource(R.string.glass_saver_summary),
                            checked = look.saver,
                            onCheckedChange = { putBoolean(LuckyPrefs.GLASS_SAVER, it) }
                        )
                    }
                }
                section(key = "glass_reset", title = null) {
                    SettingsRow(
                        icon = Icons.Rounded.RestartAlt,
                        title = stringResource(R.string.glass_reset),
                        subtitle = stringResource(R.string.glass_reset_summary),
                        onClick = { confirmReset = true },
                        trailing = null
                    )
                }
            }
        }

        GlassResetDialog(
            visible = confirmReset,
            onConfirm = {
                confirmReset = false
                haptics.longPress()
                resetGlass(store)
            },
            onDismiss = { confirmReset = false }
        )
    }
}

@Composable
private fun joinedNote(vararg lines: Int?): String = lines.filterNotNull().map { stringResource(it) }.joinToString("\n")

@Composable
private fun SliderGroup(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        content()
    }
}

@Composable
private fun GlassSlider(
    @StringRes title: Int,
    value: Int,
    max: Int = GlassLook.MAX_PERCENT,
    unit: String = "%",
    onChange: (Int) -> Unit
) {
    LabeledSlider(
        label = stringResource(title),
        value = "$value$unit",
        current = value.toFloat(),
        range = 0f..max.toFloat(),
        onChange = { raw ->
            val next = raw.roundToInt()
            if (next != value) onChange(next)
        }
    )
}

@Composable
private fun GlassResetDialog(visible: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    LuckyDialog(visible = visible, onDismiss = onDismiss) {
        DialogCard(
            icon = Icons.Rounded.RestartAlt,
            title = stringResource(R.string.glass_reset_title),
            onClose = onDismiss,
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.systemBars)
                .padding(vertical = 16.dp)
        ) {
            Text(
                stringResource(R.string.glass_reset_message),
                style = MaterialTheme.typography.bodyMedium,
                color = LocalLuckyColors.current.secondaryText,
                modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 16.dp)
            )
            DialogActions {
                LuckyTextButton(
                    label = stringResource(R.string.settings_action_cancel),
                    onClick = onDismiss,
                    role = DialogButtonRole.SECONDARY
                )
                LuckyTextButton(
                    label = stringResource(R.string.settings_action_reset),
                    onClick = onConfirm,
                    role = DialogButtonRole.DESTRUCTIVE
                )
            }
        }
    }
}
