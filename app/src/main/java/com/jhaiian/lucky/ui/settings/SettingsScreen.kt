package com.jhaiian.lucky.ui.settings

import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.DeviceHub
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.SettingsSuggest
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import com.jhaiian.lucky.BuildConfig
import com.jhaiian.lucky.R
import com.jhaiian.lucky.data.LuckyPrefs
import com.jhaiian.lucky.engine.RendererPreference
import com.jhaiian.lucky.ui.components.LocalSettingsPage
import com.jhaiian.lucky.ui.components.RowDivider
import com.jhaiian.lucky.ui.components.SettingsRow
import com.jhaiian.lucky.ui.components.SettingsSpotlight
import com.jhaiian.lucky.ui.components.SubPage
import com.jhaiian.lucky.ui.components.section
import com.jhaiian.lucky.update.UpdateChecker

enum class SettingsPage {
    LOOK_AND_FEEL, PLAYBACK, AUDIO, PLAYER, PROFILES, LIBRARY, WATCH_HISTORY, TORRENTS, UPDATES, CRASH_LOGS, ABOUT, PLAYER_LOOK, GESTURES, SCREEN_CALIBRATION, CUSTOM_THEMES, LIQUID_GLASS, SUPPORT;

    val parent: SettingsPage?
        get() = when (this) {
            PLAYER_LOOK, GESTURES -> PLAYER
            CUSTOM_THEMES, LIQUID_GLASS -> LOOK_AND_FEEL
            SCREEN_CALIBRATION -> PLAYBACK
            else -> null
        }

    val titleRes: Int
        get() = when (this) {
            LOOK_AND_FEEL -> R.string.settings_look_and_feel
            PLAYBACK -> R.string.settings_playback
            AUDIO -> R.string.settings_audio
            PLAYER -> R.string.settings_player
            PROFILES -> R.string.settings_profiles_page
            LIBRARY -> R.string.settings_library
            WATCH_HISTORY -> R.string.settings_watch_history
            TORRENTS -> R.string.settings_torrents
            UPDATES -> R.string.update_settings_title
            CRASH_LOGS -> R.string.crash_log_title
            ABOUT -> R.string.settings_about
            PLAYER_LOOK -> R.string.settings_player_look_page
            GESTURES -> R.string.settings_player_gestures_page
            SCREEN_CALIBRATION -> R.string.calibration_title
            CUSTOM_THEMES -> R.string.custom_themes_title
            LIQUID_GLASS -> R.string.glass_title
            SUPPORT -> R.string.settings_support_title
        }
}

fun settingsDepth(page: SettingsPage?): Int = when {
    page == null -> 0
    page.parent == null -> 1
    else -> 2
}

