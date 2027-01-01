package com.jhaiian.lucky.data

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import com.jhaiian.lucky.BuildConfig
import com.jhaiian.lucky.customtheme.CUSTOM_THEMES_PREF
import com.jhaiian.lucky.customtheme.CUSTOM_THEME_REVISION_PREF
import com.jhaiian.lucky.customtheme.CustomTheme
import com.jhaiian.lucky.customtheme.CustomThemeRepository
import com.jhaiian.lucky.customtheme.customThemeId
import com.jhaiian.lucky.customtheme.isCustomAccent
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream

object SettingsBackup {
    const val FILE_NAME = "lucky-settings.json"
    const val MIME_TYPE = "application/json"
    const val VERSION = 1

    private const val FORMAT = "lucky-settings"
    private const val MAX_BYTES = 2L * 1024 * 1024
    private const val MAX_KEY_LENGTH = 96
    private const val BUFFER_BYTES = 16 * 1024

    private val keyPattern = Regex("[A-Za-z0-9_.:-]+")
    private val excludedKeys = setOf(
        LuckyPrefs.LIBRARY_FOLDERS,
        LuckyPrefs.LIBRARY_SOURCE,
        LuckyPrefs.NETWORK_STREAMS,
        LuckyPrefs.TORRENT_NOTICE_SEEN,
        LuckyPrefs.HARDWARE_DECODING,
        LuckyPrefs.SOFTWARE_FALLBACK,
        LuckyPrefs.RENDERER,
        LuckyPrefs.CALIBRATION_BLACK,
        LuckyPrefs.CALIBRATION_WHITE,
        LuckyPrefs.CALIBRATION_GAMMA,
        LuckyPrefs.PLAYER_BRIGHTNESS,
        LuckyPrefs.PLAYER_SPEED,
        LuckyPrefs.PLAYER_VOLUME,
        LuckyPrefs.ACTIVE_PROFILE,
        CUSTOM_THEMES_PREF,
        CUSTOM_THEME_REVISION_PREF
    )
    private val excludedPrefixes = listOf(LuckyPrefs.LEARNED_COST_PREFIX, LuckyPrefs.LEARNED_MOTION_PREFIX)

    enum class Mode { REPLACE, MERGE }

    enum class Failure { NOT_A_BACKUP, TOO_NEW, UNREADABLE }

    class Backup(
        val settings: Map<String, Any>,
        val themes: List<CustomTheme>,
        val profiles: List<Profile>,
        val folders: Map<String, String>,
        val activeProfile: String?
    )

    class Preview(
        val backup: Backup,
        private val settingsFonts: List<String>,
        private val profileFonts: List<String>
    ) {
        val settingCount: Int
            get() = backup.settings.size
        val themeCount: Int
            get() = backup.themes.size
        val profileCount: Int
            get() = backup.profiles.size

        fun missingFonts(mode: Mode): List<String> =
            if (mode == Mode.REPLACE) (settingsFonts + profileFonts).distinct() else profileFonts
    }

    sealed interface ReadResult {
        class Ready(val preview: Preview) : ReadResult
        class Failed(val reason: Failure) : ReadResult
    }

    fun write(context: Context, uri: Uri): Boolean = runCatching {
        val stream = checkNotNull(context.contentResolver.openOutputStream(uri, "wt"))
        stream.use { it.write(export(context).toByteArray(Charsets.UTF_8)) }
    }.isSuccess

