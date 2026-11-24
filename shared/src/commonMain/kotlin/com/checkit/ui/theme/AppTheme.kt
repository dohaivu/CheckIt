package com.checkit.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.checkit.ui.AppColorSchemeMode
import com.checkit.ui.AppThemeMode

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
    largeIncreased = RoundedCornerShape(26.dp),
    extraLargeIncreased = RoundedCornerShape(32.dp),
    extraExtraLarge = RoundedCornerShape(40.dp)
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppTheme(
    themeMode: AppThemeMode = AppThemeMode.System,
    colorSchemeMode: AppColorSchemeMode = AppColorSchemeMode.SkyBlue,
    darkTheme: Boolean = when (themeMode) {
        AppThemeMode.System -> isSystemInDarkTheme()
        AppThemeMode.Light -> false
        AppThemeMode.Dark -> true
    },
    colorScheme: ColorScheme = when (colorSchemeMode) {
        AppColorSchemeMode.Sunset -> if (darkTheme) SunsetDarkColorScheme else SunsetLightColorScheme
        AppColorSchemeMode.SkyBlue -> if (darkTheme) SkyBlueDarkColorScheme else SkyBlueLightColorScheme
        AppColorSchemeMode.SystemDefault -> if (darkTheme) darkColorScheme() else lightColorScheme()
    },
    content: @Composable () -> Unit
) {
    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        typography = Typography(),
        shapes = AppShapes,
        content = content
    )
}
