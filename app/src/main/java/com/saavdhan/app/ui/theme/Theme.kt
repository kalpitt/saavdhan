package com.saavdhan.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// --- Brand + risk colours (shared by both light and dark) ---
val Teal = Color(0xFF00695C)
val TealDark = Color(0xFF4DB6AC)

// Light Mode Semantics (Deep colors)
val RiskCriticalLight = Color(0xFFC62828) // deep red
val RiskHighLight = Color(0xFFEF6C00) // strong orange
val RiskHighTextLight = Color(0xFFB34700) // the same orange, dark enough to read as text
val RiskSuspiciousLight = Color(0xFFF9A825) // amber
val RiskLowLight = Color(0xFF2E7D32) // calm green

// Dark Mode Semantics (High-luminance pastels for contrast)
val RiskCriticalDark = Color(0xFFFF8A80) // coral red
val RiskHighDark = Color(0xFFFFB74D) // pastel orange
val RiskSuspiciousDark = Color(0xFFFFE082) // soft amber
val RiskLowDark = Color(0xFF81C784) // pastel green

// Backward compatibility (deprecated, prefer using RiskLevel.color() inside @Composable)
val RiskCritical = RiskCriticalLight
val RiskHigh = RiskHighLight
val RiskSuspicious = RiskSuspiciousLight
val RiskLow = RiskLowLight

private val LightColors = lightColorScheme(
    primary = Teal,
    onPrimary = Color.White,
    secondary = Teal,
    onSecondary = Color.White,
    // Material's defaults for the rest are lilac, which clashes with the brand teal.
    background = Color(0xFFF5FAF8),
    onBackground = Color(0xFF171D1B),
    surface = Color(0xFFF5FAF8),
    onSurface = Color(0xFF171D1B),
    surfaceVariant = Color(0xFFDBE5E1),
    onSurfaceVariant = Color(0xFF3F4946),
    surfaceContainer = Color(0xFFE9F0ED),
    surfaceContainerHighest = Color(0xFFDEE6E3),
    outline = Color(0xFF6F7976)
)

private val DarkColors = darkColorScheme(
    primary = TealDark,
    onPrimary = Color.Black,
    secondary = TealDark,
    onSecondary = Color.Black,
    background = Color(0xFF0F1513),
    onBackground = Color(0xFFDEE4E1),
    surface = Color(0xFF0F1513),
    onSurface = Color(0xFFDEE4E1),
    surfaceVariant = Color(0xFF3F4946),
    onSurfaceVariant = Color(0xFFBEC9C5),
    surfaceContainer = Color(0xFF1B211F),
    surfaceContainerHighest = Color(0xFF303634),
    outline = Color(0xFF89938F)
)

// Slightly larger, friendlier defaults for readability under stress.
private val AppTypography = Typography(
    headlineSmall = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 18.sp, lineHeight = 26.sp),
    bodyMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    labelLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
)

@Composable
fun SaavdhanTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        content = content
    )
}
