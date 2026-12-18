package efm.season

import efm.model.Attr
import efm.model.Country
import efm.model.Hidden
import efm.model.Position
import efm.model.League
import efm.model.Player
import efm.model.SeasonCalendar
import efm.model.SimLevel
import efm.model.World
import efm.sim.Formation
import efm.sim.Injuries
import efm.sim.MatchEngine
import efm.sim.SimMode
import efm.sim.SquadSelector
import efm.sim.TeamSheet
import java.time.LocalDate
import kotlin.random.Random

class PlayerSeasonStats {
    var apps = 0
    var yellows = 0
    var reds = 0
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

    val lifecycle = Lifecycle(world)
    /** Raport ostatniego przełomu roku i naboru (do testów i harness). */
    var lastLifecycle = LifecycleReport()
        private set

    /**
     * Tydzień liczony dzień po dniu: regeneracja i leczenie, mecze danego dnia (równolegle),
     * a na końcu trening, szkółki i forma. 1 kwietnia nabór do akademii, 1 lipca przełom roku.
     */
    fun advanceWeek(): WeekReport {
        val t0 = System.nanoTime()
        val end = date.plusDays(6)
        val due = seasons.values.flatMap { ls -> ls.fixtures.filter { !it.played && !it.date.isAfter(end) } }
        val byDay = due.groupBy { it.date }
        val count = HashMap<SimLevel, Int>()
        val weekMinutes = HashMap<Int, Int>()
        val weekRating = HashMap<Int, Double>()
        val weekRng = Random(world.seed * 31L + date.toEpochDay())

        for (d in 0..6) {
            val day = date.plusDays(d.toLong())
            if (d > 0 || firstWeekDone) dailyRecovery()
            if (day.month == java.time.Month.APRIL && day.dayOfMonth == 1) lifecycle.intakeDay(weekRng, lastLifecycle.also { it.intake = 0 })
            if (day.month == java.time.Month.JULY && day.dayOfMonth == 1) {
                lastLifecycle = LifecycleReport(intake = lastLifecycle.intake)
                lifecycle.rollover(weekRng, lastLifecycle)
            }
            val today = byDay[day]?.sortedBy { it.id } ?: continue
            val sheets = HashMap<Int, Selection>(today.size * 2)
            for (f in today) {
                val level = world.simLevel(world.league(f.leagueId))
                sheets[f.home] = select(f.home, level)
                sheets[f.away] = select(f.away, level)
            }
            val outcomes = if (parallel) today.parallelStream().map { play(it, sheets) }.toList()
            else today.map { play(it, sheets) }
            for (o in outcomes) {
                apply(o, sheets)
                count.merge(o.level, 1, Int::plus)
                for (l in o.lines) {
                    weekMinutes.merge(l.playerId, l.minutes, Int::plus)
                    if (!l.rating.isNaN()) weekRating[l.playerId] = l.rating
                }
            }
        }
        firstWeekDone = true

        trainingWeek(weekMinutes, weekRating, weekRng)
        lifecycle.academyWeek(weekRng)

        val ended = ArrayList<String>()
        for (country in world.countries.values) {
            val current = world.leaguesOf(country.code).map { seasons.getValue(it.id) }
            if (current.all { it.finished } && current.maxOf { it.lastDate } <= end) {
                endSeason(country)
                ended += country.code
            }
        }

        date = date.plusDays(7)
        return WeekReport(end.minusDays(6), count, (System.nanoTime() - t0) / 1_000_000, ended)
    }

    private var firstWeekDone = false

    /** Dzień: kondycja wraca (szybciej przy wysokiej wytrzymałości, wolniej z wiekiem), urazy się goją. */
    private fun dailyRecovery() {
        for (p in world.players) {
            if (p.retired) continue
            if (p.condition < 1.0) {
                val r = 0.06 + 0.004 * p[Attr.STAMINA] - 0.002 * maxOf(0, p.age - 28)
                p.condition = minOf(1.0, p.condition + r)
            }
            if (p.injuryDays > 0) p.injuryDays--
        }
    }

