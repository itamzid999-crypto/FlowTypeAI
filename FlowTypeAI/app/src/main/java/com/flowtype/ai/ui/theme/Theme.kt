package com.flowtype.ai.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val FlowBlue = Color(0xFF3B82F6)
val FlowIce = Color(0xFF93C5FD)
val FlowSlate950 = Color(0xFF000000)
val FlowSlate900 = Color(0xFF0B0E14)
val FlowSlate800 = Color(0xFF151A24)
val FlowLightCanvas = Color(0xFFF3F6FA)
val FlowLightSurface = Color(0xFFFFFFFF)
val FlowEmerald = Color(0xFF10B981)
val FlowRose = Color(0xFFEF4444)

private val DarkColors = darkColorScheme(
    primary = FlowBlue,
    onPrimary = Color.White,
    secondary = FlowIce,
    background = FlowSlate950,
    onBackground = Color(0xFFF5F7FA),
    surface = FlowSlate900,
    onSurface = Color(0xFFF5F7FA),
    surfaceVariant = FlowSlate800,
    onSurfaceVariant = Color(0xFFA3AEBE),
    outline = Color(0x28FFFFFF),
    error = FlowRose
)

private val LightColors = lightColorScheme(
    primary = FlowBlue,
    onPrimary = Color.White,
    secondary = Color(0xFF1D4ED8),
    background = FlowLightCanvas,
    onBackground = Color(0xFF0F172A),
    surface = FlowLightSurface,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE7ECF3),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0x1F0F172A),
    error = Color(0xFFDC2626)
)

private val FlowTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.5).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun FlowTypeTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = FlowTypography,
        content = content
    )
}
