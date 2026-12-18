package efm.season

import efm.model.Attr
import efm.model.ContractTerms
import efm.model.Economy
import efm.model.Licence
import efm.model.SponsorDeal
import efm.model.Staff
import efm.model.StaffRole
import efm.model.Country
import efm.model.Hidden
import efm.model.Position
import efm.model.League
import efm.model.Player
import efm.model.SeasonCalendar
import efm.model.SimLevel
import efm.model.World
import efm.sim.Formation
import efm.sim.Injuries
import efm.sim.MatchEngine
import efm.sim.MatchResult
import efm.sim.SimMode
import efm.sim.SquadSelector
import efm.sim.TeamSheet
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.random.Random

class PlayerSeasonStats {
    var apps = 0
    var yellows = 0
    var reds = 0
    var minutes = 0
    var goals = 0
    var assists = 0
    var ratingSum = 0.0
    var rated = 0
    val averageRating: Double get() = if (rated == 0) Double.NaN else ratingSum / rated
}

/** Jeden sezon jednej ligi: terminarz, tabela i statystyki zawodników w tych rozgrywkach. */
class LeagueSeason(val leagueId: Int, val year: Int, val clubIds: List<Int>, val fixtures: List<Fixture>) {
    val table = LeagueTable(clubIds)
    val playerStats = HashMap<Int, PlayerSeasonStats>()
    val finished: Boolean get() = fixtures.all { it.played }
    val lastDate: LocalDate get() = fixtures.maxOf { it.date }
}

data class SeasonOutcome(
    val countryCode: String,
    val year: Int,
    val leagueId: Int,
    val champion: Int,
    val promoted: List<Int>,
    val relegated: List<Int>,
    val playoffWinner: Int?,
)

class WeekReport(
    val from: LocalDate,
    val matches: Map<SimLevel, Int>,
    val millis: Long,
    val seasonsEnded: List<String>,
)

/**
 * Stan rozgrywki i pętla tygodniowa (GDD: Trzy poziomy symulacji, Technologia).
 * Mecze tygodnia liczą się równolegle na wszystkich rdzeniach; każdy mecz ma własny seed,
 * więc wynik nie zależy od kolejności wątków.
 */
