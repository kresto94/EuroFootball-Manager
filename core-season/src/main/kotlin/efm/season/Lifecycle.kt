package efm.season

import efm.gen.Academy
import efm.gen.DataFiles
import efm.gen.PlayerGenerator
import efm.gen.WorldGenerator
import efm.model.Club
import efm.model.Player
import efm.model.Position
import efm.model.World
import kotlin.random.Random

/** Statystyki z jednego przełomu roku (1 lipca) i dnia naboru (1 kwietnia). */
data class LifecycleReport(
    var retired: Int = 0,
    var promoted: Int = 0,
    var released: Int = 0,
    var signedFree: Int = 0,
    var regens: Int = 0,
    var intake: Int = 0,
)

/**
 * Akademia, nabór, emerytury i uzupełnianie kadr przez AI (GDD: Akademia, Cykl roczny).
 */
class Lifecycle(private val world: World) {
    private val generator: PlayerGenerator by lazy { PlayerGenerator(Random(world.seed xor 0x5EED), DataFiles.names()) }

    // ---------- Tydzień: szkółka ----------

    fun academyWeek(rng: Random) {
        for (club in world.clubs) {
            for (pr in club.school) {
                pr.weeks++
                if (pr.weeks % pr.talentWeeks == 0 && pr.level < 15) pr.level++
            }
            if (club.school.size < Academy.SCHOOL_LIMIT && rng.nextDouble() < Academy.weeklyArrivalChance(club)) {
                club.school += Academy.newProspect(club, world.countries.getValue(club.countryCode).strength, rng)
            }
        }
    }

    // ---------- 1 kwietnia: dzień naboru ----------

    /**
     * Juniorzy szkółki w wieku 15+ odsłaniają pełne atrybuty i stają się zawodnikami U19.
     * AI zatrzymuje najlepszych do limitu U19, resztę zwalnia (wracają do amatorskiej piłki).
     */
    fun intakeDay(rng: Random, report: LifecycleReport) {
        for (club in world.clubs) {
            val ready = club.school.filter { it.age >= 15 }
            if (ready.isEmpty()) continue
            club.school.removeAll(ready.toSet())
            val youth = world.squad(club).count { it.isYouth }
            val room = (U19_LIMIT - youth).coerceIn(1, MAX_INTAKE)
            val hasYouthGk = world.squad(club).any { it.isYouth && it.mainPosition == Position.GK }
            val kept = ready.sortedByDescending { it.level * 10 + it.pa / 10 }.take(room)
            for ((i, pr) in kept.withIndex()) {
                val pos = if (i == 0 && !hasYouthGk) Position.GK else OUTFIELD.random(rng)
                // Poziom szkółki 0–15 przekłada się na CA ok. 25–85 przy wejściu do U19, nie wyżej niż PA.
                val ca = (25.0 + pr.level * 4.0 + rng.nextDouble(-5.0, 5.0)).coerceAtMost(pr.pa.toDouble())
                val p = newPlayer(pos, ca, pr.age, nationality(club, rng), club.id, isYouth = true, pa = pr.pa)
                p.homegrownClubId = club.id
                report.intake++
            }
        }
    }

    // ---------- 1 lipca: przełom roku ----------

    fun rollover(rng: Random, report: LifecycleReport) {
        for (p in world.players) if (!p.retired) p.age++
        for (club in world.clubs) for (pr in club.school) pr.age++

        // Emerytury zawodników w klubach i bez klubu.
        for (p in world.players) {
            if (p.retired || p.isYouth) continue
            val free = p.clubId < 0
            val retire = rng.nextDouble() < retireChance(p) ||
                (free && (p.age >= 33 || (p.weeksFree > 52 && p.age >= 23) || p.weeksFree > 104))
            if (retire) {
                retire(p)
                report.retired++
            }
        }

        for (club in world.clubs) {
            promoteYouth(club, report)
            // Najpierw uzupełnienie braków na pozycjach, potem cięcie nadmiaru (z zachowaniem minimum).
            fillSquad(club, rng, report)
            trimSquad(club, report)
        }
    }

    fun retireChance(p: Player): Double {
        val age = p.age - (if (p.mainPosition == Position.GK) 2 else 0)
        return when {
            age < 32 -> 0.0
            age == 32 -> 0.05
            age == 33 -> 0.12
            age == 34 -> 0.22
            age == 35 -> 0.38
            age == 36 -> 0.55
            age == 37 -> 0.72
            else -> 0.9
        }
    }

    private fun retire(p: Player) {
        if (p.clubId >= 0) world.club(p.clubId).playerIds.remove(p.id) else world.freeAgents.remove(p.id)
        p.clubId = -1
        p.retired = true
        p.injuryDays = 0
    }

    private fun release(club: Club, p: Player) {
        club.playerIds.remove(p.id)
        p.clubId = -1
        p.isYouth = false
        p.weeksFree = 0
        world.freeAgents += p.id
    }

