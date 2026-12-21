package efm.season

import efm.gen.WorldGenerator
import java.time.LocalDate
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ManagerInfluenceTest {
    @Test
    fun `odprawa trafiona pomaga a chybiona szkodzi`() {
        repeat(20) { i ->
            val good = TeamTalks.evaluate(TeamTalk.NO_PRESSURE, TalkSituation.UNDERDOG, 15, 1.0, Random(i))
            val bad = TeamTalks.evaluate(TeamTalk.DEMAND, TalkSituation.UNDERDOG, 15, 1.0, Random(i))
            assertTrue(good.factor > 1.0 && bad.factor < 1.0, "${good.factor} / ${bad.factor}")
        }
        // Motywacja wzmacnia efekt, brak języka go osłabia.
        val strong = TeamTalks.evaluate(TeamTalk.PRAISE, TalkSituation.LEADING, 20, 1.0, Random(100))
        val weak = TeamTalks.evaluate(TeamTalk.PRAISE, TalkSituation.LEADING, 20, 0.8, Random(100))
        assertTrue(strong.factor > weak.factor)
        assertTrue(weak.reaction.contains("języka"))
    }

    @Test
    fun `brak jezyka obniza wplyw menedzera a odprawa przed meczem jest jedna`() {
        val w = WorldGenerator(41).generatePoland()
        val game = Game(w, LocalDate.of(2026, 7, 1), parallel = false)
        val club = w.leagues.first { it.level == 1 }.clubIds.first()
        game.takeControl(club)
        val before = game.managerFactor(club)
        game.career.languages.clear()
        assertEquals(0.8, game.career.effectiveness())
        assertTrue(game.managerFactor(club) < before, "${game.managerFactor(club)} vs $before")

        game.stopOn.clear()
        val stop = assertIs<Game.Stop.MatchDay>(game.continueGame())
        val first = game.prematchTalk(stop.fixture, TeamTalk.MOTIVATE)
        assertEquals(first, game.prematchTalk(stop.fixture, TeamTalk.DEMAND), "druga odprawa nic nie zmienia")
        game.continueGame()
        assertTrue(stop.fixture.played)
        assertEquals(null, game.prematchTalkReaction, "odprawa dotyczy tylko jednego meczu")
    }

    @Test
    fun `menedzer AI w obcym kraju uczy sie jezyka`() {
        val w = efm.gen.WorldGenerator(19).generate()
        val game = Game(w, java.time.LocalDate.of(2026, 7, 1), parallel = false)
        // Menedżer z innym językiem niż kraj klubu (w razie braku: podmiana narodowości nie jest możliwa – szukamy dalej).
        val club = w.clubs.first { c ->
            val m = w.manager(c)
            val lang = ManagerCareer.LANGUAGE[c.countryCode]
            m != null && lang != null && ManagerCareer.LANGUAGE[m.nationality] != lang && w.league(c).level <= 2
        }
        val m = w.manager(club)!!
        kotlin.test.assertEquals(0.9, game.aiEffectiveness(club.id), 1e-9)
        while (game.date.isBefore(java.time.LocalDate.of(2026, 8, 31))) game.advanceDay()
        if (w.manager(club)?.id == m.id) {
            val e = game.aiEffectiveness(club.id)
            kotlin.test.assertTrue(e > 0.9 && e < 1.0, "skuteczność po 2 miesiącach: $e")
        }
    }
}
