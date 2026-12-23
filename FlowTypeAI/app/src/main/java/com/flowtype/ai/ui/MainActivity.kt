package com.flowtype.ai.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.flowtype.ai.FlowTypeApp
import com.flowtype.ai.data.model.CleanupMode
import com.flowtype.ai.data.model.LanguageMode
import com.flowtype.ai.data.model.ThemeMode
import com.flowtype.ai.data.model.TranscriptRecord
import com.flowtype.ai.service.FlowTypeAccessibilityService
import com.flowtype.ai.service.OverlayBubbleService
import com.flowtype.ai.speech.FlowSpeechManager
import com.flowtype.ai.speech.RecognitionPhase
import com.flowtype.ai.ui.components.FloatingVoicePopup
import com.flowtype.ai.ui.screens.MainScreen
import com.flowtype.ai.ui.screens.PermissionStatus
import com.flowtype.ai.ui.theme.FlowTypeTheme
import kotlinx.coroutines.launch
import java.util.UUID

class MainActivity : ComponentActivity() {

    private val app by lazy { application as FlowTypeApp }
    private lateinit var previewSpeechManager: FlowSpeechManager
    private var micGrantedState = mutableStateOf(false)
    private var notifGrantedState = mutableStateOf(false)
    private var overlayGrantedState = mutableStateOf(false)

