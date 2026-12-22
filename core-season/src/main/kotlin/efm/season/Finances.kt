package efm.season

import efm.model.Club
import efm.model.Construction
import efm.model.Economy
import efm.model.Facility
import efm.model.FinanceItem
import efm.model.League
import efm.model.Loan
import efm.model.NamingDeal
import efm.model.OwnerType
import efm.model.PitchType
import efm.model.SeatType
import efm.model.Sector
import efm.model.SponsorDeal
import efm.model.SponsorKind
import efm.model.StandSide
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.random.Random

/** Wymogi licencyjne stadionu dla ligi (GDD: Licencje). */
data class StadiumLicence(val minCapacity: Int, val seatedOnly: Boolean, val coveredShare: Double, val lights: Int, val heatedPitch: Boolean)

/** Wynik jednego meczu u siebie (frekwencja i wpływy). */
data class Gate(val attendance: Int, val tickets: Long, val vip: Long, val catering: Long, val capacity: Int)

/**
 * Finanse klubów (GDD: Finanse, zarząd i kibice; Stadion i infrastruktura).
 *
 * Przychody: bilety (popyt × elastyczność ceny dla każdego typu miejsc), karnety, loże VIP, gastronomia, sklep,
 * prawa TV (część co tydzień, reszta po sezonie według miejsca), sponsor główny, nazwa stadionu, dotacja miejska.
 * Koszty: pensje, utrzymanie stadionu i obiektów, organizacja meczów, podróże, czynsz, raty kredytów.
 *
 * Kalibracja: przy starcie gry sponsor główny każdego klubu dopełnia przychody do poziomu, przy którym
 * pensje stanowią ok. 80% przychodów. Dalej przychody żyją własnym życiem: stadion, frekwencja, liga, wyniki.
 */
class Finances(private val game: Game) {
    private val world get() = game.world

    // ---------- Ceny i poziomy ----------

    /** Typowy przychód tygodniowy klubu o danej reputacji (skala dla TV, dotacji, sklepu). */
    fun scale(rep: Int): Double = Economy.baseWage(Economy.referenceCa(rep)) * 26 * 1.25

    /** Poziom cen w kraju klubu względem Ekstraklasy (1,0): bilety, budowa, utrzymanie. */
    fun priceLevel(club: Club): Double = basePrice(club) / 13.0

    /** Cena referencyjna krzesełka: ok. 13 € w Ekstraklasie, 50 € w Premier League, 3 € w IV lidze. */
    fun basePrice(club: Club): Double = 0.6 * Economy.baseWage(Economy.referenceCa(club.reputation)).pow(0.4)

    fun referencePrice(club: Club, t: SeatType): Double = basePrice(club) * t.priceMult

    private fun elasticity(t: SeatType): Double = when (t) {
        SeatType.STANDING, SeatType.BENCH -> 1.6
        SeatType.SEAT -> 1.35
        SeatType.COVERED -> 1.15
        SeatType.VIP -> 1.0
        SeatType.AWAY -> 1.3
    }

    // ---------- Licencje ----------

    /** Wymogi dla poziomu ligi; minimalna pojemność rośnie z siłą ligi kraju (Polska: tabela z GDD). */
    fun licence(league: League): StadiumLicence {
        val strength = world.countries.getValue(league.countryCode).strength
        val k = (strength / 67.0).pow(2).coerceIn(0.3, 2.5)
        return when (league.level) {
            1 -> StadiumLicence((4500 * k).roundToInt(), true, 0.5, 2, true)
            2 -> StadiumLicence((2500 * k).roundToInt(), true, 0.0, 1, false)
            3 -> StadiumLicence((1000 * k).roundToInt(), false, 0.0, 1, false)
            else -> StadiumLicence(0, false, 0.0, 0, false)
        }
    }

    /** Braki licencyjne klubu wobec ligi; pusta lista = licencja przyznana. */
    fun licenceGaps(club: Club, league: League): List<String> {
        val l = licence(league)
        val s = club.stadium
        val gaps = ArrayList<String>()
        if (s.nominalCapacity < l.minCapacity) gaps += "pojemność ${s.nominalCapacity} < ${l.minCapacity}"
        if (l.seatedOnly && s.nominal(SeatType.STANDING) > 0) gaps += "miejsca stojące"
        if (l.seatedOnly && l.minCapacity > 0 && s.nominal(SeatType.BENCH) > 0 && league.level <= 2) gaps += "ławki zamiast krzesełek"
        val seated = s.nominal(SeatType.SEAT) + s.nominal(SeatType.COVERED)
        if (l.coveredShare > 0 && s.nominal(SeatType.COVERED) < seated * l.coveredShare) gaps += "za mało miejsc zadaszonych"
        if (s.lights < l.lights) gaps += "oświetlenie ${s.lux} lx"
        if (l.heatedPitch && s.pitch == PitchType.NATURAL) gaps += "brak podgrzewanej murawy"
        return gaps
    }

    // ---------- Start gry ----------

