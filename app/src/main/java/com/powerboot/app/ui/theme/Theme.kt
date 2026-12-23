package com.powerboot.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val PowerBootColors = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = ColorTokens.OnAccent,
    primaryContainer = ColorTokens.PrimaryContainer,
    onPrimaryContainer = IceBlue,
    secondary = BrightCyan,
    onSecondary = ColorTokens.OnAccent,
    secondaryContainer = ColorTokens.SecondaryContainer,
    onSecondaryContainer = ColorTokens.OnSecondaryContainer,
    tertiary = SuccessGreen,
    onTertiary = ColorTokens.OnAccent,
    error = DangerRed,
    onError = ColorTokens.OnDanger,
    errorContainer = DangerDeep,
    onErrorContainer = ColorTokens.OnDangerContainer,
    background = Ink950,
    onBackground = TextPrimary,
    surface = Ink900,
    onSurface = TextPrimary,
    surfaceVariant = NavyRaised,
    onSurfaceVariant = TextSecondary,
    outline = OutlineBlue,
    outlineVariant = OutlineSoft,
    scrim = ColorTokens.Scrim,
    surfaceTint = ElectricBlue,
    inverseSurface = IceBlue,
    inverseOnSurface = Ink900,
    inversePrimary = DeepBlue,
)

private object ColorTokens {
    val OnAccent = androidx.compose.ui.graphics.Color(0xFF031426)
    val PrimaryContainer = androidx.compose.ui.graphics.Color(0xFF174170)
    val SecondaryContainer = androidx.compose.ui.graphics.Color(0xFF10384C)
    val OnSecondaryContainer = androidx.compose.ui.graphics.Color(0xFFC8F1FF)
    val OnDanger = androidx.compose.ui.graphics.Color(0xFF2B0509)
    val OnDangerContainer = androidx.compose.ui.graphics.Color(0xFFFFD9DD)
    val Scrim = androidx.compose.ui.graphics.Color(0xCC02060D)
}

private val PowerBootTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 38.sp,
        lineHeight = 42.sp,
        letterSpacing = (-1.1).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.7).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 25.sp,
        lineHeight = 31.sp,
        letterSpacing = (-0.4).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 21.sp,
        lineHeight = 27.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 1.2.sp,
    ),
)

private val PowerBootShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun PowerBootTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PowerBootColors,
        typography = PowerBootTypography,
        shapes = PowerBootShapes,
        content = content,
    )
}