    private val micLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        micGrantedState.value = granted
        if (!granted) {
            Toast.makeText(this, "Microphone permission is needed for voice typing.", Toast.LENGTH_SHORT).show()
        }
    }

    private val notificationLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notifGrantedState.value = granted
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        previewSpeechManager = FlowSpeechManager(this)
        refreshPermissionFlags()

        setContent {
            val settings by app.preferencesRepository.settings.collectAsState()
            val history by app.preferencesRepository.history.collectAsState()
            val accessibilityConnected by FlowTypeAccessibilityService.isConnected.collectAsState()
            val bubbleRunning by OverlayBubbleService.isRunning.collectAsState()
            val speechState by previewSpeechManager.state.collectAsState()
            val scope = rememberCoroutineScope()

            var showPopup by remember { mutableStateOf(false) }
            var processedText by remember { mutableStateOf("") }
            var aiBusy by remember { mutableStateOf(false) }
            var note by remember { mutableStateOf<String?>(null) }

            val micGranted by micGrantedState
            val notifGranted by notifGrantedState
            val overlayGranted by overlayGrantedState

            FlowTypeTheme(darkTheme = settings.themeMode == ThemeMode.DARK) {
                Box(modifier = Modifier.fillMaxSize()) {
                    MainScreen(
                        settings = settings,
                        history = history,
                        permissions = PermissionStatus(
                            microphoneGranted = micGranted,
                            overlayGranted = overlayGranted,
                            notificationsGranted = notifGranted,
                            accessibilityConnected = accessibilityConnected,
                            bubbleRunning = bubbleRunning
                        ),
                        onRequestMic = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        onRequestOverlay = { requestOverlayPermission() },
                        onRequestNotifications = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        onOpenAccessibility = { openAccessibilitySettings() },
                        onToggleBubble = { enabled ->
                            if (enabled) {
                                if (!overlayGrantedState.value) {
                                    requestOverlayPermission()
                                } else if (!micGrantedState.value) {
                                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                } else {
                                    app.preferencesRepository.updateBubbleEnabled(true)
                                    OverlayBubbleService.start(this@MainActivity)
                                }
                            } else {
                                app.preferencesRepository.updateBubbleEnabled(false)
                                OverlayBubbleService.stop(this@MainActivity)
                            }
                        },
                        onResetBubblePosition = {
                            app.preferencesRepository.resetBubblePosition()
                            Toast.makeText(this@MainActivity, "Bubble position reset.", Toast.LENGTH_SHORT).show()
                        },
                        onSelectLanguage = { lang: LanguageMode ->
                            app.preferencesRepository.updateLanguage(lang)
                            previewSpeechManager.updateLanguageDuringSession(lang)
                        },
                        onToggleAiCleanup = { app.preferencesRepository.updateAiCleanupEnabled(it) },
                        onSelectCleanupMode = { app.preferencesRepository.updateCleanupMode(it) },
                        onSelectTheme = { app.preferencesRepository.updateThemeMode(it) },
                        onToggleSaveHistory = { app.preferencesRepository.updateSaveHistory(it) },
                        onToggleCloudProcessing = { app.preferencesRepository.updateAllowCloudProcessing(it) },
                        onSaveProxyUrl = { url ->
                            app.preferencesRepository.updateProxyBaseUrl(url)
                            Toast.makeText(this@MainActivity, "Proxy URL saved.", Toast.LENGTH_SHORT).show()
                        },
                        onDeleteRecord = { app.preferencesRepository.deleteHistoryRecord(it) },
                        onClearHistory = { app.preferencesRepository.clearHistory() },
                        onOpenInAppDictation = {
                            if (!micGrantedState.value) {
                                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                processedText = ""
                                note = null
                                showPopup = true
                                previewSpeechManager.startListening(settings.selectedLanguage)
                            }
                        }
                    )

                    if (showPopup) {
                        val liveRaw = speechState.partialText.ifBlank { speechState.finalText }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.45f))
                                .padding(bottom = 28.dp),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            FloatingVoicePopup(
                                selectedLanguage = settings.selectedLanguage,
                                cleanupMode = settings.cleanupMode,
                                aiCleanupEnabled = settings.aiCleanupEnabled,
                                recognitionPhase = speechState.phase,
                                isAiProcessing = aiBusy,
                                waveformBars = speechState.waveformBars,
                                rawText = liveRaw,
                                displayText = if (settings.cleanupMode == CleanupMode.IMPROVED && processedText.isNotBlank()) processedText else liveRaw,
                                errorMessage = speechState.errorMessage,
                                statusNote = note,
                                onSelectLanguage = { lang ->
                                    app.preferencesRepository.updateLanguage(lang)
                                    previewSpeechManager.updateLanguageDuringSession(lang)
                                    processedText = ""
                                },
                                onSelectCleanupMode = { mode ->
                                    app.preferencesRepository.updateCleanupMode(mode)
                                    if (mode == CleanupMode.IMPROVED && liveRaw.isNotBlank()) {
                                        scope.launch {
                                            aiBusy = true
                                            val result = app.aiCleanupEngine.process(
                                                rawText = liveRaw,
                                                language = settings.selectedLanguage,
                                                mode = mode,
                                                aiCleanupEnabled = settings.aiCleanupEnabled,
                                                allowCloudProcessing = settings.allowCloudProcessing,
                                                proxyBaseUrl = settings.proxyBaseUrl
                                            )
                                            processedText = result.text
                                            note = result.note
                                            aiBusy = false
                                        }
                                    }
                                },
                                onToggleMic = {
                                    if (speechState.phase == RecognitionPhase.LISTENING) {
                                        previewSpeechManager.stopListening()
                                    } else {
                                        processedText = ""
                                        note = null
                                        previewSpeechManager.startListening(settings.selectedLanguage)
                                    }
                                },
                                onCancel = {
                                    previewSpeechManager.cancel()
                                    showPopup = false
                                },
                                onConfirm = {
                                    val finalOut = if (settings.cleanupMode == CleanupMode.IMPROVED && processedText.isNotBlank()) {
                                        processedText
                                    } else {
                                        liveRaw
                                    }
                                    if (finalOut.isNotBlank()) {
                                        FlowTypeAccessibilityService.copyToClipboard(this@MainActivity, finalOut)
                                        app.preferencesRepository.addHistoryRecord(
                                            TranscriptRecord(
                                                id = UUID.randomUUID().toString(),
                                                rawText = liveRaw,
                                                finalText = finalOut,
                                                language = settings.selectedLanguage,
                                                cleanupMode = settings.cleanupMode,
                                                inserted = false,
                                                createdAtMillis = System.currentTimeMillis()
                                            )
                                        )
                                        Toast.makeText(this@MainActivity, "Copied to clipboard.", Toast.LENGTH_SHORT).show()
                                    }
                                    previewSpeechManager.cancel()
                                    showPopup = false
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionFlags()
    }

    override fun onDestroy() {
        previewSpeechManager.destroy()
        super.onDestroy()
    }

    private fun refreshPermissionFlags() {
        micGrantedState.value = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        notifGrantedState.value = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        overlayGrantedState.value = Settings.canDrawOverlays(this)
    }

    private fun requestOverlayPermission() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        startActivity(intent)
    }

    private fun openAccessibilitySettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }
}
