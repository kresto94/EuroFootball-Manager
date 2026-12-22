package efm.season

import efm.model.Attr
import efm.model.ContractTerms
import efm.model.Economy
import efm.model.Licence
import efm.model.SponsorDeal
import efm.model.Staff
import efm.model.StaffAttr
import efm.model.StaffRole
import efm.model.Country
import efm.model.Hidden
import efm.model.Position
import efm.model.PositionRating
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
import efm.sim.TeamInstructions
import efm.sim.TeamSheet
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt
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
    /** Kluby z Rosji i Białorusi w pucharach europejskich (przełącznik nowej gry, GDD: Rosja i Białoruś). */
    russiaInEurope: Boolean = true,
) {
    var date: LocalDate = start
        private set
    val seasons = HashMap<Int, LeagueSeason>()
    val history = mutableListOf<SeasonOutcome>()
    private val countryYear = HashMap<String, Int>()
    private var fixtureSeq = 0

    // ---------- Puchary ----------

    private var tieSeq = 0
    private var cupSeq = 0
    /** Puchary w toku (krajowe, superpuchary, europejskie). */
    val cups = ArrayList<Cup>()
    private val cupMap = HashMap<Int, Cup>()
    /** Ostatnia końcowa tabela najwyższej ligi kraju (miejsca w pucharach, superpuchar). */
    val lastTopStandings = HashMap<String, List<Int>>()
    /** Zdobywca ostatniego rozstrzygniętego pucharu krajowego. */
    val lastCupWinner = HashMap<String, Int>()
    val cupHistory = ArrayList<CupResult>()
    /** Awans z eliminacji regionalnych do Pucharu Polski następnego sezonu. Nullowalne: zapisy sprzed etapu 6. */
    private var _ppWinners: ArrayList<Int>? = null
    private var _ppRunnersUp: ArrayList<Int>? = null
    private val ppWinners: ArrayList<Int> get() = _ppWinners ?: ArrayList<Int>().also { _ppWinners = it }
    private val ppRunnersUp: ArrayList<Int> get() = _ppRunnersUp ?: ArrayList<Int>().also { _ppRunnersUp = it }
    /** Kluby z awansem z eliminacji regionalnych (zwycięzcy, potem finaliści) czekające na Puchar Polski. */
    val polishCupQualifiers: List<Int> get() = ppWinners + ppRunnersUp
    val europe = Europe(this, russiaInEurope)

    fun nextFixtureId() = fixtureSeq++
    fun nextTieId() = tieSeq++
    fun nextCupId() = cupSeq++
    fun cup(id: Int): Cup = cupMap.getValue(id)
    fun registerCup(c: Cup) { cups += c; cupMap[c.id] = c }
    fun unregisterCup(c: Cup) { cups.remove(c); cupMap.remove(c.id) }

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
    /** Morale i wypożyczenia: dopisane później, w starszym zapisie puste (tworzone przy pierwszym użyciu). */
    private var _morale: MoraleSystem? = null
    val morale: MoraleSystem get() = _morale ?: MoraleSystem(this).also { _morale = it }
    private var _loans: LoanMarket? = null
    val loans: LoanMarket get() = _loans ?: LoanMarket(this).also { _loans = it }
    private var _mentoring: MentoringSystem? = null
    val mentoring: MentoringSystem get() = _mentoring ?: MentoringSystem(this).also { _mentoring = it }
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
    /** Odprawa przed najbliższym meczem gracza: mnożnik i reakcja drużyny (null = jeszcze nie było). */
    private var prematchTalkFactor: Double? = null
    var prematchTalkReaction: String? = null
        private set
    /** Ustawienie i instrukcje gracza (ekran taktyki), zapamiętywane między meczami. */
    var userFormation: Formation = FORMATION
    var userInstructions: TeamInstructions = TeamInstructions()
    /**
     * Skład gracza zapamiętany między meczami: id zawodników w kolejności slotów ustawienia i ławka.
     * Null = asystent wybiera sam. Niedostępni (kontuzja, zawieszenie, odejście) są przed meczem
     * zastępowani najlepszym wolnym zawodnikiem na tę pozycję.
     */
    var userLineup: List<Int>? = null
    var userBench: List<Int>? = null

    /** Herby zmienione przez gracza (id klubu → zakodowany herb). Null w starych zapisach. */
    var crestOverrides: HashMap<Int, String>? = null

    fun setCrest(clubId: Int, code: String?) {
        val m = crestOverrides ?: HashMap<Int, String>().also { crestOverrides = it }
        if (code == null) m.remove(clubId) else m[clubId] = code
    }
    /**
     * Mecz gracza liczony na żywo przez interfejs (widok 2D, zmiany na żywo). Null = silnik w trybie pełnym bez podglądu.
     * Dostaje gotowe składy i seed, zwraca wynik.
     */
    @Transient var userMatchHandler: ((Fixture, TeamSheet, TeamSheet, Long) -> MatchResult)? = null
    /** Raport ostatniego przełomu roku i naboru (do testów i harness). */
    var lastLifecycle = LifecycleReport()
        private set

    // ---------- Nabór do U19 klubu gracza (decyzja gracza, GDD: Akademia) ----------

    /** Juniorzy rocznika czekający na decyzję gracza; null, gdy nie ma otwartego naboru. */
    var intakePending: IntArray? = null
        private set
    var intakeDeadline: LocalDate? = null
        private set
    private var intakeClubId: Int = 0

    internal fun openIntake(clubId: Int, ids: List<Int>, deadline: LocalDate) {
        intakePending = ids.toIntArray(); intakeDeadline = deadline; intakeClubId = clubId
    }

    /** Kandydaci, którzy nadal są w klubie (mogli zostać np. sprzedani przed decyzją). */
    val intakeCandidates: List<Player>
        get() = intakePending?.toList()?.mapNotNull { id -> world.playerOrNull(id)?.takeIf { it.clubId == intakeClubId } } ?: emptyList()

    /** Ile juniorów z rocznika zmieści się w U19 (limit 12, co najmniej 1). */
    val intakeRoom: Int
        get() {
            val pending = intakePending?.toSet() ?: emptySet()
            val club = world.clubs.firstOrNull { it.id == (if (intakePending != null) intakeClubId else userClubId) } ?: return 0
            val youth = world.squad(club).count { it.isYouth && it.id !in pending }
            return (Lifecycle.U19_LIMIT - youth).coerceAtLeast(1)
        }

    /** Gracz zatrzymuje wybranych; reszta odchodzi z akademii. Zwraca błąd albo null. */
    fun decideIntake(keep: Collection<Int>): String? {
        val cands = intakeCandidates
        if (intakePending == null) return "Nie ma otwartego naboru."
        val keepSet = keep.toSet()
        if (keepSet.any { id -> cands.none { it.id == id } }) return "Wybrany junior nie należy do naboru."
        if (keepSet.isEmpty()) return "Zatrzymaj co najmniej jednego juniora."
        if (keepSet.size > intakeRoom) return "W U19 jest miejsce tylko dla $intakeRoom."
        val club = world.club(intakeClubId)
        val gone = cands.filter { it.id !in keepSet }
        for (p in gone) {
            club.playerIds.remove(p.id)
            p.clubId = -1; p.contract = null
            world.removePlayer(p.id)
        }
        lastLifecycle.intake -= gone.size
        intakePending = null; intakeDeadline = null
        return null
    }

    /** Termin minął: asystent zatrzymuje najlepszych (tak jak AI). */
    private fun autoIntake() {
        val cands = intakeCandidates
        if (cands.isEmpty()) { intakePending = null; intakeDeadline = null; return }
        val keep = cands.sortedByDescending { it.ca * 2 + it.pa }.take(minOf(intakeRoom, Lifecycle.MAX_INTAKE)).map { it.id }
        decideIntake(keep)
        if (intakeClubId == userClubId) inbox.post(date, MessageType.ACADEMY, "Nabór do U19: wybrał asystent",
            "Zatrzymani: " + keep.mapNotNull { world.playerOrNull(it)?.name }.joinToString())
    }
    val finances = Finances(this)
    val board = Board(this)
    /** Oferty sponsora głównego czekające na wybór gracza (14 dni, potem asystent bierze stałą kwotę). */
    var sponsorOffers: List<SponsorDeal> = emptyList()
        private set
    private var sponsorOffersUntil: LocalDate? = null
    private var ready = false
    /** Reprezentacje (GDD: Reprezentacje). */
    val national = National(this, engine, russiaInEurope)
    /** Kariera menedżera gracza (GDD: Kariera menedżera). */
    var career = ManagerCareer(this)
        private set

    /** Gracz opuszcza klub (rezygnacja, koniec kontraktu, nowa praca): menedżer zostaje bez klubu. */
    internal fun leaveClub() {
        val m = userManager ?: return
        if (m.clubId >= 0) staffMarket.dismiss(m, compensation = false)
        userClubId = null
        userSheet = null
        userLineup = null
        userBench = null
        market.bids.clear()
        board.reset()
    }

    /**
     * Start bez klubu (GDD: Start gry): menedżer z wybraną przeszłością piłkarską, narodowością, wiekiem (30–55),
     * językami obcymi i licencją. Oferty pojawiają się z czasem, gdy kluby AI zwalniają trenerów.
     */
    fun startUnemployed(background: ManagerBackground, nationality: String, age: Int = 40, languages: Set<String> = emptySet(), licence: Licence = Licence.C): Staff {
        require(age in 30..55) { "Wiek menedżera: 30–55 lat" }
        val m = lifecycle.staffGen.create(world, StaffRole.MANAGER, background.quality, nationality, licence, age)
        m.isUser = true
        m.reputation = background.reputation
        m.experience = when (background) { ManagerBackground.NONE -> 1; ManagerBackground.AMATEUR -> 3; ManagerBackground.PRO -> 6; ManagerBackground.INTERNATIONAL -> 8 }
        userManager?.isUser = false
        userManager = m
        career.startUnemployed(background, nationality, languages)
        return m
    }

    /**
     * Start z menedżerem z kreatora: w klubie ([clubId]) albo bez pracy (null). Atrybuty, licencja, języki,
     * data i miejsce urodzenia pochodzą z [setup]; reszta (trening, medycyna) jest słaba, jak u menedżera.
     */
    fun startWithManager(setup: ManagerSetup, clubId: Int?): Staff {
        setup.problem(date)?.let { throw IllegalArgumentException(it) }
        val age = setup.ageOn(date)
        val m = lifecycle.staffGen.create(world, StaffRole.MANAGER, setup.background.quality, setup.nationality, setup.licence, age)
        m.firstName = setup.firstName.trim()
        m.lastName = setup.lastName.trim()
        m.birthDate = setup.birthDate
        m.birthCity = setup.birthCity
        m.birthRegion = setup.birthRegion
        for (a in StaffAttr.entries) m.attrs[a.ordinal] = setup.attrs[a] ?: minOf(m.attrs[a.ordinal], 6)
        val base = when (setup.background) { ManagerBackground.NONE -> 1; ManagerBackground.AMATEUR -> 3; ManagerBackground.PRO -> 6; ManagerBackground.INTERNATIONAL -> 8 }
        m.experience = (base + (age - 35).coerceAtLeast(0) / 5).coerceIn(1, 20)
        if (clubId == null) {
            m.isUser = true
            m.reputation = setup.background.reputation
            userManager?.isUser = false
            userManager = m
            career.startUnemployed(setup.background, setup.nationality, setup.extraLanguages)
        } else {
            takeControl(clubId, m)
            career.startAtClub(world.club(clubId), setup.extraLanguages)
            if (setup.background == ManagerBackground.INTERNATIONAL) career.award(Achievements.EX_INTERNATIONAL)
        }
        return m
    }

    /**
     * Nowa kariera w tym samym świecie (GDD: po emeryturze można zacząć nowym menedżerem): poprzedni menedżer zostaje
     * w historii (galeria sław), nowy dostaje świeżą karierę – w wolnym klubie albo bez pracy.
     */
    fun newCareer(setup: ManagerSetup, clubId: Int?): Staff {
        check(career.retired) { "Nowa kariera dopiero po emeryturze obecnego menedżera." }
        userManager?.isUser = false
        userManager = null
        career = ManagerCareer(this)
        return startWithManager(setup, clubId)
    }

    /** Zwolnienie gracza przez zarząd: menedżer zostaje bezrobotny (szukanie pracy – moduł kariery). */
    fun sackUser() {
        val club = userClubId ?: return
        val m = userManager ?: return
        career.sacked()
        inbox.post(date, MessageType.SEASON, "Zarząd ${world.club(club).name} rozwiązuje z tobą umowę",
            "Zaufanie zarządu spadło poniżej 20.")
        staffMarket.dismiss(m, compensation = true)
        userClubId = null
        market.bids.clear()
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
        national.initialize(date, Random(world.seed * 3L + 11))
        finances.initialize()
        for (club in world.clubs) finances.seasonStart(club, (world.league(club).clubIds.size - 1).coerceAtLeast(1))
        staffMarket.topUp(Random(world.seed * 5L + 3))
        ready = true
    }

    /**
     * Gracz obejmuje klub. Bez [manager] tworzony jest nowy menedżer gracza (licencja wymagana w lidze klubu).
     * Dotychczasowy menedżer klubu zostaje bezrobotny.
     */
    fun takeControl(clubId: Int, manager: Staff? = null, terms: ContractTerms? = null): Staff {
        val club = world.club(clubId)
        val fresh = manager == null
        val m = manager ?: lifecycle.staffGen.create(world, StaffRole.MANAGER, lifecycle.staffGen.qualityFor(club.reputation),
            club.countryCode, Licence.requiredFor(world.league(club).level), age = 40)
        m.isUser = true
        userManager?.isUser = false
        staffMarket.hire(m, club, StaffRole.MANAGER, terms ?: ContractTerms(Economy.staffWage(m, club), 2))
        userClubId = clubId
        userManager = m
        if (fresh) career.startAtClub(club, emptySet())
        // Bezrobotni z kraju nowego klubu (pula na starcie gry nie znała klubu gracza).
        staffMarket.topUp(Random(world.seed * 7L + clubId))
        club.trainingPlan.assistant = true
        board.reset()
        board.seasonStart()
        // Rozlosowane już mecze pucharowe nowego klubu.
        for (c in cups) for (t in c.ties.values) if (!t.decided && (t.a == clubId || t.b == clubId)) announceTie(c, t)
        return m
    }

    // ---------- Upływ czasu ----------

    /** Dlaczego „Dalej” się zatrzymało. */
    sealed class Stop {
        /** Dzień meczu gracza, przed meczem: skład, taktyka, polecenia, oglądanie albo wynik od razu. */
        data class MatchDay(val fixture: Fixture) : Stop()
        /** Dzień meczu reprezentacji prowadzonej przez gracza. */
        data class NationalMatchDay(val fixture: NationalFixture) : Stop()
        /** Powołania do reprezentacji prowadzonej przez gracza (poniedziałek przed oknem): [size] miejsc w kadrze. */
        data class NationalCallUps(val code: String, val size: Int) : Stop()
        data class Messages(val messages: List<Message>) : Stop()
        /** Limit dni bez zdarzeń (zabezpieczenie). */
        data object Limit : Stop()
    }

    private var matchDayShown: LocalDate? = null
    private var nationalDayShown: LocalDate? = null
    private var callUpsShown: LocalDate? = null

    /**
     * Po wczytaniu zapisu: dzień meczu gracza znów zatrzymuje „Dalej” przed meczem (zapis powstaje po zatrzymaniu,
     * więc bez tego mecz po wczytaniu rozegrałby się bez ekranu przedmeczowego).
     */
    fun afterLoad() {
        matchDayShown = null
        nationalDayShown = null
        callUpsShown = null
        // Zapis sprzed morale: pola liczbowe wczytują się jako 0.
        for (p in world.players) if (p.morale == 0.0) { p.morale = 4.0; p.playShare = 0.5 }
    }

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
            if (callUpsShown != date) national.callUpSizeOn(date)?.let {
                callUpsShown = date
                return Stop.NationalCallUps(national.userTeam!!, it)
            }
            if (nationalDayShown != date) national.userFixtureOn(date)?.let {
                nationalDayShown = date
                return Stop.NationalMatchDay(it)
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
        return seasons[league]?.fixtures?.firstOrNull { !it.played && it.date == d && it.involves(user) }
            ?: cups.firstNotNullOfOrNull { c -> c.fixtures.firstOrNull { !it.played && it.date == d && it.involves(user) } }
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
        intakeDeadline?.let { if (!today.isBefore(it)) autoIntake() }
        if (today.monthValue == 7 && today.dayOfMonth == 1) {
            lastLifecycle = LifecycleReport(intake = lastLifecycle.intake)
            lifecycle.rollover(rng, lastLifecycle, today)
            staffMarket.rollover(rng)
            career.rollover(rng)
            morale.aiRoles()
            mentoring.aiSeason(rng)
        }
        if (today.dayOfMonth == 1 && (today.monthValue == 1 || today.monthValue == 7)) market.warnExpiring(today)
        userClubId?.let { u ->
            val c = world.countries.getValue(world.club(u).countryCode)
            if (TransferWindows.opensToday(c, today)) inbox.post(today, MessageType.WINDOW, "Okno transferowe otwarte")
            if (TransferWindows.closesToday(c, today)) inbox.post(today, MessageType.WINDOW, "Ostatni dzień okna transferowego")
        }
        market.aiDay(today, rng)
        if (today.monthValue == 7 && today.dayOfMonth == 1) europe.newSeason(today.year, rng)
        if (today.monthValue == 1 && today.dayOfMonth == 2) { createWinterCups(today.year, rng); createFriendlies(today.year, rng) }

        val count = HashMap<SimLevel, Int>()
        val fixtures = todaysFixtures(today)
        if (fixtures.isNotEmpty()) {
            val sheets = HashMap<Int, Selection>(fixtures.size * 2)
            for (f in fixtures) {
                val level = fixtureLevel(f)
                val comp = compOf(f)
                sheets[f.home] = select(f.home, level, comp)
                sheets[f.away] = select(f.away, level, comp)
            }
            val userFixture = fixtures.firstOrNull { it.home == userClubId || it.away == userClubId }
            val others = fixtures - setOfNotNull(userFixture)
            val outcomes = ArrayList<Outcome>()
            userFixture?.let { outcomes += play(it, sheets) }
            outcomes += if (parallel) others.parallelStream().map { play(it, sheets) }.collect(java.util.stream.Collectors.toList()) else others.map { play(it, sheets) }
            userSheet = null
            prematchTalkFactor = null
            prematchTalkReaction = null
            for (o in outcomes) {
                apply(o, sheets)
                count.merge(o.level, 1, Int::plus)
                for (l in o.lines) {
                    weekMinutes.merge(l.playerId, l.minutes, Int::plus)
                    if (!l.rating.isNaN()) weekRating[l.playerId] = l.rating
                }
            }
        }

        national.day(today, rng)

        // Puchary: losowania kolejnych rund (najpierw puchary, potem przepływy między pucharami europejskimi).
        for (c in cups.toList()) c.afterDay(this, today, rng)
        europe.afterDay(rng)
        cups.filter { it.finished && !it.kind.european }.forEach { unregisterCup(it) }

        val ended = ArrayList<String>()
        for (country in world.countries.values) {
            val current = world.leaguesOf(country.code).map { seasons.getValue(it.id) }
            if (current.all { it.finished } && current.maxOf { it.lastDate } <= today) {
                endSeason(country)
                ended += country.code
            }
        }

        // Wypożyczenia kończą się przed wygasaniem kontraktów tego samego dnia.
        loans.day(today)
        if ((today.monthValue == 6 && today.dayOfMonth == 30) || (today.monthValue == 12 && today.dayOfMonth == 31)) {
            market.processExpiries(today, rng)
            staffMarket.processExpiries(today, rng)
        }
        if (today.dayOfWeek == DayOfWeek.MONDAY) {
            staffMarket.midSeasonReview(rng)
            lifecycle.weeklyFreeAgents(rng, lastLifecycle)
        }
        if (today.dayOfWeek == DayOfWeek.SUNDAY) endOfWeek(rng)

        daysPlayed++
        date = date.plusDays(1)
        return DayReport(today, count, ended)
    }

    private fun endOfWeek(rng: Random) {
        aiLanguageWeek()
        morale.week(weekMinutes, rng)
        market.processAddOns(date)
        trainingWeek(weekMinutes, weekRating, rng)
        mentoring.week(rng)
        weekMinutes.clear()
        weekRating.clear()
        lifecycle.academyWeek(rng)
        finances.week(rng)
        board.week()
        sponsors(rng)
        staffMarket.week(rng)
        career.week(rng)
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
            val injury = Development.week(p, club, m, rng, club?.let { skills[it.id] }, club?.let { youth[it.id] }, campFacility(club?.id))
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
        p.loan?.let { return Opening.Refused("${p.name} jest wypożyczony do ${world.club(p.clubId).name} – nie jest teraz na sprzedaż.") }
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
        p.loan?.let { l ->
            if (l.parentClubId != club.id) return Opening.Refused("${p.name} jest wypożyczony: kontrakt ma z ${world.club(l.parentClubId).name}.")
            return Opening.Ok(PlayerTalks(this, p, club, TalkKind.RENEWAL, null))
        }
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

    /**
     * Edytor nazw (GDD: plik nazw do edycji przez gracza): nowa nazwa i skrót dowolnego klubu. Zwraca powód odmowy
     * albo null. Nazwa 3–40 znaków, unikalna; skrót 2–4 litery lub cyfry (zapisywany wielkimi literami).
     */
    fun renameClub(clubId: Int, name: String, shortName: String): String? {
        val n = name.trim().replace(Regex("\\s+"), " ")
        val s = shortName.trim().uppercase()
        if (n.length !in 3..40) return "Nazwa musi mieć od 3 do 40 znaków."
        if (s.length !in 2..4 || !s.all { it.isLetterOrDigit() }) return "Skrót to 2–4 litery lub cyfry."
        if (world.clubs.any { it.id != clubId && it.name.equals(n, ignoreCase = true) }) return "Klub o tej nazwie już istnieje."
        val club = world.club(clubId)
        club.name = n
        club.shortName = s
        return null
    }

    fun releasePlayer(p: Player) {
        require(p.clubId == userClubId && p.loan == null)
        market.release(p, date)
    }

    // ---------- Morale, wypożyczenia, zarząd ----------

    fun moraleTalk(p: Player, kind: MoraleTalk): String = morale.talk(p, kind, Random(world.seed + date.toEpochDay() * 13 + p.id))

    fun requestLoan(p: Player, offer: LoanOffer): String = loans.requestLoan(p, offer)

    fun loanOffers(p: Player): List<LoanOffer> {
        require(p.clubId == userClubId)
        return loans.offersFor(p)
    }

    fun acceptLoanOffer(p: Player, offer: LoanOffer): String = loans.acceptOffer(p, offer)

    fun exerciseLoanOption(p: Player): String = loans.exerciseOption(p)

    fun askBoard(r: BoardRequest): String = board.ask(r)

    fun dismissStaff(s: Staff) {
        require(s.clubId == userClubId && !s.isUser)
        staffMarket.dismiss(s, compensation = true)
    }

    // ---------- Wybór składu ----------

    /**
     * Mecze dnia: ligowe i pucharowe. Klub nie gra dwóch meczów jednego dnia: przy kolizji mecz ligowy
     * (a w drugiej kolejności krajowy pucharowy) przesuwa się o dzień.
     */
    private fun todaysFixtures(today: LocalDate): List<Fixture> {
        val all = seasons.values.flatMap { ls -> ls.fixtures.filter { !it.played && it.date == today } } +
            cups.flatMap { c -> c.fixtures.filter { !it.played && it.date == today } }
        val byClub = HashMap<Int, MutableList<Fixture>>()
        for (f in all) {
            byClub.getOrPut(f.home) { ArrayList() } += f
            byClub.getOrPut(f.away) { ArrayList() } += f
        }
        val moved = HashSet<Fixture>()
        for (list in byClub.values) {
            val live = list.filter { it !in moved }
            if (live.size < 2) continue
            val keep = live.minBy { priority(it) }
            for (f in live) if (f !== keep) { f.date = f.date.plusDays(1); moved += f }
        }
        return (all - moved).sortedBy { it.id }
    }

    private fun priority(f: Fixture): Int = when {
        !f.isCup -> 2
        cup(f.cupId).kind.european -> 0
        cup(f.cupId).kind == CupKind.WINTER -> 3
        cup(f.cupId).kind == CupKind.FRIENDLY -> 4
        else -> 1
    }

    /** Poziom symulacji meczu: liga według kraju; puchar według bardziej szczegółowej z lig obu klubów, sparing AI w tle, mecz gracza zawsze pełny. */
    fun fixtureLevel(f: Fixture): SimLevel {
        if (!f.isCup) return levelOf(world.league(f.leagueId))
        val u = userClubId
        if (u != null && f.involves(u)) return SimLevel.FULL
        // Sparingi bez gracza: sam wynik (w styczniu to kilkaset meczów, pełny silnik wydłużał tydzień o kilkanaście sekund).
        if (cup(f.cupId).kind == CupKind.FRIENDLY) return SimLevel.BACKGROUND
        val a = levelOf(world.league(world.club(f.home)))
        val b = levelOf(world.league(world.club(f.away)))
        return if (a.ordinal <= b.ordinal) a else b
    }

    // ---------- Puchary: wiadomości, zakończenie, puchary krajowe ----------

    fun announce(clubId: Int, text: String) {
        if (clubId == userClubId) inbox.post(date, MessageType.CUP, text)
    }

    fun announceTie(cup: Cup, t: CupTie) {
        val u = userClubId ?: return
        if (t.a != u && t.b != u) return
        val dates = t.fixtures.joinToString(" i ") { it.date.toString() }
        inbox.post(date, MessageType.CUP, "Losowanie – ${cup.name}, ${t.stage}: ${world.club(t.a).name} – ${world.club(t.b).name}", "Termin: $dates")
    }

    fun announceLeaguePhase(cup: EuroCup) {
        val u = userClubId ?: return
        if (u !in cup.leagueTeams) return
        val mine = cup.fixtures.filter { it.tieId < 0 && it.involves(u) }.sortedBy { it.date }
        inbox.post(date, MessageType.CUP, "${cup.name}: faza ligowa", mine.joinToString("\n") {
            "${it.date}: ${world.club(it.home).name} – ${world.club(it.away).name}"
        })
    }

    fun cupFinished(cup: Cup) {
        if (cup.kind == CupKind.FRIENDLY) return
        cupHistory += CupResult(cup.year, cup.kind, cup.name, cup.countryCode, cup.winner, cup.runnerUp)
        if (cup.winner >= 0 && cup.winner == userClubId) career.cupWon("${cup.name} ${cup.year}", cup.kind.european, world.club(cup.winner).countryCode, cup.kind)
        when (cup.kind) {
            CupKind.DOMESTIC -> {
                lastCupWinner[cup.countryCode!!] = cup.winner
                val base = domesticPrizeBase(cup.countryCode)
                world.club(cup.winner).record(efm.model.FinanceItem.PRIZES, (base * 1.2).toLong())
                if (cup.runnerUp >= 0) world.club(cup.runnerUp).record(efm.model.FinanceItem.PRIZES, (base * 0.6).toLong())
                world.club(cup.winner).let { it.reputation = (it.reputation + 1).coerceAtMost(100) }
            }
            CupKind.DOMESTIC_SUPER -> {
                val base = domesticPrizeBase(cup.countryCode!!)
                world.club(cup.winner).record(efm.model.FinanceItem.PRIZES, (base * 0.5).toLong())
                if (cup.runnerUp >= 0) world.club(cup.runnerUp).record(efm.model.FinanceItem.PRIZES, (base * 0.25).toLong())
            }
            CupKind.REGIONAL -> {
                // Zwycięzca i finalista grają w Pucharze Polski następnego sezonu (finaliści uzupełniają do 10 miejsc).
                ppWinners += cup.winner
                if (cup.runnerUp >= 0) ppRunnersUp += cup.runnerUp
                world.club(cup.winner).record(efm.model.FinanceItem.PRIZES, 30_000L)
            }
            CupKind.WINTER -> {
                world.club(cup.winner).record(efm.model.FinanceItem.PRIZES, WINTER_WINNER)
                if (cup.runnerUp >= 0) world.club(cup.runnerUp).record(efm.model.FinanceItem.PRIZES, WINTER_WINNER / 2)
                world.club(cup.winner).let { it.reputation = (it.reputation + 1).coerceAtMost(100) }
            }
            else -> europe.finished(cup)
        }
        val u = userClubId
        if (u == cup.winner) inbox.post(date, MessageType.CUP, "${world.club(u).name} zdobywa trofeum: ${cup.name}!")
        else if (u == cup.runnerUp) inbox.post(date, MessageType.CUP, "Porażka w finale: ${cup.name}")
    }

    /**
     * Skala nagród krajowych (pół roku pensji zawodnika referencyjnego najwyższej ligi × 1,25). Zwycięzca pucharu dostaje
     * łącznie ok. 2,2 stawki (np. Anglia ok. 4 mln €, Polska ok. 0,6 mln €), za każdą wygraną rundę 0,08 stawki × 1,5^(runda−1).
     */
    private fun domesticPrizeBase(code: String): Double {
        val top = world.leaguesOf(code).first { it.level == 1 }
        return finances.scale(top.clubIds.map { world.club(it).reputation }.average().toInt())
    }

    /**
     * Puchar krajowy sezonu (GDD: Puchary krajowe): w Polsce 54 kluby z trzech najwyższych lig i 10 z III/IV ligi,
     * w innych krajach cała piramida. Pojedyncze mecze we wtorki wolne od Ligi Elity, u niżej notowanego klubu,
     * finał na neutralnym stadionie przed końcem ligi. Superpuchar: mistrz z poprzedniego sezonu ze zdobywcą pucharu
     * (albo wicemistrzem), w niedzielę przed 1. kolejką.
     */
    private fun createDomesticCups(country: Country, year: Int, rng: Random) {
        val leagues = world.leaguesOf(country.code)
        val leagueFixtures = leagues.flatMap { seasons.getValue(it.id).fixtures }
        if (leagueFixtures.isEmpty()) return
        val first = leagueFixtures.minOf { it.date }
        val last = leagueFixtures.maxOf { it.date }
        fun levelOfClub(id: Int) = world.league(world.club(id)).level
        val entrants: List<Int> = if (country.code == "POL") {
            val main = leagues.filter { it.level <= 3 }.flatMap { it.clubIds }
            // 10 miejsc z eliminacji regionalnych poprzedniego sezonu: zwycięzcy, potem finaliści (wyżej w piramidzie
            // i z wyższą reputacją). Klub, który w międzyczasie awansował do II ligi, gra już jako jej członek.
            val lower = leagues.filter { it.level >= 4 }.flatMap { it.clubIds }.toSet()
            fun ranked(ids: List<Int>) = ids.filter { it in lower }.distinct()
                .sortedWith(compareBy<Int> { levelOfClub(it) }.thenByDescending { world.club(it).reputation })
            val qualified = (ranked(ppWinners) + ranked(ppRunnersUp)).distinct().take(10).toMutableList()
            ppWinners.clear(); ppRunnersUp.clear()
            // Pierwszy sezon gry (brak eliminacji): losowanie z wagą reputacji.
            if (qualified.size < 10) qualified += lower.filter { it !in qualified }
                .map { it to world.club(it).reputation + rng.nextDouble() * 25 }.sortedByDescending { it.second }.take(10 - qualified.size).map { it.first }
            main + qualified
        } else leagues.flatMap { it.clubIds }
        val seeded = entrants.sortedWith(compareBy<Int> { levelOfClub(it) }.thenByDescending { world.club(it).reputation })
        var size = 1
        while (size < seeded.size) size *= 2
        var rounds = 0
        while ((1 shl rounds) < size) rounds++
        val start = maxOf(first.plusDays(14), date.plusDays(1))
        var tuesdays = MatchCalendar.days(start, last.minusDays(1), DayOfWeek.TUESDAY)
            .filter { MatchCalendar.allowed(country, it) && !EuroCalendar.reserved(it) }
        if (tuesdays.size < rounds) tuesdays = MatchCalendar.days(start, last.minusDays(1), DayOfWeek.TUESDAY)
        if (tuesdays.size < rounds || rounds == 0) return
        val dates = MatchCalendar.spread(tuesdays, rounds)
        val name = if (country.code == "POL") "Puchar Polski" else "Puchar krajowy – ${country.name}"
        val cup = KnockoutCup(nextCupId(), CupKind.DOMESTIC, name, year, country.code, seeded, dates, neutralFinal = true,
            host = { a, b -> val la = levelOfClub(a); val lb = levelOfClub(b); if (la > lb) a else if (lb > la) b else null })
        registerCup(cup)
        cup.start(this, rng)
        if (country.code == "POL") createRegionalQualifiers(country, year, first, last, rng)

        val table = lastTopStandings[country.code] ?: return
        val champion = table.first()
        val other = lastCupWinner[country.code]?.takeIf { it != champion } ?: table.getOrNull(1) ?: return
        var d = first.minusDays(1)
        while (d.dayOfWeek != DayOfWeek.SUNDAY) d = d.minusDays(1)
        if (!d.isAfter(date)) return
        val superName = if (country.code == "POL") "Superpuchar Polski" else "Superpuchar – ${country.name}"
        val sc = KnockoutCup(nextCupId(), CupKind.DOMESTIC_SUPER, superName, year, country.code, listOf(champion, other), listOf(d),
            neutralFinal = false, host = { _, _ -> champion })
        registerCup(sc)
        sc.start(this, rng)
    }

    /**
     * Eliminacje regionalne do Pucharu Polski (GDD: Puchary krajowe): w każdej z 8 grup IV ligi puchar dla jej klubów
     * i klubów III ligi z tych województw. Pojedyncze mecze w środy, u klubu z niższej ligi, finał w maju.
     * Zwycięzcy (8) i najlepsi finaliści (2) grają w Pucharze Polski następnego sezonu.
     */
    private fun createRegionalQualifiers(country: Country, year: Int, first: LocalDate, last: LocalDate, rng: Random) {
        val leagues = world.leaguesOf(country.code)
        val third = leagues.filter { it.level == 4 }.flatMap { it.clubIds }
        fun levelOfClub(id: Int) = world.league(world.club(id)).level
        val start = maxOf(first.plusDays(10), date.plusDays(1))
        val wednesdays = MatchCalendar.days(start, last.minusDays(3), DayOfWeek.WEDNESDAY).filter { MatchCalendar.allowed(country, it) }
        for (group in leagues.filter { it.level == 5 }) {
            val entrants = (group.clubIds + third.filter { world.club(it).region in group.regions })
                .sortedWith(compareBy<Int> { levelOfClub(it) }.thenByDescending { world.club(it).reputation })
            if (entrants.size < 2) continue
            var rounds = 0
            while ((1 shl rounds) < entrants.size) rounds++
            if (wednesdays.size < rounds) continue
            val cup = KnockoutCup(nextCupId(), CupKind.REGIONAL, "Eliminacje PP: ${group.group ?: group.name}", year, country.code,
                entrants, MatchCalendar.spread(wednesdays, rounds), neutralFinal = false,
                host = { a, b -> val la = levelOfClub(a); val lb = levelOfClub(b); if (la > lb) a else if (lb > la) b else null })
            registerCup(cup)
            cup.start(this, rng)
        }
    }

    /**
     * Turnieje zimowe (GDD: Turnieje regionalne w przerwie zimowej), styczeń sezonu [year]−1/[year]: zaproszenie dostaje
     * najlepszy klub najwyższej ligi kraju, który nie gra w fazie ligowej pucharów europejskich; gdy krajów jest mniej niż 8,
     * resztę miejsc biorą kolejne kluby z najsilniejszych lig. Neutralny teren, nagrody bez punktów do rankingu.
     */
    private fun createWinterCups(year: Int, rng: Random) {
        val inEurope = cups.filterIsInstance<EuroCup>().filter { it.year == year - 1 }.flatMap { it.leagueTeams }.toSet()
        val used = HashSet<Int>(inEurope)
        val groupDays = listOf(LocalDate.of(year, 1, 14), LocalDate.of(year, 1, 17), LocalDate.of(year, 1, 20))
        val finalDay = LocalDate.of(year, 1, 23)
        for ((name, codes) in WINTER_TOURNAMENTS) {
            val countries = codes.filter { it in world.countries && !europe.excluded(it) }
            fun candidates(code: String) = world.leaguesOf(code).firstOrNull { it.level == 1 }?.clubIds.orEmpty()
                .filter { it !in used }.sortedByDescending { world.club(it).reputation }
            val picked = ArrayList<Int>()
            for (code in countries) candidates(code).firstOrNull()?.let { picked += it; used += it }
            val byStrength = countries.sortedByDescending { world.countries.getValue(it).strength }
            var i = 0
            while (picked.size < 8 && i < byStrength.size * 3) {
                candidates(byStrength[i % byStrength.size]).firstOrNull()?.let { picked += it; used += it }
                i++
            }
            if (picked.size < 4) continue
            // Rozstawienie: najsilniejsze kluby w różnych grupach (węże 1-2-2-1-1-2-2-1).
            val seeded = picked.sortedByDescending { world.club(it).reputation }
            val a = ArrayList<Int>(); val b = ArrayList<Int>()
            seeded.forEachIndexed { k, id -> if (k % 4 == 0 || k % 4 == 3) a += id else b += id }
            val cup = WinterCup(nextCupId(), name, year - 1, listOf(a.shuffled(rng), b.shuffled(rng)).filter { it.size >= 2 }, groupDays, finalDay)
            registerCup(cup)
            cup.start(this)
            for (id in picked) {
                world.club(id).record(efm.model.FinanceItem.PRIZES, WINTER_FEE)
                announce(id, "$name: zaproszenie do turnieju (${groupDays.first().dayOfMonth}–${finalDay.dayOfMonth} stycznia, neutralny teren)")
            }
        }
    }

    // ---------- Sparingi umawiane przez gracza ----------

    /** Dni zajęte przez klub (mecz ±1 dzień) w przedziale [from, to]. */
    private fun busyDays(clubId: Int, from: LocalDate, to: LocalDate): Set<LocalDate> {
        val out = HashSet<LocalDate>()
        for (f in seasons.values.asSequence().flatMap { it.fixtures } + cups.asSequence().flatMap { it.fixtures }) {
            if (f.played || !f.involves(clubId) || f.date.isBefore(from.minusDays(1)) || f.date.isAfter(to.plusDays(1))) continue
            out += f.date.minusDays(1); out += f.date; out += f.date.plusDays(1)
        }
        return out
    }

    /** Wolne terminy na sparing klubu gracza: od 3 do 60 dni naprzód, bez dni okien reprezentacyjnych. */
    fun friendlyDates(): List<LocalDate> {
        val u = userClubId ?: return emptyList()
        val from = date.plusDays(3); val to = date.plusDays(60)
        val busy = busyDays(u, from, to)
        val nt = national.fixtures.map { it.date }.toSet()
        return generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.filter { it !in busy && it !in nt }.toList()
    }

    /** Kandydaci na rywala w dniu [d]: wolne kluby z dwóch najwyższych lig całej Europy, od najbliższej reputacji. */
    fun friendlyOpponents(d: LocalDate, limit: Int = 30): List<Int> {
        val u = userClubId ?: return emptyList()
        val rep = world.club(u).reputation
        // Jedno przejście po terminarzach: kluby grające w dniu d ±1.
        val busy = HashSet<Int>()
        for (f in seasons.values.asSequence().flatMap { it.fixtures } + cups.asSequence().flatMap { it.fixtures })
            if (!f.played && abs(f.date.toEpochDay() - d.toEpochDay()) <= 1) { busy += f.home; busy += f.away }
        return world.leagues.filter { it.level <= 2 }.flatMap { it.clubIds }.filter { it != u && it !in busy }
            .sortedBy { abs(world.club(it).reputation - rep) }.take(limit)
    }

    // ---------- Obozy przygotowawcze ----------

    enum class CampKind(val label: String, val facility: Int, val revenueWeeks: Double, val minCost: Long, val morale: Double) {
        HOME("Obóz krajowy", 8, 0.25, 15_000, 0.3),
        ABROAD("Obóz zagraniczny", 10, 0.6, 40_000, 0.6),
    }

    private var _campKind: CampKind? = null
    private var _campUntil: LocalDate? = null
    private var _lastCamp: LocalDate? = null

    /** Obóz klubu gracza trwający w tej chwili. */
    val activeCamp: CampKind? get() = _campKind?.takeIf { _campUntil?.isBefore(date) == false }

    fun campCost(kind: CampKind): Long {
        val u = userClubId ?: return 0
        return maxOf(kind.minCost, (finances.revenueEstimate(world.club(u)) * kind.revenueWeeks).toLong()).let { Economy.roundMoney(it.toDouble()) }
    }

    /** Powód, dla którego obozu nie da się teraz zorganizować, albo null. */
    fun campBlocker(kind: CampKind): String? {
        val u = userClubId ?: return "Nie prowadzisz klubu."
        if (activeCamp != null) return "Drużyna jest już na obozie."
        _lastCamp?.let { if (date.isBefore(it.plusDays(CAMP_COOLDOWN))) return "Następny obóz możliwy od ${it.plusDays(CAMP_COOLDOWN)}." }
        val end = date.plusDays(7)
        val official = seasons.values.asSequence().flatMap { it.fixtures } + cups.asSequence().filter { it.kind != CupKind.FRIENDLY }.flatMap { it.fixtures }
        if (official.any { !it.played && it.involves(u) && !it.date.isAfter(end) }) return "W najbliższych 7 dniach drużyna gra mecz o stawkę."
        if (world.club(u).balance < campCost(kind)) return "Brak środków: ${Economy.format(campCost(kind))}."
        return null
    }

    /**
     * Obóz na 7 dni (gdy nie ma meczów o stawkę): trening w warunkach ośrodka na poziomie 8 (krajowy) albo 10
     * (zagraniczny), lepsze morale seniorów. Koszt: ćwierć albo 60% tygodniowego przychodu. Najwyżej raz na 4 miesiące.
     */
    fun bookCamp(kind: CampKind): String {
        campBlocker(kind)?.let { return it }
        val club = world.club(userClubId!!)
        val cost = campCost(kind)
        club.record(efm.model.FinanceItem.TRAVEL, -cost)
        _campKind = kind; _campUntil = date.plusDays(7); _lastCamp = date
        for (p in world.squad(club)) if (!p.isYouth) p.morale = (p.morale + kind.morale).coerceAtMost(7.0)
        inbox.post(date, MessageType.TRAINING, "${kind.label} do ${_campUntil}", "Koszt ${Economy.format(cost)}. Trening w lepszych warunkach, morale drużyny w górę.")
        return "${kind.label}: drużyna wyjeżdża do ${_campUntil} (${Economy.format(cost)})."
    }

    /** Poziom ośrodka treningowego na obozie (null bez obozu). */
    internal fun campFacility(clubId: Int?): Int? = if (clubId != null && clubId == userClubId) activeCamp?.facility else null

    /** Sparingi gracza jeszcze nierozegrane. */
    fun pendingUserFriendlies(): List<Fixture> {
        val u = userClubId ?: return emptyList()
        return cups.filter { it.kind == CupKind.FRIENDLY }.flatMap { it.fixtures }.filter { !it.played && it.involves(u) }.sortedBy { it.date }
    }

    /**
     * Propozycja sparingu: rywal zgadza się, gdy nie jest wyraźnie bardziej znany (do 10 pkt reputacji zawsze,
     * potem szansa maleje o 4% na punkt). Najwyżej 4 umówione sparingi naraz; u gracza, z biletami, bez zawieszeń.
     */
    fun arrangeFriendly(opponent: Int, d: LocalDate): String {
        val u = userClubId ?: return "Nie prowadzisz klubu."
        if (pendingUserFriendlies().size >= 4) return "Masz już 4 umówione sparingi."
        if (d !in friendlyDates()) return "Ten termin jest zajęty."
        if (d in busyDays(opponent, d, d)) return "${world.club(opponent).name} gra w tym terminie."
        val gap = world.club(opponent).reputation - world.club(u).reputation
        val chance = if (gap <= 10) 1.0 else (1.0 - (gap - 10) * 0.04).coerceAtLeast(0.0)
        if (Random(world.seed * 53L + opponent * 7L + d.toEpochDay()).nextDouble() >= chance)
            return "${world.club(opponent).name} odmawia: nie jest zainteresowany sparingiem."
        val cup = cups.filterIsInstance<FriendlyCup>().firstOrNull { it.name == USER_FRIENDLIES && !it.finished }
            ?: FriendlyCup(nextCupId(), USER_FRIENDLIES, d.year).also { registerCup(it) }
        cup.add(this, d, u, opponent, cup.fixtures.size + 1)
        return "Umówiony sparing: ${world.club(u).name} – ${world.club(opponent).name}, ${d}."
    }

    /**
     * Sparingi zimowe: kluby dwóch najwyższych lig, które nie grają w turnieju zimowym, dostają do 3 meczów kontrolnych
     * (10–28 stycznia) z rywalami o podobnej reputacji, tylko w dni, w które oba kluby są wolne (±1 dzień).
     */
    private fun createFriendlies(year: Int, rng: Random) {
        val winter = cups.filter { it.kind == CupKind.WINTER && it.year == year - 1 }.flatMap { c -> c.fixtures.flatMap { listOf(it.home, it.away) } }.toSet()
        val clubs = world.leagues.filter { it.level <= 2 }.flatMap { it.clubIds }.filter { it !in winter }
        if (clubs.size < 2) return
        val from = LocalDate.of(year, 1, 8); val to = LocalDate.of(year, 1, 28)
        val busy = HashMap<Int, MutableSet<LocalDate>>()
        fun mark(c: Int, d: LocalDate) { val s = busy.getOrPut(c) { HashSet() }; s += d.minusDays(1); s += d; s += d.plusDays(1) }
        for (f in seasons.values.flatMap { it.fixtures } + cups.flatMap { it.fixtures })
            if (!f.played && !f.date.isBefore(from.minusDays(1)) && !f.date.isAfter(to.plusDays(1))) { mark(f.home, f.date); mark(f.away, f.date) }
        val cup = FriendlyCup(nextCupId(), "Sparingi zimowe", year - 1)
        val days = generateSequence(LocalDate.of(year, 1, 10)) { it.plusDays(3) }.takeWhile { !it.isAfter(to) }.toList()
        val met = HashSet<Long>()
        val played = HashMap<Int, Int>()
        for (round in 1..3) {
            // Klucz losowany raz na klub (losowanie w komparatorze łamie kontrakt sortowania).
            val key = clubs.associateWith { world.club(it).reputation + rng.nextDouble(-6.0, 6.0) }
            val order = clubs.filter { (played[it] ?: 0) < 3 }.sortedByDescending { key.getValue(it) }
            val left = order.toMutableList()
            while (left.size >= 2) {
                val a = left.removeAt(0)
                val idx = (0 until minOf(6, left.size)).firstOrNull { i ->
                    val b = left[i]
                    val key = minOf(a, b).toLong() * 100_000 + maxOf(a, b)
                    key !in met && days.any { d -> d !in busy[a].orEmpty() && d !in busy[b].orEmpty() }
                } ?: continue
                val b = left.removeAt(idx)
                val d = days.first { d -> d !in busy[a].orEmpty() && d !in busy[b].orEmpty() }
                met += minOf(a, b).toLong() * 100_000 + maxOf(a, b)
                val (h, aw) = if (rng.nextBoolean()) a to b else b to a
                cup.add(this, d, h, aw, round)
                mark(a, d); mark(b, d)
                played[a] = (played[a] ?: 0) + 1; played[b] = (played[b] ?: 0) + 1
            }
        }
        if (cup.fixtures.isEmpty()) return
        registerCup(cup)
        userClubId?.let { u ->
            val mine = cup.fixtures.filter { it.involves(u) }.sortedBy { it.date }
            if (mine.isNotEmpty()) inbox.post(date, MessageType.CUP, "Sparingi zimowe: ${mine.size}",
                mine.joinToString("\n") { "${it.date}: ${world.club(it.home).name} – ${world.club(it.away).name}" })
        }
    }

    /** Stadion w pucharach europejskich (GDD: Wymogi stadionu): bez spełnienia wymogów mecz na wynajętym obiekcie. */
    private fun euroVenueOk(club: efm.model.Club, cup: Cup, qualifying: Boolean): Boolean {
        val s = club.stadium
        val seated = s.capacity(efm.model.SeatType.SEAT) + s.capacity(efm.model.SeatType.COVERED) + s.capacity(efm.model.SeatType.VIP)
        val covered = s.capacity(efm.model.SeatType.COVERED) + s.capacity(efm.model.SeatType.VIP)
        return when {
            qualifying -> seated >= 3000 && s.lights >= 2
            cup.kind == CupKind.ELITE -> covered >= 8000 && s.lights >= 3
            else -> seated >= 4500 && s.lights >= 2
        }
    }

    // ---------- Wpływ menedżera na mecz ----------

    /**
     * Wpływ menedżera na siłę drużyny: Taktyka ±2% (1..20). Menedżer gracza bez znajomości języka kraju klubu:
     * 80% tego wpływu i dodatkowo −1% (gorsza komunikacja). Klub bez menedżera: −1%.
     */
    fun managerFactor(clubId: Int): Double {
        val m = world.manager(world.club(clubId)) ?: return 0.99
        val f = 1.0 + (m[efm.model.StaffAttr.TACTICS] - 10) * 0.002
        val eff = if (clubId != userClubId) aiEffectiveness(clubId) else career.effectiveness()
        return 1.0 + (f - 1.0) * eff - (1.0 - eff) * 0.05
    }

    /**
     * Menedżer AI spoza kraju języka klubu: 90% skuteczności (zakładamy, że po części zna język – nie śledzimy jego nauki).
     */
    fun aiEffectiveness(clubId: Int): Double {
        val club = world.club(clubId)
        val m = world.manager(club) ?: return 1.0
        val clubLang = ManagerCareer.LANGUAGE[club.countryCode] ?: return 1.0
        if (ManagerCareer.LANGUAGE[m.nationality] == clubLang) return 1.0
        // Nauka języka: od 90% w pierwszym tygodniu do 100% po [AI_LANGUAGE_WEEKS] tygodniach w klubie.
        val weeks = aiLanguage?.get(m.id)?.takeIf { it[0] == clubId }?.get(1) ?: 0
        return 0.9 + 0.1 * (weeks.toDouble() / AI_LANGUAGE_WEEKS).coerceAtMost(1.0)
    }

    /** Menedżerowie AI w klubach z obcym językiem: id → [klub, tygodnie w nim]. Null w zapisach sprzed tej zmiany. */
    private var aiLanguage: HashMap<Int, IntArray>? = null

    private fun aiLanguageWeek() {
        val map = aiLanguage ?: HashMap<Int, IntArray>().also { aiLanguage = it }
        val seen = HashSet<Int>()
        for (club in world.clubs) {
            if (club.id == userClubId) continue
            val m = world.manager(club) ?: continue
            val lang = ManagerCareer.LANGUAGE[club.countryCode] ?: continue
            if (ManagerCareer.LANGUAGE[m.nationality] == lang) continue
            seen += m.id
            val e = map[m.id]
            if (e == null || e[0] != club.id) map[m.id] = intArrayOf(club.id, 1) else e[1]++
        }
        map.keys.retainAll(seen)
    }

    /**
     * Odprawa menedżera AI przed meczem: trafia w sytuację tym częściej, im wyższa Motywacja (40–97%),
     * inaczej wybiera losowo. Efekt liczony tak samo jak u gracza.
     */
    private fun aiTalkFactor(f: Fixture, clubId: Int): Double {
        val m = world.manager(world.club(clubId)) ?: return 1.0
        val opp = if (f.home == clubId) f.away else f.home
        val sit = TeamTalks.prematchSituation(lifecycle.clubLevel(world.club(clubId)), lifecycle.clubLevel(world.club(opp)), f.home == clubId && !f.neutral)
        val rng = Random(world.seed * 7919L + f.id * 13L + clubId)
        val motivation = m[efm.model.StaffAttr.MOTIVATION]
        val options = TeamTalk.entries.filter { it.prematch }
        val talk = if (rng.nextDouble() < 0.4 + 0.03 * motivation) TeamTalks.bestFor(sit, options) else options.random(rng)
        return TeamTalks.evaluate(talk, sit, motivation, aiEffectiveness(clubId), rng).factor
    }

    /** Dyscyplina menedżera: szansa na żółtą kartkę ±18% (1..20). */
    fun cardFactor(clubId: Int): Double =
        world.manager(world.club(clubId))?.let { 1.0 - (it[efm.model.StaffAttr.DISCIPLINE] - 10) * 0.018 } ?: 1.0

    private fun managed(s: TeamSheet, clubId: Int, f: Fixture) = TeamSheet(s.name, s.players, s.formation, s.map, s.instructions, s.bench, s.orders, s.autoManage,
        managerFactor = managerFactor(clubId), talkFactor = if (clubId == userClubId) prematchTalkFactor ?: 1.0 else aiTalkFactor(f, clubId), cardFactor = cardFactor(clubId),
        halftimeTalk = halftimeBy(clubId, f))

    /**
     * Odprawa w przerwie bez gracza: menedżer AI, a w klubie gracza asystent (mecz bez oglądania na żywo; na żywo
     * gracz może ją zastąpić własną). Trafność jak przed meczem: najlepsza odprawa z szansą 40% + 3% za punkt motywacji.
     */
    private fun halftimeBy(clubId: Int, f: Fixture): ((Int, Int) -> Double)? {
        val user = clubId == userClubId
        val m = (if (user) userManager else world.manager(world.club(clubId))) ?: return null
        val motivation = m[efm.model.StaffAttr.MOTIVATION]
        val eff = if (user) career.effectiveness() else aiEffectiveness(clubId)
        val seed = world.seed * 104_723L + f.id * 31L + clubId
        return { gf, ga ->
            val rng = Random(seed)
            val sit = TeamTalks.halftimeSituation(gf, ga)
            val options = TeamTalk.entries.filter { it.halftime }
            val talk = if (rng.nextDouble() < 0.4 + 0.03 * motivation) TeamTalks.bestFor(sit, options) else options.random(rng)
            TeamTalks.evaluate(talk, sit, motivation, eff, rng).factor
        }
    }

    private fun motivation(): Int = userManager?.get(efm.model.StaffAttr.MOTIVATION) ?: 10

    /** Odprawa przed meczem gracza (jedna na mecz). Sytuacja z poziomu obu klubów i boiska. */
    fun prematchTalk(f: Fixture, talk: TeamTalk): String {
        prematchTalkReaction?.let { return it }
        val u = checkNotNull(userClubId) { "Gracz nie prowadzi klubu" }
        val opp = if (f.home == u) f.away else f.home
        val sit = TeamTalks.prematchSituation(lifecycle.clubLevel(world.club(u)), lifecycle.clubLevel(world.club(opp)), f.home == u && !f.neutral)
        val out = TeamTalks.evaluate(talk, sit, motivation(), career.effectiveness(), Random(world.seed * 7919L + f.id * 13L))
        prematchTalkFactor = out.factor
        prematchTalkReaction = "Sytuacja: ${sit.label}. ${out.reaction}"
        return prematchTalkReaction!!
    }

    /** Odprawa w przerwie meczu na żywo: wynik zastępuje efekt odprawy przed meczem (stosuje go widok meczu). */
    fun halftimeTalk(fixtureId: Int, talk: TeamTalk, goalsFor: Int, goalsAgainst: Int): TalkOutcome {
        val sit = TeamTalks.halftimeSituation(goalsFor, goalsAgainst)
        val out = TeamTalks.evaluate(talk, sit, motivation(), career.effectiveness(), Random(world.seed * 104_723L + fixtureId * 31L + 7))
        return TalkOutcome(out.factor, "Sytuacja: ${sit.label}. ${out.reaction}")
    }

    /**
     * Proponowany skład gracza pod jego ustawienie i instrukcje: jedenastka (w kolejności slotów) i ławka.
     * Ekran przedmeczowy pokazuje go i pozwala zamieniać zawodników; zmieniony skład trafia do [userSheet].
     */
    fun suggestedSheet(): TeamSheet {
        val club = checkNotNull(userClubId) { "Gracz nie prowadzi klubu" }
        val sel = select(club, SimLevel.FULL, nextUserComp())
        return TeamSheet(world.club(club).name, sel.eleven, userFormation, instructions = userInstructions, bench = sel.bench)
    }

    /**
     * Skład gracza z [userLineup]: zawodnik zostaje w swoim slocie, jeśli może grać; puste sloty uzupełnia
     * najlepszy wolny na tę pozycję. Ławka z [userBench], dopełniona do 9 przez asystenta.
     */
    private fun userSelection(squad: List<Player>, pool: List<Player>, suspended: List<Player>, comp: Int): Selection {
        val formation = userFormation
        val byId = squad.associateBy { it.id }
        val ok = { p: Player? -> p != null && p.availableIn(comp) && p.clubId == userClubId }
        val chosen = arrayOfNulls<Player>(11)
        val used = HashSet<Int>()
        userLineup!!.take(11).forEachIndexed { i, id -> val p = byId[id]; if (ok(p) && used.add(id)) chosen[i] = p }
        for (i in 0 until 11) if (chosen[i] == null) {
            val pos = formation.slots[i].position
            val best = pool.filter { it.id !in used }.maxByOrNull { PositionRating.rating(it, pos) * (0.85 + 0.15 * it.condition) }
                ?: squad.first { it.id !in used }
            chosen[i] = best; used += best.id
        }
        val eleven = chosen.map { it!! }
        val bench = (userBench ?: emptyList()).mapNotNull { byId[it] }.filter { ok(it) && it.id !in used }.distinct().take(9).toMutableList()
        if (bench.size < 9) bench += SquadSelector.bench(pool.filter { it !in bench }, eleven, 9 - bench.size)
        return Selection(eleven, bench, suspended)
    }

    /** Ustawia skład gracza (null = wraca asystent). */
    fun setUserLineup(eleven: List<Player>?, bench: List<Player>?) {
        userLineup = eleven?.map { it.id }
        userBench = bench?.map { it.id }
    }

    /** Skład wybrany przez asystenta dla dowolnego klubu (mecze pokazowe, podgląd rywala). */
    fun sheetFor(clubId: Int): TeamSheet {
        val sel = select(clubId, SimLevel.FULL)
        return TeamSheet(world.club(clubId).name, sel.eleven, formationOf(clubId), bench = sel.bench)
    }

    private fun formationOf(clubId: Int): Formation = if (clubId == userClubId) userFormation else aiFormation(clubId)

    /**
     * Ustawienie klubu AI: ulubione ustawienie menedżera (stałe dla menedżera), najczęściej 4-2-3-1 i 4-3-3.
     * Klub bez menedżera gra 4-2-3-1.
     */
    fun aiFormation(clubId: Int): Formation {
        val m = world.manager(world.club(clubId)) ?: return FORMATION
        val r = Math.floorMod(m.id * 2654435761L, 100L).toInt()
        return when {
            r < 30 -> Formation.F4231
            r < 55 -> Formation.F433
            r < 75 -> Formation.F442
            r < 87 -> Formation.F4141
            r < 95 -> Formation.F352
            else -> Formation.F532
        }
    }

    private class Selection(val eleven: List<Player>, val bench: List<Player>, val suspended: List<Player>)

    /**
     * Skład na mecz: bez kontuzjowanych i zawieszonych; zmęczeni (kondycja < 72%) siadają na ławce, jeśli jest kim ich zastąpić.
     * Przy brakach kadrowych dochodzą juniorzy U19. W trybie tła ławka nie jest potrzebna.
     */
    /** Rozgrywki meczu dla zawieszeń: liga, puchar krajowy albo europejski. */
    fun compOf(f: Fixture): Int {
        if (f.cupId < 0) return efm.model.COMP_LEAGUE
        val kind = cupMap[f.cupId]?.kind
        return if (kind == CupKind.FRIENDLY) efm.model.COMP_FRIENDLY else if (kind?.european == true) efm.model.COMP_EUROPE else efm.model.COMP_DOMESTIC_CUP
    }

    /** Rozgrywki najbliższego meczu klubu gracza (dla składu na ekranie przedmeczowym i w Kadrze). */
    fun nextUserComp(): Int {
        val u = userClubId ?: return efm.model.COMP_LEAGUE
        val f = userFixtureOn(date) ?: (seasons.values.flatMap { it.fixtures } + cups.flatMap { it.fixtures })
            .filter { !it.played && it.involves(u) && !it.date.isBefore(date) }.minByOrNull { it.date }
        return f?.let { compOf(it) } ?: efm.model.COMP_LEAGUE
    }

    private fun select(clubId: Int, level: SimLevel, comp: Int = efm.model.COMP_LEAGUE): Selection {
        val squad = world.squad(world.club(clubId))
        val suspended = squad.filter { it.ban(comp) > 0 }
        var pool = squad.filter { !it.isYouth && it.availableIn(comp) }
        if (pool.size < 16 || pool.none { it.mainPosition == Position.GK }) {
            val youth = squad.filter { it.isYouth && it.availableIn(comp) }.sortedByDescending { it.ca }
            val gk = if (pool.none { it.mainPosition == Position.GK }) youth.filter { it.mainPosition == Position.GK }.take(1) else emptyList()
            pool = pool + gk + (youth - gk.toSet()).take(maxOf(0, 16 - pool.size - gk.size))
        }
        if (pool.size < 11) pool = pool + squad.filter { it !in pool && it.ban(comp) == 0 }.sortedBy { it.injuryDays }.take(11 - pool.size)
        if (pool.size < 11) pool = squad
        val fresh = pool.filter { it.condition >= 0.72 }
        val firstPick = if (fresh.size >= 11 && fresh.any { it.mainPosition == Position.GK }) fresh else pool
        if (clubId == userClubId && userLineup != null) return userSelection(squad, pool, suspended, comp)
        val eleven = SquadSelector.bestEleven(firstPick, formationOf(clubId))
        val bench = if (level == SimLevel.BACKGROUND) emptyList() else SquadSelector.bench(pool, eleven)
        return Selection(eleven, bench, suspended)
    }

    /** Liga klubu gracza zawsze w pełnej symulacji (GDD: objęcie klubu w III lub IV lidze). */
    fun levelOf(league: League): SimLevel {
        val l = world.simLevel(league)
        val user = userClubId ?: return l
        return if (l == SimLevel.INTERMEDIATE && world.club(user).leagueId == league.id) SimLevel.FULL else l
    }

    /** Siła do szybkiego modelu: średnie CA, morale ±3 pkt (1..7). */
    private fun strength(eleven: List<Player>) = eleven.sumOf { it.ca + (it.morale.coerceIn(1.0, 7.0) - 4.0) } / eleven.size

    // ---------- Pojedynczy mecz ----------

    private class Entry(
        val playerId: Int, val minutes: Int, val goals: Int, val assists: Int, val rating: Double,
        val yellow: Int = 0, val red: Boolean = false, val injuryDays: Int = 0, val endCondition: Double = Double.NaN,
    )
    private class Outcome(
        val fixture: Fixture, val level: SimLevel, val hg: Int, val ag: Int, val lines: List<Entry>,
        val extraTime: Boolean = false, val penH: Int = -1, val penA: Int = -1, val winner: Int = -1,
    ) {
        fun copyWith(hg: Int, ag: Int, et: Boolean, ph: Int, pa: Int, w: Int, lines: List<Entry> = this.lines) = Outcome(fixture, level, hg, ag, lines, et, ph, pa, w)
    }

    private fun play(f: Fixture, sheets: Map<Int, Selection>): Outcome {
        val o = playRegular(f, sheets)
        return if (f.decider) decide(o, sheets.getValue(f.home), sheets.getValue(f.away), Random(world.seed * 1_000_003L + f.id + 77)) else o
    }

    /**
     * Mecz rozstrzygający: zwycięzca dwumeczu po sumie bramek (bez reguły bramek na wyjeździe), przy remisie
     * dogrywka (1/3 średniej goli z szybkiego modelu) i rzuty karne. Strzelców goli w dogrywce losujemy z wagą pozycji
     * i Wykończenia (wpisy do statystyk zawodników).
     */
    private fun decide(o: Outcome, home: Selection, away: Selection, rng: Random): Outcome {
        val f = o.fixture
        val fl = f.firstLeg
        var hg = o.hg
        var ag = o.ag
        fun aggH() = hg + (fl?.awayGoals ?: 0)
        fun aggA() = ag + (fl?.homeGoals ?: 0)
        if (aggH() != aggA()) return o.copyWith(hg, ag, false, -1, -1, if (aggH() > aggA()) f.home else f.away)
        val (lh, la) = quick.expectedGoals(strength(home.eleven), strength(away.eleven))
        val etH = poisson(lh / 3, rng)
        val etA = poisson(la / 3, rng)
        hg += etH
        ag += etA
        val lines = withExtraTimeScorers(o.lines, home.eleven, etH, rng).let { withExtraTimeScorers(it, away.eleven, etA, rng) }
        if (aggH() != aggA()) return o.copyWith(hg, ag, true, -1, -1, if (aggH() > aggA()) f.home else f.away, lines)
        val (ph, pa) = shootout(home.eleven, away.eleven, rng)
        return o.copyWith(hg, ag, true, ph, pa, if (ph > pa) f.home else f.away, lines)
    }

    /** Dopisuje [goals] goli z dogrywki zawodnikom z [eleven] (napastnicy najczęściej, bramkarz nigdy). */
    private fun withExtraTimeScorers(lines: List<Entry>, eleven: List<Player>, goals: Int, rng: Random): List<Entry> {
        if (goals <= 0) return lines
        fun weight(p: Player) = when (p.mainPosition.line) {
            efm.model.Line.ATT -> 6.0; efm.model.Line.MID -> 2.5; efm.model.Line.DEF -> 0.7; efm.model.Line.GK -> 0.0
        } * (0.5 + p[Attr.FINISHING] / 20.0)
        val pool = eleven.filter { weight(it) > 0 }.ifEmpty { return lines }
        val out = lines.toMutableList()
        repeat(goals) {
            var r = rng.nextDouble() * pool.sumOf { weight(it) }
            val scorer = pool.firstOrNull { r -= weight(it); r <= 0 } ?: pool.last()
            val i = out.indexOfFirst { it.playerId == scorer.id }
            if (i >= 0) out[i].let { e -> out[i] = Entry(e.playerId, e.minutes, e.goals + 1, e.assists, e.rating, e.yellow, e.red, e.injuryDays, e.endCondition) }
            else out += Entry(scorer.id, 30, 1, 0, 7.0)
        }
        return out
    }

    /** Rzuty karne: 5 serii, potem do skutku; skuteczność z Wykończenia i Opanowania strzelca oraz Refleksu bramkarza. */
    private fun shootout(h: List<Player>, a: List<Player>, rng: Random): Pair<Int, Int> {
        fun takers(t: List<Player>) = t.filter { it.mainPosition != Position.GK }.sortedByDescending { it[Attr.FINISHING] + it[Attr.COMPOSURE] }
            .ifEmpty { t }
        fun keeper(t: List<Player>) = t.firstOrNull { it.mainPosition == Position.GK } ?: t.first()
        val th = takers(h); val ta = takers(a)
        val gh = keeper(h); val ga = keeper(a)
        fun scores(p: Player, gk: Player) = rng.nextDouble() <
            (0.75 + 0.012 * ((p[Attr.FINISHING] + p[Attr.COMPOSURE]) / 2.0 - 10) - 0.01 * (gk[Attr.REFLEXES] - 10)).coerceIn(0.55, 0.92)
        var sh = 0; var sa = 0
        for (i in 0 until 5) {
            if (scores(th[i % th.size], ga)) sh++
            if (sh > sa + (5 - i)) break
            if (scores(ta[i % ta.size], gh)) sa++
            if (sa > sh + (4 - i) || sh > sa + (4 - i)) break
        }
        var k = 5
        while (sh == sa && k < 30) {
            if (scores(th[k % th.size], ga)) sh++
            if (scores(ta[k % ta.size], gh)) sa++
            k++
        }
        if (sh == sa) { if (rng.nextBoolean()) sh++ else sa++ }
        return sh to sa
    }

    private fun playRegular(f: Fixture, sheets: Map<Int, Selection>): Outcome {
        val level = fixtureLevel(f)
        val seed = world.seed * 1_000_003L + f.id
        val home = sheets.getValue(f.home)
        val away = sheets.getValue(f.away)
        return when (level) {
            SimLevel.FULL -> {
                val user = userClubId
                var hs = TeamSheet(world.club(f.home).name, home.eleven, formationOf(f.home), bench = home.bench,
                    instructions = if (f.home == user) userInstructions else TeamInstructions())
                var aws = TeamSheet(world.club(f.away).name, away.eleven, formationOf(f.away), bench = away.bench,
                    instructions = if (f.away == user) userInstructions else TeamInstructions())
                val isUser = user != null && (f.home == user || f.away == user)
                if (isUser) userSheet?.let { if (f.home == user) hs = it else aws = it }
                hs = managed(hs, f.home, f)
                aws = managed(aws, f.away, f)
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
                val (hg, ag) = quick.score(strength(home.eleven) * managerFactor(f.home), strength(away.eleven) * managerFactor(f.away), rng)
                Outcome(f, level, hg, ag, intermediateLines(home, hg, rng) + intermediateLines(away, ag, rng))
            }
            SimLevel.BACKGROUND -> {
                val rng = Random(seed)
                val (hg, ag) = quick.score(strength(home.eleven) * managerFactor(f.home), strength(away.eleven) * managerFactor(f.away), rng)
                // Tło: minuty (dla treningu) oraz uproszczone kartki i urazy, bez statystyk sezonu.
                Outcome(f, level, hg, ag, backgroundLines(home.eleven, rng) + backgroundLines(away.eleven, rng))
            }
        }
    }

    /**
     * Tło: każdy gra 90 minut; średnio 1,9 żółtej i 0,08 czerwonej na drużynę, uraz w ok. 12% meczów drużyny (5–35 dni).
     */
    private fun backgroundLines(eleven: List<Player>, rng: Random): List<Entry> {
        val yellow = IntArray(eleven.size)
        repeat(4) { if (rng.nextDouble() < 0.475) yellow[rng.nextInt(eleven.size)]++ }
        val red = if (rng.nextDouble() < 0.08) rng.nextInt(eleven.size) else -1
        val hurt = if (rng.nextDouble() < 0.12) rng.nextInt(eleven.size) else -1
        val days = if (hurt >= 0) rng.nextInt(5, 36) else 0
        return eleven.mapIndexed { i, p ->
            Entry(p.id, 90, 0, 0, Double.NaN, yellow = minOf(yellow[i], 2), red = i == red || yellow[i] >= 2,
                injuryDays = if (i == hurt) days else 0)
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
        val outfield = eleven.filter { it.mainPosition != Position.GK }.map { it to it.condition + rng.nextDouble() * 0.3 }.sortedBy { it.second }.map { it.first }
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
        f.extraTime = o.extraTime
        f.penaltiesHome = o.penH
        f.penaltiesAway = o.penA
        f.winner = o.winner
        val cup = if (f.isCup) cup(f.cupId) else null
        val ls = if (cup == null) seasons.getValue(f.leagueId) else null
        ls?.table?.record(f.home, f.away, o.hg, o.ag)
        val homeClub = world.club(f.home)
        if (!f.neutral) {
            val qualifying = cup is EuroCup && f.round < 10
            val rented = homeClub.stadium.rented || (cup != null && cup.kind.european && !euroVenueOk(homeClub, cup, qualifying))
            finances.settleMatch(homeClub, world.club(f.away), f.date, cup?.kind?.importance ?: 1.0, rented, cup?.kind == CupKind.FRIENDLY)
        }
        if (cup != null) {
            if (f.decider) cup.ties[f.tieId]?.winner = o.winner
            if (cup is WinterCup && f.tieId < 0) cup.record(f)
            if (cup.kind == CupKind.WINTER) world.club(f.home).record(efm.model.FinanceItem.PRIZES, if (o.hg > o.ag) WINTER_WIN else 0L)
            if (cup.kind == CupKind.WINTER) world.club(f.away).record(efm.model.FinanceItem.PRIZES, if (o.ag > o.hg) WINTER_WIN else 0L)
            if (cup.kind.european) europe.onResult(cup, f)
            else if (cup.kind == CupKind.DOMESTIC && f.decider) {
                // Nagroda za awans do kolejnej rundy rośnie z rundą.
                world.club(o.winner).record(efm.model.FinanceItem.PRIZES, (domesticPrizeBase(cup.countryCode!!) * 0.08 * Math.pow(1.5, f.round - 1.0)).toLong())
            }
        }
        userClubId?.let { u ->
            if (f.home == u) { board.afterMatch(o.hg, o.ag); career.matchResult(o.hg, o.ag, national = false) }
            else if (f.away == u) { board.afterMatch(o.ag, o.hg); career.matchResult(o.ag, o.hg, national = false) }
        }
        morale.result(f.home, o.hg - o.ag)
        morale.result(f.away, o.ag - o.hg)
        // Występy w klubie (premie warunkowe): wypożyczony nie zalicza występów dla klubu macierzystego.
        for (l in o.lines) if (l.minutes > 0) world.playerOrNull(l.playerId)?.let { if (it.loan == null) it.clubApps++ }
        // Zawieszeni w tym meczu odbyli jeden mecz kary.
        val comp = compOf(f)
        for (club in listOf(f.home, f.away)) for (p in sheets.getValue(club).suspended) p.addBan(comp, -1)
        if (o.level == SimLevel.BACKGROUND) {
            // Bez statystyk sezonu: urazy, czerwone kartki, a zawieszenie za żółte z szansą 1/4 za każdą żółtą (co 4. żółta).
            val rng = Random(world.seed * 131L + f.id)
            for (l in o.lines) {
                if (l.injuryDays == 0 && l.yellow == 0 && !l.red) continue
                val p = world.playerOrNull(l.playerId) ?: continue
                if (l.injuryDays > 0) p.injuryDays = maxOf(p.injuryDays, l.injuryDays)
                if (l.red) p.addBan(comp, if (l.yellow >= 2) 1 else 2)
                else if (l.yellow > 0 && rng.nextDouble() < 0.25 * l.yellow) p.addBan(comp, 1)
            }
            return
        }
        val stats = ls?.playerStats ?: cup!!.playerStats
        // Zawieszenie za kartki: co 4. żółta w lidze, co 3. w pucharze.
        val yellowLimit = if (cup == null) 4 else 3
        for (l in o.lines) {
            val s = stats.getOrPut(l.playerId) { PlayerSeasonStats() }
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
            val suspendedBefore = p.ban(comp)
            if (l.red) {
                s.reds++
                p.addBan(comp, if (secondYellow) 1 else 2)
            }
            if (l.yellow > 0 && !secondYellow) {
                val before = s.yellows
                s.yellows += l.yellow
                if (s.yellows / yellowLimit > before / yellowLimit) p.addBan(comp, 1)
            }
            if (p.ban(comp) > suspendedBefore && p.clubId == userClubId) {
                val where = when (comp) { efm.model.COMP_LEAGUE -> "w lidze"; efm.model.COMP_DOMESTIC_CUP -> "w pucharze krajowym"; else -> "w pucharach europejskich" }
                inbox.post(f.date, MessageType.SUSPENSION, "${p.name}: zawieszenie $where na ${p.ban(comp)} mecz(e)")
            }
        }
    }

    // ---------- Początek i koniec sezonu ----------

    private fun startSeason(country: Country, year: Int, from: LocalDate, to: LocalDate) {
        countryYear[country.code] = year
        val rng = Random(world.seed * 7919L + year * 131L + country.code.hashCode())
        for (league in world.leaguesOf(country.code)) {
            val rounds = RoundRobin.doubleRoundRobin(league.clubIds, rng)
            // Przerwy reprezentacyjne (i ME) w dwóch najwyższych ligach.
            val dates = MatchCalendar.matchDates(country, from, to, rounds.size) { league.level <= 2 && NationalCalendar.leagueBlocked(it) }
            val fixtures = ArrayList<Fixture>()
            for ((r, pairs) in rounds.withIndex()) for ((h, a) in pairs) {
                fixtures += Fixture(fixtureSeq++, league.id, r + 1, dates[r], h, a)
            }
            seasons[league.id] = LeagueSeason(league.id, year, league.clubIds.toList(), fixtures)
        }
        createDomesticCups(country, year, rng)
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
        // Reputacja z Europy wygasa o 20% na sezon: klub utrzymuje ją tylko kolejnymi wynikami.
        for (league in leagues) for (id in league.clubIds) {
            val c = world.club(id)
            if (c.europeRep <= 0.0) continue
            val before = c.europeRep.roundToInt()
            c.europeRep *= 0.8
            c.reputation = (c.reputation - (before - c.europeRep.roundToInt())).coerceAtLeast(1)
        }
        lastTopStandings[country.code] = standings.getValue(leagues.first { it.level == 1 }.id)
        val champions = leagues.mapNotNull { standings.getValue(it.id).firstOrNull() }.toSet()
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
            userClubId?.let { u -> if (u in up) career.promoted(u, level) }
            for (id in down) world.club(id).let { it.reputation = (it.reputation - 3).coerceAtLeast(1) }
            // Klauzula spadkowa: po spadku pensje zawodników maleją o 30% (standard w kontraktach).
            for (id in down) for (p in world.squad(world.club(id))) if (p.loan == null) p.contract?.let { c -> c.wage = Economy.roundWage(c.wage * 0.7) }
        }
        market.seasonAddOns(country.code, champions, promotedFrom.values.flatten().toSet())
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
        /** Turnieje zimowe i kraje zapraszane (GDD). */
        const val USER_FRIENDLIES = "Sparingi"
        const val CAMP_COOLDOWN = 120L
        /** Tygodnie, po których menedżer AI w obcym kraju mówi językiem szatni (1,5 sezonu). */
        const val AI_LANGUAGE_WEEKS = 78
        val WINTER_TOURNAMENTS = listOf(
            "Puchar Bałtycki" to listOf("POL", "LTU", "LVA", "EST", "FIN", "SWE", "DEN", "BLR"),
            "Puchar Dunaju" to listOf("AUT", "HUN", "SVK", "CZE", "SRB", "CRO", "ROU", "BUL"),
            "Puchar Wschodu" to listOf("RUS", "UKR", "BLR", "MDA", "TUR"),
        )
        /** Nagrody turniejów zimowych: za udział, za wygraną, dla zwycięzcy (finalista połowa). */
        const val WINTER_FEE = 150_000L
        const val WINTER_WIN = 50_000L
        const val WINTER_WINNER = 400_000L
        val FORMATION = Formation.F4231
    }
}
