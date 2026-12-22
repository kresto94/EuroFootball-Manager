package efm.season

import efm.gen.StaffGenerator
import efm.model.Club
import efm.model.Contract
import efm.model.ContractTerms
import efm.model.Economy
import efm.model.FinanceItem
import efm.model.Licence
import efm.model.Staff
import efm.model.StaffAttr
import efm.model.StaffRole
import efm.model.TrainingArea
import java.time.LocalDate
import kotlin.math.max
import kotlin.random.Random

/**
 * Sztab i karuzela trenerska (GDD: Sztab, Rynek pracy, Wiek i emerytura).
 * - Wakaty menedżerów zapełniane co tydzień z bezrobotnych (licencja, reputacja), potem z asystenta, na końcu nowa osoba.
 * - Zwolnienia: w trakcie sezonu przy wyniku dużo poniżej oczekiwań, po sezonie według miejsca w tabeli.
 * - Bezrobotni dłużej niż 78 tygodni (1,5 sezonu) znikają ze świata, tak jak emeryci.
 */
class StaffMarket(private val game: Game) {
    private val world get() = game.world
    val gen: StaffGenerator get() = game.lifecycle.staffGen
    val unemployed: List<Staff> get() = world.staff.filter { it.clubId < 0 && !it.isUser && it.nationalTeam == null }
    /** Selekcjonerzy AI zwolnieni przez federacje. */
    var ntSacked = 0
    /** Od kiedy klub nie ma menedżera (wakat widoczny dla gracza przez 2 tygodnie). */
    private val vacantSince = HashMap<Int, java.time.LocalDate>()

    var sacked = 0
        private set
    var hired = 0
        private set
    var removed = 0
        private set
    var retired = 0
        private set

    /** Zatrudnienie (gracz po negocjacjach albo AI). */
    fun hire(s: Staff, club: Club, role: StaffRole, terms: ContractTerms, compensation: Long = 0) {
        if (s.clubId >= 0) {
            val old = world.club(s.clubId)
            old.staffIds.remove(s.id)
            old.record(FinanceItem.COMPENSATION, compensation)
            club.record(FinanceItem.COMPENSATION, -compensation)
            gen.updateCoaching(world, old)
        }
        if (role == StaffRole.MANAGER) world.manager(club)?.let { if (!it.isUser) dismiss(it, compensation = true) }
        s.role = role
        val cal = world.countries.getValue(club.countryCode).calendar
        gen.hire(world, s, club, terms.wage, Economy.expiry(game.date, terms.years, cal))
        gen.updateCoaching(world, club)
        hired++
        if (club.id == game.userClubId) game.inbox.post(game.date, MessageType.STAFF, "${s.name} dołącza do sztabu (${role.label})")
    }

    /** Zwolnienie: odprawa 50% pozostałej pensji, pracownik zostaje bezrobotny. */
    fun dismiss(s: Staff, compensation: Boolean) {
        if (s.clubId < 0) return
        val club = world.club(s.clubId)
        val c = s.contract
        if (compensation && c != null) club.record(FinanceItem.COMPENSATION, -(c.wage * max(0L, c.daysLeft(game.date)) / 7 / 2))
        club.staffIds.remove(s.id)
        s.clubId = -1
        s.contract = null
        s.weeksUnemployed = 0
        gen.updateCoaching(world, club)
    }

    /** Pula bezrobotnych liczona raz na obsadzanie wielu wakatów (przełom roku), żeby nie przeglądać całego sztabu świata. */
    private var pool: MutableList<Staff>? = null

    // ---------- Tydzień ----------

    /**
     * Pula bezrobotnych: co najmniej [MIN_POOL] osób w każdej roli w Europie i [MIN_POOL_HOME] w kraju klubu gracza.
     * Wcześniej bezrobotni pojawiali się tylko po zwolnieniach i emeryturach zawodników, więc na starcie gry lista była
     * pusta i nie dało się zatrudnić nikogo do sztabu.
     */
    fun topUp(rng: Random) {
        val clubs = world.clubs
        if (clubs.isEmpty()) return
        val home = game.userClubId?.let { world.club(it) }
        val pool = unemployed.groupBy { it.role }
        for (role in StaffRole.entries) {
            val list = pool[role].orEmpty()
            repeat((MIN_POOL - list.size).coerceAtLeast(0)) { createUnemployed(role, clubs.random(rng), rng) }
            if (home != null) {
                val local = list.count { it.nationality == home.countryCode }
                // Kluby z tej samej ligi i niżej: bezrobotny trener zwykle szuka pracy na poziomie, na którym pracował.
                val near = world.leaguesOf(home.countryCode).flatMap { it.clubIds }.map { world.club(it) }
                repeat((MIN_POOL_HOME - local).coerceAtLeast(0)) { createUnemployed(role, near.random(rng), rng, home.countryCode) }
            }
        }
    }

    private fun createUnemployed(role: StaffRole, like: efm.model.Club, rng: Random, nationality: String = like.countryCode) {
        val q = gen.qualityFor(like.reputation) - 0.5 - rng.nextDouble() * 2.0
        gen.create(world, role, q, nationality, gen.licenceFor(role, world.league(like).level))
    }

