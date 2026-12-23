package com.flowtype.ai.data.model

enum class LanguageMode(
    val id: String,
    val displayLabel: String,
    val scriptHint: String,
    val recognitionLocale: String,
    val systemRule: String
) {
    BANGLA(
        id = "BANGLA",
        displayLabel = "বাংলা",
        scriptHint = "Bengali script",
        recognitionLocale = "bn-BD",
        systemRule = "Keep all output strictly in natural Bengali script (বাংলা). Never translate into English."
    ),
    ENGLISH(
        id = "ENGLISH",
        displayLabel = "English",
        scriptHint = "English text",
        recognitionLocale = "en-US",
        systemRule = "Keep all output strictly in natural English."
    ),
    BANGLISH(
        id = "BANGLISH",
        displayLabel = "Banglish",
        scriptHint = "Romanized Bengali",
        recognitionLocale = "bn-BD",
        systemRule = "Output spoken Bengali written phonetically in Roman/English letters (Banglish). Do NOT translate Bengali words into English meaning."
    ),
    MIXED(
        id = "MIXED",
        displayLabel = "বাংলা + English",
        scriptHint = "Mixed dual-script",
        recognitionLocale = "bn-BD",
        systemRule = "Preserve Bengali words in Bengali script (বাংলা) and English words in Latin script. Do NOT translate either language."
    );

    companion object {
        fun fromId(id: String?): LanguageMode =
            entries.firstOrNull { it.id == id } ?: MIXED
    }
}
