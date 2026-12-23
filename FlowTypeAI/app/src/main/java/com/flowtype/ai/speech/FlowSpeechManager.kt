package com.flowtype.ai.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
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
    val waveformBars: List<Float> = List(24) { 0.12f }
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

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.recognitionLocale)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.recognitionLocale)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2200L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1600L)
            if (language == LanguageMode.MIXED) {
                putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", arrayOf("en-US", "bn-BD"))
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

            _state.value = _state.value.copy(
                phase = RecognitionPhase.ERROR,
                errorMessage = message,
                waveformBars = List(24) { 0.12f }
            )
        }

        override fun onResults(results: Bundle?) {
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull().orEmpty().trim()
            val formatted = formatForActiveLanguage(best)
            _state.value = _state.value.copy(
                phase = RecognitionPhase.IDLE,
                partialText = "",
                finalText = if (formatted.isNotBlank()) formatted else _state.value.finalText,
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

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
