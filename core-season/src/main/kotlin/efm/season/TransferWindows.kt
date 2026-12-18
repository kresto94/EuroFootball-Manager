package efm.season

import efm.model.Country
import efm.model.SeasonCalendar
import java.time.LocalDate

/**
 * Okna transferowe (GDD: Okna i wolni zawodnicy). Jesień–wiosna: 1.07–31.08 i 1.01–31.01.
 * Wiosna–jesień: przed sezonem 15.01–31.03 i w przerwie letniej 1.07–31.07.
 */
object TransferWindows {
    fun isOpen(country: Country, d: LocalDate): Boolean {
        val m = d.monthValue
        return when (country.calendar) {
            SeasonCalendar.AUTUMN_SPRING -> m == 7 || m == 8 || m == 1
            SeasonCalendar.SPRING_AUTUMN -> (m == 1 && d.dayOfMonth >= 15) || m == 2 || m == 3 || m == 7
        }
    }

    fun opensToday(country: Country, d: LocalDate) = isOpen(country, d) && !isOpen(country, d.minusDays(1))
    fun closesToday(country: Country, d: LocalDate) = isOpen(country, d) && !isOpen(country, d.plusDays(1))
}