    /**
     * Ceny biletów, karnety i kalibracja sponsora: oczekiwany przychód = lista płac / 0,9 + koszty pozapłacowe (ok. 10% marży na transfery i budowy).
     * Sponsor dopełnia różnicę (co najmniej 5% skali klubu).
     */
    fun initialize() {
        for (club in world.clubs) {
            val f = club.finance
            for (t in SeatType.entries) f.prices[t.ordinal] = referencePrice(club, t)
            if (club.fans == 0) club.fans = (club.stadium.nominalCapacity * 1.1).roundToInt()
            optimisePrices(club)
            var payroll = game.market.wageBill(club).toDouble()
            val nonWage = upkeep(club) + facilities(club) + matchCostsEstimate(club)
            val ops = operationsShare(club)
            // Pełna pula TV (75% co tydzień + 25% po sezonie według miejsca, średnio tyle samo).
            val streams = expectedGate(club) + shop(club) + tvPerClubYear(world.league(club)) / 52.0 + subsidy(club)
            // Przychody komercyjne rosną z marką: ok. 35% przychodu w czołowych klubach, ok. 20% w małych.
            val minSponsor = max(scale(club.reputation) * 0.05, streams * commercialRatio(club.reputation))
            // Gdy same TV, bilety i minimalny sponsor przekraczają potrzeby, klub płaci więcej (jak w Premier League dzięki TV).
            val k = ((streams + minSponsor) * (1 - ops) - nonWage) * 0.9 / payroll.coerceAtLeast(1.0)
            if (k > 1.0) {
                val m = k.coerceAtMost(MAX_WAGE_LEVEL)
                val contracts = world.squad(club).mapNotNull { it.contract } + world.staffOf(club).mapNotNull { it.contract }
                for (c in contracts) c.wage = Economy.roundWage(c.wage * m)
                f.wageLevel = m
                payroll = game.market.wageBill(club).toDouble()
            }
            val target = (payroll / 0.9 + nonWage) / (1 - ops)
            val sponsor = max(minSponsor, target - streams)
            val oldIncome = club.incomeBase
            f.sponsorBase = sponsor.roundToLong()
            f.sponsorReputation = club.reputation
            f.sponsorFans = club.fans
            f.sponsorVip = club.stadium.nominal(SeatType.VIP)
            f.sponsor = SponsorDeal("Sponsor generalny", SponsorKind.FIXED, f.sponsorBase, game.date.plusYears(1).withMonth(6).withDayOfMonth(30))
            club.incomeBase = max(target, streams + sponsor).roundToLong()
            if (oldIncome > 0) club.balance = (club.balance.toDouble() * club.incomeBase / oldIncome).roundToLong()
        }
    }

    /**
     * Koszty operacyjne (administracja, podróże i organizacja, akademia, dział komercyjny, drużyna kobiet) jako część
     * przychodu: 4% w małych klubach, do 18% w największych (w Premier League pozostałe koszty to ok. 30% przychodu).
     */
    fun operationsShare(club: Club): Double = 0.04 + 0.14 * ((club.reputation - 40) / 60.0).coerceIn(0.0, 1.0)

    /** Sponsorzy względem pozostałych przychodów: 0,25 (reputacja ≤ 40) do 0,55 (reputacja ≥ 90). */
    fun commercialRatio(rep: Int): Double = 0.25 + 0.3 * ((rep - 40) / 50.0).coerceIn(0.0, 1.0)

    /** Oczekiwany tygodniowy przychód (budżety AI): średnia z ostatnich tygodni, na starcie wartość z kalibracji. */
    fun revenueEstimate(club: Club): Long =
        if (club.finance.history.size >= 6) max(club.finance.averageRevenue(), club.incomeBase / 3) else club.incomeBase

    // ---------- Mecz ----------

    /**
     * Popyt na mecz (liczba chętnych przy cenach referencyjnych): baza kibiców × forma × miejsce w tabeli ×
     * ranga rywala × derby × dzień tygodnia × pogoda × nastrój × telebim; wynajęty stadion −40%.
     */
    fun demand(home: Club, away: Club, date: LocalDate, covered: Boolean = false, importance: Double = 1.0, rentedVenue: Boolean = home.stadium.rented): Double {
        val ls = game.seasons[home.leagueId]
        val table = ls?.table
        val form = table?.row(home.id)?.form ?: 0.5
        val pos = table?.standings()?.indexOfFirst { it.clubId == home.id } ?: -1
        val n = ls?.clubIds?.size ?: 1
        val posF = if (pos < 0 || n < 2) 1.0 else 1.15 - 0.3 * pos / (n - 1)
        val oppF = (1 + (away.reputation - home.reputation) * 0.008).coerceIn(0.8, 1.4)
        val derby = if (home.city == away.city) 1.5 else 1.0
        val dayF = when (date.dayOfWeek) {
            DayOfWeek.SATURDAY, DayOfWeek.SUNDAY -> 1.0
            DayOfWeek.FRIDAY -> 0.95
            else -> 0.85
        }
        val weather = if (covered) 1.0 else when (date.monthValue) { 12, 1, 2 -> 0.8; 11, 3 -> 0.9; else -> 1.0 }
        val mood = 0.7 + 0.6 * home.fanMood / 100.0
        val screen = 1 + 0.02 * home.stadium.screen
        val rented = if (rentedVenue) 0.6 else 1.0
        return home.fans * 0.55 * (0.75 + 0.5 * form) * posF * oppF * derby * dayF * weather * mood * screen * rented * importance
    }

    /** Pułap frekwencji wynikający z dojazdu i parkingów. */
    private fun accessCap(club: Club): Int = when (club.stadium.parking) { 1 -> 9000; 2 -> 30000; else -> Int.MAX_VALUE }