    /** Trening tygodnia dla wszystkich zawodników w klubach; asystent odświeża grupę specjalną co 4 tygodnie. */
    private fun trainingWeek(minutes: Map<Int, Int>, ratings: Map<Int, Double>, rng: Random) {
        val refreshPlans = date.toEpochDay() / 7 % 4 == 0L
        for (club in world.clubs) {
            if (club.trainingPlan.assistant && (refreshPlans || club.trainingPlan.specialGroup.isEmpty())) {
                Development.assistantPlan(club.trainingPlan, world.squad(club))
            }
        }
        for (p in world.players) {
            if (p.retired) continue
            val club = if (p.clubId >= 0) world.club(p.clubId) else null
            if (club == null) p.weeksFree++
            val m = minutes[p.id] ?: if (p.isYouth) 70 else 0
            val injury = Development.week(p, club, m, rng)
            if (injury > 0) p.injuryDays = maxOf(p.injuryDays, injury)
            if (club != null) Development.updateForm(p, ratings[p.id], rng)
        }
    }

    // ---------- Wybór składu ----------

    private class Selection(val eleven: List<Player>, val bench: List<Player>, val suspended: List<Player>)

    /**
     * Skład na mecz: bez kontuzjowanych i zawieszonych; zmęczeni (kondycja < 72%) siadają na ławce, jeśli jest kim ich zastąpić.
     * Przy brakach kadrowych dochodzą juniorzy U19. W trybie tła ławka nie jest potrzebna.
     */
    private fun select(clubId: Int, level: SimLevel): Selection {
        val squad = world.squad(world.club(clubId))
        val suspended = squad.filter { it.suspendedMatches > 0 }
        var pool = squad.filter { !it.isYouth && it.available }
        if (pool.size < 16 || pool.none { it.mainPosition == Position.GK }) {
            val youth = squad.filter { it.isYouth && it.available }.sortedByDescending { it.ca }
            val gk = if (pool.none { it.mainPosition == Position.GK }) youth.filter { it.mainPosition == Position.GK }.take(1) else emptyList()
            pool = pool + gk + (youth - gk.toSet()).take(maxOf(0, 16 - pool.size - gk.size))
        }
        if (pool.size < 11) pool = pool + squad.filter { it !in pool && it.suspendedMatches == 0 }.sortedBy { it.injuryDays }.take(11 - pool.size)
        if (pool.size < 11) pool = squad
        val fresh = pool.filter { it.condition >= 0.72 }
        val firstPick = if (fresh.size >= 11 && fresh.any { it.mainPosition == Position.GK }) fresh else pool
        val eleven = SquadSelector.bestEleven(firstPick, FORMATION)
        val bench = if (level == SimLevel.BACKGROUND) emptyList() else SquadSelector.bench(pool, eleven)
        return Selection(eleven, bench, suspended)
    }

    private fun strength(eleven: List<Player>) = eleven.sumOf { it.ca }.toDouble() / eleven.size

    // ---------- Pojedynczy mecz ----------

    private class Entry(
        val playerId: Int, val minutes: Int, val goals: Int, val assists: Int, val rating: Double,
        val yellow: Int = 0, val red: Boolean = false, val injuryDays: Int = 0, val endCondition: Double = Double.NaN,
    )
    private class Outcome(val fixture: Fixture, val level: SimLevel, val hg: Int, val ag: Int, val lines: List<Entry>)

    private fun play(f: Fixture, sheets: Map<Int, Selection>): Outcome {
        val league = world.league(f.leagueId)
        val level = world.simLevel(league)
        val seed = world.seed * 1_000_003L + f.id
        val home = sheets.getValue(f.home)
        val away = sheets.getValue(f.away)
        return when (level) {
            SimLevel.FULL -> {
                val r = engine.play(
                    TeamSheet(world.club(f.home).name, home.eleven, FORMATION, bench = home.bench),
                    TeamSheet(world.club(f.away).name, away.eleven, FORMATION, bench = away.bench),
                    seed, SimMode.COARSE,
                )
                Outcome(f, level, r.homeGoals, r.awayGoals, r.ratings.map {
                    Entry(it.playerId, it.minutes, it.goals, it.assists, it.rating, it.yellowCards, it.redCard, it.injuryDays, it.endCondition)
                })
            }
            SimLevel.INTERMEDIATE -> {
                val rng = Random(seed)
                val (hg, ag) = quick.score(strength(home.eleven), strength(away.eleven), rng)
                Outcome(f, level, hg, ag, intermediateLines(home, hg, rng) + intermediateLines(away, ag, rng))
            }
            SimLevel.BACKGROUND -> {
                val (hg, ag) = quick.score(strength(home.eleven), strength(away.eleven), Random(seed))
                // Tło: tylko minuty (dla treningu), bez kartek i urazów.
                Outcome(f, level, hg, ag, (home.eleven + away.eleven).map { Entry(it.id, 90, 0, 0, Double.NaN) })
            }
        }
    }

