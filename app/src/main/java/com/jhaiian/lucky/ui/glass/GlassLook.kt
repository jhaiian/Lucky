package com.jhaiian.lucky.ui.glass

import android.content.SharedPreferences
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.jhaiian.lucky.R
import com.jhaiian.lucky.data.LuckyPrefs

object GlassSupport {
    val blur: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val lens: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
}

enum class GlassLevel(val key: String, val labelRes: Int, val summaryRes: Int) {
    FROSTED("frosted", R.string.glass_level_frosted, R.string.glass_level_frosted_summary),
    GLOSSY("glossy", R.string.glass_level_glossy, R.string.glass_level_glossy_summary),
    LIQUID("liquid", R.string.glass_level_liquid, R.string.glass_level_liquid_summary);

    val supported: Boolean get() = this != LIQUID || GlassSupport.lens

    val shown: GlassLevel get() = if (supported) this else GLOSSY

    companion object {
        fun parse(value: String?) = entries.firstOrNull { it.key == value } ?: GLOSSY
    }
}

enum class GlassSurface(key: String, val default: Boolean, val labelRes: Int, val summaryRes: Int) {
    NAVIGATION("navigation", true, R.string.glass_surface_navigation, R.string.glass_surface_navigation_summary),
    TOP_BARS("top_bars", true, R.string.glass_surface_top_bars, R.string.glass_surface_top_bars_summary),
    MINI_PLAYER("mini_player", true, R.string.glass_surface_mini_player, R.string.glass_surface_mini_player_summary),
    DIALOGS("dialogs", true, R.string.glass_surface_dialogs, R.string.glass_surface_dialogs_summary),
    PLAYER_CONTROLS("player_controls", true, R.string.glass_surface_player_controls, R.string.glass_surface_player_controls_summary),
    THUMBNAILS("thumbnails", false, R.string.glass_surface_thumbnails, R.string.glass_surface_thumbnails_summary),
    LIST_CARDS("list_cards", false, R.string.glass_surface_list_cards, R.string.glass_surface_list_cards_summary),
    SETTINGS_CARDS("settings_cards", false, R.string.glass_surface_settings_cards, R.string.glass_surface_settings_cards_summary);

    val pref: String = LuckyPrefs.GLASS_ON_PREFIX + key
}

@Immutable
data class GlassLook(
    val enabled: Boolean,
    val level: GlassLevel,
    val surfaces: Set<GlassSurface>,
    val blur: Int,
    val tint: Int,
    val highlight: Int,
    val shadow: Int,
    val refraction: Int,
    val depth: Boolean,
    val fringe: Boolean,
    val ambient: Boolean,
    val ambientStrength: Int,
    val saver: Boolean
) {
    val isLiquid: Boolean get() = level.shown == GlassLevel.LIQUID

    companion object {
        const val MAX_BLUR = 40
        const val MAX_PERCENT = 100

        fun from(prefs: SharedPreferences): GlassLook {
            fun percent(key: String, default: Int) = prefs.getInt(key, default).coerceIn(0, MAX_PERCENT)
            return GlassLook(
                enabled = prefs.getBoolean(LuckyPrefs.GLASS_ENABLED, false),
                level = GlassLevel.parse(prefs.getString(LuckyPrefs.GLASS_LEVEL, null)),
                surfaces = GlassSurface.entries.filter { prefs.getBoolean(it.pref, it.default) }.toSet(),
                blur = prefs.getInt(LuckyPrefs.GLASS_BLUR, 16).coerceIn(0, MAX_BLUR),
                tint = percent(LuckyPrefs.GLASS_TINT, 45),
                highlight = percent(LuckyPrefs.GLASS_HIGHLIGHT, 60),
                shadow = percent(LuckyPrefs.GLASS_SHADOW, 35),
                refraction = percent(LuckyPrefs.GLASS_REFRACTION, 50),
                depth = prefs.getBoolean(LuckyPrefs.GLASS_DEPTH, true),
                fringe = prefs.getBoolean(LuckyPrefs.GLASS_FRINGE, false),
                ambient = prefs.getBoolean(LuckyPrefs.GLASS_AMBIENT, true),
                ambientStrength = percent(LuckyPrefs.GLASS_AMBIENT_STRENGTH, 60),
                saver = prefs.getBoolean(LuckyPrefs.GLASS_SAVER, true)
            )
        }
    }
}

@Composable
fun rememberGlassLook(): GlassLook {
    val context = LocalContext.current
    val prefs = remember(context) { LuckyPrefs.get(context) }
    var look by remember(prefs) { mutableStateOf(GlassLook.from(prefs)) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key.startsWith(LuckyPrefs.GLASS_PREFIX)) look = GlassLook.from(prefs)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        look = GlassLook.from(prefs)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return look
}
