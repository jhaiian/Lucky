package com.jhaiian.lucky.ui.settings

import androidx.annotation.StringRes
import com.jhaiian.lucky.R
import com.jhaiian.lucky.ui.glass.GlassLevel
import com.jhaiian.lucky.ui.glass.GlassLook
import com.jhaiian.lucky.ui.glass.GlassSupport
import com.jhaiian.lucky.ui.glass.GlassSurface
import com.jhaiian.lucky.ui.player.QuickButton
import com.jhaiian.lucky.ui.player.TopButton

class SettingsEntry(
    @StringRes val titleRes: Int,
    @StringRes val subtitleRes: Int,
    val page: SettingsPage,
    val sectionKey: String,
    @StringRes val sectionRes: Int
)

private class SectionScope(
    private val page: SettingsPage,
    private val key: String,
    @StringRes private val sectionRes: Int,
    private val out: MutableList<SettingsEntry>
) {
    fun row(@StringRes title: Int, @StringRes subtitle: Int = 0) {
        out += SettingsEntry(title, subtitle, page, key, sectionRes)
    }
}

private fun MutableList<SettingsEntry>.page(page: SettingsPage, @StringRes summary: Int = 0) {
    add(SettingsEntry(page.titleRes, summary, page, "", 0))
}

private fun MutableList<SettingsEntry>.section(
    page: SettingsPage,
    key: String,
    @StringRes title: Int = 0,
    @StringRes note: Int = 0,
    rows: SectionScope.() -> Unit = {}
) {
    if (title != 0) add(SettingsEntry(title, note, page, key, 0))
    SectionScope(page, key, title, this).rows()
}

