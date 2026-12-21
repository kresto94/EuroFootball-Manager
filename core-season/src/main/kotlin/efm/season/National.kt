package efm.season

import efm.model.Licence
import efm.model.Line
import efm.model.Player
import efm.model.Position
import efm.model.PositionRating
import efm.model.Staff
import efm.model.StaffRole
import efm.model.StaffAttr
import efm.sim.Formation
import efm.sim.MatchEngine
import efm.sim.MatchResult
import efm.sim.SimMode
import efm.sim.SquadSelector
import efm.sim.TeamSheet
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random

/** Rozgrywki reprezentacji (GDD: Reprezentacje). */
enum class NtComp(val label: String) {
    FRIENDLY("Mecz towarzyski"),
    NATIONS("Liga Federacji"),
    NATIONS_FINALS("Turniej finałowy Ligi Federacji"),
    QUALIFIERS("Eliminacje Mistrzostw Europy"),
    EURO("Mistrzostwa Europy"),
}

/** Uraz od tylu dni wyklucza z reszty okna reprezentacyjnego i powoduje dowołanie. */
private const val REPLACE_INJURY_DAYS = 7

class NationalTeam(val code: String, var elo: Double) {
    /** Selekcjoner (id sztabu); −1 = wakat. */
    var managerId = -1
    var vacantSince: LocalDate? = null
    /** Aktualne powołania (id zawodników). */
    val callups = ArrayList<Int>()
    /** Dywizja Ligi Federacji: 0 = A, 1 = B, 2 = C; −1 = poza rozgrywkami. */
    var division = -1
    var played = 0
    var won = 0
    var drawn = 0
    var lost = 0
}

class NationalFixture(
    val id: Int,
    val date: LocalDate,
    val home: String,
    val away: String,
    val comp: NtComp,
    val stage: String,
    val group: Int = -1,
    /** Mecz pucharowy: przy remisie rzuty karne. */
    val knockout: Boolean = false,
) {
    var homeGoals = -1
    var awayGoals = -1
    var winner: String? = null
    val played: Boolean get() = homeGoals >= 0
    fun involves(code: String) = home == code || away == code
    override fun toString() = "$date ${comp.label} $stage: $home ${if (played) "$homeGoals:$awayGoals" else "–"} $away"
}

/** Grupa (Liga Federacji, eliminacje, faza grupowa ME). Wiersz tabeli: mecze, punkty, gole zdobyte, stracone. */
class NtGroup(val name: String, val teams: List<String>) {
    val table = LinkedHashMap<String, IntArray>().apply { teams.forEach { put(it, IntArray(4)) } }

    fun record(home: String, away: String, hg: Int, ag: Int) {
        val h = table.getValue(home)
        val a = table.getValue(away)
        h[0]++; a[0]++
        h[2] += hg; h[3] += ag; a[2] += ag; a[3] += hg
        when {
            hg > ag -> h[1] += 3
            hg < ag -> a[1] += 3
            else -> { h[1]++; a[1]++ }
        }
    }

    fun standings(elo: (String) -> Double): List<String> = teams.sortedWith(
        compareByDescending<String> { table.getValue(it)[1] }
            .thenByDescending { table.getValue(it)[2] - table.getValue(it)[3] }
            .thenByDescending { table.getValue(it)[2] }
            .thenByDescending { elo(it) },
    )
}

class NationalResult(val year: Int, val comp: NtComp, val winner: String, val runnerUp: String?)

/**
 * Terminy reprezentacyjne: 5 okien w roku (marzec, czerwiec, wrzesień, październik, listopad), mecze w czwartek i niedzielę.
 * Sobota pomiędzy to przerwa w dwóch najwyższych ligach. Mistrzostwa Europy co 4 lata (2028, 2032…) od 14 czerwca.
 */
object NationalCalendar {
    private val starts = listOf(3 to 19, 6 to 4, 9 to 3, 10 to 8, 11 to 12)

    fun windows(year: Int): List<Pair<LocalDate, LocalDate>> = starts.map { (m, d) ->
        val t = LocalDate.of(year, m, d).with(TemporalAdjusters.nextOrSame(DayOfWeek.THURSDAY))
        t to t.plusDays(3)
    }

    fun isEuroYear(year: Int) = year % 4 == 0

    /** Dni bez meczów ligowych na dwóch najwyższych poziomach: soboty okien, a w roku ME także czas turnieju. */
    fun leagueBlocked(d: LocalDate): Boolean {
        if (windows(d.year).any { d == it.first.plusDays(2) }) return true
        return isEuroYear(d.year) && !d.isBefore(LocalDate.of(d.year, 6, 12)) && !d.isAfter(LocalDate.of(d.year, 7, 10))
    }

    fun euroGroupDays(year: Int) = listOf(LocalDate.of(year, 6, 14), LocalDate.of(year, 6, 18), LocalDate.of(year, 6, 22))
    fun euroKnockoutDays(year: Int) = listOf(LocalDate.of(year, 6, 27), LocalDate.of(year, 7, 1), LocalDate.of(year, 7, 5), LocalDate.of(year, 7, 9))
}

/**
 * Reprezentacje 49 krajów (GDD: Reprezentacje): ranking Elo, powołania z całego świata gry, Liga Federacji (dywizje A–C,
 * awanse i spadki, turniej finałowy dywizji A), eliminacje i turniej finałowy Mistrzostw Europy (24 drużyny), mecze
 * towarzyskie, selekcjonerzy AI i selekcjoner gracza z federacją w roli zarządu.
 *
 * Cykl 4-letni (E = rok ME): E – ME i Liga Federacji; E+1 – turniej finałowy Ligi Federacji, towarzyskie;
 * E+2 – Liga Federacji; E+3 – eliminacje ME (10 kolejek). Mecze liczy silnik meczowy (mecz gracza w trybie pełnym).
 */
class National(private val game: Game, private val engine: MatchEngine, private val russiaInEurope: Boolean) {
    private val world get() = game.world
    val teams = LinkedHashMap<String, NationalTeam>()
    val fixtures = ArrayList<NationalFixture>()
    val history = ArrayList<NationalResult>()
    var nationsGroups: List<NtGroup> = emptyList()
        private set
    private var nationsWithFinals = false
    var qualifierGroups: List<NtGroup> = emptyList()
        private set
    var euroGroups: List<NtGroup> = emptyList()
        private set
    var euroHost: String? = null
        private set
    val euroQualified = ArrayList<String>()
    private var seq = 0
    private var plannedYear = 0

    /** Selekcjoner gracza: zaufanie federacji 0–100 i cel. */
    var federationConfidence = 60.0
        private set
    var federationObjective = ""
        private set
    /** Powołania gracza na najbliższe okno; null = asystent wybiera sam. */
    var userCallups: List<Int>? = null
    /** Mecz reprezentacji gracza liczony na żywo przez interfejs (jak [Game.userMatchHandler]). */
    @Transient var userMatchHandler: ((NationalFixture, TeamSheet, TeamSheet, Long) -> MatchResult)? = null

