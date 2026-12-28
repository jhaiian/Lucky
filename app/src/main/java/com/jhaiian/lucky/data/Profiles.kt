package com.jhaiian.lucky.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.jhaiian.lucky.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

enum class ProfileValueType { TEXT, WHOLE, DECIMAL, FLAG }

class ProfileKey(val pref: String, val type: ProfileValueType, val default: Any)

enum class ProfileField(val key: String, @StringRes val labelRes: Int, val keys: List<ProfileKey>) {
    SPEED(
        "speed", R.string.player_button_speed,
        listOf(ProfileKey(LuckyPrefs.PLAYER_SPEED, ProfileValueType.DECIMAL, 1f))
    ),
    FIT(
        "fit", R.string.player_section_video_size,
        listOf(ProfileKey(LuckyPrefs.PLAYER_DEFAULT_FIT, ProfileValueType.TEXT, "FIT"))
    ),
    BRIGHTNESS(
        "brightness", R.string.profile_field_brightness,
        listOf(ProfileKey(LuckyPrefs.PLAYER_BRIGHTNESS, ProfileValueType.DECIMAL, -1f))
    ),
    HDR_BOOST(
        "hdr_boost", R.string.settings_hdr_boost,
        listOf(ProfileKey(LuckyPrefs.HDR_BRIGHTNESS_BOOST, ProfileValueType.FLAG, true))
    ),
    SMOOTH_MOTION(
        "smooth_motion", R.string.settings_smooth_motion,
        listOf(ProfileKey(LuckyPrefs.SMOOTH_MOTION, ProfileValueType.TEXT, "OFF"))
    ),
    SUBTITLE_STYLE(
        "subtitle_style", R.string.profile_field_subtitle_style,
        listOf(
            ProfileKey(LuckyPrefs.SUBTITLE_COLOR, ProfileValueType.TEXT, "white"),
            ProfileKey(LuckyPrefs.SUBTITLE_EDGE, ProfileValueType.TEXT, "outline"),
            ProfileKey(LuckyPrefs.SUBTITLE_BOLD, ProfileValueType.FLAG, false),
            ProfileKey(LuckyPrefs.SUBTITLE_FONT, ProfileValueType.TEXT, SubtitleFonts.DEFAULT_KEY),
            ProfileKey(LuckyPrefs.SUBTITLE_EDGE_STRENGTH, ProfileValueType.WHOLE, 100),
            ProfileKey(LuckyPrefs.SUBTITLE_BOX_COLOR, ProfileValueType.TEXT, "black"),
            ProfileKey(LuckyPrefs.SUBTITLE_BOX_OPACITY, ProfileValueType.WHOLE, 60),
            ProfileKey(LuckyPrefs.SUBTITLE_LINE_SPACING, ProfileValueType.WHOLE, 0),
            ProfileKey(LuckyPrefs.SUBTITLE_DARK_DIM, ProfileValueType.FLAG, true),
            ProfileKey(LuckyPrefs.SUBTITLE_DARK_DIM_STRENGTH, ProfileValueType.WHOLE, 40),
            ProfileKey(LuckyPrefs.SUBTITLE_SYSTEM_STYLE, ProfileValueType.FLAG, false)
        )
    ),
    SUBTITLE_LAYOUT(
        "subtitle_layout", R.string.profile_field_subtitle_layout,
        listOf(
            ProfileKey(LuckyPrefs.SUBTITLE_SIZE, ProfileValueType.WHOLE, 100),
            ProfileKey(LuckyPrefs.SUBTITLE_POSITION, ProfileValueType.TEXT, "normal")
        )
    ),
    AUDIO_NIGHT(
        "audio_night", R.string.audio_night,
        listOf(ProfileKey(LuckyPrefs.AUDIO_NIGHT, ProfileValueType.FLAG, false))
    ),
    AUDIO_DIALOGUE(
        "audio_dialogue", R.string.audio_dialogue,
        listOf(ProfileKey(LuckyPrefs.AUDIO_DIALOGUE, ProfileValueType.FLAG, false))
    ),
    EQUALIZER(
        "equalizer", R.string.equalizer,
        listOf(
            ProfileKey(LuckyPrefs.AUDIO_EQ_PRESET, ProfileValueType.TEXT, "FLAT"),
            ProfileKey(LuckyPrefs.AUDIO_EQ_BANDS, ProfileValueType.TEXT, "")
        )
    );

    fun isIn(values: Map<String, Any>) = keys.all { it.pref in values }

    companion object {
        val allKeys: Map<String, ProfileKey> = entries.flatMap { it.keys }.associateBy { it.pref }
    }
}

