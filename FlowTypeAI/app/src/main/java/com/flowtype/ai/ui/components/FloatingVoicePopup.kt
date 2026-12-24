package com.flowtype.ai.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flowtype.ai.data.model.CleanupMode
import com.flowtype.ai.data.model.LanguageMode
import com.flowtype.ai.speech.RecognitionPhase

/**
 * Compact glassmorphism voice popup with the 2x2 language selector permanently
 * anchored at the top, live waveform and transcription in the middle, and
 * Cancel / Confirm controls at the bottom.
 */
@Composable
fun FloatingVoicePopup(
    selectedLanguage: LanguageMode,
    cleanupMode: CleanupMode,
    aiCleanupEnabled: Boolean,
    recognitionPhase: RecognitionPhase,
    isAiProcessing: Boolean,
    waveformBars: List<Float>,
    rawText: String,
    displayText: String,
    errorMessage: String?,
    statusNote: String?,
    onSelectLanguage: (LanguageMode) -> Unit,
    onSelectCleanupMode: (CleanupMode) -> Unit,
    onToggleMic: () -> Unit,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isListening = recognitionPhase == RecognitionPhase.LISTENING

    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        cornerRadius = 28.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // TOP SECTION: 2x2 Language Selector (always visible at top)
            LanguageSelectorGrid(
                selectedLanguage = selectedLanguage,
                onSelect = onSelectLanguage
            )

            // Optional Raw / Improved toggle
            if (aiCleanupEnabled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CleanupMode.entries.forEach { mode ->
                        val active = mode == cleanupMode
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .clickable { onSelectCleanupMode(mode) },
                            color = if (active) MaterialTheme.colorScheme.surface else Color.Transparent,
                            shape = RoundedCornerShape(9.dp)
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // MIDDLE SECTION: Live waveform, status, and preview
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val statusText = when {
                            isAiProcessing -> "Cleaning up transcript…"
                            isListening -> "Listening · ${selectedLanguage.displayLabel}"
                            recognitionPhase == RecognitionPhase.PROCESSING -> "Finalizing speech…"
                            recognitionPhase == RecognitionPhase.ERROR -> "Attention needed"
                            rawText.isNotBlank() -> "Ready to insert"
                            else -> "Tap mic to dictate"
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isAiProcessing || recognitionPhase == RecognitionPhase.PROCESSING) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                text = statusText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (recognitionPhase == RecognitionPhase.ERROR) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }

                        Surface(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onToggleMic),
                            shape = CircleShape,
                            color = if (isListening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                    contentDescription = if (isListening) "Stop recording" else "Start recording",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    LiveWaveformView(
                        bars = waveformBars,
                        isActive = isListening
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp, max = 140.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        val preview = displayText.ifBlank { rawText }
                        Text(
                            text = preview.ifBlank {
                                "Speak naturally in ${selectedLanguage.displayLabel}. Your words will appear here live."
                            },
                            color = if (preview.isNotBlank()) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            fontSize = 15.sp,
                            lineHeight = 22.sp
                        )
                    }

                    if (!errorMessage.isNullOrBlank()) {
                        Text(
                            text = errorMessage,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 12.sp
                        )
                    } else if (!statusNote.isNullOrBlank()) {
                        Text(
                            text = statusNote,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            // BOTTOM SECTION: Cancel & Confirm
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Cancel", fontWeight = FontWeight.Medium)
                }

                Button(
                    onClick = onConfirm,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(16.dp),
                    enabled = rawText.isNotBlank() || displayText.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = Color.White
                    )
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Confirm", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/**
 * Wispr-Flow-inspired compact pill overlay (original design, no copied assets).
 * Idle: small pill with mic + tiny language label. Expanded: one slim bar with
 * ✕ on the left, live waveform in the middle, ✓ on the right. The whole
 * surface is the touch target; ✕/✓ get full 48dp+ targets.
 */
@Composable
fun FlowPillBar(
    expanded: Boolean,
    recognitionPhase: RecognitionPhase,
    isAiProcessing: Boolean,
    waveformBars: List<Float>,
    languageLabel: String,
    hasText: Boolean,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    onPillTap: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isListening = recognitionPhase == RecognitionPhase.LISTENING
    val shape = RoundedCornerShape(50)
    Surface(
        modifier = modifier
            .width(if (expanded) 320.dp else 220.dp)
            .height(if (expanded) 56.dp else 48.dp)
            .clip(shape),
        shape = shape,
        color = Color(0xF20B1220),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
        shadowElevation = 12.dp
    ) {
        if (!expanded) {
            // Subtle breathing animation so the idle pill feels alive.
            val breatheTransition = rememberInfiniteTransition(label = "pillBreathe")
            val breathe by breatheTransition.animateFloat(
                initialValue = 1f,
                targetValue = 1.035f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1400, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "breathe"
            )
            val dotPhase by breatheTransition.animateFloat(
                initialValue = 0f,
                targetValue = 6.283f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1600, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "dotPhase"
            )
            Row(
                modifier = Modifier.fillMaxWidth().height(48.dp).scale(breathe).clickable(onClick = onPillTap).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = "ভয়েস টাইপিং শুরু করুন",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(6.dp))
                // Tiny static wave dots
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(6, 12, 8, 14, 7).forEachIndexed { i, h ->
                        val wave = 0.75f + 0.45f * kotlin.math.sin(dotPhase + i * 0.9f)
                        Box(
                            Modifier.width(3.dp).height((h * wave).dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xFF38BDF8))
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(languageLabel, color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, maxLines = 1)
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // ✕ cancel — full-height 48dp target
                Box(
                    modifier = Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onCancel),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "বাতিল", tint = Color.White, modifier = Modifier.size(22.dp))
                }
                Box(modifier = Modifier.weight(1f).height(40.dp), contentAlignment = Alignment.Center) {
                    LiveWaveformView(bars = waveformBars, isActive = isListening || isAiProcessing)
                }
                // ✓ confirm / insert directly — full-height 48dp target
                Box(
                    modifier = Modifier.size(48.dp).clip(CircleShape)
                        .background(if (hasText || isListening) Color(0xFF22C55E) else Color.White.copy(alpha = 0.18f))
                        .clickable(onClick = onConfirm),
                    contentAlignment = Alignment.Center
                ) {
                    if (isAiProcessing || recognitionPhase == RecognitionPhase.PROCESSING) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
                    } else {
                        Icon(Icons.Rounded.Check, contentDescription = "লেখা বসান", tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}
