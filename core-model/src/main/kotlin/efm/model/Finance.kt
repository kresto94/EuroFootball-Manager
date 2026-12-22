package efm.model

import java.time.LocalDate

/** Pozycje tygodniowego bilansu (GDD: Przychody i koszty). */
enum class FinanceItem(val label: String, val income: Boolean) {
    TICKETS("Bilety", true),
    SEASON_TICKETS("Karnety", true),
    VIP("Loże VIP", true),
    CATERING("Gastronomia", true),
    SHOP("Sklep", true),
    TV("Prawa telewizyjne", true),
    SPONSOR("Sponsorzy", true),
    NAMING("Nazwa stadionu", true),
    SUBSIDY("Dotacja miejska", true),
    PRIZES("Nagrody krajowe", true),
    PRIZES_EUROPE("Nagrody europejskie", true),
    INJECTION("Właściciel: dopłaty i wypłaty", true),
    TRANSFERS_IN("Transfery (sprzedaż)", true),
    LOAN_IN("Kredyt (wypłata)", true),
    WAGES("Pensje zawodników", false),
    STAFF_WAGES("Pensje sztabu", false),
    MAINTENANCE("Utrzymanie stadionu", false),
    FACILITIES("Utrzymanie obiektów", false),
    MATCH_COSTS("Organizacja meczów", false),
    OPERATIONS("Koszty operacyjne", false),
    TRAVEL("Podróże", false),
    RENT("Czynsz", false),
    LOAN("Raty kredytów", false),
    CONSTRUCTION("Budowa", false),
    TRANSFERS_OUT("Transfery (zakup)", false),
    AGENTS("Prowizje agentów", false),
    BONUSES("Premie", false),
    FINES("Kary", false),
    COMPENSATION("Odprawy", false),
}

/** Kredyt bankowy: rata annuitetowa co tydzień. */
class Loan(val principal: Long, val ratePercent: Double, val weeklyPayment: Long, var weeksLeft: Int) {
    val remaining: Long get() = weeklyPayment * weeksLeft
}

enum class SponsorKind(val label: String) {
    FIXED("stała kwota"),
    PERFORMANCE("kwota z premią za wynik"),
    DEMANDING("wysoka kwota z wymogiem"),
}

/**
 * Sponsor główny. Premia: [bonus] za zajęcie miejsca nie niższego niż [targetPosition].
 * Wymóg: awans albo miejsce [targetPosition] do [deadline], inaczej kara [penalty].
 */
class SponsorDeal(
    val name: String,
    val kind: SponsorKind,
    val weekly: Long,
    val expires: LocalDate,
    val targetPosition: Int = 0,
    val bonus: Long = 0,
    val penalty: Long = 0,
    val deadline: LocalDate? = null,
)

/** Umowa na nazwę stadionu (3–5 lat). */
class NamingDeal(val sponsor: String, val weekly: Long, val expires: LocalDate)

class ClubFinance {
    val week = LongArray(FinanceItem.entries.size)
    val season = LongArray(FinanceItem.entries.size)
    /** Bilans poprzedniego sezonu (raporty, zarząd). */
    val lastSeason = LongArray(FinanceItem.entries.size)
    var lastAverageAttendance = 0
    /** Poziom płac klubu (mnożnik pensji rynkowej); dostosowuje się co sezon do udziału pensji w przychodzie. */
    var wageLevel = 1.0
    /** Kibice i miejsca VIP w chwili kalibracji sponsora. */
    var sponsorFans = 0
    var sponsorVip = 0
    /** Ostatnie 12 zamkniętych tygodni (najnowszy na końcu). */
    val history = ArrayDeque<LongArray>()
    var weeksNegative = 0
    val loans: MutableList<Loan> = mutableListOf()
    var sponsor: SponsorDeal? = null
    var naming: NamingDeal? = null
    /** Ceny biletów (€) według [SeatType.ordinal]. */
    val prices = DoubleArray(SeatType.entries.size)
    var seasonTickets = 0
    var seasonTicketPrice = 0.0
    /** Frekwencja ostatniego meczu u siebie i średnia w sezonie. */
    var lastAttendance = 0
    var attendanceSum = 0L
    var homeMatches = 0
    /** Ceny ustala asystent (domyślnie tak, także u gracza). */
    var autoPrices = true
    /** Sponsor stały (z kalibracji przy starcie): podstawa ofert sponsorskich. */
    var sponsorBase = 0L
    var sponsorReputation = 0
    /** Ujemne punkty już nałożone w tym sezonie. */
    var deductedThisSeason = false

    val debt: Long get() = loans.sumOf { it.remaining }

    /** Średni tygodniowy przychód bez transferów i kredytów (ostatnie tygodnie). */
    fun averageRevenue(): Long {
        if (history.isEmpty()) return 0
        return history.sumOf { w -> FinanceItem.entries.filter { it.income && it != FinanceItem.TRANSFERS_IN && it != FinanceItem.LOAN_IN }.sumOf { w[it.ordinal] } } / history.size
    }

    fun closeWeek() {
        history.addLast(week.copyOf())
        while (history.size > 12) history.removeFirst()
        week.fill(0)
    }
}
