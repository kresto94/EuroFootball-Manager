package efm.season

import efm.model.FinanceItem
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.pow
import kotlin.random.Random

/**
 * Puchary europejskie i ranking krajów (GDD: Puchary europejskie, Ranking krajów).
 * Sezon europejski trwa od 1 lipca do końca maja; uczestnicy z ostatniego zakończonego sezonu ligowego
 * i pucharu krajowego (kraje wiosna–jesień: z sezonu, który skończył się w listopadzie).
 */
class Europe(private val game: Game, val russiaAndBelarus: Boolean = true) {
    private val world get() = game.world

    enum class Stage { QUALIFYING, LEAGUE, R16, QF, SF, FINAL, WIN }

    /** Wartości rankingowe krajów z 5 ostatnich sezonów (najnowsza na końcu). */
    val coefficients = HashMap<String, ArrayDeque<Double>>()
    private val seasonPoints = HashMap<String, Double>()
    private val seasonEntrants = HashMap<String, Int>()
    private var rankingCache: List<String>? = null

    var cups: List<EuroCup> = emptyList()
        private set
    var superCup: KnockoutCup? = null
        private set
    var year = -1
        private set
    private var closed = true

    /** Zwycięzcy ostatniego zakończonego sezonu (do Superpucharu Europy). */
    val lastWinners = HashMap<CupKind, Int>()
    /** Historia: rok, puchar, zwycięzca, finalista. */
    val history = ArrayList<CupResult>()

    init {
        // Ranking startowy: fikcyjne wartości z siły lig (Anglia ok. 21 na sezon, Polska ok. 10, San Marino ok. 1).
        val rng = Random(world.seed * 4243L)
        for (c in world.countries.values) {
            val base = ((c.strength - 15).coerceAtLeast(0) / 75.0).pow(2) * 20 + 1
            coefficients[c.code] = ArrayDeque((0 until 5).map { base * (0.85 + 0.3 * rng.nextDouble()) })
        }
    }

    fun coefficient(code: String): Double = coefficients[code]?.sum() ?: 0.0

    /** Kraje od najwyższego współczynnika. */
    fun ranking(): List<String> = rankingCache ?: world.countries.keys.sortedByDescending { coefficient(it) }.also { rankingCache = it }

    fun rank(code: String): Int = ranking().indexOf(code) + 1

    /** Miejsca w pucharach według miejsca w rankingu: Liga Elity / Puchar Kontynentalny / Trofeum Federacji. */
    fun slots(rank: Int): Triple<Int, Int, Int> = when {
        rank <= 4 -> Triple(4, 2, 1)
        rank <= 6 -> Triple(3, 2, 1)
        rank <= 15 -> Triple(2, 2, 1)
        rank <= 33 -> Triple(1, 1, 2)
        else -> Triple(1, 0, 2)
    }

    fun countryOf(clubId: Int): String = world.club(clubId).countryCode

    /** Rozstawienie: reputacja klubu plus siła kraju w rankingu. */
    fun seed(clubId: Int): Double {
        val c = world.club(clubId)
        return c.reputation + coefficient(c.countryCode) * 0.3
    }

    private fun excluded(code: String) = !russiaAndBelarus && (code == "RUS" || code == "BLR")

    // ---------- Nowy sezon ----------

