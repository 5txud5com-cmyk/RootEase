package io.rootease.core.data

import android.content.Context
import io.rootease.core.model.DiagnosticsHistoryEntry
import io.rootease.core.model.ReadinessCheckItem
import io.rootease.core.model.CheckStatus
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class DiagnosticsHistoryStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "rootease_diagnostics_history",
        Context.MODE_PRIVATE
    )

    fun load(): List<DiagnosticsHistoryEntry> {
        val raw = prefs.getString(KEY_HISTORY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val entry = array.getJSONObject(i)
                    val resultsJson = entry.getJSONArray("results")
                    val results = buildList {
                        for (j in 0 until resultsJson.length()) {
                            val item = resultsJson.getJSONObject(j)
                            add(
                                ReadinessCheckItem(
                                    id = item.getString("id"),
                                    title = item.getString("title"),
                                    detail = item.getString("detail"),
                                    status = CheckStatus.valueOf(item.getString("status")),
                                    canQuickFix = item.optBoolean("canQuickFix", false)
                                )
                            )
                        }
                    }
                    add(
                        DiagnosticsHistoryEntry(
                            id = entry.getString("id"),
                            checkedAt = entry.getLong("checkedAt"),
                            results = results
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun save(results: List<ReadinessCheckItem>) {
        val entry = DiagnosticsHistoryEntry(
            id = UUID.randomUUID().toString(),
            checkedAt = System.currentTimeMillis(),
            results = results
        )
        val updated = (listOf(entry) + load()).take(MAX_ENTRIES)
        val array = JSONArray()
        updated.forEach { historyEntry ->
            val resultsArray = JSONArray()
            historyEntry.results.forEach { item ->
                resultsArray.put(
                    JSONObject()
                        .put("id", item.id)
                        .put("title", item.title)
                        .put("detail", item.detail)
                        .put("status", item.status.name)
                        .put("canQuickFix", item.canQuickFix)
                )
            }
            array.put(
                JSONObject()
                    .put("id", historyEntry.id)
                    .put("checkedAt", historyEntry.checkedAt)
                    .put("results", resultsArray)
            )
        }
        prefs.edit().putString(KEY_HISTORY, array.toString()).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    private companion object {
        const val KEY_HISTORY = "entries"
        const val MAX_ENTRIES = 100
    }
}
