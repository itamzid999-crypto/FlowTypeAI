package com.flowtype.ai.data.model

enum class CleanupMode(val id: String, val label: String) {
    RAW("RAW", "Raw Text"),
    IMPROVED("IMPROVED", "Improved Text");

    companion object {
        fun fromId(id: String?): CleanupMode =
            entries.firstOrNull { it.id == id } ?: IMPROVED
    }
}

enum class ThemeMode(val id: String, val label: String) {
    DARK("DARK", "Dark AMOLED"),
    LIGHT("LIGHT", "Light");

    companion object {
        fun fromId(id: String?): ThemeMode =
            entries.firstOrNull { it.id == id } ?: DARK
    }
}

data class TranscriptRecord(
    val id: String,
    val rawText: String,
    val finalText: String,
    val language: LanguageMode,
    val cleanupMode: CleanupMode,
    val inserted: Boolean,
    val createdAtMillis: Long
)