    fun newSeason(y: Int, rng: Random) {
        if (!closed) closeSeason()
        year = y
        closed = false
        seasonPoints.clear()
        seasonEntrants.clear()
        val elite = EuroCup(game.nextCupId(), CupKind.ELITE, CupKind.ELITE.label, y, this, 3, 8)
        val cont = EuroCup(game.nextCupId(), CupKind.CONTINENTAL, CupKind.CONTINENTAL.label, y, this, 4, 8)
        val fed = EuroCup(game.nextCupId(), CupKind.FEDERATION, CupKind.FEDERATION.label, y, this, 4, 6)
        cups = listOf(elite, cont, fed)

        for (code in ranking()) {
            if (excluded(code)) continue
            val (e, c, f) = slots(rank(code))
            val table = game.lastTopStandings[code] ?: world.leaguesOf(code).first { it.level == 1 }.clubIds
                .sortedByDescending { world.club(it).reputation }
            val taken = HashSet<Int>()
            fun take(n: Int, first: Int? = null): List<Int> {
                val out = ArrayList<Int>()
                if (first != null && n > 0 && first !in taken) { out += first; taken += first }
                for (id in table) { if (out.size >= n) break; if (id !in taken) { out += id; taken += id } }
                return out
            }
            elite.entrants += take(e)
            val cupWinner = game.lastCupWinner[code]?.takeIf { it !in taken }
            cont.entrants += take(c, cupWinner)
            fed.entrants += take(f, if (c == 0) cupWinner else null)
            seasonEntrants[code] = taken.size
        }
        for (cup in cups) cup.pool += cup.entrants

        // Liczba dwumeczów w każdej rundzie eliminacji tak, by do fazy ligowej weszło 36 drużyn.
        plan(elite, IntArray(4), 36)
        val intoCont = IntArray(4) { s -> if (s in 1..3) elite.pairsPerRound[s - 1] else 0 }
        plan(cont, intoCont, 36)
        val intoFed = IntArray(4) { s -> if (s in 1..3) cont.pairsPerRound[s - 1] else 0 }
        plan(fed, intoFed, 36 - cont.pairsPerRound[3])

        for (cup in cups) {
            game.registerCup(cup)
            cup.start(game, rng)
        }

        superCup = null
        val ew = lastWinners[CupKind.ELITE]
        val cw = lastWinners[CupKind.CONTINENTAL]
        if (ew != null && cw != null && ew != cw) {
            val sc = KnockoutCup(game.nextCupId(), CupKind.EURO_SUPER, CupKind.EURO_SUPER.label, y, null,
                listOf(ew, cw), listOf(EuroCalendar.superCup(y)), neutralFinal = true)
            superCup = sc
            game.registerCup(sc)
            sc.start(game, rng)
        }
    }

    /** Rozkłada odpadanie na rundy eliminacji: w każdej rundzie ok. równa część nadwyżki ponad [target]. */
    private fun plan(cup: EuroCup, incoming: IntArray, target: Int) {
        var p = cup.pool.size
        val rounds = cup.qualifyingRounds
        for (s in 0 until rounds) {
            val future = (s + 1 until rounds).sumOf { incoming[it] }
            val excess = p + future - target
            val m = if (excess <= 0) 0 else minOf(ceil(excess.toDouble() / (rounds - s)).toInt(), p / 2)
            cup.pairsPerRound[s] = m
            p = p - m + (if (s + 1 < 4) incoming[s + 1] else 0)
        }
    }

    fun canStartLeague(cup: EuroCup): Boolean {
        val i = cups.indexOf(cup)
        return i <= 0 || cups[i - 1].phase != EuroCup.Phase.QUALIFYING
    }

    /** Koniec dnia: przegrani eliminacji spadają do niższego pucharu, potem losowanie kolejnej rundy. */
    fun afterDay(rng: Random) {
        for ((i, cup) in cups.withIndex()) {
            if (cup.inQualifying && cup.currentQualifyingDone && cup.lastLosersSlot == cup.slot && cup.lastLosers.isNotEmpty()) {
                val losers = cup.lastLosers
                cup.lastLosers = emptyList()
                val lower = cups.getOrNull(i + 1)
                if (lower != null) {
                    val lastRound = cup.slot == cup.qualifyingRounds - 1
                    if (lastRound && lower.inQualifying && lower.qualifyingRounds - 1 == cup.slot) lower.leagueExtra += losers
                    else if (lower.inQualifying) lower.pool += losers
                    else lower.leagueExtra += losers
                    for (id in losers) game.announce(id, "Odpadnięcie z eliminacji: ${cup.name} → ${lower.name}")
                } else for (id in losers) game.announce(id, "Odpadnięcie z eliminacji: ${cup.name}")
                cup.continueQualifying(game, rng)
            } else if (cup.inQualifying && cup.currentQualifyingDone && cup.slot < 0) {
                cup.continueQualifying(game, rng)
            }
            if (cup.pendingLeague && canStartLeague(cup)) cup.startLeague(game, rng)
        }
        if (!closed && cups.isNotEmpty() && cups.all { it.finished } && (superCup?.finished != false)) closeSeason()
    }