    /** Mecz u siebie: frekwencja według typów miejsc i wpływy. Posiadacze karnetów nie płacą za bilet. */
    fun gate(home: Club, away: Club, date: LocalDate, importance: Double = 1.0, rentedVenue: Boolean = home.stadium.rented, friendly: Boolean = false): Gate {
        val s = home.stadium
        val f = home.finance
        val general = listOf(SeatType.STANDING, SeatType.BENCH, SeatType.SEAT, SeatType.COVERED)
        val capGeneral = general.sumOf { s.capacity(it) }.coerceAtLeast(1)
        var attendance = 0
        var tickets = 0.0
        val seasonSeats = if (friendly) 0 else seasonTicketSeats(home) // karnet nie obejmuje sparingów
        for (t in general) {
            val cap = s.capacity(t)
            if (cap == 0) continue
            val d = demand(home, away, date, covered = t == SeatType.COVERED, importance = importance, rentedVenue = rentedVenue) * cap / capGeneral
            val att = min(cap.toDouble(), d * (referencePrice(home, t) / f.prices[t.ordinal]).pow(elasticity(t))).roundToInt()
            val holders = (seasonSeats * cap / max(1, seatedCapacity(home))).coerceAtMost(att)
            attendance += att
            tickets += (att - (if (t.seated) holders else 0)) * f.prices[t.ordinal]
        }
        val vipCap = s.capacity(SeatType.VIP)
        val vipAtt = min(vipCap.toDouble(), home.fans * 0.004 * (0.5 + home.reputation / 100.0)).roundToInt()
        val awayAtt = min(s.capacity(SeatType.AWAY).toDouble(), away.fans * 0.02 * (if (home.city == away.city) 3.0 else 1.0)).roundToInt()
        attendance += awayAtt
        tickets += awayAtt * f.prices[SeatType.AWAY.ordinal]
        attendance = min(attendance, accessCap(home))
        val vip = vipAtt * f.prices[SeatType.VIP.ordinal]
        val catering = (attendance + vipAtt) * home.stadium.catering * 0.25 * priceLevel(home)
        return Gate(attendance + vipAtt, tickets.roundToLong(), vip.roundToLong(), catering.roundToLong(), s.capacity)
    }

    private fun seatedCapacity(club: Club) = club.stadium.capacity(SeatType.BENCH) + club.stadium.capacity(SeatType.SEAT) + club.stadium.capacity(SeatType.COVERED)

    private fun seasonTicketSeats(club: Club) = min(club.finance.seasonTickets, (seatedCapacity(club) * 0.6).roundToInt())

    /** Rozliczenie meczu: wpływy gospodarza, czynsz (stadion miejski 25% biletów, wynajęty +15%), koszty organizacji, podróż gości. */
    fun settleMatch(home: Club, away: Club, date: LocalDate, importance: Double = 1.0, rentedVenue: Boolean = home.stadium.rented, friendly: Boolean = false): Gate {
        val g = gate(home, away, date, importance, rentedVenue, friendly)
        home.record(FinanceItem.TICKETS, g.tickets)
        home.record(FinanceItem.VIP, g.vip)
        home.record(FinanceItem.CATERING, g.catering)
        val rentShare = (if (home.stadium.municipal) 0.25 else 0.0) + (if (rentedVenue) 0.15 else 0.0)
        if (rentShare > 0) home.record(FinanceItem.RENT, -(g.tickets * rentShare).roundToLong())
        home.record(FinanceItem.MATCH_COSTS, -((g.attendance * 0.4 + 500) * priceLevel(home)).roundToLong())
        val lvl = world.league(away).level
        away.record(FinanceItem.TRAVEL, -((if (lvl <= 2) 600.0 else 250.0) * priceLevel(away)).roundToLong())
        if (friendly) return g // sparing nie wchodzi do średniej frekwencji
        val f = home.finance
        f.lastAttendance = g.attendance
        f.attendanceSum += g.attendance
        f.homeMatches++
        return g
    }

    // ---------- Tydzień ----------

    fun shop(club: Club): Double = club.fans * club.stadium.shop * 0.03 * priceLevel(club)

    /**
     * Prawa TV: realne kwoty z sezonów 2024/25–2025/26 (średnio na klub, rocznie, w €; GDD: Finanse).
     * Ligi spoza tabeli: wzór od siły kraju (ok. 3 mln € przy sile 65). Niższe poziomy: 10% i 1,5% najwyższej ligi.
     */
    fun tvPerClubYear(league: League): Double {
        val code = league.countryCode
        val top = TV_TOP[code] ?: (3_000_000.0 * exp(0.11 * (world.countries.getValue(code).strength - 65)))
        return when (league.level) {
            1 -> top
            2 -> TV_SECOND[code] ?: (top * 0.10)
            3 -> TV_THIRD[code] ?: (top * 0.015)
            else -> 0.0
        }
    }

    /** Tygodniowa pula TV ligi; 75% co tydzień po równo, 25% po sezonie według miejsca. */
    fun tvPoolWeekly(league: League): Double =
        if (league.clubIds.isEmpty()) 0.0 else tvPerClubYear(league) / 52.0 * league.clubIds.size

    fun tvWeekly(club: Club): Double {
        val league = world.league(club)
        return tvPoolWeekly(league) * 0.75 / league.clubIds.size
    }

    fun subsidy(club: Club): Double = if (club.owner == OwnerType.CITY) scale(club.reputation) * 0.12 else 0.0

    fun upkeep(club: Club): Double = club.stadium.sectors.sumOf { it.nominal * it.type.upkeepPerSeat } * priceLevel(club)

    fun facilities(club: Club): Double {
        val s = club.stadium
        val k = club.trainingFacilities * club.trainingFacilities * 40.0 + club.youthFacilities * club.youthFacilities * 30.0 +
            s.medical * s.medical * 60.0 + (s.shop + s.catering) * 50.0 + s.lights * 100.0 + s.pitch.ordinal * 150.0 + s.screen * 80.0
        return k * priceLevel(club)
    }

    private fun matchCostsEstimate(club: Club): Double =
        ((club.stadium.nominalCapacity * 0.5 * 0.4 + 500) * priceLevel(club) + 400 * priceLevel(club)) / 2.0

