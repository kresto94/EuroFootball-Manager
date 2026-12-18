package efm.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Ciemny motyw „stadion nocą”: zieleń murawy, złote akcenty. */
val Pitch = Color(0xFF2E7D32)
val PitchDark = Color(0xFF276B2B)
val Gold = Color(0xFFFFD54F)
val Good = Color(0xFF81C784)
val Bad = Color(0xFFE57373)
val Muted = Color(0xFF9AA79F)

private val scheme = darkColorScheme(
    primary = Color(0xFF66BB6A),
    onPrimary = Color(0xFF0B1F0D),
    primaryContainer = Color(0xFF1B5E20),
    onPrimaryContainer = Color(0xFFC8E6C9),
    secondary = Gold,
    onSecondary = Color(0xFF2B2000),
    secondaryContainer = Color(0xFF4A3F12),
    onSecondaryContainer = Color(0xFFFFECB3),
    background = Color(0xFF0F1A14),
    onBackground = Color(0xFFE3EDE5),
    surface = Color(0xFF15221A),
    onSurface = Color(0xFFE3EDE5),
    surfaceVariant = Color(0xFF203127),
    onSurfaceVariant = Color(0xFFB9C8BD),
    surfaceContainer = Color(0xFF1A2A20),
    surfaceContainerHigh = Color(0xFF213328),
    surfaceContainerHighest = Color(0xFF283C30),
    outline = Color(0xFF4F6356),
    error = Bad,
)

@Composable
fun EfmTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, content = content)
}