    fun week(rng: Random) {
        topUp(rng)
        for (s in world.staff.toList()) {
            if (s.clubId >= 0 || s.isUser || s.nationalTeam != null) continue
            s.weeksUnemployed++
            if (s.weeksUnemployed > UNEMPLOYED_WEEKS) {
                world.removeStaff(s.id)
                removed++
            }
        }
        // Wakaty: przy menedżerze gracza klub czeka 2 tygodnie na zgłoszenia (gracz może aplikować), w samej symulacji obsadza od razu.
        val delay = if (game.userManager == null) 0L else 14L
        val all = world.clubs.filter { it.id != game.userClubId && world.manager(it) == null }
        vacantSince.keys.retainAll(all.map { it.id }.toSet())
        for (c in all) vacantSince.putIfAbsent(c.id, game.date)
        val vacant = all.filter { !vacantSince.getValue(it.id).plusDays(delay).isAfter(game.date) }
        if (vacant.isEmpty()) return
        pool = world.staff.filter { it.clubId < 0 && !it.isUser && it.nationalTeam == null }.toMutableList()
        for (club in vacant.sortedByDescending { it.reputation }) fillRole(club, StaffRole.MANAGER, rng)
        pool = null
    }

    /**
     * Zwolnienie w trakcie sezonu: po co najmniej 1/3 kolejek, gdy klub jest w strefie spadkowej, a według reputacji
     * powinien być w górnej połowie. Szansa 8% na tydzień.
     */
    fun midSeasonReview(rng: Random) {
        for (ls in game.seasons.values) {
            val played = ls.fixtures.count { it.played }
            if (played < ls.fixtures.size / 3 || ls.finished) continue
            val league = world.league(ls.leagueId)
            val standings = ls.table.standings().map { it.clubId }
            val expected = league.clubIds.sortedByDescending { world.club(it).reputation }
            val zone = max(2, league.relegated)
            for (id in standings.takeLast(zone)) {
                if (id == game.userClubId) continue
                if (expected.indexOf(id) < standings.size / 2 && rng.nextDouble() < 0.08) {
                    world.manager(world.club(id))?.let { dismiss(it, compensation = true); sacked++ }
                }
            }
        }
    }

    /** Po sezonie: miejsce dużo gorsze od oczekiwanego (o 30% tabeli) – 60% szans na zwolnienie; lepsze – reputacja w górę. */
    fun seasonReview(leagueId: Int, standings: List<Int>, rng: Random) {
        val league = world.league(leagueId)
        val expected = league.clubIds.sortedByDescending { world.club(it).reputation }
        val margin = max(3, standings.size * 3 / 10)
        for ((pos, id) in standings.withIndex()) {
            val m = world.manager(world.club(id)) ?: continue
            val exp = expected.indexOf(id).let { if (it < 0) pos else it }
            val diff = pos - exp
            if (m.isUser) { game.career.seasonReview(id, pos, exp, standings.size); continue }
            m.reputation = (m.reputation - diff / 2 + (if (pos == 0) 4 else 0)).coerceIn(1, 100)
            if (diff > margin && rng.nextDouble() < 0.6) { dismiss(m, compensation = true); sacked++ }
            else if (rng.nextDouble() < 0.5) m.experience = minOf(20, m.experience + 1)
        }
    }

    // ---------- Kontrakty i przełom roku ----------

    /** Kontrakty sztabu kończące się dzisiaj: AI przedłuża 75%, menedżera tylko przy dobrych wynikach. */
    fun processExpiries(today: LocalDate, rng: Random) {
        for (s in world.staff.filter { it.contract?.expires == today }) {
            val club = world.club(s.clubId)
            if (s.isUser) {
                game.career.contractEnded()
                game.leaveClub()
                continue
            }
            if (club.id == game.userClubId) {
                game.inbox.post(today, MessageType.STAFF, "${s.name} odchodzi: kontrakt wygasł")
                dismiss(s, compensation = false)
                continue
            }
            if (rng.nextDouble() < 0.75 && s.age < 70) {
                val cal = world.countries.getValue(club.countryCode).calendar
                s.contract = Contract(Economy.staffWage(s, club), Economy.expiry(today.plusDays(1), 1 + rng.nextInt(3), cal), s.contract!!.role)
            } else dismiss(s, compensation = false)
        }
    }

