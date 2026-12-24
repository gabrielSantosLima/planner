package com.planner.app.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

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
    secondary = Color(0xFF6D28D9),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF1E9FC),
    onSecondaryContainer = Color(0xFF4C1D95),
    background = Color.White,
    onBackground = Color(0xFF161616),
    surface = Color.White,
    onSurface = Color(0xFF161616),
    surfaceVariant = Color(0xFFF5F5F7),
    onSurfaceVariant = Color(0xFF5F5F66),
    surfaceTint = Color.Transparent,
    inverseSurface = Color(0xFF2B2B2E),
    inverseOnSurface = Color(0xFFF5F5F7),
    inversePrimary = Color(0xFFC4B5FD),
    outline = Color(0xFFB4B4BC),
    outlineVariant = Color(0xFFE6E6EA),
    error = Color(0xFFC21E28),
    onError = Color.White,
    errorContainer = Color(0xFFFCE8E9),
    onErrorContainer = Color(0xFF8C1119),
    scrim = Color.Black,
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFEDEDF0),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFAFAFB),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFF5F5F7),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA78BFA),
    onPrimary = Color(0xFF161616),
    primaryContainer = Color(0xFF2A1E3F),
    onPrimaryContainer = Color(0xFFE4D8FF),
    secondary = Color(0xFFC4B5FD),
    onSecondary = Color(0xFF161616),
    secondaryContainer = Color(0xFF2A1E3F),
    onSecondaryContainer = Color(0xFFE4D8FF),
    background = Color(0xFF0D0D0D),
    onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF161616),
    onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF222226),
    onSurfaceVariant = Color(0xFFC6C6CE),
    surfaceTint = Color.Transparent,
    inverseSurface = Color(0xFFF5F5F7),
    inverseOnSurface = Color(0xFF161616),
    inversePrimary = Color(0xFF5B21B6),
    outline = Color(0xFF6C6C76),
    outlineVariant = Color(0xFF34343A),
    error = Color(0xFFFF6B78),
    onError = Color(0xFF161616),
    errorContainer = Color(0xFF4A141A),
    onErrorContainer = Color(0xFFFFD9DD),
    scrim = Color.Black,
    surfaceBright = Color(0xFF2A2A2E),
    surfaceDim = Color(0xFF0D0D0D),
    surfaceContainerLowest = Color(0xFF0D0D0D),
    surfaceContainerLow = Color(0xFF161616),
    surfaceContainer = Color(0xFF1B1B1E),
    surfaceContainerHigh = Color(0xFF242428),
    surfaceContainerHighest = Color(0xFF2E2E33),
)

private val PlannerTypography = Typography(
    headlineLarge = TextStyle(fontSize = 32.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium),
)

private val PlannerShapes = Shapes(
    small = RoundedCornerShape(10.dp),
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
            warning = Color(0xFFFFB84D),
            surface2 = Color(0xFF222226),
            surface3 = Color(0xFF2E2E33),
            danger = Color(0xFFFF6B78),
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
    val view = LocalView.current
    SideEffect {
        val activity = view.context.findActivity()
        if (activity != null) {
            val controller = WindowCompat.getInsetsController(activity.window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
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

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
