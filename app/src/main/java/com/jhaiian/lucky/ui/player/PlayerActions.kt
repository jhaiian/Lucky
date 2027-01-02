package com.jhaiian.lucky.ui.player

import android.content.Context
import android.content.SharedPreferences
import android.view.KeyCharacterMap
import android.view.KeyEvent
import com.jhaiian.lucky.R
import com.jhaiian.lucky.data.LuckyPrefs
import org.json.JSONObject
import java.util.Locale

enum class PlayerAction(val key: String, val labelRes: Int, val repeats: Boolean = false) {
    NONE("none", R.string.action_none),
    PLAY_PAUSE("play_pause", R.string.action_play_pause),
    SEEK_BACK("seek_back", R.string.action_seek_back, true),
    SEEK_FORWARD("seek_forward", R.string.action_seek_forward, true),
    SEEK_BACK_5("seek_back_5", R.string.action_seek_back_5, true),
    SEEK_FORWARD_5("seek_forward_5", R.string.action_seek_forward_5, true),
    SEEK_BACK_30("seek_back_30", R.string.action_seek_back_30, true),
    SEEK_FORWARD_30("seek_forward_30", R.string.action_seek_forward_30, true),
    PREVIOUS("previous", R.string.action_previous),
    NEXT("next", R.string.action_next),
    SPEED_DOWN("speed_down", R.string.action_speed_down, true),
    SPEED_UP("speed_up", R.string.action_speed_up, true),
    HOLD_SPEED("hold_speed", R.string.action_hold_speed),
    SCREENSHOT("screenshot", R.string.action_screenshot),
    SAVE_MOMENT("save_moment", R.string.player_moment_save),
    CYCLE_SUBTITLES("cycle_subtitles", R.string.action_cycle_subtitles),
    CYCLE_AUDIO("cycle_audio", R.string.action_cycle_audio),
    TOGGLE_FIT("toggle_fit", R.string.action_toggle_fit),
    TOGGLE_LOCK("toggle_lock", R.string.action_toggle_lock),
    MUTE("mute", R.string.action_mute),
    QUICK_SETTINGS("quick_settings", R.string.action_quick_settings),
    FRAME_BACK("frame_back", R.string.action_frame_back, true),
    FRAME_FORWARD("frame_forward", R.string.action_frame_forward, true),
    AB_LOOP("ab_loop", R.string.action_ab_loop),
    VOLUME_DOWN("volume_down", R.string.action_volume_down, true),
    VOLUME_UP("volume_up", R.string.action_volume_up, true);

    val holds: Boolean
        get() = this == HOLD_SPEED

    fun seekMs(stepMs: Long): Long? = when (this) {
        SEEK_BACK -> -stepMs
        SEEK_FORWARD -> stepMs
        SEEK_BACK_5 -> -5_000L
        SEEK_FORWARD_5 -> 5_000L
        SEEK_BACK_30 -> -30_000L
        SEEK_FORWARD_30 -> 30_000L
        else -> null
    }

    companion object {
        val whenLocked = setOf(TOGGLE_LOCK, MUTE, VOLUME_UP, VOLUME_DOWN)

        fun parse(value: String?, fallback: PlayerAction) = entries.firstOrNull { it.key == value } ?: fallback

        fun choices(allowHold: Boolean, allowNone: Boolean): List<PlayerAction> =
            entries.filter { (allowHold || !it.holds) && (allowNone || it != NONE) }
    }
}

enum class ControlSlot(
    val prefKey: String,
    val labelRes: Int,
    val default: PlayerAction,
    val allowHold: Boolean
) {
    DOUBLE_TAP_LEFT(LuckyPrefs.CONTROL_DOUBLE_TAP_LEFT, R.string.control_double_tap_left, PlayerAction.SEEK_BACK, false),
    DOUBLE_TAP_CENTER(LuckyPrefs.CONTROL_DOUBLE_TAP_CENTER, R.string.control_double_tap_center, PlayerAction.PLAY_PAUSE, false),
    DOUBLE_TAP_RIGHT(LuckyPrefs.CONTROL_DOUBLE_TAP_RIGHT, R.string.control_double_tap_right, PlayerAction.SEEK_FORWARD, false),
    LONG_PRESS(LuckyPrefs.CONTROL_LONG_PRESS, R.string.control_long_press, PlayerAction.HOLD_SPEED, true),
    TWO_FINGER_TAP(LuckyPrefs.CONTROL_TWO_FINGER_TAP, R.string.control_two_finger_tap, PlayerAction.PLAY_PAUSE, false),
    VOLUME_UP_KEY(LuckyPrefs.CONTROL_VOLUME_UP, R.string.control_volume_up_key, PlayerAction.VOLUME_UP, true),
    VOLUME_DOWN_KEY(LuckyPrefs.CONTROL_VOLUME_DOWN, R.string.control_volume_down_key, PlayerAction.VOLUME_DOWN, true);

    val choices: List<PlayerAction>
        get() = PlayerAction.choices(allowHold, allowNone = true)
}

data class ControlMap(
    val slots: Map<ControlSlot, PlayerAction>,
    val keys: Map<Int, PlayerAction>
) {
    fun action(slot: ControlSlot): PlayerAction = slots.getValue(slot)

    val doubleTap: Boolean
        get() = action(ControlSlot.DOUBLE_TAP_LEFT) != PlayerAction.NONE ||
            action(ControlSlot.DOUBLE_TAP_CENTER) != PlayerAction.NONE ||
            action(ControlSlot.DOUBLE_TAP_RIGHT) != PlayerAction.NONE

    companion object {
        fun from(prefs: SharedPreferences) = ControlMap(
            slots = ControlSlot.entries.associateWith { PlayerAction.parse(prefs.getString(it.prefKey, null), it.default) },
            keys = KeyBindings.read(prefs)
        )
    }
}

