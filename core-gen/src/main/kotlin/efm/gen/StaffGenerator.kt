package efm.gen

import efm.model.Agent
import efm.model.Attr
import efm.model.Club
import efm.model.Contract
import efm.model.Economy
import efm.model.Hidden
import efm.model.Licence
import efm.model.Player
import efm.model.Position
import efm.model.SquadRole
import efm.model.Staff
import efm.model.StaffAttr
import efm.model.StaffRole
import efm.model.TrainingArea
import efm.model.World
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Sztab, agenci, kontrakty i finanse startowe (GDD: Sztab, Agenci, Kontrakt zawodnika).
 * Używany przy generowaniu świata i w trakcie gry (nowi trenerzy, emerytowani zawodnicy w sztabie).
 */
class StaffGenerator(private val rng: Random, private val players: PlayerGenerator) {

    private fun g(): Double = players.gaussian()

    /** Jakość sztabu zależna od reputacji klubu: ok. 6 w IV lidze, ok. 16 w czołowych klubach. */
    fun qualityFor(reputation: Int): Double = 4.0 + reputation * 0.13

    fun create(world: World, role: StaffRole, quality: Double, nationality: String, licence: Licence, age: Int? = null): Staff {
        val (first, last) = players.pickName(nationality)
        fun v(mean: Double) = (mean + g() * 2.5).roundToInt().coerceIn(1, 20)
        val focus = when (role) {
            StaffRole.MANAGER, StaffRole.ASSISTANT -> setOf(StaffAttr.TACTICS, StaffAttr.MOTIVATION, StaffAttr.JUDGING_ABILITY, StaffAttr.DISCIPLINE)
            StaffRole.COACH -> setOf(StaffAttr.MOTIVATION, StaffAttr.DISCIPLINE)
            StaffRole.GK_COACH -> setOf(StaffAttr.GOALKEEPING)
            StaffRole.FITNESS_COACH -> setOf(StaffAttr.FITNESS, StaffAttr.MEDICINE)
            StaffRole.PHYSIO -> setOf(StaffAttr.MEDICINE)
            StaffRole.SCOUT -> setOf(StaffAttr.JUDGING_ABILITY, StaffAttr.JUDGING_POTENTIAL)
            StaffRole.YOUTH_HEAD, StaffRole.YOUTH_COACH -> setOf(StaffAttr.YOUTH, StaffAttr.JUDGING_POTENTIAL)
        }
        val attrs = IntArray(StaffAttr.entries.size) { i -> v(if (StaffAttr.entries[i] in focus) quality else quality - 4) }
        // Trener ma 2–3 mocne obszary, resztę słabszą (jak w Sokkerze: specjalista od ataku nie musi znać się na bramkarzach).
        val strong = TrainingArea.entries.filter { it != TrainingArea.GOALKEEPING }.shuffled(rng).take(2 + rng.nextInt(2)).toSet()
        val areas = IntArray(TrainingArea.entries.size) { i ->
            val a = TrainingArea.entries[i]
            when {
                role != StaffRole.COACH && role != StaffRole.ASSISTANT -> v(quality - 5)
                a in strong -> v(quality + 1.5)
                a == TrainingArea.GOALKEEPING -> v(quality - 5)
                else -> v(quality - 2)
            }
        }
        val a = age ?: (32 + rng.nextInt(0, 30))
        val s = Staff(
            id = world.nextStaffId, firstName = first, lastName = last, nationality = nationality, age = a,
            role = role, attrs = attrs, areas = areas,
            experience = ((a - 30) / 2.5 + g()).roundToInt().coerceIn(1, 20),
            licence = licence, reputation = ((quality - 4) / 0.13 + g() * 6).roundToInt().coerceIn(1, 100),
            agentId = if (world.agents.isEmpty() || role != StaffRole.MANAGER) -1 else world.agents.random(rng).id,
        )
        world.addStaff(s)
        return s
    }