    val userTeam: String? get() = game.userManager?.nationalTeam

    /** Kraje wykluczone z rozgrywek (przełącznik nowej gry, jak w pucharach klubowych). */
    fun banned(code: String) = !russiaInEurope && (code == "RUS" || code == "BLR")

    fun ranking(): List<NationalTeam> = teams.values.sortedByDescending { it.elo }
    fun rank(code: String): Int = ranking().indexOfFirst { it.code == code } + 1
    fun team(code: String) = teams.getValue(code)
    fun manager(code: String): Staff? = world.staff.firstOrNull { it.nationalTeam == code }

    // ---------- Start ----------

    fun initialize(today: LocalDate, rng: Random) {
        val gen = game.lifecycle.staffGen
        for (c in world.countries.values) {
            val t = NationalTeam(c.code, 1000.0 + (c.strength - 50) * 12 + rng.nextDouble(-20.0, 20.0))
            teams[c.code] = t
            val m = gen.create(world, StaffRole.MANAGER, gen.qualityFor((c.strength * 1.1).roundToInt().coerceAtMost(100)), c.code, Licence.PRO, 45 + rng.nextInt(20))
            m.nationalTeam = c.code
            m.reputation = (c.strength + rng.nextInt(-5, 6)).coerceIn(10, 100)
            t.managerId = m.id
        }
        assignDivisions()
        planYear(today.year, today, rng)
    }

    private fun competitors() = ranking().filter { !banned(it.code) }

    private fun assignDivisions() {
        val list = competitors()
        list.forEachIndexed { i, t -> t.division = minOf(2, i / 16) }
    }

    // ---------- Plan roku ----------

    /** Terminarz roku kalendarzowego (wywoływany 1 stycznia i przy starcie gry dla pozostałej części roku). */
    private fun planYear(year: Int, from: LocalDate, rng: Random) {
        plannedYear = year
        val windows = NationalCalendar.windows(year).filter { !it.first.isBefore(from) }
        val autumn = windows.filter { it.first.monthValue >= 9 }
        when (year % 4) {
            0 -> { // ME + Liga Federacji z turniejem finałowym
                if (!LocalDate.of(year, 6, 14).isBefore(from)) scheduleEuroGroups(year, rng)
                if (autumn.size == 3) drawNations(autumn, withFinals = true, rng)
            }
            2 -> if (autumn.size == 3) drawNations(autumn, withFinals = false, rng)
            3 -> {
                if (euroHost == null) euroHost = competitors().filter { world.countries.getValue(it.code).strength >= 60 }.randomOrNull(rng)?.code
                if (windows.size == 5) drawQualifiers(windows, rng)
            }
        }
    }

    private fun matchdays(windows: List<Pair<LocalDate, LocalDate>>) = windows.flatMap { listOf(it.first, it.second) }

    private fun schedule(groups: List<NtGroup>, days: List<LocalDate>, comp: NtComp, rng: Random) {
        for ((gi, g) in groups.withIndex()) {
            val idx = g.teams.indices.toList()
            val rounds = RoundRobin.doubleRoundRobin(idx, rng)
            for ((r, pairs) in rounds.withIndex()) {
                if (r >= days.size) break
                for ((h, a) in pairs) fixtures += NationalFixture(seq++, days[r], g.teams[h], g.teams[a], comp, "grupa ${g.name}, kolejka ${r + 1}", gi)
            }
        }
    }

    private fun drawNations(autumn: List<Pair<LocalDate, LocalDate>>, withFinals: Boolean, rng: Random) {
        nationsWithFinals = withFinals
        val groups = ArrayList<NtGroup>()
        for (div in 0..2) {
            val members = competitors().filter { it.division == div }.map { it.code }
            val n = (members.size + 3) / 4
            if (n == 0) continue
            val buckets = List(n) { ArrayList<String>() }
            // Koszyki według rankingu, losowanie wężykiem z przetasowaniem w koszyku.
            members.chunked(n).forEach { pot -> pot.shuffled(rng).forEachIndexed { i, c -> buckets[i] += c } }
            buckets.forEachIndexed { i, b -> groups += NtGroup("${"ABC"[div]}${i + 1}", b) }
        }
        nationsGroups = groups
        schedule(groups, matchdays(autumn), NtComp.NATIONS, rng)
    }

    private fun drawQualifiers(windows: List<Pair<LocalDate, LocalDate>>, rng: Random) {
        val host = euroHost
        val list = competitors().map { it.code }.filter { it != host }
        if (list.size < 2) return
        val g = (list.size + 5) / 6
        val buckets = List(g) { ArrayList<String>() }
        list.chunked(g).forEach { pot -> pot.shuffled(rng).forEachIndexed { i, c -> buckets[i] += c } }
        qualifierGroups = buckets.mapIndexed { i, b -> NtGroup("${'A' + i}", b) }
        schedule(qualifierGroups, matchdays(windows), NtComp.QUALIFIERS, rng)
    }

    private fun scheduleEuroGroups(year: Int, rng: Random) {
        val teamsIn = euroQualified.toList()
        if (teamsIn.size < 24) return
        val sorted = teamsIn.sortedByDescending { team(it).elo }
        val buckets = List(6) { ArrayList<String>() }
        // Gospodarz rozstawiony w grupie A.
        val host = euroHost
        val pots = (listOfNotNull(host) + sorted.filter { it != host }).chunked(6)
        pots.forEachIndexed { pi, pot -> (if (pi == 0 && host != null) listOf(pot[0]) + pot.drop(1).shuffled(rng) else pot.shuffled(rng)).forEachIndexed { i, c -> buckets[i] += c } }
        euroGroups = buckets.mapIndexed { i, b -> NtGroup("${'A' + i}", b) }
        val days = NationalCalendar.euroGroupDays(year)
        for ((gi, gr) in euroGroups.withIndex()) {
            val t = gr.teams
            val rounds = listOf(listOf(t[0] to t[1], t[2] to t[3]), listOf(t[0] to t[2], t[3] to t[1]), listOf(t[3] to t[0], t[1] to t[2]))
            rounds.forEachIndexed { r, pairs -> pairs.forEach { (h, a) -> fixtures += NationalFixture(seq++, days[r], h, a, NtComp.EURO, "grupa ${gr.name}, kolejka ${r + 1}", gi) } }
        }
    }

    // ---------- Dzień ----------

    fun fixturesOn(d: LocalDate) = fixtures.filter { it.date == d && !it.played }

    fun userFixtureOn(d: LocalDate): NationalFixture? {
        val u = userTeam ?: return null
        return fixtures.firstOrNull { it.date == d && !it.played && it.involves(u) }
    }

