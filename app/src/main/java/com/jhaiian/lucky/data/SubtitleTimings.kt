package com.jhaiian.lucky.data

import android.content.Context
import android.content.SharedPreferences
import com.jhaiian.lucky.engine.SubtitleTiming
import org.json.JSONObject

object SubtitleTimings {
    private const val FILE_NAME = "subtitle_timings"
    private const val MAX_VIDEOS = 300

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    private fun entry(store: SharedPreferences, uri: String): JSONObject? =
        store.getString(uri, null)?.let { runCatching { JSONObject(it) }.getOrNull() }

    fun get(context: Context, uri: String, subtitle: String): SubtitleTiming? {
        val saved = entry(prefs(context), uri)?.optJSONObject("subtitles")?.optJSONObject(subtitle) ?: return null
        val speed = saved.optDouble("speed")
        if (speed.isNaN() || speed <= 0.0) return null
        return SubtitleTiming(saved.optLong("offsetMs"), speed)
    }

    fun save(context: Context, uri: String, subtitle: String, timing: SubtitleTiming?) {
        val store = prefs(context)
        val json = entry(store, uri) ?: JSONObject()
        val subtitles = json.optJSONObject("subtitles") ?: JSONObject()
        if (timing != null) {
            subtitles.put(subtitle, JSONObject().put("offsetMs", timing.offsetMs).put("speed", timing.speed))
        } else {
            subtitles.remove(subtitle)
        }
        if (subtitles.length() == 0) {
            remove(context, uri)
            return
        }
        json.put("subtitles", subtitles).put("updatedAt", System.currentTimeMillis())
        val editor = store.edit().putString(uri, json.toString())
        val others = store.all.keys - uri
        if (others.size >= MAX_VIDEOS) {
            others.sortedBy { entry(store, it)?.optLong("updatedAt") ?: 0L }
                .take(others.size - MAX_VIDEOS + 1)
                .forEach { editor.remove(it) }
        }
        editor.apply()
    }

    fun remove(context: Context, uri: String) {
        prefs(context).edit().remove(uri).apply()
    }

    fun rename(context: Context, from: String, to: String) {
        if (from == to) return
        val store = prefs(context)
        val saved = store.getString(from, null) ?: return
        store.edit().remove(from).putString(to, saved).apply()
    }

    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
    }
}
