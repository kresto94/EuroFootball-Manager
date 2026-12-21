package efm.season

import efm.gen.WorldGenerator
import java.time.LocalDate
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class NationalTest {
    @Test
    fun `liga federacji jesienia przerwy w ligach i wystepy w kadrze`() {
        val w = WorldGenerator(21).generate()
        val game = Game(w, LocalDate.of(2026, 7, 1))
        val nt = game.national
        assertEquals(49, nt.teams.size)
        assertTrue(nt.nationsGroups.isNotEmpty())
        val eloBefore = nt.teams.values.associate { it.code to it.elo }
        // Soboty okien reprezentacyjnych: bez meczów w dwóch najwyższych ligach.
        val breakSat = NationalCalendar.windows(2026).filter { it.first.monthValue >= 9 }.map { it.first.plusDays(2) }
        for (ls in game.seasons.values) {
            if (w.league(ls.leagueId).level > 2) continue
            assertTrue(ls.fixtures.none { it.date in breakSat }, "${w.league(ls.leagueId).fullName} gra w przerwie reprezentacyjnej")
        }
        while (game.date.isBefore(LocalDate.of(2026, 11, 20))) game.advanceDay()
        val nations = nt.fixtures.filter { it.comp == NtComp.NATIONS }
        assertTrue(nations.isNotEmpty() && nations.all { it.played })
        // Każda drużyna z dywizji A–C rozegrała 4 albo 6 meczów (grupy 3- i 4-zespołowe), wszystkie mecze w oknach.
        val windowDays = NationalCalendar.windows(2026).flatMap { listOf(it.first, it.second) }.toSet()
        assertTrue(nt.fixtures.filter { it.played }.all { it.date in windowDays })
        for (t in nt.teams.values.filter { it.division >= 0 }) {
            val n = nations.count { it.involves(t.code) }
            assertTrue(n == 4 || n == 6, "${t.code}: $n meczów")
        }
        assertNotNull(nt.history.firstOrNull { it.comp == NtComp.NATIONS })
        // Ligi tła (kraje nieaktywne) też mają urazy i zawieszenia.
        val bg = w.clubs.filter { it.countryCode !in w.activeCountries }.flatMap { w.squad(it) }
        assertTrue(bg.count { it.injuryDays > 0 } > 50, "urazy w tle: ${bg.count { it.injuryDays > 0 }}")
        assertTrue(bg.count { it.suspendedMatches > 0 } > 10, "zawieszenia w tle: ${bg.count { it.suspendedMatches > 0 }}")
        assertTrue(nt.teams.values.count { it.elo != eloBefore.getValue(it.code) } > 40)
        assertTrue(w.players.count { it.caps > 0 } > 500)
        // Najlepsi Anglicy grają w kadrze.
        val englandBest = w.players.filter { it.nationality == "ENG" }.sortedByDescending { it.ca }.take(5)
        assertTrue(englandBest.count { it.caps > 0 } >= 3)

        // Dowołanie za kontuzjowanego: ta sama formacja, kadra tej samej wielkości, bez powtórek.
        val eng = nt.teams.getValue("ENG")
        val size = eng.callups.size
        val hurt = eng.callups.map { w.player(it) }.first { it.mainPosition != efm.model.Position.GK }
        hurt.injuryDays = 30
        nt.replaceInjured(hurt, game.date)
        assertTrue(hurt.id !in eng.callups)
        assertEquals(size, eng.callups.size)
        assertEquals(size, eng.callups.toSet().size)
        val sub = w.player(eng.callups.last())
        assertEquals(hurt.mainPosition.line, sub.mainPosition.line)
        assertTrue(sub.nationality == "ENG" && sub.injuryDays == 0)
    }

    @Test
    fun `eliminacje i mistrzostwa europy 24 druzyny i mistrz`() {
        val w = WorldGenerator(23).generate()
        val game = Game(w, LocalDate.of(2026, 7, 1), parallel = false)
        val nt = game.national
        val rng = Random(1)
        var d = LocalDate.of(2026, 12, 31)
        while (d.isBefore(LocalDate.of(2028, 7, 15))) {
            d = d.plusDays(1)
            nt.day(d, rng)
            if (d == LocalDate.of(2027, 12, 1)) {
                assertEquals(24, nt.euroQualified.toSet().size, "awansujący: ${nt.euroQualified}")
                assertTrue(nt.euroHost != null && nt.euroHost in nt.euroQualified)
            }
        }
        val euro = nt.history.firstOrNull { it.comp == NtComp.EURO }
        assertNotNull(euro, "brak mistrza Europy")
        val final = nt.fixtures.filter { it.comp == NtComp.EURO && it.stage == "finał" }
        assertTrue(final.isEmpty() || final.single().winner == euro.winner)
        // Turniej finałowy Ligi Federacji 2027 (edycja 2026 bez finałów) i edycja 2028 z finałami w 2029 – tu tylko sprawdzamy, że ranking żyje.
        assertTrue(nt.ranking().first().elo > nt.ranking().last().elo + 300)
    }
}
