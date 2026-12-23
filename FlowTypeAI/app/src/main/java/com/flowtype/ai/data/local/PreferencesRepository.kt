package com.flowtype.ai.data.local

import android.content.Context
import android.content.SharedPreferences
import com.flowtype.ai.BuildConfig
import com.flowtype.ai.data.model.AppSettings
import com.flowtype.ai.data.model.CleanupMode
import com.flowtype.ai.data.model.LanguageMode
import com.flowtype.ai.data.model.ThemeMode
import com.flowtype.ai.data.model.TranscriptRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class PreferencesRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _history = MutableStateFlow(loadHistory())
    val history: StateFlow<List<TranscriptRecord>> = _history.asStateFlow()

    private fun loadSettings(): AppSettings {
        val savedProxy = prefs.getString(KEY_PROXY_URL, null)
        val effectiveProxy = if (!savedProxy.isNullOrBlank()) savedProxy else BuildConfig.API_PROXY_URL

        return AppSettings(
            selectedLanguage = LanguageMode.fromId(prefs.getString(KEY_LANGUAGE, LanguageMode.MIXED.id)),
            aiCleanupEnabled = prefs.getBoolean(KEY_AI_ENABLED, true),
            cleanupMode = CleanupMode.fromId(prefs.getString(KEY_CLEANUP_MODE, CleanupMode.IMPROVED.id)),
            themeMode = ThemeMode.fromId(prefs.getString(KEY_THEME_MODE, ThemeMode.DARK.id)),
            bubbleEnabled = prefs.getBoolean(KEY_BUBBLE_ENABLED, false),
            bubbleX = prefs.getInt(KEY_BUBBLE_X, -1),
            bubbleY = prefs.getInt(KEY_BUBBLE_Y, 420),
            saveHistory = prefs.getBoolean(KEY_SAVE_HISTORY, true),
            allowCloudProcessing = prefs.getBoolean(KEY_ALLOW_CLOUD, false),
            proxyBaseUrl = effectiveProxy
        )
    }

    fun updateLanguage(language: LanguageMode) {
        prefs.edit().putString(KEY_LANGUAGE, language.id).apply()
        _settings.value = _settings.value.copy(selectedLanguage = language)
    }

    fun updateAiCleanupEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AI_ENABLED, enabled).apply()
        _settings.value = _settings.value.copy(aiCleanupEnabled = enabled)
    }

    fun updateCleanupMode(mode: CleanupMode) {
        prefs.edit().putString(KEY_CLEANUP_MODE, mode.id).apply()
        _settings.value = _settings.value.copy(cleanupMode = mode)
    }

    fun updateThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.id).apply()
        _settings.value = _settings.value.copy(themeMode = mode)
    }

    fun updateBubbleEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BUBBLE_ENABLED, enabled).apply()
        _settings.value = _settings.value.copy(bubbleEnabled = enabled)
    }

    fun updateBubblePosition(x: Int, y: Int) {
        prefs.edit()
            .putInt(KEY_BUBBLE_X, x)
            .putInt(KEY_BUBBLE_Y, y)
            .apply()
        _settings.value = _settings.value.copy(bubbleX = x, bubbleY = y)
    }

    fun resetBubblePosition() {
        updateBubblePosition(-1, 420)
    }

    fun updateSaveHistory(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SAVE_HISTORY, enabled).apply()
        _settings.value = _settings.value.copy(saveHistory = enabled)
    }

    fun updateAllowCloudProcessing(allowed: Boolean) {
        prefs.edit().putBoolean(KEY_ALLOW_CLOUD, allowed).apply()
        _settings.value = _settings.value.copy(allowCloudProcessing = allowed)
    }

    fun updateProxyBaseUrl(url: String) {
        val normalized = url.trim().trimEnd('/')
        prefs.edit().putString(KEY_PROXY_URL, normalized).apply()
        _settings.value = _settings.value.copy(proxyBaseUrl = normalized)
    }

    fun addHistoryRecord(record: TranscriptRecord) {
        if (!_settings.value.saveHistory) return
        val updated = (listOf(record) + _history.value).take(MAX_HISTORY_ITEMS)
        persistHistory(updated)
        _history.value = updated
    }

    fun deleteHistoryRecord(id: String) {
        val updated = _history.value.filterNot { it.id == id }
        persistHistory(updated)
        _history.value = updated
    }

    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY_JSON).apply()
        _history.value = emptyList()
    }

    private fun loadHistory(): List<TranscriptRecord> {
        val raw = prefs.getString(KEY_HISTORY_JSON, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList(array.length()) {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    add(
                        TranscriptRecord(
                            id = obj.optString("id"),
                            rawText = obj.optString("rawText"),
                            finalText = obj.optString("finalText"),
                            language = LanguageMode.fromId(obj.optString("language")),
                            cleanupMode = CleanupMode.fromId(obj.optString("cleanupMode")),
                            inserted = obj.optBoolean("inserted", false),
                            createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis())
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun persistHistory(records: List<TranscriptRecord>) {
        val array = JSONArray()
        records.forEach { rec ->
            array.put(
                JSONObject().apply {
                    put("id", rec.id)
                    put("rawText", rec.rawText)
                    put("finalText", rec.finalText)
                    put("language", rec.language.id)
                    put("cleanupMode", rec.cleanupMode.id)
                    put("inserted", rec.inserted)
                    put("createdAtMillis", rec.createdAtMillis)
                }
            )
        }
        prefs.edit().putString(KEY_HISTORY_JSON, array.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "flowtype_ai_prefs"
        private const val KEY_LANGUAGE = "selected_language"
        private const val KEY_AI_ENABLED = "ai_cleanup_enabled"
        private const val KEY_CLEANUP_MODE = "cleanup_mode"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_BUBBLE_ENABLED = "bubble_enabled"
        private const val KEY_BUBBLE_X = "bubble_x"
        private const val KEY_BUBBLE_Y = "bubble_y"
        private const val KEY_SAVE_HISTORY = "save_history"
        private const val KEY_ALLOW_CLOUD = "allow_cloud_processing"
        private const val KEY_PROXY_URL = "proxy_base_url"
        private const val KEY_HISTORY_JSON = "history_json"
        private const val MAX_HISTORY_ITEMS = 120
    }
}
