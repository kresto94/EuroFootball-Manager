package efm.model

import java.time.LocalDate

/** Rola w drużynie z kontraktu (GDD: Kontrakt zawodnika). Niższy [rank] = ważniejsza rola. */
enum class SquadRole(val label: String, val rank: Int) {
    STAR("gwiazda", 0),
    FIRST_TEAM("podstawowy", 1),
    ROTATION("rotacyjny", 2),
    BACKUP("rezerwowy", 3),
    PROSPECT("perspektywiczny", 4),
}

/** Licencja trenerska (GDD: Profil menedżera). */
enum class Licence(val label: String) {
    NONE("brak"), C("UEFA C"), B("UEFA B"), A("UEFA A"), PRO("UEFA Pro");

    fun next(): Licence = entries[minOf(ordinal + 1, PRO.ordinal)]

    companion object {
        /** Wymagana licencja menedżera: poziom 1 – Pro, 2 – A, 3 – B, niżej C. */
        fun requiredFor(leagueLevel: Int): Licence = when (leagueLevel) {
            1 -> PRO; 2 -> A; 3 -> B; else -> C
        }
    }
}

/**
 * Warunki kontraktu (zawodnik albo sztab). Kwoty w euro, pensja tygodniowa.
 * Kontrakty kończą się 30 czerwca (kalendarz jesień–wiosna) albo 31 grudnia (wiosna–jesień).
 */
data class ContractTerms(
    val wage: Int,
    val years: Int,
    val role: SquadRole = SquadRole.ROTATION,
    val signingBonus: Long = 0,
    /** Klauzula odstępnego; null = brak. */
    val releaseClause: Long? = null,
    /** Podwyżka co rok, w procentach. */
    val yearlyRaise: Int = 0,
    val appearanceBonus: Int = 0,
    val goalBonus: Int = 0,
)

class Contract(
    var wage: Int,
    var expires: LocalDate,
    var role: SquadRole,
    var releaseClause: Long? = null,
    var yearlyRaise: Int = 0,
    var appearanceBonus: Int = 0,
    var goalBonus: Int = 0,
) {
    fun daysLeft(today: LocalDate): Long = expires.toEpochDay() - today.toEpochDay()

    companion object {
        fun from(t: ContractTerms, expires: LocalDate) =
            Contract(t.wage, expires, t.role, t.releaseClause, t.yearlyRaise, t.appearanceBonus, t.goalBonus)
    }
}

/**
 * Wypożyczenie (GDD: Wypożyczenia): klub macierzysty, koniec (koniec sezonu), udział pensji płacony przez
 * klub wypożyczający (w procentach), opcja wykupu (kwota) i czy wykup jest obowiązkowy.
 */
class PlayerLoan(
    val parentClubId: Int,
    val until: LocalDate,
    val wageShare: Int,
    val optionFee: Long? = null,
    val obligatory: Boolean = false,
)

/** Agent zawodnika lub członka sztabu (GDD: Agenci). Cechy 1–20; relacja z graczem −10..+10. */
class Agent(val id: Int, val name: String, val greed: Int, val patience: Int, val influence: Int) {
    var relation: Int = 0
    /** Prowizja od transferu: 5–15% zależnie od chciwości. */
    val commission: Double get() = 0.05 + 0.10 * (greed - 1) / 19.0
}
