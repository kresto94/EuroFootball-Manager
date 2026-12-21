package efm.sim

import efm.model.Player
import efm.model.Position
import efm.model.PositionRating

/**
 * Pozycja w ustawieniu, we współrzędnych drużyny:
 * x 0..1 od własnej bramki do bramki rywala, y 0..1 od lewej do prawej linii bocznej (patrząc w stronę ataku).
 */
data class Slot(val position: Position, val x: Double, val y: Double)

data class Formation(val name: String, val slots: List<Slot>) {
    init { require(slots.size == 11 && slots[0].position == Position.GK) }

    companion object {
        val F442 = Formation(
            "4-4-2", listOf(
                Slot(Position.GK, 0.03, 0.50),
                Slot(Position.RB, 0.22, 0.85), Slot(Position.CB, 0.18, 0.62), Slot(Position.CB, 0.18, 0.38), Slot(Position.LB, 0.22, 0.15),
                Slot(Position.RW, 0.48, 0.85), Slot(Position.CM, 0.42, 0.60), Slot(Position.CM, 0.42, 0.40), Slot(Position.LW, 0.48, 0.15),
                Slot(Position.ST, 0.72, 0.60), Slot(Position.ST, 0.72, 0.40),
            )
        )
        val F4231 = Formation(
            "4-2-3-1", listOf(
                Slot(Position.GK, 0.03, 0.50),
                Slot(Position.RB, 0.22, 0.85), Slot(Position.CB, 0.18, 0.62), Slot(Position.CB, 0.18, 0.38), Slot(Position.LB, 0.22, 0.15),
                Slot(Position.DM, 0.36, 0.60), Slot(Position.DM, 0.36, 0.40),
                Slot(Position.RW, 0.58, 0.85), Slot(Position.AMC, 0.56, 0.50), Slot(Position.LW, 0.58, 0.15),
                Slot(Position.ST, 0.76, 0.50),
            )
        )
        val F433 = Formation(
            "4-3-3", listOf(
                Slot(Position.GK, 0.03, 0.50),
                Slot(Position.RB, 0.22, 0.85), Slot(Position.CB, 0.18, 0.62), Slot(Position.CB, 0.18, 0.38), Slot(Position.LB, 0.22, 0.15),
                Slot(Position.DM, 0.35, 0.50), Slot(Position.CM, 0.46, 0.68), Slot(Position.CM, 0.46, 0.32),
                Slot(Position.RW, 0.70, 0.85), Slot(Position.ST, 0.76, 0.50), Slot(Position.LW, 0.70, 0.15),
            )
        )
        val F352 = Formation(
            "3-5-2", listOf(
                Slot(Position.GK, 0.03, 0.50),
                Slot(Position.CB, 0.18, 0.72), Slot(Position.CB, 0.16, 0.50), Slot(Position.CB, 0.18, 0.28),
                Slot(Position.RB, 0.42, 0.90), Slot(Position.DM, 0.36, 0.50), Slot(Position.CM, 0.46, 0.68), Slot(Position.CM, 0.46, 0.32), Slot(Position.LB, 0.42, 0.10),
                Slot(Position.ST, 0.72, 0.60), Slot(Position.ST, 0.72, 0.40),
            )
        )
        val F532 = Formation(
            "5-3-2", listOf(
                Slot(Position.GK, 0.03, 0.50),
                Slot(Position.RB, 0.26, 0.90), Slot(Position.CB, 0.17, 0.70), Slot(Position.CB, 0.15, 0.50), Slot(Position.CB, 0.17, 0.30), Slot(Position.LB, 0.26, 0.10),
                Slot(Position.CM, 0.42, 0.70), Slot(Position.DM, 0.36, 0.50), Slot(Position.CM, 0.42, 0.30),
                Slot(Position.ST, 0.70, 0.60), Slot(Position.ST, 0.70, 0.40),
            )
        )
        val F4141 = Formation(
            "4-1-4-1", listOf(
                Slot(Position.GK, 0.03, 0.50),
                Slot(Position.RB, 0.22, 0.85), Slot(Position.CB, 0.18, 0.62), Slot(Position.CB, 0.18, 0.38), Slot(Position.LB, 0.22, 0.15),
                Slot(Position.DM, 0.33, 0.50),
                Slot(Position.RW, 0.52, 0.85), Slot(Position.CM, 0.47, 0.62), Slot(Position.CM, 0.47, 0.38), Slot(Position.LW, 0.52, 0.15),
                Slot(Position.ST, 0.74, 0.50),
            )
        )
        val ALL = listOf(F442, F4231, F433, F352, F532, F4141)
        /** Ustawienia nastawione na atak (AI przy przegranej przechodzi na nie). */
        val ATTACKING = setOf(F433.name, F442.name, F352.name)
    }
}

/**
 * Mapa pozycji: 35 stref piłki (7 wzdłuż boiska × 5 wszerz), dla każdej strefy pozycja każdego z 11 zawodników.
 * To odpowiednik edytora taktyki z Sokkera. Domyślna mapa jest liczona z ustawienia,
 * a w trybie zaawansowanym gracz może nadpisać dowolną strefę.
 * Między środkami stref pozycja jest interpolowana, więc zawodnicy przesuwają się płynnie.
 */
class TacticalMap(val formation: Formation) {
    private val xs = Array(ROWS * COLS) { DoubleArray(11) }
    private val ys = Array(ROWS * COLS) { DoubleArray(11) }