@Composable
fun SettingsScreen(onOpenPage: (SettingsPage) -> Unit, modifier: Modifier = Modifier) {
    val hardware = rememberBooleanPref(LuckyPrefs.HARDWARE_DECODING, true)
    val renderer = rememberStringPref(LuckyPrefs.RENDERER, RendererPreference.OPENGL.name)
    val resume = rememberBooleanPref(LuckyPrefs.RESUME_PLAYBACK, true)
    val history = rememberBooleanPref(LuckyPrefs.WATCH_HISTORY_ENABLED, true)
    val queryState = rememberTextFieldState()
    val query = queryState.text.toString()
    val searchEngine = rememberSettingsSearchEngine()
    val searchResult = remember(searchEngine, query) { searchEngine.search(query) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val openHit: (SettingsHit) -> Unit = { hit ->
        keyboard?.hide()
        focusManager.clearFocus()
        if (hit.sectionKey.isNotEmpty()) SettingsSpotlight.request(hit.page.name, hit.title, hit.sectionKey)
        queryState.clearText()
        onOpenPage(hit.page)
    }
    SubPage(title = stringResource(R.string.settings_title), onBack = null, modifier = modifier) {
        item(key = "settings_search") {
            SettingsSearchField(
                state = queryState,
                onSubmit = {
                    val top = searchResult.hits.firstOrNull()
                    if (top != null) openHit(top) else keyboard?.hide()
                }
            )
        }
        if (query.isNotBlank()) {
            item(key = "settings_search_results") {
                SettingsSearchResults(result = searchResult, onOpen = openHit)
            }
        } else {
            item(key = "settings_support") {
                SupportCard(onClick = { onOpenPage(SettingsPage.SUPPORT) })
            }
            section(key = "settings_main", title = null) {
                SettingsRow(
                    icon = Icons.Rounded.Palette,
                    title = stringResource(R.string.settings_look_and_feel),
                    subtitle = stringResource(R.string.settings_look_and_feel_summary),
                    onClick = { onOpenPage(SettingsPage.LOOK_AND_FEEL) }
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.PlayCircle,
                    title = stringResource(R.string.settings_playback),
                    subtitle = listOf(
                        stringResource(if (hardware.value) R.string.decoder_hardware else R.string.decoder_software),
                        stringResource(rendererLabel(renderer.value)),
                        stringResource(if (resume.value) R.string.settings_playback_resume_on else R.string.settings_playback_resume_off)
                    ).joinToString(" · "),
                    onClick = { onOpenPage(SettingsPage.PLAYBACK) }
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.GraphicEq,
                    title = stringResource(R.string.settings_audio),
                    subtitle = stringResource(R.string.settings_audio_summary),
                    onClick = { onOpenPage(SettingsPage.AUDIO) }
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.SmartDisplay,
                    title = stringResource(R.string.settings_player),
                    subtitle = stringResource(R.string.settings_player_summary),
                    onClick = { onOpenPage(SettingsPage.PLAYER) }
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.SettingsSuggest,
                    title = stringResource(R.string.settings_profiles_page),
                    subtitle = stringResource(R.string.settings_profiles_summary),
                    onClick = { onOpenPage(SettingsPage.PROFILES) }
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.VideoLibrary,
                    title = stringResource(R.string.settings_library),
                    subtitle = stringResource(R.string.settings_library_summary),
                    onClick = { onOpenPage(SettingsPage.LIBRARY) }
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.History,
                    title = stringResource(R.string.settings_watch_history),
                    subtitle = stringResource(if (history.value) R.string.settings_watch_history_on else R.string.settings_watch_history_off),
                    onClick = { onOpenPage(SettingsPage.WATCH_HISTORY) }
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.DeviceHub,
                    title = stringResource(R.string.settings_torrents),
                    subtitle = stringResource(R.string.settings_torrents_summary),
                    onClick = { onOpenPage(SettingsPage.TORRENTS) }
                )
            }
            section(key = "settings_more", title = null) {
                if (UpdateChecker.supported) {
                    SettingsRow(
                        icon = Icons.Rounded.SystemUpdate,
                        title = stringResource(R.string.update_settings_title),
                        subtitle = stringResource(R.string.update_settings_summary),
                        onClick = { onOpenPage(SettingsPage.UPDATES) }
                    )
                    RowDivider()
                }
                SettingsRow(
                    icon = Icons.Rounded.BugReport,
                    title = stringResource(R.string.crash_log_title),
                    subtitle = stringResource(R.string.crash_log_summary),
                    onClick = { onOpenPage(SettingsPage.CRASH_LOGS) }
                )
                RowDivider()
                SettingsRow(
                    icon = Icons.Rounded.Info,
                    title = stringResource(R.string.settings_about),
                    subtitle = stringResource(R.string.settings_about_summary, BuildConfig.VERSION_NAME),
                    onClick = { onOpenPage(SettingsPage.ABOUT) }
                )
            }
        }
    }
}

@Composable
fun SettingsPageScreen(
    page: SettingsPage,
    onBack: () -> Unit,
    onOpenPage: (SettingsPage) -> Unit,
    onManageFolders: () -> Unit,
    modifier: Modifier = Modifier
) {
    CompositionLocalProvider(LocalSettingsPage provides page.name) {
        SettingsPageContent(page, onBack, onOpenPage, onManageFolders, modifier)
    }
}

@Composable
private fun SettingsPageContent(
    page: SettingsPage,
    onBack: () -> Unit,
    onOpenPage: (SettingsPage) -> Unit,
    onManageFolders: () -> Unit,
    modifier: Modifier
) {
    when (page) {
        SettingsPage.LOOK_AND_FEEL -> LookAndFeelSettings(
            onBack = onBack,
            onOpenCustomThemes = { onOpenPage(SettingsPage.CUSTOM_THEMES) },
            onOpenGlass = { onOpenPage(SettingsPage.LIQUID_GLASS) },
            modifier = modifier
        )
        SettingsPage.CUSTOM_THEMES -> CustomThemesSettings(onBack = onBack, modifier = modifier)
        SettingsPage.LIQUID_GLASS -> LiquidGlassSettings(onBack = onBack, modifier = modifier)
        SettingsPage.PLAYBACK -> PlaybackSettings(
            onBack = onBack,
            onOpenCalibration = { onOpenPage(SettingsPage.SCREEN_CALIBRATION) },
            modifier = modifier
        )
        SettingsPage.SCREEN_CALIBRATION -> ScreenCalibrationSettings(onBack = onBack, modifier = modifier)
        SettingsPage.AUDIO -> AudioSettings(onBack = onBack, modifier = modifier)
        SettingsPage.PLAYER -> PlayerSettings(
            onBack = onBack,
            onOpenLook = { onOpenPage(SettingsPage.PLAYER_LOOK) },
            onOpenGestures = { onOpenPage(SettingsPage.GESTURES) },
            modifier = modifier
        )
        SettingsPage.PROFILES -> ProfilesSettings(onBack = onBack, modifier = modifier)
        SettingsPage.PLAYER_LOOK -> PlayerLookSettings(onBack = onBack, modifier = modifier)
        SettingsPage.GESTURES -> GesturesSettings(onBack = onBack, modifier = modifier)
        SettingsPage.LIBRARY -> LibrarySettings(onBack = onBack, onManageFolders = onManageFolders, modifier = modifier)
        SettingsPage.WATCH_HISTORY -> WatchHistorySettings(onBack = onBack, modifier = modifier)
        SettingsPage.TORRENTS -> TorrentSettings(onBack = onBack, modifier = modifier)
        SettingsPage.UPDATES -> UpdateSettings(onBack = onBack, modifier = modifier)
        SettingsPage.CRASH_LOGS -> CrashLogSettings(onBack = onBack, modifier = modifier)
        SettingsPage.ABOUT -> AboutSettings(onBack = onBack, modifier = modifier)
        SettingsPage.SUPPORT -> SupportSettings(onBack = onBack, modifier = modifier)
    }
}

internal fun rendererLabel(value: String): Int = when (RendererPreference.parse(value)) {
    RendererPreference.VULKAN -> R.string.renderer_vulkan
    RendererPreference.OPENGL -> R.string.renderer_opengl
}
