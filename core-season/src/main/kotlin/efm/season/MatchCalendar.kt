package efm.season

import efm.model.Country
import efm.model.SeasonCalendar
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.MonthDay
import java.time.temporal.TemporalAdjusters

/**
 * Daty kolejek. Kolejki grane w soboty; gdy sobót brakuje, dochodzą środy (kolejki w tygodniu).
 * Kraje z przerwą zimową nie grają od 10 grudnia do 25 lutego.
 */
object MatchCalendar {
    /** Okno sezonu, który zaczyna się w roku [year]. */
    fun window(country: Country, year: Int): Pair<LocalDate, LocalDate> = when (country.calendar) {
        SeasonCalendar.AUTUMN_SPRING -> LocalDate.of(year, 8, 1) to LocalDate.of(year + 1, 5, 31)
        SeasonCalendar.SPRING_AUTUMN -> LocalDate.of(year, 4, 1) to LocalDate.of(year, 11, 20)
    }

    /**
     * [blocked]: dni wyłączone (przerwy reprezentacyjne w dwóch najwyższych ligach). Gdy po wyłączeniu brakuje
     * terminów, liga gra także w te dni.
     */
    fun matchDates(country: Country, from: LocalDate, to: LocalDate, rounds: Int, blocked: (LocalDate) -> Boolean = { false }): List<LocalDate> {
        require(rounds > 0)
        val sat = days(from, to, DayOfWeek.SATURDAY).filter { allowed(country, it) }
        val wed = days(from, to, DayOfWeek.WEDNESDAY).filter { allowed(country, it) }
        val satFree = sat.filter { !blocked(it) }
        val wedFree = wed.filter { !blocked(it) }
        val ok = satFree.size + wedFree.size >= rounds
        val saturdays = if (ok) satFree else sat
        if (saturdays.size >= rounds) return spread(saturdays, rounds)
        val wednesdays = if (ok) wedFree else wed
        val extra = rounds - saturdays.size
        require(wednesdays.size >= extra) { "Za mało terminów dla ${country.name}: $rounds kolejek w $from..$to" }
        return (saturdays + spread(wednesdays, extra)).sorted()
    }

    fun allowed(country: Country, d: LocalDate): Boolean {
        if (!country.winterBreak || country.calendar != SeasonCalendar.AUTUMN_SPRING) return true
        val md = MonthDay.from(d)
        return md.isBefore(MonthDay.of(12, 10)) && md.isAfter(MonthDay.of(2, 25))
    }

    fun days(from: LocalDate, to: LocalDate, dow: DayOfWeek): List<LocalDate> {
        val out = ArrayList<LocalDate>()
        var d = from.with(TemporalAdjusters.nextOrSame(dow))
        while (!d.isAfter(to)) { out += d; d = d.plusWeeks(1) }
        return out
    }

    /** Wybiera [k] dat rozłożonych równomiernie (pierwsza i ostatnia zawsze w zestawie). */
    fun spread(dates: List<LocalDate>, k: Int): List<LocalDate> {
        if (k == 1) return listOf(dates.first())
        return (0 until k).map { i -> dates[Math.round(i * (dates.size - 1).toDouble() / (k - 1)).toInt()] }.distinct()
            .let { picked -> if (picked.size == k) picked else dates.take(k) }
    }
}
