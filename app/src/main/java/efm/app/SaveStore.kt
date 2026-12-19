package efm.app

import efm.season.Game
import efm.season.SaveGame
import efm.season.SaveInfo
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** Stan slotu zapisu dla menu: główny zapis i kopie (najnowsza pierwsza). */
data class SlotInfo(val slot: Int, val save: SaveInfo?, val backups: List<SaveInfo>)

/**
 * Zapisy gry (GDD: Zapis i odczyt): [SLOTS] niezależne kariery, każda z [BACKUPS] rotacyjnymi kopiami z kolejnych
 * tygodni gry, eksport do pliku i import z pliku. Plik główny: `saves/slotN/kariera.efm`, kopie `kopia1.efm` (najnowsza)
 * … `kopia3.efm`. Zapis idzie do pliku tymczasowego i dopiero potem podmienia główny, więc przerwany zapis nie psuje
 * kariery. Kopia powstaje z poprzedniego zapisu głównego, gdy nowy zapis jest już z kolejnego tygodnia gry.
 */
class SaveStore(private val root: File) {
    private val savesDir = File(root, "saves")

    private fun dir(slot: Int) = File(savesDir, "slot$slot").also { it.mkdirs() }
    fun file(slot: Int) = File(dir(slot), "kariera.efm")
    private fun backup(slot: Int, n: Int) = File(dir(slot), "kopia$n.efm")

    /** Zapis sprzed slotów (jeden plik `kariera.efm`) trafia do slotu 1. */
    fun migrate() {
        val old = File(root, "kariera.efm")
        if (old.exists() && !file(1).exists()) old.renameTo(file(1))
    }

    private fun readInfo(f: File): SaveInfo? =
        if (!f.exists()) null else runCatching { f.inputStream().buffered().use { SaveGame.readInfo(it) } }.getOrNull()

    fun info(slot: Int): SaveInfo? = readInfo(file(slot))

    fun slots(): List<SlotInfo> = (1..SLOTS).map { s -> SlotInfo(s, info(s), (1..BACKUPS).mapNotNull { readInfo(backup(s, it)) }) }

    fun read(slot: Int): Game = file(slot).inputStream().buffered(1 shl 16).use { SaveGame.read(it) }.also { it.afterLoad() }


    fun write(slot: Int, game: Game) {
        val tmp = File(dir(slot), "kariera.efm.tmp")
        tmp.outputStream().buffered(1 shl 16).use { SaveGame.write(game, it) }
        val main = file(slot)
        val previous = readInfo(main)
        // Nowy tydzień gry: poprzedni zapis (koniec poprzedniego tygodnia) staje się kopią.
        if (previous != null && week(previous.date) != week(game.date)) pushBackup(slot)
        if (!tmp.renameTo(main)) {
            main.delete()
            tmp.renameTo(main)
        }
    }

    /** Przywrócenie kopii [n]: kopia staje się zapisem głównym, a dotychczasowy zapis – najnowszą kopią. */
    fun restore(slot: Int, n: Int) {
        val b = backup(slot, n)
        require(b.exists()) { "Brak kopii $n" }
        val tmp = File(dir(slot), "przywracanie.tmp")
        b.copyTo(tmp, overwrite = true)
        pushBackup(slot)
        tmp.renameTo(file(slot))
    }

    fun delete(slot: Int) { dir(slot).listFiles()?.forEach { it.delete() } }

    fun export(slot: Int, out: OutputStream) { file(slot).inputStream().use { it.copyTo(out) } }

    /** Import pliku zapisu do slotu: sprawdza nagłówek i wersję, dopiero potem podmienia zapis. */
    fun import(slot: Int, input: InputStream): SaveInfo {
        val tmp = File(dir(slot), "import.tmp")
        tmp.outputStream().use { input.copyTo(it) }
        val info = readInfo(tmp)
        if (info == null || info.version != SaveGame.VERSION) {
            tmp.delete()
            throw IllegalArgumentException(if (info == null) "To nie jest plik zapisu gry." else "Zapis z innej wersji gry (${info.version}).")
        }
        pushBackup(slot)
        tmp.renameTo(file(slot))
        return info
    }

    /** Zapis główny staje się najnowszą kopią, najstarsza kopia znika. */
    private fun pushBackup(slot: Int) {
        val main = file(slot)
        if (!main.exists()) return
        backup(slot, BACKUPS).delete()
        for (n in BACKUPS - 1 downTo 1) backup(slot, n).takeIf { it.exists() }?.renameTo(backup(slot, n + 1))
        main.renameTo(backup(slot, 1))
    }

    private fun week(d: java.time.LocalDate) = Math.floorDiv(d.toEpochDay() + 3, 7)

    companion object {
        const val SLOTS = 3
        const val BACKUPS = 3
    }
}
