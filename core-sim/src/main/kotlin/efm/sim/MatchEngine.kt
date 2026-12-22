package efm.sim

import efm.model.Attr
import efm.model.Habit
import efm.model.Hidden
import efm.model.Player
import efm.model.Position
import efm.model.PositionRating
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

data class EngineConfig(
    /** Premia gospodarzy do atrybutów (0,10 = 10%). */
    val homeAdvantage: Double = 0.10,
    /** Zakres prędkości maksymalnej w m/s dla Szybkości 1 i 20 (GDD: balans szybkości). */
    val minTopSpeed: Double = 7.0,
    val maxTopSpeed: Double = 9.0,
    /**
     * Normalizacja poziomu: atrybuty obu drużyn przesuwane są tak, by średnia meczu równała się średniej
     * jedenastek Ekstraklasy. O przewadze decyduje różnica umiejętności, a nie poziom ligi, więc w IV lidze
     * pada podobnie dużo goli co w Ekstraklasie (jak w prawdziwej piłce). 1.0 = pełna, 0.0 = wyłączona.
     */
    val levelNormalization: Double = 1.0,
    /** Zmiany: 5 zawodników w 3 okienkach; przerwa nie liczy się jako okienko (przepisy IFAB). */
    val maxSubstitutions: Int = 5,
    val substitutionWindows: Int = 3,
)

/** Średnie atrybutów 22 zawodników w meczu Ekstraklasy (kolejność jak [Attr]); punkt odniesienia normalizacji. */
internal val REFERENCE_ATTRS = doubleArrayOf(
    10.54, 9.72, 7.98, 8.37, 9.31, 7.52, 6.20, 9.08, 11.29, 10.02, 9.85, 10.27, 8.62, 11.24, 10.49, 10.44, 10.64, 3.45, 3.39, 3.43,
)

/**
 * Silnik meczowy z ciągłym ruchem (GDD: Taktyka i silnik meczowy).
 * Krok symulacji 0,1 s, 54 000 kroków na mecz. Pozycje w metrach na boisku 105 × 68.
 * Gospodarze atakują w stronę x = 105, goście w stronę x = 0.
 */
class MatchEngine(private val config: EngineConfig = EngineConfig()) {
    /** Cały mecz naraz (mecze nieoglądane). */
    fun play(
        home: TeamSheet,
        away: TeamSheet,
        seed: Long,
        mode: SimMode = SimMode.FULL,
        observer: MatchObserver? = null,
    ): MatchResult = start(home, away, seed, mode, observer).also { it.runToEnd() }.result()

    /** Mecz krok po kroku, ze zmianami na żywo (mecz oglądany przez gracza). */
    fun start(
        home: TeamSheet,
        away: TeamSheet,
        seed: Long,
        mode: SimMode = SimMode.FULL,
        observer: MatchObserver? = null,
    ): LiveMatch = LiveMatch(Sim(config, home, away, Random(seed), mode, observer))
}

/**
 * Mecz na żywo. Widok 2D przesuwa symulację o kolejne sekundy i może w każdej chwili zlecić zmianę
 * zawodnika (wykona się przy najbliższej przerwie w grze, jak w prawdziwym meczu) albo zmienić instrukcje
 * (działają od razu).
 */
class LiveMatch internal constructor(private val sim: Sim) {
    val second: Double get() = sim.clock
    val finished: Boolean get() = sim.finished
    val score: Pair<Int, Int> get() = sim.score()

    /** Przesuwa mecz o [seconds] sekund czasu gry. */
    fun advance(seconds: Double) = sim.advance(seconds)
    fun runToEnd() = sim.advance(Double.MAX_VALUE)
    fun result(): MatchResult { check(finished) { "Mecz trwa" }; return sim.result() }

    fun onPitch(team: Int): List<Player> = sim.onPitch(team)
    fun bench(team: Int): List<Player> = sim.benchOf(team)
    fun substitutionsLeft(team: Int): Int = sim.subsLeft(team)

    /** Zleca zmianę; false, gdy zawodników nie ma na boisku / ławce albo limit zmian jest wyczerpany. */
    fun substitute(team: Int, outPlayerId: Int, inPlayerId: Int): Boolean = sim.queueSub(team, outPlayerId, inPlayerId)

    fun setInstructions(team: Int, instructions: TeamInstructions) { sim.manual[team] = true; sim.setInstructions(team, instructions, live = true) }
    /** Zmiana ustawienia w trakcie meczu (zawodnicy z pola dostają nowe role). */
    fun changeFormation(team: Int, formation: Formation) { sim.manual[team] = true; sim.changeFormation(team, formation) }
    fun formation(team: Int): Formation = sim.formationOf(team)

    /** Odprawa (np. w przerwie): nowy mnożnik atrybutów drużyny w miejsce poprzedniej odprawy. */
    fun teamTalk(team: Int, factor: Double) = sim.teamTalk(team, factor)
    fun instructions(team: Int): TeamInstructions = sim.instructionsOf(team)

    /** Zawodnik w slocie 0..21 (0–10 gospodarze, 11–21 goście, kolejność ramek [MatchObserver.onFrame]); po zmianie slot zajmuje wchodzący. */
    fun slotPlayer(slot: Int): Player = sim.slotPlayer(slot)
    /** Czy slot gra (false po czerwonej kartce albo zejściu z urazem bez zmiany). */
    fun slotActive(slot: Int): Boolean = sim.slotActive(slot)
    /** Zawodnik przy piłce (slot) albo -1. */
    val ballOwner: Int get() = sim.ballOwner
    fun stats(team: Int): TeamStats = sim.statsOf(team)
    /** Kondycja zawodnika w slocie, 0..1. */
    fun condition(slot: Int): Double = sim.conditionOf(slot)
}

