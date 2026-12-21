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
import efm.sim.TeamStats
import efm.sim.Formation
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
    class Frame(val second: Double, val xs: FloatArray, val ys: FloatArray, val bx: Float, val by: Float, val bz: Float, val nanos: Long, val owner: Int = -1) {
        fun at(n: Long) = Frame(second, xs, ys, bx, by, bz, n, owner)
    }

    /** Klip do powtórki: ramki od ok. 10 s przed zdarzeniem do ok. 2,5 s po nim. */
    /** Klip akcji z obsadą slotów z chwili akcji (numery i obecność na boisku w powtórce). */
    class Clip(val label: String, val minute: Int, val team: Int, val goal: Boolean, val frames: List<Frame>, val slots: List<SlotInfo> = emptyList())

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

    /**
     * Tryb „Tylko akcje”: mecz liczy się bez rysowania, a ekran pokazuje tylko akcje bramkowe, strzały,
     * karne i czerwone kartki (klipy z bufora ramek, odtwarzane 2× szybciej niż na żywo).
     */
    @Volatile var highlights: Boolean = false
        set(value) { field = value; reanchor = true }
    /** Trwa powtórka / klip: podpis do wyświetlenia; null = obraz na żywo. */
    @Volatile var replayLabel: String? = null
    /** Obsada slotów odtwarzanego klipu (null = na żywo). */
    @Volatile var replaySlots: List<SlotInfo>? = null
        private set
    /** Powtórka gola w zwolnionym tempie: widok przybliża się na piłkę. */
    @Volatile var replayZoom = false
        private set
    /** Bieżące przybliżenie widoku (płynnie dochodzi do celu; ustawia rysowanie). */
    var zoomLevel = 1f
    /** Gracz pomija bieżący klip. */
    @Volatile var skipClip = false
    /** Klipy goli (do powtórek w trakcie i po meczu). */
    @Volatile var goalClips: List<Clip> = emptyList()
        private set
    /** Statystyki na żywo: gospodarze, goście (kopie). */
    @Volatile var stats: Pair<TeamStats, TeamStats> = TeamStats() to TeamStats()
        private set
    @Volatile var formationName: String = ""
        private set
    @Volatile var pressing: Double = 0.5
        private set
    /** Sekunda meczu (także w trybie „Tylko akcje”, gdy ramki nie są pokazywane). */
    @Volatile var clock: Double = 0.0
        private set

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

    // Bufor ramek i klipy: tylko wątek meczu.
    private class PendingClip(var label: String, val minute: Int, val team: Int, val from: Double, var to: Double, var goal: Boolean, var priority: Int)
    private val buffer = ArrayDeque<Frame>()
    private val pending = ArrayList<PendingClip>()
    private val readyHighlights = ArrayDeque<Clip>()
    private var lastLive: Frame? = null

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

    fun setPressing(value: Double) {
        commands += { m -> m.setInstructions(userTeam, m.instructions(userTeam).copy(pressing = value)) }
    }

    fun setFormation(f: Formation) {
        commands += { m -> m.changeFormation(userTeam, f) }
    }

    /** Powtórka klipu (gola). W trakcie meczu odtwarza go wątek meczu, po meczu osobny wątek. */
    fun replay(clip: Clip) {
        if (replayLabel != null) return
        if (simFinished) Thread({ playClip(clip, 1.0, "Powtórka") }, "efm-replay").start()
        else commands += { _ -> playClip(clip, 1.0, "Powtórka") }
    }

    /** Odtwarza klip: publikuje ramki w tempie [speed] (sekundy gry na sekundę), potem wraca obraz na żywo. */
    private fun playClip(clip: Clip, speed: Double, prefix: String) {
        replayLabel = "$prefix · ${clip.minute}' ${clip.label}"
        replaySlots = clip.slots.ifEmpty { null }
        skipClip = false
        val end = clip.frames.lastOrNull()?.second ?: 0.0
        var prev: Frame? = null
        for (f in clip.frames) {
            if (skipClip || instant) break
            // Powtórka gola: ostatnie 4 s przed końcem klipu (strzał i gol) w zwolnionym tempie (½ prędkości).
            val slow = prefix == "Powtórka" && clip.goal && f.second >= end - 4.5
            replayZoom = slow
            val stepNanos = (100_000_000L / (if (slow) speed * 0.5 else speed)).toLong()
            val now = System.nanoTime()
            val shown = f.at(now)
            previous = prev ?: shown
            current = shown
            prev = shown
            Thread.sleep(stepNanos / 1_000_000L, (stepNanos % 1_000_000L).toInt())
        }
        replaySlots = null
        replayZoom = false
        replayLabel = null
        skipClip = false
        lastLive?.let { previous = it.at(System.nanoTime()); current = previous }
        reanchor = true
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
                if (highlights) {
                    val clip = readyHighlights.removeFirstOrNull()
                    if (clip != null) { playClip(clip, 2.0, if (clip.goal) "Gol" else "Akcja"); continue }
                    live.advance(1.0)
                    continue
                }
                readyHighlights.clear()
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
            cutClips(Double.MAX_VALUE)
            // Ostatnie akcje meczu w trybie „Tylko akcje”.
            while (highlights && !instant) playClip(readyHighlights.removeFirstOrNull() ?: break, 2.0, "Akcja")
            refresh()
            result = live.result()
        } catch (e: Throwable) {
            error = e
            closed.countDown()
        } finally {
            simFinished = true
        }
    }

    /** Tnie z bufora klipy, których koniec już minął (wątek meczu). */
    private fun cutClips(upTo: Double) {
        val done = pending.filter { it.to <= upTo }
        if (done.isEmpty()) return
        pending.removeAll(done.toSet())
        for (p in done) {
            val frames = buffer.filter { it.second >= p.from && it.second <= p.to }
            if (frames.size < 5) continue
            val clip = Clip(p.label, p.minute, p.team, p.goal, frames, (0 until 22).map { i ->
                val pl = live.slotPlayer(i)
                SlotInfo(pl.id, numbers[pl.id] ?: 0, pl.shortName, live.slotActive(i), live.condition(i))
            })
            if (p.goal) goalClips = goalClips + clip
            if (highlights) readyHighlights.addLast(clip)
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
        pressing = live.instructions(userTeam).pressing
        formationName = live.formation(userTeam).name
        stats = live.stats(0).copy() to live.stats(1).copy()
        clock = live.second
        ballOwner = live.ballOwner
        score = live.score
    }

    // ---------- MatchObserver (wątek meczu) ----------

    override fun onFrame(second: Double, xs: DoubleArray, ys: DoubleArray, ballX: Double, ballY: Double, ballZ: Double) {
        if (instant) return
        val f = Frame(second, FloatArray(22) { xs[it].toFloat() }, FloatArray(22) { ys[it].toFloat() },
            ballX.toFloat(), ballY.toFloat(), ballZ.toFloat(), System.nanoTime(), live.ballOwner)
        buffer.addLast(f)
        while (buffer.size > BUFFER_FRAMES) buffer.removeFirst()
        lastLive = f
        cutClips(second)
        if (highlights) return
        previous = current
        current = f
    }

    override fun onEvent(event: MatchEvent) {
        events = events + event
        if (event.type == EventType.GOAL) score = live.score
        // Niegroźne strzały (z daleka, z ostrego kąta) nie robią klipu: obok bramki poniżej 0,10 xG, obronione poniżej 0,06.
        val minor = (event.type == EventType.MISS && event.xg < 0.10) || (event.type == EventType.SAVE && event.xg < 0.06)
        val priority = CLIP_PRIORITY[event.type]?.takeIf { !minor }
        if (priority != null && !instant) {
            val last = pending.lastOrNull()
            if (last != null && last.to >= event.second - 3.0) {
                // Ta sama akcja (dobitka, rzut karny po faulu): klip się wydłuża, podpis bierze ważniejsze zdarzenie.
                last.to = event.second + 2.5
                if (priority >= last.priority) { last.label = event.text; last.priority = priority }
                last.goal = last.goal || event.type == EventType.GOAL
            } else pending += PendingClip(event.text, event.minute, event.team, event.second - 10.0, event.second + 2.5,
                event.type == EventType.GOAL, priority)
        }
        if (event.type == EventType.HALF_TIME && !instant && halftimeTalk != null) {
            score = live.score
            halfTimeWaiting = true
            paused = true
        }
    }

    fun number(playerId: Int): Int = numbers[playerId] ?: 0

    companion object {
        /** 14 s ramek co 0,1 s. */
        private const val BUFFER_FRAMES = 140
        /** Zdarzenia, które tworzą klip, i ich waga (podpis klipu bierze najważniejsze). */
        private val CLIP_PRIORITY = mapOf(
            EventType.MISS to 1, EventType.SAVE to 2, EventType.RED_CARD to 3, EventType.PENALTY to 3, EventType.GOAL to 4,
        )
    }
}
