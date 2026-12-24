package com.flowtype.ai.speech

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.flowtype.ai.data.model.LanguageMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max
import kotlin.math.min

enum class RecognitionPhase {
    IDLE,
    LISTENING,
    PROCESSING,
    ERROR
}

data class SpeechUiState(
    val phase: RecognitionPhase = RecognitionPhase.IDLE,
    val partialText: String = "",
    val finalText: String = "",
    val errorMessage: String? = null,
    val waveformBars: List<Float> = List(24) { 0.12f },
    val detectedLanguage: String? = null
)

class FlowSpeechManager(private val context: Context) {

    private var recognizer: SpeechRecognizer? = null
    private var activeLanguage: LanguageMode = LanguageMode.MIXED
    private var lastBars = MutableList(24) { 0.12f }

    private val _state = MutableStateFlow(SpeechUiState())
    val state: StateFlow<SpeechUiState> = _state.asStateFlow()

    val isAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening(language: LanguageMode) {
        activeLanguage = language

        if (!isAvailable) {
            _state.value = SpeechUiState(
                phase = RecognitionPhase.ERROR,
                errorMessage = "Speech recognition service is unavailable on this device. Install or enable Google Speech Services."
            )
            return
        }

        stopInternal()

        val instance = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = instance
        instance.setRecognitionListener(createListener())
        checkSupportAndDownloadModels(instance, language)

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.recognitionLocale)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.recognitionLocale)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
            if (language == LanguageMode.MIXED || language == LanguageMode.BANGLISH) {
                // Language detection/switch extras are API 34+ (Android 14+).
                // CRITICAL: EXTRA_ENABLE_LANGUAGE_SWITCH takes a String
                // sensitivity (LANGUAGE_SWITCH_*), NOT a boolean — passing
                // true silently disables switching, which forced English
                // words into Bangla script (hello -> হাসলো).
                if (Build.VERSION.SDK_INT >= 34) {
                    putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION, true)
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_DETECTION_ALLOWED_LANGUAGES,
                        arrayListOf("bn-BD", "en-US")
                    )
                    putExtra(
                        RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH,
                        RecognizerIntent.LANGUAGE_SWITCH_QUICK_RESPONSE
                    )
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES,
                        arrayListOf("bn-BD", "en-US")
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_MAX_SWITCHES, 20)
                    // NOTE: do NOT set INITIAL_ACTIVE_DURATION — that would
                    // only allow switching at the start of the utterance.
                }
                if (Build.VERSION.SDK_INT >= 33) {
                    putExtra(
                        RecognizerIntent.EXTRA_BIASING_STRINGS,
                        arrayListOf(
                            "FlowType", "WhatsApp", "Messenger", "Facebook", "YouTube",
                            "Google", "video", "photo", "call", "message", "online",
                            "download", "upload", "meeting", "class", "exam", "result",
                            "hello", "hi", "ok", "okay", "thanks", "thank you",
                            "please", "sorry", "yes", "no", "good morning",
                            "good night", "love you", "happy birthday", "bye",
                            "sacrifice", "computer", "mobile", "internet", "school",
                            "college", "student", "teacher", "friend", "problem",
                            "solution", "question", "answer", "project", "app",
                            "software", "game", "level", "update", "settings",
                            "password", "login", "channel", "subscribe", "share",
                            "comment", "post", "story"
                        )
                    )
                }
            }
        }

        lastBars = MutableList(24) { 0.14f }
        _state.value = SpeechUiState(
            phase = RecognitionPhase.LISTENING,
            waveformBars = lastBars.toList()
        )

        try {
            instance.startListening(intent)
        } catch (ex: Exception) {
            _state.value = SpeechUiState(
                phase = RecognitionPhase.ERROR,
                errorMessage = ex.localizedMessage ?: "Failed to start microphone recognition."
            )
        }
    }

    /**
     * API 33+: ask the recognizer which languages it supports; if bn-BD or
     * en-US is supported but its model is not downloaded, trigger the
     * download — language switch fails without both models on device.
     * Best-effort only; never blocks listening.
     */
    private fun checkSupportAndDownloadModels(recognizer: SpeechRecognizer, language: LanguageMode) {
        if (Build.VERSION.SDK_INT < 33) return
        if (language != LanguageMode.MIXED && language != LanguageMode.BANGLISH) return
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
            }
            recognizer.checkRecognitionSupport(intent, { it.run() },
                object : RecognitionSupportCallback {
                    override fun onSupportResult(support: RecognitionSupport) {
                        val wanted = listOf("bn-BD", "en-US")
                        val needsDownload = wanted.any { tag ->
                            support.supportedOnDeviceLanguages.any {
                                it.equals(tag, ignoreCase = true)
                            } && support.installedOnDeviceLanguages.none {
                                it.equals(tag, ignoreCase = true)
                            }
                        }
                        if (needsDownload && Build.VERSION.SDK_INT >= 34) {
                            try {
                                recognizer.triggerModelDownload(intent)
                            } catch (_: Exception) {
                                // Model download is best-effort.
                            }
                        }
                    }
                    override fun onError(error: Int) = Unit
                })
        } catch (_: Exception) {
            // Support check is diagnostic/best-effort only.
        }
    }

    fun updateLanguageDuringSession(language: LanguageMode) {
        val wasListening = _state.value.phase == RecognitionPhase.LISTENING
        activeLanguage = language
        if (wasListening) {
            startListening(language)
        } else if (_state.value.finalText.isNotBlank() && language == LanguageMode.BANGLISH) {
            _state.value = _state.value.copy(
                finalText = BanglishTransliterator.transliterate(_state.value.finalText)
            )
        }
    }

    fun stopListening() {
        try {
            recognizer?.stopListening()
            if (_state.value.phase == RecognitionPhase.LISTENING) {
                _state.value = _state.value.copy(phase = RecognitionPhase.PROCESSING)
            }
        } catch (_: Exception) {
            // Ignore stop race conditions when recognizer is already finishing.
        }
    }

    fun cancel() {
        stopInternal()
        lastBars = MutableList(24) { 0.12f }
        _state.value = SpeechUiState()
    }

    fun resetError() {
        if (_state.value.phase == RecognitionPhase.ERROR) {
            _state.value = _state.value.copy(phase = RecognitionPhase.IDLE, errorMessage = null)
        }
    }

    fun destroy() {
        stopInternal()
    }

    private fun stopInternal() {
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
            // Safe cleanup
        } finally {
            recognizer = null
        }
    }

    private fun formatForActiveLanguage(raw: String): String {
        return when (activeLanguage) {
            LanguageMode.BANGLISH -> BanglishTransliterator.transliterate(raw)
            else -> raw
        }
    }

    /**
     * Choose the hypothesis that best matches the selected language's script,
     * weighted by recognizer confidence — not blindly the first result,
     * which was producing garbled wrong-language text.
     */
    private fun pickBestHypothesis(matches: List<String>?, confidences: FloatArray?): String {
        val candidates = matches.orEmpty().map { it.trim() }.filter { it.isNotBlank() }
        if (candidates.isEmpty()) return ""
        if (candidates.size == 1) return candidates[0]
        fun score(index: Int, text: String): Double {
            val letters = text.filter { it.isLetter() }
            if (letters.isEmpty()) return -1.0
            val bengali = letters.count { it in '\u0980'..'\u09FF' }.toDouble() / letters.length
            val latin = letters.count { it in 'a'..'z' || it in 'A'..'Z' }.toDouble() / letters.length
            val scriptScore = when (activeLanguage) {
                LanguageMode.BANGLA -> bengali
                LanguageMode.ENGLISH -> latin
                // Mixed speech: reward both scripts being present.
                LanguageMode.MIXED -> if (bengali > 0.15 && latin > 0.15) 1.0
                    else maxOf(bengali, latin) * 0.8
                // Banglish raw recognition is Bengali script, transliterated later.
                LanguageMode.BANGLISH -> maxOf(bengali, latin * 0.9)
            }
            val confidence = confidences?.getOrNull(index)?.toDouble() ?: 0.5
            // Common English words in Latin script are a strong signal in
            // Mixed mode (e.g. "hello" must beat হাসলো).
            val commonEnglish = setOf(
                "hello", "hi", "ok", "okay", "thanks", "please", "sorry",
                "yes", "no", "good", "morning", "night", "love", "happy",
                "birthday", "bye", "welcome"
            )
            val englishWordBonus = if (activeLanguage == LanguageMode.MIXED &&
                text.lowercase().split(Regex("[^a-z]+")).any { it in commonEnglish }
            ) 0.6 else 0.0
            val lengthScore = min(1.0, text.length / 40.0) * 0.1
            // Earlier hypotheses are usually better; small rank penalty.
            return scriptScore * 1.2 + confidence + lengthScore + englishWordBonus - index * 0.05
        }
        return candidates.withIndex().maxByOrNull { (i, text) -> score(i, text) }?.value
            ?: candidates[0]
    }

    private fun createListener() = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _state.value = _state.value.copy(
                phase = RecognitionPhase.LISTENING,
                errorMessage = null
            )
        }

        override fun onBeginningOfSpeech() {
            _state.value = _state.value.copy(phase = RecognitionPhase.LISTENING)
        }

        override fun onRmsChanged(rmsdB: Float) {
            val normalized = min(1f, max(0.10f, (rmsdB + 2f) / 12f))
            if (lastBars.isNotEmpty()) {
                lastBars.removeAt(0)
                lastBars.add(normalized)
            }
            _state.value = _state.value.copy(waveformBars = lastBars.toList())
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            _state.value = _state.value.copy(phase = RecognitionPhase.PROCESSING)
        }

        override fun onError(error: Int) {
            val message = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error. Check microphone access."
                SpeechRecognizer.ERROR_CLIENT -> "Recognition cancelled."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                SpeechRecognizer.ERROR_NETWORK -> "Network error during speech recognition."
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition timed out."
                SpeechRecognizer.ERROR_NO_MATCH -> "No clear speech detected. Tap to try again."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech engine is busy. Wait a moment and retry."
                SpeechRecognizer.ERROR_SERVER -> "Speech server returned an error."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard. Tap the mic to speak."
                else -> "Speech recognition error ($error)."
            }

            if (error == SpeechRecognizer.ERROR_CLIENT) {
                _state.value = _state.value.copy(phase = RecognitionPhase.IDLE, errorMessage = null)
                return
            }

            // Auto-stop with words already heard: keep them as final text so
            // the bar stays open with ✓ ready instead of losing the speech.
            val heard = _state.value.partialText.ifBlank { _state.value.finalText }
            if (heard.isNotBlank() &&
                (error == SpeechRecognizer.ERROR_NO_MATCH ||
                    error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
            ) {
                _state.value = _state.value.copy(
                    phase = RecognitionPhase.IDLE,
                    partialText = "",
                    finalText = heard,
                    errorMessage = null,
                    waveformBars = List(24) { 0.12f }
                )
                return
            }

            _state.value = _state.value.copy(
                phase = RecognitionPhase.ERROR,
                errorMessage = message,
                waveformBars = List(24) { 0.12f }
            )
        }

        override fun onResults(results: Bundle?) {
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val confidences = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
            val best = pickBestHypothesis(matches, confidences)
            val formatted = formatForActiveLanguage(best)
            _state.value = _state.value.copy(
                phase = RecognitionPhase.IDLE,
                partialText = "",
                finalText = formatted.ifBlank { _state.value.partialText }.ifBlank { _state.value.finalText },
                errorMessage = null,
                waveformBars = List(24) { 0.12f }
            )
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val rawPartial = matches?.firstOrNull().orEmpty().trim()
            if (rawPartial.isNotBlank()) {
                _state.value = _state.value.copy(
                    partialText = formatForActiveLanguage(rawPartial),
                    errorMessage = null
                )
            }
        }

        override fun onLanguageDetection(results: Bundle) {
            val detected = results.getString(
                SpeechRecognizer.DETECTED_LANGUAGE
            )
            if (!detected.isNullOrBlank()) {
                _state.value = _state.value.copy(detectedLanguage = detected)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
