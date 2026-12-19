package efm.app

import efm.gen.WorldGenerator
import efm.sim.Formation
import efm.sim.MatchEngine
import efm.sim.SquadSelector
import efm.sim.TeamSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sesja meczu na żywo bez interfejsu: tryb „Tylko akcje”, klipy goli, statystyki, taktyka (zwykły JUnit, bez Robolectric). */
class LiveSessionTest {
    private val world = WorldGenerator(seed = 11).generatePoland()

    private fun sheet(i: Int): TeamSheet {
        val club = world.clubs[i]
        val squad = world.squad(club).filter { !it.isYouth }
        val eleven = SquadSelector.bestEleven(squad, Formation.F4231)
        return TeamSheet(club.name, eleven, Formation.F4231, bench = SquadSelector.bench(squad, eleven))
    }

    @Test
    fun tylkoAkcjeKlipyGoliStatystykiITaktyka() {
        val s = LiveSession(MatchEngine(), sheet(0), sheet(30), 77L, 0, "test", 0xFF0000, 0x0000FF)
        s.highlights = true
        var tacticsSent = false
        val t0 = System.nanoTime()
        val r = s.runBlocking {
            Thread {
                while (!s.simFinished) {
                    if (!tacticsSent && s.clock > 20 * 60) {
                        s.setFormation(Formation.F433); s.setPressing(0.8); tacticsSent = true
                    }
                    // Klipy odtwarzają się 2×: przyspieszamy test, pomijając każdy klip.
                    if (s.replayLabel != null) s.skipClip = true
                    Thread.sleep(2)
                }
                s.close()
            }.start()
        }
        val goals = r.homeGoals + r.awayGoals
        assertEquals(goals, s.goalClips.size)
        assertTrue(s.goalClips.all { it.frames.size in 50..140 })
        assertEquals(r.home.shots, s.stats.first.shots)
        assertEquals("4-3-3", s.formationName)
        assertTrue(r.events.any { it.text.contains("ustawienie") })
        assertTrue("czas: ${(System.nanoTime() - t0) / 1e9}", System.nanoTime() - t0 < 120_000_000_000L)
    }
}