val SettingsIndex: List<SettingsEntry> = buildList {
    page(SettingsPage.LOOK_AND_FEEL, R.string.settings_look_and_feel_summary)
    page(SettingsPage.PLAYBACK)
    page(SettingsPage.AUDIO, R.string.settings_audio_summary)
    page(SettingsPage.PLAYER, R.string.settings_player_summary)
    page(SettingsPage.PROFILES, R.string.settings_profiles_summary)
    page(SettingsPage.LIBRARY, R.string.settings_library_summary)
    page(SettingsPage.WATCH_HISTORY)
    page(SettingsPage.TORRENTS, R.string.settings_torrents_summary)
    page(SettingsPage.UPDATES, R.string.update_settings_summary)
    page(SettingsPage.CRASH_LOGS, R.string.crash_log_summary)
    page(SettingsPage.ABOUT, R.string.settings_about_summary)
    page(SettingsPage.PLAYER_LOOK)
    page(SettingsPage.GESTURES, R.string.settings_player_gestures_page_summary)
    page(SettingsPage.SCREEN_CALIBRATION)
    page(SettingsPage.CUSTOM_THEMES, R.string.custom_themes_row_summary)
    page(SettingsPage.LIQUID_GLASS, R.string.glass_enable_summary)
    page(SettingsPage.SUPPORT, R.string.settings_support_summary)

    section(SettingsPage.LOOK_AND_FEEL, "look_theme", R.string.settings_section_theme)
    section(SettingsPage.LOOK_AND_FEEL, "look_colors", R.string.settings_section_colors) {
        row(R.string.settings_accent)
        row(R.string.settings_surface)
    }
    section(SettingsPage.CUSTOM_THEMES, "custom_create") {
        row(R.string.custom_theme_create, R.string.custom_theme_create_hint)
    }
    section(SettingsPage.LOOK_AND_FEEL, "look_language", R.string.settings_section_language) {
        row(R.string.settings_language)
    }
    section(SettingsPage.LOOK_AND_FEEL, "look_launcher_icon", R.string.settings_section_launcher_icon, R.string.settings_launcher_icon_note)
    section(SettingsPage.LOOK_AND_FEEL, "look_bars", R.string.settings_section_system_bars) {
        row(R.string.settings_hide_status_bar, R.string.settings_hide_status_bar_summary)
        row(R.string.settings_hide_navigation_bar, R.string.settings_hide_navigation_bar_summary)
    }

    section(SettingsPage.PLAYBACK, "playback_decoding", R.string.settings_section_decoding, R.string.settings_decoding_note) {
        row(R.string.settings_software_fallback)
    }
    section(SettingsPage.PLAYBACK, "playback_deinterlace", R.string.settings_deinterlace, R.string.settings_deinterlace_note)
    section(SettingsPage.PLAYBACK, "playback_rendering", R.string.settings_section_rendering, R.string.settings_rendering_note)
    section(SettingsPage.PLAYBACK, "playback_scaling", R.string.settings_section_scaling) {
        row(R.string.settings_upscaling, R.string.settings_upscaling_note)
        row(R.string.settings_downscaling, R.string.settings_downscaling_note)
    }
    section(SettingsPage.PLAYBACK, "playback_antiring", R.string.settings_antiring, R.string.settings_antiring_note)
    section(SettingsPage.PLAYBACK, "playback_performance", R.string.settings_section_performance) {
        row(R.string.settings_auto_quality, R.string.settings_auto_quality_summary)
        row(R.string.settings_fast_decode, R.string.settings_fast_decode_summary)
        row(R.string.settings_reset_learned, R.string.settings_reset_learned_summary)
    }
    section(SettingsPage.PLAYBACK, "playback_motion", R.string.settings_section_motion, R.string.settings_motion_note) {
        row(R.string.motion_section)
        row(R.string.motion_quality)
        row(R.string.motion_target)
        row(R.string.motion_anime, R.string.motion_anime_summary)
        row(R.string.motion_low_fps, R.string.motion_low_fps_summary)
        row(R.string.motion_battery, R.string.motion_battery_summary)
        row(R.string.motion_heat, R.string.motion_heat_summary)
        row(R.string.settings_match_refresh)
    }
    section(SettingsPage.PLAYBACK, "playback_hdr", R.string.settings_hdr_color, R.string.settings_hdr_color_note) {
        row(R.string.settings_adaptive_tone_mapping, R.string.settings_adaptive_tone_mapping_summary)
        row(R.string.settings_tone_style)
        row(R.string.settings_sdr_boost)
        row(R.string.settings_sdr_lift)
        row(R.string.settings_hdr_lift)
        row(R.string.settings_wide_color)
        row(R.string.settings_hdr_boost, R.string.settings_hdr_boost_summary)
    }
    section(SettingsPage.PLAYBACK, "playback_behavior") {
        row(R.string.settings_resume, R.string.settings_resume_summary)
        row(R.string.settings_auto_subtitles, R.string.settings_auto_subtitles_summary)
        row(R.string.settings_auto_black_bars, R.string.settings_auto_black_bars_summary)
        row(R.string.settings_double_tap)
        row(R.string.settings_audio_language)
    }

    section(SettingsPage.AUDIO, "audio_sound", R.string.settings_section_sound, R.string.settings_audio_note) {
        row(R.string.equalizer)
        row(R.string.audio_night, R.string.audio_night_summary)
        row(R.string.audio_dialogue, R.string.audio_dialogue_summary)
    }
    section(SettingsPage.AUDIO, "audio_normalize", R.string.audio_normalize, R.string.audio_normalize_summary)
    section(SettingsPage.AUDIO, "audio_channels", R.string.audio_channel_mode) {
        row(R.string.audio_balance)
    }
    section(SettingsPage.AUDIO, "audio_output", R.string.audio_output, R.string.audio_output_note)
    section(SettingsPage.AUDIO, "audio_passthrough", R.string.audio_passthrough_section, R.string.audio_passthrough_note) {
        row(R.string.audio_passthrough, R.string.audio_passthrough_summary)
    }

    section(SettingsPage.PLAYER, "player_display", R.string.settings_player_display) {
        row(R.string.settings_player_default_fit)
        row(R.string.settings_player_orientation)
    }
    section(SettingsPage.GESTURES, "gestures_touch", R.string.gestures_section_touch, R.string.gestures_section_touch_note) {
        row(R.string.control_double_tap_left)
        row(R.string.control_double_tap_center)
        row(R.string.control_double_tap_right)
        row(R.string.control_long_press)
        row(R.string.control_two_finger_tap)
    }
    section(SettingsPage.GESTURES, "gestures_swipes", R.string.gestures_section_swipes, R.string.settings_player_gestures_note) {
        row(R.string.settings_player_swipe_seek, R.string.settings_player_swipe_seek_summary)
        row(R.string.settings_player_swipe_brightness)
        row(R.string.settings_player_swipe_volume)
        row(R.string.settings_player_swap_sides, R.string.settings_player_swap_sides_summary)
        row(R.string.settings_player_pinch_zoom, R.string.settings_player_pinch_zoom_summary)
        row(R.string.settings_player_hold_speed)
    }
    section(SettingsPage.GESTURES, "gestures_volume_keys", R.string.gestures_section_volume_keys, R.string.gestures_section_volume_keys_note) {
        row(R.string.control_volume_up_key)
        row(R.string.control_volume_down_key)
    }
    section(SettingsPage.GESTURES, "gestures_keyboard", R.string.gestures_section_keyboard, R.string.gestures_section_keyboard_note) {
        row(R.string.keys_add)
        row(R.string.keys_reset)
    }
    section(SettingsPage.PLAYER, "player_controls", R.string.settings_player_controls) {
        row(R.string.settings_player_controls_timeout)
        row(R.string.settings_player_seek_buttons, R.string.settings_player_seek_buttons_summary)
        row(R.string.settings_player_show_remaining, R.string.settings_player_show_remaining_summary)
        row(R.string.settings_player_show_clock, R.string.settings_player_show_clock_summary)
    }
    section(SettingsPage.PLAYER, "player_buttons", R.string.settings_player_quick_buttons, R.string.settings_player_quick_buttons_order_note) {
        QuickButton.entries.forEach { row(it.labelRes) }
    }
    section(SettingsPage.PLAYER, "player_top_buttons", R.string.settings_player_top_buttons, R.string.settings_player_top_buttons_note) {
        TopButton.entries.forEach { row(it.labelRes) }
    }
    section(SettingsPage.PLAYER, "player_subtitles", R.string.settings_player_subtitles) {
        row(R.string.settings_player_subtitle_system, R.string.settings_player_subtitle_system_summary)
        row(R.string.settings_player_subtitle_libass, R.string.settings_player_subtitle_libass_summary)
        row(R.string.settings_player_subtitle_font)
        row(R.string.settings_player_subtitle_size)
        row(R.string.settings_player_subtitle_color)
        row(R.string.settings_player_subtitle_edge)
        row(R.string.settings_player_subtitle_edge_strength)
        row(R.string.settings_player_subtitle_box_color)
        row(R.string.settings_player_subtitle_box_opacity)
        row(R.string.settings_player_subtitle_bold)
        row(R.string.settings_player_subtitle_line_spacing)
        row(R.string.settings_player_subtitle_dark_dim, R.string.settings_player_subtitle_dark_dim_summary)
        row(R.string.settings_player_subtitle_dark_dim_strength)
        row(R.string.settings_player_subtitle_position)
    }
    section(SettingsPage.PLAYER, "player_skip", R.string.settings_player_skip) {
        row(R.string.settings_player_find_intros, R.string.settings_player_find_intros_summary)
        row(R.string.settings_player_auto_skip_intros, R.string.settings_player_auto_skip_intros_summary)
    }
    section(SettingsPage.PLAYER, "player_behavior", R.string.settings_player_behavior) {
        row(R.string.settings_player_autoplay_next, R.string.settings_player_autoplay_next_summary)
        row(R.string.player_button_repeat)
        row(R.string.settings_player_auto_pip, R.string.settings_player_auto_pip_summary)
        row(R.string.settings_player_background_play, R.string.settings_player_background_play_summary)
        row(R.string.settings_player_remember_brightness, R.string.settings_player_remember_brightness_summary)
        row(R.string.settings_player_remember_speed, R.string.settings_player_remember_speed_summary)
        row(R.string.settings_player_remember_volume, R.string.settings_player_remember_volume_summary)
    }

    section(SettingsPage.PLAYER_LOOK, "look_layout", R.string.settings_player_layout_section) {
        row(R.string.settings_player_layout)
        row(R.string.settings_player_controls_size)
        row(R.string.settings_player_controls_motion)
    }
    section(SettingsPage.PLAYER_LOOK, "look_buttons", R.string.settings_player_buttons_section) {
        row(R.string.settings_player_button_style)
        row(R.string.settings_player_play_shape)
        row(R.string.settings_player_accent_glow, R.string.settings_player_accent_glow_summary)
    }
    section(SettingsPage.PLAYER_LOOK, "look_seek", R.string.settings_player_seek_style) {
        row(R.string.settings_player_time_layout)
    }
    section(SettingsPage.PLAYER_LOOK, "look_colors", R.string.settings_player_colors_section, R.string.settings_player_accent_color_hint) {
        row(R.string.settings_player_icon_color)
        row(R.string.settings_player_accent_color)
    }
    section(SettingsPage.PLAYER_LOOK, "look_shade", R.string.settings_player_shade_section, R.string.settings_player_shade_note)
    section(SettingsPage.PLAYER_LOOK, "look_reset") {
        row(R.string.settings_player_look_reset, R.string.settings_player_look_reset_summary)
    }

    section(SettingsPage.LIBRARY, "library_folders", R.string.settings_section_folders) {
        row(R.string.settings_manage_folders, R.string.settings_manage_folders_summary)
    }
    section(SettingsPage.LIBRARY, "library_thumbnails", R.string.settings_section_thumbnails, R.string.settings_corners_note)
    section(SettingsPage.LIBRARY, "library_details", R.string.settings_section_details) {
        row(R.string.settings_show_duration, R.string.settings_show_duration_summary)
        row(R.string.settings_show_badges, R.string.settings_show_badges_summary)
    }
    section(SettingsPage.LIBRARY, "library_home", R.string.settings_section_home) {
        row(R.string.settings_home_continue, R.string.settings_home_continue_summary)
        row(R.string.settings_home_recent, R.string.settings_home_recent_summary)
    }
    section(SettingsPage.LIBRARY, "library_scrolling", R.string.settings_section_scrolling) {
        row(R.string.settings_scrollbar, R.string.settings_scrollbar_summary)
        row(R.string.settings_alphabet_index, R.string.settings_alphabet_index_summary)
    }

    section(SettingsPage.PROFILES, "profiles_create", note = R.string.profiles_intro) {
        row(R.string.profiles_create)
    }
    section(SettingsPage.PROFILES, "profiles_list", R.string.profiles_list_title)

    section(SettingsPage.WATCH_HISTORY, "history_main", note = R.string.settings_history_note) {
        row(R.string.settings_remember_progress, R.string.settings_remember_progress_summary)
        row(R.string.settings_clear_history)
    }

    section(SettingsPage.TORRENTS, "torrents_main", note = R.string.settings_torrents_note) {
        row(R.string.torrent_mobile_always, R.string.torrent_mobile_always_summary)
        row(R.string.torrent_vpn_only_title, R.string.torrent_vpn_only_summary)
    }

    section(SettingsPage.UPDATES, "update_main", R.string.update_section_updates) {
        row(R.string.update_check_on_launch_title, R.string.update_check_on_launch_summary)
        row(R.string.update_skip_metered_title, R.string.update_skip_metered_summary)
        row(R.string.update_check_now_title, R.string.update_check_now_summary)
        row(R.string.update_changelog_title, R.string.update_changelog_summary)
    }
    section(SettingsPage.UPDATES, "update_channel", R.string.update_section_channel) {
        row(R.string.update_beta_title, R.string.update_beta_summary)
    }

    section(SettingsPage.SUPPORT, "support_donate", R.string.settings_support_section_donate) {
        row(R.string.settings_support_patreon)
        row(R.string.settings_support_kofi)
        row(R.string.settings_support_bmc)
        row(R.string.settings_support_paypal)
        row(R.string.settings_support_instapay, R.string.settings_support_instapay_summary)
    }

    section(SettingsPage.ABOUT, "about_version", R.string.settings_about_section_version)
    section(SettingsPage.ABOUT, "about_engine", R.string.engine_section_title)
    section(SettingsPage.ABOUT, "about_backup", R.string.settings_backup_section) {
        row(R.string.backup_export, R.string.backup_export_summary)
        row(R.string.backup_import, R.string.backup_import_summary)
    }
    section(SettingsPage.ABOUT, "about_license", R.string.settings_about_section_license) {
        row(R.string.settings_about_license_link, R.string.settings_about_license_link_summary)
    }
    section(SettingsPage.ABOUT, "about_community", R.string.settings_about_section_community) {
        row(R.string.settings_about_community_discord)
        row(R.string.settings_about_community_reddit)
    }
    section(SettingsPage.ABOUT, "about_more_apps", R.string.settings_about_section_more_apps)
    section(SettingsPage.ABOUT, "about_libraries", R.string.settings_about_section_libraries)
}

