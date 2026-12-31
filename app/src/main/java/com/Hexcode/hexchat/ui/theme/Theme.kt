package com.Hexcode.hexchat.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat

private val HexGreen = Color(0xFF1E8763)
private val HexGreenDark = Color(0xFF15614A)
private val HexBubbleMe = Color(0xFFDCF8C6)
private val HexBubbleMeDark = Color(0xFF225044)
private val HexBubbleOther = Color(0xFFFFFFFF)
private val HexBubbleOtherDark = Color(0xFF262D31)
private val HexBackground = Color(0xFFECE5DD)
private val HexBackgroundDark = Color(0xFF0B141A)

private val LightColors = lightColorScheme(
    primary = HexGreen,
    secondary = HexGreenDark,
    background = HexBackground,
    surface = HexBubbleOther,
    surfaceVariant = HexBubbleMe
)

private val DarkColors = darkColorScheme(
    primary = HexGreenDark,
    secondary = HexGreen,
    background = HexBackgroundDark,
    surface = HexBubbleOtherDark,
    surfaceVariant = HexBubbleMeDark
)

@Composable
fun HexchatTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    val view = androidx.compose.ui.platform.LocalView.current
    if (!view.isInEditMode) {
        val context = view.context
        if (context is Activity) {
            context.window.statusBarColor = colorScheme.primary.toArgb()
            WindowCompat.getInsetsController(context.window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }
    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}

val OutgoingBubbleColor @Composable get() = if (isSystemInDarkTheme()) HexBubbleMeDark else HexBubbleMe
val IncomingBubbleColor @Composable get() = if (isSystemInDarkTheme()) HexBubbleOtherDark else HexBubbleOther
