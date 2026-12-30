package com.jhaiian.lucky.ui.library

import android.content.SharedPreferences
import com.jhaiian.lucky.data.LuckyPrefs
import org.json.JSONObject

private const val ENTRY_ORDER = "order"
private const val ENTRY_DESCENDING = "descending"

data class SortChoice(val order: SortOrder, val descending: Boolean)

fun SharedPreferences.librarySort() = SortChoice(
    order = SortOrder.fromKey(getString(LuckyPrefs.LIBRARY_SORT_ORDER, null)),
    descending = getString(LuckyPrefs.LIBRARY_SORT_DIRECTION, "ascending") == "descending"
)

fun folderSortIn(stored: String?, folderId: String): SortChoice? {
    val entry = folderSortEntries(stored).optJSONObject(folderId) ?: return null
    return SortChoice(SortOrder.fromKey(entry.optString(ENTRY_ORDER)), entry.optBoolean(ENTRY_DESCENDING))
}

fun SharedPreferences.saveSort(folderId: String?, choice: SortChoice) {
    if (folderId == null) {
        edit()
            .putString(LuckyPrefs.LIBRARY_SORT_ORDER, choice.order.key)
            .putString(LuckyPrefs.LIBRARY_SORT_DIRECTION, if (choice.descending) "descending" else "ascending")
            .apply()
        return
    }
    val entry = JSONObject()
        .put(ENTRY_ORDER, choice.order.key)
        .put(ENTRY_DESCENDING, choice.descending)
    saveFolderSortEntry(folderId, entry)
}

fun SharedPreferences.clearFolderSort(folderId: String) = saveFolderSortEntry(folderId, null)

private fun SharedPreferences.saveFolderSortEntry(folderId: String, entry: JSONObject?) {
    val entries = folderSortEntries(getString(LuckyPrefs.LIBRARY_FOLDER_SORTS, null))
    if (entry == null) entries.remove(folderId) else entries.put(folderId, entry)
    edit().putString(LuckyPrefs.LIBRARY_FOLDER_SORTS, entries.toString()).apply()
}

private fun folderSortEntries(stored: String?): JSONObject =
    stored?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject()
