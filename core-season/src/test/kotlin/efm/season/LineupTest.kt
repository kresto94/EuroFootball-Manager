package efm.season

import efm.gen.WorldGenerator
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LineupTest {
    @Test
    fun `sklad gracza jest zapamietany, a niedostepny zawodnik zastapiony`() {
        val w = WorldGenerator(91).generate()
        val game = Game(w, LocalDate.of(2026, 7, 1), parallel = false)
        val club = w.clubs.first { it.countryCode == "POL" && w.league(it).level == 1 }
        game.takeControl(club.id)

        val suggested = game.suggestedSheet()
        // Gracz zamienia najlepszego napastnika z ostatnim rezerwowym z ławki.
        val eleven = suggested.players.toMutableList()
        val bench = suggested.bench.toMutableList()
        val swapIn = bench.last()
        val swapOut = eleven[10]
        eleven[10] = swapIn; bench[bench.size - 1] = swapOut
        game.setUserLineup(eleven, bench)

        val mine = game.suggestedSheet()
        assertEquals(eleven.map { it.id }, mine.players.map { it.id })
        assertEquals(bench.map { it.id }, mine.bench.map { it.id })

        // Kontuzja: tylko ten slot się zmienia, reszta składu zostaje.
        val hurt = eleven[3]
        hurt.injuryDays = 10
        val after = game.suggestedSheet()
        assertFalse(after.players.any { it.id == hurt.id })
        for (i in 0 until 11) if (i != 3) assertEquals(eleven[i].id, after.players[i].id)
        assertEquals(9, after.bench.size)
        assertTrue(after.bench.none { b -> after.players.any { it.id == b.id } })

        // Skład przetrwa zapis i odczyt.
        val bytes = ByteArrayOutputStream().also { SaveGame.write(game, it) }.toByteArray()
        val copy = SaveGame.read(ByteArrayInputStream(bytes))
        assertEquals(game.userLineup, copy.userLineup)
        assertEquals(game.userBench, copy.userBench)

        // Powrót do asystenta.
        game.setUserLineup(null, null)
        hurt.injuryDays = 0
        assertEquals(suggested.players.map { it.id }, game.suggestedSheet().players.map { it.id })
    }
}
