package efm.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import efm.app.GameController
import efm.app.Screen

@Composable
fun AppRoot(c: GameController) {
    val screen by c.screen.collectAsState()
    val busy by c.busy.collectAsState()
    val version by c.version.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) {
        c.toasts.collect {
            if (c.dialogDepth > 0) android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show()
            else snackbar.showSnackbar(it)
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            // Mecz na żywo zajmuje cały ekran także wtedy, gdy wątek gry czeka na jego koniec.
            val live = screen as? Screen.Live
            when {
                live != null -> MatchScreen(c, live.session)
                busy != null && screen !is Screen.Title && screen !is Screen.NewGame -> Unit
                else -> when (val s = screen) {
                    is Screen.Title -> TitleScreen(c, s.slots)
                    is Screen.NewGame -> NewGameScreen(c, s.world, s.continuing)
                    Screen.Hub -> c.game?.let { HubScreen(c, it, version) }
                    is Screen.PreMatch -> c.game?.let { PreMatchScreen(c, it, s) }
                    is Screen.CallUps -> c.game?.let { CallUpScreen(c, it, s.code, s.size) }
                    is Screen.Result -> ResultScreen(c, s)
                    is Screen.Live -> Unit
                }
            }
            if (live == null) busy?.let { BusyOverlay(it.text, it.date?.pl(), if (it.canStop) ({ c.requestStop() }) else null, it.stopping) }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).safeDrawingPadding())
        }
    }
    BackHandler(enabled = screen is Screen.Result) { c.closeResult() }
}

@Composable
private fun BusyOverlay(text: String, date: String?, onStop: (() -> Unit)?, stopping: Boolean) {
    Box(
        Modifier.fillMaxSize().background(Color(0xE60F1A14)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CircularProgressIndicator()
            Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
            if (date != null) Text(date, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.secondary)
            if (onStop != null) {
                if (stopping) Text("Zatrzymuję po bieżącym dniu…", color = Muted)
                else OutlinedButton(onStop) { Text("Zatrzymaj") }
            }
        }
    }
}