    private fun sign(club: Club, p: Player) {
        world.freeAgents.remove(p.id)
        p.clubId = club.id
        p.weeksFree = 0
        club.playerIds += p.id
    }

    /** 19-latkowie z U19: do pierwszej drużyny, jeśli dorównują rezerwowym, inaczej zwolnienie. */
    private fun promoteYouth(club: Club, report: LifecycleReport) {
        val squad = world.squad(club)
        val seniors = squad.filter { !it.isYouth }.sortedByDescending { it.ca }
        val bar = seniors.getOrNull(22)?.ca ?: 0
        for (p in squad.filter { it.isYouth && it.age >= 19 }) {
            // Potencjał też się liczy: AI zostawia talenty, które dopiero dojrzewają.
            if (p.ca >= bar * 0.85 || p.pa >= bar + 20 || seniors.size < 23) {
                p.isYouth = false
                report.promoted++
            } else {
                release(club, p)
                report.released++
            }
        }
    }

    /** Powyżej 28 seniorów AI zwalnia najsłabszych, pilnując minimum na każdej pozycji. */
    private fun trimSquad(club: Club, report: LifecycleReport) {
        val seniors = world.squad(club).filter { !it.isYouth }.toMutableList()
        while (seniors.size > MAX_SENIORS) {
            val candidate = seniors.sortedWith(compareBy<Player> { it.ca - (if (it.age < 24) (it.pa - it.ca) / 2 else 0) })
                .firstOrNull { p -> seniors.count { it.mainPosition == p.mainPosition } > minimum(p.mainPosition) }
                ?: break
            seniors -= candidate
            release(club, candidate)
            report.released++
        }
    }

    /** Braki w szablonie kadry: najpierw wolni zawodnicy na poziomie klubu, potem nowo wygenerowani (regeny). */
    private fun fillSquad(club: Club, rng: Random, report: LifecycleReport) {
        val target = clubLevel(club)
        for ((pos, need) in TEMPLATE) {
            var have = world.squad(club).count { !it.isYouth && it.mainPosition == pos }
            while (have < need) {
                val free = world.freeAgents.asSequence().map { world.player(it) }
                    .filter { it.mainPosition == pos && it.ca.toDouble() in (target - 25)..(target + 5) && it.injuryDays < 30 }
                    .maxByOrNull { it.ca }
                if (free != null) {
                    sign(club, free)
                    report.signedFree++
                } else {
                    val age = 19 + rng.nextInt(0, 10)
                    newPlayer(pos, (target - 3 + rng.nextDouble(-8.0, 8.0)).coerceIn(15.0, 190.0), age,
                        nationality(club, rng), club.id, isYouth = false, pa = null)
                    report.regens++
                }
                have++
            }
        }
        // Za mało juniorów (np. po latach słabego naboru): uzupełnienie do 4, w tym bramkarz.
        val youth = world.squad(club).filter { it.isYouth }
        if (youth.none { it.mainPosition == Position.GK }) {
            newPlayer(Position.GK, target * 0.6, 17, nationality(club, rng), club.id, isYouth = true, pa = null).homegrownClubId = club.id
            report.regens++
        }
    }

    /** Średni poziom klubu: CA 15 najlepszych seniorów (spójny z generatorem świata). */
    fun clubLevel(club: Club): Double {
        val cas = world.squad(club).filter { !it.isYouth }.map { it.ca }.sortedDescending().take(15)
        return if (cas.isEmpty()) 40.0 + club.reputation * 1.1 else cas.average()
    }

    private fun newPlayer(pos: Position, ca: Double, age: Int, nationality: String, clubId: Int, isYouth: Boolean, pa: Int?): Player {
        generator.nextId = world.players.size
        val p = generator.create(pos, ca, age, nationality, clubId, isYouth, fixedPa = pa)
        check(p.id == world.players.size)
        world.players += p
        world.club(clubId).playerIds += p.id
        return p
    }

    /** Wychowankowie i regeny: 90% z kraju klubu. */
    private fun nationality(club: Club, rng: Random): String =
        if (rng.nextDouble() < 0.9) club.countryCode else world.countries.keys.random(rng)

    private fun minimum(pos: Position) = TEMPLATE[pos] ?: 0

    companion object {
        const val MAX_SENIORS = 28
        const val U19_LIMIT = 12
        /** Najwięcej juniorów przyjmowanych do U19 w jednym naborze. */
        const val MAX_INTAKE = 5
        private val OUTFIELD = Position.entries.filter { it != Position.GK }
        /** Minimum na pozycji w kadrze seniorów (wynika z szablonu generatora świata). */
        val TEMPLATE: Map<Position, Int> = WorldGenerator.SQUAD_TEMPLATE.groupingBy { it }.eachCount()
    }
}