    /** Oczekiwane wpływy z dnia meczowego na tydzień (mecz u siebie co 2 tygodnie, rywal przeciętny). */
    fun expectedGate(club: Club): Double {
        val g = gate(club, club, LocalDate.of(2026, 9, 12))
        // Derby (ten sam klub = to samo miasto) ×1,5 odjęte; 0,87: przeciętny rywal, dni robocze i pogoda (pomiar w balance-harness).
        return (g.tickets + g.vip + g.catering) / 2.0 / 1.5 * 0.87 +
            club.finance.seasonTicketPrice * club.finance.seasonTickets / 52.0
    }

    /** Niedziela: stałe przychody i koszty, kredyty, budowy, kibice, ceny, kryzys. */
    fun week(rng: Random) {
        val loanWages = game.loans.parentWages()
        for (club in world.clubs) {
            val f = club.finance
            club.record(FinanceItem.SHOP, shop(club).roundToLong())
            club.record(FinanceItem.TV, tvWeekly(club).roundToLong())
            f.sponsor?.let { club.record(FinanceItem.SPONSOR, it.weekly) }
            f.naming?.let { if (it.expires.isAfter(game.date)) club.record(FinanceItem.NAMING, it.weekly) else f.naming = null }
            club.record(FinanceItem.SUBSIDY, subsidy(club).roundToLong())
            // Wypożyczeni: klub wypożyczający płaci swój udział, macierzysty resztę.
            club.record(FinanceItem.WAGES, -(world.squad(club).sumOf { game.loans.borrowerWage(it) } + (loanWages[club.id] ?: 0L)))
            club.record(FinanceItem.STAFF_WAGES, -world.staffOf(club).sumOf { (it.contract?.wage ?: 0).toLong() })
            club.record(FinanceItem.MAINTENANCE, -upkeep(club).roundToLong())
            club.record(FinanceItem.OPERATIONS, -(revenueEstimate(club) * operationsShare(club)).roundToLong())
            club.record(FinanceItem.FACILITIES, -facilities(club).roundToLong())
            val m = world.manager(club)
            val required = efm.model.Licence.requiredFor(world.league(club).level)
            if (m != null && m.licence < required) club.record(FinanceItem.FINES, -(Economy.baseWage(Economy.referenceCa(club.reputation)) * 0.5 * (required.ordinal - m.licence.ordinal)).roundToLong())
            for (loan in f.loans) { club.record(FinanceItem.LOAN, -loan.weeklyPayment); loan.weeksLeft-- }
            f.loans.removeIf { it.weeksLeft <= 0 }
            progressConstruction(club)
            fans(club)
            if (club.id != game.userClubId || f.autoPrices) optimisePrices(club)
            club.lastWeekResult = f.week.sum()
            f.closeWeek()
            crisis(club, rng)
            if (club.id != game.userClubId) aiInvest(club, rng)
        }
    }

    /** Kibice: baza rośnie przy pełnym stadionie i sukcesach, maleje przy pustkach; nastrój z formy, cen i wychowanków. */
    private fun fans(club: Club) {
        val f = club.finance
        val form = game.seasons[club.leagueId]?.table?.row(club.id)?.form ?: 0.5
        val target = 300 * 1.065.pow(club.reputation) * (0.8 + 0.4 * form) * efm.gen.StadiumBuilder.culture(club.countryCode)
        val fill = if (club.stadium.capacity > 0) f.lastAttendance.toDouble() / club.stadium.capacity else 0.0
        club.fans = (club.fans + (target - club.fans) * 0.004 + club.fans * (if (fill > 0.9) 0.002 else 0.0)).roundToInt().coerceAtLeast(100)
        val priceRatio = f.prices[SeatType.SEAT.ordinal] / referencePrice(club, SeatType.SEAT)
        val homegrown = world.squad(club).count { it.homegrownClubId == club.id && !it.isYouth }
        val ownerFans = club.owner == OwnerType.FANS
        val moodTarget = 60 + 40 * (form - 0.5) - (priceRatio - 1) * (if (ownerFans) 40 else 20) + homegrown * (if (ownerFans) 1.5 else 0.7)
        club.fanMood = (club.fanMood + (moodTarget - club.fanMood) * 0.15).roundToInt().coerceIn(0, 100)
    }

    /**
     * Ceny maksymalizujące wpływy (asystent, GDD: Popyt na bilety): przy popycie A i pojemności C cena = ref × (A/C)^(1/e),
     * w granicach 0,5–3 × ref. Popyt szacowany na przeciętny mecz.
     */
    fun optimisePrices(club: Club) {
        val s = club.stadium
        val general = listOf(SeatType.STANDING, SeatType.BENCH, SeatType.SEAT, SeatType.COVERED)
        val capGeneral = general.sumOf { s.capacity(it) }.coerceAtLeast(1)
        val d = demand(club, club, LocalDate.of(2026, 9, 12)) / 1.5
        for (t in general) {
            val cap = s.capacity(t)
            if (cap == 0) continue
            val a = d * cap / capGeneral
            club.finance.prices[t.ordinal] = referencePrice(club, t) * (a / cap).pow(1 / elasticity(t)).coerceIn(0.5, 3.0)
        }
        club.finance.prices[SeatType.VIP.ordinal] = referencePrice(club, SeatType.VIP)
        club.finance.prices[SeatType.AWAY.ordinal] = referencePrice(club, SeatType.AWAY)
    }

    // ---------- Sezon ----------

