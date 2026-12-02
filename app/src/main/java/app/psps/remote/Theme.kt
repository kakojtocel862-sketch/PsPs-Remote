package app.psps.remote

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Dark = darkColorScheme(
    primary = Color(0xFFB8C3FF), onPrimary = Color(0xFF0F1F78),
    primaryContainer = Color(0xFF2E3C94), onPrimaryContainer = Color(0xFFDDE1FF),
    secondaryContainer = Color(0xFF444559), onSecondaryContainer = Color(0xFFE0E1F9),
    surface = Color(0xFF121318), onSurface = Color(0xFFE4E1E9),
    surfaceContainer = Color(0xFF1F1F25), surfaceContainerHigh = Color(0xFF292A2F),
    error = Color(0xFFFFB4AB),
)
private val Light = lightColorScheme(
    primary = Color(0xFF4355B9), onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE1FF), onPrimaryContainer = Color(0xFF00105C),
    secondaryContainer = Color(0xFFE0E1F9), onSecondaryContainer = Color(0xFF181A2C),
    surface = Color(0xFFFBF8FF), onSurface = Color(0xFF1B1B21),
    surfaceContainer = Color(0xFFEFEDF4), surfaceContainerHigh = Color(0xFFE9E7EF),
    error = Color(0xFFBA1A1A),
)

/** Цвета из обоев на Android 12+, иначе фирменная палитра PsPs. */
@Composable
fun PspsTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
