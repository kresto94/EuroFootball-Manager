package efm.season

import efm.gen.Academy
import efm.gen.DataFiles
import efm.gen.PlayerGenerator
import efm.gen.StaffGenerator
import efm.gen.WorldGenerator
import efm.model.Attr
import efm.model.Club
import efm.model.Contract
import efm.model.Economy
import efm.model.Hidden
import efm.model.Licence
import efm.model.Player
import efm.model.Position
import efm.model.SquadRole
import java.time.LocalDate
import kotlin.random.Random

/** Statystyki z jednego przełomu roku (1 lipca) i dnia naboru (1 kwietnia). */
data class LifecycleReport(
    var retired: Int = 0,
    /** Emeryci, którzy zostali trenerami, menedżerami lub skautami. */
    var becameStaff: Int = 0,
    var promoted: Int = 0,
    var released: Int = 0,
    var signedFree: Int = 0,
    var regens: Int = 0,
    var intake: Int = 0,
    /** Licencje trenerskie zdobyte przez czynnych zawodników. */
    var licences: Int = 0,
    /** Wolni zawodnicy, którzy w trakcie sezonu skończyli z zawodową piłką (nikt ich nie chciał). */
    var freeQuit: Int = 0,
)

/**
 * Akademia, nabór, emerytury i uzupełnianie kadr przez AI (GDD: Akademia, Cykl roczny).
 * Emeryci znikają ze świata; część z nich (głównie ci, którzy w trakcie kariery zdobyli licencję trenerską)
 * wraca jako trenerzy, menedżerowie albo skauci, z licencją, którą zdobyli.
 */
class Lifecycle(private val game: Game) {
    private val world get() = game.world
    private val generator: PlayerGenerator by lazy {
        PlayerGenerator(Random(world.seed xor 0x5EED), DataFiles.names())
    }
    val staffGen: StaffGenerator by lazy { StaffGenerator(Random(world.seed xor 0x57AFF), generator) }

    // ---------- Tydzień: szkółka ----------

    fun academyWeek(rng: Random) {
        for (club in world.clubs) {
            for (pr in club.school) {
                pr.weeks++
                if (pr.weeks % pr.talentWeeks == 0 && pr.level < 15) pr.level++
            }
            if (club.school.size < Academy.SCHOOL_LIMIT && rng.nextDouble() < Academy.weeklyArrivalChance(club)) {
                club.school += Academy.newProspect(club, world.countries.getValue(club.countryCode).strength, rng, clubLevel(club))
            }
        }
    }

    // ---------- 1 kwietnia: dzień naboru ----------

    /**
     * Juniorzy szkółki w wieku 15+ odsłaniają pełne atrybuty i stają się zawodnikami U19.
     * AI zatrzymuje najlepszych do limitu U19, resztę zwalnia (wracają do amatorskiej piłki).
     */
    fun intakeDay(rng: Random, report: LifecycleReport, today: LocalDate) {
        for (club in world.clubs) {
            val ready = club.school.filter { it.age >= 15 }
            if (ready.isEmpty()) continue
            club.school.removeAll(ready.toSet())
            val youth = world.squad(club).count { it.isYouth }
            val isUser = club.id == game.userClubId
            val room = (U19_LIMIT - youth).coerceIn(1, MAX_INTAKE)
            val hasYouthGk = world.squad(club).any { it.isYouth && it.mainPosition == Position.GK }
            // Klub gracza: odsłaniamy cały rocznik, a gracz wybiera (GDD: Akademia); AI bierze najlepszych.
            val kept = ready.sortedByDescending { it.level * 10 + it.pa / 10 }.let { if (isUser) it else it.take(room) }
            val names = ArrayList<String>()
            val ids = ArrayList<Int>()
            for ((i, pr) in kept.withIndex()) {
                val pos = if (i == 0 && !hasYouthGk) Position.GK else OUTFIELD.random(rng)
                // Poziom szkółki 0–15 przekłada się na CA ok. 25–85 przy wejściu do U19, nie wyżej niż PA.
                val ca = (25.0 + pr.level * 4.0 + rng.nextDouble(-5.0, 5.0)).coerceAtMost(pr.pa.toDouble())
                val p = newPlayer(pos, ca, pr.age, nationality(club, rng), club, isYouth = true, pa = pr.pa, today = today)
                p.homegrownClubId = club.id
                names += "${p.name} (${p.mainPosition.label})"
                ids += p.id
                report.intake++
            }
            if (!isUser) trimYouth(club, report, today)
            if (isUser) {
                game.openIntake(club.id, ids, today.plusDays(INTAKE_DAYS))
                game.inbox.post(today, MessageType.ACADEMY, "Nabór do U19: wybierz z ${names.size} juniorów",
                    "Kadra → Akademia. Miejsc w U19: ${game.intakeRoom}. Bez decyzji do ${today.plusDays(INTAKE_DAYS)} wybierze asystent.\n\n" +
                        names.joinToString("\n"))
            }
        }
    }