data class Profile(val id: String, val name: String, val values: Map<String, Any>) {
    val fields: List<ProfileField>
        get() = ProfileField.entries.filter { it.isIn(values) }
}

class ProfileOverlay(private val base: SharedPreferences, private val values: Map<String, Any>) : SharedPreferences {
    override fun getAll(): MutableMap<String, *> = base.all.toMutableMap<String, Any?>().also { merged -> merged.putAll(values) }
    override fun getString(key: String, defValue: String?): String? = values[key] as? String ?: base.getString(key, defValue)
    override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? = base.getStringSet(key, defValues)
    override fun getInt(key: String, defValue: Int): Int = values[key] as? Int ?: base.getInt(key, defValue)
    override fun getLong(key: String, defValue: Long): Long = base.getLong(key, defValue)
    override fun getFloat(key: String, defValue: Float): Float = values[key] as? Float ?: base.getFloat(key, defValue)
    override fun getBoolean(key: String, defValue: Boolean): Boolean = values[key] as? Boolean ?: base.getBoolean(key, defValue)
    override fun contains(key: String): Boolean = key in values || base.contains(key)
    override fun edit(): SharedPreferences.Editor = base.edit()
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        base.registerOnSharedPreferenceChangeListener(listener)
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        base.unregisterOnSharedPreferenceChangeListener(listener)
}

object Profiles {
    const val MAX_PROFILES = 12
    const val MAX_NAME_LENGTH = 32
    private const val FILE_NAME = "profiles.json"
    private const val VERSION = 1

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loaded = false