    // ---------- Punkty, nagrody, reputacja ----------

    /** Mecz europejski: punkty rankingowe kraju (zwycięstwo 2, remis 1; eliminacje połowa) i nagrody za wynik. */
    fun onResult(cup: Cup, f: Fixture) {
        if (cup.kind == CupKind.EURO_SUPER) return
        val qual = cup is EuroCup && f.round < 10
        val k = if (qual) 0.5 else 1.0
        val hg = f.homeGoals
        val ag = f.awayGoals
        val ph = if (hg > ag) 2.0 else if (hg == ag) 1.0 else 0.0
        val pa = if (ag > hg) 2.0 else if (hg == ag) 1.0 else 0.0
        seasonPoints.merge(countryOf(f.home), ph * k, Double::plus)
        seasonPoints.merge(countryOf(f.away), pa * k, Double::plus)
        if (cup is EuroCup && cup.isLeagueFixture(f)) {
            cup.recordLeague(f)
            val prize = PRIZES.getValue(cup.kind)
            for ((club, pts) in listOf(f.home to ph, f.away to pa)) {
                val amount = when (pts) { 2.0 -> prize.win; 1.0 -> prize.draw; else -> 0L }
                if (amount > 0) world.club(club).record(FinanceItem.PRIZES_EUROPE, amount)
            }
        }
        if (qual && f.decider) {
            val prize = PRIZES.getValue(cup.kind).qualifying
            world.club(f.home).record(FinanceItem.PRIZES_EUROPE, prize)
            world.club(f.away).record(FinanceItem.PRIZES_EUROPE, prize)
        }
    }

    /** Awans do etapu: premia, punkty rankingowe kraju (faza ligowa 4/2/1, każda runda pucharowa +1) i reputacja. */
    fun reached(cup: Cup, clubs: List<Int>, stage: Stage) {
        val prize = PRIZES.getValue(cup.kind)
        val (amount, bonus, rep) = when (stage) {
            Stage.LEAGUE -> Triple(prize.league, when (cup.kind) { CupKind.ELITE -> 4.0; CupKind.CONTINENTAL -> 2.0; else -> 1.0 }, 1)
            Stage.R16 -> Triple(prize.r16, 1.0, 1)
            Stage.QF -> Triple(prize.qf, 1.0, 1)
            Stage.SF -> Triple(prize.sf, 1.0, 1)
            Stage.FINAL -> Triple(prize.final, 1.0, 0)
            Stage.WIN -> Triple(prize.winner, 0.0, 2)
            Stage.QUALIFYING -> Triple(0L, 0.0, 0)
        }
        for (id in clubs) {
            val club = world.club(id)
            if (amount > 0) club.record(FinanceItem.PRIZES_EUROPE, amount)
            if (bonus > 0) seasonPoints.merge(club.countryCode, bonus, Double::plus)
            if (rep > 0) {
                val gained = (club.reputation + rep).coerceAtMost(100) - club.reputation
                club.reputation += gained
                club.europeRep += gained
            }
        }
    }

    /** Zwycięzca pucharu (wywołuje [Game.cupFinished]). */
    fun finished(cup: Cup) {
        if (cup.kind == CupKind.EURO_SUPER) {
            world.club(cup.winner).record(FinanceItem.PRIZES_EUROPE, (5_000_000 * ECONOMY_SCALE).toLong())
            if (cup.runnerUp >= 0) world.club(cup.runnerUp).record(FinanceItem.PRIZES_EUROPE, (4_000_000 * ECONOMY_SCALE).toLong())
        } else {
            reached(cup, listOf(cup.winner), Stage.WIN)
            lastWinners[cup.kind] = cup.winner
        }
        history += CupResult(cup.year, cup.kind, cup.name, null, cup.winner, cup.runnerUp)
    }