    /**
     * 1 lipca: starzenie (od 60 lat atrybuty spadają o ok. 1 punkt na 5–8 lat, doświadczenie nie maleje),
     * emerytury (od 65 lat; menedżer gracza dopiero po 85), uzupełnienie brakującego sztabu w klubach AI.
     */
    fun rollover(rng: Random) {
        for (s in world.staff.toList()) {
            s.age++
            if (s.age >= 60) {
                for (i in s.attrs.indices) if (rng.nextDouble() < 1 / 6.5) s.attrs[i] = max(1, s.attrs[i] - 1)
                for (i in s.areas.indices) if (rng.nextDouble() < 1 / 6.5) s.areas[i] = max(1, s.areas[i] - 1)
            }
            if (s.isUser) continue
            val chance = when {
                s.age < 65 -> 0.0
                s.age < 80 -> 0.08 + 0.04 * (s.age - 65)
                else -> 0.9
            }
            if (rng.nextDouble() < chance) {
                dismiss(s, compensation = false)
                world.removeStaff(s.id)
                retired++
            }
        }
        pool = world.staff.filter { it.clubId < 0 && !it.isUser && it.nationalTeam == null }.toMutableList()
        for (club in world.clubs.sortedByDescending { it.reputation }) {
            if (club.id == game.userClubId) continue
            for (role in StaffRole.entries) {
                while (world.staffOf(club).count { it.role == role } < role.target(club.reputation)) fillRole(club, role, rng)
            }
        }
        pool = null
    }

    /**
     * Obsada roli przez AI: najlepszy bezrobotny z odpowiednią licencją i reputacją pasującą do klubu
     * (menedżer: asystent awansuje, gdy nie ma nikogo), w ostateczności nowa osoba z generatora.
     */
    fun fillRole(club: Club, role: StaffRole, rng: Random) {
        val level = world.league(club).level
        val required = if (role == StaffRole.MANAGER) Licence.requiredFor(level) else gen.licenceFor(role, level)
        val minLicence = Licence.entries[max(0, required.ordinal - 1)]
        val q = gen.qualityFor(club.reputation)
        val candidates = (pool ?: world.staff.filter { it.clubId < 0 && it.nationalTeam == null && !it.isUser }).filter {
            it.clubId < 0 && !it.isUser && it.licence >= minLicence && it.reputation in (club.reputation - 30)..(club.reputation + 10) &&
                (it.role == role || (role == StaffRole.MANAGER && it.role == StaffRole.ASSISTANT && it.licence >= required) ||
                    (role == StaffRole.ASSISTANT && it.role == StaffRole.MANAGER) || (role == StaffRole.COACH && it.role == StaffRole.YOUTH_COACH))
        }
        var pick = candidates.maxByOrNull { it.rating() + it.reputation / 20.0 + (if (it.licence >= required) 2 else 0) }
        if (pick == null && role == StaffRole.MANAGER) {
            pick = world.staffOf(club).firstOrNull { it.role == StaffRole.ASSISTANT && it.licence >= minLicence }
            if (pick != null) dismiss(pick, compensation = false)
        }
        pool?.remove(pick)
        val s = pick ?: run {
            val nat = if (rng.nextDouble() < 0.85) club.countryCode else world.countries.keys.random(rng)
            gen.create(world, role, q, nat, gen.licenceFor(role, level))
        }
        s.role = role
        val cal = world.countries.getValue(club.countryCode).calendar
        gen.hire(world, s, club, Economy.staffWage(s, club), Economy.expiry(game.date, 1 + rng.nextInt(3), cal))
        gen.updateCoaching(world, club)
        hired++
    }

    // ---------- Wpływ sztabu na trening i zdrowie ----------

    /** Umiejętność trenerska klubu w każdym obszarze (najlepszy trener danego obszaru; bramkarze: trener bramkarzy). */
    fun coachSkills(club: Club): IntArray {
        val staff = world.staffOf(club)
        val coaches = staff.filter { it.role == StaffRole.COACH || it.role == StaffRole.ASSISTANT || it.role == StaffRole.MANAGER }
        return IntArray(TrainingArea.entries.size) { i ->
            val area = TrainingArea.entries[i]
            var best = coaches.maxOfOrNull { it.areas[i] } ?: club.coaching
            if (area == TrainingArea.GOALKEEPING) staff.filter { it.role == StaffRole.GK_COACH }.maxOfOrNull { it[StaffAttr.GOALKEEPING] }?.let { best = max(best, it) }
            if (area == TrainingArea.FITNESS || area == TrainingArea.PACE) staff.filter { it.role == StaffRole.FITNESS_COACH }.maxOfOrNull { it[StaffAttr.FITNESS] }?.let { best = max(best, it) }
            best
        }
    }

    fun youthCoaching(club: Club): Int =
        world.staffOf(club).filter { it.role == StaffRole.YOUTH_COACH || it.role == StaffRole.YOUTH_HEAD }.maxOfOrNull { it[StaffAttr.YOUTH] } ?: 6

    fun medicine(club: Club): Int =
        world.staffOf(club).filter { it.role == StaffRole.PHYSIO || it.role == StaffRole.FITNESS_COACH }.maxOfOrNull { it[StaffAttr.MEDICINE] } ?: 4

    fun fitness(club: Club): Int =
        world.staffOf(club).filter { it.role == StaffRole.FITNESS_COACH }.maxOfOrNull { it[StaffAttr.FITNESS] } ?: 6

    companion object {
        /** Bezrobotny trener lub menedżer znika po 1,5 sezonu bez pracy. */
        const val UNEMPLOYED_WEEKS = 78
        const val MIN_POOL = 30
        const val MIN_POOL_HOME = 4
    }
}
