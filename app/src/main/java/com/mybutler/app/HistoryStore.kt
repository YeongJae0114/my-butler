package com.mybutler.app

import android.content.Context
import android.content.SharedPreferences
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class ConversationRecord(val question: String, val answer: String, val atMillis: Long)

/** Keeps recent Q&A exchanges locally so the owner can review or replay them silently later. */
object HistoryStore {
    private const val KEY = "records"
    private const val MAX_ITEMS = 20

    private var prefs: SharedPreferences? = null
    private val state = MutableStateFlow<List<ConversationRecord>>(emptyList())
    val records: StateFlow<List<ConversationRecord>> = state.asStateFlow()

    fun init(app: Context) {
        prefs = app.createDeviceProtectedStorageContext().getSharedPreferences("history", Context.MODE_PRIVATE)
        state.value = load(prefs?.getString(KEY, "[]").orEmpty())
    }

    fun record(question: String, answer: String, now: ZonedDateTime) {
        val next = (listOf(ConversationRecord(question.trim(), answer.trim(), now.toInstant().toEpochMilli())) + state.value)
            .take(MAX_ITEMS)
        state.value = next
        save(next)
    }

    fun clear() {
        state.value = emptyList()
        save(emptyList())
    }

    private fun save(list: List<ConversationRecord>) {
        val array = JSONArray()
        list.forEach {
            array.put(JSONObject().put("q", it.question).put("a", it.answer).put("t", it.atMillis))
        }
        prefs?.edit()?.putString(KEY, array.toString())?.apply()
    }

    private fun load(raw: String): List<ConversationRecord> = runCatching {
        val array = JSONArray(raw)
        (0 until array.length()).map { i ->
            val obj = array.getJSONObject(i)
            ConversationRecord(obj.getString("q"), obj.getString("a"), obj.getLong("t"))
        }
    }.getOrDefault(emptyList())
}