    fun day(today: LocalDate, rng: Random) {
        if (today.dayOfYear == 1 && plannedYear < today.year) planYear(today.year, today, rng)
        // Powołania: poniedziałek przed oknem (31 maja przed ME), wtedy też mecze towarzyskie dla wolnych drużyn.
        val window = NationalCalendar.windows(today.year).firstOrNull { today == it.first.minusDays(3) }
        if (window != null) {
            friendlies(window, rng)
            callUps(today, size = 23)
        }
        if (NationalCalendar.isEuroYear(today.year) && today == LocalDate.of(today.year, 6, 8)) callUps(today, size = 26, euroOnly = true)
        val todays = fixturesOn(today)
        for (f in todays) play(f, rng)
        if (todays.isNotEmpty()) afterMatches(today, rng)
        if (today.dayOfWeek == DayOfWeek.SUNDAY) fillVacancies(today, rng)
    }

    private fun friendlies(window: Pair<LocalDate, LocalDate>, rng: Random) {
        val euroYear = NationalCalendar.isEuroYear(window.first.year) && window.first.monthValue == 6
        for (d in listOf(window.first, window.second)) {
            val busy = fixtures.filter { it.date == d }.flatMap { listOf(it.home, it.away) }.toSet()
            val free = teams.values.filter { it.code !in busy && !(euroYear && d == window.second && it.code in euroQualified) }
                .map { it.code to it.elo + rng.nextDouble(-120.0, 120.0) }.sortedByDescending { it.second }.map { it.first }
            val (ban, ok) = free.partition { banned(it) }
            for (list in listOf(ok, ban)) list.chunked(2).filter { it.size == 2 }.forEach { (a, b) ->
                val (h, aw) = if (rng.nextBoolean()) a to b else b to a
                fixtures += NationalFixture(seq++, d, h, aw, NtComp.FRIENDLY, "mecz towarzyski")
            }
        }
    }

    // ---------- Powołania ----------

    private fun nationals(): Map<String, List<Player>> = world.players.filter { !it.retired && it.age >= 17 }.groupBy { it.nationality }

    /** Kadra na okno: 3 bramkarzy i najlepsi z pola (co najmniej 7 obrońców, 7 pomocników, 3 napastników). */
    fun suggestedSquad(pool: List<Player>, size: Int): List<Player> {
        val fit = pool.filter { it.injuryDays < 7 }.sortedByDescending { it.ca }
        val gk = fit.filter { it.mainPosition == Position.GK }.take(3)
        val out = fit.filter { it.mainPosition != Position.GK }
        val chosen = LinkedHashSet<Player>(gk)
        for ((line, min) in listOf(Line.DEF to 7, Line.MID to 7, Line.ATT to 3)) out.filter { it.mainPosition.line == line }.take(min).forEach { chosen += it }
        for (p in out) { if (chosen.size >= size) break; chosen += p }
        return chosen.toList()
    }

    private fun callUps(today: LocalDate, size: Int, euroOnly: Boolean = false) {
        if (!euroOnly) { _spared = null; _spareAsked = null; _clubRequests = null; _ignored = null; _assistantSubs = null }
        val byNation = nationals()
        for (t in teams.values) {
            if (euroOnly && t.code !in euroQualified) continue
            val previous = t.callups.toHashSet()
            t.callups.clear()
            val pool = byNation[t.code].orEmpty()
            val mine = if (t.code == userTeam) userCallups?.mapNotNull { world.playerOrNull(it) }?.filter { it.nationality == t.code && !it.retired } else null
            t.callups += (mine?.takeIf { it.size >= 18 } ?: suggestedSquad(pool, size)).map { it.id }
            moraleAfterCallUps(previous, t.callups)
            if (t.code == userTeam) {
                if (mine != null && mine.size >= 18) _lastUserCallups = ArrayList(t.callups)
                userCallups = null
                game.inbox.post(today, MessageType.NATIONAL, "Powołania: ${t.callups.size} zawodników",
                    t.callups.mapNotNull { world.playerOrNull(it) }.joinToString { "${it.name} (${it.mainPosition})" })
                clubRequests(t, today)
            }
            // Zawodnicy klubu gracza powołani do kadr – informacja dla menedżera klubu.
            val user = game.userClubId
            if (user != null) {
                val ours = t.callups.mapNotNull { world.playerOrNull(it) }.filter { it.clubId == user }
                if (ours.isNotEmpty()) game.inbox.post(today, MessageType.NATIONAL, "Powołania do reprezentacji ${world.countries.getValue(t.code).name}",
                    ours.joinToString { it.name })
            }
        }
    }

    /**
     * Powołanie podnosi morale (debiutantowi bardziej), pominięcie ambitnego reprezentanta je obniża.
     * Efekt wygasa w kilka tygodni, bo morale co tydzień wraca do wartości docelowej.
     */
    private fun moraleAfterCallUps(previous: Set<Int>, now: List<Int>) {
        val called = now.toHashSet()
        for (id in now) {
            val p = world.playerOrNull(id) ?: continue
            p.morale = (p.morale + if (p.caps == 0) 0.6 else 0.3).coerceAtMost(7.0)
        }
        for (id in previous) {
            if (id in called) continue
            val p = world.playerOrNull(id) ?: continue
            if (p.retired || p.injuryDays > 0) continue
            p.morale = (p.morale - 0.15 * p[efm.model.Hidden.AMBITION] / 10.0).coerceAtLeast(1.0)
        }
    }

    /**
     * Kluby AI reagują na powołania gracza-selekcjonera: o zmęczonego (kondycja < 80%), weterana (33+) albo zawodnika
     * po niedawnym urazie klub prosi, by nie grał po 60 minut. Prośba zignorowana = skarga do federacji (−1 zaufania).
     */
    private fun clubRequests(t: NationalTeam, today: LocalDate) {
        val rng = Random(world.seed * 31L + today.toEpochDay())
        for (p in t.callups.mapNotNull { world.playerOrNull(it) }) {
            if (p.clubId < 0 || p.clubId == game.userClubId) continue
            val reason = when {
                p.condition < 0.8 -> "zmęczony (kondycja ${(p.condition * 100).roundToInt()}%)"
                p.age >= 33 -> "${p.age} lat, klub chce go oszczędzać"
                p.injuryDays > 0 -> "jeszcze leczy uraz"
                else -> continue
            }
            if (rng.nextDouble() > 0.6) continue
            val map = _clubRequests ?: HashMap<Int, Int>().also { _clubRequests = it }
            map[p.id] = p.clubId
            game.inbox.post(today, MessageType.NATIONAL, "${world.club(p.clubId).name} prosi o oszczędzanie: ${p.name}",
                "Powód: $reason. Klub prosi, by zawodnik nie grał po 60 minut w tym oknie. Zignorowanie prośby to skarga do federacji.")
        }
    }

    /** Po meczu kadry gracza: zawodnik z prośbą klubu, który grał 60+ minut, wywołuje skargę (raz na okno). */
    private fun checkClubRequests(lines: List<efm.sim.PlayerRating>) {
        val req = _clubRequests ?: return
        for (pr in lines) {
            val clubId = req[pr.playerId] ?: continue
            if (pr.minutes < 60) continue
            val ign = _ignored ?: HashSet<Int>().also { _ignored = it }
            if (!ign.add(pr.playerId)) continue
            val p = world.playerOrNull(pr.playerId) ?: continue
            federation(-1.0, "${world.club(clubId).name} skarży się do federacji: ${p.name} zagrał ${pr.minutes} min mimo prośby klubu")
        }
    }

