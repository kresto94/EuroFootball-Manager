package efm.season

import efm.model.Country
import efm.model.League
import efm.model.Player
import efm.model.SeasonCalendar
import efm.model.SimLevel
import efm.model.World
import efm.sim.Formation
import efm.sim.MatchEngine
import efm.sim.SimMode
import efm.sim.SquadSelector
import efm.sim.TeamSheet
import java.time.LocalDate
import java.time.MonthDay
import kotlin.random.Random

class PlayerSeasonStats {
    var apps = 0
    var minutes = 0
    var goals = 0
    var assists = 0
    var ratingSum = 0.0
    var rated = 0
    val averageRating: Double get() = if (rated == 0) Double.NaN else ratingSum / rated
}

/** Jeden sezon jednej ligi: terminarz, tabela i statystyki zawodników w tych rozgrywkach. */
class LeagueSeason(val leagueId: Int, val year: Int, val clubIds: List<Int>, val fixtures: List<Fixture>) {
    val table = LeagueTable(clubIds)
    val playerStats = HashMap<Int, PlayerSeasonStats>()
    val finished: Boolean get() = fixtures.all { it.played }
    val lastDate: LocalDate get() = fixtures.maxOf { it.date }
}

data class SeasonOutcome(
    val countryCode: String,
    val year: Int,
    val leagueId: Int,
    val champion: Int,
    val promoted: List<Int>,
    val relegated: List<Int>,
    val playoffWinner: Int?,
)

class WeekReport(
    val from: LocalDate,
    val matches: Map<SimLevel, Int>,
    val millis: Long,
    val seasonsEnded: List<String>,
)

/**
 * Stan rozgrywki i pętla tygodniowa (GDD: Trzy poziomy symulacji, Technologia).
 * Mecze tygodnia liczą się równolegle na wszystkich rdzeniach; każdy mecz ma własny seed,
 * więc wynik nie zależy od kolejności wątków.
 */