    var list by mutableStateOf<List<Profile>>(emptyList())
        private set
    var folders by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    val full: Boolean
        get() = list.size >= MAX_PROFILES

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE_NAME)

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val source = file(context)
        if (!source.exists()) return
        runCatching {
            val root = JSONObject(source.readText())
            val profiles = root.optJSONArray("profiles")?.let { array ->
                (0 until array.length()).mapNotNull { index -> array.optJSONObject(index)?.let(::profileFrom) }
            }.orEmpty().distinctBy { it.id }.take(MAX_PROFILES)
            val ids = profiles.map { it.id }.toSet()
            val assigned = root.optJSONObject("folders")?.let { json ->
                json.keys().asSequence().mapNotNull { key ->
                    json.optString(key).takeIf { it in ids }?.let { key to it }
                }.toMap()
            }.orEmpty()
            list = profiles
            folders = assigned
        }.onFailure {
            Log.w("Profiles", "Could not read profiles", it)
        }
    }

    fun find(id: String?): Profile? = if (id == null) null else list.firstOrNull { it.id == id }

    fun activeId(prefs: SharedPreferences): String? =
        prefs.getString(LuckyPrefs.ACTIVE_PROFILE, null)?.takeIf { find(it) != null }

    fun setActive(prefs: SharedPreferences, id: String?) {
        prefs.edit().apply {
            if (id == null) remove(LuckyPrefs.ACTIVE_PROFILE) else putString(LuckyPrefs.ACTIVE_PROFILE, id)
        }.apply()
    }

    fun forFolder(folderId: String?): Profile? {
        var key = folderId?.takeIf { it.isNotEmpty() } ?: return null
        while (true) {
            folders[key]?.let { id -> find(id)?.let { return it } }
            val cut = key.lastIndexOf('/')
            if (cut <= 0) return null
            key = key.substring(0, cut)
        }
    }

    fun foldersOf(profileId: String): List<String> = folders.filterValues { it == profileId }.keys.toList()

    fun isNameTaken(name: String, exceptId: String? = null): Boolean {
        val wanted = name.trim().lowercase(Locale.ROOT)
        return list.any { it.id != exceptId && it.name.lowercase(Locale.ROOT) == wanted }
    }

    fun uniqueName(base: String): String {
        val trimmed = base.trim().take(MAX_NAME_LENGTH)
        if (!isNameTaken(trimmed)) return trimmed
        var index = 2
        while (true) {
            val suffix = " $index"
            val candidate = trimmed.take(MAX_NAME_LENGTH - suffix.length) + suffix
            if (!isNameTaken(candidate)) return candidate
            index++
        }
    }

    fun snapshot(source: SharedPreferences, fields: Collection<ProfileField>, live: Map<String, Any> = emptyMap()): Map<String, Any> {
        val out = LinkedHashMap<String, Any>()
        fields.forEach { field ->
            field.keys.forEach { key -> out[key.pref] = live[key.pref] ?: read(source, key) }
        }
        return out
    }

    private fun read(source: SharedPreferences, key: ProfileKey): Any = runCatching<Any> {
        when (key.type) {
            ProfileValueType.TEXT -> source.getString(key.pref, key.default as String) ?: key.default
            ProfileValueType.WHOLE -> source.getInt(key.pref, key.default as Int)
            ProfileValueType.DECIMAL -> source.getFloat(key.pref, key.default as Float)
            ProfileValueType.FLAG -> source.getBoolean(key.pref, key.default as Boolean)
        }
    }.getOrDefault(key.default)

    fun create(context: Context, name: String, values: Map<String, Any>): Profile? {
        val cleaned = name.trim().take(MAX_NAME_LENGTH)
        if (cleaned.isEmpty() || full || isNameTaken(cleaned)) return null
        val profile = Profile(UUID.randomUUID().toString(), cleaned, values)
        list = list + profile
        persist(context)
        return profile
    }

    fun update(context: Context, id: String, name: String? = null, values: Map<String, Any>? = null): Boolean {
        val current = find(id) ?: return false
        val cleaned = name?.trim()?.take(MAX_NAME_LENGTH)
        if (cleaned != null && (cleaned.isEmpty() || isNameTaken(cleaned, id))) return false
        val changed = current.copy(name = cleaned ?: current.name, values = values ?: current.values)
        list = list.map { if (it.id == id) changed else it }
        persist(context)
        return true
    }

    fun delete(context: Context, id: String) {
        list = list.filterNot { it.id == id }
        folders = folders.filterValues { it != id }
        persist(context)
    }

    fun assign(context: Context, folderId: String, profileId: String?) {
        folders = if (profileId == null) folders - folderId else folders + (folderId to profileId)
        persist(context)
    }

    fun replaceAll(context: Context, profiles: List<Profile>, assigned: Map<String, String>) {
        val kept = profiles.distinctBy { it.id }.take(MAX_PROFILES)
        val ids = kept.map { it.id }.toSet()
        list = kept
        folders = assigned.filterValues { it in ids }
        persist(context)
    }

    fun mergeIn(context: Context, incoming: List<Profile>, assigned: Map<String, String>): Int {
        val renamed = HashMap<String, String>()
        incoming.forEach { source ->
            if (full) return@forEach
            val added = source.copy(id = UUID.randomUUID().toString(), name = uniqueName(source.name))
            list = list + added
            renamed[source.id] = added.id
        }
        val fresh = assigned.mapNotNull { (folder, id) ->
            renamed[id]?.takeIf { folder !in folders }?.let { folder to it }
        }
        folders = folders + fresh
        persist(context)
        return renamed.size
    }

    fun profileJson(profile: Profile): JSONObject {
        val values = JSONObject()
        profile.values.forEach { (key, value) -> values.put(key, value) }
        return JSONObject().put("id", profile.id).put("name", profile.name).put("values", values)
    }

    fun profileFrom(json: JSONObject): Profile? {
        val id = json.optString("id").ifEmpty { return null }
        val name = json.optString("name").trim().take(MAX_NAME_LENGTH).ifEmpty { return null }
        val raw = json.optJSONObject("values") ?: return null
        val values = LinkedHashMap<String, Any>()
        ProfileField.allKeys.forEach { (pref, key) ->
            if (!raw.has(pref)) return@forEach
            val value: Any? = when (key.type) {
                ProfileValueType.TEXT -> raw.optString(pref, key.default as String)
                ProfileValueType.WHOLE -> raw.optInt(pref, key.default as Int)
                ProfileValueType.DECIMAL -> raw.optDouble(pref).takeIf { !it.isNaN() && !it.isInfinite() }?.toFloat()
                ProfileValueType.FLAG -> raw.optBoolean(pref, key.default as Boolean)
            }
            if (value != null) values[pref] = value
        }
        val complete = ProfileField.entries.filter { it.isIn(values) }.flatMap { field -> field.keys.map { it.pref } }.toSet()
        return Profile(id, name, values.filterKeys { it in complete })
    }

    private fun persist(context: Context) {
        val profiles = list
        val assigned = folders
        val target = file(context)
        scope.launch {
            synchronized(this@Profiles) {
                val array = JSONArray()
                profiles.forEach { array.put(profileJson(it)) }
                val map = JSONObject()
                assigned.forEach { (folder, id) -> map.put(folder, id) }
                val text = JSONObject().put("version", VERSION).put("profiles", array).put("folders", map).toString()
                val temp = File(target.parentFile, "$FILE_NAME.tmp")
                runCatching {
                    temp.writeText(text)
                    if (!temp.renameTo(target)) {
                        target.writeText(text)
                        temp.delete()
                    }
                }.onFailure {
                    Log.w("Profiles", "Could not save profiles", it)
                }
            }
        }
    }
}