    /**
     * Prośba klubu gracza do selekcjonera AI o oszczędzanie powołanego zawodnika (raz na zawodnika w oknie).
     * Zgoda częstsza przed meczem towarzyskim, przy zmęczeniu i u menedżera z wyższą reputacją; po zgodzie zawodnik siedzi na ławce.
     */
    fun askToSpare(playerId: Int): String {
        val p = world.playerOrNull(playerId) ?: return "Nie ma takiego zawodnika."
        if (p.clubId != game.userClubId) return "To nie jest zawodnik twojego klubu."
        val t = teams[p.nationality]
        if (t == null || playerId !in t.callups) return "${p.name} nie jest powołany do reprezentacji."
        if (t.code == userTeam) return "To twoja reprezentacja – decydujesz sam."
        if (playerId in spared) return "Selekcjoner już się zgodził."
        val asked = _spareAsked ?: HashSet<Int>().also { _spareAsked = it }
        if (!asked.add(playerId)) return "Już prosiłeś w tym oknie."
        val next = fixtures.filter { !it.played && it.involves(t.code) && !it.date.isBefore(game.date) }.minByOrNull { it.date }
        val rep = game.career.rep(world.club(p.clubId).countryCode)
        val chance = (0.25 + (if (next?.comp == NtComp.FRIENDLY) 0.3 else 0.0) + (if (p.condition < 0.8) 0.2 else 0.0) + rep / 400.0)
            .coerceIn(0.05, 0.9)
        val ok = Random(world.seed * 17L + playerId * 3L + game.date.toEpochDay()).nextDouble() < chance
        val coach = manager(t.code)?.name ?: "Selekcjoner"
        return if (ok) {
            (_spared ?: HashSet<Int>().also { _spared = it }) += playerId
            "$coach się zgadza: ${p.name} zacznie na ławce."
        } else "$coach odmawia: ${p.name} jest mu potrzebny."
    }

    /**
     * Zmiana w kadrze gracza w trakcie okna: można wymienić kontuzjowanego albo dowołanego przez asystenta
     * na zdrowego rodaka spoza kadry.
     */
    fun userReplace(outId: Int, inId: Int): String? {
        val code = userTeam ?: return "Nie prowadzisz reprezentacji."
        val t = team(code)
        if (outId !in t.callups) return "Tego zawodnika nie ma w kadrze."
        val out = world.player(outId)
        if (out.injuryDays == 0 && outId !in assistantSubs) return "Wymienić można tylko kontuzjowanego albo dowołanego przez asystenta."
        val sub = world.playerOrNull(inId) ?: return "Nie ma takiego zawodnika."
        if (sub.nationality != code || sub.retired || sub.age < 17) return "${sub.name} nie może grać w tej reprezentacji."
        if (inId in t.callups) return "${sub.name} już jest w kadrze."
        if (sub.injuryDays > 0) return "${sub.name} jest kontuzjowany."
        t.callups.remove(outId)
        t.callups += inId
        _assistantSubs?.remove(outId)
        if (out.injuryDays == 0) out.morale = (out.morale - 0.2).coerceAtLeast(1.0)
        sub.morale = (sub.morale + if (sub.caps == 0) 0.6 else 0.3).coerceAtMost(7.0)
        userLineup = userLineup?.map { if (it == outId) inId else it }
        userBench = userBench?.filter { it != outId }
        return null
    }

    /**
     * Dowołanie: zawodnik z urazem wykluczającym go z reszty okna wypada z kadry, a na jego miejsce
     * przychodzi najlepszy zdrowy rodak z tej samej formacji (w kadrze gracza dowołuje asystent).
     */
    internal fun replaceInjured(p: Player, date: LocalDate) {
        val t = teams[p.nationality] ?: return
        if (!t.callups.remove(p.id)) return
        val called = t.callups.toHashSet()
        val sub = world.players.asSequence()
            .filter { it.nationality == t.code && !it.retired && it.age >= 17 && it.injuryDays == 0 && it.id !in called &&
                it.mainPosition.line == p.mainPosition.line }
            .maxByOrNull { it.ca } ?: return
        t.callups += sub.id
        if (t.code == userTeam) {
            (_assistantSubs ?: HashSet<Int>().also { _assistantSubs = it }) += sub.id
            game.inbox.post(date, MessageType.NATIONAL, "Dowołanie: ${sub.name} za ${p.name}",
                "${p.name} ma uraz na ${p.injuryDays} dni. Asystent dowołał ${sub.name} (${sub.mainPosition.label}, ${sub.ca}). " +
                    "Możesz go zamienić w zakładce Rozgrywki → Reprezentacje.")
        }
        else if (sub.clubId >= 0 && sub.clubId == game.userClubId) game.inbox.post(date, MessageType.NATIONAL,
            "${sub.name} dowołany do reprezentacji ${world.countries.getValue(t.code).name}", "Za kontuzjowanego ${p.name}.")
    }

    // ---------- Selekcjoner gracza: powołania, skład, odprawy ----------

    // ---------- Reakcje klubów i prośby o oszczędzanie (pola nullowalne: zapisy sprzed tej zmiany) ----------

    /** Zawodnicy, których selekcjoner AI zgodził się oszczędzać w bieżącym oknie (na prośbę klubu gracza): tylko ławka. */
    private var _spared: HashSet<Int>? = null
    /** Zawodnicy, o których klub gracza już prosił w bieżącym oknie. */
    private var _spareAsked: HashSet<Int>? = null
    /** Prośby klubów AI do selekcjonera-gracza: zawodnik → klub (bieżące okno). */
    private var _clubRequests: HashMap<Int, Int>? = null
    /** Prośby, które gracz zignorował (zawodnik grał co najmniej 60 minut): skarga już złożona. */
    private var _ignored: HashSet<Int>? = null
    /** Zawodnicy dowołani przez asystenta w bieżącym oknie (gracz może ich zamienić). */
    private var _assistantSubs: HashSet<Int>? = null

    val spared: Set<Int> get() = _spared.orEmpty()
    val clubRequests: Map<Int, Int> get() = _clubRequests.orEmpty()
    val assistantSubs: Set<Int> get() = _assistantSubs.orEmpty()

