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

private val StreamVaultLightColorScheme = lightColorScheme(
    primary = StreamBlue,
    onPrimary = Color.White,
    primaryContainer = StreamBlueContainerLight,
    onPrimaryContainer = StreamBlue,
    secondary = StreamBlue,
    onSecondary = Color.White,
    secondaryContainer = StreamBlueContainerLight,
    onSecondaryContainer = StreamBlue,
    tertiary = ShieldEmerald,
    onTertiary = Color.White,
    tertiaryContainer = ShieldEmeraldContainerLight,
    onTertiaryContainer = Color(0xFF047857),
    background = LightBg,
    onBackground = LightInkPrimary,
    surface = LightSurface,
    onSurface = LightInkPrimary,
    surfaceVariant = LightSurfaceSubtle,
    onSurfaceVariant = LightInkSecondary,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = SignalCrimsonDark,
    onError = Color.White,
)

private val StreamVaultDarkColorScheme = darkColorScheme(
    primary = StreamBlueLight,
    onPrimary = Color(0xFF0A192F),
    primaryContainer = StreamBlueContainerDark,
    onPrimaryContainer = StreamBlueLight,
    secondary = StreamBlueLight,
    onSecondary = Color(0xFF0A192F),
    secondaryContainer = StreamBlueContainerDark,
    onSecondaryContainer = StreamBlueLight,
    tertiary = ShieldEmerald,
    onTertiary = Color(0xFF002114),
    tertiaryContainer = ShieldEmeraldContainerDark,
    onTertiaryContainer = Color(0xFFA7F3D0),
    background = DarkBg,
    onBackground = DarkInkPrimary,
    surface = DarkSurface,
    onSurface = DarkInkPrimary,
    surfaceVariant = DarkSurfaceSubtle,
    onSurfaceVariant = DarkInkSecondary,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = SignalCrimson,
    onError = Color.White,
)

val StreamVaultShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun StreamVaultTheme(
    darkThemeOverride: Boolean? = false,
    content: @Composable () -> Unit,
) {
    val useDark = darkThemeOverride ?: isSystemInDarkTheme()
    val colorScheme = if (useDark) StreamVaultDarkColorScheme else StreamVaultLightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !useDark
                isAppearanceLightNavigationBars = !useDark
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = StreamVaultTypography,
        shapes = StreamVaultShapes,
        content = content
    )
}