object KeyBindings {
    val defaults: Map<Int, PlayerAction> = linkedMapOf(
        KeyEvent.KEYCODE_SPACE to PlayerAction.PLAY_PAUSE,
        KeyEvent.KEYCODE_DPAD_LEFT to PlayerAction.SEEK_BACK,
        KeyEvent.KEYCODE_DPAD_RIGHT to PlayerAction.SEEK_FORWARD,
        KeyEvent.KEYCODE_DPAD_UP to PlayerAction.VOLUME_UP,
        KeyEvent.KEYCODE_DPAD_DOWN to PlayerAction.VOLUME_DOWN,
        KeyEvent.KEYCODE_M to PlayerAction.MUTE,
        KeyEvent.KEYCODE_F to PlayerAction.TOGGLE_FIT,
        KeyEvent.KEYCODE_S to PlayerAction.SCREENSHOT,
        KeyEvent.KEYCODE_B to PlayerAction.SAVE_MOMENT,
        KeyEvent.KEYCODE_LEFT_BRACKET to PlayerAction.SPEED_DOWN,
        KeyEvent.KEYCODE_RIGHT_BRACKET to PlayerAction.SPEED_UP,
        KeyEvent.KEYCODE_COMMA to PlayerAction.FRAME_BACK,
        KeyEvent.KEYCODE_PERIOD to PlayerAction.FRAME_FORWARD,
        KeyEvent.KEYCODE_N to PlayerAction.NEXT,
        KeyEvent.KEYCODE_P to PlayerAction.PREVIOUS,
        KeyEvent.KEYCODE_C to PlayerAction.CYCLE_SUBTITLES
    )

    private val mediaKeys = setOf(
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        KeyEvent.KEYCODE_MEDIA_STOP,
        KeyEvent.KEYCODE_MEDIA_NEXT,
        KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        KeyEvent.KEYCODE_MEDIA_REWIND,
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
        KeyEvent.KEYCODE_MEDIA_PLAY,
        KeyEvent.KEYCODE_MEDIA_PAUSE,
        KeyEvent.KEYCODE_MEDIA_CLOSE,
        KeyEvent.KEYCODE_MEDIA_EJECT,
        KeyEvent.KEYCODE_MEDIA_RECORD
    )

    fun bindable(code: Int): Boolean = code != KeyEvent.KEYCODE_UNKNOWN &&
        code != KeyEvent.KEYCODE_BACK &&
        code != KeyEvent.KEYCODE_HOME &&
        code != KeyEvent.KEYCODE_POWER &&
        code != KeyEvent.KEYCODE_APP_SWITCH &&
        code != KeyEvent.KEYCODE_HEADSETHOOK &&
        code != KeyEvent.KEYCODE_VOLUME_UP &&
        code != KeyEvent.KEYCODE_VOLUME_DOWN &&
        code != KeyEvent.KEYCODE_VOLUME_MUTE &&
        code !in mediaKeys &&
        !KeyEvent.isModifierKey(code)

    fun read(prefs: SharedPreferences): Map<Int, PlayerAction> {
        val raw = prefs.getString(LuckyPrefs.CONTROL_KEYS, null) ?: return defaults
        val stored = runCatching { JSONObject(raw) }.getOrNull() ?: return defaults
        return buildMap {
            stored.keys().forEach { name ->
                val code = name.toIntOrNull() ?: return@forEach
                val action = PlayerAction.parse(stored.optString(name), PlayerAction.NONE)
                if (action != PlayerAction.NONE && bindable(code)) put(code, action)
            }
        }
    }

    fun write(editor: SharedPreferences.Editor, keys: Map<Int, PlayerAction>) {
        val stored = JSONObject()
        keys.forEach { (code, action) -> stored.put(code.toString(), action.key) }
        editor.putString(LuckyPrefs.CONTROL_KEYS, stored.toString())
    }

    fun label(context: Context, code: Int): String {
        val special = when (code) {
            KeyEvent.KEYCODE_SPACE -> context.getString(R.string.key_space)
            KeyEvent.KEYCODE_DPAD_LEFT -> "←"
            KeyEvent.KEYCODE_DPAD_RIGHT -> "→"
            KeyEvent.KEYCODE_DPAD_UP -> "↑"
            KeyEvent.KEYCODE_DPAD_DOWN -> "↓"
            else -> null
        }
        if (special != null) return special
        val printable = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getDisplayLabel(code)
        if (printable.code != 0 && !printable.isWhitespace()) return printable.toString().uppercase(Locale.getDefault())
        return KeyEvent.keyCodeToString(code)
            .removePrefix("KEYCODE_")
            .lowercase(Locale.ROOT)
            .replace('_', ' ')
            .replaceFirstChar { it.uppercase() }
    }
}

fun migrateLegacyDoubleTap(prefs: SharedPreferences) {
    val legacy = prefs.getString(LuckyPrefs.PLAYER_DOUBLE_TAP, null) ?: return
    val editor = prefs.edit().remove(LuckyPrefs.PLAYER_DOUBLE_TAP)
    val replacement = when (legacy) {
        "play_pause" -> PlayerAction.PLAY_PAUSE
        "off" -> PlayerAction.NONE
        else -> null
    }
    if (replacement != null) {
        editor.putString(LuckyPrefs.CONTROL_DOUBLE_TAP_LEFT, replacement.key)
        editor.putString(LuckyPrefs.CONTROL_DOUBLE_TAP_CENTER, replacement.key)
        editor.putString(LuckyPrefs.CONTROL_DOUBLE_TAP_RIGHT, replacement.key)
    }
    editor.apply()
}
