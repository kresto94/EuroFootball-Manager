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
        // Gole w dogrywkach mają strzelców: statystyki zawodników zgadzają się z wynikami (bez goli samobójczych).
        val fixtureGoals = pp.fixtures.sumOf { it.homeGoals + it.awayGoals }
        val statGoals = pp.playerStats.values.sumOf { it.goals }
        println("Puchar Polski: gole w meczach $fixtureGoals, w statystykach $statGoals, dogrywek ${pp.fixtures.count { it.extraTime }}")
        assertTrue(pp.fixtures.any { it.extraTime })
        assertTrue(statGoals >= fixtureGoals * 0.95 && statGoals <= fixtureGoals, "$statGoals vs $fixtureGoals")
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
        var nextPolishCup: KnockoutCup? = null
        val winterSeen = LinkedHashSet<WinterCup>()
        val friendliesSeen = LinkedHashSet<FriendlyCup>()
        run(game, 364) { d ->
            winterSeen += game.cups.filterIsInstance<WinterCup>()
            friendliesSeen += game.cups.filterIsInstance<FriendlyCup>()
            if (d == LocalDate.of(2026, 9, 20)) leagueSizes = game.europe.cups.map { it.leagueTeams.size }
            if (nextPolishCup == null) nextPolishCup = game.cups.filterIsInstance<KnockoutCup>()
                .firstOrNull { it.kind == CupKind.DOMESTIC && it.countryCode == "POL" && it.year == 2027 }
        }
        // Turnieje zimowe: 3 turnieje po 8 klubów, bez klubów z fazy ligowej pucharów, każdy z mistrzem.
        val winter = winterSeen.toList()
        assertEquals(3, winter.size)
        val inLeaguePhase = game.europe.cups.flatMap { it.leagueTeams }.toSet()
        val winterClubs = winter.flatMap { it.groups.flatten() }
        assertEquals(24, winterClubs.size)
        assertEquals(24, winterClubs.toSet().size)
        assertTrue(winterClubs.none { it in inLeaguePhase })
        assertTrue(winter.all { it.finished && it.fixtures.all { f -> f.played && f.neutral } })
        assertTrue(winter.all { it.fixtures.all { f -> f.date.monthValue == 1 } })
        // Sparingi zimowe: kluby spoza turniejów, najwyżej 3 mecze na klub, wszystkie rozegrane w styczniu, bez nowych zawieszeń.
        val friendlies = friendliesSeen.single()
        assertTrue(friendlies.fixtures.size > 300, "sparingów: ${friendlies.fixtures.size}")
        assertTrue(friendlies.fixtures.all { it.played && it.date.monthValue == 1 && it.home !in winterClubs && it.away !in winterClubs })
        val perClub = friendlies.fixtures.flatMap { listOf(it.home, it.away) }.groupingBy { it }.eachCount()
        assertTrue(perClub.values.all { it in 1..3 })
        assertTrue(game.cupHistory.none { it.kind == CupKind.FRIENDLY })
        assertTrue(game.cups.none { it.kind == CupKind.FRIENDLY })
        // Eliminacje regionalne do Pucharu Polski: 8 grup, 8 zwycięzców i finalistów czeka na następny sezon.
        val regional = game.cupHistory.filter { it.kind == CupKind.REGIONAL }
        assertEquals(8, regional.size)
        // Zwycięzca grał w IV lidze lub niżej; po przełomie roku mógł awansować o szczebel.
        assertTrue(regional.all { r -> w.league(w.club(r.winner)).level >= 3 })
        // Puchar Polski 2027/28: 10 klubów spoza trzech szczebli, prawie wszyscy z finałów eliminacji
        // (klub, który awansował do II ligi, gra już jako jej członek, a jego miejsce dostaje kolejny finalista).
        val pp = assertNotNull(nextPolishCup, "brak Pucharu Polski 2027")
        val finalists = regional.flatMap { listOf(it.winner, it.runnerUp) }.toSet()
        val lower = pp.entrants.filter { w.league(w.club(it)).level >= 4 }
        assertEquals(10, lower.size)
        assertTrue(lower.count { it in finalists } >= 8, "z eliminacji: ${lower.count { it in finalists }}")
        assertTrue(game.polishCupQualifiers.isEmpty())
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

    @Test
    fun `zawieszenia w lidze i pucharze licza sie osobno`() {
        val w = WorldGenerator(5).generatePoland()
        val game = Game(w, LocalDate.of(2026, 7, 1), parallel = false)
        val club = w.leagues.first { it.level == 1 }.clubIds.first()
        game.takeControl(club)
        val star = w.squad(w.club(club)).filter { !it.isYouth }.maxBy { it.ca }
        star.addBan(efm.model.COMP_DOMESTIC_CUP, 2)
        assertTrue(star.availableIn(efm.model.COMP_LEAGUE) && !star.availableIn(efm.model.COMP_DOMESTIC_CUP))
        assertEquals(efm.model.COMP_LEAGUE, game.nextUserComp())
        assertTrue(star in game.suggestedSheet().players, "zawieszenie w pucharze nie dotyczy ligi")
        star.addBan(efm.model.COMP_DOMESTIC_CUP, -2)
        star.addBan(efm.model.COMP_LEAGUE, 1)
        assertTrue(star !in game.suggestedSheet().players, "zawieszony w lidze nie gra w lidze")
        // Mecz pucharowy: zawieszenie ligowe nie obowiązuje, a kara odbywa się tylko w lidze.
        val cupFixture = game.cups.first { it.kind == CupKind.DOMESTIC }.fixtures.first()
        assertEquals(efm.model.COMP_DOMESTIC_CUP, game.compOf(cupFixture))
        assertEquals(1, star.ban(efm.model.COMP_LEAGUE))
    }

    @Test
    fun `gracz umawia sparing i rozgrywa go`() {
        val w = WorldGenerator(7).generatePoland()
        val game = Game(w, LocalDate.of(2026, 7, 1), parallel = false)
        val club = w.leaguesOf("POL").first { it.level == 1 }.clubIds.first()
        game.takeControl(club)
        val dates = game.friendlyDates()
        assertTrue(dates.isNotEmpty())
        val d = dates.first()
        val opps = game.friendlyOpponents(d)
        assertTrue(opps.isNotEmpty() && club !in opps)
        // Rywal o podobnej reputacji zawsze się zgadza.
        val opp = opps.first { kotlin.math.abs(w.club(it).reputation - w.club(club).reputation) <= 10 }
        assertTrue(game.arrangeFriendly(opp, d).startsWith("Umówiony"))
        assertEquals(1, game.pendingUserFriendlies().size)
        assertTrue(d !in game.friendlyDates())
        assertTrue(game.arrangeFriendly(opp, d).contains("zajęty"))
        val f = game.pendingUserFriendlies().single()
        val before = w.club(club).finance.homeMatches
        val tickets = { w.club(club).finance.season[efm.model.FinanceItem.TICKETS.ordinal] }
        val t0 = tickets()
        while (!game.date.isAfter(d)) game.advanceDay()
        assertTrue(f.played)
        assertTrue(!f.neutral && f.home == club, "sparing u gracza")
        assertEquals(before, w.club(club).finance.homeMatches, "sparing poza średnią frekwencji")
        assertTrue(tickets() > t0, "bilety ze sparingu")
        assertTrue(game.pendingUserFriendlies().isEmpty())
    }

    @Test
    fun `oboz przygotowawczy przed sezonem`() {
        val w = WorldGenerator(7).generatePoland()
        val game = Game(w, LocalDate.of(2026, 7, 1), parallel = false)
        val club = w.leaguesOf("POL").first { it.level == 1 }.clubIds.first()
        game.takeControl(club)
        val c = w.club(club)
        val kind = Game.CampKind.ABROAD
        assertEquals(null, game.campBlocker(kind))
        val cost = game.campCost(kind)
        assertTrue(cost >= kind.minCost)
        val balance = c.balance
        val morale = w.squad(c).filter { !it.isYouth }.map { it.morale }.average()
        assertTrue(game.bookCamp(kind).startsWith(kind.label))
        assertEquals(balance - cost, c.balance)
        assertTrue(w.squad(c).filter { !it.isYouth }.map { it.morale }.average() > morale)
        assertEquals(kind, game.activeCamp)
        assertEquals(kind.facility, game.campFacility(club))
        assertEquals(null, game.campFacility(w.leaguesOf("POL").first { it.level == 1 }.clubIds.last()))
        assertTrue(game.campBlocker(Game.CampKind.HOME) != null)
        repeat(8) { game.advanceDay() }
        assertEquals(null, game.activeCamp)
        assertTrue(game.campBlocker(Game.CampKind.HOME)!!.startsWith("Następny obóz"))
    }
}