    /** Koniec sezonu europejskiego: wartość kraju = punkty / liczba jego klubów w pucharach; ranking z 5 lat. */
    fun closeSeason() {
        if (closed) return
        closed = true
        for ((code, n) in seasonEntrants) {
            val v = (seasonPoints[code] ?: 0.0) / max(1, n)
            val q = coefficients.getOrPut(code) { ArrayDeque() }
            q.addLast(v)
            while (q.size > 5) q.removeFirst()
        }
        rankingCache = null
        for (cup in cups) game.unregisterCup(cup)
        superCup?.let { game.unregisterCup(it) }
    }

    // ---------- Losowania ----------

    /** Pary: lepsza połowa (rozstawieni) z gorszą, bez meczów klubów z jednego kraju, jeśli się da. */
    fun pairSeeded(teams: List<Int>, rng: Random): List<Pair<Int, Int>> {
        val sorted = teams.sortedByDescending { seed(it) }
        val half = sorted.size / 2
        return pairAvoidingCountry(sorted.take(half), sorted.drop(half).shuffled(rng), rng)
    }

    fun pairAvoidingCountry(a: List<Int>, b: List<Int>, rng: Random): List<Pair<Int, Int>> {
        val bb = b.toMutableList()
        for (i in a.indices) {
            if (i >= bb.size || countryOf(a[i]) != countryOf(bb[i])) continue
            val j = (bb.indices).firstOrNull { j -> j != i && countryOf(bb[j]) != countryOf(a[i]) && (j >= a.size || countryOf(a[j]) != countryOf(bb[i])) }
            if (j != null) bb[i] = bb[j].also { bb[j] = bb[i] }
        }
        return a.indices.filter { it < bb.size }.map { a[it] to bb[it] }
    }

    class Prize(val qualifying: Long, val league: Long, val win: Long, val draw: Long, val r16: Long, val qf: Long, val sf: Long, val final: Long, val winner: Long)

    companion object {
        /**
         * Skala ekonomii gry względem rzeczywistości: pensje i przychody klubów są ok. 0,55 prawdziwych
         * (np. klub Premier League ok. 190 mln € przychodu zamiast ok. 350 mln €), więc nagrody UEFA też.
         */
        const val ECONOMY_SCALE = 0.55

        private fun prize(vararg uefa: Long): Prize {
            val v = uefa.map { (it * ECONOMY_SCALE / 10_000).toLong() * 10_000 }
            return Prize(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8])
        }

        /** Nagrody: kwoty UEFA 2024/25 (zaokrąglone) przeliczone przez [ECONOMY_SCALE]. */
        val PRIZES = mapOf(
            CupKind.ELITE to prize(500_000, 18_600_000, 2_100_000, 700_000, 11_000_000, 12_500_000, 15_000_000, 18_500_000, 6_500_000),
            CupKind.CONTINENTAL to prize(300_000, 4_300_000, 450_000, 150_000, 1_750_000, 2_500_000, 3_600_000, 6_500_000, 6_000_000),
            CupKind.FEDERATION to prize(200_000, 3_200_000, 400_000, 133_000, 800_000, 1_300_000, 2_500_000, 4_000_000, 3_000_000),
            CupKind.EURO_SUPER to Prize(0, 0, 0, 0, 0, 0, 0, 0, 0),
            CupKind.DOMESTIC to Prize(0, 0, 0, 0, 0, 0, 0, 0, 0),
            CupKind.DOMESTIC_SUPER to Prize(0, 0, 0, 0, 0, 0, 0, 0, 0),
        )
    }
}

class CupResult(val year: Int, val kind: CupKind, val name: String, val countryCode: String?, val winner: Int, val runnerUp: Int)