    /** Początek sezonu kraju: karnety (15–30% kibiców zależnie od nastroju, do 60% miejsc siedzących), dopłata bogatego właściciela. */
    fun seasonStart(club: Club, homeMatches: Int) {
        val f = club.finance
        if (f.homeMatches > 0) {
            f.season.copyInto(f.lastSeason)
            f.lastAverageAttendance = (f.attendanceSum / f.homeMatches).toInt()
            adjustWageLevel(club)
        }
        f.season.fill(0)
        f.attendanceSum = 0
        f.homeMatches = 0
        f.deductedThisSeason = false
        f.seasonTickets = min((club.fans * (0.15 + 0.15 * club.fanMood / 100.0)).roundToInt(), (seatedCapacity(club) * 0.6).roundToInt())
        f.seasonTicketPrice = f.prices[SeatType.SEAT.ordinal] * homeMatches * 0.7
        club.record(FinanceItem.SEASON_TICKETS, (f.seasonTickets * f.seasonTicketPrice).roundToLong())
        if (club.owner == OwnerType.BENEFACTOR && club.balance < scale(club.reputation) * 10) {
            club.record(FinanceItem.INJECTION, (scale(club.reputation) * 10).roundToLong())
        }
        // Klub AI nie trzyma bez końca gotówki ponad pół rocznego przychodu: właściciel wypłaca 30% nadwyżki
        // (dywidenda, spłata pożyczek właścicielskich). Bez tego najbogatsze kluby Premier League dochodziły do 600 mln €
        // salda przy ok. 400 mln € rocznego przychodu, czego nie ma w żadnej realnej lidze.
        if (club.id != game.userClubId) {
            val excess = club.balance - revenueEstimate(club) * 26
            if (excess > 0) club.record(FinanceItem.INJECTION, -(excess * 0.3).roundToLong())
        }
    }

    /**
     * Docelowy udział pensji zawodników w przychodzie (bez transferów, kredytów i dopłat właściciela):
     * 60% w najwyższej lidze, 63% na drugim poziomie, 66% niżej. Klub, który płaci mniej, podnosi poziom płac
     * (wyższe pensje przy nowych kontraktach i przedłużeniach), a ten, który płaci więcej, go obniża.
     * Zmiana najwyżej o −10% (−20%, gdy płace są o 10 pkt proc. ponad celem) / +20% na sezon (+30% z nadwyżką gotówki), poziom 0,75–5,0.
     */
    fun wageTarget(club: Club): Double {
        val league = world.league(club)
        return when (league.level) {
            1 -> 0.62
            // Drugi poziom: im większa różnica w pieniądzach z TV między ligami, tym mocniej kluby przepłacają w pogoni za awansem
            // (Championship ok. 100% przychodu na pensje). Do +0,26 przy różnicy 150 mln € na klub.
            2 -> {
                val top = world.leaguesOf(league.countryCode).firstOrNull { it.level == 1 }?.let { tvPerClubYear(it) } ?: 0.0
                0.63 + 0.26 * ((top - tvPerClubYear(league)) / 150_000_000.0).coerceIn(0.0, 1.0)
            }
            // Niższe ligi: przy 0,66 płace dochodziły do 67–75% przychodu i 22–39% klubów kończyło rok na minusie.
            else -> 0.62
        }
    }

    /** Pensje zawodników ponad docelowym udziałem w średnim tygodniowym przychodzie. */
    fun overWageTarget(club: Club): Boolean =
        world.squad(club).sumOf { (it.contract?.wage ?: 0).toLong() } > revenueEstimate(club) * wageTarget(club)

    fun adjustWageLevel(club: Club) {
        val f = club.finance
        val revenue = FinanceItem.entries.filter { it.income && it != FinanceItem.TRANSFERS_IN && it != FinanceItem.LOAN_IN && it != FinanceItem.INJECTION }
            .sumOf { f.lastSeason[it.ordinal] }
        val wages = -f.lastSeason[FinanceItem.WAGES.ordinal]
        if (revenue <= 0 || wages <= 0) return
        // Klub AI z nadwyżką gotówki (ponad 25% rocznych przychodów) płaci więcej: pieniądze z TV napędzają płace, jak w Premier League.
        val cash = club.balance.toDouble() / revenue
        val surplus = if (club.id != game.userClubId && cash > 0.25) (0.25 * (cash - 0.25)).coerceAtMost(0.35) else 0.0
        val target = wageTarget(club) + surplus
        // Płace wyraźnie ponad celem (o 10 pkt proc. i więcej): szybsza korekta w dół (do −20% na sezon zamiast −10%).
        val ratio = wages.toDouble() / revenue
        val floor = if (ratio > target + 0.1) 0.8 else 0.9
        val step = sqrt(target / ratio).coerceIn(floor, if (surplus > 0) 1.3 else 1.2)
        f.wageLevel = (f.wageLevel * step).coerceIn(0.75, MAX_WAGE_LEVEL)
        if (club.id != game.userClubId && wages < revenue * (target - 0.04)) game.market.aiPayRises(club, revenue, target)
    }

    /** Koniec sezonu ligi: 25% puli TV według miejsca (liniowo), premie i kary sponsorskie. */
    fun seasonEnd(league: League, standings: List<Int>) {
        val pot = tvPoolWeekly(league) * 52 * 0.25
        val n = standings.size
        for ((pos, id) in standings.withIndex()) {
            val club = world.club(id)
            if (pot > 0) club.record(FinanceItem.TV, (pot * 2.0 * (n - pos) / (n * (n + 1.0))).roundToLong())
            val sp = club.finance.sponsor ?: continue
            if (sp.kind == SponsorKind.PERFORMANCE && pos + 1 <= sp.targetPosition) club.record(FinanceItem.SPONSOR, sp.bonus)
            if (sp.kind == SponsorKind.DEMANDING && sp.deadline != null && !game.date.isBefore(sp.deadline) && pos + 1 > sp.targetPosition) {
                club.record(FinanceItem.FINES, -sp.penalty)
                club.finance.sponsor = null
            }
        }
    }