    // ---------- 1 lipca: przełom roku ----------

    fun rollover(rng: Random, report: LifecycleReport, today: LocalDate) {
        for (p in world.players) p.age++
        for (club in world.clubs) for (pr in club.school) pr.age++

        // Kursy trenerskie czynnych zawodników: od 25 lat, częściej u profesjonalnych liderów. W trakcie kariery najwyżej A.
        for (p in world.players) {
            if (p.age < 25 || p.isYouth || p.licence >= Licence.A) continue
            val chance = (0.03 + 0.004 * (p[Hidden.PROFESSIONALISM] + p[Attr.LEADERSHIP] - 20)).coerceIn(0.005, 0.12)
            if (rng.nextDouble() < chance) { p.licence = p.licence.next(); report.licences++ }
        }

        // Emerytury zawodników w klubach i bez klubu.
        val retiring = world.players.filter { p ->
            if (p.isYouth) return@filter false
            val free = p.clubId < 0
            rng.nextDouble() < retireChance(p) ||
                (free && (p.age >= 33 || (p.weeksFree > 52 && p.age >= 23) || p.weeksFree > 78))
        }
        for (p in retiring) {
            if (p.clubId == game.userClubId) game.inbox.post(today, MessageType.SEASON, "${p.name} kończy karierę (${p.age} lat)")
            retire(p, rng, report)
        }

        // Losowa kolejność klubów przy uzupełnianiu kadr: równe szanse na najlepszych wolnych zawodników.
        for (club in world.clubs.shuffled(rng)) {
            promoteYouth(club, report, today)
            if (club.id == game.userClubId) continue
            // Najpierw uzupełnienie braków na pozycjach, potem cięcie nadmiaru (z zachowaniem minimum).
            fillSquad(club, rng, report, today)
            trimSquad(club, report, today)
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

    /**
     * Szansa, że emeryt zostanie w piłce jako trener, menedżer lub skaut: ok. 8% bez licencji,
     * do ok. 70% z licencją A, więcej dla liderów i byłych gwiazd.
     */
    fun staffChance(p: Player): Double {
        val licence = when (p.licence) {
            Licence.NONE -> 0.0; Licence.C -> 0.25; Licence.B -> 0.4; Licence.A -> 0.55; Licence.PRO -> 0.6
        }
        return (0.06 + licence + 0.01 * (p[Attr.LEADERSHIP] - 10) + 0.002 * (p.peakCa - 100)).coerceIn(0.02, 0.75)
    }

    /** Emerytura: zawodnik znika ze świata; z szansą [staffChance] zaczyna pracę w sztabie (jako bezrobotny). */
    /**
     * Co tydzień: wolni zawodnicy, których nikt nie bierze, kończą z zawodową piłką (gra amatorska, inna praca).
     * Starsi odchodzą szybko, młodsi po kilku miesiącach bez klubu, a po roku bez klubu każdy. Dobrzy zawodnicy
     * zwykle znajdują klub wcześniej, więc to głównie czyści ogon rynku i trzyma liczbę zawodników w pamięci w ryzach.
     */
    fun weeklyFreeAgents(rng: Random, report: LifecycleReport) {
        val quitting = world.freeAgents.mapNotNull { world.playerOrNull(it) }.filter { p ->
            if (p.preContractClubId >= 0) return@filter false
            val chance = when {
                p.weeksFree >= 52 -> 1.0
                p.age >= 34 -> 0.25
                p.age >= 31 && p.weeksFree >= 8 -> 0.10
                p.weeksFree >= 26 -> 0.08
                p.weeksFree >= 12 -> 0.02
                else -> 0.0
            }
            chance > 0 && rng.nextDouble() < chance
        }
        for (p in quitting) {
            retire(p, rng, report)
            report.freeQuit++
        }
    }

    fun retire(p: Player, rng: Random, report: LifecycleReport) {
        if (p.clubId >= 0) world.club(p.clubId).playerIds.remove(p.id) else world.freeAgents.remove(p.id)
        p.clubId = -1
        p.retired = true
        p.contract = null
        p.loan = null
        report.retired++
        if (rng.nextDouble() < staffChance(p)) {
            staffGen.fromRetiredPlayer(world, p)
            report.becameStaff++
        }
        world.removePlayer(p.id)
    }

    /** 19-latkowie z U19: do pierwszej drużyny (pierwszy zawodowy kontrakt), jeśli dorównują rezerwowym, inaczej zwolnienie. */
    private fun promoteYouth(club: Club, report: LifecycleReport, today: LocalDate) {
        val squad = world.squad(club)
        val seniors = squad.filter { !it.isYouth }.sortedByDescending { it.ca }
        val bar = seniors.getOrNull(22)?.ca ?: 0
        for (p in squad.filter { it.isYouth && it.age >= 19 }) {
            // Potencjał też się liczy: AI zostawia talenty, które dopiero dojrzewają.
            if (p.ca >= bar * 0.85 || p.pa >= bar + 20 || seniors.size < 23) {
                p.isYouth = false
                val d = game.market.demand(p, club)
                p.contract = Contract.from(d.copy(years = 3, role = SquadRole.PROSPECT, releaseClause = null),
                    Economy.expiry(today, 3, world.countries.getValue(club.countryCode).calendar))
                report.promoted++
                if (club.id == game.userClubId) game.inbox.post(today, MessageType.ACADEMY, "${p.name} w pierwszej drużynie")
            } else {
                game.market.release(p, today, compensation = false)
                report.released++
            }
        }
    }

    /**
     * Powyżej limitu U19 AI zwalnia juniorów o najmniejszej wartości (CA×2 + PA), zostawiając
     * co najmniej jednego bramkarza. Bez tego naboru (zawsze co najmniej 1 miejsce) liczba juniorów rosła z roku na rok.
     */
    fun trimYouth(club: Club, report: LifecycleReport?, today: LocalDate) {
        if (club.id == game.userClubId) return
        val youth = world.squad(club).filter { it.isYouth && it.loan == null }.toMutableList()
        while (youth.size > U19_LIMIT) {
            val gks = youth.count { it.mainPosition == Position.GK }
            val worst = youth.sortedBy { it.ca * 2 + it.pa }
                .firstOrNull { it.mainPosition != Position.GK || gks > 1 } ?: break
            youth -= worst
            // Wraca do amatorskiej piłki (jak odrzuceni z naboru): nie zasila rynku wolnych zawodników.
            club.playerIds.remove(worst.id)
            worst.clubId = -1; worst.contract = null; worst.retired = true
            world.removePlayer(worst.id)
            report?.let { it.released++ }
        }
    }

    /** Powyżej 28 seniorów AI zwalnia najsłabszych, pilnując minimum na każdej pozycji. */
    fun trimSquad(club: Club, report: LifecycleReport?, today: LocalDate) {
        val seniors = world.squad(club).filter { !it.isYouth }.toMutableList()
        while (seniors.size > MAX_SENIORS) {
            val candidate = seniors.sortedWith(compareBy<Player> { it.ca - (if (it.age < 24) (it.pa - it.ca) / 2 else 0) })
                .firstOrNull { p -> p.loan == null && seniors.count { it.mainPosition == p.mainPosition } > minimum(p.mainPosition) }
                ?: break
            seniors -= candidate
            game.market.release(candidate, today)
            report?.let { it.released++ }
        }
    }

    /** Braki w szablonie kadry: najpierw wolni zawodnicy na poziomie klubu, potem nowo wygenerowani (regeny). */
    private fun fillSquad(club: Club, rng: Random, report: LifecycleReport, today: LocalDate) {
        val target = clubLevel(club)
        for ((pos, need) in TEMPLATE) {
            var have = world.squad(club).count { !it.isYouth && it.mainPosition == pos }
            while (have < need) {
                val free = world.freeAgents.asSequence().map { world.player(it) }
                    .filter { it.mainPosition == pos && it.ca.toDouble() in (target - 30)..(target - 4) && it.injuryDays < 30 && it.preContractClubId < 0 &&
                        game.market.refusalReason(it, club) == null }
                    .maxByOrNull { it.ca }
                if (free != null) {
                    game.market.complete(free, club, TransferOffer(0), game.market.demand(free, club), today)
                    report.signedFree++
                } else {
                    // Uzupełnienie braku to zmiennik: poniżej poziomu 15 najlepszych, młodszy jeszcze niżej (ma zapas potencjału).
                    // Przy poziomie bliskim czołówki kadry każde uzupełnienie podnosiło średnią i świat rósł z roku na rok.
                    val age = 19 + rng.nextInt(0, 10)
                    val youngGap = if (age < 24) (24 - age) * 2.5 else 0.0
                    newPlayer(pos, (target - 12 - youngGap + rng.nextDouble(-6.0, 6.0)).coerceIn(15.0, 190.0), age,
                        nationality(club, rng), club, isYouth = false, pa = null, today = today)
                    report.regens++
                }
                have++
            }
        }
        // Brak bramkarza w U19: dogenerowanie juniora.
        val youth = world.squad(club).filter { it.isYouth }
        if (youth.none { it.mainPosition == Position.GK }) {
            newPlayer(Position.GK, target * 0.6, 17, nationality(club, rng), club, isYouth = true, pa = null, today = today).homegrownClubId = club.id
            report.regens++
        }
    }

    /** Średni poziom klubu: CA 15 najlepszych seniorów (spójny z generatorem świata). */
    fun clubLevel(club: Club): Double {
        val cas = world.squad(club).filter { !it.isYouth }.map { it.ca }.sortedDescending().take(15)
        return if (cas.isEmpty()) Economy.referenceCa(club.reputation) else cas.average()
    }

    private fun newPlayer(pos: Position, ca: Double, age: Int, nationality: String, club: Club, isYouth: Boolean, pa: Int?, today: LocalDate): Player {
        generator.nextId = world.nextPlayerId
        val p = generator.create(pos, ca, age, nationality, club.id, isYouth, fixedPa = pa)
        world.addPlayer(p)
        club.playerIds += p.id
        val cal = world.countries.getValue(club.countryCode).calendar
        p.contract = if (isYouth) Contract(Economy.youthWage(club), Economy.expiry(today, 2, cal), SquadRole.PROSPECT)
        else Contract.from(game.market.demand(p, club).copy(releaseClause = null), Economy.expiry(today, 2, cal))
        val r = Random(world.seed + p.id)
        if (!isYouth && world.agents.isNotEmpty() && r.nextDouble() < 0.85) p.agentId = world.agents.random(r).id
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
        /** Dni na decyzję gracza o naborze. */
        const val INTAKE_DAYS = 14L
        private val OUTFIELD = Position.entries.filter { it != Position.GK }
        /** Minimum na pozycji w kadrze seniorów (wynika z szablonu generatora świata). */
        val TEMPLATE: Map<Position, Int> = WorldGenerator.SQUAD_TEMPLATE.groupingBy { it }.eachCount()
    }
}
