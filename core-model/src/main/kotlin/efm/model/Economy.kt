package efm.model

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Pensje, wartości rynkowe i przychody (euro). Krzywe dobrane tak, by średnia pensja w Ekstraklasie
 * wynosiła ok. 2,2 tys. €/tydz., w Premier League ok. 60 tys., a w IV lidze kilkadziesiąt euro.
 */
object Economy {
    /** CA, jakiego klub o danej reputacji oczekuje od podstawowego zawodnika (jak w generatorze świata). */
    fun referenceCa(reputation: Int): Double = 40.0 + reputation * 1.1

    /** Rynkowa pensja tygodniowa zawodnika o danym CA w lidze o tym samym poziomie. */
    fun baseWage(ca: Double): Double {
        val w = when {
            ca <= 115 -> 2200.0 * exp(0.08 * (ca - 115))
            ca <= 150 -> 2200.0 * exp(0.1177 * (ca - 115))
            else -> 2200.0 * exp(0.1177 * 35) * exp(0.04 * (ca - 150))
        }
        return max(40.0, w)
    }

    /** Pensja, jakiej zawodnik oczekuje w danym klubie: bogatszy klub płaci więcej za ten sam poziom. */
    fun marketWage(p: Player, club: Club): Int {
        val ref = referenceCa(club.reputation)
        val base = baseWage(ref) * exp(0.06 * (p.ca - ref))
        val age = when {
            p.age <= 18 -> 0.35
            p.age <= 20 -> 0.6
            p.age <= 22 -> 0.85
            else -> 1.0
        }
        return roundWage(max(30.0, base * age * club.finance.wageLevel))
    }

    /** Pensja juniora U19 (stypendium). */
    fun youthWage(club: Club): Int = roundWage(max(20.0, baseWage(referenceCa(club.reputation)) * 0.08))

    /** Pensja tygodniowa członka sztabu. */
    fun staffWage(s: Staff, club: Club): Int {
        val base = baseWage(referenceCa(club.reputation))
        val roleF = when (s.role) {
            StaffRole.MANAGER -> 1.3
            StaffRole.ASSISTANT -> 0.4
            StaffRole.COACH, StaffRole.GK_COACH, StaffRole.FITNESS_COACH, StaffRole.YOUTH_HEAD -> 0.2
            StaffRole.PHYSIO, StaffRole.SCOUT, StaffRole.YOUTH_COACH -> 0.14
        }
        val quality = exp(0.08 * (s.rating() - 10))
        return roundWage(max(25.0, base * roleF * quality))
    }

    /**
     * Wartość rynkowa: roczna pensja rynkowa × mnożnik poziomu × wiek i potencjał × długość kontraktu.
     * Średnio: Ekstraklasa ok. 0,6 mln €, Premier League ok. 30 mln €.
     */
    fun value(p: Player, today: LocalDate): Long {
        val ca = p.ca.toDouble()
        val levelMult = 4.0 + 6.0 * ((ca - 100) / 80).coerceIn(0.0, 1.0)
        var v = baseWage(ca) * 52 * levelMult
        v *= when {
            p.age <= 21 -> 1.3
            p.age <= 27 -> 1.0
            p.age <= 30 -> 0.75
            p.age <= 32 -> 0.5
            else -> 0.25
        }
        if (p.age < 24) v *= 1.0 + (p.pa - p.ca).coerceAtLeast(0) / 100.0 * (24 - p.age) / 6.0
        // Reprezentant jest bardziej rozpoznawalny: +0,5% za występ, najwyżej +20%.
        v *= 1.0 + minOf(p.caps, 40) * 0.005
        // Powyżej 100 mln € wartość rośnie o połowę wolniej.
        if (v > 100_000_000) v = 100_000_000 + (v - 100_000_000) * 0.5
        val c = p.contract
        if (c != null) {
            val years = c.daysLeft(today) / 365.0
            v *= when {
                years < 0.5 -> 0.35
                years < 1.0 -> 0.6
                years < 2.0 -> 0.85
                else -> 1.0
            }
        } else v *= 0.0
        return roundMoney(v)
    }

    /**
     * Tygodniowy przychód klubu (tymczasowo jedna kwota do czasu modułu finansów). Przy starcie to lista płac / 0,8,
     * potem skaluje się z reputacją tak jak pensje rynkowe (awans = więcej pieniędzy).
     */
    fun weeklyIncome(club: Club): Long {
        if (club.incomeBase <= 0) return (baseWage(referenceCa(club.reputation)) * 26 * 1.4).roundToLong()
        val scale = baseWage(referenceCa(club.reputation)) / baseWage(referenceCa(club.incomeReputation))
        return (club.incomeBase * scale).roundToLong()
    }

    /** Lata do końca kontraktu, licząc od dzisiaj. */
    fun yearsLeft(c: Contract, today: LocalDate): Double = ChronoUnit.DAYS.between(today, c.expires) / 365.0

    /** Data końca kontraktu: [years] sezonów od teraz, 30.06 albo 31.12 zależnie od kalendarza. */
    fun expiry(today: LocalDate, years: Int, calendar: SeasonCalendar): LocalDate = when (calendar) {
        SeasonCalendar.AUTUMN_SPRING -> {
            val firstEnd = if (today.monthValue <= 6) today.year else today.year + 1
            LocalDate.of(firstEnd + years - 1, 6, 30)
        }
        SeasonCalendar.SPRING_AUTUMN -> {
            val firstEnd = if (today.monthValue <= 6) today.year else today.year + 1
            LocalDate.of(firstEnd + years - 1, 12, 31)
        }
    }

    fun roundWage(w: Double): Int = when {
        w < 1000 -> (Math.round(w / 10.0) * 10).toInt()
        w < 10000 -> (Math.round(w / 50.0) * 50).toInt()
        else -> (Math.round(w / 500.0) * 500).toInt()
    }

    fun roundMoney(v: Double): Long = when {
        v < 10_000 -> Math.round(v / 500.0) * 500
        v < 1_000_000 -> Math.round(v / 5_000.0) * 5_000
        v < 10_000_000 -> Math.round(v / 50_000.0) * 50_000
        else -> Math.round(v / 500_000.0) * 500_000
    }

    fun format(v: Long): String = when {
        v >= 1_000_000 -> "%.1f mln €".format(v / 1_000_000.0)
        v >= 1_000 -> "%.0f tys. €".format(v / 1_000.0)
        else -> "$v €"
    }
}
