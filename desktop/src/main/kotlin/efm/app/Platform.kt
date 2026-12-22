package efm.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

// Elementy zależne od platformy (wersja na Windowsa). Ten sam zestaw funkcji ma aplikacja na Androida (app/src/android).

/** Odpowiedniki przycisku Wstecz z Androida: klawisz Esc wywołuje ostatni aktywny. */
object DesktopBack {
    class Entry(var enabled: Boolean, var onBack: () -> Unit)
    private val entries = ArrayList<Entry>()
    fun add(e: Entry) { entries += e }
    fun remove(e: Entry) { entries -= e }
    /** Esc: ostatnio dodany aktywny; zwraca false, gdy żaden nie obsłużył. */
    fun back(): Boolean {
        val e = entries.lastOrNull { it.enabled } ?: return false
        e.onBack(); return true
    }
}

@Composable
fun PlatformBackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    val entry = remember { DesktopBack.Entry(enabled, onBack) }
    SideEffect { entry.enabled = enabled; entry.onBack = onBack }
    DisposableEffect(entry) {
        DesktopBack.add(entry)
        onDispose { DesktopBack.remove(entry) }
    }
}

/** Komunikat nad otwartym oknem dialogowym: pokazuje go DialogToastHost w oknie gry. */
object DesktopToast {
    var message by mutableStateOf<String?>(null)
    var serial by mutableStateOf(0)
    fun show(msg: String) { message = msg; serial++ }
}

@Composable
fun rememberDialogToast(): (String) -> Unit = remember { { msg: String -> DesktopToast.show(msg) } }

fun logError(msg: String, e: Throwable) {
    System.err.println("EFM: $msg"); e.printStackTrace()
}

class SaveFilePickers(val export: (suggestedName: String) -> Unit, val import: () -> Unit)

/** Eksport i import zapisu przez okno wyboru pliku systemu Windows. */
@Composable
fun rememberSaveFilePickers(
    onExport: (open: () -> OutputStream?) -> Unit,
    onImport: (open: () -> InputStream?) -> Unit,
): SaveFilePickers {
    val exp by rememberUpdatedState(onExport)
    val imp by rememberUpdatedState(onImport)
    return remember {
        SaveFilePickers(
            export = { name -> chooseFile("Eksport zapisu", name, FileDialog.SAVE)?.let { f -> exp { FileOutputStream(f) } } },
            import = { chooseFile("Import zapisu", null, FileDialog.LOAD)?.let { f -> imp { FileInputStream(f) } } },
        )
    }
}

private fun chooseFile(title: String, name: String?, mode: Int): File? {
    val d = FileDialog(null as Frame?, title, mode)
    if (name != null) d.file = name
    d.isVisible = true
    val file = d.file ?: return null
    return File(d.directory, file)
}
