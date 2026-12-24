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
                            return@withContext CleanupResult(text = localCleanup(cleaned, language), usedCloudAi = true)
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

    /**
     * Deterministic punctuation cleanup. Never rewrites or translates words:
     * English words stay English in MIXED mode, Bangla stays Bangla.
     * Only filler removal, spacing, commas, sentence-final দাঁড়ি/period/? .
     */
    internal fun localCleanup(input: String, language: LanguageMode): String {
        var text = input.replace(Regex("\\s+"), " ").trim()

        // Filler words, whole-word only (আহত / এর মানে survive).
        text = text.replace(Regex("\\b(um+|uh+|erm+)\\b,?", RegexOption.IGNORE_CASE), " ")
        text = text.replace(Regex("(?<![\\p{L}\\p{M}])(উম+|এহ+)(?![\\p{L}\\p{M}])"), " ")
        text = text.replace(Regex("\\s+"), " ").trim()
        if (text.isEmpty()) return ""

        // Common English words the bn-BD recognizer forces into Bangla
        // script (hello -> হাসলো). Mixed/Banglish only. Loanword forms that
        // are not genuine Bangla words map anywhere; ambiguous ones
        // (হাসলো = "laughed") map only as a whole greeting utterance.
        if (language == LanguageMode.MIXED || language == LanguageMode.BANGLISH) {
            val phrases = linkedMapOf(
                "গুড মর্নিং" to "good morning",
                "গুড নাইট" to "good night",
                "হ্যাপি বার্থডে" to "happy birthday",
                "আই লাভ ইউ" to "I love you",
                "লাভ ইউ" to "love you",
                "থ্যাংক ইউ" to "thank you",
                "থ্যাঙ্ক ইউ" to "thank you"
            )
            for ((bn, en) in phrases) text = text.replace(bn, en)
            val words = linkedMapOf(
                "হ্যালো" to "hello", "হেলো" to "hello",
                "ওকে" to "ok", "থ্যাংকস" to "thanks", "থ্যাঙ্কস" to "thanks",
                "প্লিজ" to "please", "সরি" to "sorry", "ইয়েস" to "yes",
                "বাই" to "bye", "ওয়েলকাম" to "welcome",
                "hyalo" to "hello", "helo" to "hello", "oke" to "ok",
                "plij" to "please", "sori" to "sorry",
                // English words forced into Bangla script by bn-BD model.
                "স্যাক্রিফাইস" to "sacrifice", "সেক্রিফাইস" to "sacrifice",
                "কম্পিউটার" to "computer", "মোবাইল" to "mobile",
                "ইন্টারনেট" to "internet", "ফেসবুক" to "Facebook",
                "ইউটিউব" to "YouTube", "হোয়াটসঅ্যাপ" to "WhatsApp",
                "মেসেঞ্জার" to "Messenger", "ভিডিও" to "video",
                "ফটো" to "photo", "মেসেজ" to "message",
                "অনলাইন" to "online", "ডাউনলোড" to "download",
                "আপলোড" to "upload", "মিটিং" to "meeting",
                "ক্লাস" to "class", "এক্সাম" to "exam", "রেজাল্ট" to "result",
                "স্কুল" to "school", "কলেজ" to "college",
                "ইউনিভার্সিটি" to "university", "স্টুডেন্ট" to "student",
                "টিচার" to "teacher", "ফ্রেন্ড" to "friend",
                "প্রবলেম" to "problem", "সলিউশন" to "solution",
                "কোশ্চেন" to "question", "আনসার" to "answer",
                "প্রজেক্ট" to "project", "অ্যাপ" to "app",
                "সফটওয়্যার" to "software", "গেম" to "game",
                "লেভেল" to "level", "আপডেট" to "update",
                "সেটিংস" to "settings", "পাসওয়ার্ড" to "password",
                "লগইন" to "login", "চ্যানেল" to "channel",
                "সাবস্ক্রাইব" to "subscribe", "শেয়ার" to "share",
                "কমেন্ট" to "comment", "পোস্ট" to "post", "স্টোরি" to "story"
            )
            for ((bn, en) in words) {
                text = text.replace(
                    Regex("(?<![\\p{L}\\p{M}])${Regex.escape(bn)}(?![\\p{L}\\p{M}])"), en
                )
            }
            // Whole-utterance greetings only, to protect genuine Bangla.
            val whole = text.trim(',', '.', '?', '!', '।').lowercase()
            text = when (whole) {
                "হাসলো", "haslo" -> "hello"
                "হাই" -> "hi"
                "নো" -> "no"
                else -> text
            }
        }

        // No space before punctuation; space after; collapse doubles
        // (including mixed combos like "।." or "?,").
        text = text.replace(Regex("\\s+([,.?!।])"), "$1")
        text = text.replace(Regex("([,.?!।])[,.?!।]+"), "$1")
        text = text.replace(Regex("([,.?!।])(?=[\\p{L}])"), "$1 ")
        text = text.replace(Regex("\\s+"), " ").trim()

        // Commas before conjunctions. Bangla/Banglish always; English
        // and/but/so/because only when a real clause precedes (>=3 words),
        // so "fish and chips" stays comma-free.
        val banglaConj = listOf(
            "কিন্তু", "তবে", "তারপর", "কারণ", "যাতে", "নাহলে", "অথবা",
            "kintu", "tobe", "tarpor", "karon", "nahole", "othoba"
        )
        for (conj in banglaConj) {
            text = text.replace(
                Regex("(?<=[\\p{L}\\p{M}]) (?=${Regex.escape(conj)}(?=\\s|$))"), ", "
            )
        }
        val englishConj = Regex("\\s+(and|but|so|because)\\s+", RegexOption.IGNORE_CASE)
        text = englishConj.replace(text) { m ->
            val before = text.substring(0, m.range.first)
            val wordsBefore = before.split(' ').count { it.isNotBlank() }
            val alreadyPunct = before.trimEnd().lastOrNull() in listOf(',', '.', '?', '!', '।')
            if (wordsBefore >= 3 && !alreadyPunct) ", ${m.groupValues[1]} " else m.value
        }
        text = text.replace(Regex("\\s+"), " ")
            .replace(Regex("\\s+([,.?!।])"), "$1").trim()
        if (text.isEmpty()) return ""

        // Capitalize Latin sentence starts (English/Banglish/Mixed).
        if (language != LanguageMode.BANGLA) {
            text = Regex("([.?!।]\\s+)([a-z])").replace(text) { m ->
                m.groupValues[1] + m.groupValues[2].uppercase()
            }
            text = text.replaceFirstChar { ch ->
                if (ch in 'a'..'z') ch.uppercaseChar() else ch
            }
        }

        // Sentence-final punctuation.
        val words = text.split(' ').map { it.trim(',', '.', '?', '!', '।').lowercase() }
        val banglaQ = setOf("কেন", "কী", "কখন", "কোথায়", "কেমন", "কে", "কোন", "কত", "কীভাবে", "কিভাবে", "কার", "কাকে")
        val latinQ = setOf(
            "why", "what", "when", "where", "how", "who", "which",
            "keno", "kokhon", "kothay", "kemon", "kivabe", "kar", "kake"
        )
        val auxStart = setOf("is", "are", "do", "does", "can", "could", "will", "did", "was", "were")
        val isQuestion =
            words.any { it in banglaQ || it in latinQ } ||
            words.firstOrNull() in auxStart ||
            // Bangla yes/no: কি anywhere ("তুমি কি আসবে"), Banglish "ki" too,
            // but not sentence-initial কি as in "কি সুন্দর" (exclamation-ish).
            words.drop(1).any { it == "কি" || it == "ki" } ||
            words.lastOrNull() == "কি" || words.lastOrNull() == "ki"

        val lastChar = text.last()
        val lastWordChar = text.trimEnd(',', '.', '?', '!', '।').lastOrNull()
        val banglaLetters = text.count { it in '\u0980'..'\u09FF' }
        val latinLetters = text.count { it in 'a'..'z' || it in 'A'..'Z' }
        // Mixed sentence ending in an English word still gets দাঁড়ি when
        // the sentence is mainly Bangla.
        val banglaEnding = (lastWordChar != null && lastWordChar in '\u0980'..'\u09FF') ||
            (language == LanguageMode.MIXED && banglaLetters >= latinLetters && banglaLetters > 0)
        text = when {
            lastChar == '?' || lastChar == '!' -> text
            isQuestion -> text.trimEnd(',', '.', '।') + "?"
            lastChar == '।' -> text
            lastChar == '.' && banglaEnding && language != LanguageMode.ENGLISH ->
                text.dropLast(1) + "।"
            lastChar == '.' -> text
            lastChar == ',' -> text.dropLast(1) + if (banglaEnding) "।" else "."
            banglaEnding -> text + "।"
            else -> text + "."
        }
        return text
    }
}
