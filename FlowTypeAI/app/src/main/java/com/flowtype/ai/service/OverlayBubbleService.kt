package com.flowtype.ai.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.app.NotificationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.flowtype.ai.FlowTypeApp
import com.flowtype.ai.R
import com.flowtype.ai.data.model.CleanupMode
import com.flowtype.ai.data.model.LanguageMode
import com.flowtype.ai.data.model.ThemeMode
import com.flowtype.ai.data.model.TranscriptRecord
import com.flowtype.ai.speech.FlowSpeechManager
import com.flowtype.ai.speech.RecognitionPhase
import com.flowtype.ai.ui.MainActivity
import com.flowtype.ai.ui.components.FloatingBubbleWidget
import com.flowtype.ai.ui.components.FloatingVoicePopup
import com.flowtype.ai.ui.theme.FlowTypeTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import android.app.NotificationManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.abs

class OverlayBubbleService : Service(), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val serviceViewModelStore = ViewModelStore()
    private val savedStateController = SavedStateRegistryController.create(this)
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = serviceViewModelStore
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    private lateinit var windowManager: WindowManager
    private lateinit var speechManager: FlowSpeechManager
    private val app by lazy { application as FlowTypeApp }

    private var bubbleView: ComposeView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var popupView: ComposeView? = null

    private var collectJob: Job? = null
    private var confirmJob: Job? = null
    private var inForeground = false

    private val _isPopupVisible = MutableStateFlow(false)
    private val _aiProcessing = MutableStateFlow(false)
    private val _processedText = MutableStateFlow("")
    private val _statusNote = MutableStateFlow<String?>(null)

    override fun onCreate() {
        super.onCreate()
        savedStateController.performAttach()
        savedStateController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        speechManager = FlowSpeechManager(this)
        _isRunning.value = true

        try {
            startAsForeground(isRecording = false)
        } catch (_: Exception) {
            Toast.makeText(this, "Allow microphone permission, then enable the bubble again.", Toast.LENGTH_LONG).show()
            stopSelf()
            return
        }

        if (Settings.canDrawOverlays(this)) {
            showBubble()
        } else {
            Toast.makeText(
                this,
                "Overlay permission is required to show the floating bubble.",
                Toast.LENGTH_LONG
            ).show()
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> {
                app.preferencesRepository.updateBubbleEnabled(false)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_OPEN_POPUP -> {
                openPopup()
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        _isRunning.value = false
        removePopup()
        removeBubble()
        speechManager.destroy()
        serviceScope.cancel()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        serviceViewModelStore.clear()
        super.onDestroy()
    }

    private fun startAsForeground(isRecording: Boolean) {
        val notification = buildNotification(isRecording)
        if (inForeground) {
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else {
                    0
                }
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        inForeground = true
    }

    private fun buildNotification(isRecording: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val hideIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, OverlayBubbleService::class.java).apply { action = ACTION_HIDE },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, FlowTypeApp.OVERLAY_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_flowtype_cloud)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(
                if (isRecording) getString(R.string.notification_recording_text)
                else getString(R.string.notification_text)
            )
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.notification_action_hide), hideIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showBubble() {
        if (bubbleView != null) return

        val metrics = resources.displayMetrics
        val bubblePx = (64 * metrics.density).toInt()
        val settings = app.preferencesRepository.settings.value
        val startX = if (settings.bubbleX >= 0) settings.bubbleX else metrics.widthPixels - bubblePx - (16 * metrics.density).toInt()
        val startY = settings.bubbleY.coerceIn(120, metrics.heightPixels - bubblePx - 160)

        val params = WindowManager.LayoutParams(
            bubblePx,
            bubblePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = startX
            y = startY
        }

        val view = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            attachOwners(this)
            setContent {
                val currentSettings by app.preferencesRepository.settings.collectAsState()
                val speechState by speechManager.state.collectAsState()
                val popupOpen by _isPopupVisible.collectAsState()
                FlowTypeTheme(darkTheme = currentSettings.themeMode == ThemeMode.DARK) {
                    FloatingBubbleWidget(
                        isRecording = speechState.phase == RecognitionPhase.LISTENING,
                        isExpanded = popupOpen,
                        languageLabel = currentSettings.selectedLanguage.displayLabel
                    )
                }
            }
        }

        var initialX = 0
        var initialY = 0
        var touchStartX = 0f
        var touchStartY = 0f
        var moved = false

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchStartX = event.rawX
                    touchStartY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchStartX).toInt()
                    val dy = (event.rawY - touchStartY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        moved = true
                    }
                    params.x = (initialX + dx).coerceIn(0, metrics.widthPixels - bubblePx)
                    params.y = (initialY + dy).coerceIn(80, metrics.heightPixels - bubblePx - 100)
                    windowManager.updateViewLayout(view, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        if (_isPopupVisible.value) closePopup() else openPopup()
                    } else {
                        // Gently snap to nearest horizontal screen edge and remember position.
                        val midpoint = (metrics.widthPixels - bubblePx) / 2
                        val margin = (12 * metrics.density).toInt()
                        params.x = if (params.x < midpoint) margin else metrics.widthPixels - bubblePx - margin
                        windowManager.updateViewLayout(view, params)
                        app.preferencesRepository.updateBubblePosition(params.x, params.y)
                    }
                    true
                }
                else -> false
            }
        }

        bubbleParams = params
        bubbleView = view
        windowManager.addView(view, params)
    }

    private fun removeBubble() {
        bubbleView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
                // Already detached
            }
        }
        bubbleView = null
        bubbleParams = null
    }

    private fun openPopup() {
        if (popupView != null) return
        _isPopupVisible.value = true
        _processedText.value = ""
        _statusNote.value = null

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (28 * resources.displayMetrics.density).toInt()
        }

        val view = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            attachOwners(this)
            setContent {
                val settings by app.preferencesRepository.settings.collectAsState()
                val speechState by speechManager.state.collectAsState()
                val isProcessing by _aiProcessing.collectAsState()
                val processed by _processedText.collectAsState()
                val note by _statusNote.collectAsState()
                var activeMode by remember(settings.cleanupMode) { mutableStateOf(settings.cleanupMode) }

                val liveRaw = speechState.partialText.ifBlank { speechState.finalText }

                FlowTypeTheme(darkTheme = settings.themeMode == ThemeMode.DARK) {
                    FloatingVoicePopup(
                        selectedLanguage = settings.selectedLanguage,
                        cleanupMode = activeMode,
                        aiCleanupEnabled = settings.aiCleanupEnabled,
                        recognitionPhase = speechState.phase,
                        isAiProcessing = isProcessing,
                        waveformBars = speechState.waveformBars,
                        rawText = liveRaw,
                        displayText = if (activeMode == CleanupMode.IMPROVED && processed.isNotBlank()) processed else liveRaw,
                        errorMessage = speechState.errorMessage,
                        statusNote = note,
                        onSelectLanguage = { lang: LanguageMode ->
                            app.preferencesRepository.updateLanguage(lang)
                            speechManager.updateLanguageDuringSession(lang)
                            _processedText.value = ""
                        },
                        onSelectCleanupMode = { mode: CleanupMode ->
                            activeMode = mode
                            app.preferencesRepository.updateCleanupMode(mode)
                            if (mode == CleanupMode.IMPROVED && liveRaw.isNotBlank()) {
                                runCleanup(liveRaw, settings.selectedLanguage, mode)
                            }
                        },
                        onToggleMic = {
                            if (speechState.phase == RecognitionPhase.LISTENING) {
                                speechManager.stopListening()
                                startAsForeground(isRecording = false)
                            } else {
                                _processedText.value = ""
                                _statusNote.value = null
                                startAsForeground(isRecording = true)
                                speechManager.startListening(settings.selectedLanguage)
                            }
                        },
                        onCancel = {
                            speechManager.cancel()
                            startAsForeground(isRecording = false)
                            closePopup()
                        },
                        onConfirm = {
                            handleConfirm(liveRaw, processed, settings.selectedLanguage, activeMode)
                        }
                    )
                }
            }
        }

        popupView = view
        windowManager.addView(view, params)

        // Start listening immediately when opened via bubble tap.
        startAsForeground(isRecording = true)
        speechManager.startListening(app.preferencesRepository.settings.value.selectedLanguage)

        collectJob = serviceScope.launch {
            speechManager.state.collect { st ->
                val current = app.preferencesRepository.settings.value
                if (st.phase == RecognitionPhase.IDLE && st.finalText.isNotBlank() && _processedText.value.isBlank()) {
                    startAsForeground(isRecording = false)
                    if (current.aiCleanupEnabled && current.cleanupMode == CleanupMode.IMPROVED) {
                        runCleanup(st.finalText, current.selectedLanguage, current.cleanupMode)
                    }
                }
            }
        }
    }

    private fun runCleanup(raw: String, language: LanguageMode, mode: CleanupMode) {
        val current = app.preferencesRepository.settings.value
        serviceScope.launch {
            _aiProcessing.value = true
            _statusNote.value = null
            val result = app.aiCleanupEngine.process(
                rawText = raw,
                language = language,
                mode = mode,
                aiCleanupEnabled = current.aiCleanupEnabled,
                allowCloudProcessing = current.allowCloudProcessing,
                proxyBaseUrl = current.proxyBaseUrl
            )
            _processedText.value = result.text
            _statusNote.value = result.note
            _aiProcessing.value = false
        }
    }

    private fun handleConfirm(
        raw: String,
        processed: String,
        language: LanguageMode,
        mode: CleanupMode
    ) {
        if (confirmJob?.isActive == true) return
        confirmJob = serviceScope.launch {
            // Wait for the last words, then punctuate before inserting.
            if (speechManager.state.value.phase == RecognitionPhase.LISTENING) speechManager.stopListening()
            val done = withTimeoutOrNull(6_000) {
                speechManager.state.first {
                    it.phase == RecognitionPhase.IDLE || it.phase == RecognitionPhase.ERROR
                }
            } ?: speechManager.state.value
            val spoken = done.finalText.ifBlank { done.partialText }.ifBlank { raw }
            if (spoken.isBlank()) {
                _statusNote.value = "No speech captured. Tap the mic and try again."
                return@launch
            }
            val current = app.preferencesRepository.settings.value
            val finalOutput = if (mode != CleanupMode.IMPROVED) spoken
                else _processedText.value.ifBlank {
                    app.aiCleanupEngine.process(
                        spoken, language, mode, current.aiCleanupEnabled,
                        current.allowCloudProcessing, current.proxyBaseUrl
                    ).text
                }
            insertAndClose(spoken, finalOutput, language, mode)
        }
    }

    private fun insertAndClose(raw: String, finalOutput: String, language: LanguageMode, mode: CleanupMode) {
        startAsForeground(isRecording = false)

        val insertResult = FlowTypeAccessibilityService.insertIntoFocusedField(this, finalOutput)
        val wasInserted = insertResult is InsertResult.Success
        val feedback = when (insertResult) {
            is InsertResult.Success -> "Inserted via ${insertResult.method}."
            is InsertResult.FallbackCopied -> insertResult.reason
            is InsertResult.Error -> insertResult.message
        }

        app.preferencesRepository.addHistoryRecord(
            TranscriptRecord(
                id = UUID.randomUUID().toString(),
                rawText = raw,
                finalText = finalOutput,
                language = language,
                cleanupMode = mode,
                inserted = wasInserted,
                createdAtMillis = System.currentTimeMillis()
            )
        )

        Toast.makeText(this, feedback, Toast.LENGTH_SHORT).show()
        closePopup()
    }

    private fun closePopup() {
        _isPopupVisible.value = false
        collectJob?.cancel()
        confirmJob?.cancel()
        _aiProcessing.value = false
        speechManager.cancel()
        removePopup()
    }

    private fun removePopup() {
        popupView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
                // Already detached
            }
        }
        popupView = null
    }

    private fun attachOwners(view: View) {
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeViewModelStoreOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
    }

    companion object {
        const val NOTIFICATION_ID = 1007
        const val ACTION_HIDE = "com.flowtype.ai.action.HIDE_BUBBLE"
        const val ACTION_OPEN_POPUP = "com.flowtype.ai.action.OPEN_POPUP"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, OverlayBubbleService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, OverlayBubbleService::class.java))
        }
    }
}
