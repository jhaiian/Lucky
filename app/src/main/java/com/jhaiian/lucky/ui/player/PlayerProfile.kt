package com.jhaiian.lucky.ui.player

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jhaiian.lucky.data.LibraryStore
import com.jhaiian.lucky.data.LuckyPrefs
import com.jhaiian.lucky.data.Profile
import com.jhaiian.lucky.data.Profiles

class ProfileSession(private val prefs: SharedPreferences, initialId: String?) {
    var profileId by mutableStateOf(initialId)
        private set

    private val tweaks = mutableStateMapOf<String, Any>()

    val profile: Profile?
        get() = Profiles.find(profileId)

    val values: Map<String, Any>
        get() {
            val base = profile?.values ?: return emptyMap()
            return if (tweaks.isEmpty()) base else base + tweaks
        }

    fun select(id: String?) {
        tweaks.clear()
        profileId = id
    }

    fun clearTweaks() {
        tweaks.clear()
    }

    fun set(key: String, value: Any) {
        if (profile?.values?.containsKey(key) == true) {
            tweaks[key] = value
            return
        }
        val editor = prefs.edit()
        when (value) {
            is String -> editor.putString(key, value)
            is Int -> editor.putInt(key, value)
            is Float -> editor.putFloat(key, value)
            is Boolean -> editor.putBoolean(key, value)
        }
        editor.apply()
    }

    fun saveEqualizer(equalizer: Equalizer) {
        set(LuckyPrefs.AUDIO_EQ_PRESET, equalizer.preset.name)
        set(LuckyPrefs.AUDIO_EQ_BANDS, equalizer.bands.joinToString(",") { it.toString() })
    }

    fun saveSubtitleLook(look: SubtitleLook) {
        set(LuckyPrefs.SUBTITLE_SIZE, look.sizePercent)
        set(LuckyPrefs.SUBTITLE_COLOR, look.color.key)
        set(LuckyPrefs.SUBTITLE_EDGE, look.edge.key)
        set(LuckyPrefs.SUBTITLE_BOLD, look.bold)
        set(LuckyPrefs.SUBTITLE_POSITION, look.position.key)
        set(LuckyPrefs.SUBTITLE_SYSTEM_STYLE, look.followSystem)
        set(LuckyPrefs.SUBTITLE_FONT, look.fontKey)
        set(LuckyPrefs.SUBTITLE_EDGE_STRENGTH, look.edgeStrength)
        set(LuckyPrefs.SUBTITLE_BOX_COLOR, look.boxColor.key)
        set(LuckyPrefs.SUBTITLE_BOX_OPACITY, look.boxOpacity)
        set(LuckyPrefs.SUBTITLE_LINE_SPACING, look.lineSpacing)
        set(LuckyPrefs.SUBTITLE_DARK_DIM, look.darkDim)
        set(LuckyPrefs.SUBTITLE_DARK_DIM_STRENGTH, look.darkDimStrength)
    }
}

fun folderProfileFor(videoUri: String): Profile? =
    Profiles.forFolder(LibraryStore.videos.firstOrNull { it.uri == videoUri }?.folderId)

fun initialProfileId(prefs: SharedPreferences, videoUri: String): String? =
    folderProfileFor(videoUri)?.id ?: Profiles.activeId(prefs)