    /** Licencja dla roli w klubie danego poziomu: menedżer zwykle ma wymaganą, reszta sztabu niższą. */
    fun licenceFor(role: StaffRole, leagueLevel: Int): Licence {
        val req = Licence.requiredFor(leagueLevel)
        return when (role) {
            StaffRole.MANAGER -> if (rng.nextDouble() < 0.9) req else Licence.entries[maxOf(1, req.ordinal - 1)]
            StaffRole.ASSISTANT -> Licence.entries[maxOf(1, req.ordinal - 1)]
            StaffRole.COACH, StaffRole.GK_COACH, StaffRole.YOUTH_HEAD -> Licence.entries[maxOf(1, req.ordinal - 2)]
            else -> Licence.NONE
        }
    }

    /** Pełny sztab klubu według reputacji (GDD: limity rosną z reputacją). */
    fun staffClub(world: World, club: Club, today: LocalDate) {
        val level = world.league(club).level
        val q = qualityFor(club.reputation)
        val calendar = world.countries.getValue(club.countryCode).calendar
        for (role in StaffRole.entries) repeat(role.target(club.reputation)) {
            val nat = if (rng.nextDouble() < 0.85) club.countryCode else world.countries.keys.random(rng)
            val s = create(world, role, q, nat, licenceFor(role, level))
            hire(world, s, club, Economy.staffWage(s, club), Economy.expiry(today, 1 + rng.nextInt(3), calendar))
        }
        updateCoaching(world, club)
    }

    fun hire(world: World, s: Staff, club: Club, wage: Int, expires: LocalDate) {
        s.clubId = club.id
        s.weeksUnemployed = 0
        s.contract = Contract(wage, expires, SquadRole.FIRST_TEAM)
        club.staffIds += s.id
    }

    /** Zastępcza ocena trenerów klubu = średnia najlepszych umiejętności trenerów w obszarach. */
    fun updateCoaching(world: World, club: Club) {
        val coaches = world.staffOf(club).filter { it.role == StaffRole.COACH || it.role == StaffRole.ASSISTANT }
        club.coaching = if (coaches.isEmpty()) 5 else
            TrainingArea.entries.map { a -> coaches.maxOf { it.area(a) } }.average().roundToInt()
    }

    /**
     * Emerytowany zawodnik zostaje trenerem albo menedżerem. Atrybuty wynikają z jego kariery:
     * taktyka z Decyzji i Ustawiania się, motywacja z Przywództwa, umiejętności trenerskie z jego atrybutów.
     */
    fun fromRetiredPlayer(world: World, p: Player): Staff {
        val lead = p[Attr.LEADERSHIP]
        val physical = (p[Attr.PACE] + p[Attr.STAMINA] + p[Attr.STRENGTH]) / 3.0
        val role = when {
            p.mainPosition == Position.GK && p.licence >= Licence.C -> StaffRole.GK_COACH
            p.licence >= Licence.B && lead >= 13 -> StaffRole.MANAGER
            p.licence >= Licence.B -> StaffRole.ASSISTANT
            p.licence == Licence.C && physical >= 14 && rng.nextDouble() < 0.3 -> StaffRole.FITNESS_COACH
            p.licence == Licence.C -> if (rng.nextDouble() < 0.7) StaffRole.COACH else StaffRole.YOUTH_COACH
            else -> StaffRole.SCOUT
        }
        fun v(x: Double) = (x + g() * 2.0).roundToInt().coerceIn(1, 20)
        val attrs = IntArray(StaffAttr.entries.size)
        attrs[StaffAttr.TACTICS.ordinal] = v((p[Attr.DECISIONS] + p[Attr.POSITIONING] + p[Attr.VISION]) / 3.0)
        attrs[StaffAttr.MOTIVATION.ordinal] = v(lead.toDouble())
        attrs[StaffAttr.JUDGING_ABILITY.ordinal] = v((p[Attr.DECISIONS] + p[Attr.VISION]) / 2.0 - 1)
        attrs[StaffAttr.JUDGING_POTENTIAL.ordinal] = v(8.0)
        attrs[StaffAttr.YOUTH.ordinal] = v(8.0 + (p[Hidden.PROFESSIONALISM] - 10) * 0.3)
        attrs[StaffAttr.NEGOTIATION.ordinal] = v(8.0)
        attrs[StaffAttr.DISCIPLINE.ordinal] = v((p[Hidden.PROFESSIONALISM] + lead) / 2.0)
        attrs[StaffAttr.FITNESS.ordinal] = v(physical - 2)
        attrs[StaffAttr.MEDICINE.ordinal] = v(6.0)
        attrs[StaffAttr.GOALKEEPING.ordinal] = v(if (p.mainPosition == Position.GK) (p[Attr.REFLEXES] + p[Attr.AERIAL] + p[Attr.DISTRIBUTION]) / 3.0 else 3.0)
        val areas = IntArray(TrainingArea.entries.size) { i ->
            val area = TrainingArea.entries[i]
            val w = area.weights
            v(w.entries.sumOf { (a, k) -> p[a] * k } / w.values.sum() * 0.85)
        }
        val (first, last) = p.firstName to p.lastName
        val s = Staff(
            id = world.nextStaffId, firstName = first, lastName = last, nationality = p.nationality, age = p.age,
            role = role, attrs = attrs, areas = areas,
            experience = ((p.age - 30) / 3.0).roundToInt().coerceIn(1, 6),
            licence = p.licence, reputation = ((p.peakCa - 40) / 1.6).roundToInt().coerceIn(1, 90),
            formerPlayerId = p.id, agentId = p.agentId,
        )
        world.addStaff(s)
        return s
    }

