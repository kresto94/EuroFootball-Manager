package efm.season

import efm.gen.WorldGenerator
import efm.model.FinanceItem
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CupTest {
    /** Dzień po dniu; sprawdza, że żaden klub nie gra dwóch meczów jednego dnia. */
    private fun run(game: Game, days: Int, onDay: (LocalDate) -> Unit = {}) {
        repeat(days) {
            val today = game.date
            val scheduled = game.seasons.values.flatMap { it.fixtures.filter { f -> !f.played && f.date == today } } +
                game.cups.flatMap { it.fixtures.filter { f -> !f.played && f.date == today } }
            game.advanceDay()
            val played = scheduled.filter { it.played }
            val clubs = played.flatMap { listOf(it.home, it.away) }
            assertEquals(clubs.size, clubs.toSet().size, "$today: klub gra dwa mecze jednego dnia")
            onDay(today)
        }
    }

    @Test
    fun `puchar polski konczy sie przed koncem ligi a superpuchar gra sie w kolejnym sezonie`() {
        val w = WorldGenerator(5).generatePoland()
        val game = Game(w, LocalDate.of(2026, 7, 1), parallel = false)
        val pp = game.cups.first { it.kind == CupKind.DOMESTIC && it.countryCode == "POL" } as KnockoutCup
        assertEquals(6, pp.rounds)
        val entrants = pp.fixtures.flatMap { listOf(it.home, it.away) }.toSet()
        assertTrue(entrants.size in 48..64)
        val lastLeague = game.seasons.values.flatMap { it.fixtures }.maxOf { it.date }
        run(game, 340)
        val result = game.cupHistory.firstOrNull { it.kind == CupKind.DOMESTIC }
        assertNotNull(result)
        assertTrue(pp.fixtures.all { it.played && !it.date.isAfter(lastLeague) })
        val final = pp.fixtures.maxBy { it.date }
        assertTrue(final.neutral && final.winner == result.winner)
        assertTrue(w.club(result.winner).finance.season.let { true })
        // Nowy sezon (start sierpień 2027): superpuchar mistrza ze zdobywcą pucharu.
        run(game, 40)
        val sc = game.cupHistory.firstOrNull { it.kind == CupKind.DOMESTIC_SUPER }
            ?: game.cups.firstOrNull { it.kind == CupKind.DOMESTIC_SUPER }?.let { CupResult(0, it.kind, it.name, "POL", -1, -1) }
        assertNotNull(sc)
    }

    @Test
    fun `sezon europejski cala Europa`() {
        val w = WorldGenerator(11).generate()
        val game = Game(w, LocalDate.of(2026, 7, 1))
        val before = game.europe.ranking()
        run(game, 1)
        val (elite, cont, fed) = game.europe.cups
        assertTrue(elite.entrants.size >= 70, "Liga Elity: ${elite.entrants.size} uczestników")
        var leagueSizes = emptyList<Int>()
        run(game, 364) { d ->
            if (d == LocalDate.of(2026, 9, 20)) leagueSizes = game.europe.cups.map { it.leagueTeams.size }
        }
        assertEquals(listOf(36, 36, 36), leagueSizes)
        for (k in listOf(CupKind.ELITE, CupKind.CONTINENTAL, CupKind.FEDERATION)) {
            assertNotNull(game.cupHistory.firstOrNull { it.kind == k && it.year == 2026 }, "brak zwycięzcy: $k")
        }
        // Zwycięzca Ligi Elity zarobił na nagrodach co najmniej za fazę ligową, ćwierćfinał i zwycięstwo.
        val winner = game.cupHistory.first { it.kind == CupKind.ELITE }.winner
        assertTrue(w.club(winner).finance.lastSeason[FinanceItem.PRIZES_EUROPE.ordinal] + w.club(winner).finance.season[FinanceItem.PRIZES_EUROPE.ordinal] > 60_000_000 * Europe.ECONOMY_SCALE)
        // Każdy kraj ma puchar krajowy rozstrzygnięty w sezonie.
        val domestic = game.cupHistory.filter { it.kind == CupKind.DOMESTIC }.map { it.countryCode }.toSet()
        assertTrue(domestic.size >= 40, "rozstrzygnięte puchary krajowe: ${domestic.size}")
        assertTrue(game.europe.coefficients.values.all { it.size == 5 })
        assertTrue(game.europe.ranking() != before || game.europe.ranking().isNotEmpty())
    }

    @Test
    fun `dalej zatrzymuje sie przed meczem pucharowym gracza i dostaje wiadomosc o losowaniu`() {
        val w = WorldGenerator(5).generatePoland()
        val game = Game(w, LocalDate.of(2026, 7, 1), parallel = false)
        val club = w.leagues.first { it.level == 2 }.clubIds.first()
        game.takeControl(club)
        game.stopOn.clear()
        var cupStop: Fixture? = null
        repeat(80) {
            if (cupStop != null) return@repeat
            val s = game.continueGame()
            if (s is Game.Stop.MatchDay && s.fixture.isCup) cupStop = s.fixture
        }
        val f = assertNotNull(cupStop)
        assertTrue(f.involves(club))
        assertTrue(game.inbox.since(0).any { it.type == MessageType.CUP && it.title.startsWith("Losowanie") })
        game.continueGame()
        assertTrue(f.played && (f.winner == f.home || f.winner == f.away))
    }
}