    /** Ostatnie powołania gracza: podpowiedź na kolejne okno. Pole nullowalne: zapisy sprzed etapu 4. */
    private var _lastUserCallups: ArrayList<Int>? = null
    private var _userFormation: Formation? = null
    /** Ustawienie reprezentacji gracza, zapamiętywane między meczami. */
    var userFormation: Formation
        get() = _userFormation ?: Game.FORMATION
        set(v) { _userFormation = v }
    private var _userInstructions: efm.sim.TeamInstructions? = null
    /** Nastawienie i pressing reprezentacji gracza (zapisy sprzed tej zmiany: domyślne). */
    var userInstructions: efm.sim.TeamInstructions
        get() = _userInstructions ?: efm.sim.TeamInstructions()
        set(v) { _userInstructions = v }
    /** Skład reprezentacji ustawiony przez gracza (id w kolejności slotów) i ławka; null = asystent. */
    var userLineup: List<Int>? = null
        private set
    var userBench: List<Int>? = null
        private set
    /** Skład z ekranu przedmeczowego na najbliższy mecz gracza (ustawia interfejs). */
    @Transient var userSheet: TeamSheet? = null
    @Transient private var prematchTalkFactor: Double? = null
    @Transient var prematchTalkReaction: String? = null
        private set

    /** Liczba powołań, jeśli w dniu [d] gracz ma wysłać powołania (poniedziałek przed oknem, 8 czerwca przed ME). */
    fun callUpSizeOn(d: LocalDate): Int? {
        val u = userTeam ?: return null
        if (NationalCalendar.windows(d.year).any { d == it.first.minusDays(3) }) return 23
        if (NationalCalendar.isEuroYear(d.year) && d == LocalDate.of(d.year, 6, 8) && u in euroQualified) return 26
        return null
    }

    /** Kandydaci do powołania: zawodnicy z obywatelstwem kraju, od najlepszych (najwyżej [limit]). */
    fun callUpCandidates(code: String, limit: Int = 250): List<Player> =
        world.players.filter { it.nationality == code && !it.retired && it.age >= 17 }.sortedByDescending { it.ca }.take(limit)

    /** Propozycja kadry na okno: poprzednie powołania gracza (zdolni do gry), dopełnione przez asystenta. */
    fun proposedCallUps(code: String, size: Int): List<Player> {
        val pool = world.players.filter { it.nationality == code && !it.retired && it.age >= 17 }
        val suggested = suggestedSquad(pool, size)
        val last = _lastUserCallups?.mapNotNull { world.playerOrNull(it) }?.filter { it.nationality == code && !it.retired && it.injuryDays < 7 }
            ?.take(size) ?: return suggested
        if (last.size < 18) return suggested
        val gk = last.count { it.mainPosition == Position.GK }
        val out = LinkedHashSet(last)
        if (gk < 3) suggested.filter { it.mainPosition == Position.GK && it !in out }.take(3 - gk).forEach { if (out.size < size) out += it }
        for (p in suggested) { if (out.size >= size) break; out += p }
        return out.toList()
    }

    /** Powołania gracza na najbliższe okno. Zwraca błąd albo null, gdy kadra jest poprawna. */
    fun setUserCallUps(ids: List<Int>, size: Int): String? {
        val code = userTeam ?: return "Nie prowadzisz reprezentacji"
        val ps = ids.distinct().mapNotNull { world.playerOrNull(it) }.filter { it.nationality == code && !it.retired }
        if (ps.size < 18) return "Powołaj co najmniej 18 zawodników (jest ${ps.size})"
        if (ps.size > size) return "Najwyżej $size zawodników (jest ${ps.size})"
        if (ps.count { it.mainPosition == Position.GK } < 2) return "Powołaj co najmniej 2 bramkarzy"
        userCallups = ps.map { it.id }
        _lastUserCallups = ArrayList(userCallups!!)
        return null
    }

    /** Aktualna kadra reprezentacji (powołani). */
    fun squad(code: String): List<Player> = team(code).callups.mapNotNull { world.playerOrNull(it) }.filter { !it.retired }

    fun setUserLineup(eleven: List<Player>?, bench: List<Player>?) {
        userLineup = eleven?.map { it.id }
        userBench = bench?.map { it.id }
    }

    /** Proponowany skład reprezentacji gracza: zapamiętany skład (dostępni z kadry) albo wybór asystenta. */
    fun suggestedSheet(): TeamSheet = sheet(checkNotNull(userTeam) { "Gracz nie prowadzi reprezentacji" })

    private fun neutral(f: NationalFixture) = f.comp == NtComp.EURO && f.home != euroHost

    /** Odprawa przed meczem reprezentacji (jedna na mecz); sytuacja z różnicy Elo (40 pkt ≈ 1 poziom klubu). */
    fun prematchTalk(f: NationalFixture, talk: TeamTalk): String {
        prematchTalkReaction?.let { return it }
        val u = checkNotNull(userTeam)
        val opp = if (f.home == u) f.away else f.home
        val sit = TeamTalks.prematchSituation(team(u).elo / 40.0, team(opp).elo / 40.0, f.home == u && !neutral(f))
        val out = TeamTalks.evaluate(talk, sit, motivation(), effectiveness(), Random(world.seed * 6151L + f.id * 17L))
        prematchTalkFactor = out.factor
        prematchTalkReaction = "Sytuacja: ${sit.label}. ${out.reaction}"
        return prematchTalkReaction!!
    }

    fun halftimeTalk(f: NationalFixture, talk: TeamTalk, goalsFor: Int, goalsAgainst: Int): TalkOutcome {
        val sit = TeamTalks.halftimeSituation(goalsFor, goalsAgainst)
        val out = TeamTalks.evaluate(talk, sit, motivation(), effectiveness(), Random(world.seed * 92_821L + f.id * 29L + 3))
        return TalkOutcome(out.factor, "Sytuacja: ${sit.label}. ${out.reaction}")
    }

    private fun motivation(): Int = game.userManager?.get(StaffAttr.MOTIVATION) ?: 10
    /** Skuteczność selekcjonera gracza: 80% bez znajomości języka kraju reprezentacji. */
    private fun effectiveness(): Double {
        val u = userTeam ?: return 1.0
        return if (game.career.knowsLanguageOf(u)) 1.0 else 0.8
    }

    /** Wpływ selekcjonera (Taktyka, u gracza także język), jak w klubach. */
    private fun managerFactor(code: String): Double {
        val m = manager(code) ?: return 0.99
        val f = 1.0 + (m[StaffAttr.TACTICS] - 10) * 0.002
        if (code != userTeam) return f
        val eff = effectiveness()
        return 1.0 + (f - 1.0) * eff - (1.0 - eff) * 0.05
    }

    private fun cardFactor(code: String): Double = manager(code)?.let { 1.0 - (it[StaffAttr.DISCIPLINE] - 10) * 0.018 } ?: 1.0

    private fun managed(s: TeamSheet, code: String, f: NationalFixture) = TeamSheet(s.name, s.players, s.formation, s.map, s.instructions, s.bench, s.orders, s.autoManage,
        managerFactor = managerFactor(code), talkFactor = if (code == userTeam) prematchTalkFactor ?: 1.0 else 1.0, cardFactor = cardFactor(code),
        halftimeTalk = halftimeBy(code, f))

