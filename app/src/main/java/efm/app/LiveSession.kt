package efm.app

import efm.model.Player
import efm.season.TalkOutcome
import efm.season.TeamTalk
import efm.sim.EventType
import efm.sim.LiveMatch
import efm.sim.MatchEngine
import efm.sim.MatchEvent
import efm.sim.MatchObserver
import efm.sim.MatchResult
import efm.sim.SimMode
import efm.sim.TeamSheet
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch

/**
 * Mecz oglądany na żywo (GDD: widok 2D). Silnik liczy mecz we własnym wątku w tempie zależnym od prędkości
 * (sekundy gry na sekundę rzeczywistą), a interfejs czyta najnowsze ramki i interpoluje ruch między nimi.
 * Polecenia gracza (zmiany, nastawienie) trafiają do kolejki i wykonują się w wątku meczu między krokami silnika,
 * bo [LiveMatch] nie jest bezpieczny wątkowo.
 */
class LiveSession(
    engine: MatchEngine,
    val home: TeamSheet,
    val away: TeamSheet,
    seed: Long,
    /** Drużyna gracza: 0 = gospodarze, 1 = goście. */
    val userTeam: Int,
    val title: String,
    val homeColor: Long,
    val awayColor: Long,
) : MatchObserver {

    /** Pozycje w metrach (boisko 105 × 68), sloty 0–10 gospodarze, 11–21 goście. */
    class Frame(val second: Double, val xs: FloatArray, val ys: FloatArray, val bx: Float, val by: Float, val bz: Float, val nanos: Long)

    /** Stan slotu dla rysowania i listy zawodników. */
    data class SlotInfo(val playerId: Int, val number: Int, val name: String, val active: Boolean, val condition: Double)

    @Volatile var previous: Frame? = null
        private set
    @Volatile var current: Frame? = null
        private set
    @Volatile var events: List<MatchEvent> = emptyList()
        private set
    @Volatile var score: Pair<Int, Int> = 0 to 0
        private set
    @Volatile var slots: List<SlotInfo> = emptyList()
        private set
    @Volatile var bench: List<Player> = emptyList()
        private set
    @Volatile var subsLeft: Int = 0
        private set
    @Volatile var mentality: Int = 3
        private set
    @Volatile var ballOwner: Int = -1
        private set
    /** Mecz policzony do końca (wynik gotowy); ekran czeka na „Zakończ”. */
    @Volatile var simFinished = false
        private set
    @Volatile var error: Throwable? = null
        private set

    /** Prędkość: sekundy gry na sekundę rzeczywistą (1 = cały mecz w 90 minut, 6 = skrót ok. 15 minut). */
    @Volatile var speed: Double = 6.0
        set(value) { field = value; reanchor = true }
    @Volatile var paused: Boolean = false
        set(value) { field = value; reanchor = true }
    /** Do końca bez rysowania. */
    @Volatile var instant: Boolean = false

    /** Odprawa w przerwie (null = mecz bez odprawy, np. reprezentacja): talk, gole drużyny gracza, gole rywala. */
    var halftimeTalk: ((TeamTalk, Int, Int) -> TalkOutcome)? = null
    /** Przerwa: mecz stoi i czeka na odprawę gracza. */
    @Volatile var halfTimeWaiting: Boolean = false
        private set

    private val numbers = HashMap<Int, Int>()
    private val live: LiveMatch = engine.start(home, away, seed, SimMode.FULL, this)
    private val commands = ConcurrentLinkedQueue<(LiveMatch) -> Unit>()
    private val closed = CountDownLatch(1)
    private var result: MatchResult? = null
    @Volatile private var reanchor = true

    init {
        // Numery: pierwsza jedenastka 1–11 według slotów, rezerwowi od 12.
        for ((sheet, _) in listOf(home to 0, away to 1)) {
            sheet.players.forEachIndexed { i, p -> numbers[p.id] = i + 1 }
            sheet.bench.forEachIndexed { i, p -> numbers[p.id] = 12 + i }
        }
        refresh()
    }

    /** Wywoływane w wątku gry (handler meczu gracza): uruchamia wątek meczu i czeka, aż gracz zamknie ekran meczu. */
    fun runBlocking(onStart: () -> Unit): MatchResult {
        val thread = Thread(null, ::loop, "efm-match", 16L shl 20)
        thread.start()
        onStart()
        closed.await()
        thread.join()
        error?.let { throw it }
        return checkNotNull(result)
    }

    /** Gracz zamyka ekran meczu: mecz dokańcza się bez rysowania, a gra liczy dalej dzień meczowy. */
    fun close() {
        instant = true
        paused = false
        closed.countDown()
    }

    fun substitute(outId: Int, inId: Int, onResult: (Boolean) -> Unit) {
        commands += { m -> onResult(m.substitute(userTeam, outId, inId)) }
    }

    /** Odprawa w przerwie: efekt zastępuje odprawę przed meczem; mecz rusza dalej. Zwraca reakcję drużyny. */
    fun giveHalftimeTalk(t: TeamTalk): String {
        val (own, other) = if (userTeam == 0) score else score.second to score.first
        val out = checkNotNull(halftimeTalk)(t, own, other)
        commands += { m -> m.teamTalk(userTeam, out.factor) }
        resumeAfterHalftime()
        return out.reaction
    }

    fun resumeAfterHalftime() {
        halfTimeWaiting = false
        paused = false
    }

    fun setMentality(value: Int) {
        commands += { m -> m.setInstructions(userTeam, m.instructions(userTeam).copy(mentality = value)) }
    }

    private fun loop() {
        try {
            var anchorReal = System.nanoTime()
            var anchorGame = live.second
            while (!live.finished) {
                while (true) commands.poll()?.invoke(live) ?: break
                refresh()
                if (instant) {
                    live.advance(30.0)
                    continue
                }
                if (paused) {
                    Thread.sleep(30)
                    continue
                }
                if (reanchor) {
                    reanchor = false
                    anchorReal = System.nanoTime()
                    anchorGame = live.second
                }
                val target = anchorGame + (System.nanoTime() - anchorReal) / 1e9 * speed
                var steps = 0
                while (live.second < target && !live.finished && steps < 600 && !paused) {
                    live.advance(0.1)
                    steps++
                }
                if (steps == 0) Thread.sleep(4)
            }
            refresh()
            result = live.result()
        } catch (e: Throwable) {
            error = e
            closed.countDown()
        } finally {
            simFinished = true
        }
    }

    private fun refresh() {
        slots = (0 until 22).map { i ->
            val p = live.slotPlayer(i)
            SlotInfo(p.id, numbers[p.id] ?: 0, p.shortName, live.slotActive(i), live.condition(i))
        }
        bench = live.bench(userTeam)
        subsLeft = live.substitutionsLeft(userTeam)
        mentality = live.instructions(userTeam).mentality
        ballOwner = live.ballOwner
        score = live.score
    }

    // ---------- MatchObserver (wątek meczu) ----------

    override fun onFrame(second: Double, xs: DoubleArray, ys: DoubleArray, ballX: Double, ballY: Double, ballZ: Double) {
        if (instant) return
        val f = Frame(second, FloatArray(22) { xs[it].toFloat() }, FloatArray(22) { ys[it].toFloat() },
            ballX.toFloat(), ballY.toFloat(), ballZ.toFloat(), System.nanoTime())
        previous = current
        current = f
    }

    override fun onEvent(event: MatchEvent) {
        events = events + event
        if (event.type == EventType.GOAL) score = live.score
        if (event.type == EventType.HALF_TIME && !instant && halftimeTalk != null) {
            score = live.score
            halfTimeWaiting = true
            paused = true
        }
    }

    fun number(playerId: Int): Int = numbers[playerId] ?: 0
}
