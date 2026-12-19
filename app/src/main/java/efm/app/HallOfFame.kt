package efm.app

import java.io.File

/**
 * Galeria sław (GDD: Kariera menedżera): wpisy menedżerów po emeryturze, wspólne dla wszystkich karier na telefonie
 * (osobny plik, nie część zapisu, więc zostaje po usunięciu kariery). Jeden wpis na linię.
 */
class HallOfFame(dir: File) {
    private val file = File(dir, "galeria_slaw.txt")

    fun entries(): List<String> = if (file.exists()) file.readLines().filter { it.isNotBlank() } else emptyList()

    fun add(entry: String) { file.appendText(entry.replace('\n', ' ').trim() + "\n") }
}
