package com.example.pocketagent.presentation.theme

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/** Fixed fallback palette for devices without dynamic color (Android 11 and lower). */
internal val PocketAgentDarkColors =
    darkColorScheme(
        primary = Purple80,
        secondary = PurpleGrey80,
        tertiary = Pink80,
    )

internal val PocketAgentLightColors =
    lightColorScheme(
        primary = Purple40,
        secondary = PurpleGrey40,
        tertiary = Pink40,
    )

/**
 * Picks the color scheme (spec: app-navigation, "Light and dark theme"):
 * dynamic (wallpaper-based) colors on Android 12+, otherwise the fixed palette above.
 */
internal fun pocketAgentColorScheme(
    darkTheme: Boolean,
    dynamicColor: Boolean,
    context: Context,
): ColorScheme =
    when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> {
            PocketAgentDarkColors
        }

        else -> {
            PocketAgentLightColors
        }
    }

/** App theme: follows the system light/dark setting by default. */
@Composable
fun PocketAgentTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = pocketAgentColorScheme(darkTheme, dynamicColor, LocalContext.current),
        typography = Typography,
        content = content,
    )
}