    fun read(context: Context, uri: Uri): ReadResult {
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { readLimited(it) }
        }.getOrNull() ?: return ReadResult.Failed(Failure.UNREADABLE)
        return parse(context, text)
    }

    fun apply(context: Context, backup: Backup, mode: Mode): Int {
        Profiles.ensureLoaded(context)
        val profiles = backup.profiles.map { withAvailableFont(context, it) }
        return when (mode) {
            Mode.REPLACE -> {
                replace(context, backup, profiles)
                0
            }
            Mode.MERGE -> {
                CustomThemeRepository.mergeIn(context, backup.themes)
                profiles.size - Profiles.mergeIn(context, profiles, backup.folders)
            }
        }
    }

    private fun export(context: Context): String {
        Profiles.ensureLoaded(context)
        val prefs = LuckyPrefs.get(context)
        val bools = JSONObject()
        val ints = JSONObject()
        val longs = JSONObject()
        val floats = JSONObject()
        val strings = JSONObject()
        val sets = JSONObject()
        for ((key, value) in prefs.all) {
            if (isExcluded(key)) continue
            when (value) {
                is Boolean -> bools.put(key, value)
                is Int -> ints.put(key, value)
                is Long -> longs.put(key, value)
                is Float -> if (value.isFinite()) floats.put(key, value.toDouble())
                is String -> strings.put(key, value)
                is Set<*> -> sets.put(key, JSONArray(value.filterIsInstance<String>()))
            }
        }
        val assigned = JSONObject()
        Profiles.folders.forEach { (folder, id) -> assigned.put(folder, id) }
        val profiles = JSONObject()
            .put("list", JSONArray(Profiles.list.map { Profiles.profileJson(it) }))
            .put("folders", assigned)
        Profiles.activeId(prefs)?.let { profiles.put("active", it) }
        return JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("app", BuildConfig.VERSION_NAME)
            .put("exportedAt", System.currentTimeMillis())
            .put(
                "settings",
                JSONObject()
                    .put("bools", bools)
                    .put("ints", ints)
                    .put("longs", longs)
                    .put("floats", floats)
                    .put("strings", strings)
                    .put("sets", sets)
            )
            .put("themes", JSONArray(CustomThemeRepository.all(context).map { CustomThemeRepository.toJson(it) }))
            .put("profiles", profiles)
            .toString(2)
    }

    private fun parse(context: Context, text: String): ReadResult {
        val root = runCatching { JSONObject(text) }.getOrNull()
        if (root == null || root.optString("format") != FORMAT || root.optInt("version", 0) < 1) {
            return ReadResult.Failed(Failure.NOT_A_BACKUP)
        }
        if (root.optInt("version") > VERSION) return ReadResult.Failed(Failure.TOO_NEW)
        val settings = readSettings(root.optJSONObject("settings"))
        val themes = root.optJSONArray("themes").objects().mapNotNull { CustomThemeRepository.fromJson(it) }
        val profileRoot = root.optJSONObject("profiles")
        val profiles = profileRoot?.optJSONArray("list").objects().mapNotNull { Profiles.profileFrom(it) }
            .distinctBy { it.id }
            .take(Profiles.MAX_PROFILES)
        val ids = profiles.map { it.id }.toSet()
        val folderJson = profileRoot?.optJSONObject("folders")
        val folders = folderJson?.let { json ->
            json.keys().asSequence().mapNotNull { folder ->
                json.optString(folder).takeIf { it in ids }?.let { folder to it }
            }.toMap()
        }.orEmpty()
        val active = profileRoot?.optString("active")?.takeIf { it in ids }
        val settingsFonts = listOfNotNull(settings[LuckyPrefs.SUBTITLE_FONT] as? String)
        val profileFonts = profiles.mapNotNull { it.values[LuckyPrefs.SUBTITLE_FONT] as? String }
        return ReadResult.Ready(
            Preview(
                backup = Backup(settings, themes, profiles, folders, active),
                settingsFonts = missingFonts(context, settingsFonts),
                profileFonts = missingFonts(context, profileFonts)
            )
        )
    }

    private fun readSettings(json: JSONObject?): Map<String, Any> {
        val out = LinkedHashMap<String, Any>()
        if (json == null) return out
        fun collect(section: String, read: (JSONObject, String) -> Any?) {
            val group = json.optJSONObject(section) ?: return
            for (key in group.keys()) {
                if (key.length > MAX_KEY_LENGTH || !keyPattern.matches(key) || isExcluded(key)) continue
                read(group, key)?.let { out[key] = it }
            }
        }
        collect("bools") { group, key -> group.opt(key) as? Boolean }
        collect("ints") { group, key ->
            (group.opt(key) as? Number)?.toLong()?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
        }
        collect("longs") { group, key -> (group.opt(key) as? Number)?.toLong() }
        collect("floats") { group, key ->
            (group.opt(key) as? Number)?.toDouble()?.takeIf { it.isFinite() }?.toFloat()
        }
        collect("strings") { group, key -> group.opt(key) as? String }
        collect("sets") { group, key ->
            group.optJSONArray(key)?.let { array -> (0 until array.length()).mapNotNull { array.opt(it) as? String }.toSet() }
        }
        return out
    }

    private fun replace(context: Context, backup: Backup, profiles: List<Profile>) {
        val prefs = LuckyPrefs.get(context)
        val current = prefs.all
        val editor = prefs.edit()
        current.keys.filter { !isExcluded(it) }.forEach { editor.remove(it) }
        backup.settings.forEach { (key, value) ->
            val existing = current[key]
            if (existing != null && kind(existing) != kind(value)) return@forEach
            if (key == LuckyPrefs.SUBTITLE_FONT && !(value is String && fontAvailable(context, value))) return@forEach
            put(editor, key, value)
        }
        editor.commit()
        CustomThemeRepository.replaceAll(context, backup.themes)
        Profiles.replaceAll(context, profiles, backup.folders)
        Profiles.setActive(prefs, backup.activeProfile?.takeIf { Profiles.find(it) != null })
        val accent = prefs.getString(LuckyPrefs.ACCENT, null)
        if (accent != null && isCustomAccent(accent) && CustomThemeRepository.find(context, customThemeId(accent)) == null) {
            prefs.edit().remove(LuckyPrefs.ACCENT).commit()
        }
    }

    private fun put(editor: SharedPreferences.Editor, key: String, value: Any) {
        when (value) {
            is Boolean -> editor.putBoolean(key, value)
            is Int -> editor.putInt(key, value)
            is Long -> editor.putLong(key, value)
            is Float -> editor.putFloat(key, value)
            is String -> editor.putString(key, value)
            is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
        }
    }

    private fun kind(value: Any): Int = when (value) {
        is Boolean -> 0
        is Int -> 1
        is Long -> 2
        is Float -> 3
        is String -> 4
        else -> 5
    }

    private fun isExcluded(key: String): Boolean = key in excludedKeys || excludedPrefixes.any { key.startsWith(it) }

    private fun fontAvailable(context: Context, key: String): Boolean =
        key.isEmpty() || SubtitleFonts.find(context, key) != null

    private fun missingFonts(context: Context, keys: List<String>): List<String> =
        keys.distinct().filter { !fontAvailable(context, it) }.map { it.substringAfter(':').substringBeforeLast('.') }

    private fun withAvailableFont(context: Context, profile: Profile): Profile {
        val font = profile.values[LuckyPrefs.SUBTITLE_FONT] as? String
        if (font == null || fontAvailable(context, font)) return profile
        return profile.copy(values = profile.values + (LuckyPrefs.SUBTITLE_FONT to SubtitleFonts.DEFAULT_KEY))
    }

    private fun readLimited(source: InputStream): String? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER_BYTES)
        while (true) {
            val read = source.read(buffer)
            if (read < 0) break
            if (out.size() + read > MAX_BYTES) return null
            out.write(buffer, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
}
