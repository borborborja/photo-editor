package com.hinnka.mycamera.fossin

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.hinnka.mycamera.ui.theme.Typography

private val lightEditor =
    lightColorScheme(
        primary = Color(0xFF006850),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFBDF4DE),
        onPrimaryContainer = Color(0xFF003C2B),
        secondary = Color(0xFF456459),
        secondaryContainer = Color(0xFFC9EBDD),
        onSecondaryContainer = Color(0xFF0F382B),
        background = Color(0xFFF3F6F5),
        onBackground = Color(0xFF121D1A),
        surface = Color.White,
        surfaceContainer = Color(0xFFEBF0EF),
        surfaceContainerHigh = Color(0xFFF8FAF9),
        surfaceVariant = Color(0xFFE2EBE7),
        onSurface = Color(0xFF121D1A),
        onSurfaceVariant = Color(0xFF4F605B),
        outline = Color(0xFF64756F),
        outlineVariant = Color(0xFFCEDAD5),
    )

private val darkEditor =
    darkColorScheme(
        primary = Color(0xFF84E6C3),
        onPrimary = Color(0xFF003829),
        primaryContainer = Color(0xFF174D3E),
        onPrimaryContainer = Color(0xFFA8F5D7),
        secondary = Color(0xFFABD0C1),
        secondaryContainer = Color(0xFF214E40),
        onSecondaryContainer = Color(0xFFBDF4DE),
        background = Color(0xFF0C0F10),
        onBackground = Color(0xFFF3F6F5),
        surface = Color(0xFF181C1D),
        surfaceContainer = Color(0xFF222728),
        surfaceContainerHigh = Color(0xFF292F30),
        surfaceVariant = Color(0xFF282E30),
        onSurface = Color(0xFFF3F6F5),
        onSurfaceVariant = Color(0xFFB3BFBD),
        outline = Color(0xFF94A29F),
        outlineVariant = Color(0xFF424C4B),
    )

/** Keep a neutral dark surround when judging photos, independent of the library theme. */
@Composable
internal fun EditorTheme(dark: Boolean, content: @Composable () -> Unit) {
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
        view.isForceDarkAllowed = false
    }
    MaterialTheme(colorScheme = if (dark) darkEditor else lightEditor, typography = Typography, content = content)
}
