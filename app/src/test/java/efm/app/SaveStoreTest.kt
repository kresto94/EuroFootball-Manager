package efm.app

import efm.gen.WorldGenerator
import efm.season.Game
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.time.LocalDate

/** Sloty zapisu: rotacyjne kopie z kolejnych tygodni, przywracanie, eksport i import, migracja starego zapisu. */
class SaveStoreTest {
    @Test
    fun kopieEksportImport() {
        val dir = Files.createTempDirectory("efm-saves").toFile()
        val store = SaveStore(dir)
        val game = Game(WorldGenerator(5).generatePoland(), LocalDate.of(2026, 7, 1), parallel = false)
        // Cztery zapisy w czterech tygodniach (dwa pierwsze w tym samym tygodniu: bez nowej kopii).
        store.write(1, game)
        store.write(1, game)
        assertEquals(0, store.slots()[0].backups.size)
        for (i in 1..4) { val target = game.date.plusDays(7); while (game.date < target) game.continueGame(1); store.write(1, game) }
        val slot = store.slots()[0]
        assertEquals(3, slot.backups.size)
        assertTrue(slot.backups[0].date.isAfter(slot.backups[1].date))
        assertTrue(slot.save!!.date.isAfter(slot.backups[0].date))
        val newestBackup = slot.backups[0].date

        // Przywrócenie: kopia staje się zapisem, a zapis – najnowszą kopią.
        val before = slot.save!!.date
        store.restore(1, 1)
        assertEquals(newestBackup, store.info(1)!!.date)
        assertEquals(before, store.slots()[0].backups[0].date)

        // Eksport i import do pustego slotu.
        val out = ByteArrayOutputStream()
        store.export(1, out)
        assertNull(store.info(2))
        store.import(2, ByteArrayInputStream(out.toByteArray()))
        assertEquals(store.info(1)!!.date, store.info(2)!!.date)
        assertEquals(store.read(2).date, store.info(2)!!.date)
        // Plik, który nie jest zapisem, nie psuje slotu.
        val failed = runCatching { store.import(2, ByteArrayInputStream("nie zapis".toByteArray())) }
        assertTrue(failed.isFailure)
        assertEquals(store.info(1)!!.date, store.info(2)!!.date)

        store.delete(2)
        assertNull(store.info(2))
        dir.deleteRecursively()
    }

    @Test
    fun migracjaStaregoZapisu() {
        val dir = Files.createTempDirectory("efm-old").toFile()
        val game = Game(WorldGenerator(6).generatePoland(), LocalDate.of(2026, 7, 1), parallel = false)
        File(dir, "kariera.efm").outputStream().use { efm.season.SaveGame.write(game, it) }
        val store = SaveStore(dir)
        store.migrate()
        assertEquals(game.date, store.info(1)!!.date)
        assertTrue(!File(dir, "kariera.efm").exists())
        dir.deleteRecursively()
    }
}
