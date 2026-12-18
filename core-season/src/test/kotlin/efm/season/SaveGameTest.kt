package efm.season

import efm.gen.WorldGenerator
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SaveGameTest {
    @Test
    fun `zapis i odczyt daja te sama gre ktora toczy sie dalej tak samo`() {
        val w = WorldGenerator(77).generate()
        val game = Game(w, LocalDate.of(2026, 7, 1), parallel = false)
        val club = w.clubs.first { it.countryCode == "POL" && w.league(it).level == 1 }
        game.takeControl(club.id)
        repeat(3) { game.advanceWeek() }

        val bytes = ByteArrayOutputStream().also { SaveGame.write(game, it) }.toByteArray()
        val info = SaveGame.readInfo(ByteArrayInputStream(bytes))
        assertEquals(game.date, info.date)
        assertEquals(club.name, info.clubName)
        val copy = SaveGame.read(ByteArrayInputStream(bytes))

        assertEquals(game.date, copy.date)
        assertEquals(game.userClubId, copy.userClubId)
        assertEquals(w.players.size, copy.world.players.size)
        assertEquals(game.inbox.total, copy.inbox.total)
        val table = game.season(w.league(club)).table.standings().map { it.clubId to it.points }
        assertEquals(table, copy.season(copy.world.league(copy.world.club(club.id))).table.standings().map { it.clubId to it.points })
        assertEquals(w.club(club.id).balance, copy.world.club(club.id).balance)
        assertTrue(copy.userManager!!.isUser)
        assertTrue(copy.world.manager(copy.world.club(club.id)) === copy.userManager)

        // Obie gry grają dalej tak samo (ten sam stan i te same ziarna meczów).
        repeat(2) { game.advanceWeek(); copy.advanceWeek() }
        assertEquals(game.date, copy.date)
        val a = game.season(w.league(club)).table.standings().map { it.clubId to it.points }
        val b = copy.season(copy.world.league(copy.world.club(club.id))).table.standings().map { it.clubId to it.points }
        assertEquals(a, b)
        println("Zapis: ${bytes.size / 1024} KB, zawodników ${w.players.size}")
    }
}
