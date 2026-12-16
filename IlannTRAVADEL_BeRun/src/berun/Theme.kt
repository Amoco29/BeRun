package berun

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF1B2C6B),
    onPrimary = Color.White,
    background = Color(0xFFCDCBCB),
    surfaceVariant = Color(0xFFE3EBE7),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7FB3D6),
    onPrimary = Color(0xFF003824),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}