    /**
     * Oferty sponsora głównego (raz w roku, GDD: Sponsorzy): stała kwota, kwota z premią za wynik albo wyższa kwota z wymogiem.
     * Kwota rośnie z reputacją, bazą kibiców i lożami VIP.
     */
    fun sponsorOffers(club: Club, rng: Random): List<SponsorDeal> {
        val f = club.finance
        val league = world.league(club)
        val expected = league.clubIds.sortedByDescending { world.club(it).reputation }.indexOf(club.id) + 1
        // Względem kalibracji: reputacja (+4%/pkt), kibice i loże VIP względem stanu z początku gry.
        val base = f.sponsorBase * exp(0.04 * (club.reputation - f.sponsorReputation)) *
            (club.fans.toDouble() / max(1, f.sponsorFans)).pow(0.3).coerceIn(0.8, 1.2) *
            (1 + (club.stadium.nominal(SeatType.VIP) - f.sponsorVip) / 2000.0)
        val until = game.date.plusYears(1L + rng.nextInt(3))
        val names = listOf("Bankowy", "Paliwowy", "Telekom", "Budowlany", "Bukmacher", "Browar", "Energetyczny", "Logistyczny")
        fun name() = "Sponsor ${names.random(rng)}"
        val target = max(1, expected - 1)
        return listOf(
            SponsorDeal(name(), SponsorKind.FIXED, base.roundToLong(), until),
            SponsorDeal(name(), SponsorKind.PERFORMANCE, (base * 0.8).roundToLong(), until, targetPosition = target,
                bonus = (base * 52 * 0.35).roundToLong()),
            SponsorDeal(name(), SponsorKind.DEMANDING, (base * 1.25).roundToLong(), until, targetPosition = if (league.level > 1) league.promoted.coerceAtLeast(1) else max(1, expected - 2),
                penalty = (base * 52 * 0.3).roundToLong(), deadline = game.date.plusYears(2)),
        )
    }

    fun signSponsor(club: Club, deal: SponsorDeal) {
        club.finance.sponsor = deal
    }

    /** Sprzedaż nazwy stadionu na 3–5 lat: ok. 6% typowego przychodu klubu. */
    fun namingOffer(club: Club, rng: Random): NamingDeal =
        NamingDeal("Arena ${listOf("Energa", "Bankowa", "Telekom", "Paliwowa").random(rng)}", (scale(club.reputation) * 0.06).roundToLong(),
            game.date.plusYears(3L + rng.nextInt(3)))

    // ---------- Kredyty ----------

    /** Oprocentowanie 4–10% zależnie od zadłużenia względem rocznych przychodów; limit długu 1,5 rocznych przychodów. */
    fun loanRate(club: Club): Double {
        val annual = revenueEstimate(club) * 52.0
        return (4.0 + 6.0 * (club.finance.debt / max(1.0, annual))).coerceIn(4.0, 10.0)
    }

    fun maxLoan(club: Club): Long = max(0L, (revenueEstimate(club) * 52 * 1.5).roundToLong() - club.finance.debt)

    fun takeLoan(club: Club, amount: Long, years: Int): Loan? {
        require(years in 3..10)
        if (amount <= 0 || amount > maxLoan(club)) return null
        val rate = loanRate(club)
        val r = rate / 100 / 52
        val n = years * 52
        val payment = (amount * r / (1 - (1 + r).pow(-n))).roundToLong()
        val loan = Loan(amount, rate, payment, n)
        club.finance.loans += loan
        club.record(FinanceItem.LOAN_IN, amount)
        return loan
    }

    // ---------- Budowy ----------

    fun moduleCost(club: Club, t: SeatType): Long = Economy.roundMoney(120_000 * priceLevel(club) * t.costMult)

    fun maxConstructions(club: Club) = if (club.reputation >= 60) 2 else 1

    /**
     * Budowa sektora: nowy sektor albo przebudowa istniejącego (nowy typ i liczba modułów). Sektor jest zamknięty
     * do końca budowy. Stadion miejski: trybuny rozbudowuje tylko miasto. Płatność z góry.
     */
    fun buildSector(club: Club, side: StandSide, index: Int, type: SeatType, modules: Int): String? {
        val stand = club.stadium.stands.first { it.side == side }
        if (club.stadium.municipal) return "Stadion miejski: o rozbudowę trybun trzeba wnioskować do miasta."
        if (club.constructions.size >= maxConstructions(club)) return "Klub może prowadzić najwyżej ${maxConstructions(club)} budowę naraz."
        if (index > stand.sectors.size || (index == stand.sectors.size && stand.sectors.size >= efm.model.Stand.MAX_SECTORS)) return "Trybuna ma już 6 sektorów."
        if (modules !in 1..12) return "Sektor ma od 1 do 12 modułów."
        if (club.constructions.any { it.side == side && it.sectorIndex == index }) return "Ten sektor jest już w budowie."
        val existing = stand.sectors.getOrNull(index)
        val added = if (existing != null && existing.type == type) max(0, modules - existing.modules) else modules
        val cost = moduleCost(club, type) * max(1, added) + (if (existing != null && existing.type != type) moduleCost(club, SeatType.STANDING) / 2 else 0)
        if (club.balance < cost) return "Brak środków: budowa kosztuje ${Economy.format(cost)}."
        club.record(FinanceItem.CONSTRUCTION, -cost)
        if (existing != null) existing.closed = true
        club.constructions += Construction("${type.label}, trybuna ${side.label}", cost, type.buildWeeks + max(0, modules - 2) / 2,
            side, index, type, modules)
        return null
    }

