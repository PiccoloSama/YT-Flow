package pl.ytflow.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal val Background = Color(0xFF0B0B0D)
internal val SurfaceDark = Color(0xFF18181D)
internal val AccentRed = Color(0xFFFF3434)
internal val MutedText = Color(0xFFAAAAB3)

@Composable
internal fun YtFlowTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = AccentRed,
            onPrimary = Color.White,
            background = Background,
            surface = SurfaceDark,
            onBackground = Color.White,
            onSurface = Color.White
        ),
        content = content
    )
}
