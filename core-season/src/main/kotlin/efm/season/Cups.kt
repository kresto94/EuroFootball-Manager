package efm.season

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.random.Random

/** Rodzaje pucharów (GDD: Puchary krajowe i rozgrywki międzynarodowe). [importance] mnoży popyt na bilety. */
enum class CupKind(val label: String, val european: Boolean, val importance: Double) {
    DOMESTIC("Puchar krajowy", false, 0.9),
    DOMESTIC_SUPER("Superpuchar", false, 1.0),
    ELITE("Liga Elity Europy", true, 1.6),
    CONTINENTAL("Puchar Kontynentalny", true, 1.35),
    FEDERATION("Trofeum Federacji", true, 1.2),
    EURO_SUPER("Superpuchar Europy", true, 1.5),
    /** Regionalne eliminacje do Pucharu Polski (III i IV liga). */
    REGIONAL("Eliminacje regionalne", false, 0.5),
    /** Zaproszeniowy turniej w przerwie zimowej (neutralny teren, bez punktów do rankingu). */
    WINTER("Turniej zimowy", false, 0.0),
    /** Sparingi w przerwie zimowej (bez zwycięzcy, nagród i zawieszeń). Na końcu: zapis trzyma kolejność wartości. */
    FRIENDLY("Sparingi", false, 0.35),
}

/** Dwumecz albo pojedynczy mecz pucharowy. Klub [a] jest gospodarzem pierwszego meczu. */
class CupTie(val id: Int, val a: Int, val b: Int, val stage: String) {
    val fixtures = ArrayList<Fixture>()
    var winner = -1
    val decided: Boolean get() = winner >= 0
    val loser: Int get() = if (winner == a) b else a
}

abstract class Cup(
    val id: Int,
    val kind: CupKind,
    val name: String,
    /** Rok rozpoczęcia sezonu pucharu. */
    val year: Int,
    /** Kraj pucharu krajowego; null dla pucharów europejskich. */
    val countryCode: String?,
) {
    val fixtures = ArrayList<Fixture>()
    val ties = LinkedHashMap<Int, CupTie>()
    val playerStats = HashMap<Int, PlayerSeasonStats>()
    var winner = -1
        protected set
    var runnerUp = -1
        protected set
    open val finished: Boolean get() = winner >= 0
    /** Bieżący etap (do raportów i wiadomości). */
    var stage = ""
        protected set
    protected var roundNo = 0

    /** Koniec dnia: losowanie kolejnej rundy, gdy poprzednia jest rozstrzygnięta. */
    abstract fun afterDay(game: Game, date: LocalDate, rng: Random)

    /** Dwumecz ([dates] = 2 daty) albo pojedynczy mecz (1 data); [a] gospodarzem pierwszego meczu. */
    protected fun tie(game: Game, a: Int, b: Int, stage: String, dates: List<LocalDate>, neutral: Boolean = false): CupTie {
        val t = CupTie(game.nextTieId(), a, b, stage)
        if (dates.size == 1) {
            t.fixtures += Fixture(game.nextFixtureId(), -1, roundNo, dates[0], a, b, id, t.id,
                neutral = neutral, decider = true, stage = stage)
        } else {
            val first = Fixture(game.nextFixtureId(), -1, roundNo, dates[0], a, b, id, t.id, stage = "$stage, 1. mecz")
            t.fixtures += first
            t.fixtures += Fixture(game.nextFixtureId(), -1, roundNo, dates[1], b, a, id, t.id,
                decider = true, firstLeg = first, stage = "$stage, rewanż")
        }
        ties[t.id] = t
        fixtures += t.fixtures
        game.announceTie(this, t)
        return t
    }

    protected fun finish(game: Game, final: CupTie) = finish(game, final.winner, final.loser)

    /** Zakończenie bez finału (np. jedyna drużyna w rozgrywkach): [runnerUp] = −1. */
    protected fun finish(game: Game, winner: Int, runnerUp: Int) {
        this.winner = winner
        this.runnerUp = runnerUp
        stage = "zakończony"
        game.cupFinished(this)
    }

    companion object {
        fun roundName(teams: Int): String = when (teams) {
            2 -> "Finał"
            4 -> "Półfinał"
            8 -> "Ćwierćfinał"
            else -> "1/${teams / 2} finału"
        }
    }
}