    private val facilityCosts: Map<Facility, (Int) -> Double> = mapOf(
        Facility.LIGHTS to { l -> doubleArrayOf(0.0, 400e3, 900e3, 1.5e6)[l] },
        Facility.PITCH to { l -> doubleArrayOf(0.0, 600e3, 1.5e6)[l] },
        Facility.SCREEN to { l -> doubleArrayOf(0.0, 200e3, 600e3)[l] },
        Facility.SHOP to { l -> 60e3 * l },
        Facility.CATERING to { l -> 60e3 * l },
        Facility.PARKING to { l -> doubleArrayOf(0.0, 0.0, 300e3, 1e6)[l] },
        Facility.TRAINING to { l -> 150e3 * l.toDouble().pow(1.6) },
        Facility.YOUTH to { l -> 120e3 * l.toDouble().pow(1.6) },
        Facility.MEDICAL to { l -> 200e3 * l },
    )

    fun facilityCost(club: Club, f: Facility): Long {
        val next = club.stadium.level(f, club) + 1
        return Economy.roundMoney(facilityCosts.getValue(f)(next) * priceLevel(club))
    }

    fun upgradeFacility(club: Club, f: Facility): String? {
        val next = club.stadium.level(f, club) + 1
        if (next > f.max) return "${f.label}: najwyższy poziom."
        if (club.constructions.size >= maxConstructions(club)) return "Klub może prowadzić najwyżej ${maxConstructions(club)} budowę naraz."
        if (club.constructions.any { it.facility == f }) return "${f.label}: budowa już trwa."
        val cost = facilityCost(club, f)
        if (club.balance < cost) return "Brak środków: ${Economy.format(cost)}."
        club.record(FinanceItem.CONSTRUCTION, -cost)
        club.constructions += Construction("${f.label}: poziom $next", cost, 4 + next * 2, facility = f)
        return null
    }

    private fun progressConstruction(club: Club) {
        val done = ArrayList<Construction>()
        for (c in club.constructions) {
            c.weeksLeft--
            if (c.weeksLeft > 0) continue
            done += c
            val f = c.facility
            if (f != null) {
                club.stadium.setLevel(f, club, club.stadium.level(f, club) + 1)
            } else {
                val stand = club.stadium.stands.first { it.side == c.side }
                val sector = stand.sectors.getOrNull(c.sectorIndex)
                if (sector == null) stand.sectors += Sector(c.newType!!, c.newModules)
                else { sector.type = c.newType!!; sector.modules = c.newModules; sector.closed = false }
                club.stadiumCapacity = club.stadium.nominalCapacity
            }
            if (club.id == game.userClubId) game.inbox.post(game.date, MessageType.FINANCE, "Budowa zakończona: ${c.label}")
        }
        club.constructions.removeAll(done.toSet())
    }

    // ---------- Kryzys i decyzje AI ----------

    /**
     * Kryzys (GDD: Kryzys finansowy): 8 tygodni na minusie – zarząd wymusza cięcia (AI zwalnia najdroższych zbędnych zawodników).
     * 26 tygodni na minusie i dług większy niż pół roku przychodów – 5 punktów ujemnych (raz w sezonie).
     */
    private fun crisis(club: Club, rng: Random) {
        val f = club.finance
        f.weeksNegative = if (club.balance < 0) f.weeksNegative + 1 else 0
        if (f.weeksNegative == 8 && club.id == game.userClubId) {
            game.inbox.post(game.date, MessageType.FINANCE, "Zarząd: saldo ujemne od 8 tygodni",
                "Zarząd oczekuje sprzedaży zawodników albo cięcia kosztów. Dalsze straty grożą ujemnymi punktami.")
        }
        if (f.weeksNegative >= 8 && club.id != game.userClubId && f.weeksNegative % 2 == 0) {
            val seniors = world.squad(club).filter { !it.isYouth }
            if (seniors.size > 22) {
                // Za darmo odchodzą tylko zawodnicy 24+; młodych klub w kryzysie sprzedaje taniej (askingPrice). Wcześniej
                // kluby z ujemnym saldem oddawały za darmo ok. 120 młodych zawodników (CA 115+) rocznie.
                val victim = seniors.filter { p -> p.age >= 24 && seniors.count { it.mainPosition == p.mainPosition } > (Lifecycle.TEMPLATE[p.mainPosition] ?: 0) }
                    .maxByOrNull { it.contract?.wage ?: 0 }
                if (victim != null) game.market.release(victim, game.date, compensation = false)
            }
        }
        if (f.weeksNegative >= 26 && !f.deductedThisSeason && club.balance < -revenueEstimate(club) * 26) {
            val ls = game.seasons[club.leagueId] ?: return
            if (ls.finished) return
            ls.table.deduct(club.id, 5)
            f.deductedThisSeason = true
            if (club.id == game.userClubId) game.inbox.post(game.date, MessageType.FINANCE, "Kara: −5 punktów za zadłużenie")
        }
    }