    init {
        for (r in 0 until ROWS) for (c in 0 until COLS) {
            val bx = (r + 0.5) / ROWS
            val by = (c + 0.5) / COLS
            for ((s, slot) in formation.slots.withIndex()) {
                val (x, y) = defaultPosition(slot, bx, by)
                xs[r * COLS + c][s] = x
                ys[r * COLS + c][s] = y
            }
        }
    }

    /** Nadpisanie pozycji zawodnika [slot] w strefie ([row], [col]). */
    fun set(row: Int, col: Int, slot: Int, x: Double, y: Double) {
        xs[row * COLS + col][slot] = x.coerceIn(0.0, 1.0)
        ys[row * COLS + col][slot] = y.coerceIn(0.0, 1.0)
    }

    /** Pozycja docelowa zawodnika dla piłki w punkcie (bx, by), współrzędne drużyny 0..1. */
    fun target(bx: Double, by: Double, slot: Int, out: DoubleArray) {
        val fr = (bx * ROWS - 0.5).coerceIn(0.0, ROWS - 1.0)
        val fc = (by * COLS - 0.5).coerceIn(0.0, COLS - 1.0)
        val r0 = fr.toInt().coerceAtMost(ROWS - 2)
        val c0 = fc.toInt().coerceAtMost(COLS - 2)
        val tr = fr - r0
        val tc = fc - c0
        fun lerp(a: Double, b: Double, t: Double) = a + (b - a) * t
        val i00 = r0 * COLS + c0
        val i01 = i00 + 1
        val i10 = i00 + COLS
        val i11 = i10 + 1
        out[0] = lerp(lerp(xs[i00][slot], xs[i01][slot], tc), lerp(xs[i10][slot], xs[i11][slot], tc), tr)
        out[1] = lerp(lerp(ys[i00][slot], ys[i01][slot], tc), lerp(ys[i10][slot], ys[i11][slot], tc), tr)
    }

    private fun defaultPosition(slot: Slot, bx: Double, by: Double): Pair<Double, Double> {
        if (slot.position == Position.GK) return (0.02 + bx * 0.10) to (0.5 + (by - 0.5) * 0.25)
        // Blok drużyny przesuwa się za piłką i zawęża w stronę piłki.
        val x = (slot.x * 0.55 + bx * 0.42 + 0.02).coerceIn(0.04, 0.95)
        val y = (slot.y + (by - 0.5) * 0.30).coerceIn(0.03, 0.97)
        return x to y
    }

    companion object {
        const val ROWS = 7
        const val COLS = 5
    }
}

data class TeamInstructions(
    /** 1 = bardzo defensywna … 5 = bardzo ofensywna. */
    val mentality: Int = 3,
    /** 0..1: jak wysoko i agresywnie drużyna naciska. */
    val pressing: Double = 0.5,
)

class TeamSheet(
    val name: String,
    /** 11 zawodników w kolejności slotów ustawienia. */
    val players: List<Player>,
    val formation: Formation,
    val map: TacticalMap = TacticalMap(formation),
    val instructions: TeamInstructions = TeamInstructions(),
    /** Rezerwowi (do 9). */
    val bench: List<Player> = emptyList(),
    /** Polecenia warunkowe ustawione przed meczem. */
    val orders: List<MatchOrder> = emptyList(),
    /** Asystent sam robi zmiany (zmęczenie, wynik) i zmienia nastawienie. Kontuzje zmienia zawsze. */
    val autoManage: Boolean = true,
    /** Wpływ menedżera (Taktyka, język): mnożnik atrybutów całej drużyny, ok. 0,97–1,02. */
    val managerFactor: Double = 1.0,
    /** Odprawa przed meczem: mnożnik atrybutów do przerwy (odprawa w przerwie go zastępuje). */
    val talkFactor: Double = 1.0,
    /** Dyscyplina menedżera: mnożnik szansy na żółtą kartkę, ok. 0,8–1,2. */
    val cardFactor: Double = 1.0,
    /**
     * Odprawa w przerwie bez udziału gracza (asystent albo menedżer AI): z wyniku (gole własne, gole rywala)
     * daje nowy mnożnik zamiast [talkFactor]. W meczu na żywo gracz może ją nadpisać własną odprawą.
     */
    val halftimeTalk: ((Int, Int) -> Double)? = null,
) {
    init { require(players.size == 11) }
}

object SquadSelector {
    /** Najlepsza jedenastka pod ustawienie: zachłannie, slot po slocie. */
    /** Najlepsi rezerwowi: bramkarz, potem najlepsi zawodnicy z pola, łącznie [size]. */
    fun bench(squad: List<Player>, eleven: List<Player>, size: Int = 9): List<Player> {
        val rest = squad.filter { it !in eleven }
        val keeper = rest.filter { it.mainPosition == Position.GK }.maxByOrNull { it.ca }
        val outfield = rest.filter { it !== keeper && it.mainPosition != Position.GK }.sortedByDescending { it.ca }
        return (listOfNotNull(keeper) + outfield).take(size)
    }

    fun bestEleven(squad: List<Player>, formation: Formation): List<Player> {
        val available = squad.toMutableList()
        val chosen = arrayOfNulls<Player>(11)
        // Najpierw bramkarz, potem obrona, pomoc, atak.
        val order = formation.slots.indices.sortedBy { formation.slots[it].position.line.ordinal }
        for (s in order) {
            val pos = formation.slots[s].position
            val best = available.maxByOrNull { PositionRating.rating(it, pos) * (0.85 + 0.15 * it.condition) }
                ?: error("Za mało zawodników do jedenastki")
            chosen[s] = best
            available -= best
        }
        return chosen.map { it!! }
    }
}
