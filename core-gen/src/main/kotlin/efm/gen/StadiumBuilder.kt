package efm.gen

import efm.model.Club
import efm.model.OwnerType
import efm.model.PitchType
import efm.model.SeatType
import efm.model.Sector
import efm.model.Stadium
import efm.model.Stand
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Stadion startowy klubu (GDD: Trybuny i sektory). Skład miejsc zależy od poziomu ligi, tak by spełniał
 * jej wymogi licencyjne: Ekstraklasa – tylko siedzące, połowa zadaszona, 1200 lx, podgrzewana murawa;
 * I liga – siedzące, 500 lx; II liga – ławki dozwolone; niżej dowolnie.
 */
object StadiumBuilder {
    private val EAST = setOf("POL", "UKR", "BLR", "RUS", "LTU", "LVA", "EST", "CZE", "SVK", "HUN", "ROU", "BUL", "SRB", "CRO", "BIH", "MKD", "ALB", "MNE", "SVN", "MDA", "GEO", "ARM", "AZE", "KOS")

    fun owner(club: Club, level: Int, rng: Random): OwnerType {
        val east = club.countryCode in EAST
        val r = rng.nextDouble()
        return when {
            club.countryCode == "GER" && r < 0.6 -> OwnerType.FANS
            club.countryCode in setOf("SWE", "NOR", "ESP") && r < 0.25 -> OwnerType.FANS
            r < (if (level == 1) 0.15 else if (east) 0.5 else 0.25) -> OwnerType.CITY
            r < (if (level == 1) 0.25 else if (east) 0.58 else 0.33) -> OwnerType.BENEFACTOR
            else -> OwnerType.PRIVATE
        }
    }

    fun build(club: Club, level: Int, countryStrength: Int, rng: Random): Stadium {
        val k = (countryStrength / 67.0).pow(2).coerceIn(0.3, 2.5)
        val minCap = when (level) { 1 -> 4500 * k; 2 -> 2500 * k; 3 -> 1000 * k; else -> 0.0 }.roundToInt()
        val cap = max(club.stadiumCapacity, (minCap * (1.05 + rng.nextDouble() * 0.3)).roundToInt())
        val s = Stadium("Stadion ${club.city}")
        val east = club.countryCode in EAST
        s.municipal = club.owner == OwnerType.CITY || (east && rng.nextDouble() < 0.35)
        val mix: List<Pair<SeatType, Double>> = when (level) {
            1 -> listOf(SeatType.COVERED to 0.62, SeatType.SEAT to 0.33)
            2 -> listOf(SeatType.SEAT to 0.75, SeatType.COVERED to 0.2)
            3 -> listOf(SeatType.BENCH to 0.5, SeatType.SEAT to 0.25, SeatType.STANDING to 0.2)
            else -> listOf(SeatType.STANDING to 0.6, SeatType.BENCH to 0.4)
        }
        val modules = ArrayList<Pair<SeatType, Int>>()
        for ((t, share) in mix) {
            val m = (cap * share / t.perModule).roundToInt()
            if (m > 0) modules += t to m
        }
        if (modules.isEmpty()) modules += (if (level <= 2) SeatType.SEAT else SeatType.STANDING) to 1
        if (level <= 3) modules += SeatType.AWAY to max(1, ceil(cap * 0.05 / SeatType.AWAY.perModule).toInt())
        if (level <= 2) modules += SeatType.VIP to max(1, (cap / 8000.0).roundToInt())
        // Rozkład na 4 trybuny, maks. 6 sektorów na trybunę.
        val chunks = ArrayList<Sector>()
        val maxChunk = max(4, ceil(modules.sumOf { it.second } / 20.0).toInt())
        for ((t, m) in modules) {
            var left = m
            while (left > 0) { val c = minOf(left, maxChunk); chunks += Sector(t, c); left -= c }
        }
        for ((i, sec) in chunks.withIndex()) {
            val stand = s.stands.filter { it.sectors.size < Stand.MAX_SECTORS }.minByOrNull { it.sectors.size } ?: s.stands[i % 4]
            stand.sectors += sec
        }
        s.lights = when (level) { 1 -> if (club.reputation >= 80) 3 else 2; 2 -> if (rng.nextDouble() < 0.5) 2 else 1; 3 -> 1; else -> if (rng.nextDouble() < 0.3) 1 else 0 }
        s.pitch = when { level == 1 && club.reputation >= 85 -> PitchType.HYBRID; level == 1 -> PitchType.HEATED; else -> PitchType.NATURAL }
        s.screen = when { level == 1 && club.reputation >= 75 -> 2; level == 1 -> 1; else -> 0 }
        s.shop = (club.reputation / 20.0).roundToInt().coerceIn(1, 5)
        s.catering = (club.reputation / 20.0 + rng.nextDouble(-0.5, 0.5)).roundToInt().coerceIn(1, 5)
        s.parking = when { s.nominalCapacity > 24000 -> 3; s.nominalCapacity > 8000 -> 2; else -> 1 }
        s.medical = (club.reputation / 22.0).roundToInt().coerceIn(1, 5)
        return s
    }

    /**
     * Kultura kibicowska kraju: mnożnik bazy kibiców względem stadionu. Anglia i Niemcy wypełniają stadiony
     * (ok. 95%), Polska i Europa Wschodnia około połowy (frekwencja Ekstraklasy ok. 9–10 tys. przy ok. 16–20 tys. miejsc).
     */
    fun culture(countryCode: String): Double = when (countryCode) {
        "ENG", "GER" -> 1.25
        "NED", "SCO", "ESP", "TUR" -> 1.0
        "FRA", "POR", "ITA", "BEL", "SUI", "AUT", "DEN", "SWE", "NOR", "GRE" -> 0.85
        "POL" -> 0.68
        else -> if (countryCode in EAST) 0.55 else 0.7
    }

    /** Baza kibiców: pojemność stadionu × 0,9–1,4 × kultura kraju (silne kluby mają więcej chętnych niż miejsc). */
    fun fans(club: Club, rng: Random): Int =
        (club.stadium.nominalCapacity * (0.9 + 0.5 * rng.nextDouble()) * (if (club.reputation >= 80) 1.3 else 1.0) * culture(club.countryCode)).roundToInt()
}
