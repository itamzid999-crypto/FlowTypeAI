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
import com.flowtype.ai.ui.components.FlowPillBar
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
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

    private var pillView: ComposeView? = null
    private var pillParams: WindowManager.LayoutParams? = null
    private var imeWatchJob: Job? = null
    // Idle pill position (absolute px, TOP|START gravity). Saved in prefs.
    private var idleX = 0
    private var idleY = 0
    @Volatile private var dragging = false
    private var accessibilityHintShown = false

    private var collectJob: Job? = null
    private var confirmJob: Job? = null
    private var inForeground = false

    private val _isExpanded = MutableStateFlow(false)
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
            showPill()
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
                expandAndListen()
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        _isRunning.value = false
        removePill()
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

    /**
     * Wispr-Flow-inspired pill overlay. Idle pill is draggable anywhere
     * (tap = expand/listen, drag past ~10dp = move, position remembered).
     * Window bounds exactly match the pill/bar so the whole surface
     * receives touches. Lifts above the keyboard while it is open, then
     * returns to the saved position.
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun showPill() {
        if (pillView != null) return
        val density = resources.displayMetrics.density
        val metrics = resources.displayMetrics
        val pillW = (220 * density).toInt()
        val pillH = (48 * density).toInt()
        val settings = app.preferencesRepository.settings.value
        idleX = if (settings.bubbleX >= 0) settings.bubbleX
            else (metrics.widthPixels - pillW) / 2
        idleY = if (settings.bubbleX >= 0) settings.bubbleY
            else metrics.heightPixels - pillH - (24 * density).toInt()
        idleX = idleX.coerceIn(0, (metrics.widthPixels - pillW).coerceAtLeast(0))
        idleY = idleY.coerceIn(0, (metrics.heightPixels - pillH).coerceAtLeast(0))

        val params = WindowManager.LayoutParams(
            pillW,
            pillH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // NOT_FOCUSABLE: the target text field keeps focus for direct insertion.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = idleX
            y = idleY
        }

        val view = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            attachOwners(this)
            setContent {
                val settingsState by app.preferencesRepository.settings.collectAsState()
                val speechState by speechManager.state.collectAsState()
                val expanded by _isExpanded.collectAsState()
                val isProcessing by _aiProcessing.collectAsState()
                FlowTypeTheme(darkTheme = settingsState.themeMode == ThemeMode.DARK) {
                    FlowPillBar(
                        expanded = expanded,
                        recognitionPhase = speechState.phase,
                        isAiProcessing = isProcessing,
                        waveformBars = speechState.waveformBars,
                        languageLabel = settingsState.selectedLanguage.displayLabel,
                        hasText = speechState.finalText.isNotBlank() ||
                            speechState.partialText.isNotBlank(),
                        onCancel = { cancelAndCollapse() },
                        onConfirm = { handleConfirm() },
                        onPillTap = { expandAndListen() }
                    )
                }
            }
        }

        // Drag handling, idle state only. Small movement = tap (falls through
        // to Compose clickable); past threshold we consume and move window.
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        val threshold = 10 * density
        view.setOnTouchListener { _, event ->
            if (_isExpanded.value) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = idleX
                    startY = idleY
                    dragging = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!dragging && (abs(dx) > threshold || abs(dy) > threshold)) {
                        dragging = true
                    }
                    if (dragging) {
                        idleX = (startX + dx.toInt())
                            .coerceIn(0, (metrics.widthPixels - params.width).coerceAtLeast(0))
                        idleY = (startY + dy.toInt())
                            .coerceIn(0, (metrics.heightPixels - params.height).coerceAtLeast(0))
                        params.x = idleX
                        params.y = idleY
                        try {
                            windowManager.updateViewLayout(view, params)
                        } catch (_: Exception) {
                            // Detached mid-drag.
                        }
                        true
                    } else false
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        dragging = false
                        app.preferencesRepository.updateBubblePosition(idleX, idleY)
                        true
                    } else false
                }
                else -> false
            }
        }

        pillParams = params
        pillView = view
        windowManager.addView(view, params)
        watchKeyboardHeight()
    }

    /**
     * Saved position wins; only nudge up while the keyboard would cover
     * the pill, and return to the saved spot when it closes.
     */
    private fun watchKeyboardHeight() {
        imeWatchJob?.cancel()
        imeWatchJob = serviceScope.launch {
            var lastY = -1
            while (isActive) {
                val view = pillView
                val params = pillParams
                if (view != null && params != null && !dragging) {
                    val density = resources.displayMetrics.density
                    val screenH = resources.displayMetrics.heightPixels
                    val imeHeight = FlowTypeAccessibilityService.imeHeightPx()
                    val baseY = if (_isExpanded.value) {
                        // Expanded bar sits bottom-anchored on the idle pill.
                        idleY - ((56 - 48) * density).toInt()
                    } else idleY
                    val targetY = if (imeHeight > 0) {
                        val maxY = screenH - imeHeight - params.height - (12 * density).toInt()
                        minOf(baseY, maxY.coerceAtLeast(0))
                    } else baseY
                    if (targetY != lastY && params.y != targetY) {
                        lastY = targetY
                        params.y = targetY
                        try {
                            windowManager.updateViewLayout(view, params)
                        } catch (_: Exception) {
                            // View detached.
                        }
                    } else if (params.y == targetY) {
                        lastY = targetY
                    }
                }
                delay(400)
            }
        }
    }

    private fun resizePill(expanded: Boolean) {
        val view = pillView ?: return
        val params = pillParams ?: return
        val density = resources.displayMetrics.density
        val metrics = resources.displayMetrics
        val newW = ((if (expanded) 320 else 220) * density).toInt()
        val newH = ((if (expanded) 56 else 48) * density).toInt()
        // Anchor on the idle pill: same center horizontally, same bottom.
        params.width = newW
        params.height = newH
        params.x = (idleX + ((220 * density).toInt() - newW) / 2)
            .coerceIn(0, (metrics.widthPixels - newW).coerceAtLeast(0))
        params.y = (idleY + (48 * density).toInt() - newH)
            .coerceIn(0, (metrics.heightPixels - newH).coerceAtLeast(0))
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: Exception) {
            // Already detached
        }
    }

    private fun removePill() {
        imeWatchJob?.cancel()
        pillView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
                // Already detached
            }
        }
        pillView = null
        pillParams = null
    }

    /** Tap anywhere on the idle pill: expand to the bar and listen at once. */
    private fun expandAndListen() {
        if (pillView == null) showPill()
        _processedText.value = ""
        _statusNote.value = null
        _isExpanded.value = true
        resizePill(expanded = true)
        startAsForeground(isRecording = true)
        speechManager.startListening(app.preferencesRepository.settings.value.selectedLanguage)
        startCollecting()
    }

    private fun collapse() {
        _isExpanded.value = false
        resizePill(expanded = false)
        collectJob?.cancel()
        _aiProcessing.value = false
        startAsForeground(isRecording = false)
    }

    private fun cancelAndCollapse() {
        confirmJob?.cancel()
        speechManager.cancel()
        collapse()
    }

    private fun startCollecting() {
        collectJob?.cancel()
        collectJob = serviceScope.launch {
            var lastError: String? = null
            speechManager.state.collect { st ->
                // Recognizer auto-stopped with text: keep the bar open,
                // cleanup runs, ✓ stays ready. Never auto-close.
                if (st.phase == RecognitionPhase.IDLE && st.finalText.isNotBlank() &&
                    _processedText.value.isBlank() && _isExpanded.value
                ) {
                    startAsForeground(isRecording = false)
                    runCleanup(st.finalText)
                }
                if (st.phase == RecognitionPhase.ERROR && st.errorMessage != null &&
                    st.errorMessage != lastError && _isExpanded.value
                ) {
                    lastError = st.errorMessage
                    Toast.makeText(
                        this@OverlayBubbleService,
                        "শোনা যায়নি, আবার বলুন।",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    /** Punctuation cleanup ALWAYS runs on confirm, whatever the settings say. */
    private fun runCleanup(raw: String) {
        val current = app.preferencesRepository.settings.value
        serviceScope.launch {
            _aiProcessing.value = true
            val result = app.aiCleanupEngine.process(
                rawText = raw,
                language = current.selectedLanguage,
                mode = CleanupMode.IMPROVED,
                aiCleanupEnabled = true,
                allowCloudProcessing = current.allowCloudProcessing,
                proxyBaseUrl = current.proxyBaseUrl
            )
            _processedText.value = result.text
            _statusNote.value = result.note
            _aiProcessing.value = false
        }
    }

    private fun handleConfirm() {
        if (confirmJob?.isActive == true) return
        confirmJob = serviceScope.launch {
            if (speechManager.state.value.phase == RecognitionPhase.LISTENING) {
                // Grace period so the last syllable is not cut off when
                // ✓ is tapped right at the end of a word.
                delay(500)
                speechManager.stopListening()
            }
            val done = withTimeoutOrNull(8_000) {
                speechManager.state.first {
                    it.phase == RecognitionPhase.IDLE || it.phase == RecognitionPhase.ERROR
                }
            } ?: speechManager.state.value
            val spoken = done.finalText.ifBlank { done.partialText }
            if (spoken.isBlank()) {
                Toast.makeText(
                    this@OverlayBubbleService,
                    "কিছু শোনা যায়নি, আবার বলুন।",
                    Toast.LENGTH_SHORT
                ).show()
                // Stay expanded so he can speak again right away.
                startAsForeground(isRecording = true)
                speechManager.startListening(
                    app.preferencesRepository.settings.value.selectedLanguage
                )
                return@launch
            }
            val current = app.preferencesRepository.settings.value
            _aiProcessing.value = true
            val finalOutput = _processedText.value.ifBlank {
                app.aiCleanupEngine.process(
                    spoken, current.selectedLanguage, CleanupMode.IMPROVED, true,
                    current.allowCloudProcessing, current.proxyBaseUrl
                ).text
            }
            _aiProcessing.value = false
            insertAndCollapse(spoken, finalOutput, current.selectedLanguage)
        }
    }

    private fun insertAndCollapse(raw: String, finalOutput: String, language: LanguageMode) {
        // Accessibility off = direct insertion impossible. Say so in Bangla,
        // open the settings page once, keep text on clipboard as fallback.
        if (!FlowTypeAccessibilityService.isConnected.value) {
            FlowTypeAccessibilityService.copyToClipboard(this, finalOutput)
            Toast.makeText(
                this,
                "সরাসরি লেখা বসাতে Accessibility-তে FlowType AI চালু করুন। লেখা কপি করা হয়েছে।",
                Toast.LENGTH_LONG
            ).show()
            if (!accessibilityHintShown) {
                accessibilityHintShown = true
                try {
                    startActivity(
                        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (_: Exception) {
                    // Settings unavailable; toast already explained.
                }
            }
            recordHistory(raw, finalOutput, language, inserted = false)
            speechManager.cancel()
            collapse()
            return
        }

        val insertResult = FlowTypeAccessibilityService.insertIntoFocusedField(this, finalOutput)
        val wasInserted = insertResult is InsertResult.Success
        val feedback = when (insertResult) {
            is InsertResult.Success -> "লেখা বসে গেছে ✓"
            is InsertResult.FallbackCopied -> insertResult.reason
            is InsertResult.Error -> insertResult.message
        }
        recordHistory(raw, finalOutput, language, inserted = wasInserted)
        Toast.makeText(this, feedback, Toast.LENGTH_SHORT).show()
        speechManager.cancel()
        collapse()
    }

    private fun recordHistory(raw: String, finalOutput: String, language: LanguageMode, inserted: Boolean) {
        app.preferencesRepository.addHistoryRecord(
            TranscriptRecord(
                id = UUID.randomUUID().toString(),
                rawText = raw,
                finalText = finalOutput,
                language = language,
                cleanupMode = CleanupMode.IMPROVED,
                inserted = inserted,
                createdAtMillis = System.currentTimeMillis()
            )
        )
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
