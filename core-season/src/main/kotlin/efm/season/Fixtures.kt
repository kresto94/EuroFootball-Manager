package efm.season

import java.time.LocalDate
import kotlin.random.Random

class Fixture(
    val id: Int,
    val leagueId: Int,
    /** Kolejka od 1. */
    val round: Int,
    val date: LocalDate,
    val home: Int,
    val away: Int,
) {
    var homeGoals: Int = -1
    var awayGoals: Int = -1
    val played: Boolean get() = homeGoals >= 0
}

/** Terminarz „każdy z każdym, mecz i rewanż” metodą kołową (algorytm Bergera). */
object RoundRobin {
    /**
     * Zwraca listę kolejek; każda kolejka to pary (gospodarz, gość). Druga runda to lustro pierwszej
     * z zamienionymi gospodarzami, więc każda drużyna gra dokładnie n-1 meczów u siebie.
     * Przy nieparzystej liczbie drużyn jedna w każdej kolejce pauzuje.
     */
    fun doubleRoundRobin(teams: List<Int>, rng: Random): List<List<Pair<Int, Int>>> {
        val list: MutableList<Int> = teams.shuffled(rng).toMutableList()
        if (list.size % 2 == 1) list += BYE
        val n = list.size
        val first = ArrayList<List<Pair<Int, Int>>>()
        val arr = list.toMutableList()
        for (r in 0 until n - 1) {
            val round = ArrayList<Pair<Int, Int>>()
            for (i in 0 until n / 2) {
                val a = arr[i]
                val b = arr[n - 1 - i]
                if (a == BYE || b == BYE) continue
                // Naprzemienne gospodarstwo: drużyna stała (indeks 0) zmienia stronę co kolejkę.
                val homeFirst = if (i == 0) r % 2 == 0 else i % 2 == 1
                round += if (homeFirst) a to b else b to a
            }
            first += round
            // Obrót: pierwszy element stały, reszta przesuwa się o jedno miejsce.
            val last = arr.removeAt(n - 1)
            arr.add(1, last)
        }
        val second = first.map { round -> round.map { (h, a) -> a to h } }
        return first + second
    }

    const val BYE = -1
}
