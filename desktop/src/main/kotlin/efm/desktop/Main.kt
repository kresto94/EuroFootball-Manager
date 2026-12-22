package efm.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import efm.app.DesktopBack
import efm.app.DesktopToast
import efm.app.GameController
import efm.app.ui.AppRoot
import efm.app.ui.EfmTheme
import kotlinx.coroutines.delay
import java.awt.Dimension
import java.io.File

/** Katalog zapisów: %APPDATA%\EuroFootballManager na Windowsie (w innym systemie katalog domowy). */
fun dataDir(): File =
    File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "EuroFootballManager").apply { mkdirs() }

/** Ikona okna i paska zadań (ta sama co w instalatorze, desktop/icons/icon.ico). */
private val appIcon: BitmapPainter? = object {}.javaClass.getResourceAsStream("/icon.png")?.use { BitmapPainter(loadImageBitmap(it)) }

fun main() {
    val controller = GameController(dataDir())
    application {
        Window(
            onCloseRequest = { controller.saveBeforeExit(); exitApplication() },
            state = rememberWindowState(width = 1280.dp, height = 820.dp),
            title = "EuroFootball Manager",
            icon = appIcon,
            // Esc działa jak przycisk Wstecz na telefonie.
            onPreviewKeyEvent = { e -> e.type == KeyEventType.KeyUp && e.key == Key.Escape && DesktopBack.back() },
        ) {
            LaunchedEffect(Unit) { window.minimumSize = Dimension(800, 600) }
            EfmTheme {
                Box(Modifier.fillMaxSize()) {
                    AppRoot(controller)
                    DialogToastHost()
                }
            }
        }
    }
}

/** Komunikat na dole okna, nad oknami dialogowymi (odpowiednik Toast z Androida), znika po 3,5 s. */
@Composable
private fun DialogToastHost() {
    val msg = DesktopToast.message ?: return
    val serial = DesktopToast.serial
    LaunchedEffect(serial) { delay(3500); if (DesktopToast.serial == serial) DesktopToast.message = null }
    Popup(alignment = Alignment.BottomCenter, properties = PopupProperties(focusable = false)) {
        Box(Modifier.padding(bottom = 48.dp).widthIn(max = 560.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xEE222222)).padding(14.dp)) {
            Text(msg, color = Color.White)
        }
    }
}
