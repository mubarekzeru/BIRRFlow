package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.data.db.ThemeMode

private val DarkColorScheme = darkColorScheme(
    primary = ElectricBlueBright,
    onPrimary = Color.White,
    primaryContainer = Navy700,
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = CyanAccent,
    onSecondary = Navy950,
    secondaryContainer = Color(0xFF103152),
    onSecondaryContainer = Color(0xFFBAE6FD),
    tertiary = EmeraldIncomeBright,
    onTertiary = Navy950,
    tertiaryContainer = EmeraldIncomeContainerDark,
    onTertiaryContainer = Color(0xFFA7F3D0),
    error = CoralExpenseBright,
    onError = Navy950,
    errorContainer = CoralExpenseContainerDark,
    onErrorContainer = Color(0xFFFECDD3),
    background = Navy950,
    onBackground = Color(0xFFF8FAFC),
    surface = Navy900,
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Navy850,
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLowest = Navy950,
    surfaceContainerLow = Navy900,
    surfaceContainer = Navy850,
    surfaceContainerHigh = Navy800,
    surfaceContainerHighest = Navy700,
    outline = NavyBorder,
    outlineVariant = Color(0xFF1E3250)
)

private val LightColorScheme = lightColorScheme(
    primary = ElectricBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0ECFF),
    onPrimaryContainer = Color(0xFF0B2559),
    secondary = CyanAccent,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF073B5E),
    tertiary = EmeraldIncome,
    onTertiary = Color.White,
    tertiaryContainer = EmeraldIncomeContainerLight,
    onTertiaryContainer = Color(0xFF064E3B),
    error = CoralExpense,
    onError = Color.White,
    errorContainer = CoralExpenseContainerLight,
    onErrorContainer = Color(0xFF881337),
    background = PureWhite,
    onBackground = SlateInk,
    surface = PureWhite,
    onSurface = SlateInk,
    surfaceVariant = IceSurfaceAlt,
    onSurfaceVariant = SlateMuted,
    surfaceContainerLowest = PureWhite,
    surfaceContainerLow = SoftWhiteCanvas,
    surfaceContainer = PureWhite,
    surfaceContainerHigh = IceSurfaceAlt,
    surfaceContainerHighest = Color(0xFFE9EFF6),
    outline = IceBorder,
    outlineVariant = Color(0xFFE6ECF3)
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun BirrFlowTheme(
    themeMode: String = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val useDarkTheme = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        else -> isSystemInDarkTheme()
    }
    val colorScheme = if (useDarkTheme) DarkColorScheme else LightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !useDarkTheme
                WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = !useDarkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}

/** Backward-compatible alias preserving existing call sites/tests. */
@Composable
fun CbeMoneyTrackerTheme(
    themeMode: String = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) = BirrFlowTheme(themeMode = themeMode, content = content)