internal class Sim(
    private val cfg: EngineConfig,
    home: TeamSheet,
    away: TeamSheet,
    private val rng: Random,
    private val mode: SimMode,
    private val observer: MatchObserver?,
) {
    private val sheets = arrayOf(home, away)
    /** Bieżący efekt odprawy każdej drużyny. */
    private val talk = doubleArrayOf(home.talkFactor, away.talkFactor)
    /** Ustawienie i mapa taktyczna drużyn (zmienne w trakcie meczu). */
    private val formations = arrayOf(home.formation, away.formation)
    private val maps = arrayOf(home.map, away.map)
    /** Slot ustawienia zawodnika [i] (po zmianie ustawienia zawodnicy dostają nowe role; bramkarz zawsze 0). */
    private val role = IntArray(22) { it % 11 }
    private val n = 22
    private val people: Array<Player> = (home.players + away.players).toTypedArray()
    private val benches = arrayOf(home.bench.toMutableList(), away.bench.toMutableList())
    private val instr = arrayOf(home.instructions, away.instructions)
    private val pendingOrders = arrayOf(home.orders.toMutableList(), away.orders.toMutableList())
    private val liveSubs = arrayOf(mutableListOf<Pair<Int, Int>>(), mutableListOf())
    private val subsUsed = IntArray(2)
    private val windowsUsed = IntArray(2)
    private val aiFlags = arrayOf(HashSet<String>(), HashSet())
    /** Gracz sam zmienił ustawienie lub instrukcje w trakcie meczu: asystent już ich nie rusza (dalej zmienia zmęczonych). */
    val manual = BooleanArray(2)

    // Atrybuty jako Double z normalizacją poziomu, premią gospodarzy i formą.
    private val a = Array(Attr.entries.size) { DoubleArray(n) }
    private val shift = DoubleArray(Attr.entries.size)
    private val topSpeed = DoubleArray(n)
    private val accel = DoubleArray(n)
    private val condition = DoubleArray(n)
    private val active = BooleanArray(n) { true }
    private val injuredOnPitch = BooleanArray(n)

    private val x = DoubleArray(n)
    private val y = DoubleArray(n)
    private val vx = DoubleArray(n)
    private val vy = DoubleArray(n)
    private val tx = DoubleArray(n)
    private val ty = DoubleArray(n)
    private val runOffset = DoubleArray(n)
    private val runTimer = DoubleArray(n)
    /** Jak daleko za linię spalonego zawodnik wybiega, mylnie oceniając pozycję (słabe Ustawianie się = więcej). */
    private val offsideOvershoot = DoubleArray(n)
    private val tackleCooldown = DoubleArray(n)

    // Piłka
    private enum class BallState { OWNED, PASS, LOOSE, CROSS, SHOT }
    private var state = BallState.OWNED
    private var owner = -1
    private var lastTouch = -1
    private var passer = -1
    private var crossQuality = 0.0
    private var receiver = -1
    private var lastPasser = -1
    private var lastPassTime = -100.0
    private var bx = L / 2
    private var by = W / 2
    private var bz = 0.0
    private var bvx = 0.0
    private var bvy = 0.0
    private var bvz = 0.0
    private var flightEnd = 0.0
    private var crossX = 0.0
    private var crossY = 0.0
    private var decisionTimer = 0.0
    private var dribbleX = 0.0
    private var dribbleY = 0.0
    private var shotOutcome = EventType.MISS
    private var shooter = -1
    private var time = 0.0
    private var tick = 0
    private var halfTimeDone = false
    var finished = false
        private set

    /** Sekundy, przez które piłka jest poza grą (czas efektywny ok. 55–60 min, jak w prawdziwych meczach). */
    private var deadTime = 0.0
    private var stoppagePending = false
    /** Rzut od bramki: bramkarz zagrywa krótko tylko do wolnego obrońcy, inaczej długo. */
    private var goalKickPending = false
    /** Przy aucie, rzucie od bramki i rożnym nie ma spalonego przy pierwszym podaniu. */
    private var noOffsideNextPass = false

    private val stats = arrayOf(TeamStats(), TeamStats())
    private val events = mutableListOf<MatchEvent>()
    private val tmp = DoubleArray(2)

    /** Statystyki występu: jedna linia na zawodnika, także zmiennika. */
    private class Line(val player: Player, val team: Int, val fromSecond: Double) {
        var rating = 0.0
        var goals = 0
        var assists = 0
        var yellow = 0
        var red = false
        var injuryDays = 0
        var toSecond = -1.0
        var endCondition = 1.0
    }
    private val lines = ArrayList<Line>()
    private val slotLine = arrayOfNulls<Line>(n)
    private fun acc(i: Int): Line = slotLine[i]!!

    init {
        for (k in Attr.entries.indices) {
            shift[k] = cfg.levelNormalization * (REFERENCE_ATTRS[k] - people.sumOf { it.attrs[k] }.toDouble() / n)
        }
        for (i in 0 until n) {
            loadPlayer(i, people[i])
            slotLine[i] = Line(people[i], team(i), 0.0).also { lines += it }
        }
    }

    private fun loadPlayer(i: Int, p: Player) {
        people[i] = p
        val boost = (if (team(i) == 0) 1.0 + cfg.homeAdvantage else 1.0) * sheets[team(i)].managerFactor * talk[team(i)]
        // Forma 1..10 -> 0,87..1,08; morale 1..7 -> 0,96..1,04 (4 = bez zmian).
        val formFactor = (0.85 + 0.023 * p.form) * (0.96 + (p.morale.coerceIn(1.0, 7.0) - 1.0) / 6.0 * 0.08)
        for (attr in Attr.entries) a[attr.ordinal][i] = (p[attr] + shift[attr.ordinal]).coerceIn(1.0, 25.0) * boost * formFactor
        topSpeed[i] = cfg.minTopSpeed + (cfg.maxTopSpeed - cfg.minTopSpeed) * (p[Attr.PACE] - 1) / 19.0
        accel[i] = 4.0 + 0.06 * p[Attr.AGILITY]
        condition[i] = p.condition
        injuredOnPitch[i] = false
        offsideOvershoot[i] = 0.0
    }

    val clock: Double get() = time
    fun score() = stats[0].goals to stats[1].goals

    fun advance(seconds: Double) {
        if (finished) return
        if (tick == 0 && time == 0.0) kickoff(0)
        val end = if (seconds == Double.MAX_VALUE) Double.MAX_VALUE else time + seconds
        while (time < 90 * 60.0 && time < end) step()
        if (time >= 90 * 60.0 && !finished) {
            finished = true
            for (i in 0 until n) if (active[i]) closeLine(i)
            emit(EventType.FULL_TIME, -1, null, "Koniec meczu. ${sheets[0].name} ${stats[0].goals}:${stats[1].goals} ${sheets[1].name}")
        }
    }

    private fun step() {
        val dt = DT
        if (!halfTimeDone && time >= 45 * 60.0) { halfTimeDone = true; halfTime() }
        if (stoppagePending) { stoppagePending = false; handleStoppage(halfTime = false) }
        if (tick % mode.targetEveryTicks == 0) computeTargets()
        if (deadTime > 0) {
            // Piłka poza grą: zegar biegnie, zawodnicy wracają na pozycje.
            deadTime -= dt
            if (tick % mode.targetEveryTicks == 0) movePlayers(dt * mode.targetEveryTicks)
        } else {
            movePlayers(dt)
            updateBall(dt)
            val possTeam = if (owner >= 0) team(owner) else if (lastTouch >= 0) team(lastTouch) else -1
            if (possTeam >= 0) stats[possTeam].possessionSeconds += dt
        }
        observer?.onFrame(time, x, y, bx, by, bz)
        time += dt
        tick++
    }

    fun result(): MatchResult = MatchResult(sheets[0].name, sheets[1].name, stats[0], stats[1], events, ratings())

    // ---------- Pomocnicze ----------

    private fun team(i: Int) = i / 11
    private fun slot(i: Int) = i % 11
    /** Atrybut z uwzględnieniem zmęczenia (kondycja 100% = pełna wartość, 50% = −7,5%) i kontuzji. */
    private fun attr(at: Attr, i: Int) = a[at.ordinal][i] * (0.85 + 0.15 * condition[i]) * (if (injuredOnPitch[i]) 0.75 else 1.0)
    private fun dir(t: Int) = if (t == 0) 1.0 else -1.0
    private fun goalX(t: Int) = if (t == 0) L else 0.0 // bramka, którą atakuje drużyna t
    private fun relX(t: Int, ax: Double) = if (t == 0) ax / L else 1.0 - ax / L
    private fun relY(t: Int, ay: Double) = if (t == 0) ay / W else 1.0 - ay / W
    private fun absX(t: Int, rx: Double) = if (t == 0) rx * L else (1.0 - rx) * L
    private fun absY(t: Int, ry: Double) = if (t == 0) ry * W else (1.0 - ry) * W
    private fun sig(v: Double) = 1.0 / (1.0 + exp(-v))
    /** Szybsza od kotlin.math.hypot (która w JVM liczy z pełną dokładnością StrictMath). */
    private fun hypot(dx: Double, dy: Double) = sqrt(dx * dx + dy * dy)
    private fun gk(t: Int) = t * 11
    private fun minute() = (time / 60).toInt()
    private fun members(t: Int) = (t * 11 until t * 11 + 11).filter { active[it] }
    private fun outfield(t: Int) = (t * 11 + 1 until t * 11 + 11).filter { active[it] }
    private fun inPenaltyArea(t: Int, px: Double, py: Double) = relX(t, px) > 88.5 / L && abs(py - W / 2) < 20.16

    private fun nearestOpponentDist(i: Int): Double {
        val o = 1 - team(i)
        var best = Double.MAX_VALUE
        for (j in o * 11 until o * 11 + 11) if (active[j]) best = min(best, hypot(x[j] - x[i], y[j] - y[i]))
        return best
    }

    private fun distToSegment(px: Double, py: Double, ax: Double, ay: Double, cx: Double, cy: Double): Double {
        val dx = cx - ax
        val dy = cy - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }

    /** xG ostatniego strzału (do oceny groźności akcji w skrótach). */
    private var lastShotXg = 0.0

    private fun emit(type: EventType, t: Int, player: String?, text: String) {
        val shotType = type == EventType.GOAL || type == EventType.SAVE || type == EventType.MISS || type == EventType.BLOCK
        val e = MatchEvent(time, type, t, player, text, if (shotType) lastShotXg else 0.0)
        events += e
        observer?.onEvent(e)
    }

    private fun setDead(seconds: Double) {
        deadTime = seconds
        stoppagePending = true
    }

    // ---------- Restarty ----------

    private fun kickoff(kickingTeam: Int) {
        for (i in 0 until n) {
            if (!active[i]) continue
            val t = team(i)
            val s = formations[t].slots[role[i]]
            val rx = min(s.x * 0.6, 0.47)
            x[i] = absX(t, rx)
            y[i] = absY(t, s.y)
            vx[i] = 0.0
            vy[i] = 0.0
        }
        // Wykonawca: najbardziej wysunięty zawodnik drużyny rozpoczynającej.
        val taker = members(kickingTeam).maxBy { relX(kickingTeam, x[it]) }
        x[taker] = L / 2 - dir(kickingTeam) * 0.5
        y[taker] = W / 2
        giveBall(taker)
        decisionTimer = 0.5
        emit(EventType.KICKOFF, kickingTeam, null, "Rozpoczęcie gry: ${sheets[kickingTeam].name}.")
    }

    fun teamTalk(t: Int, factor: Double) {
        val k = factor / talk[t]
        talk[t] = factor
        for (i in t * 11 until t * 11 + 11) for (arr in a) arr[i] *= k
    }

    private fun halfTime() {
        emit(EventType.HALF_TIME, -1, null, "Przerwa. ${stats[0].goals}:${stats[1].goals}")
        for (t in 0..1) sheets[t].halftimeTalk?.let { teamTalk(t, it(stats[t].goals, stats[1 - t].goals)) }
        for (i in 0 until n) condition[i] = min(1.0, condition[i] + 0.05)
        handleStoppage(halfTime = true)
        kickoff(1)
    }

    private fun giveBall(i: Int) {
        owner = i
        lastTouch = i
        state = BallState.OWNED
        bx = x[i]; by = y[i]; bz = 0.0
        bvx = 0.0; bvy = 0.0; bvz = 0.0
        // Pod presją decyzja szybciej, z wolną przestrzenią zawodnik dłużej utrzymuje piłkę.
        decisionTimer = if (nearestOpponentDist(i) < 4.0) 0.5 + rng.nextDouble() * 0.5 else 0.9 + rng.nextDouble() * 0.8
        dribbleX = x[i]; dribbleY = y[i]
    }

    private fun nearestOf(t: Int, px: Double, py: Double, includeGk: Boolean): Int {
        var best = -1
        var bd = Double.MAX_VALUE
        for (j in t * 11 until t * 11 + 11) {
            if (!active[j] || (!includeGk && j == gk(t))) continue
            val d = hypot(x[j] - px, y[j] - py)
            if (d < bd) { bd = d; best = j }
        }
        return best
    }

    private fun outOfPlay() {
        val lastTeam = if (lastTouch >= 0) team(lastTouch) else 0
        val other = 1 - lastTeam
        if (by < 0 || by > W) {
            // Aut dla rywali drużyny, która dotknęła piłki ostatnia.
            val py = by.coerceIn(0.0, W)
            val px = bx.coerceIn(1.0, L - 1.0)
            val taker = nearestOf(other, px, py, includeGk = false)
            x[taker] = px; y[taker] = py.coerceIn(0.5, W - 0.5)
            giveBall(taker)
            noOffsideNextPass = true
            setDead(7.0 + rng.nextDouble(6.0))
            return
        }
        // Linia końcowa
        val endTeamAttacking = if (bx > L) 0 else 1 // drużyna, która atakuje tę bramkę
        if (lastTeam == endTeamAttacking) {
            goalKick(1 - endTeamAttacking)
        } else {
            corner(endTeamAttacking, if (by < W / 2) 0.5 else W - 0.5)
        }
    }

    private fun goalKick(t: Int) {
        val g = gk(t)
        x[g] = if (t == 0) 5.5 else L - 5.5
        y[g] = W / 2
        giveBall(g)
        decisionTimer = 1.0
        setDead(14.0 + rng.nextDouble(10.0))
        goalKickPending = true
        noOffsideNextPass = true
    }

    private fun setPieceTaker(t: Int, score: (Int) -> Double): Int = outfield(t).maxBy(score)

    private fun corner(t: Int, cy: Double) {
        stats[t].corners++
        emit(EventType.CORNER, t, null, "Rzut rożny dla ${sheets[t].name}.")
        val cx = if (t == 0) L - 0.5 else 0.5
        val taker = setPieceTaker(t) { attr(Attr.SET_PIECES, it) + attr(Attr.CROSSING, it) * 0.5 }
        x[taker] = cx; y[taker] = cy
        giveBall(taker)
        setDead(20.0 + rng.nextDouble(12.0))
        noOffsideNextPass = true
        // Co szósty rożny rozegrany krótko.
        if (rng.nextDouble() < 0.16) decisionTimer = 0.3 else launchCross(taker, isSetPiece = true)
    }

    // ---------- Cele ruchu ----------

    /** Względna pozycja przedostatniego zawodnika drużyny [def] (linia spalonego) z perspektywy atakujących. */
    private fun offsideLine(def: Int): Double {
        val att = 1 - def
        var first = 0.0
        var second = 0.0
        for (j in def * 11 until def * 11 + 11) {
            if (!active[j]) continue
            val r = relX(att, x[j])
            if (r > first) { second = first; first = r } else if (r > second) second = r
        }
        return max(second, 0.5)
    }

    private fun computeTargets() {
        val possTeam = if (owner >= 0) team(owner) else if (lastTouch >= 0) team(lastTouch) else 0
        for (t in 0..1) {
            val brx = relX(t, bx).coerceIn(0.0, 1.0)
            val bry = relY(t, by).coerceIn(0.0, 1.0)
            val attacking = t == possTeam
            val mentalityShift = (instr[t].mentality - 3) * 0.02
            val line = if (attacking) offsideLine(1 - t) else 1.0
            for (s in 0 until 11) {
                val i = t * 11 + s
                if (!active[i]) continue
                maps[t].target(brx, bry, role[i], tmp)
                var rx = tmp[0] + mentalityShift
                var ry = tmp[1]
                if (s != 0) {
                    if (attacking) {
                        rx += 0.04 + runOffset[i]
                        ry = 0.5 + (ry - 0.5) * 1.12
                        // Napastnicy pilnują linii spalonego; słabo ustawiający się wybiegają za nią.
                        if (rx > line) rx = max(line - 0.006 + offsideOvershoot[i], relX(t, bx).coerceAtMost(line))
                    } else {
                        rx -= 0.03
                    }
                }
                tx[i] = absX(t, rx.coerceIn(0.01, 0.99))
                ty[i] = absY(t, ry.coerceIn(0.02, 0.98))
            }
            // Bramkarz: na linii między piłką a środkiem bramki.
            val g = gk(t)
            val ownGoalX = goalX(1 - t)
            val dist = hypot(bx - ownGoalX, by - W / 2)
            val out = (dist / 40.0).coerceIn(0.0, 1.0)
            tx[g] = ownGoalX + dir(t) * (1.5 + 6.0 * (1 - out) * 0.3 + out * 3.0)
            ty[g] = W / 2 + (by - W / 2) * 0.12
        }

        val defTeam = 1 - possTeam
        if (state == BallState.OWNED || state == BallState.PASS) {
            // Pressing: 1–2 najbliżsi obrońcy idą do piłki.
            val pressers = if (instr[defTeam].pressing > 0.6) 2 else 1
            val cand = outfield(defTeam).sortedBy { hypot(x[it] - bx, y[it] - by) }
            val pressZone = relX(defTeam, bx) // jak daleko od własnej bramki jest piłka
            for (k in 0 until min(pressers, cand.size)) {
                val j = cand[k]
                if (k == 1 && pressZone < 0.4 - instr[defTeam].pressing * 0.3) continue
                // Stań między piłką a własną bramką.
                val gx = goalX(possTeam)
                val ang = atan2(W / 2 - by, gx - bx)
                tx[j] = bx + cos(ang) * 1.0
                ty[j] = by + sin(ang) * 1.0
            }
            // Krycie: pozostali przesuwają się w stronę najbliższego rywala.
            for (j in cand.drop(pressers)) {
                var best = -1
                var bd = 10.0
                for (k in possTeam * 11 + 1 until possTeam * 11 + 11) {
                    if (!active[k]) continue
                    val d = hypot(x[k] - tx[j], y[k] - ty[j])
                    if (d < bd) { bd = d; best = k }
                }
                if (best >= 0) {
                    val w = 0.2 + 0.25 * attr(Attr.POSITIONING, j) / 20.0
                    val markX = x[best] - dir(possTeam) * 1.5 // od strony własnej bramki
                    tx[j] += (markX - tx[j]) * w
                    ty[j] += (y[best] - ty[j]) * w
                }
            }
        }
        if (state == BallState.LOOSE || state == BallState.CROSS) {
            // Do wolnej piłki biegnie najbliższy zawodnik każdej drużyny.
            val px = if (state == BallState.CROSS) crossX else bx + bvx * 0.5
            val py = if (state == BallState.CROSS) crossY else by + bvy * 0.5
            for (t in 0..1) {
                val j = nearestOf(t, px, py, includeGk = state == BallState.CROSS)
                if (j >= 0) { tx[j] = px; ty[j] = py }
            }
            if (state == BallState.CROSS) pullIntoBox(possTeam, px, py)
        }
        if (state == BallState.PASS && receiver >= 0) {
            // Odbiorca biegnie do najbliższego punktu na torze piłki, a nie do punktu zaplanowanego.
            val v2 = bvx * bvx + bvy * bvy
            if (v2 > 1.0) {
                val tt = (((x[receiver] - bx) * bvx + (y[receiver] - by) * bvy) / v2).coerceAtLeast(0.0)
                tx[receiver] = bx + bvx * tt; ty[receiver] = by + bvy * tt
            } else { tx[receiver] = bx; ty[receiver] = by }
        }
    }

    /** Przy dośrodkowaniu napastnicy wbiegają w pole karne, obrońcy kryją. */
    private fun pullIntoBox(att: Int, px: Double, py: Double) {
        for (i in outfield(att)) {
            val p = people[i].mainPosition
            if (p == Position.ST || p == Position.AMC || (p == Position.CB && instr[att].mentality >= 3)) {
                tx[i] = px - dir(att) * rng.nextDouble(0.0, 6.0); ty[i] = py + rng.nextDouble(-6.0, 6.0)
            }
        }
    }

    private fun movePlayers(dt: Double) {
        for (i in 0 until n) {
            if (!active[i]) continue
            if (tackleCooldown[i] > 0) tackleCooldown[i] -= dt
            runTimer[i] -= dt
            if (runTimer[i] <= 0) {
                val p = people[i].mainPosition
                val runner = p == Position.ST || p == Position.RW || p == Position.LW || p == Position.AMC
                runOffset[i] = if (runner) rng.nextDouble(-0.02, 0.09) * (0.5 + attr(Attr.WORK_RATE, i) / 20.0) else rng.nextDouble(-0.02, 0.04)
                // Błąd w ocenie linii spalonego: ok. ±1,5 m przy słabym Ustawianiu się, ±0,5 m przy dobrym.
                offsideOvershoot[i] = gaussian() * (0.02 - attr(Attr.POSITIONING, i) * 0.0007).coerceAtLeast(0.005)
                runTimer[i] = 3.0 + rng.nextDouble() * 5.0
            }
            val goalX: Double
            val goalY: Double
            var speedFactor = 1.0
            if (i == owner) {
                goalX = dribbleX; goalY = dribbleY; speedFactor = 0.82
            } else {
                goalX = tx[i]; goalY = ty[i]
            }
            val dx = goalX - x[i]
            val dy = goalY - y[i]
            val d = hypot(dx, dy)
            val fatigue = 0.80 + 0.20 * condition[i]
            val maxV = topSpeed[i] * fatigue * speedFactor * (if (injuredOnPitch[i]) 0.7 else 1.0)
            val desired = when {
                d < 0.25 -> 0.0
                d < 4.0 -> maxV * (d / 4.0) * 0.8
                else -> maxV
            }
            val dvx = (if (d > 0) dx / d * desired else 0.0) - vx[i]
            val dvy = (if (d > 0) dy / d * desired else 0.0) - vy[i]
            val dv = hypot(dvx, dvy)
            val maxDv = accel[i] * dt
            val k = if (dv > maxDv) maxDv / dv else 1.0
            vx[i] += dvx * k
            vy[i] += dvy * k
            x[i] = (x[i] + vx[i] * dt).coerceIn(-1.0, L + 1.0)
            y[i] = (y[i] + vy[i] * dt).coerceIn(-1.0, W + 1.0)

            val speed = hypot(vx[i], vy[i])
            val staminaFactor = 1.45 - attr(Attr.STAMINA, i) * 0.035
            val drain = dt * (0.000035 + 0.00030 * (speed / 9.0) * (speed / 9.0)) * staminaFactor
            condition[i] = max(0.3, condition[i] - drain)

            // Kontuzja bez kontaktu: sprint przy dużym zmęczeniu.
            if (speed > 6.5 && condition[i] < 0.75 && !injuredOnPitch[i] && deadTime <= 0) {
                val p = NONCONTACT_INJURY_PER_SEC * dt * proneness(i) * (0.75 / condition[i]).let { it * it }
                if (rng.nextDouble() < p) injure(i, contact = false)
            }
        }
    }

    // ---------- Piłka ----------

    private fun updateBall(dt: Double) {
        when (state) {
            BallState.OWNED -> updateOwned(dt)
            BallState.SHOT -> updateShot(dt)
            else -> updateFlight(dt)
        }
    }

    private fun updateOwned(dt: Double) {
        val o = owner
        val t = team(o)
        bx = x[o] + dir(t) * 0.4
        by = y[o]
        bz = 0.0
        // Próby odbioru
        val opp = 1 - t
        // Bramkarza z piłką we własnym polu karnym nie da się zaatakować (trzyma ją w rękach albo wznawia grę).
        val keeperSafe = o == gk(t) && relX(t, x[o]) < 0.16
        for (j in opp * 11 until opp * 11 + 11) {
            if (keeperSafe) break
            if (!active[j] || tackleCooldown[j] > 0) continue
            val d = hypot(x[j] - x[o], y[j] - y[o])
            if (d > 1.6) continue
            val attemptP = 0.10 * (0.6 + attr(Attr.WORK_RATE, j) / 25.0)
            if (rng.nextDouble() > attemptP) continue
            val def = attr(Attr.TACKLING, j) + 0.4 * attr(Attr.STRENGTH, j) + 0.3 * attr(Attr.POSITIONING, j)
            // Decyzje: zawodnik oddaje piłkę albo osłania ją we właściwym momencie (średnio bez zmiany: −2,5 przy Decyzjach 10).
            val att = attr(Attr.TECHNIQUE, o) + 0.2 * attr(Attr.AGILITY, o) + 0.3 * attr(Attr.STRENGTH, o) + 0.25 * attr(Attr.DECISIONS, o) - 2.5
            val p = sig((def - att) * 0.12 - 0.3)
            if (rng.nextDouble() < p) {
                stats[opp].tacklesWon++
                acc(j).rating += 0.15
                acc(o).rating -= 0.05
                if (rng.nextDouble() < CONTACT_INJURY) injureMaybe(o)
                if (rng.nextDouble() < 0.6) giveBall(j) else looseBall(x[j], y[j], rng.nextDouble(2.0, 6.0))
                return
            } else {
                tackleCooldown[j] = 1.8
                if (rng.nextDouble() < foulChance(j, o)) { foul(j, o); return }
            }
        }
        decisionTimer -= dt
        val pressured = nearestOpponentDist(o) < 2.5
        if (decisionTimer <= 0 || (pressured && rng.nextDouble() < 0.06)) decide(o)
    }

    /** Szansa faulu przy nieudanym odbiorze: słabszy Odbiór i groźny atak rywala = więcej fauli. */
    private fun foulChance(def: Int, att: Int): Double {
        val base = 0.16 + (11.0 - attr(Attr.TACKLING, def)) * 0.012
        val danger = if (relX(team(att), x[att]) > 0.6) 0.06 else 0.0
        val box = if (inPenaltyArea(team(att), x[att], y[att])) 0.55 else 1.0
        // Zawodnik z żółtą kartką odpuszcza ryzykowne wejścia.
        val booked = if (acc(def).yellow > 0) 0.35 else 1.0
        return ((base + danger) * box * booked).coerceIn(0.01, 0.35)
    }

    // ---------- Faule, kartki, rzuty karne i wolne ----------

    private fun foul(fouler: Int, fouled: Int) {
        val t = team(fouled)
        val ft = team(fouler)
        stats[ft].fouls++
        acc(fouler).rating -= 0.05
        val name = people[fouler].shortName
        val px = x[fouled]
        val py = y[fouled]
        if (rng.nextDouble() < CONTACT_INJURY * 2.5) injureMaybe(fouled)

        // Pozbawienie realnej szansy na gola: zawodnik blisko bramki, centralnie, przed nim tylko bramkarz.
        val rxA = relX(t, px)
        val lastMan = outfield(ft).none { it != fouler && relX(t, x[it]) > rxA }
        val dogso = rxA > 0.75 && abs(py - W / 2) < 18 && lastMan
        when {
            dogso && rng.nextDouble() < 0.3 -> sendOff(fouler, "czerwona kartka za faul taktyczny ($name)")
            rng.nextDouble() < VIOLENT_RED -> sendOff(fouler, "czerwona kartka za brutalny faul ($name)")
            rng.nextDouble() < yellowChance(fouler, fouled, dogso) -> book(fouler)
        }

        if (inPenaltyArea(t, px, py)) {
            penalty(t)
            return
        }
        // Rzut wolny dla poszkodowanych.
        if (!active[fouled]) { giveBall(nearestOf(t, px, py, includeGk = false)) } else giveBall(fouled)
        setDead(8.0 + rng.nextDouble(12.0))
        val dist = hypot(goalX(t) - px, W / 2 - py)
        when {
            dist < 32 && abs(py - W / 2) < 18 && rng.nextDouble() < 0.55 -> {
                val taker = setPieceTaker(t) { attr(Attr.SET_PIECES, it) * 2 + attr(Attr.FINISHING, it) }
                x[taker] = px; y[taker] = py
                giveBall(taker)
                emit(EventType.FREE_KICK, t, people[taker].shortName, "Rzut wolny: ${people[taker].shortName} uderza.")
                val xg = xgModel(taker) * 0.55 * (0.7 + attr(Attr.SET_PIECES, taker) / 30.0)
                shoot(taker, xg, freeKick = true)
            }
            rxA > 0.68 -> {
                // Wolny z boku: dośrodkowanie w pole karne.
                val taker = setPieceTaker(t) { attr(Attr.SET_PIECES, it) + attr(Attr.CROSSING, it) * 0.5 }
                x[taker] = px; y[taker] = py
                giveBall(taker)
                launchCross(taker, isSetPiece = true)
            }
            else -> decisionTimer = 0.8
        }
    }

    private fun yellowChance(fouler: Int, fouled: Int, dogso: Boolean): Double {
        var p = 0.16
        if (relX(team(fouled), x[fouled]) > 0.55) p += 0.06 // faul przerywający atak
        if (dogso) p += 0.4
        p += (10.0 - attr(Attr.TACKLING, fouler)) * 0.006
        // Zawodnik z żółtą kartką gra ostrożniej.
        if (acc(fouler).yellow > 0) p *= 0.45
        p *= sheets[team(fouler)].cardFactor
        return p.coerceIn(0.03, 0.9)
    }

    private fun book(i: Int) {
        val line = acc(i)
        val t = team(i)
        if (line.yellow >= 1) {
            line.yellow = 2
            stats[t].yellowCards++
            sendOff(i, "druga żółta, czerwona kartka (${people[i].shortName})")
            return
        }
        line.yellow = 1
        line.rating -= 0.3
        stats[t].yellowCards++
        emit(EventType.YELLOW_CARD, t, people[i].shortName, "Żółta kartka: ${people[i].shortName} (${sheets[t].name}).")
    }

    private fun sendOff(i: Int, text: String) {
        val t = team(i)
        val line = acc(i)
        line.red = true
        line.rating -= 1.5
        stats[t].redCards++
        emit(EventType.RED_CARD, t, people[i].shortName, "Czerwona kartka! ${text.replaceFirstChar { it.uppercase() }}.")
        closeLine(i)
        removeFromPitch(i)
        if (i == gk(t)) replaceKeeper(t)
    }

    /** Bramkarz wyrzucony z boiska: zmiana na rezerwowego bramkarza albo zawodnik z pola staje w bramce. */
    private fun replaceKeeper(t: Int) {
        val g = gk(t)
        val spare = benches[t].firstOrNull { it.mainPosition == Position.GK }
        val victim = outfield(t).minByOrNull { relX(t, x[it]) * -1 } // najbardziej wysunięty schodzi
        if (spare != null && subsUsed[t] < cfg.maxSubstitutions && victim != null) {
            subsUsed[t]++
            stats[t].substitutions++
            closeLine(victim)
            removeFromPitch(victim)
            benches[t].remove(spare)
            bringOn(g, spare)
            emit(EventType.SUBSTITUTION, t, spare.shortName, "Zmiana w ${sheets[t].name}: ${spare.shortName} za ${people[victim].shortName} (bramkarz).")
        } else if (victim != null) {
            // Zawodnik z pola przechodzi do bramki (zamiana slotów).
            swapSlots(g, victim)
            removeFromPitch(victim)
        }
    }

    private fun swapSlots(i: Int, j: Int) {
        val p = people[i]; people[i] = people[j]; people[j] = p
        val l = slotLine[i]; slotLine[i] = slotLine[j]; slotLine[j] = l
        for (k in a.indices) { val v = a[k][i]; a[k][i] = a[k][j]; a[k][j] = v }
        fun swap(arr: DoubleArray) { val v = arr[i]; arr[i] = arr[j]; arr[j] = v }
        swap(topSpeed); swap(accel); swap(condition); swap(x); swap(y); swap(vx); swap(vy)
        val inj = injuredOnPitch[i]; injuredOnPitch[i] = injuredOnPitch[j]; injuredOnPitch[j] = inj
        val act = active[i]; active[i] = active[j]; active[j] = act
        if (owner == j) owner = i else if (owner == i) owner = j
    }

    private fun removeFromPitch(i: Int) {
        active[i] = false
        x[i] = -50.0; y[i] = -50.0; vx[i] = 0.0; vy[i] = 0.0
        if (owner == i) looseBall(bx, by, 1.0)
        if (receiver == i) receiver = -1
    }

    private fun penalty(t: Int) {
        stats[t].penalties++
        val taker = setPieceTaker(t) { attr(Attr.SET_PIECES, it) * 0.5 + attr(Attr.FINISHING, it) * 0.3 + attr(Attr.COMPOSURE, it) * 0.2 }
        x[taker] = goalX(t) - dir(t) * 11.0
        y[taker] = W / 2
        giveBall(taker)
        setDead(40.0 + rng.nextDouble(30.0))
        emit(EventType.PENALTY, t, people[taker].shortName, "Rzut karny dla ${sheets[t].name}! Do piłki podchodzi ${people[taker].shortName}.")
        val keeper = gk(1 - t)
        val skill = (attr(Attr.FINISHING, taker) + attr(Attr.COMPOSURE, taker) + attr(Attr.SET_PIECES, taker)) / 3
        val pGoal = (0.76 + (skill - 10) * 0.012 - (attr(Attr.REFLEXES, keeper) - 10) * 0.012).coerceIn(0.55, 0.92)
        shoot(taker, 0.76, freeKick = true, forcedGoalChance = pGoal)
    }

    // ---------- Kontuzje ----------

    private fun proneness(i: Int) = 0.5 + people[i].hidden[Hidden.INJURY_PRONENESS.ordinal] / 20.0

    /** Kontakt przy odbiorze albo faulu: szansa na uraz rośnie z podatnością i zmęczeniem. */
    private fun injureMaybe(i: Int) {
        if (!active[i] || injuredOnPitch[i]) return
        if (rng.nextDouble() < proneness(i) * (1.6 - condition[i])) injure(i, contact = true)
    }

    private fun injure(i: Int, contact: Boolean) {
        val t = team(i)
        injuredOnPitch[i] = true
        stats[t].injuries++
        val days = injuryDays(i)
        acc(i).injuryDays = max(acc(i).injuryDays, days)
        emit(EventType.INJURY, t, people[i].shortName,
            "${people[i].shortName} (${sheets[t].name}) doznaje kontuzji" + if (contact) " po starciu." else ".")
        // Poważny uraz przerywa grę.
        if (contact || days > 14) {
            if (owner >= 0) giveBall(owner)
            setDead(30.0 + rng.nextDouble(40.0))
        }
    }

    private fun injuryDays(i: Int): Int = Injuries.days(rng, people[i].hidden[Hidden.INJURY_PRONENESS.ordinal])

    // ---------- Zmiany i polecenia ----------

    fun onPitch(t: Int): List<Player> = members(t).map { people[it] }
    fun slotPlayer(i: Int): Player = people[i]
    fun slotActive(i: Int): Boolean = active[i]
    val ballOwner: Int get() = owner
    fun statsOf(t: Int): TeamStats = stats[t]
    fun conditionOf(i: Int): Double = condition[i]
    fun instructionsOf(t: Int): TeamInstructions = instr[t]
    fun benchOf(t: Int): List<Player> = benches[t].toList()
    fun subsLeft(t: Int) = if (windowsUsed[t] >= cfg.substitutionWindows) 0 else cfg.maxSubstitutions - subsUsed[t]

    fun queueSub(t: Int, outId: Int, inId: Int): Boolean {
        if (subsLeft(t) - liveSubs[t].size <= 0) return false
        if (members(t).none { people[it].id == outId } || benches[t].none { it.id == inId }) return false
        liveSubs[t] += outId to inId
        return true
    }

    fun formationOf(t: Int): Formation = formations[t]

    /**
     * Zmiana ustawienia w trakcie meczu: bramkarz zostaje, zawodnicy z pola dostają nowe sloty według
     * dopasowania do pozycji (zachłannie, od najlepiej pasujących par).
     */
    fun changeFormation(t: Int, f: Formation) {
        if (f.name == formations[t].name) return
        val outfield = (t * 11 + 1 until t * 11 + 11).toList()
        val pairs = outfield.flatMap { i -> (1 until 11).map { s -> Triple(i, s, PositionRating.rating(people[i], f.slots[s].position)) } }
            .sortedByDescending { it.third }
        val usedI = HashSet<Int>(); val usedS = HashSet<Int>()
        for ((i, s, _) in pairs) if (i !in usedI && s !in usedS) { role[i] = s; usedI += i; usedS += s }
        formations[t] = f
        maps[t] = TacticalMap(f)
        emit(EventType.TACTICS, t, null, "${sheets[t].name} zmienia ustawienie na ${f.name}.")
    }

    fun setInstructions(t: Int, i: TeamInstructions, live: Boolean, reason: String = if (live) "" else " (polecenie przedmeczowe)") {
        val before = instr[t]
        instr[t] = i
        if (before.mentality != i.mentality || before.pressing == i.pressing)
            emit(EventType.TACTICS, t, null, "${sheets[t].name} zmienia nastawienie na ${MENTALITY[i.mentality - 1]}$reason.")
        if (before.pressing != i.pressing)
            emit(EventType.TACTICS, t, null, "${sheets[t].name}: ${if (i.pressing > before.pressing) "wyższy" else "niższy"} pressing$reason.")
    }

    /**
     * Przerwa w grze: kolejno zmiany wymuszone kontuzją, zmiany zlecone na żywo, polecenia przedmeczowe
     * i decyzje asystenta. Okienko zmian liczy się raz na przerwę (oprócz przerwy między połowami).
     */
    private fun handleStoppage(halfTime: Boolean) {
        for (t in 0..1) {
            var windowCounted = halfTime
            fun trySub(outSlot: Int, incoming: Player, reason: String): Boolean {
                if (subsUsed[t] >= cfg.maxSubstitutions) return false
                if (!windowCounted) {
                    if (windowsUsed[t] >= cfg.substitutionWindows) return false
                    windowsUsed[t]++
                    windowCounted = true
                }
                val outgoing = people[outSlot]
                subsUsed[t]++
                stats[t].substitutions++
                closeLine(outSlot)
                benches[t].remove(incoming)
                val px = x[outSlot]; val py = y[outSlot]
                bringOn(outSlot, incoming)
                x[outSlot] = px; y[outSlot] = py
                emit(EventType.SUBSTITUTION, t, incoming.shortName,
                    "Zmiana w ${sheets[t].name}: ${incoming.shortName} za ${outgoing.shortName}$reason.")
                return true
            }

            // 1. Kontuzje.
            for (i in members(t)) {
                if (!injuredOnPitch[i]) continue
                val pos = formations[t].slots[role[i]].position
                val sub = bestFor(t, pos) ?: continue
                trySub(i, sub, " (kontuzja)")
            }
            // 2. Zmiany na żywo.
            for ((outId, inId) in liveSubs[t].toList()) {
                val slotIdx = members(t).firstOrNull { people[it].id == outId }
                val incoming = benches[t].firstOrNull { it.id == inId }
                if (slotIdx != null && incoming != null) trySub(slotIdx, incoming, "")
            }
            liveSubs[t].clear()
            // 3. Polecenia przedmeczowe.
            val own = stats[t].goals
            val other = stats[1 - t].goals
            val m = minute()
            for (order in pendingOrders[t].toList()) {
                if (m < order.fromMinute || m > order.toMinute || !order.score.matches(own, other)) continue
                when (order) {
                    is InstructionOrder -> { setInstructions(t, order.instructions, live = false); pendingOrders[t].remove(order) }
                    is SubstitutionOrder -> {
                        val slotIdx = members(t).firstOrNull { people[it].id == order.outPlayerId } ?: run { pendingOrders[t].remove(order); null }
                        val incoming = benches[t].firstOrNull { it.id == order.inPlayerId }
                        if (slotIdx == null || incoming == null) { pendingOrders[t].remove(order); continue }
                        if (order.conditionBelow != null && condition[slotIdx] >= order.conditionBelow) continue
                        if (order.ifBooked && acc(slotIdx).yellow == 0) continue
                        if (trySub(slotIdx, incoming, "")) pendingOrders[t].remove(order)
                    }
                }
            }
            // 4. Asystent.
            if (sheets[t].autoManage) assistant(t, m, own, other, ::trySub)
        }
    }

    private fun assistant(t: Int, m: Int, own: Int, other: Int, trySub: (Int, Player, String) -> Boolean) {
        val flags = aiFlags[t]
        // Zmęczeni zawodnicy od 58. minuty (najwyżej 2 zmiany na raz).
        if (m >= 58) {
            var made = 0
            for (i in outfield(t).sortedBy { condition[it] }) {
                if (made >= 2 || condition[i] > 0.66) break
                val pos = formations[t].slots[role[i]].position
                val sub = bestFor(t, pos) ?: continue
                if (PositionRating.rating(sub, pos) < 0.8 * PositionRating.rating(people[i], pos)) continue
                if (trySub(i, sub, " (zmęczenie)")) made++
            }
        }
        // Przegrywamy po 70. minucie: bardziej ofensywnie i dodatkowy napastnik.
        if (m >= 70 && own < other && "attack" !in flags && !manual[t]) {
            flags += "attack"
            setInstructions(t, instr[t].copy(mentality = min(5, instr[t].mentality + 1)), live = false, reason = " (decyzja asystenta)")
            // Ustawienie: z defensywnego na 4-3-3, z 4-3-3 na dwóch napastników.
            changeFormation(t, if (formations[t].name !in Formation.ATTACKING) Formation.F433 else if (formations[t].name == Formation.F433.name) Formation.F442 else formations[t])
            val striker = benches[t].filter { it.mainPosition in ATTACKERS }.maxByOrNull { it.ca }
            val victim = outfield(t).filter { people[it].mainPosition in setOf(Position.DM, Position.CB) }.minByOrNull { condition[it] }
            if (striker != null && victim != null && outfield(t).count { people[it].mainPosition == Position.CB } > 2) {
                trySub(victim, striker, " (więcej ataku)")
            }
        }
        // Prowadzimy po 80. minucie: bronimy wyniku.
        if (m >= 80 && own > other && "defend" !in flags && !manual[t]) {
            flags += "defend"
            setInstructions(t, instr[t].copy(mentality = max(1, instr[t].mentality - 1)), live = false, reason = " (decyzja asystenta)")
            // Przy prowadzeniu jedną bramką zwarte 4-1-4-1.
            if (own - other == 1 && formations[t].name in Formation.ATTACKING) changeFormation(t, Formation.F4141)
        }
    }

    private fun bestFor(t: Int, pos: Position): Player? =
        benches[t].filter { (pos == Position.GK) == (it.mainPosition == Position.GK) }
            .maxByOrNull { PositionRating.rating(it, pos) * (0.85 + 0.15 * it.condition) }

    private fun bringOn(i: Int, p: Player) {
        loadPlayer(i, p)
        active[i] = true
        slotLine[i] = Line(p, team(i), time).also { lines += it }
    }

    private fun closeLine(i: Int) {
        val l = slotLine[i] ?: return
        if (l.toSecond < 0) {
            l.toSecond = time
            l.endCondition = condition[i]
        }
    }

    // ---------- Lot piłki ----------

    private fun looseBall(px: Double, py: Double, speed: Double) {
        owner = -1
        state = BallState.LOOSE
        val ang = rng.nextDouble(0.0, 2 * Math.PI)
        bx = px; by = py; bz = 0.0
        bvx = cos(ang) * speed; bvy = sin(ang) * speed; bvz = 0.0
    }

    private fun updateFlight(dt: Double) {
        bx += bvx * dt
        by += bvy * dt
        if (bz > 0 || bvz > 0) {
            bz += bvz * dt
            bvz -= 9.81 * dt
            if (bz <= 0) { bz = 0.0; bvz = if (abs(bvz) > 3) -bvz * 0.35 else 0.0 }
        }
        if (bz == 0.0) {
            val friction = if (state == BallState.LOOSE) 1.1 else 0.30
            bvx *= (1 - friction * dt); bvy *= (1 - friction * dt)
        }
        if (bx < 0 || bx > L || by < 0 || by > W) { outOfPlay(); return }

        if (state == BallState.CROSS) {
            if (time >= flightEnd) resolveCross()
            return
        }
        if (bz > 2.3) return
        val ballSpeed = hypot(bvx, bvy)
        // Kto może dosięgnąć piłki?
        var bestTake = -1
        var bestScore = 0.0
        for (i in 0 until n) {
            if (!active[i]) continue
            val reach = (if (state == BallState.PASS && i == receiver) 1.5 else 1.0) + attr(Attr.AGILITY, i) * 0.006 + 0.14
            val d = hypot(x[i] - bx, y[i] - by)
            if (d > reach) continue
            val pTake: Double = when {
                state == BallState.PASS && i == receiver -> {
                    val pressure = if (nearestOpponentDist(i) < 1.5) 0.12 else 0.0
                    // Dokładne podanie łatwiej opanować: liczy się też technika podającego.
                    0.86 + attr(Attr.TECHNIQUE, i) * 0.006 + (if (passer >= 0) (attr(Attr.PASSING, passer) - 10.0) * 0.006 else 0.0) - pressure
                }
                state == BallState.PASS && team(i) == team(passer) -> if (ballSpeed < 8) 0.8 else 0.0
                state == BallState.PASS -> {
                    if (i == passer) 0.0
                    // Wizja podającego: widzi linię podania, więc rywalowi trudniej je przeciąć (wcześniej Wizja tylko
                    // zachęcała do zagrań w pole karne i +4 w Wizji pogarszało wynik drużyny).
                    else 0.16 * (0.5 + (attr(Attr.TACKLING, i) + attr(Attr.POSITIONING, i)) / 40.0) * (if (bz < 1.0) 1.0 else 0.5) * (1.0 - min(ballSpeed, 30.0) / 40.0) *
                        (if (passer >= 0) (1.0 - (attr(Attr.VISION, passer) - 10.0) * 0.03).coerceIn(0.55, 1.45) else 1.0)
                }
                else -> 0.7 + attr(Attr.TECHNIQUE, i) * 0.01
            }
            val roll = rng.nextDouble()
            if (roll < pTake) {
                val score = pTake - roll
                if (score > bestScore) { bestScore = score; bestTake = i }
            } else if (state == BallState.PASS && i == receiver) {
                acc(i).rating -= 0.05
                looseBall(bx, by, ballSpeed * 0.3)
                return
            }
        }
        if (bestTake >= 0) {
            val fromPass = state == BallState.PASS
            val completed = fromPass && team(bestTake) == team(passer)
            if (fromPass) {
                if (completed) {
                    stats[team(passer)].passesCompleted++
                    acc(passer).rating += 0.008
                    lastPasser = passer; lastPassTime = time
                } else {
                    acc(passer).rating -= 0.03
                    acc(bestTake).rating += 0.1
                }
            }
            giveBall(bestTake)
            return
        }
        if (state == BallState.PASS && ballSpeed < 1.5) state = BallState.LOOSE
    }

    // ---------- Decyzje zawodnika z piłką ----------

    private fun isOffsidePosition(k: Int): Boolean {
        val t = team(k)
        val rk = relX(t, x[k])
        return rk > 0.5 && rk > relX(t, bx) + 0.003 && rk > offsideLine(1 - t) + 0.004
    }

    private fun decide(o: Int) {
        val t = team(o)
        val rx = relX(t, x[o])
        val ry = relY(t, y[o])
        val dec = attr(Attr.DECISIONS, o)
        val noise = 1.3 - dec / 20.0
        val pressure = nearestOpponentDist(o)
        val habits = people[o].habits

        // Bramkarz rozgrywa zawsze podaniem.
        val isGk = o == gk(t)

        // 1. Strzał
        val distGoal = hypot(goalX(t) - x[o], W / 2 - y[o])
        var shotScore = -9.0
        var xg = 0.0
        if (!isGk && distGoal < 35) {
            xg = xgModel(o)
            shotScore = xg * 12.0 + (if (distGoal < 12) 0.4 else 0.0) + rng.nextDouble(-0.4, 0.4) * noise + 0.25
            if (habits and Habit.SHOOTS_FROM_DISTANCE.bit != 0 && distGoal in 18.0..27.0) shotScore += 0.25
        }

        // 2. Podania
        var bestPass = -1
        var bestPassScore = -9.0
        var bestLx = 0.0
        var bestLy = 0.0
        val opp = 1 - t
        for (k in t * 11 until t * 11 + 11) {
            if (k == o || !active[k]) continue
            if (k == gk(t) && rx > 0.3) continue
            val lx = x[k] + vx[k] * 0.7
            val ly = y[k] + vy[k] * 0.7
            if (lx < 0 || lx > L || ly < 0 || ly > W) continue
            val d = hypot(lx - x[o], ly - y[o])
            if (d < 4 || d > 50) continue
            val lofted = d > 28
            val progress = (relX(t, lx) - rx) * L
            var open = Double.MAX_VALUE
            var space = Double.MAX_VALUE
            for (j in opp * 11 until opp * 11 + 11) {
                if (!active[j]) continue
                if (!lofted) open = min(open, distToSegment(x[j], y[j], x[o], y[o], lx, ly))
                space = min(space, hypot(x[j] - lx, y[j] - ly))
            }
            if (lofted) open = space * 0.8
            // Przy rzucie od bramki rywale ustawiają pressing; krótko tylko do zawodnika z dużą ilością miejsca.
            if (isGk && (goalKickPending || pressure < 8.0) && !lofted && space < 9.0) continue
            var score = 0.05 * progress + 0.30 * min(open, 5.0) + 0.14 * min(space, 8.0) - 0.012 * d
            if (habits and Habit.KILLER_BALLS.bit != 0 && progress > 8) score += 0.015 * progress
            if (habits and Habit.PLAYS_SIMPLE.bit != 0) score += 0.05 * min(open, 5.0) - 0.01 * max(progress, 0.0) - (if (lofted) 0.15 else 0.0)
            if (open < 1.5) score -= 1.6
            // Długie podanie: stała kara (umiejętność decyduje o celności, nie o tym, jak często zawodnik ryzykuje).
            if (lofted) score -= 0.3
            val inBox = relX(t, lx) > 0.84 && abs(relY(t, ly) - 0.5) < 0.3
            if (inBox) score += 0.5
            // Podający widzi spalonego tym lepiej, im lepsze ma Decyzje i Wizję.
            if (!noOffsideNextPass && isOffsidePosition(k)) score -= 0.2 + (attr(Attr.DECISIONS, o) + attr(Attr.VISION, o)) * 0.08
            score += rng.nextDouble(-0.5, 0.5) * noise
            if (score > bestPassScore) { bestPassScore = score; bestPass = k; bestLx = lx; bestLy = ly }
        }

        // 3. Prowadzenie piłki
        var spaceAhead = 12.0
        for (j in opp * 11 until opp * 11 + 11) {
            if (!active[j]) continue
            val ahead = (x[j] - x[o]) * dir(t)
            if (ahead > 0 && ahead < 12 && abs(y[j] - y[o]) < 6) spaceAhead = min(spaceAhead, hypot(x[j] - x[o], y[j] - y[o]))
        }
        var dribbleScore = if (isGk) -9.0 else
            0.11 * spaceAhead + 0.035 * attr(Attr.TECHNIQUE, o) + 0.012 * attr(Attr.AGILITY, o) - 0.9 + rng.nextDouble(-0.4, 0.4) * noise
        if (pressure < 1.5) dribbleScore -= 0.5
        // Bez presji zawodnik częściej prowadzi piłkę, zamiast od razu podawać (mniej podań na mecz).
        if (pressure > 6.0 && rx < 0.8) dribbleScore += 0.5
        if (habits and Habit.RUNS_WITH_BALL.bit != 0) dribbleScore += 0.1
        if (habits and Habit.PLAYS_SIMPLE.bit != 0) dribbleScore -= 0.2
        val wide = ry < 0.22 || ry > 0.78
        val cutInside = habits and Habit.CUTS_INSIDE.bit != 0 && wide && rx > 0.55
        if (cutInside) dribbleScore += 0.15

        // 4. Dośrodkowanie
        var crossScore = -9.0
        val crossFrom = if (habits and Habit.CROSSES_EARLY.bit != 0) 0.62 else 0.76
        if (!isGk && rx > crossFrom && wide) {
            // Dośrodkowania decydują o jakości dośrodkowania (launchCross, resolveCross), a nie o tym, jak często zawodnik
            // dośrodkowuje: wcześniej lepszy dośrodkowujący częściej wybierał to mało wartościowe zagranie i drużyna traciła.
            crossScore = 1.3 + rng.nextDouble(-0.4, 0.4) * noise
            if (cutInside) crossScore -= 0.6
        }

        // 5. Wybicie pod presją we własnym polu karnym
        var clearScore = -9.0
        if (rx < 0.2 && pressure < 2.0) clearScore = 1.2 + rng.nextDouble(-0.3, 0.3)

        if (isGk) goalKickPending = false
        val best = maxOf(shotScore, bestPassScore, dribbleScore, crossScore, clearScore)
        when (best) {
            shotScore -> shoot(o, xg, freeKick = false)
            crossScore -> launchCross(o, isSetPiece = false)
            clearScore -> clearance(o)
            dribbleScore -> {
                val sideStep = if (ry < 0.5) 1.0 else -1.0
                dribbleX = x[o] + dir(t) * (if (cutInside) 4.0 else 6.0)
                // Schodzący do środka idzie po przekątnej w stronę bramki, zamiast wzdłuż linii.
                dribbleY = if (cutInside) (y[o] + (W / 2 - y[o]) * 0.45).coerceIn(1.0, W - 1.0)
                else (y[o] + sideStep * dir(t) * rng.nextDouble(-2.0, 3.0)).coerceIn(1.0, W - 1.0)
                decisionTimer = 0.7 + rng.nextDouble() * 0.8
            }
            else -> if (bestPass >= 0) pass(o, bestPass, bestLx, bestLy) else {
                dribbleX = x[o] + dir(t) * 3.0; dribbleY = y[o]; decisionTimer = 0.5
            }
        }
    }

    private fun pass(o: Int, k: Int, lx: Double, ly: Double) {
        val t = team(o)
        stats[t].passes++
        // Spalony: odbiorca przed przedostatnim obrońcą w chwili podania.
        val checkOffside = !noOffsideNextPass
        noOffsideNextPass = false
        if (checkOffside && isOffsidePosition(k)) {
            stats[t].offsides++
            emit(EventType.OFFSIDE, t, people[k].shortName, "Spalony: ${people[k].shortName}.")
            val opp = 1 - t
            val px = x[k]; val py = y[k]
            val taker = nearestOf(opp, px, py, includeGk = true)
            x[taker] = px; y[taker] = py
            giveBall(taker)
            setDead(8.0 + rng.nextDouble(6.0))
            return
        }
        val d = hypot(lx - x[o], ly - y[o])
        val lofted = d > 28
        val pressure = if (nearestOpponentDist(o) < 2.0) 1.0 else 0.0
        val skill = attr(Attr.PASSING, o)
        // Ta sama celność co wcześniej przy Podaniach 10, ale silniej zależna od umiejętności (wcześniej +4 w Podaniach
        // nie poprawiało wyniku: zysk z celności był mniejszy niż koszt częstszych długich podań).
        val angSd = (0.04 - (skill - 10) * 0.004).coerceAtLeast(0.008) * (1 + 0.6 * pressure) + (if (lofted) 0.02 else 0.0)
        val ang = atan2(ly - y[o], lx - x[o]) + gaussian() * angSd
        val dist = d * (1 + gaussian() * (0.05 - (skill - 10) * 0.004).coerceAtLeast(0.015))
        owner = -1
        passer = o
        receiver = k
        lastTouch = o
        state = BallState.PASS
        crossX = x[o] + cos(ang) * dist
        crossY = y[o] + sin(ang) * dist
        bx = x[o]; by = y[o]; bz = 0.0
        if (lofted) {
            val hs = 17.0 + d * 0.08
            val ft = dist / hs
            bvx = cos(ang) * hs; bvy = sin(ang) * hs; bvz = 9.81 * ft / 2
        } else {
            val speed = min(9.0 + dist * 0.45, 24.0)
            bvx = cos(ang) * speed; bvy = sin(ang) * speed; bvz = 0.0
        }
    }

    private fun clearance(o: Int) {
        val t = team(o)
        lastTouch = o
        owner = -1
        state = BallState.LOOSE
        noOffsideNextPass = false
        val ang = atan2(rng.nextDouble(-15.0, 15.0), dir(t) * 30.0)
        bx = x[o]; by = y[o]; bz = 0.0
        bvx = cos(ang) * 22.0; bvy = sin(ang) * 22.0; bvz = 7.0
    }

    private fun launchCross(o: Int, isSetPiece: Boolean) {
        val t = team(o)
        stats[t].passes++
        passer = o
        lastTouch = o
        owner = -1
        state = BallState.CROSS
        noOffsideNextPass = false
        val skill = if (isSetPiece) (attr(Attr.SET_PIECES, o) + attr(Attr.CROSSING, o)) / 2 else attr(Attr.CROSSING, o)
        val err = (1.8 - (skill - 10) * 0.12).coerceAtLeast(0.6)
        // Dobre dośrodkowanie trafia między obrońców: przewaga napastnika w walce o piłkę (resolveCross).
        crossQuality = skill - 10
        // Dobry dośrodkowujący szuka partnera w polu karnym; słaby kieruje piłkę w okolice pola karnego. Wcześniej
        // zawsze w losowy punkt: tylko co piąte dośrodkowanie trafiało w zasięg napastnika i atrybut prawie nic nie
        // zmieniał (+4 w Dośrodkowaniach: 0,00 strzału na mecz).
        var aimX = goalX(t) - dir(t) * (7.0 + rng.nextDouble(0.0, 6.0))
        var aimY = W / 2 + rng.nextDouble(-7.0, 7.0)
        if (rng.nextDouble() < (0.3 + (skill - 10) * 0.05).coerceIn(0.05, 0.8)) {
            var best = -1; var bestD = Double.MAX_VALUE
            for (k in t * 11 until t * 11 + 11) {
                if (k == o || !active[k] || k == gk(t)) continue
                val rk = relX(t, x[k])
                if (rk < 0.82 || abs(relY(t, y[k]) - 0.5) > 0.25) continue
                val dd = abs(goalX(t) - x[k])
                if (dd < bestD) { bestD = dd; best = k }
            }
            if (best >= 0) { aimX = x[best] + vx[best] * 0.8; aimY = y[best] + vy[best] * 0.8 }
        }
        crossX = aimX + gaussian() * err
        crossY = aimY + gaussian() * err
        bx = x[o]; by = y[o]; bz = 0.0
        val d = hypot(crossX - bx, crossY - by)
        val hs = 18.0
        val ft = d / hs
        bvx = (crossX - bx) / ft; bvy = (crossY - by) / ft; bvz = 9.81 * ft / 2 + 0.6
        flightEnd = time + deadTime + ft
    }

    private fun resolveCross() {
        val att = team(passer)
        val def = 1 - att
        var bestA = -1; var scoreA = -1.0
        var bestD = -1; var scoreD = -1.0
        for (i in 0 until n) {
            if (!active[i]) continue
            val d = hypot(x[i] - crossX, y[i] - crossY)
            if (d > 3.5) continue
            val reachPenalty = d * 1.5
            val isKeeper = i == gk(def)
            val s = if (isKeeper) attr(Attr.AERIAL, i) * 1.25 - reachPenalty + 2.0
            else attr(Attr.HEADING, i) + 0.5 * attr(Attr.STRENGTH, i) + 0.3 * attr(Attr.POSITIONING, i) - reachPenalty
            if (team(i) == att && s > scoreA) { scoreA = s; bestA = i }
            if (team(i) == def && s > scoreD) { scoreD = s; bestD = i }
        }
        bx = crossX; by = crossY; bz = 0.0; bvz = 0.0
        if (bestA < 0 && bestD < 0) { looseBall(bx, by, 2.0); return }
        val attWins = bestD < 0 || (bestA >= 0 && rng.nextDouble() < sig((scoreA - scoreD) * 0.22 - 0.5 + crossQuality * 0.12))
        if (attWins && bestA >= 0) {
            x[bestA] = crossX; y[bestA] = crossY
            owner = bestA
            lastTouch = bestA
            lastPasser = passer; lastPassTime = time
            stats[att].passesCompleted++
            // Dokładne dośrodkowanie daje też lepszą okazję do strzału głową.
            val xg = xgModel(bestA) * 0.55 * (1.0 + crossQuality * 0.05).coerceIn(0.5, 1.6)
            shoot(bestA, xg, freeKick = false, header = true)
        } else if (bestD >= 0) {
            acc(bestD).rating += 0.1
            if (bestD == gk(def)) giveBall(bestD) else {
                lastTouch = bestD
                clearance(bestD)
            }
        }
    }

    // ---------- Strzały ----------

    /** Model xG: odległość i kąt widzenia bramki, kara za presję. */
    private fun xgModel(o: Int): Double {
        val t = team(o)
        val gx = goalX(t)
        val d = hypot(gx - x[o], W / 2 - y[o]).coerceAtLeast(1.0)
        val a1 = atan2(GOAL_TOP - y[o], abs(gx - x[o]).coerceAtLeast(0.1))
        val a2 = atan2(GOAL_BOTTOM - y[o], abs(gx - x[o]).coerceAtLeast(0.1))
        val angle = abs(a1 - a2)
        var xg = sig(0.15 - 0.15 * d + 1.0 * angle)
        if (nearestOpponentDist(o) < 2.0) xg *= 0.7
        return xg.coerceIn(0.005, 0.95)
    }

    private fun shoot(o: Int, xg: Double, freeKick: Boolean, header: Boolean = false, forcedGoalChance: Double? = null) {
        val t = team(o)
        val st = stats[t]
        st.shots++
        st.xg += xg
        lastShotXg = xg
        shooter = o
        lastTouch = o
        noOffsideNextPass = false
        val opp = 1 - t
        // Blok przez obrońcę na linii strzału
        if (!freeKick && !header) {
            val gx = goalX(t)
            var blockers = 0
            for (j in opp * 11 + 1 until opp * 11 + 11) {
                if (!active[j]) continue
                if (distToSegment(x[j], y[j], x[o], y[o], gx, W / 2) < 1.0 && (x[j] - x[o]) * dir(t) > 0) blockers++
            }
            if (blockers > 0 && rng.nextDouble() < 0.18 * blockers) {
                emit(EventType.BLOCK, t, people[o].shortName, "Strzał ${people[o].shortName} zablokowany.")
                looseBall(x[o] + dir(t) * 2, y[o], 6.0)
                return
            }
        }
        val fin = if (header) attr(Attr.HEADING, o) else attr(Attr.FINISHING, o)
        val keeper = gk(opp)
        val pGoal = forcedGoalChance
            ?: (xg * (1 + (fin - 10) * 0.035 + (attr(Attr.COMPOSURE, o) - 10) * 0.01 - (attr(Attr.REFLEXES, keeper) - 10) * 0.035))
                .coerceIn(0.003, 0.92)
        val pOnTarget = if (forcedGoalChance != null) min(0.96, pGoal + 0.17)
        else max(pGoal + 0.08, 0.30 + fin * 0.012 + xg * 0.4).coerceAtMost(0.9)
        val r = rng.nextDouble()
        shotOutcome = when {
            r < pGoal -> EventType.GOAL
            r < pOnTarget -> EventType.SAVE
            else -> EventType.MISS
        }
        if (shotOutcome != EventType.MISS) st.shotsOnTarget++
        // Lot piłki do bramki (dla widoku 2D)
        val targetY = when (shotOutcome) {
            EventType.MISS -> if (rng.nextBoolean()) GOAL_TOP + rng.nextDouble(0.5, 4.0) else GOAL_BOTTOM - rng.nextDouble(0.5, 4.0)
            else -> rng.nextDouble(GOAL_BOTTOM + 0.3, GOAL_TOP - 0.3)
        }
        val gx = goalX(t)
        val d = hypot(gx - x[o], targetY - y[o])
        val speed = 24.0
        owner = -1
        state = BallState.SHOT
        bx = x[o]; by = y[o]; bz = 0.3
        bvx = (gx - x[o]) / d * speed; bvy = (targetY - y[o]) / d * speed; bvz = 1.0
        flightEnd = time + deadTime + d / speed
    }

    private fun updateShot(dt: Double) {
        bx += bvx * dt; by += bvy * dt
        bz = max(0.0, bz + bvz * dt); bvz -= 9.81 * dt * 0.3
        if (time < flightEnd) return
        val t = team(shooter)
        val opp = 1 - t
        val name = people[shooter].shortName
        when (shotOutcome) {
            EventType.GOAL -> {
                stats[t].goals++
                acc(shooter).goals++
                acc(shooter).rating += 1.1
                acc(gk(opp)).rating -= 0.35
                val assist = if (lastPasser >= 0 && active[lastPasser] && team(lastPasser) == t && lastPasser != shooter && time - lastPassTime < 10) lastPasser else -1
                if (assist >= 0) { acc(assist).assists++; acc(assist).rating += 0.6 }
                val assistText = if (assist >= 0) " Asysta: ${people[assist].shortName}." else ""
                emit(EventType.GOAL, t, name, "GOL! $name (${sheets[t].name}).$assistText ${stats[0].goals}:${stats[1].goals}")
                lastPasser = -1
                kickoff(opp)
                setDead(35.0 + rng.nextDouble(25.0))
            }
            EventType.SAVE -> {
                acc(gk(opp)).rating += 0.15
                acc(shooter).rating += 0.1
                emit(EventType.SAVE, t, name, "$name strzela, broni ${people[gk(opp)].shortName}.")
                if (rng.nextDouble() < 0.3) corner(t, if (by < W / 2) 0.5 else W - 0.5) else goalKick(opp)
            }
            else -> {
                acc(shooter).rating -= 0.1
                emit(EventType.MISS, t, name, "$name strzela obok bramki.")
                goalKick(opp)
            }
        }
    }

    private fun gaussian(): Double {
        val u1 = rng.nextDouble().coerceAtLeast(1e-12)
        val u2 = rng.nextDouble()
        return sqrt(-2.0 * kotlin.math.ln(u1)) * cos(2 * Math.PI * u2)
    }

    private fun ratings(): List<PlayerRating> = lines.map { l ->
        val to = if (l.toSecond < 0) time else l.toSecond
        val minutes = ((to - l.fromSecond) / 60).toInt().coerceIn(0, 90)
        // Krótki występ: ocena bliżej 6,0.
        val weight = (minutes / 60.0).coerceAtMost(1.0)
        val rating = 6.0 + 4.0 * kotlin.math.tanh((l.rating - 0.8 * weight) / 4.0)
        PlayerRating(l.player.id, l.player.shortName, l.team, rating.coerceIn(3.0, 10.0), l.goals, l.assists,
            minutes, l.yellow, l.red, l.injuryDays, if (l.toSecond < 0) l.endCondition else l.endCondition)
    }

    companion object {
        const val L = 105.0
        const val W = 68.0
        const val DT = 0.1
        const val GOAL_BOTTOM = 30.34
        const val GOAL_TOP = 37.66
        /** Szansa urazu przy kontakcie (przed mnożnikiem podatności i zmęczenia). */
        const val CONTACT_INJURY = 0.005
        const val NONCONTACT_INJURY_PER_SEC = 0.000015
        const val VIOLENT_RED = 0.004
        private val MENTALITY = listOf("bardzo defensywne", "defensywne", "zrównoważone", "ofensywne", "bardzo ofensywne")
        private val ATTACKERS = setOf(Position.ST, Position.AMC, Position.RW, Position.LW)
    }
}