    /** Odprawa w przerwie bez gracza: selekcjoner AI, a w kadrze gracza asystent (jak w klubach: trafność 40% + 3% za Motywację). */
    private fun halftimeBy(code: String, f: NationalFixture): ((Int, Int) -> Double)? {
        val user = code == userTeam
        val m = (if (user) game.userManager else manager(code)) ?: return null
        val motivation = m[StaffAttr.MOTIVATION]
        val eff = if (user) effectiveness() else 1.0
        val seed = world.seed * 92_821L + f.id * 29L + code.hashCode()
        return { gf, ga ->
            val rng = Random(seed)
            val sit = TeamTalks.halftimeSituation(gf, ga)
            val options = TeamTalk.entries.filter { it.halftime }
            val talk = if (rng.nextDouble() < 0.4 + 0.03 * motivation) TeamTalks.bestFor(sit, options) else options.random(rng)
            TeamTalks.evaluate(talk, sit, motivation, eff, rng).factor
        }
    }

    // ---------- Mecz ----------

    private fun sheet(code: String): TeamSheet {
        val t = team(code)
        var pool = t.callups.mapNotNull { world.playerOrNull(it) }.filter { !it.retired && it.injuryDays == 0 && it.nationality == code }
        if (pool.size < 16 || pool.none { it.mainPosition == Position.GK }) {
            val extra = world.players.filter { it.nationality == code && !it.retired && it.injuryDays == 0 && it.age >= 16 && it !in pool }
                .sortedByDescending { it.ca }
            val gk = if (pool.none { it.mainPosition == Position.GK }) extra.filter { it.mainPosition == Position.GK }.take(1) else emptyList()
            pool = pool + gk + (extra - gk.toSet()).take(maxOf(0, 18 - pool.size - gk.size))
        }
        val fresh = pool.filter { it.condition >= 0.7 }
        val first = if (fresh.size >= 11 && fresh.any { it.mainPosition == Position.GK }) fresh else pool
        val name = world.countries.getValue(code).name
        if (code == userTeam) {
            val formation = userFormation
            val lineup = userLineup
            if (lineup != null) {
                // Skład gracza: zawodnik zostaje w slocie, jeśli jest w kadrze i może grać; braki uzupełnia asystent.
                val byId = pool.associateBy { it.id }
                val used = HashSet<Int>()
                val chosen = arrayOfNulls<Player>(11)
                lineup.take(11).forEachIndexed { i, id -> val p = byId[id]; if (p != null && used.add(id)) chosen[i] = p }
                for (i in 0 until 11) if (chosen[i] == null) {
                    val pos = formation.slots[i].position
                    val best = pool.filter { it.id !in used }.maxByOrNull { PositionRating.rating(it, pos) * (0.85 + 0.15 * it.condition) } ?: break
                    chosen[i] = best; used += best.id
                }
                if (chosen.all { it != null }) {
                    val eleven = chosen.map { it!! }
                    val bench = (userBench ?: emptyList()).mapNotNull { byId[it] }.filter { it.id !in used }.distinct().take(9).toMutableList()
                    if (bench.size < 9) bench += SquadSelector.bench(pool.filter { it !in bench && it.id !in used }, eleven, 9 - bench.size)
                    return TeamSheet(name, eleven, formation, instructions = userInstructions, bench = bench)
                }
            }
            val eleven = SquadSelector.bestEleven(first, formation)
            return TeamSheet(name, eleven, formation, instructions = userInstructions, bench = SquadSelector.bench(pool, eleven))
        }
        // Zawodnicy oszczędzani na prośbę klubu gracza zaczynają na ławce (o ile jest kim ich zastąpić).
        val sp = _spared
        val starters = if (sp.isNullOrEmpty()) first else first.filter { it.id !in sp }
            .takeIf { it.size >= 11 && it.any { p -> p.mainPosition == Position.GK } } ?: first
        val eleven = SquadSelector.bestEleven(starters, Game.FORMATION)
        return TeamSheet(name, eleven, Game.FORMATION, bench = SquadSelector.bench(pool, eleven))
    }

    private fun play(f: NationalFixture, rng: Random) {
        val user0 = userTeam
        val mine = userSheet?.takeIf { user0 != null && f.involves(user0) }
        val hs = managed(if (f.home == user0 && mine != null) mine else sheet(f.home), f.home, f)
        val aws = managed(if (f.away == user0 && mine != null) mine else sheet(f.away), f.away, f)
        val seed = world.seed * 999_983L + f.id * 7L + 13
        val user = userTeam
        val isUser = user != null && f.involves(user)
        val handler = userMatchHandler
        val r = when {
            isUser && handler != null -> handler(f, hs, aws, seed)
            isUser -> engine.play(hs, aws, seed, SimMode.FULL)
            else -> engine.play(hs, aws, seed, SimMode.COARSE)
        }
        f.homeGoals = r.homeGoals
        f.awayGoals = r.awayGoals
        for (pr in r.ratings) {
            val p = world.playerOrNull(pr.playerId) ?: continue
            if (pr.minutes > 0) p.caps++
            p.internationalGoals += pr.goals
            if (!pr.endCondition.isNaN()) p.condition = minOf(p.condition, pr.endCondition)
            if (pr.injuryDays > 0) {
                p.injuryDays = maxOf(p.injuryDays, pr.injuryDays)
                if (p.clubId >= 0 && p.clubId == game.userClubId) game.inbox.post(f.date, MessageType.INJURY, "${p.name}: uraz w reprezentacji, ${pr.injuryDays} dni")
                if (pr.injuryDays >= REPLACE_INJURY_DAYS) replaceInjured(p, f.date)
            }
        }
        f.winner = when {
            f.homeGoals > f.awayGoals -> f.home
            f.homeGoals < f.awayGoals -> f.away
            f.knockout -> if (rng.nextDouble() < 0.5 + (team(f.home).elo - team(f.away).elo) / 2000.0) f.home else f.away
            else -> null
        }
        updateElo(f)
        for ((code, gf, ga) in listOf(Triple(f.home, f.homeGoals, f.awayGoals), Triple(f.away, f.awayGoals, f.homeGoals))) {
            val t = team(code)
            t.played++
            when { gf > ga -> t.won++; gf < ga -> t.lost++; else -> t.drawn++ }
        }
        groupOf(f)?.record(f.home, f.away, f.homeGoals, f.awayGoals)
        if (isUser) {
            checkClubRequests(r.ratings)
            userSheet = null
            prematchTalkFactor = null
            prematchTalkReaction = null
            userResult(f)
        }
    }

    private fun groupOf(f: NationalFixture): NtGroup? = when (f.comp) {
        NtComp.NATIONS -> nationsGroups.getOrNull(f.group)
        NtComp.QUALIFIERS -> qualifierGroups.getOrNull(f.group)
        NtComp.EURO -> if (f.group >= 0) euroGroups.getOrNull(f.group) else null
        else -> null
    }