/**
 * Puchar pucharowy (krajowy albo superpuchar): pojedyncze mecze, wolne losy dla najwyżej rozstawionych,
 * gospodarzem niżej notowany klub ([host]), finał na neutralnym stadionie ([neutralFinal]).
 */
class KnockoutCup(
    id: Int,
    kind: CupKind,
    name: String,
    year: Int,
    countryCode: String?,
    /** Uczestnicy od najwyżej rozstawionego. */
    val entrants: List<Int>,
    /** Daty kolejnych rund (tyle, ile rund). */
    private val dates: List<LocalDate>,
    private val neutralFinal: Boolean,
    /** Gospodarz meczu dwóch klubów (np. klub z niższej ligi); null = pierwszy wylosowany. */
    private val host: ((Int, Int) -> Int?)? = null,
) : Cup(id, kind, name, year, countryCode) {
    private var current: List<CupTie> = emptyList()
    private var byes: List<Int> = emptyList()

    val rounds: Int get() = dates.size

    fun start(game: Game, rng: Random) {
        var size = 1
        while (size < entrants.size) size *= 2
        val byeCount = size - entrants.size
        byes = entrants.take(byeCount)
        draw(game, entrants.drop(byeCount), size, rng)
    }

    private fun draw(game: Game, teams: List<Int>, fieldSize: Int, rng: Random) {
        val d = dates[roundNo]
        roundNo++
        stage = roundName(fieldSize)
        val final = fieldSize == 2
        val shuffled = teams.shuffled(rng)
        current = shuffled.chunked(2).map { (x, y) ->
            val home = if (final && neutralFinal) x else host?.invoke(x, y) ?: x
            tie(game, home, if (home == x) y else x, stage, listOf(d), neutral = final && neutralFinal)
        }
    }

    override fun afterDay(game: Game, date: LocalDate, rng: Random) {
        if (finished || current.isEmpty() || !current.all { it.decided }) return
        if (current.size == 1 && byes.isEmpty()) return finish(game, current[0])
        val next = current.map { it.winner } + byes
        byes = emptyList()
        current = emptyList()
        draw(game, next, next.size, rng)
    }
}

/** Kalendarz pucharów europejskich sezonu zaczynającego się w roku y (Liga Elity we wtorki, pozostałe w czwartki). */
object EuroCalendar {
    fun on(y: Int, month: Int, day: Int, dow: DayOfWeek): LocalDate = LocalDate.of(y, month, day).with(TemporalAdjusters.nextOrSame(dow))

    private fun dow(kind: CupKind) = if (kind == CupKind.ELITE) DayOfWeek.TUESDAY else DayOfWeek.THURSDAY

    private fun legs(kind: CupKind, y: Int, month: Int, day: Int): List<LocalDate> {
        val first = on(y, month, day, dow(kind))
        return listOf(first, first.plusWeeks(1))
    }

    /** Rundy eliminacyjne: 0 = I runda (od 7 lipca), co 2 tygodnie; Liga Elity ma 3 rundy, pozostałe 4. */
    fun qualifying(kind: CupKind, y: Int, slot: Int): List<LocalDate> {
        val base = LocalDate.of(y, 7, 7).plusDays(14L * slot)
        return legs(kind, y, base.monthValue, base.dayOfMonth)
    }

    fun leaguePhase(kind: CupKind, y: Int, matchdays: Int): List<LocalDate> = listOf(
        y to (9 to 15), y to (9 to 29), y to (10 to 20), y to (11 to 3),
        y to (11 to 24), y to (12 to 8), y + 1 to (1 to 19), y + 1 to (1 to 26),
    ).take(matchdays).map { (yy, md) -> on(yy, md.first, md.second, dow(kind)) }

    fun playoff(kind: CupKind, y: Int) = legs(kind, y + 1, 2, 9)
    fun roundOf16(kind: CupKind, y: Int) = legs(kind, y + 1, 3, 2)
    fun quarter(kind: CupKind, y: Int) = legs(kind, y + 1, 4, 6)
    fun semi(kind: CupKind, y: Int) = legs(kind, y + 1, 4, 27)

    /** Finał Ligi Elity w niedzielę (ligi grają w soboty i środy), pozostałe w czwartek. */
    fun final(kind: CupKind, y: Int): LocalDate =
        if (kind == CupKind.ELITE) on(y + 1, 5, 24, DayOfWeek.SUNDAY) else on(y + 1, 5, 20, DayOfWeek.THURSDAY)

