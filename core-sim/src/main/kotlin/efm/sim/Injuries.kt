package efm.sim

import kotlin.random.Random

/** Wspólny rozkład długości urazów (silnik meczu, tryb pośredni, trening). */
object Injuries {
    /** Długość urazu w dniach: ok. 55% do 10 dni, 30% do 5 tygodni, 12% do 3 miesięcy, 3% dłużej. */
    fun days(rng: Random, proneness: Int): Int {
        val r = rng.nextDouble()
        val base = when {
            r < 0.55 -> rng.nextInt(3, 11)
            r < 0.85 -> rng.nextInt(11, 36)
            r < 0.97 -> rng.nextInt(36, 91)
            else -> rng.nextInt(91, 241)
        }
        return (base * (0.7 + 0.6 * proneness / 20.0)).toInt().coerceAtLeast(1)
    }

    /** Urazy treningowe są lżejsze: zwykle kilka dni, rzadko kilka tygodni. */
    fun trainingDays(rng: Random, proneness: Int): Int {
        val base = if (rng.nextDouble() < 0.8) rng.nextInt(2, 8) else rng.nextInt(8, 29)
        return (base * (0.7 + 0.6 * proneness / 20.0)).toInt().coerceAtLeast(1)
    }
}