    /** Ranking Elo jak w rankingu reprezentacji (World Football Elo): waga meczu i mnożnik różnicy bramek. */
    private fun updateElo(f: NationalFixture) {
        val h = team(f.home)
        val a = team(f.away)
        val k = when (f.comp) { NtComp.FRIENDLY -> 20.0; NtComp.NATIONS -> 35.0; NtComp.QUALIFIERS -> 40.0; NtComp.NATIONS_FINALS -> 45.0; NtComp.EURO -> 55.0 }
        val diff = abs(f.homeGoals - f.awayGoals)
        val g = when { diff <= 1 -> 1.0; diff == 2 -> 1.5; else -> (11.0 + diff) / 8.0 }
        val expH = 1.0 / (1.0 + 10.0.pow((a.elo - h.elo - 60) / 400.0))
        val w = when { f.homeGoals > f.awayGoals -> 1.0; f.homeGoals < f.awayGoals -> 0.0; else -> 0.5 }
        val d = k * g * (w - expH)
        h.elo += d
        a.elo -= d
    }

    // ---------- Po meczach: rozstrzygnięcia ----------

    private fun afterMatches(today: LocalDate, rng: Random) {
        val year = today.year
        if (nationsGroups.isNotEmpty() && fixtures.none { it.comp == NtComp.NATIONS && !it.played }) finishNations(year, rng)
        if (qualifierGroups.isNotEmpty() && fixtures.none { it.comp == NtComp.QUALIFIERS && !it.played }) finishQualifiers(rng)
        if (euroGroups.isNotEmpty()) euroProgress(today, rng)
        nationsFinal()
        val finals = fixtures.filter { it.comp == NtComp.NATIONS_FINALS }
        if (finals.isNotEmpty() && finals.all { it.played }) {
            val final = finals.last()
            history += NationalResult(year, NtComp.NATIONS_FINALS, final.winner!!, if (final.winner == final.home) final.away else final.home)
            fixtures.removeAll { it.comp == NtComp.NATIONS_FINALS }
            if (final.winner == userTeam) federation(+15.0, "Wygrana Liga Federacji!")
        }
        // Stare mecze usuwamy po 2 latach (pamięć).
        fixtures.removeAll { it.played && it.date.isBefore(today.minusYears(2)) }
    }

    private fun finishNations(year: Int, rng: Random) {
        val elo = { c: String -> team(c).elo }
        val winnersA = ArrayList<String>()
        // Awans: zwycięzcy grup B i C; spadek: ostatni z grup A i B (zmiany po rozliczeniu wszystkich grup).
        val moves = ArrayList<Pair<String, Int>>()
        for (g in nationsGroups) {
            val st = g.standings(elo)
            val div = team(st.first()).division
            if (div == 0) winnersA += st.first()
            if (div > 0) moves += st.first() to div - 1
            if (div < 2 && st.size >= 4) moves += st.last() to div + 1
        }
        for ((c, d) in moves) team(c).division = d
        if (winnersA.isNotEmpty()) {
            val best = winnersA.maxBy { c -> nationsGroups.first { c in it.teams }.table.getValue(c)[1] * 100 + team(c).elo / 100 }
            if (!nationsWithFinals || winnersA.size < 4) history += NationalResult(year, NtComp.NATIONS, best, null)
            else {
                val (w1, _) = NationalCalendar.windows(year + 1)[1]
                val s = winnersA.sortedByDescending { team(it).elo }
                fixtures += NationalFixture(seq++, w1, s[0], s[3], NtComp.NATIONS_FINALS, "półfinał", knockout = true)
                fixtures += NationalFixture(seq++, w1, s[1], s[2], NtComp.NATIONS_FINALS, "półfinał", knockout = true)
            }
        }
        nationsGroups = emptyList()
    }

    /** Finał Ligi Federacji po półfinałach (niedziela okna). */
    private fun nationsFinal() {
        val semis = fixtures.filter { it.comp == NtComp.NATIONS_FINALS && it.stage == "półfinał" }
        if (semis.size == 2 && semis.all { it.played } && fixtures.none { it.comp == NtComp.NATIONS_FINALS && it.stage == "finał" }) {
            fixtures += NationalFixture(seq++, semis[0].date.plusDays(3), semis[0].winner!!, semis[1].winner!!, NtComp.NATIONS_FINALS, "finał", knockout = true)
        }
    }

    private fun finishQualifiers(rng: Random) {
        val elo = { c: String -> team(c).elo }
        euroQualified.clear()
        euroHost?.let { euroQualified += it }
        val thirds = ArrayList<Pair<String, Double>>()
        for (g in qualifierGroups) {
            val st = g.standings(elo)
            euroQualified += st.take(2)
            if (st.size >= 3) {
                val row = g.table.getValue(st[2])
                // Porównanie trzecich: punkty i bilans na mecz (grupy 5- i 6-zespołowe).
                thirds += st[2] to (row[1] * 1000.0 + (row[2] - row[3]) * 10.0 + row[2]) / row[0].coerceAtLeast(1)
            }
        }
        val slots = 24 - euroQualified.size
        euroQualified += thirds.sortedByDescending { it.second }.take(slots).map { it.first }
        for (code in teams.keys) if (code !in euroQualified && rank(code) <= 20) sackAi(code, 0.6, rng)
        userTeam?.let { u ->
            if (u in euroQualified) federation(+20.0, "Awans na Mistrzostwa Europy!")
            else if (rank(u) <= 30) federation(-45.0, "Brak awansu na Mistrzostwa Europy")
        }
        qualifierGroups = emptyList()
    }

    private fun euroProgress(today: LocalDate, rng: Random) {
        val year = today.year
        val euro = fixtures.filter { it.comp == NtComp.EURO && it.date.year == year }
        val days = NationalCalendar.euroKnockoutDays(year)
        if (euro.none { it.knockout } && euro.isNotEmpty() && euro.all { it.played }) {
            val elo = { c: String -> team(c).elo }
            val firsts = ArrayList<String>(); val seconds = ArrayList<String>(); val thirds = ArrayList<Pair<String, Int>>()
            for (g in euroGroups) {
                val st = g.standings(elo)
                firsts += st[0]; seconds += st[1]
                val r = g.table.getValue(st[2]); thirds += st[2] to (r[1] * 100 + (r[2] - r[3]) * 5 + r[2])
            }
            val bestThirds = thirds.sortedByDescending { it.second }.take(4).map { it.first }
            val seeds = firsts + seconds + bestThirds
            // 1/8: rozstawieni (zwycięzcy grup, kolejność według Elo) z najsłabszymi awansującymi.
            val order = seeds.take(6).sortedByDescending { elo(it) } + seeds.drop(6).sortedByDescending { elo(it) }
            for (i in 0 until 8) fixtures += NationalFixture(seq++, days[0], order[i], order[15 - i], NtComp.EURO, "1/8 finału", knockout = true)
            for (c in teams.keys) if (c in euroQualified && c !in seeds) eliminated(c, "faza grupowa", rng)
            return
        }
        val stages = listOf("1/8 finału", "ćwierćfinał", "półfinał", "finał")
        for ((i, st) in stages.withIndex()) {
            val round = euro.filter { it.stage == st }
            if (round.isEmpty() || !round.all { it.played }) continue
            val nextStage = stages.getOrNull(i + 1)
            for (f in round) eliminated(if (f.winner == f.home) f.away else f.home, st, rng)
            if (nextStage == null) {
                val f = round.single()
                history += NationalResult(year, NtComp.EURO, f.winner!!, if (f.winner == f.home) f.away else f.home)
                if (f.winner == userTeam) federation(+30.0, "Mistrzostwo Europy!")
                euroGroups = emptyList()
                euroQualified.clear()
                euroHost = null
            } else if (euro.none { it.stage == nextStage }) {
                val winners = round.map { it.winner!! }
                winners.chunked(2).forEach { (a, b) -> fixtures += NationalFixture(seq++, days[i + 1], a, b, NtComp.EURO, nextStage, knockout = true) }
            }
        }
    }