    fun superCup(y: Int): LocalDate = on(y, 8, 9, DayOfWeek.SUNDAY)

    private val eliteCache = HashMap<Int, Set<LocalDate>>()

    private fun eliteDates(y: Int): Set<LocalDate> = eliteCache.getOrPut(y) {
        val k = CupKind.ELITE
        ((0..2).flatMap { qualifying(k, y, it) } + leaguePhase(k, y, 8) + playoff(k, y) + roundOf16(k, y) + quarter(k, y) + semi(k, y)).toSet()
    }

    /** Wtorki zajęte przez Ligę Elity: puchary krajowe grają w pozostałe wtorki. */
    fun reserved(d: LocalDate): Boolean {
        val y = if (d.monthValue >= 7) d.year else d.year - 1
        return d in eliteDates(y)
    }
}

/**
 * Puchar europejski (GDD: Puchary europejskie): eliminacje (dwumecze, najsłabiej rozstawieni grają od I rundy),
 * faza ligowa (36 drużyn, 8 albo 6 meczów z różnymi rywalami), baraż miejsc 9–24, 1/8, ćwierćfinał,
 * półfinał (dwumecze) i finał na neutralnym stadionie.
 */
class EuroCup(
    id: Int,
    kind: CupKind,
    name: String,
    year: Int,
    private val europe: Europe,
    /** Liczba rund eliminacji (Liga Elity 3, pozostałe 4). */
    val qualifyingRounds: Int,
    val matchdays: Int,
) : Cup(id, kind, name, year, null) {
    /** Kluby wciąż w grze o fazę ligową (eliminacje). */
    val pool = ArrayList<Int>()
    /** Kluby wchodzące prosto do fazy ligowej z eliminacji wyższego pucharu (przegrani ostatniej rundy). */
    val leagueExtra = ArrayList<Int>()
    /** Liczba dwumeczów w każdej rundzie eliminacji (wyliczana na starcie sezonu). */
    val pairsPerRound = IntArray(4)
    val entrants = ArrayList<Int>()

    enum class Phase { QUALIFYING, LEAGUE, PLAYOFF, R16, QF, SF, FINAL, DONE }
    var phase = Phase.QUALIFYING
        private set
    var slot = -1
        private set
    private var current: List<CupTie> = emptyList()
    var table: LeagueTable? = null
        private set
    val leagueTeams = ArrayList<Int>()
    private var top8: List<Int> = emptyList()
    private var leagueFixtures: List<Fixture> = emptyList()

    /** Przegrani ostatnio rozstrzygniętej rundy eliminacji (odbiera ich [Europe] dla niższego pucharu). */
    var lastLosers: List<Int> = emptyList()
    var lastLosersSlot = -1

    fun start(game: Game, rng: Random) {
        nextQualifying(game, rng)
    }

    private fun nextQualifying(game: Game, rng: Random) {
        slot++
        while (slot < qualifyingRounds && pairsPerRound[slot] == 0) slot++
        if (slot >= qualifyingRounds) {
            // Faza ligowa rusza dopiero, gdy wyższy puchar skończy eliminacje (jego przegrani mogą tu wejść).
            if (europe.canStartLeague(this)) startLeague(game, rng) else pendingLeague = true
            return
        }
        roundNo = slot + 1
        stage = "Eliminacje, ${slot + 1}. runda"
        val m = minOf(pairsPerRound[slot], pool.size / 2)
        val bottom = pool.sortedByDescending { europe.seed(it) }.takeLast(2 * m)
        val pairs = europe.pairSeeded(bottom, rng)
        val dates = EuroCalendar.qualifying(kind, year, slot)
        current = pairs.map { (seeded, unseeded) ->
            if (rng.nextBoolean()) tie(game, seeded, unseeded, stage, dates) else tie(game, unseeded, seeded, stage, dates)
        }
        if (current.isEmpty()) nextQualifying(game, rng)
    }

    var pendingLeague = false
        private set

    fun startLeague(game: Game, rng: Random) {
        pendingLeague = false
        phase = Phase.LEAGUE
        stage = "Faza ligowa"
        roundNo = 10
        leagueTeams += pool
        leagueTeams += leagueExtra
        pool.clear()
        europe.reached(this, leagueTeams, Europe.Stage.LEAGUE)
        table = LeagueTable(leagueTeams)
        val dates = EuroCalendar.leaguePhase(kind, year, matchdays)
        // Spośród kilku losowań terminarza wybieramy to z najmniejszą liczbą meczów klubów z jednego kraju.
        var best: List<List<Pair<Int, Int>>> = emptyList()
        var bestClash = Int.MAX_VALUE
        repeat(25) {
            val rounds = RoundRobin.doubleRoundRobin(leagueTeams, rng).take(dates.size)
            val clash = rounds.sumOf { r -> r.count { (h, a) -> europe.countryOf(h) == europe.countryOf(a) } }
            if (clash < bestClash) { bestClash = clash; best = rounds }
        }
        val out = ArrayList<Fixture>()
        for ((i, r) in best.withIndex()) for ((h, a) in r) {
            out += Fixture(game.nextFixtureId(), -1, 10 + i, dates[i], h, a, id, stage = "Faza ligowa, ${i + 1}. kolejka")
        }
        leagueFixtures = out
        fixtures += out
        game.announceLeaguePhase(this)
    }

    fun recordLeague(f: Fixture) {
        table?.record(f.home, f.away, f.homeGoals, f.awayGoals)
    }

    override fun afterDay(game: Game, date: LocalDate, rng: Random) {
        when (phase) {
            Phase.QUALIFYING -> {
                if (current.isEmpty() || !current.all { it.decided }) return
                lastLosers = current.map { it.loser }
                lastLosersSlot = slot
                for (t in current) pool.remove(t.loser)
                current = emptyList()
                // Niższy puchar odbiera przegranych przed losowaniem kolejnej rundy ([Europe.afterDay]).
            }
            Phase.LEAGUE -> {
                if (!leagueFixtures.all { it.played }) return
                val st = table!!.standings().map { it.clubId }
                top8 = st.take(8)
                val po = st.drop(8).take(16)
                phase = Phase.PLAYOFF
                stage = "Baraż o 1/8 finału"
                roundNo = 20
                val dates = EuroCalendar.playoff(kind, year)
                // 9 z 24, 10 z 23...; wyżej sklasyfikowany gra rewanż u siebie.
                current = (0 until po.size / 2).map { i -> tie(game, po[po.size - 1 - i], po[i], stage, dates) }
                if (current.isEmpty()) advanceTo(game, Phase.R16, top8, rng)
            }
            Phase.PLAYOFF -> {
                if (!current.all { it.decided }) return
                val winners = current.map { it.winner }
                if (winners.size != top8.size) return advanceTo(game, Phase.R16, top8 + winners, rng)
                europe.reached(this, top8 + winners, Europe.Stage.R16)
                stage = "1/8 finału"
                phase = Phase.R16
                roundNo = 21
                val dates = EuroCalendar.roundOf16(kind, year)
                val pairs = europe.pairAvoidingCountry(top8, winners.shuffled(rng), rng)
                current = pairs.map { (seeded, other) -> tie(game, other, seeded, stage, dates) }
            }
            Phase.R16 -> if (current.all { it.decided }) advanceTo(game, Phase.QF, current.map { it.winner } + takeBye(), rng)
            Phase.QF -> if (current.all { it.decided }) advanceTo(game, Phase.SF, current.map { it.winner } + takeBye(), rng)
            Phase.SF -> if (current.all { it.decided }) advanceTo(game, Phase.FINAL, current.map { it.winner } + takeBye(), rng)
            Phase.FINAL -> if (current.all { it.decided }) {
                phase = Phase.DONE
                finish(game, current[0])
            }
            Phase.DONE -> Unit
        }
    }

    /** Wolny los przy nieparzystej liczbie drużyn (tylko w nietypowo małych rozgrywkach). */
    private var bye: Int? = null
    private fun takeBye(): List<Int> = listOfNotNull(bye).also { bye = null }

    private fun advanceTo(game: Game, requested: Phase, all: List<Int>, rng: Random) {
        if (all.size == 1) {
            phase = Phase.DONE
            current = emptyList()
            return finish(game, all[0], -1)
        }
        val next = if (all.size == 2) Phase.FINAL else requested
        var teams = all
        if (teams.size % 2 == 1) {
            bye = teams.random(rng)
            teams = teams - bye!!
        }
        phase = next
        val st = when (next) {
            Phase.QF -> Europe.Stage.QF
            Phase.SF -> Europe.Stage.SF
            Phase.FINAL -> Europe.Stage.FINAL
            else -> Europe.Stage.R16
        }
        europe.reached(this, teams, st)
        stage = Cup.roundName(teams.size)
        roundNo++
        val shuffled = teams.shuffled(rng)
        current = if (next == Phase.FINAL) {
            listOf(tie(game, shuffled[0], shuffled[1], stage, listOf(EuroCalendar.final(kind, year)), neutral = true))
        } else {
            val dates = if (next == Phase.QF) EuroCalendar.quarter(kind, year) else if (next == Phase.SF) EuroCalendar.semi(kind, year) else EuroCalendar.roundOf16(kind, year)
            shuffled.chunked(2).map { (x, y) -> tie(game, x, y, stage, dates) }
        }
    }

    fun isLeagueFixture(f: Fixture) = f.tieId < 0
    val inQualifying: Boolean get() = phase == Phase.QUALIFYING
    val currentQualifyingDone: Boolean get() = phase == Phase.QUALIFYING && current.isEmpty()
    fun continueQualifying(game: Game, rng: Random) = nextQualifying(game, rng)
}