internal fun liquidGlassIndex(look: GlassLook): List<SettingsEntry> = buildList {
    section(SettingsPage.LIQUID_GLASS, "glass_main") {
        row(R.string.glass_enable_title, R.string.glass_enable_summary)
    }
    if (!look.enabled) return@buildList
    section(SettingsPage.LIQUID_GLASS, "glass_level", R.string.glass_section_level) {
        GlassLevel.entries.filter { it.supported }.forEach { row(it.labelRes, it.summaryRes) }
    }
    section(SettingsPage.LIQUID_GLASS, "glass_finish", R.string.glass_section_finish, R.string.glass_finish_hint) {
        if (GlassSupport.blur) row(R.string.glass_blur_title)
        row(R.string.glass_tint_title)
        row(R.string.glass_highlight_title)
        row(R.string.glass_shadow_title)
        if (look.isLiquid) {
            row(R.string.glass_refraction_title)
            row(R.string.glass_depth_title, R.string.glass_depth_summary)
            row(R.string.glass_fringe_title, R.string.glass_fringe_summary)
        }
    }
    section(SettingsPage.LIQUID_GLASS, "glass_surfaces", R.string.glass_section_surfaces) {
        GlassSurface.entries.forEach { row(it.labelRes, it.summaryRes) }
    }
    section(SettingsPage.LIQUID_GLASS, "glass_background", R.string.glass_section_background, R.string.glass_ambient_hint) {
        row(R.string.glass_ambient_title, R.string.glass_ambient_summary)
        if (look.ambient) row(R.string.glass_ambient_strength_title)
    }
    if (GlassSupport.blur) {
        section(SettingsPage.LIQUID_GLASS, "glass_power", R.string.glass_section_power, R.string.glass_saver_hint) {
            row(R.string.glass_saver_title, R.string.glass_saver_summary)
        }
    }
    section(SettingsPage.LIQUID_GLASS, "glass_reset") {
        row(R.string.glass_reset, R.string.glass_reset_summary)
    }
}
