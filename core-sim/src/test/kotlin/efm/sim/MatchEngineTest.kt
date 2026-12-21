package efm.sim

import efm.gen.WorldGenerator
import efm.model.Position
import efm.model.World
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MatchEngineTest {
    private val world: World = WorldGenerator(seed = 7).generatePoland()
    private val engine = MatchEngine()

    private fun sheet(clubIndex: Int, orders: List<MatchOrder> = emptyList(), auto: Boolean = true,
                      manager: Double = 1.0, cards: Double = 1.0): TeamSheet {
        val club = world.clubs[clubIndex]
        val squad = world.squad(club).filter { !it.isYouth }
        val eleven = SquadSelector.bestEleven(squad, Formation.F4231)
        return TeamSheet(club.name, eleven, Formation.F4231, bench = SquadSelector.bench(squad, eleven), orders = orders, autoManage = auto,
            managerFactor = manager, cardFactor = cards)
    }

    @Test
    fun `lepszy menedzer i dyscyplina zmieniaja wynik i kartki`() {
        var diffGood = 0; var diffBad = 0; var cardsStrict = 0; var cardsLoose = 0
        // Sprawdzamy kierunek efektu, nie jego kalibrację: ±5% (skrajny zakres to ok. ±2%) i 80 meczów,
        // żeby test nie zależał od drobnych zmian silnika (przy ±2% i 40 meczach różnica bywała w szumie).
        for (seed in 1L..80L) {
            val good = engine.play(sheet(4, manager = 1.05), sheet(5), seed, SimMode.COARSE)
            val bad = engine.play(sheet(4, manager = 0.95), sheet(5), seed, SimMode.COARSE)
            diffGood += good.homeGoals - good.awayGoals
            diffBad += bad.homeGoals - bad.awayGoals
            cardsStrict += engine.play(sheet(4, cards = 0.82), sheet(5), seed, SimMode.COARSE).home.yellowCards
            cardsLoose += engine.play(sheet(4, cards = 1.18), sheet(5), seed, SimMode.COARSE).home.yellowCards
        }
        println("Menedżer ±5%: bilans bramek w 80 meczach ${diffGood} vs ${diffBad}; żółte kartki ${cardsStrict} vs ${cardsLoose}")
        assertTrue(diffGood > diffBad, "$diffGood vs $diffBad")
        assertTrue(cardsStrict < cardsLoose, "$cardsStrict vs $cardsLoose")
    }

    @Test
    fun `nawyki zmieniaja zachowanie zawodnikow`() {
        class R(val shots: Int, val passes: Int, val completed: Int, val goals: Int) {
            val accuracy get() = completed.toDouble() / passes
            override fun toString() = "strzały $shots, podania $passes (celne ${"%.1f".format(accuracy * 100)}%), gole $goals"
        }
        fun run(habit: efm.model.Habit?): R {
            val home = sheet(4)
            val saved = home.players.map { it.habits }
            home.players.forEach { if (it.mainPosition != Position.GK) it.habits = habit?.bit ?: 0 }
            var shots = 0; var passes = 0; var completed = 0; var goals = 0
            for (seed in 1L..30L) {
                val r = engine.play(home, sheet(5), seed, SimMode.COARSE)
                shots += r.home.shots; passes += r.home.passes; completed += r.home.passesCompleted; goals += r.homeGoals
            }
            home.players.forEachIndexed { i, p -> p.habits = saved[i] }
            return R(shots, passes, completed, goals)
        }
        val none = run(null)
        val results = efm.model.Habit.entries.associateWith { run(it) }
        println("Nawyki, 30 meczów: bez nawyków: $none; " + results.entries.joinToString("; ") { "${it.key.label}: ${it.value}" })
        assertTrue(results.getValue(efm.model.Habit.SHOOTS_FROM_DISTANCE).shots > none.shots * 1.15)
        assertTrue(results.getValue(efm.model.Habit.PLAYS_SIMPLE).accuracy > none.accuracy)
    }

    @Test
    fun `mecz konczy sie z sensownymi statystykami`() {
        val r = engine.play(sheet(0), sheet(1), seed = 1)
        assertTrue(r.homeGoals in 0..12 && r.awayGoals in 0..12, r.toString())
        assertTrue(r.home.shots + r.away.shots in 4..60, "strzały: ${r.home.shots}+${r.away.shots}")
        assertTrue(r.homePossession in 0.2..0.8, "posiadanie ${r.homePossession}")
        assertTrue(r.events.any { it.type == EventType.HALF_TIME })
        assertTrue(r.ratings.size >= 22)
    }

    @Test
    fun `wszystkie ustawienia graja sensownie a AI zmienia ustawienie w meczu`() {
        var changes = 0
        for (f in Formation.ALL) {
            var goals = 0; var against = 0
            repeat(20) { i ->
                val club = world.clubs[2]
                val squad = world.squad(club).filter { !it.isYouth }
                val eleven = SquadSelector.bestEleven(squad, f)
                val home = TeamSheet(club.name, eleven, f, bench = SquadSelector.bench(squad, eleven), autoManage = true)
                val r = engine.play(home, sheet(3), seed = 100L + i)
                goals += r.homeGoals; against += r.awayGoals
                changes += r.events.count { it.type == EventType.TACTICS && "zmienia ustawienie" in it.text }
            }
            assertTrue((goals + against) / 20.0 in 1.2..5.0, "${f.name}: $goals:$against w 20 meczach")
        }
        assertTrue(changes > 0, "AI nie zmieniło ustawienia ani razu")
    }

    @Test
    fun `ten sam seed daje ten sam mecz`() {
        val a = engine.play(sheet(2), sheet(3), seed = 99, mode = SimMode.COARSE)
        val b = engine.play(sheet(2), sheet(3), seed = 99, mode = SimMode.COARSE)
        assertEquals(a.toString(), b.toString())
        assertEquals(a.events.map { it.text }, b.events.map { it.text })
    }

    @Test
    fun `obserwator dostaje klatke co 0,1 s`() {
        var frames = 0
        engine.play(sheet(4), sheet(5), seed = 3, observer = object : MatchObserver {
            override fun onFrame(second: Double, xs: DoubleArray, ys: DoubleArray, ballX: Double, ballY: Double, ballZ: Double) { frames++ }
        })
        assertEquals(54_000, frames)
    }

    @Test
    fun `zmiana na zywo wykonuje sie przy przerwie w grze`() {
        val home = sheet(0, auto = false)
        val live = engine.start(home, sheet(1, auto = false), seed = 5, mode = SimMode.COARSE)
        live.advance(50 * 60.0)
        val out = live.onPitch(0).last()
        val incoming = live.bench(0).first { it.mainPosition != Position.GK }
        assertTrue(live.substitute(0, out.id, incoming.id))
        live.runToEnd()
        val r = live.result()
        val inLine = r.ratings.first { it.playerId == incoming.id }
        val outLine = r.ratings.first { it.playerId == out.id }
        assertTrue(inLine.minutes in 1..40, "wchodzący: ${inLine.minutes} min")
        assertTrue(outLine.minutes in 50..89, "schodzący: ${outLine.minutes} min")
        assertTrue(r.events.any { it.type == EventType.SUBSTITUTION && incoming.shortName in it.text })
    }

    @Test
    fun `zmiana ustawienia na zywo przydziela nowe role i mecz trwa dalej`() {
        val live = engine.start(sheet(0, auto = false), sheet(1, auto = false), seed = 9, mode = SimMode.FULL)
        live.advance(30 * 60.0)
        val target = Formation.ALL.first { it.name != Formation.F4231.name }
        live.changeFormation(0, target)
        assertEquals(target.name, live.formation(0).name)
        live.setInstructions(0, live.instructions(0).copy(pressing = 0.85))
        live.runToEnd()
        val r = live.result()
        assertTrue(r.events.any { it.type == EventType.TACTICS && target.name in it.text })
        assertTrue(r.events.any { it.type == EventType.TACTICS && "pressing" in it.text })
        assertTrue(r.home.shots + r.away.shots > 5)
    }

    @Test
    fun `polecenie przedmeczowe wykonuje sie po 60 minucie`() {
        val base = sheet(0, auto = false)
        val out = base.players[9]
        val incoming = base.bench.first { it.mainPosition != Position.GK }
        val home = sheet(0, orders = listOf(SubstitutionOrder(out.id, incoming.id, fromMinute = 60)), auto = false)
        val r = engine.play(home, sheet(1, auto = false), seed = 8, mode = SimMode.COARSE)
        val inLine = r.ratings.firstOrNull { it.playerId == incoming.id }
        // Zawodnik mógł wcześniej wypaść (czerwona kartka); wtedy polecenie przepada.
        if (r.ratings.first { it.playerId == out.id }.redCard.not()) {
            assertTrue(inLine != null && inLine.minutes in 1..31, "wchodzący: ${inLine?.minutes}")
        }
    }

    @Test
    fun `limity zmian, kartki i minuty sie zgadzaja`() {
        repeat(60) { s ->
            val r = engine.play(sheet(s % 18), sheet((s + 5) % 18), seed = s.toLong(), mode = SimMode.COARSE)
            for ((t, st) in listOf(r.home, r.away).withIndex()) {
                assertTrue(st.substitutions <= 5, "zmiany ${st.substitutions}")
                val windows = r.events.filter { it.type == EventType.SUBSTITUTION && it.team == t && "(bramkarz)" !in it.text }
                    .map { it.second }.filter { it != 45 * 60.0 }.toSet().size
                assertTrue(windows <= 4, "okienka $windows")
                val lines = r.ratings.filter { it.team == t }
                assertEquals(st.yellowCards, lines.sumOf { it.yellowCards }, "żółte")
                assertEquals(st.redCards, lines.count { it.redCard }, "czerwone")
                assertEquals(st.goals, lines.sumOf { it.goals } + 0 * st.goals, "gole = suma strzelców")
                // 11 zawodników na boisku: suma minut = 11 × 90 minus czas gry w osłabieniu.
                val minutes = lines.sumOf { it.minutes }
                assertTrue(minutes <= 11 * 90 + 5 && minutes >= 11 * 90 - st.redCards * 90 - 10, "minuty $minutes")
            }
        }
    }
}