/**
 * Turniej zimowy (GDD: Turnieje regionalne w przerwie zimowej): 8 klubów w 2 grupach po 4 (każdy z każdym,
 * jeden mecz), finał zwycięzców grup. Wszystkie mecze na neutralnym terenie.
 */
class WinterCup(
    id: Int,
    name: String,
    year: Int,
    val groups: List<List<Int>>,
    private val groupDates: List<LocalDate>,
    private val finalDate: LocalDate,
) : Cup(id, CupKind.WINTER, name, year, null) {
    val tables: List<LeagueTable> = groups.map { LeagueTable(it) }
    private var finalTie: CupTie? = null

    fun start(game: Game) {
        stage = "Faza grupowa"
        val pairs = listOf(listOf(0 to 1, 2 to 3), listOf(0 to 2, 1 to 3), listOf(0 to 3, 1 to 2))
        for ((g, teams) in groups.withIndex()) for ((md, list) in pairs.withIndex()) for ((x, y) in list) {
            if (x >= teams.size || y >= teams.size) continue
            fixtures += Fixture(game.nextFixtureId(), -1, md + 1, groupDates[md], teams[x], teams[y], id, -1,
                neutral = true, stage = "Grupa ${'A' + g}, ${md + 1}. kolejka")
        }
        roundNo = 3
    }

    fun record(f: Fixture) {
        val g = groups.indexOfFirst { f.home in it }
        if (g >= 0) tables[g].record(f.home, f.away, f.homeGoals, f.awayGoals)
    }

    override fun afterDay(game: Game, date: LocalDate, rng: Random) {
        if (finished) return
        val ft = finalTie
        if (ft == null) {
            if (fixtures.any { !it.played }) return
            val a = tables[0].standings().first().clubId
            val b = tables.getOrNull(1)?.standings()?.first()?.clubId ?: return finish(game, a, -1)
            roundNo = 4
            stage = "Finał"
            finalTie = tie(game, a, b, "Finał", listOf(maxOf(finalDate, date.plusDays(1))), neutral = true)
        } else if (ft.decided) finish(game, ft)
    }
}

/**
 * Sparingi zimowe: kluby, które nie grają w turnieju zimowym, rozgrywają do 3 meczów kontrolnych
 * z rywalami o podobnej reputacji (także zagranicznymi). Bez zwycięzcy, nagród, biletów i zawieszeń.
 */
class FriendlyCup(id: Int, name: String, year: Int) : Cup(id, CupKind.FRIENDLY, name, year, null) {
    override val finished: Boolean get() = fixtures.all { it.played }

    init { stage = "Sparingi" }

    /** Sparing na stadionie gospodarza: bilety przy ok. 1/3 zainteresowania meczem ligowym. */
    fun add(game: Game, date: LocalDate, home: Int, away: Int, no: Int) {
        fixtures += Fixture(game.nextFixtureId(), -1, no, date, home, away, id, -1, stage = "Sparing $no")
    }

    override fun afterDay(game: Game, date: LocalDate, rng: Random) {
        if (fixtures.all { it.played }) stage = "zakończone" else stage = "Sparingi"
    }
}
