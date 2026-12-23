package com.planner.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class PlannerExtraColors(
    val income: Color,
    val warning: Color,
    val surface2: Color,
    val surface3: Color,
    val danger: Color,
)

val LocalPlannerColors = staticCompositionLocalOf {
    PlannerExtraColors(
        income = Color(0xFF007A4C),
        warning = Color(0xFF8A5A00),
        surface2 = Color(0xFFF5F5F7),
        surface3 = Color(0xFFEBEBEB),
        danger = Color(0xFFC21E28),
    )
}

private val LightColors = lightColorScheme(
    primary = Color(0xFF5B21B6),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF1E9FC),
    onPrimaryContainer = Color(0xFF4C1D95),
    secondary = Color(0xFF7C3AED),
    onSecondary = Color.White,
    background = Color.White,
    onBackground = Color(0xFF161616),
    surface = Color.White,
    onSurface = Color(0xFF161616),
    surfaceVariant = Color(0xFFF5F5F7),
    onSurfaceVariant = Color(0xFF6B6B6B),
    outline = Color(0xFFE5E5E8),
    outlineVariant = Color(0xFFEBEBEB),
    error = Color(0xFFC21E28),
    onError = Color.White,
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA78BFA),
    onPrimary = Color(0xFF161616),
    primaryContainer = Color(0xFF241A33),
    onPrimaryContainer = Color(0xFFC4B5FD),
    secondary = Color(0xFFC4B5FD),
    onSecondary = Color(0xFF161616),
    background = Color(0xFF0D0D0D),
    onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF161616),
    onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF1D1D1D),
    onSurfaceVariant = Color(0xFFBDBDBD),
    outline = Color(0xFF2E2E2E),
    outlineVariant = Color(0xFF2E2E2E),
    error = Color(0xFFFF5C6C),
    onError = Color(0xFF161616),
)

private val PlannerTypography = Typography(
    headlineLarge = TextStyle(fontSize = 32.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
)

private val PlannerShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

@Composable
fun PlannerTheme(
    themeMode: String,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode) {
        "LIGHT" -> false
        "DARK" -> true
        else -> systemDark
    }
    val extra = if (dark) {
        PlannerExtraColors(
            income = Color(0xFF2ED47A),
            warning = Color(0xFFFFB800),
            surface2 = Color(0xFF1D1D1D),
            surface3 = Color(0xFF2E2E2E),
            danger = Color(0xFFFF5C6C),
        )
    } else {
        PlannerExtraColors(
            income = Color(0xFF007A4C),
            warning = Color(0xFF8A5A00),
            surface2 = Color(0xFFF5F5F7),
            surface3 = Color(0xFFEBEBEB),
            danger = Color(0xFFC21E28),
        )
    }
    CompositionLocalProvider(LocalPlannerColors provides extra) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = PlannerTypography,
            shapes = PlannerShapes,
            content = content,
        )
    }
}
