package efm.season

import efm.gen.WorldGenerator
import efm.model.Club
import efm.model.Position
import efm.model.SimLevel
import java.time.LocalDate
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DevelopmentTest {
    private val world = WorldGenerator(seed = 11).generatePoland()

    private fun goodClub() = Club(0, "Test", "TST", "Miasto", "Region", "POL", 70, "#ffffff", "#000000", 5000,
        trainingFacilities = 8, youthFacilities = 8, coaching = 15)

    @Test
    fun `mlody talent z gra w kazdym tygodniu rosnie a nie przekracza PA`() {
        val p = world.players.first { it.age == 17 && it.pa - it.ca >= 40 }
        val start = p.ca
        val rng = Random(1)
        repeat(52 * 3) { Development.week(p, goodClub(), 90, rng); p.injuryDays = 0 }
        assertTrue(p.ca >= start + 12, "talent po 3 latach: $start -> ${p.ca}")
        assertTrue(p.ca <= p.pa)
    }

    @Test
    fun `weteran traci szybkosc i CA z wiekiem`() {
        val p = world.players.first { it.age >= 33 && it.mainPosition != Position.GK && it.pa - it.ca <= 2 }
        val pace = p[efm.model.Attr.PACE]
        val ca = p.ca
        val rng = Random(2)
        repeat(52 * 2) { Development.week(p, goodClub(), 90, rng); p.injuryDays = 0 }
        assertTrue(p[efm.model.Attr.PACE] < pace, "szybkość $pace -> ${p[efm.model.Attr.PACE]}")
        assertTrue(p.ca < ca, "CA $ca -> ${p.ca}")
    }

    @Test
    fun `rok gry kartki kontuzje zawieszenia nabor i przelom roku`() {
        val w = WorldGenerator(seed = 12).generatePoland()
        val game = Game(w, LocalDate.of(2026, 7, 1), parallel = false)
        var sawInjured = false
        var sawSuspended = false
        var yellows = 0
        var reds = 0
        repeat(53) {
            game.advanceWeek()
            if (it == 40) {
                val stats = game.seasons.values.flatMap { s -> s.playerStats.values }
                yellows = stats.sumOf { s -> s.yellows }
                reds = stats.sumOf { s -> s.reds }
            }
            sawInjured = sawInjured || w.players.any { it.injuryDays > 0 }
            sawSuspended = sawSuspended || w.players.any { it.suspendedMatches > 0 }
        }
        assertTrue(sawInjured && sawSuspended)
        assertTrue(yellows > 1000 && reds > 30, "kartki po 40 tygodniach: $yellows żółtych, $reds czerwonych")

        val r = game.lastLifecycle
        assertTrue(r.retired > 0 && r.promoted > 0 && r.intake > 0, "przełom roku: $r")
        for (club in w.clubs) {
            val squad = w.squad(club)
            assertTrue(squad.none { it.retired || it.clubId != club.id })
            val seniors = squad.filter { !it.isYouth }
            assertTrue(seniors.size in 18..Lifecycle.MAX_SENIORS, "${club.name}: ${seniors.size} seniorów")
            assertTrue(seniors.count { it.mainPosition == Position.GK } >= 2, "${club.name}: bramkarze")
        }
        assertTrue(w.freeAgents.all { w.player(it).clubId == -1 && !w.player(it).retired })
        assertEquals(w.players.size, w.players.map { it.id }.toSet().size)
        // W trybie pełnym kontuzjowani i zawieszeni nie grają: żaden nie ma minut w dniu, w którym był niedostępny,
        // co sprawdza pośrednio liczba meczów ligowych ponad limit kolejek.
        val ek = w.leagues.first { it.level == 1 }
        assertEquals(SimLevel.FULL, w.simLevel(ek))
        val rounds = (ek.clubIds.size - 1) * 2
        assertTrue(game.seasons.values.flatMap { it.playerStats.values }.all { it.apps <= rounds })
    }
}
