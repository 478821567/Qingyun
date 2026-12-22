package com.myhongguo.android

import androidx.core.content.edit

internal fun recordSearchHistory(existing: List<String>, query: String): List<String> {
    val clean = query.trim().take(80)
    if (clean.isEmpty()) return existing
    return (listOf(clean) + existing.filterNot { it.equals(clean, ignoreCase = true) }).take(MAX_SEARCH_HISTORY)
}

internal fun loadSearchHistory(prefs: android.content.SharedPreferences): List<String> {
    val raw = prefs.getString(PREF_SEARCH_HISTORY, null)
    if (!raw.isNullOrBlank()) {
        val decoded = runCatching {
            val array = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optString(i, "").trim()
                    if (item.isNotEmpty()) add(item)
                }
            }.take(MAX_SEARCH_HISTORY)
        }.getOrDefault(emptyList())
        if (decoded.isNotEmpty()) return decoded
    }
    val legacy = prefs.getString("last_query", "").orEmpty().trim()
    return if (legacy.isNotEmpty()) listOf(legacy) else emptyList()
}

internal fun saveSearchHistory(prefs: android.content.SharedPreferences, history: List<String>) {
    val array = org.json.JSONArray()
    history.take(MAX_SEARCH_HISTORY).forEach { array.put(it) }
    prefs.edit {
        putString(PREF_SEARCH_HISTORY, array.toString())
        remove("last_query")
    }
}
