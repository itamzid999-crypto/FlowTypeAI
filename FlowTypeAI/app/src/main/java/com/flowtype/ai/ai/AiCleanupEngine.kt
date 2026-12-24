package com.flowtype.ai.ai

import com.flowtype.ai.data.model.CleanupMode
import com.flowtype.ai.data.model.LanguageMode
import com.flowtype.ai.speech.BanglishTransliterator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class CleanupResult(
    val text: String,
    val usedCloudAi: Boolean,
    val note: String? = null
)

/**
 * Configurable AI Smart Cleanup engine.
 * Communicates exclusively with a user-configured HTTPS proxy so no API secrets
 * are ever hardcoded inside the APK.
 *
 * When cloud processing is disabled or no proxy URL is set, deterministic local
 * cleanup removes filler words, normalizes spacing/punctuation, and enforces
 * Banglish transliteration without ever translating.
 */
class AiCleanupEngine {

    suspend fun process(
        rawText: String,
        language: LanguageMode,
        mode: CleanupMode,
        aiCleanupEnabled: Boolean,
        allowCloudProcessing: Boolean,
        proxyBaseUrl: String
    ): CleanupResult = withContext(Dispatchers.IO) {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) {
            return@withContext CleanupResult(text = "", usedCloudAi = false)
        }

        val scriptNormalized = if (language == LanguageMode.BANGLISH) {
            BanglishTransliterator.transliterate(trimmed)
        } else {
            trimmed
        }

        if (mode == CleanupMode.RAW || !aiCleanupEnabled) {
            return@withContext CleanupResult(text = scriptNormalized, usedCloudAi = false)
        }

        val canCallProxy = allowCloudProcessing && proxyBaseUrl.startsWith("https://")
        if (!canCallProxy) {
            return@withContext CleanupResult(
                text = localCleanup(scriptNormalized, language),
                usedCloudAi = false,
                note = if (!allowCloudProcessing) {
                    "Local cleanup applied (cloud AI consent is off in Settings)."
                } else {
                    "Local cleanup applied (configure an HTTPS proxy URL in Settings for cloud AI)."
                }
            )
        }

        val endpoint = if (proxyBaseUrl.endsWith("/api/cleanup")) {
            proxyBaseUrl
        } else {
            "${proxyBaseUrl.trimEnd('/')}/api/cleanup"
        }

        var lastError: String? = null
        repeat(2) { attempt ->
            try {
                val payload = JSONObject().apply {
                    put("text", scriptNormalized)
                    put("language", language.id)
                    put("mode", mode.id)
                }

                val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 8_000
                    readTimeout = 15_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    setRequestProperty("Accept", "application/json")
                }

                try {
                    OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                        writer.write(payload.toString())
                        writer.flush()
                    }

                    val code = connection.responseCode
                    val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                    val body = stream?.let {
                        BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { reader ->
                            reader.readText()
                        }
                    }.orEmpty()

                    if (code in 200..299) {
                        val json = JSONObject(body)
                        val cleaned = json.optString("cleanedText").trim()
                        if (cleaned.isNotEmpty()) {
                            return@withContext CleanupResult(text = cleaned, usedCloudAi = true)
                        }
                        lastError = "Proxy returned an empty response."
                    } else {
                        lastError = "Proxy error ($code). Used local cleanup instead."
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (ex: Exception) {
                lastError = ex.localizedMessage ?: "Network error contacting cleanup proxy."
            }

            if (attempt == 0) {
                delay(450L)
            }
        }

        CleanupResult(
            text = localCleanup(scriptNormalized, language),
            usedCloudAi = false,
            note = lastError
        )
    }

    private fun localCleanup(input: String, language: LanguageMode): String {
        var text = input.replace(Regex("\\s+"), " ").trim()

        // Remove common English & Bengali filler words without changing meaning.
        val fillerPatterns = listOf(
            Regex("\\b(um+|uh+|erm+)\\b,?", RegexOption.IGNORE_CASE),
            // whole words only, so words such as আহত or এর মানে survive
            Regex("(?<![\\p{L}\\p{M}])(উম+|এহ+)(?![\\p{L}\\p{M}])")
        )
        fillerPatterns.forEach { pattern ->
            text = text.replace(pattern, " ")
        }

        text = text.replace(Regex("\\s+"), " ")
            .replace(Regex("\\s+([,.?!।])"), "$1")
            .trim()

        if (text.isEmpty()) return ""

        // Comma before conjunctions (Bangla / Banglish / English).
        // English words are preserved as-is in MIXED mode — never converted
        // to Bangla script and never translated.
        text = text.replace(
            Regex("(?<=[\\p{L}\\p{M}]) (?=(তারপর|কিন্তু|তবে|কারণ|যাতে|but|kintu|tarpor|karon) )"), ", "
        )
        // Space after punctuation, collapse repeated punctuation.
        text = text.replace(Regex("([,.?!।])(?=[\\p{L}])"), "$1 ")
            .replace(Regex("([,.?!।])\\1+"), "$1")
            .replace(Regex("\\s+"), " ").trim()
        // Capitalize sentence starts for English/Banglish.
        if (language == LanguageMode.ENGLISH || language == LanguageMode.BANGLISH ||
            language == LanguageMode.MIXED
        ) {
            text = Regex("([.?!।]\\s+)([a-z])").replace(text) { m ->
                m.groupValues[1] + m.groupValues[2].uppercase()
            }
        }

        if (language == LanguageMode.ENGLISH || language == LanguageMode.BANGLISH) {
            text = text.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase() else ch.toString()
            }
        }

        val lastChar = text.last()
        val hasPunctuation = lastChar == '.' || lastChar == '!' || lastChar == '?' || lastChar == '।' || lastChar == ','
        if (!hasPunctuation) {
            val firstWord = text.substringBefore(' ').lowercase().trim(',', '।')
            val banglaQuestion = firstWord in setOf(
                "কেন", "কী", "কি", "কখন", "কোথায়", "কেমন", "কে", "কোন", "কত", "কীভাবে", "কিভাবে"
            )
            val englishQuestion = firstWord in setOf(
                "why", "what", "when", "where", "how", "who", "which",
                "is", "are", "do", "does", "can", "could", "will",
                "keno", "ki", "kokhon", "kothay", "kemon", "ke", "kon", "koto", "kivabe"
            )
            text += when {
                banglaQuestion || englishQuestion -> "?"
                lastChar in '\u0980'..'\u09FF' -> "।"
                else -> "."
            }
        } else if (lastChar == ',') {
            text = text.dropLast(1) + if (text.dropLast(1).lastOrNull() in '\u0980'..'\u09FF') "।" else "."
        }

        return text
    }
}