class Game(
    val world: World,
    start: LocalDate = LocalDate.of(2026, 7, 1),
    private val engine: MatchEngine = MatchEngine(),
    private val quick: QuickSim = QuickSim(),
    /** false = liczenie w jednym wątku (pomiary, testy powtarzalności). */
    private val parallel: Boolean = true,
) {
    var date: LocalDate = start
        private set
    val seasons = HashMap<Int, LeagueSeason>()
    val history = mutableListOf<SeasonOutcome>()
    private val countryYear = HashMap<String, Int>()
    private var fixtureSeq = 0

    init {
        for (country in world.countries.values) {
            var year = start.year
            var (from, to) = MatchCalendar.window(country, year)
            // Sezon, który już się kończy w chwili startu gry, zaczyna się dopiero w kolejnym roku.
            if (start.isAfter(to.minusWeeks(16))) {
                year++
                val w = MatchCalendar.window(country, year)
                from = w.first
                to = w.second
            }
            startSeason(country, year, maxOf(from, start), to)
        }
    }

    fun season(league: League): LeagueSeason = seasons.getValue(league.id)

    // ---------- Tydzień ----------

    fun advanceWeek(): WeekReport {
        val t0 = System.nanoTime()
        val end = date.plusDays(6)
        val due = seasons.values.flatMap { ls -> ls.fixtures.filter { !it.played && !it.date.isAfter(end) } }
            .sortedBy { it.id }

        val clubs = due.flatMap { listOf(it.home, it.away) }.toSet()
        val elevens = HashMap<Int, List<Player>>(clubs.size * 2)
        for (c in clubs) elevens[c] = bestEleven(c)

        val outcomes = if (parallel) due.parallelStream().map { play(it, elevens) }.toList()
        else due.map { play(it, elevens) }
        val count = HashMap<SimLevel, Int>()
        for (o in outcomes) {
            apply(o)
            count.merge(o.level, 1, Int::plus)
        }

        val ended = ArrayList<String>()
        for (country in world.countries.values) {
            val current = world.leaguesOf(country.code).map { seasons.getValue(it.id) }
            if (current.all { it.finished } && current.maxOf { it.lastDate } <= end) {
                endSeason(country)
                ended += country.code
            }
        }

        if (!MonthDay.of(7, 1).atYear(date.year).isBefore(date) && !MonthDay.of(7, 1).atYear(date.year).isAfter(end)) {
            for (p in world.players) p.age++
        }
        date = date.plusDays(7)
        return WeekReport(end.minusDays(6), count, (System.nanoTime() - t0) / 1_000_000, ended)
    }

    private fun bestEleven(clubId: Int): List<Player> {
        val squad = world.squad(world.club(clubId)).filter { !it.isYouth }
        return SquadSelector.bestEleven(squad, FORMATION)
    }

    private fun strength(eleven: List<Player>) = eleven.sumOf { it.ca }.toDouble() / eleven.size

    // ---------- Pojedynczy mecz ----------

    private class Line(val playerId: Int, val minutes: Int, val goals: Int, val assists: Int, val rating: Double)
    private class Outcome(val fixture: Fixture, val level: SimLevel, val hg: Int, val ag: Int, val lines: List<Line>)

    private fun play(f: Fixture, elevens: Map<Int, List<Player>>): Outcome {
        val league = world.league(f.leagueId)
        val level = world.simLevel(league)
        val seed = world.seed * 1_000_003L + f.id
        val home = elevens.getValue(f.home)
        val away = elevens.getValue(f.away)
        return when (level) {
            SimLevel.FULL -> {
                val r = engine.play(
                    TeamSheet(world.club(f.home).name, home, FORMATION),
                    TeamSheet(world.club(f.away).name, away, FORMATION),
                    seed, SimMode.COARSE,
                )
                Outcome(f, level, r.homeGoals, r.awayGoals,
                    r.ratings.map { Line(it.playerId, 90, it.goals, it.assists, it.rating) })
            }
            SimLevel.INTERMEDIATE -> {
                val rng = Random(seed)
                val (hg, ag) = quick.score(strength(home), strength(away), rng)
                Outcome(f, level, hg, ag, intermediateLines(f.home, home, hg, rng) + intermediateLines(f.away, away, ag, rng))
            }
            SimLevel.BACKGROUND -> {
                val (hg, ag) = quick.score(strength(home), strength(away), Random(seed))
                Outcome(f, level, hg, ag, emptyList())
            }
        }
    }

    /** Tryb pośredni: strzelcy, asysty i minuty (3 zmiany między 55. a 85. minutą). */
    private fun intermediateLines(clubId: Int, eleven: List<Player>, goals: Int, rng: Random): List<Line> {
        val minutes = HashMap<Int, Int>()
        eleven.forEach { minutes[it.id] = 90 }
        val bench = world.squad(world.club(clubId)).filter { !it.isYouth && it !in eleven }
            .sortedByDescending { it.ca }.take(7)
        val outfield = eleven.drop(1).shuffled(rng)
        for (i in 0 until minOf(3, bench.size)) {
            val m = rng.nextInt(55, 86)
            minutes[outfield[i].id] = m
            minutes[bench[i].id] = 90 - m
        }
        val g = HashMap<Int, Int>()
        val a = HashMap<Int, Int>()
        repeat(goals) {
            val scorer = quick.pickScorer(eleven, rng)
            g.merge(scorer.id, 1, Int::plus)
            quick.pickAssist(eleven, scorer, rng)?.let { a.merge(it.id, 1, Int::plus) }
        }
        return minutes.map { (id, m) -> Line(id, m, g[id] ?: 0, a[id] ?: 0, Double.NaN) }
    }

    private fun apply(o: Outcome) {
        val f = o.fixture
        f.homeGoals = o.hg
        f.awayGoals = o.ag
        val ls = seasons.getValue(f.leagueId)
        ls.table.record(f.home, f.away, o.hg, o.ag)
        for (l in o.lines) {
            val s = ls.playerStats.getOrPut(l.playerId) { PlayerSeasonStats() }
            s.apps++
            s.minutes += l.minutes
            s.goals += l.goals
            s.assists += l.assists
            if (!l.rating.isNaN()) { s.ratingSum += l.rating; s.rated++ }
        }
    }

    // ---------- Początek i koniec sezonu ----------

    private fun startSeason(country: Country, year: Int, from: LocalDate, to: LocalDate) {
        countryYear[country.code] = year
        val rng = Random(world.seed * 7919L + year * 131L + country.code.hashCode())
        for (league in world.leaguesOf(country.code)) {
            val rounds = RoundRobin.doubleRoundRobin(league.clubIds, rng)
            val dates = MatchCalendar.matchDates(country, from, to, rounds.size)
            val fixtures = ArrayList<Fixture>()
            for ((r, pairs) in rounds.withIndex()) for ((h, a) in pairs) {
                fixtures += Fixture(fixtureSeq++, league.id, r + 1, dates[r], h, a)
            }
            seasons[league.id] = LeagueSeason(league.id, year, league.clubIds.toList(), fixtures)
        }
    }

    private fun endSeason(country: Country) {
        val year = countryYear.getValue(country.code)
        val leagues = world.leaguesOf(country.code)
        val standings = leagues.associate { it.id to seasons.getValue(it.id).table.standings().map { r -> r.clubId } }
        val rng = Random(world.seed * 104_729L + year * 17L + country.code.hashCode())

        val promotedFrom = HashMap<Int, List<Int>>()
        val playoffWinner = HashMap<Int, Int>()
        val relegatedFrom = HashMap<Int, List<Int>>()
        for (league in leagues) {
            val table = standings.getValue(league.id)
            val up = table.take(league.promoted).toMutableList()
            league.playoff?.let { range ->
                val seeds = range.mapNotNull { table.getOrNull(it - 1) }
                if (seeds.size == 4) playoff(seeds, rng).also { up += it; playoffWinner[league.id] = it }
            }
            promotedFrom[league.id] = up
            relegatedFrom[league.id] = if (league.relegated > 0) table.takeLast(league.relegated) else emptyList()
        }

        val maxLevel = leagues.maxOf { it.level }
        for (level in 1 until maxLevel) {
            val upper = leagues.filter { it.level == level }
            val lower = leagues.filter { it.level == level + 1 }
            val down = upper.flatMap { relegatedFrom.getValue(it.id) }
            val up = lower.flatMap { promotedFrom.getValue(it.id) }
            check(down.size == up.size) { "${country.name}: ${down.size} spadków z poziomu $level, ${up.size} awansów" }
            move(down, from = upper, to = lower)
            move(up, from = lower, to = upper)
        }
        for (level in leagues.map { it.level }.distinct()) rebalance(leagues.filter { it.level == level })

        for (league in leagues) {
            history += SeasonOutcome(country.code, year, league.id, standings.getValue(league.id).first(),
                promotedFrom.getValue(league.id), relegatedFrom.getValue(league.id), playoffWinner[league.id])
        }

        val next = year + 1
        val (from, to) = MatchCalendar.window(country, next)
        startSeason(country, next, from, to)
    }

    /** Baraż: półfinały 1–4 i 2–3 (u wyżej rozstawionego), finał u wyżej rozstawionego. Remis: karne 50/50. */
    private fun playoff(seeds: List<Int>, rng: Random): Int {
        fun tie(h: Int, a: Int): Int {
            val (hg, ag) = quick.score(strength(bestEleven(h)), strength(bestEleven(a)), rng)
            return when { hg > ag -> h; ag > hg -> a; else -> if (rng.nextBoolean()) h else a }
        }
        val w1 = tie(seeds[0], seeds[3])
        val w2 = tie(seeds[1], seeds[2])
        val home = if (seeds.indexOf(w1) < seeds.indexOf(w2)) w1 else w2
        return tie(home, if (home == w1) w2 else w1)
    }

    /** Przenosi kluby między poziomami; w ligach regionalnych klub trafia do grupy swojego regionu. */
    private fun move(clubIds: List<Int>, from: List<League>, to: List<League>) {
        for (id in clubIds) {
            val club = world.club(id)
            from.first { it.id == club.leagueId }.clubIds.remove(id)
            val target = to.firstOrNull { club.region in it.regions } ?: to.minBy { it.clubIds.size }
            target.clubIds += id
            club.leagueId = target.id
        }
    }

    /** Wyrównuje liczebność grup regionalnych do stałej wielkości (przesunięcie do sąsiedniej grupy, jak w PZPN). */
    private fun rebalance(groups: List<League>) {
        if (groups.size < 2) return
        val total = groups.sumOf { it.clubIds.size }
        val target = total / groups.size
        while (true) {
            val big = groups.maxBy { it.clubIds.size }
            val small = groups.minBy { it.clubIds.size }
            if (big.clubIds.size <= target || small.clubIds.size >= big.clubIds.size - 1) break
            // Przesuwamy klub najsłabszy reputacją, ostatnio dołączony do grupy.
            val id = big.clubIds.last()
            big.clubIds.remove(id)
            small.clubIds += id
            world.club(id).leagueId = small.id
        }
    }

    companion object {
        val FORMATION = Formation.F4231
    }
}