class Game(
    val world: World,
    start: LocalDate = LocalDate.of(2026, 7, 1),
    private val engine: MatchEngine = MatchEngine(),
    private val quick: QuickSim = QuickSim(),
    /** false = liczenie w jednym wątku (pomiary, testy powtarzalności). */
    private val parallel: Boolean = true,
) {
    var date: LocalDate = start
        private set
    val seasons = HashMap<Int, LeagueSeason>()
    val history = mutableListOf<SeasonOutcome>()
    private val countryYear = HashMap<String, Int>()
    private var fixtureSeq = 0

    private fun initSeasons(start: LocalDate) {
        for (country in world.countries.values) {
            var year = start.year
            var (from, to) = MatchCalendar.window(country, year)
            // Sezon, który już się kończy w chwili startu gry, zaczyna się dopiero w kolejnym roku.
            if (start.isAfter(to.minusWeeks(16))) {
                year++
                val w = MatchCalendar.window(country, year)
                from = w.first
                to = w.second
            }
            startSeason(country, year, maxOf(from, start), to)
        }
    }

    fun season(league: League): LeagueSeason = seasons.getValue(league.id)

    // ---------- Stan gracza ----------

    val inbox = Inbox()
    val lifecycle = Lifecycle(this)
    val market = TransferMarket(this)
    val staffMarket = StaffMarket(this)
    /** Klub gracza; null = sama symulacja świata (harness, testy). */
    var userClubId: Int? = null
        private set
    var userManager: Staff? = null
        private set
    /** Rodzaje wiadomości, na których zatrzymuje się „Dalej” (ustawienia gracza). */
    val stopOn: MutableSet<MessageType> = MessageType.entries.filter { it.stopsByDefault }.toMutableSet()
    /** Skład gracza na najbliższy mecz; null = asystent wybiera sam. Kasowany po meczu. */
    var userSheet: TeamSheet? = null
    /**
     * Mecz gracza liczony na żywo przez interfejs (widok 2D, zmiany na żywo). Null = silnik w trybie pełnym bez podglądu.
     * Dostaje gotowe składy i seed, zwraca wynik.
     */
    var userMatchHandler: ((Fixture, TeamSheet, TeamSheet, Long) -> MatchResult)? = null
    /** Raport ostatniego przełomu roku i naboru (do testów i harness). */
    var lastLifecycle = LifecycleReport()
        private set
    val finances = Finances(this)
    val board = Board(this)
    /** Oferty sponsora głównego czekające na wybór gracza (14 dni, potem asystent bierze stałą kwotę). */
    var sponsorOffers: List<SponsorDeal> = emptyList()
        private set
    private var sponsorOffersUntil: LocalDate? = null
    private var ready = false

    /** Zwolnienie gracza przez zarząd: menedżer zostaje bezrobotny (szukanie pracy – moduł kariery). */
    fun sackUser() {
        val club = userClubId ?: return
        val m = userManager ?: return
        inbox.post(date, MessageType.SEASON, "Zarząd ${world.club(club).name} rozwiązuje z tobą umowę",
            "Zaufanie zarządu spadło poniżej 20.")
        staffMarket.dismiss(m, compensation = true)
        userClubId = null
        board.reset()
    }

    fun chooseSponsor(index: Int) {
        val club = world.club(checkNotNull(userClubId))
        finances.signSponsor(club, sponsorOffers[index])
        inbox.post(date, MessageType.FINANCE, "Nowy sponsor: ${sponsorOffers[index].name}")
        sponsorOffers = emptyList()
        sponsorOffersUntil = null
    }

    /** Wygasający sponsor: AI bierze ofertę o stałej kwocie; gracz dostaje 3 oferty do wyboru. */
    private fun sponsors(rng: Random) {
        for (club in world.clubs) {
            val sp = club.finance.sponsor
            if (sp != null && sp.expires.isAfter(date)) continue
            if (club.id == userClubId) {
                if (sponsorOffers.isEmpty()) {
                    sponsorOffers = finances.sponsorOffers(club, rng)
                    sponsorOffersUntil = date.plusDays(14)
                    inbox.post(date, MessageType.FINANCE, "Oferty sponsora głównego (3)", sponsorOffers.joinToString("\n") {
                        "${it.name}: ${Economy.format(it.weekly)}/tydz., ${it.kind.label}, do ${it.expires}"
                    })
                } else if (!date.isBefore(sponsorOffersUntil)) chooseSponsor(0)
                continue
            }
            finances.signSponsor(club, finances.sponsorOffers(club, rng)[0])
        }
    }

    init {
        initSeasons(date)
        finances.initialize()
        for (club in world.clubs) finances.seasonStart(club, (world.league(club).clubIds.size - 1).coerceAtLeast(1))
        ready = true
    }

    /**
     * Gracz obejmuje klub. Bez [manager] tworzony jest nowy menedżer gracza (licencja wymagana w lidze klubu).
     * Dotychczasowy menedżer klubu zostaje bezrobotny.
     */
    fun takeControl(clubId: Int, manager: Staff? = null): Staff {
        val club = world.club(clubId)
        val m = manager ?: lifecycle.staffGen.create(world, StaffRole.MANAGER, lifecycle.staffGen.qualityFor(club.reputation),
            club.countryCode, Licence.requiredFor(world.league(club).level), age = 40)
        m.isUser = true
        userManager?.isUser = false
        staffMarket.hire(m, club, StaffRole.MANAGER, ContractTerms(Economy.staffWage(m, club), 2))
        userClubId = clubId
        userManager = m
        club.trainingPlan.assistant = true
        board.reset()
        board.seasonStart()
        return m
    }

    // ---------- Upływ czasu ----------

    /** Dlaczego „Dalej” się zatrzymało. */
    sealed class Stop {
        /** Dzień meczu gracza, przed meczem: skład, taktyka, polecenia, oglądanie albo wynik od razu. */
        data class MatchDay(val fixture: Fixture) : Stop()
        data class Messages(val messages: List<Message>) : Stop()
        /** Limit dni bez zdarzeń (zabezpieczenie). */
        data object Limit : Stop()
    }

    private var matchDayShown: LocalDate? = null

    /**
     * „Dalej” (GDD: Upływ czasu): przewija dzień po dniu do najbliższego zdarzenia, które wymaga decyzji gracza –
     * dnia meczu jego klubu (zatrzymanie przed meczem) albo wiadomości z rodzaju zaznaczonego w [stopOn].
     * Bez zdarzeń leci nawet kilka tygodni (np. przerwa zimowa).
     */
    fun continueGame(maxDays: Int = 120): Stop {
        repeat(maxDays) {
            val user = userClubId
            if (user != null && matchDayShown != date) {
                val f = userFixtureOn(date)
                if (f != null) {
                    matchDayShown = date
                    return Stop.MatchDay(f)
                }
            }
            val before = inbox.total
            advanceDay()
            val stops = inbox.since(before).filter { it.type in stopOn }
            if (stops.isNotEmpty()) return Stop.Messages(stops)
        }
        return Stop.Limit
    }

    fun userFixtureOn(d: LocalDate): Fixture? {
        val user = userClubId ?: return null
        val league = world.club(user).leagueId
        return seasons[league]?.fixtures?.firstOrNull { !it.played && it.date == d && (it.home == user || it.away == user) }
    }

    /** Tydzień = 7 dni (harness, testy wydajności). */
    fun advanceWeek(): WeekReport {
        val from = date
        val t0 = System.nanoTime()
        val count = HashMap<SimLevel, Int>()
        val ended = ArrayList<String>()
        repeat(7) {
            val r = advanceDay()
            r.matches.forEach { (k, v) -> count.merge(k, v, Int::plus) }
            ended += r.seasonsEnded
        }
        return WeekReport(from, count, (System.nanoTime() - t0) / 1_000_000, ended)
    }

    class DayReport(val date: LocalDate, val matches: Map<SimLevel, Int>, val seasonsEnded: List<String>)

    private val weekMinutes = HashMap<Int, Int>()
    private val weekRating = HashMap<Int, Double>()
    private var daysPlayed = 0

    /**
     * Jeden dzień: regeneracja i leczenie, daty specjalne (nabór 1.04, przełom roku 1.07, okna, raty),
     * transfery AI w oknach, mecze dnia (równolegle), koniec sezonów, wygasające kontrakty (30.06, 31.12).
     * W niedzielę: trening tygodnia, szkółki, finanse, rynek sztabu.
     */
    fun advanceDay(): DayReport {
        val today = date
        val rng = Random(world.seed * 31L + today.toEpochDay())
        if (daysPlayed > 0) dailyRecovery()
        if (today.dayOfMonth == 1) market.processInstallments(today)
        if (today.monthValue == 4 && today.dayOfMonth == 1) {
            lastLifecycle.intake = 0
            lifecycle.intakeDay(rng, lastLifecycle, today)
        }
        if (today.monthValue == 7 && today.dayOfMonth == 1) {
            lastLifecycle = LifecycleReport(intake = lastLifecycle.intake)
            lifecycle.rollover(rng, lastLifecycle, today)
            staffMarket.rollover(rng)
        }
        if (today.dayOfMonth == 1 && (today.monthValue == 1 || today.monthValue == 7)) market.warnExpiring(today)
        userClubId?.let { u ->
            val c = world.countries.getValue(world.club(u).countryCode)
            if (TransferWindows.opensToday(c, today)) inbox.post(today, MessageType.WINDOW, "Okno transferowe otwarte")
            if (TransferWindows.closesToday(c, today)) inbox.post(today, MessageType.WINDOW, "Ostatni dzień okna transferowego")
        }
        market.aiDay(today, rng)

        val count = HashMap<SimLevel, Int>()
        val fixtures = seasons.values.flatMap { ls -> ls.fixtures.filter { !it.played && it.date == today } }.sortedBy { it.id }
        if (fixtures.isNotEmpty()) {
            val sheets = HashMap<Int, Selection>(fixtures.size * 2)
            for (f in fixtures) {
                val level = levelOf(world.league(f.leagueId))
                sheets[f.home] = select(f.home, level)
                sheets[f.away] = select(f.away, level)
            }
            val userFixture = fixtures.firstOrNull { it.home == userClubId || it.away == userClubId }
            val others = fixtures - setOfNotNull(userFixture)
            val outcomes = ArrayList<Outcome>()
            userFixture?.let { outcomes += play(it, sheets) }
            outcomes += if (parallel) others.parallelStream().map { play(it, sheets) }.toList() else others.map { play(it, sheets) }
            userSheet = null
            for (o in outcomes) {
                apply(o, sheets)
                count.merge(o.level, 1, Int::plus)
                for (l in o.lines) {
                    weekMinutes.merge(l.playerId, l.minutes, Int::plus)
                    if (!l.rating.isNaN()) weekRating[l.playerId] = l.rating
                }
            }
        }

        val ended = ArrayList<String>()
        for (country in world.countries.values) {
            val current = world.leaguesOf(country.code).map { seasons.getValue(it.id) }
            if (current.all { it.finished } && current.maxOf { it.lastDate } <= today) {
                endSeason(country)
                ended += country.code
            }
        }

        if ((today.monthValue == 6 && today.dayOfMonth == 30) || (today.monthValue == 12 && today.dayOfMonth == 31)) {
            market.processExpiries(today, rng)
            staffMarket.processExpiries(today, rng)
        }
        if (today.dayOfWeek == DayOfWeek.MONDAY) staffMarket.midSeasonReview(rng)
        if (today.dayOfWeek == DayOfWeek.SUNDAY) endOfWeek(rng)

        daysPlayed++
        date = date.plusDays(1)
        return DayReport(today, count, ended)
    }

    private fun endOfWeek(rng: Random) {
        trainingWeek(weekMinutes, weekRating, rng)
        weekMinutes.clear()
        weekRating.clear()
        lifecycle.academyWeek(rng)
        finances.week(rng)
        board.week()
        sponsors(rng)
        staffMarket.week(rng)
    }

    /** Dzień: kondycja wraca (szybciej przy wysokiej wytrzymałości i dobrym trenerze przygotowania), urazy się goją (fizjoterapeuta skraca leczenie). */
    private fun dailyRecovery() {
        val medicine = IntArray(world.clubs.size) { staffMarket.medicine(world.clubs[it]) }
        val fitness = IntArray(world.clubs.size) { staffMarket.fitness(world.clubs[it]) }
        val rng = Random(world.seed * 17L + date.toEpochDay())
        for (p in world.players) {
            val club = p.clubId
            if (p.condition < 1.0) {
                val r = 0.06 + 0.004 * p[Attr.STAMINA] - 0.002 * maxOf(0, p.age - 28) + (if (club >= 0) 0.002 * (fitness[club] - 10) else 0.0)
                p.condition = minOf(1.0, p.condition + r)
            }
            if (p.injuryDays > 0) {
                p.injuryDays--
                if (club >= 0 && p.injuryDays > 0 && rng.nextDouble() < medicine[club] / 80.0) p.injuryDays--
            }
        }
    }

    /** Trening tygodnia; asystent odświeża grupę specjalną co 4 tygodnie. Trener obszaru z kadry szkoleniowej klubu. */
    private fun trainingWeek(minutes: Map<Int, Int>, ratings: Map<Int, Double>, rng: Random) {
        val refreshPlans = date.toEpochDay() / 7 % 4 == 0L
        val skills = arrayOfNulls<IntArray>(world.clubs.size)
        val youth = IntArray(world.clubs.size)
        for (club in world.clubs) {
            if (club.trainingPlan.assistant && (refreshPlans || club.trainingPlan.specialGroup.isEmpty())) {
                Development.assistantPlan(club.trainingPlan, world.squad(club))
            }
            skills[club.id] = staffMarket.coachSkills(club)
            youth[club.id] = staffMarket.youthCoaching(club)
        }
        val pops = ArrayList<String>()
        val user = userClubId
        for (p in world.players) {
            val club = if (p.clubId >= 0) world.club(p.clubId) else null
            if (club == null) p.weeksFree++
            val m = minutes[p.id] ?: if (p.isYouth) 70 else 0
            val before = if (club?.id == user) p.attrs.copyOf() else null
            val injury = Development.week(p, club, m, rng, club?.let { skills[it.id] }, club?.let { youth[it.id] })
            if (injury > 0) {
                p.injuryDays = maxOf(p.injuryDays, injury)
                if (club?.id == user) inbox.post(date, MessageType.INJURY, "${p.name}: uraz na treningu, ${injury} dni")
            }
            if (before != null) {
                for (a in Attr.entries) {
                    val d = p.attrs[a.ordinal] - before[a.ordinal]
                    if (d != 0) pops += "${p.name}: ${a.label} ${if (d > 0) "+" else ""}$d"
                }
            }
            if (club != null) Development.updateForm(p, ratings[p.id], rng)
        }
        if (pops.isNotEmpty()) inbox.post(date, MessageType.TRAINING, "Trening: ${pops.size} zmian atrybutów", pops.joinToString("\n"))
    }

    // ---------- Negocjacje gracza ----------

    /** Wynik otwarcia rozmów: rozmowy albo powód odmowy. */
    sealed class Opening<out T> {
        data class Ok<T>(val talks: T) : Opening<T>()
        data class Refused(val reason: String) : Opening<Nothing>()
    }

    /** Rozmowy z klubem o transferze zawodnika (tylko w otwartym oknie; z wolnymi zawodnikami od razu kontrakt). */
    fun bidFor(p: Player): Opening<ClubTalks> {
        val buyer = world.club(checkNotNull(userClubId) { "Gracz nie prowadzi klubu" })
        if (p.clubId == buyer.id) return Opening.Refused("To zawodnik twojego klubu.")
        if (p.clubId < 0) return Opening.Refused("Wolny zawodnik: od razu rozmowy kontraktowe.")
        if (!TransferWindows.isOpen(world.countries.getValue(buyer.countryCode), date)) return Opening.Refused("Okno transferowe jest zamknięte.")
        market.refusalReason(p, buyer)?.let { return Opening.Refused(it) }
        return Opening.Ok(ClubTalks(this, p, buyer))
    }

    /**
     * Rozmowy kontraktowe bez kwoty transferu: przedłużenie, wolny zawodnik albo umowa wstępna
     * (Bosman: kontrakt kończy się za mniej niż 6 miesięcy).
     */
    fun contractTalks(p: Player): Opening<PlayerTalks> {
        val club = world.club(checkNotNull(userClubId) { "Gracz nie prowadzi klubu" })
        if (p.talksBlockedUntil > date.toEpochDay()) return Opening.Refused("${p.name} nie chce teraz rozmawiać.")
        val kind = when {
            p.clubId == club.id -> TalkKind.RENEWAL
            p.clubId < 0 -> TalkKind.FREE_AGENT
            (p.contract?.daysLeft(date) ?: 999) <= 183 && p.preContractClubId < 0 -> TalkKind.PRE_CONTRACT
            else -> return Opening.Refused("${p.name} ma ważny kontrakt: najpierw porozum się z klubem.")
        }
        if (kind != TalkKind.RENEWAL) market.refusalReason(p, club)?.let { return Opening.Refused(it) }
        return Opening.Ok(PlayerTalks(this, p, club, kind, null))
    }

    /** Rozmowy z kandydatem do sztabu (bezrobotnym albo zatrudnionym gdzie indziej – wtedy z odstępnym). */
    fun staffTalks(s: Staff, role: StaffRole): Opening<StaffTalks> {
        val club = world.club(checkNotNull(userClubId) { "Gracz nie prowadzi klubu" })
        if (s.isUser) return Opening.Refused("To ty.")
        if (role == StaffRole.MANAGER) return Opening.Refused("Menedżerem jesteś ty.")
        if (s.clubId >= 0 && world.club(s.clubId).reputation > club.reputation + 10) return Opening.Refused("${s.name} nie zamieni silniejszego klubu na twój.")
        return Opening.Ok(StaffTalks(this, s, club, role))
    }

    fun respondToBid(bidId: Int, accept: Boolean, counterFee: Long? = null): String = market.respondToBid(bidId, accept, counterFee)

    fun releasePlayer(p: Player) {
        require(p.clubId == userClubId)
        market.release(p, date)
    }

    fun dismissStaff(s: Staff) {
        require(s.clubId == userClubId && !s.isUser)
        staffMarket.dismiss(s, compensation = true)
    }

    // ---------- Wybór składu ----------

    private class Selection(val eleven: List<Player>, val bench: List<Player>, val suspended: List<Player>)

    /**
     * Skład na mecz: bez kontuzjowanych i zawieszonych; zmęczeni (kondycja < 72%) siadają na ławce, jeśli jest kim ich zastąpić.
     * Przy brakach kadrowych dochodzą juniorzy U19. W trybie tła ławka nie jest potrzebna.
     */
    private fun select(clubId: Int, level: SimLevel): Selection {
        val squad = world.squad(world.club(clubId))
        val suspended = squad.filter { it.suspendedMatches > 0 }
        var pool = squad.filter { !it.isYouth && it.available }
        if (pool.size < 16 || pool.none { it.mainPosition == Position.GK }) {
            val youth = squad.filter { it.isYouth && it.available }.sortedByDescending { it.ca }
            val gk = if (pool.none { it.mainPosition == Position.GK }) youth.filter { it.mainPosition == Position.GK }.take(1) else emptyList()
            pool = pool + gk + (youth - gk.toSet()).take(maxOf(0, 16 - pool.size - gk.size))
        }
        if (pool.size < 11) pool = pool + squad.filter { it !in pool && it.suspendedMatches == 0 }.sortedBy { it.injuryDays }.take(11 - pool.size)
        if (pool.size < 11) pool = squad
        val fresh = pool.filter { it.condition >= 0.72 }
        val firstPick = if (fresh.size >= 11 && fresh.any { it.mainPosition == Position.GK }) fresh else pool
        val eleven = SquadSelector.bestEleven(firstPick, FORMATION)
        val bench = if (level == SimLevel.BACKGROUND) emptyList() else SquadSelector.bench(pool, eleven)
        return Selection(eleven, bench, suspended)
    }

    /** Liga klubu gracza zawsze w pełnej symulacji (GDD: objęcie klubu w III lub IV lidze). */
    fun levelOf(league: League): SimLevel {
        val l = world.simLevel(league)
        val user = userClubId ?: return l
        return if (l == SimLevel.INTERMEDIATE && world.club(user).leagueId == league.id) SimLevel.FULL else l
    }

    private fun strength(eleven: List<Player>) = eleven.sumOf { it.ca }.toDouble() / eleven.size

    // ---------- Pojedynczy mecz ----------

    private class Entry(
        val playerId: Int, val minutes: Int, val goals: Int, val assists: Int, val rating: Double,
        val yellow: Int = 0, val red: Boolean = false, val injuryDays: Int = 0, val endCondition: Double = Double.NaN,
    )
    private class Outcome(val fixture: Fixture, val level: SimLevel, val hg: Int, val ag: Int, val lines: List<Entry>)

    private fun play(f: Fixture, sheets: Map<Int, Selection>): Outcome {
        val league = world.league(f.leagueId)
        val level = levelOf(league)
        val seed = world.seed * 1_000_003L + f.id
        val home = sheets.getValue(f.home)
        val away = sheets.getValue(f.away)
        return when (level) {
            SimLevel.FULL -> {
                val user = userClubId
                var hs = TeamSheet(world.club(f.home).name, home.eleven, FORMATION, bench = home.bench)
                var aws = TeamSheet(world.club(f.away).name, away.eleven, FORMATION, bench = away.bench)
                val isUser = user != null && (f.home == user || f.away == user)
                if (isUser) userSheet?.let { if (f.home == user) hs = it else aws = it }
                val handler = userMatchHandler
                val r = when {
                    isUser && handler != null -> handler(f, hs, aws, seed)
                    isUser -> engine.play(hs, aws, seed, SimMode.FULL)
                    else -> engine.play(hs, aws, seed, SimMode.COARSE)
                }
                Outcome(f, level, r.homeGoals, r.awayGoals, r.ratings.map {
                    Entry(it.playerId, it.minutes, it.goals, it.assists, it.rating, it.yellowCards, it.redCard, it.injuryDays, it.endCondition)
                })
            }
            SimLevel.INTERMEDIATE -> {
                val rng = Random(seed)
                val (hg, ag) = quick.score(strength(home.eleven), strength(away.eleven), rng)
                Outcome(f, level, hg, ag, intermediateLines(home, hg, rng) + intermediateLines(away, ag, rng))
            }
            SimLevel.BACKGROUND -> {
                val (hg, ag) = quick.score(strength(home.eleven), strength(away.eleven), Random(seed))
                // Tło: tylko minuty (dla treningu), bez kartek i urazów.
                Outcome(f, level, hg, ag, (home.eleven + away.eleven).map { Entry(it.id, 90, 0, 0, Double.NaN) })
            }
        }
    }

    /**
     * Tryb pośredni: strzelcy, asysty, minuty (3 zmiany między 55. a 85. minutą), kartki (średnio 1,9 żółtej
     * i 0,08 czerwonej na drużynę), uraz w co czwartym meczu drużyny i zmęczenie zależne od minut.
     */
    private fun intermediateLines(sel: Selection, goals: Int, rng: Random): List<Entry> {
        val eleven = sel.eleven
        val minutes = LinkedHashMap<Int, Int>()
        eleven.forEach { minutes[it.id] = 90 }
        val bench = sel.bench.filter { it.mainPosition != Position.GK }
        val outfield = eleven.filter { it.mainPosition != Position.GK }.sortedBy { it.condition + rng.nextDouble() * 0.3 }
        for (i in 0 until minOf(3, bench.size, outfield.size)) {
            val m = rng.nextInt(55, 86)
            minutes[outfield[i].id] = m
            minutes[bench[i].id] = 90 - m
        }
        val g = HashMap<Int, Int>()
        val a = HashMap<Int, Int>()
        repeat(goals) {
            val scorer = quick.pickScorer(eleven, rng)
            g.merge(scorer.id, 1, Int::plus)
            quick.pickAssist(eleven, scorer, rng)?.let { a.merge(it.id, 1, Int::plus) }
        }
        val yellows = HashMap<Int, Int>()
        repeat(poisson(1.9, rng)) {
            val p = eleven.drop(1).random(rng)
            yellows[p.id] = minOf(1, (yellows[p.id] ?: 0) + 1)
        }
        val red = if (rng.nextDouble() < 0.08) eleven.drop(1).random(rng).id else -1
        var injured = -1
        var injuryDays = 0
        if (rng.nextDouble() < 0.25) {
            val p = minutes.keys.map { world.player(it) }.random(rng)
            injured = p.id
            injuryDays = Injuries.days(rng, p[Hidden.INJURY_PRONENESS])
        }
        return minutes.map { (id, m) ->
            val p = world.player(id)
            val drain = m / 90.0 * (0.52 - 0.012 * (p[Attr.STAMINA] - 10))
            Entry(id, m, g[id] ?: 0, a[id] ?: 0, Double.NaN, yellows[id] ?: 0, id == red,
                if (id == injured) injuryDays else 0, (p.condition - drain).coerceIn(0.3, 1.0))
        }
    }

    private fun poisson(lambda: Double, rng: Random): Int {
        val l = kotlin.math.exp(-lambda)
        var k = 0
        var p = 1.0
        do { k++; p *= rng.nextDouble() } while (p > l)
        return k - 1
    }

    /**
     * Wynik do tabeli i statystyk; stan zawodników: kondycja po meczu, urazy i zawieszenia.
     * Kary: czerwona za dwie żółte 1 mecz, bezpośrednia 2 mecze, co 4. żółta w lidze 1 mecz.
     */
    private fun apply(o: Outcome, sheets: Map<Int, Selection>) {
        val f = o.fixture
        f.homeGoals = o.hg
        f.awayGoals = o.ag
        val ls = seasons.getValue(f.leagueId)
        ls.table.record(f.home, f.away, o.hg, o.ag)
        finances.settleMatch(world.club(f.home), world.club(f.away), f.date)
        userClubId?.let { u -> if (f.home == u) board.afterMatch(o.hg, o.ag) else if (f.away == u) board.afterMatch(o.ag, o.hg) }
        // Zawieszeni w tym meczu odbyli jeden mecz kary.
        for (club in listOf(f.home, f.away)) for (p in sheets.getValue(club).suspended) {
            if (p.suspendedMatches > 0) p.suspendedMatches--
        }
        if (o.level == SimLevel.BACKGROUND) return
        for (l in o.lines) {
            val s = ls.playerStats.getOrPut(l.playerId) { PlayerSeasonStats() }
            if (l.minutes <= 0) continue
            s.apps++
            s.minutes += l.minutes
            s.goals += l.goals
            s.assists += l.assists
            if (!l.rating.isNaN()) { s.ratingSum += l.rating; s.rated++ }
            val p = world.player(l.playerId)
            if (!l.endCondition.isNaN()) p.condition = l.endCondition
            if (l.injuryDays > 0) {
                p.injuryDays = maxOf(p.injuryDays, l.injuryDays)
                if (p.clubId == userClubId) inbox.post(f.date, MessageType.INJURY, "${p.name}: kontuzja, ok. ${l.injuryDays} dni")
            }
            val secondYellow = l.red && l.yellow >= 2
            val suspendedBefore = p.suspendedMatches
            if (l.red) {
                s.reds++
                p.suspendedMatches += if (secondYellow) 1 else 2
            }
            if (l.yellow > 0 && !secondYellow) {
                val before = s.yellows
                s.yellows += l.yellow
                if (s.yellows / 4 > before / 4) p.suspendedMatches++
            }
            if (p.suspendedMatches > suspendedBefore && p.clubId == userClubId) {
                inbox.post(f.date, MessageType.SUSPENSION, "${p.name}: zawieszenie na ${p.suspendedMatches} mecz(e)")
            }
        }
    }

    // ---------- Początek i koniec sezonu ----------

    private fun startSeason(country: Country, year: Int, from: LocalDate, to: LocalDate) {
        countryYear[country.code] = year
        val rng = Random(world.seed * 7919L + year * 131L + country.code.hashCode())
        for (league in world.leaguesOf(country.code)) {
            val rounds = RoundRobin.doubleRoundRobin(league.clubIds, rng)
            val dates = MatchCalendar.matchDates(country, from, to, rounds.size)
            val fixtures = ArrayList<Fixture>()
            for ((r, pairs) in rounds.withIndex()) for ((h, a) in pairs) {
                fixtures += Fixture(fixtureSeq++, league.id, r + 1, dates[r], h, a)
            }
            seasons[league.id] = LeagueSeason(league.id, year, league.clubIds.toList(), fixtures)
        }
        if (ready) {
            for (league in world.leaguesOf(country.code)) for (id in league.clubIds) finances.seasonStart(world.club(id), league.clubIds.size - 1)
            userClubId?.let { if (world.club(it).countryCode == country.code) board.seasonStart() }
        }
    }

    private fun endSeason(country: Country) {
        val year = countryYear.getValue(country.code)
        val leagues = world.leaguesOf(country.code)
        val standings = leagues.associate { it.id to seasons.getValue(it.id).table.standings().map { r -> r.clubId } }
        val rng = Random(world.seed * 104_729L + year * 17L + country.code.hashCode())

        for (league in leagues) finances.seasonEnd(league, standings.getValue(league.id))
        userClubId?.let { u -> leagues.firstOrNull { standings.getValue(it.id).contains(u) }?.let { board.seasonEnd(standings.getValue(it.id).indexOf(u) + 1) } }
        val promotedFrom = HashMap<Int, List<Int>>()
        val playoffWinner = HashMap<Int, Int>()
        val relegatedFrom = HashMap<Int, List<Int>>()
        for (league in leagues) {
            val table = standings.getValue(league.id)
            val up = table.take(league.promoted).toMutableList()
            league.playoff?.let { range ->
                val seeds = range.mapNotNull { table.getOrNull(it - 1) }
                if (seeds.size == 4) playoff(seeds, rng).also { up += it; playoffWinner[league.id] = it }
            }
            promotedFrom[league.id] = up
            relegatedFrom[league.id] = if (league.relegated > 0) table.takeLast(league.relegated) else emptyList()
        }

        val maxLevel = leagues.maxOf { it.level }
        for (level in 1 until maxLevel) {
            val upper = leagues.filter { it.level == level }
            val lower = leagues.filter { it.level == level + 1 }
            val down = upper.flatMap { relegatedFrom.getValue(it.id) }
            val up = lower.flatMap { promotedFrom.getValue(it.id) }
            check(down.size == up.size) { "${country.name}: ${down.size} spadków z poziomu $level, ${up.size} awansów" }
            move(down, from = upper, to = lower)
            move(up, from = lower, to = upper)
            // Awans podnosi reputację (a z nią przychody i pensje), spadek ją obniża.
            for (id in up) world.club(id).let { it.reputation = (it.reputation + 3).coerceAtMost(100) }
            for (id in down) world.club(id).let { it.reputation = (it.reputation - 3).coerceAtLeast(1) }
        }
        for (level in leagues.map { it.level }.distinct()) rebalance(leagues.filter { it.level == level })

        for (league in leagues) {
            history += SeasonOutcome(country.code, year, league.id, standings.getValue(league.id).first(),
                promotedFrom.getValue(league.id), relegatedFrom.getValue(league.id), playoffWinner[league.id])
        }

        for (league in leagues) staffMarket.seasonReview(league.id, standings.getValue(league.id), rng)
        userClubId?.let { u ->
            val league = leagues.firstOrNull { standings.getValue(it.id).contains(u) }
            if (league != null) {
                val pos = standings.getValue(league.id).indexOf(u) + 1
                inbox.post(date, MessageType.SEASON, "Koniec sezonu: ${world.club(u).name} na $pos. miejscu (${league.fullName})")
            }
        }

        val next = year + 1
        val (from, to) = MatchCalendar.window(country, next)
        finances.checkLicences(country.code, rng)
        startSeason(country, next, from, to)
    }

    /** Baraż: półfinały 1–4 i 2–3 (u wyżej rozstawionego), finał u wyżej rozstawionego. Remis: karne 50/50. */
    private fun playoff(seeds: List<Int>, rng: Random): Int {
        fun tie(h: Int, a: Int): Int {
            val (hg, ag) = quick.score(strength(select(h, SimLevel.BACKGROUND).eleven), strength(select(a, SimLevel.BACKGROUND).eleven), rng)
            return when { hg > ag -> h; ag > hg -> a; else -> if (rng.nextBoolean()) h else a }
        }
        val w1 = tie(seeds[0], seeds[3])
        val w2 = tie(seeds[1], seeds[2])
        val home = if (seeds.indexOf(w1) < seeds.indexOf(w2)) w1 else w2
        return tie(home, if (home == w1) w2 else w1)
    }

    /** Przenosi kluby między poziomami; w ligach regionalnych klub trafia do grupy swojego regionu. */
    private fun move(clubIds: List<Int>, from: List<League>, to: List<League>) {
        for (id in clubIds) {
            val club = world.club(id)
            from.first { it.id == club.leagueId }.clubIds.remove(id)
            val target = to.firstOrNull { club.region in it.regions } ?: to.minBy { it.clubIds.size }
            target.clubIds += id
            club.leagueId = target.id
        }
    }

    /** Wyrównuje liczebność grup regionalnych do stałej wielkości (przesunięcie do sąsiedniej grupy, jak w PZPN). */
    private fun rebalance(groups: List<League>) {
        if (groups.size < 2) return
        val total = groups.sumOf { it.clubIds.size }
        val target = total / groups.size
        while (true) {
            val big = groups.maxBy { it.clubIds.size }
            val small = groups.minBy { it.clubIds.size }
            if (big.clubIds.size <= target || small.clubIds.size >= big.clubIds.size - 1) break
            // Przesuwamy klub najsłabszy reputacją, ostatnio dołączony do grupy.
            val id = big.clubIds.last()
            big.clubIds.remove(id)
            small.clubIds += id
            world.club(id).leagueId = small.id
        }
    }

    companion object {
        val FORMATION = Formation.F4231
    }
}