    // ---------- Agenci, kontrakty, finanse startowe ----------

    /** Agenci: ok. 1 na 40 zawodników; jeden agent prowadzi wielu zawodników. */
    fun createAgents(world: World, count: Int) {
        repeat(count) { i ->
            val nat = world.countries.keys.random(rng)
            val (f, l) = players.pickName(nat)
            world.agents += Agent(i, "$f $l", (10 + g() * 4).roundToInt().coerceIn(1, 20),
                (10 + g() * 4).roundToInt().coerceIn(1, 20), (10 + g() * 4).roundToInt().coerceIn(1, 20))
        }
    }

    /** Kontrakt startowy zawodnika: pensja rynkowa ±20%, 1–4 lata, rola według miejsca w kadrze. */
    fun initialContract(world: World, p: Player, club: Club, role: SquadRole, today: LocalDate) {
        val calendar = world.countries.getValue(club.countryCode).calendar
        val years = if (p.isYouth) 1 + rng.nextInt(2) else 1 + rng.nextInt(if (p.age >= 31) 2 else 4)
        val wage = if (p.isYouth) Economy.youthWage(club)
        else Economy.roundWage(Economy.marketWage(p, club) * (0.8 + 0.4 * rng.nextDouble()))
        p.contract = Contract(wage, Economy.expiry(today, years, calendar), role)
        if (!p.isYouth && rng.nextDouble() < 0.25 && world.agents.isNotEmpty()) {
            p.contract!!.releaseClause = Economy.roundMoney(Economy.value(p, today) * (1.8 + rng.nextDouble()))
        }
        if (!p.isYouth && world.agents.isNotEmpty() && rng.nextDouble() < 0.85) p.agentId = world.agents.random(rng).id
    }

    /** Role według miejsca w kadrze: 2 gwiazdy, 9 podstawowych, potem rotacja i rezerwa, młodzi to perspektywa. */
    fun roleFor(rank: Int, age: Int): SquadRole = when {
        rank < 2 -> SquadRole.STAR
        rank < 11 -> SquadRole.FIRST_TEAM
        age <= 21 -> SquadRole.PROSPECT
        rank < 18 -> SquadRole.ROTATION
        else -> SquadRole.BACKUP
    }
}
