package com.jhaiian.lucky.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class Moment(
    val id: String,
    val uri: String,
    val title: String,
    val positionMs: Long,
    val note: String,
    val createdAt: Long,
    val picture: String?
) {
    val thumbnail: String
        get() = picture ?: uri

    val heading: String
        get() = note.ifEmpty { title }
}

object Moments {
    const val MAX_NOTE_LENGTH = 200
    private const val FILE_NAME = "moments.json"
    private const val PICTURE_FOLDER = "moments"
    private const val PICTURE_QUALITY = 85

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val fileLock = Any()
    private var loaded = false
    private val state = MutableStateFlow<List<Moment>>(emptyList())

    fun entries(context: Context): StateFlow<List<Moment>> {
        ensureLoaded(context)
        return state.asStateFlow()
    }

    suspend fun add(context: Context, uri: String, title: String, positionMs: Long, note: String, picture: Bitmap?): Moment =
        withContext(Dispatchers.IO) {
            val id = UUID.randomUUID().toString()
            val moment = Moment(
                id = id,
                uri = uri,
                title = title,
                positionMs = positionMs.coerceAtLeast(0L),
                note = cleanNote(note),
                createdAt = System.currentTimeMillis(),
                picture = picture?.let { savePicture(context, id, it) }
            )
            update(context) { listOf(moment) + it }
            moment
        }

    fun setNote(context: Context, id: String, note: String) {
        update(context) { moments -> moments.map { if (it.id == id) it.copy(note = cleanNote(note)) else it } }
    }

    fun remove(context: Context, id: String) = removeWhere(context) { it.id == id }

    fun removeVideo(context: Context, uri: String) = removeWhere(context) { it.uri == uri }

    fun renameVideo(context: Context, from: String, to: String, title: String) {
        update(context) { moments -> moments.map { if (it.uri == from) it.copy(uri = to, title = title) else it } }
    }

    private fun cleanNote(note: String): String = note.replace(Regex("\\s+"), " ").trim().take(MAX_NOTE_LENGTH)

    private fun removeWhere(context: Context, matches: (Moment) -> Boolean) {
        ensureLoaded(context)
        val gone = state.value.filter(matches)
        if (gone.isEmpty()) return
        update(context) { it.filterNot(matches) }
        scope.launch { gone.forEach { pictureFile(context, it.id).delete() } }
    }

    private fun update(context: Context, change: (List<Moment>) -> List<Moment>) {
        ensureLoaded(context)
        val changed = synchronized(lock) {
            val before = state.value
            state.value = change(before)
            state.value != before
        }
        if (changed) persist(context)
    }

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE_NAME)

    private fun pictureFile(context: Context, id: String) =
        File(File(context.applicationContext.noBackupFilesDir, PICTURE_FOLDER), "$id.jpg")

    private fun savePicture(context: Context, id: String, picture: Bitmap): String? {
        val target = pictureFile(context, id)
        val saved = runCatching {
            target.parentFile?.mkdirs()
            target.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, PICTURE_QUALITY, it) }
        }.getOrDefault(false)
        if (!saved) {
            target.delete()
            return null
        }
        return Uri.fromFile(target).toString()
    }

    private fun ensureLoaded(context: Context) {
        synchronized(lock) {
            if (loaded) return
            loaded = true
            val source = file(context)
            if (!source.exists()) return
            state.value = runCatching {
                val array = JSONArray(source.readText())
                (0 until array.length()).mapNotNull { index -> array.optJSONObject(index)?.let { momentFrom(context, it) } }
            }.getOrElse {
                Log.w("Moments", "Could not read the saved moments", it)
                emptyList()
            }
        }
    }

    private fun momentFrom(context: Context, json: JSONObject): Moment? {
        val id = json.optString("id").ifEmpty { return null }
        val uri = json.optString("uri").ifEmpty { return null }
        return Moment(
            id = id,
            uri = uri,
            title = json.optString("title"),
            positionMs = json.optLong("position"),
            note = json.optString("note"),
            createdAt = json.optLong("created"),
            picture = pictureFile(context, id).takeIf { it.exists() }?.let { Uri.fromFile(it).toString() }
        )
    }

    private fun persist(context: Context) {
        val target = file(context)
        scope.launch {
            synchronized(fileLock) {
                val array = JSONArray()
                state.value.forEach { moment ->
                    array.put(
                        JSONObject()
                            .put("id", moment.id)
                            .put("uri", moment.uri)
                            .put("title", moment.title)
                            .put("position", moment.positionMs)
                            .put("note", moment.note)
                            .put("created", moment.createdAt)
                    )
                }
                val temp = File(target.parentFile, "$FILE_NAME.tmp")
                runCatching {
                    temp.writeText(array.toString())
                    if (!temp.renameTo(target)) {
                        target.writeText(array.toString())
                        temp.delete()
                    }
                }.onFailure {
                    Log.w("Moments", "Could not save the moments", it)
                }
            }
        }
    }
}
