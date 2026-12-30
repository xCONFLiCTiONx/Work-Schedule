package com.xconflictionx.workschelule.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

object AppColors {
    val Background = Color(0xFF121214)
    val NavBar = Color(0xFF151518)
    val Card = Color(0xFF1A1A1E)
    val Raised = Color(0xFF222227)
    val Border = Color(0xFF2C2C33)
    val Accent = Color(0xFFF38020)
    val AccentHover = Color(0xFFFAAD3F)
    val AccentTint = Color(0xFF2B1B0E)
    val Success = Color(0xFF22C55E)
    val SuccessTint = Color(0xFF0E2918)
    val Warning = Color(0xFFFAAD3F)
    val Error = Color(0xFFEF4444)
    val ErrorTint = Color(0xFF331417)
    val TextPrimary = Color(0xFFF4F4F5)
    val TextMuted = Color(0xFFA1A1AA)
    val TextSubtle = Color(0xFF71717A)
}

private val DarkColorScheme = darkColorScheme(
    primary = AppColors.Accent,
    onPrimary = Color(0xFF121214),
    primaryContainer = AppColors.AccentTint,
    onPrimaryContainer = AppColors.AccentHover,
    secondary = AppColors.AccentHover,
    onSecondary = Color(0xFF121214),
    secondaryContainer = AppColors.Raised,
    onSecondaryContainer = AppColors.TextPrimary,
    tertiary = AppColors.Success,
    onTertiary = Color(0xFF121214),
    background = AppColors.Background,
    onBackground = AppColors.TextPrimary,
    surface = AppColors.Card,
    onSurface = AppColors.TextPrimary,
    surfaceVariant = AppColors.Raised,
    onSurfaceVariant = AppColors.TextMuted,
    outline = AppColors.Border,
    outlineVariant = AppColors.Border,
    error = AppColors.Error,
    onError = Color(0xFFFFFFFF),
    errorContainer = AppColors.ErrorTint,
    onErrorContainer = Color(0xFFFCA5A5)
)

@Composable
fun WorkScheluleTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            dynamicDarkColorScheme(LocalContext.current)
        }
        else -> DarkColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography(),
        content = content
    )
}
