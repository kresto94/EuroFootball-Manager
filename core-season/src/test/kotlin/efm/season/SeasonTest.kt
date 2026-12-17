package efm.season

import efm.gen.WorldGenerator
import efm.model.SimLevel
import java.time.LocalDate
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SeasonTest {
    @Test
    fun `terminarz kazdy z kazdym mecz i rewanz`() {
        for (n in listOf(10, 16, 17, 18, 24)) {
            val teams = (0 until n).toList()
            val rounds = RoundRobin.doubleRoundRobin(teams, Random(1))
            val pairs = rounds.flatten()
            assertEquals(n * (n - 1), pairs.size, "n=$n")
            assertEquals(n * (n - 1), pairs.toSet().size, "każda para (gospodarz, gość) raz, n=$n")
            for (round in rounds) {
                val ids = round.flatMap { listOf(it.first, it.second) }
                assertEquals(ids.size, ids.toSet().size, "drużyna dwa razy w kolejce, n=$n")
            }
            for (t in teams) assertEquals(n - 1, pairs.count { it.first == t }, "mecze u siebie, n=$n")
        }
    }

    @Test
    fun `sezon polski konczy sie awansami i spadkami bez zmiany wielkosci lig`() {
        val world = WorldGenerator(seed = 5).generatePoland()
        val sizes = world.leagues.associate { it.id to it.clubIds.size }
        val game = Game(world, LocalDate.of(2026, 7, 1), parallel = false)
        var weeks = 0
        while (game.history.none { it.countryCode == "POL" } && weeks < 60) { game.advanceWeek(); weeks++ }
        assertTrue(weeks < 60, "sezon nie skończył się w 60 tygodni")

        assertEquals(sizes, world.leagues.associate { it.id to it.clubIds.size })
        val ek = world.leagues.first { it.level == 1 }
        val l1 = world.leagues.first { it.level == 2 }
        val out = game.history.first { it.leagueId == ek.id }
        val up = game.history.first { it.leagueId == l1.id }
        assertEquals(3, out.relegated.size)
        assertEquals(3, up.promoted.size)
        assertTrue(up.promoted.all { world.club(it).leagueId == ek.id }, "beniaminkowie w Ekstraklasie")
        assertTrue(out.relegated.all { world.club(it).leagueId == l1.id }, "spadkowicze w I lidze")
        // Każdy klub w dokładnie jednej lidze, a jego leagueId zgadza się z listą ligi.
        val all = world.leagues.flatMap { l -> l.clubIds.map { it to l.id } }
        assertEquals(world.clubs.size, all.size)
        assertTrue(all.all { (c, l) -> world.club(c).leagueId == l })
        // Nowy sezon ma pełny terminarz.
        assertTrue(world.leagues.all { game.season(it).fixtures.isNotEmpty() && !game.season(it).finished })
    }

    @Test
    fun `tryb posredni daje strzelcow i minuty, tlo tylko wynik`() {
        val world = WorldGenerator(seed = 9).generatePoland()
        val game = Game(world, LocalDate.of(2026, 7, 1), parallel = false)
        repeat(8) { game.advanceWeek() }
        val iv = world.leagues.first { it.level == 5 }
        assertEquals(SimLevel.INTERMEDIATE, world.simLevel(iv))
        val s = game.season(iv)
        val goals = s.fixtures.filter { it.played }.sumOf { it.homeGoals + it.awayGoals }
        assertEquals(goals, s.playerStats.values.sumOf { it.goals })
        assertTrue(s.playerStats.values.any { it.minutes in 1..89 }, "zmiennicy z niepełnymi minutami")
    }

    @Test
    fun `kalendarz miesci wszystkie kolejki`() {
        val world = WorldGenerator(seed = 3).generate()
        val game = Game(world, LocalDate.of(2026, 7, 1))
        for (league in world.leagues) {
            val f = game.season(league).fixtures
            val n = league.clubIds.size
            assertEquals(n * (n - 1), f.size, league.fullName)
            assertTrue(f.groupBy { it.round }.values.all { r -> r.map { it.date }.toSet().size == 1 }, league.fullName)
        }
        assertEquals(1726, world.clubs.size)
    }
}