    /**
     * AI inwestuje nadwyżki: rozbudowa trybun przy pełnym stadionie (średnio ponad 90%) albo brakach licencyjnych,
     * potem ośrodek treningowy, akademia i centrum medyczne, gdy saldo przekracza pół roku przychodów.
     */
    private fun aiInvest(club: Club, rng: Random) {
        if (club.constructions.size >= maxConstructions(club) || rng.nextDouble() > 0.25) return
        val f = club.finance
        val revenue = revenueEstimate(club)
        val avgAtt = if (f.homeMatches > 0) f.attendanceSum.toDouble() / f.homeMatches else 0.0
        val full = f.homeMatches >= 4 && avgAtt > club.stadium.capacity * 0.9
        val league = world.league(club)
        val gaps = licenceGaps(club, league)
        if (!club.stadium.municipal && (full || gaps.any { it.startsWith("pojemność") || it.contains("stojące") || it.contains("zadaszonych") || it.contains("ławki") })) {
            val type = when {
                league.level == 1 -> SeatType.COVERED
                league.level == 2 -> SeatType.SEAT
                league.level == 3 -> SeatType.BENCH
                else -> SeatType.STANDING
            }
            // Najpierw przebudowa sektora gorszego typu, potem nowy sektor na najkrótszej trybunie.
            val worse = club.stadium.stands.flatMap { st -> st.sectors.withIndex().map { (i, s) -> Triple(st.side, i, s) } }
                .firstOrNull { (_, _, s) -> s.type.ordinal < type.ordinal && s.type != SeatType.AWAY && s.type != SeatType.VIP && !s.closed }
            val ok = if (worse != null && gaps.isNotEmpty()) buildSector(club, worse.first, worse.second, type, worse.third.modules) == null else false
            if (!ok) {
                val stand = club.stadium.stands.filter { it.sectors.size < efm.model.Stand.MAX_SECTORS }.minByOrNull { it.sectors.size } ?: return
                val modules = 2 + rng.nextInt(3)
                val cost = moduleCost(club, type) * modules
                if (club.balance < cost * 1.3 && gaps.isNotEmpty() && maxLoan(club) > cost) takeLoan(club, cost, 5)
                if (club.balance > cost * 1.3 || (gaps.isNotEmpty() && club.balance > cost)) buildSector(club, stand.side, stand.sectors.size, type, modules)
            }
            return
        }
        if (club.stadium.lights < licence(league).lights && club.balance > facilityCost(club, Facility.LIGHTS)) { upgradeFacility(club, Facility.LIGHTS); return }
        if (licence(league).heatedPitch && club.stadium.pitch == PitchType.NATURAL && club.balance > facilityCost(club, Facility.PITCH)) { upgradeFacility(club, Facility.PITCH); return }
        if (club.balance > revenue * 26) {
            val f2 = listOf(Facility.TRAINING, Facility.YOUTH, Facility.MEDICAL, Facility.SHOP, Facility.CATERING)
                .filter { club.stadium.level(it, club) < it.max }
                .minByOrNull { club.stadium.level(it, club).toDouble() / it.max } ?: return
            if (club.balance - facilityCost(club, f2) > revenue * 13) upgradeFacility(club, f2)
        }
    }

    /**
     * Licencje po awansach i spadkach (przed nowym sezonem): klub bez licencji gra na wynajętym stadionie
     * (frekwencja −40%, czynsz). Miasto modernizuje swój stadion z szansą 70%.
     */
    fun checkLicences(countryCode: String, rng: Random) {
        for (league in world.leaguesOf(countryCode)) for (id in league.clubIds) {
            val club = world.club(id)
            var gaps = licenceGaps(club, league)
            if (gaps.isNotEmpty() && club.stadium.municipal && rng.nextDouble() < 0.7) {
                cityModernise(club, league)
                gaps = licenceGaps(club, league)
            }
            val was = club.stadium.rented
            club.stadium.rented = gaps.isNotEmpty()
            if (club.id == game.userClubId && club.stadium.rented != was) {
                game.inbox.post(game.date, MessageType.FINANCE,
                    if (club.stadium.rented) "Brak licencji stadionowej: mecze na wynajętym obiekcie" else "Licencja stadionowa przyznana",
                    gaps.joinToString("\n"))
            }
        }
    }

    /** Miasto dostosowuje stadion do licencji: dobudowa i wymiana miejsc, oświetlenie, murawa (bez kosztów klubu). */
    private fun cityModernise(club: Club, league: League) {
        val l = licence(league)
        val s = club.stadium
        val type = if (league.level == 1) SeatType.COVERED else SeatType.SEAT
        if (l.seatedOnly) for (sec in s.sectors) if (sec.type == SeatType.STANDING || (league.level <= 2 && sec.type == SeatType.BENCH)) sec.type = type
        if (l.coveredShare > 0) for (sec in s.sectors) if (sec.type == SeatType.SEAT && s.nominal(SeatType.COVERED) < (s.nominal(SeatType.SEAT) + s.nominal(SeatType.COVERED)) * l.coveredShare) sec.type = SeatType.COVERED
        while (s.nominalCapacity < l.minCapacity) {
            val stand = s.stands.minBy { it.sectors.size }
            if (stand.sectors.size >= efm.model.Stand.MAX_SECTORS) { stand.sectors.maxBy { it.modules }.modules += 2; continue }
            stand.sectors += Sector(type, 3)
        }
        s.lights = max(s.lights, l.lights)
        if (l.heatedPitch && s.pitch == PitchType.NATURAL) s.pitch = PitchType.HEATED
        club.stadiumCapacity = s.nominalCapacity
    }

    companion object {
        /** Najwyższy poziom płac względem rynku (Premier League po kalibracji TV ok. 2–3). */
        const val MAX_WAGE_LEVEL = 5.0

        /** Prawa TV najwyższej ligi, średnio na klub rocznie (€). */
        val TV_TOP = mapOf(
            "ENG" to 165_000_000.0, "ESP" to 75_000_000.0, "GER" to 60_000_000.0, "ITA" to 55_000_000.0,
            "FRA" to 25_000_000.0, "POR" to 12_000_000.0, "TUR" to 10_000_000.0, "NED" to 7_000_000.0,
            "BEL" to 6_000_000.0, "RUS" to 4_000_000.0, "POL" to 3_600_000.0,
        )
        /** Drugi poziom (Championship z odprawami spadkowymi, 2. Bundesliga, I liga). */
        val TV_SECOND = mapOf(
            "ENG" to 9_000_000.0, "GER" to 14_000_000.0, "ESP" to 6_000_000.0, "ITA" to 4_000_000.0,
            "FRA" to 3_000_000.0, "POL" to 350_000.0,
        )
        val TV_THIRD = mapOf("ENG" to 1_000_000.0, "GER" to 1_000_000.0, "POL" to 50_000.0)
    }
}