    /**
     * Tryb pośredni: strzelcy, asysty, minuty (3 zmiany między 55. a 85. minutą), kartki (średnio 1,9 żółtej
     * i 0,08 czerwonej na drużynę), uraz w co czwartym meczu drużyny i zmęczenie zależne od minut.
     */
    private fun intermediateLines(sel: Selection, goals: Int, rng: Random): List<Entry> {
        val eleven = sel.eleven
        val minutes = LinkedHashMap<Int, Int>()
        eleven.forEach { minutes[it.id] = 90 }
        val bench = sel.bench.filter { it.mainPosition != Position.GK }
        val outfield = eleven.filter { it.mainPosition != Position.GK }.sortedBy { it.condition + rng.nextDouble() * 0.3 }
        for (i in 0 until minOf(3, bench.size, outfield.size)) {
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
        val yellows = HashMap<Int, Int>()
        repeat(poisson(1.9, rng)) {
            val p = eleven.drop(1).random(rng)
            yellows[p.id] = minOf(1, (yellows[p.id] ?: 0) + 1)
        }
        val red = if (rng.nextDouble() < 0.08) eleven.drop(1).random(rng).id else -1
        var injured = -1
        var injuryDays = 0
        if (rng.nextDouble() < 0.25) {
            val p = minutes.keys.map { world.player(it) }.random(rng)
            injured = p.id
            injuryDays = Injuries.days(rng, p[Hidden.INJURY_PRONENESS])
        }
        return minutes.map { (id, m) ->
            val p = world.player(id)
            val drain = m / 90.0 * (0.52 - 0.012 * (p[Attr.STAMINA] - 10))
            Entry(id, m, g[id] ?: 0, a[id] ?: 0, Double.NaN, yellows[id] ?: 0, id == red,
                if (id == injured) injuryDays else 0, (p.condition - drain).coerceIn(0.3, 1.0))
        }
    }

    private fun poisson(lambda: Double, rng: Random): Int {
        val l = kotlin.math.exp(-lambda)
        var k = 0
        var p = 1.0
        do { k++; p *= rng.nextDouble() } while (p > l)
        return k - 1
    }

    /**
     * Wynik do tabeli i statystyk; stan zawodników: kondycja po meczu, urazy i zawieszenia.
     * Kary: czerwona za dwie żółte 1 mecz, bezpośrednia 2 mecze, co 4. żółta w lidze 1 mecz.
     */
    private fun apply(o: Outcome, sheets: Map<Int, Selection>) {
        val f = o.fixture
        f.homeGoals = o.hg
        f.awayGoals = o.ag
        val ls = seasons.getValue(f.leagueId)
        ls.table.record(f.home, f.away, o.hg, o.ag)
        // Zawieszeni w tym meczu odbyli jeden mecz kary.
        for (club in listOf(f.home, f.away)) for (p in sheets.getValue(club).suspended) {
            if (p.suspendedMatches > 0) p.suspendedMatches--
        }
        if (o.level == SimLevel.BACKGROUND) return
        for (l in o.lines) {
            val s = ls.playerStats.getOrPut(l.playerId) { PlayerSeasonStats() }
            if (l.minutes <= 0) continue
            s.apps++
            s.minutes += l.minutes
            s.goals += l.goals
            s.assists += l.assists
            if (!l.rating.isNaN()) { s.ratingSum += l.rating; s.rated++ }
            val p = world.player(l.playerId)
            if (!l.endCondition.isNaN()) p.condition = l.endCondition
            if (l.injuryDays > 0) p.injuryDays = maxOf(p.injuryDays, l.injuryDays)
            val secondYellow = l.red && l.yellow >= 2
            if (l.red) {
                s.reds++
                p.suspendedMatches += if (secondYellow) 1 else 2
            }
            if (l.yellow > 0 && !secondYellow) {
                val before = s.yellows
                s.yellows += l.yellow
                if (s.yellows / 4 > before / 4) p.suspendedMatches++
            }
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
            val (hg, ag) = quick.score(strength(select(h, SimLevel.BACKGROUND).eleven), strength(select(a, SimLevel.BACKGROUND).eleven), rng)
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
