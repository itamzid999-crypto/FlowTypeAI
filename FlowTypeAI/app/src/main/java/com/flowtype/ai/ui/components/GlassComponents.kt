package com.flowtype.ai.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flowtype.ai.data.model.LanguageMode

@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 28.dp,
    content: @Composable () -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val fillBrush = if (isDark) {
        Brush.verticalGradient(
            listOf(
                Color(0xD9111827),
                Color(0xCC070A10)
            )
        )
    } else {
        Brush.verticalGradient(
            listOf(
                Color(0xECFFFFFF),
                Color(0xDCF1F5F9)
            )
        )
    }

    val borderColor = if (isDark) Color(0x33FFFFFF) else Color(0x330F172A)

    Surface(
        modifier = modifier.shadow(
            elevation = if (isDark) 24.dp else 18.dp,
            shape = RoundedCornerShape(cornerRadius),
            ambientColor = Color.Black.copy(alpha = if (isDark) 0.65f else 0.16f),
            spotColor = Color.Black.copy(alpha = if (isDark) 0.72f else 0.18f)
        ),
        shape = RoundedCornerShape(cornerRadius),
        color = Color.Transparent,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Box(
            modifier = Modifier
                .background(fillBrush)
                .fillMaxWidth()
        ) {
            content()
        }
    }
}

@Composable
fun LanguageSelectorGrid(
    selectedLanguage: LanguageMode,
    onSelect: (LanguageMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val rows = listOf(
        listOf(LanguageMode.BANGLA, LanguageMode.ENGLISH),
        listOf(LanguageMode.BANGLISH, LanguageMode.MIXED)
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        rows.forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pair.forEach { language ->
                    val isSelected = language == selectedLanguage
                    val bg by animateColorAsState(
                        targetValue = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                        },
                        animationSpec = tween(160),
                        label = "langBg"
                    )
                    val fg by animateColorAsState(
                        targetValue = if (isSelected) {
                            Color.White
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        animationSpec = tween(160),
                        label = "langFg"
                    )

                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelect(language) },
                        shape = RoundedCornerShape(16.dp),
                        color = bg,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isSelected) Color.White.copy(alpha = 0.25f) else MaterialTheme.colorScheme.outline
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = language.displayLabel,
                                color = fg,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = language.scriptHint,
                                color = fg.copy(alpha = if (isSelected) 0.85f else 0.65f),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 2D voice-reactive waveform: each bar springs smoothly toward the live
 * RMS level, with a soft glowing orb behind the bars that scales and
 * pulses with the voice. Lightweight Canvas drawing only.
 */
@Composable
fun LiveWaveformView(
    bars: List<Float>,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "wavePulse")
    val pulse by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(650, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    // Smooth per-bar spring animation toward the latest RMS values.
    val animatedBars = bars.mapIndexed { index, amplitude ->
        val target = if (isActive) amplitude.coerceIn(0.12f, 1f) else 0.12f
        val animated by animateFloatAsState(
            targetValue = target,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "bar$index"
        )
        animated
    }
    val level = animatedBars.maxOrNull() ?: 0.12f
    val orbScale by animateFloatAsState(
        targetValue = if (isActive) 0.7f + level * 0.9f else 0.7f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "orbScale"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
    ) {
        val center = Offset(size.width / 2f, size.height / 2f)
        // Glowing orb behind the bars, breathing with the voice level.
        val orbRadius = (size.height * 0.42f) * orbScale * pulse
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF38BDF8).copy(alpha = if (isActive) 0.55f else 0.18f),
                    Color(0xFF818CF8).copy(alpha = if (isActive) 0.28f else 0.08f),
                    Color.Transparent
                ),
                center = center,
                radius = orbRadius.coerceAtLeast(1f)
            ),
            radius = orbRadius.coerceAtLeast(1f),
            center = center
        )

        val count = animatedBars.size.coerceAtLeast(1)
        val gap = 4.dp.toPx()
        val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(3f)
        val maxHeight = size.height
        animatedBars.forEachIndexed { index, amplitude ->
            val factor = (amplitude * pulse).coerceIn(0.10f, 1f)
            val h = (maxHeight * factor).coerceIn(6f, maxHeight)
            val x = index * (barWidth + gap)
            val y = (maxHeight - h) / 2f
            // Sky -> violet gradient across the bars.
            val t = if (count > 1) index.toFloat() / (count - 1) else 0f
            val barColor = Color(
                red = 0.22f + 0.29f * t,
                green = 0.74f - 0.19f * t,
                blue = 0.97f,
                alpha = if (isActive) (0.55f + factor * 0.45f).coerceAtMost(1f) else 0.35f
            )
            drawRoundRect(
                color = barColor,
                topLeft = Offset(x, y),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}

@Composable
fun FloatingBubbleWidget(
    isRecording: Boolean,
    isExpanded: Boolean,
    languageLabel: String,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "bubbleAnim")
    val scale by infinite.animateFloat(
        initialValue = 1f,
        targetValue = if (isRecording) 1.07f else 1.015f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isRecording) 550 else 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bubbleScale"
    )

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val gradient = if (isRecording) {
        Brush.linearGradient(listOf(Color(0xFF2563EB), Color(0xFF0EA5E9)))
    } else if (isDark) {
        Brush.linearGradient(listOf(Color(0xE61E293B), Color(0xE60F172A)))
    } else {
        Brush.linearGradient(listOf(Color(0xF5FFFFFF), Color(0xE6E2E8F0)))
    }

    Box(
        modifier = modifier
            .size(64.dp)
            .scale(if (isExpanded) 0.94f else scale)
            .shadow(14.dp, CircleShape)
            .clip(CircleShape)
            .background(gradient),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(2.dp),
            shape = CircleShape,
            color = Color.Transparent,
            border = BorderStroke(1.dp, if (isDark || isRecording) Color.White.copy(alpha = 0.28f) else Color(0x220F172A))
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = if (isRecording) Icons.Rounded.GraphicEq else Icons.Rounded.Mic,
                    contentDescription = "FlowType AI Bubble ($languageLabel)",
                    tint = if (isDark || isRecording) Color.White else Color(0xFF0F172A),
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}
