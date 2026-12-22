package efm.app

import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.io.InputStream
import java.io.OutputStream

// Elementy zależne od platformy (wersja na Androida). Ten sam zestaw funkcji ma moduł desktop (Windows).

/** Systemowy przycisk Wstecz. */
@Composable
fun PlatformBackHandler(enabled: Boolean = true, onBack: () -> Unit) = BackHandler(enabled, onBack)

/** Komunikat widoczny nad otwartym oknem dialogowym (snackbar chowa się pod oknem): systemowy Toast. */
@Composable
fun rememberDialogToast(): (String) -> Unit {
    val context = LocalContext.current
    return remember(context) { { msg: String -> Toast.makeText(context, msg, Toast.LENGTH_LONG).show() } }
}

fun logError(msg: String, e: Throwable) { Log.e("EFM", msg, e) }

/** Eksport i import zapisu przez systemowe okno plików. */
class SaveFilePickers(val export: (suggestedName: String) -> Unit, val import: () -> Unit)

@Composable
fun rememberSaveFilePickers(
    onExport: (open: () -> OutputStream?) -> Unit,
    onImport: (open: () -> InputStream?) -> Unit,
): SaveFilePickers {
    val context = LocalContext.current
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) onExport { context.contentResolver.openOutputStream(uri) }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImport { context.contentResolver.openInputStream(uri) }
    }
    return SaveFilePickers({ exporter.launch(it) }, { importer.launch(arrayOf("*/*")) })
}
