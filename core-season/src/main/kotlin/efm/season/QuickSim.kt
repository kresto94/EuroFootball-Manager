package efm.season

import efm.model.Attr
import efm.model.Player
import efm.model.Position
import kotlin.math.exp
import kotlin.random.Random

/**
 * Szybki model statystyczny dla lig w trybie pośrednim i w tle (GDD: Trzy poziomy symulacji).
 * Gole z rozkładu Poissona; średnie zależą od różnicy siły drużyn (średnie CA jedenastki).
 * Parametry są kalibrowane do silnika meczowego poleceniem `calibrate` w balance-harness.
 */
class QuickSim(
    /** Średnia goli jednej drużyny przy równych siłach (bez atutu własnego boiska). */
    val baseGoals: Double = 1.58,
    /** Wpływ różnicy siły: o ile zmienia się log(średniej goli) przy różnicy 10 punktów CA. */
    val beta: Double = 0.32,
    /** Atut własnego boiska w skali logarytmicznej. */
    val homeEdge: Double = 0.17,
) {
    fun expectedGoals(homeStrength: Double, awayStrength: Double): Pair<Double, Double> {
        val d = (homeStrength - awayStrength) / 10.0
        return baseGoals * exp(beta * d / 2 + homeEdge) to baseGoals * exp(-beta * d / 2 - homeEdge)
    }

    fun score(homeStrength: Double, awayStrength: Double, rng: Random): Pair<Int, Int> {
        val (lh, la) = expectedGoals(homeStrength, awayStrength)
        return poisson(lh, rng) to poisson(la, rng)
    }

    /** Strzelcy goli z jedenastki: szansa rośnie z pozycją ofensywną i Wykończeniem. */
    fun pickScorer(eleven: List<Player>, rng: Random): Player = weightedPick(eleven, rng) { p ->
        positionGoalWeight(p.mainPosition) * (0.5 + p[Attr.FINISHING] / 20.0)
    }

    /** Asystent (albo null: gol bez asysty, ok. 25% przypadków). */
    fun pickAssist(eleven: List<Player>, scorer: Player, rng: Random): Player? {
        if (rng.nextDouble() < 0.25) return null
        return weightedPick(eleven.filter { it !== scorer }, rng) { p ->
            positionAssistWeight(p.mainPosition) * (0.5 + (p[Attr.PASSING] + p[Attr.VISION]) / 40.0)
        }
    }

    private fun <T> weightedPick(items: List<T>, rng: Random, weight: (T) -> Double): T {
        val w = items.map(weight)
        var r = rng.nextDouble() * w.sum()
        for (i in items.indices) { r -= w[i]; if (r <= 0) return items[i] }
        return items.last()
    }

    private fun positionGoalWeight(p: Position) = when (p) {
        Position.ST -> 10.0; Position.RW, Position.LW -> 5.0; Position.AMC -> 5.0; Position.CM -> 2.0
        Position.DM -> 1.0; Position.CB -> 1.0; Position.RB, Position.LB -> 0.7; Position.GK -> 0.01
    }

    private fun positionAssistWeight(p: Position) = when (p) {
        Position.AMC -> 6.0; Position.RW, Position.LW -> 6.0; Position.ST -> 4.0; Position.CM -> 4.0
        Position.RB, Position.LB -> 3.0; Position.DM -> 2.0; Position.CB -> 0.8; Position.GK -> 0.1
    }

    companion object {
        fun poisson(lambda: Double, rng: Random): Int {
            val l = exp(-lambda)
            var k = 0
            var p = 1.0
            do { k++; p *= rng.nextDouble() } while (p > l)
            return k - 1
        }
    }
}