    /** Odpadnięcie z ME: ocena selekcjonera względem rankingu (czołowa ósemka powinna dojść do ćwierćfinału). */
    private fun eliminated(code: String, stage: String, rng: Random) {
        val r = rank(code)
        val expectedStage = when { r <= 4 -> 2; r <= 8 -> 1; r <= 16 -> 0; else -> -1 }
        val reached = when (stage) { "faza grupowa" -> -1; "1/8 finału" -> 0; "ćwierćfinał" -> 1; "półfinał" -> 2; else -> 3 }
        if (code == userTeam) {
            federation((reached - expectedStage) * 12.0, "Koniec Mistrzostw Europy: $stage")
            return
        }
        if (reached < expectedStage) sackAi(code, 0.4 + 0.2 * (expectedStage - reached), rng)
    }

    // ---------- Selekcjonerzy ----------

    private fun sackAi(code: String, chance: Double, rng: Random) {
        val m = manager(code) ?: return
        if (m.isUser || rng.nextDouble() >= chance) return
        m.nationalTeam = null
        m.weeksUnemployed = 0
        team(code).managerId = -1
        team(code).vacantSince = game.date
        game.staffMarket.ntSacked++
    }

    /** Wakat AI obsadzany po 3 tygodniach (czas na zgłoszenie się gracza): najlepszy wolny menedżer, rodak z premią. */
    private fun fillVacancies(today: LocalDate, rng: Random) {
        for (t in teams.values) {
            val since = t.vacantSince ?: continue
            if (manager(t.code) != null) { t.vacantSince = null; continue }
            if (since.plusDays(21).isAfter(today)) continue
            val strength = world.countries.getValue(t.code).strength
            val pick = world.staff.filter { it.clubId < 0 && it.nationalTeam == null && !it.isUser && it.role == StaffRole.MANAGER && it.reputation >= strength - 25 }
                .maxByOrNull { it.reputation + (if (it.nationality == t.code) 15 else 0) + it.rating() }
                ?: game.lifecycle.staffGen.create(world, StaffRole.MANAGER, game.lifecycle.staffGen.qualityFor(strength), t.code, Licence.PRO, 45 + rng.nextInt(20))
                    .also { it.reputation = strength }
            pick.nationalTeam = t.code
            t.managerId = pick.id
            t.vacantSince = null
        }
    }

    /** Wymagana reputacja na stanowisko (GDD: tabela progów). */
    fun requirement(code: String, career: ManagerCareer): Pair<Boolean, String> {
        val r = rank(code)
        val own = game.userManager?.nationality == code
        if (own && career.rep(code) >= 65) return true to "reputacja w kraju ${career.rep(code).roundToInt()} ≥ 65"
        val need = when { r <= 10 -> 80; r <= 30 -> 65; else -> 50 }
        val ok = career.repEurope >= need
        return ok to "reputacja europejska ${career.repEurope.roundToInt()} ${if (ok) "≥" else "<"} $need (miejsce w rankingu $r)"
    }

    /** Czy reprezentację można prowadzić równolegle z klubem (miejsca 31+ w rankingu). */
    fun parallelAllowed(code: String) = rank(code) >= 31

    fun vacancies(): List<String> = teams.values.filter { manager(it.code) == null }.map { it.code }

    /** Gracz obejmuje reprezentację (wcześniej sprawdzone progi). Dotychczasowy selekcjoner AI odchodzi. */
    fun appointUser(code: String, m: Staff) {
        manager(code)?.let { if (!it.isUser) { it.nationalTeam = null; it.weeksUnemployed = 0 } }
        userTeam?.let { team(it).managerId = -1; team(it).vacantSince = game.date }
        m.nationalTeam = code
        team(code).managerId = m.id
        team(code).vacantSince = null
        federationConfidence = 60.0
        val r = rank(code)
        federationObjective = when {
            r <= 4 -> "półfinał Mistrzostw Europy"
            r <= 8 -> "ćwierćfinał Mistrzostw Europy"
            r <= 20 -> "awans na Mistrzostwa Europy"
            r <= 30 -> "walka o awans na Mistrzostwa Europy"
            else -> "utrzymanie w dywizji Ligi Federacji"
        }
        game.inbox.post(game.date, MessageType.NATIONAL, "Zostajesz selekcjonerem: ${world.countries.getValue(code).name}", "Cel federacji: $federationObjective.")
    }

    fun userLeaves() {
        val code = userTeam ?: return
        val m = game.userManager ?: return
        m.nationalTeam = null
        team(code).managerId = -1
        team(code).vacantSince = game.date
    }

    private fun userResult(f: NationalFixture) {
        val u = userTeam ?: return
        val us = team(u)
        val opp = team(if (f.home == u) f.away else f.home)
        val gf = if (f.home == u) f.homeGoals else f.awayGoals
        val ga = if (f.home == u) f.awayGoals else f.homeGoals
        val exp = 1.0 / (1.0 + 10.0.pow((opp.elo - us.elo) / 400.0))
        val w = when { gf > ga -> 1.0; gf < ga -> 0.0; else -> 0.5 }
        val weight = if (f.comp == NtComp.FRIENDLY) 2.0 else 6.0
        federation(weight * (w - exp) * 2, null)
        game.career.matchResult(gf, ga, national = true)
    }

    private fun federation(d: Double, message: String?) {
        if (userTeam == null) return
        federationConfidence = (federationConfidence + d).coerceIn(0.0, 100.0)
        message?.let { game.inbox.post(game.date, MessageType.NATIONAL, it, "Zaufanie federacji: ${federationConfidence.roundToInt()}") }
        if (federationConfidence < 20) {
            game.inbox.post(game.date, MessageType.NATIONAL, "Federacja rozwiązuje z tobą umowę", "Zaufanie federacji spadło poniżej 20.")
            game.career.nationalSacked()
            userLeaves()
        }
    }

    /** Siła reprezentacji (średnie CA najlepszej jedenastki z powołań) – do raportów. */
    fun strength(code: String): Double = sheet(code).players.map { it.ca }.average()
}
