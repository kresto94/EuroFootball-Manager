package efm.sim

import efm.gen.WorldGenerator
import efm.model.World
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MatchEngineTest {
    private val world: World = WorldGenerator(seed = 7).generatePoland()
    private val engine = MatchEngine()

    private fun sheet(clubIndex: Int): TeamSheet {
        val club = world.clubs[clubIndex]
        val squad = world.squad(club).filter { !it.isYouth }
        return TeamSheet(club.name, SquadSelector.bestEleven(squad, Formation.F4231), Formation.F4231)
    }

    @Test
    fun `mecz konczy sie z sensownymi statystykami`() {
        val r = engine.play(sheet(0), sheet(1), seed = 1)
        assertTrue(r.homeGoals in 0..12 && r.awayGoals in 0..12, r.toString())
        assertTrue(r.home.shots + r.away.shots in 4..60, "strzały: ${r.home.shots}+${r.away.shots}")
        assertTrue(r.homePossession in 0.2..0.8, "posiadanie ${r.homePossession}")
        assertTrue(r.events.any { it.type == EventType.HALF_TIME })
        assertEquals(22, r.ratings.size)
    }

    @Test
    fun `ten sam seed daje ten sam mecz`() {
        val a = engine.play(sheet(2), sheet(3), seed = 99, mode = SimMode.COARSE)
        val b = engine.play(sheet(2), sheet(3), seed = 99, mode = SimMode.COARSE)
        assertEquals(a.toString(), b.toString())
        assertEquals(a.home.shots, b.home.shots)
    }

    @Test
    fun `obserwator dostaje klatke co 0,1 s`() {
        var frames = 0
        engine.play(sheet(4), sheet(5), seed = 3, observer = object : MatchObserver {
            override fun onFrame(second: Double, xs: DoubleArray, ys: DoubleArray, ballX: Double, ballY: Double, ballZ: Double) {
                frames++
                assertTrue(ballX in -30.0..135.0 && ballY in -30.0..98.0)
            }
        })
        assertEquals(54_000, frames)
    }

    @Test
    fun `klub z Ekstraklasy wygrywa z klubem z IV ligi zdecydowanie czesciej`() {
        val strong = world.leagues.first { it.level == 1 }.clubIds.first()
        val weak = world.leagues.first { it.level == 5 }.clubIds.first()
        var strongWins = 0
        var weakWins = 0
        repeat(20) { s ->
            val r = engine.play(sheet(strong), sheet(weak), seed = s.toLong(), mode = SimMode.COARSE)
            if (r.homeGoals > r.awayGoals) strongWins++ else if (r.awayGoals > r.homeGoals) weakWins++
        }
        assertTrue(strongWins >= 12 && strongWins > weakWins * 3, "wygrane: $strongWins vs $weakWins")
    }
}
