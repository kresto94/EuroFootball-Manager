package efm.season

import efm.model.Economy
import efm.model.Facility
import efm.model.FinanceItem
import efm.model.OwnerType
import kotlin.math.max
import kotlin.math.roundToLong

/** Prośba menedżera do zarządu (GDD: Zarząd). Każdą można ponowić po 8 tygodniach. */
enum class BoardRequest(val label: String) {
    MORE_BUDGET("Większy budżet transferowy"),
    TO_WAGES("Przesuń 25% budżetu transferowego na pensje"),
    TO_TRANSFERS("Przesuń połowę wolnego limitu pensji na transfery"),
    TRAINING("Dofinansuj rozbudowę ośrodka treningowego"),
    YOUTH("Dofinansuj rozbudowę obiektów akademii"),
}

/**
 * Zarząd klubu gracza (GDD: Zarząd). Na początku sezonu ustala cel (miejsce w tabeli) i budżety: transferowy
 * i płacowy. Zaufanie 0–100 zależy od wyników względem celu, finansów i nastroju kibiców; poniżej 20 – zwolnienie.
 * Typ właściciela zmienia cierpliwość i budżet.
 */
class Board(private val game: Game) {
    private val world get() = game.world
    /** Cel: zajęcie miejsca nie niższego niż [targetPosition]. */
    var targetPosition = 0
        private set
    var objective = ""
        private set
    var transferBudget = 0L
        private set
    var transferSpent = 0L
        internal set
    /** Tygodniowy limit pensji zawodników. */
    var wageBudget = 0L
        private set
    var confidence = 60.0
        private set

    val transferLeft: Long get() = max(0L, transferBudget - transferSpent)

    /** Dzień (epoch day) ostatniej prośby każdego rodzaju (pole dopisane później: w starszym zapisie puste). */
    private var lastAsked: HashMap<BoardRequest, Long>? = null

    /** Dni do możliwej kolejnej prośby (0 = można prosić). */
    fun waitDays(r: BoardRequest): Long = max(0L, (lastAsked?.get(r) ?: Long.MIN_VALUE / 2) + 56 - game.date.toEpochDay())

    /**
     * Ocena prośby: zaufanie (0–1), typ właściciela (bogaty sponsor chętny, miasto oszczędne) i finanse klubu.
     * Ponad 0,65 – zgoda, poniżej 0,45 – odmowa, która dodatkowo irytuje zarząd (−2 zaufania).
     */
    private fun mood(): Double {
        val club = world.club(game.userClubId!!)
        val owner = when (club.owner) { OwnerType.BENEFACTOR -> 0.25; OwnerType.PRIVATE -> 0.05; OwnerType.FANS -> 0.0; OwnerType.CITY -> -0.1 }
        val income = game.finances.revenueEstimate(club)
        val money = when { club.balance < 0 -> -0.3; club.balance > income * 13 -> 0.15; else -> 0.0 }
        return confidence / 100.0 + owner + money
    }

    fun ask(r: BoardRequest): String {
        val club = world.club(checkNotNull(game.userClubId) { "Gracz nie prowadzi klubu" })
        if (waitDays(r) > 0) return "Zarząd wróci do tej sprawy za ${waitDays(r)} dni."
        (lastAsked ?: HashMap<BoardRequest, Long>().also { lastAsked = it })[r] = game.date.toEpochDay()
        val s = mood()
        fun refuse(why: String): String {
            if (s < 0.45) change(-2.0)
            return "Zarząd odmawia: $why" + if (s < 0.45) " Prośba zirytowała zarząd." else ""
        }
        val income = game.finances.revenueEstimate(club)
        return when (r) {
            BoardRequest.MORE_BUDGET -> {
                if (s < 0.65) return refuse("najpierw wyniki.")
                val amount = Economy.roundMoney(max(transferBudget * 0.3, income * 4.0))
                if (club.owner == OwnerType.BENEFACTOR) {
                    club.record(FinanceItem.INJECTION, amount)
                    transferBudget += amount
                    "Właściciel dokłada ${Economy.format(amount)} z własnej kieszeni na transfery."
                } else {
                    if (club.balance - transferLeft < amount) return refuse("klubu na to nie stać.")
                    transferBudget += amount
                    "Zarząd zwiększa budżet transferowy o ${Economy.format(amount)}."
                }
            }
            BoardRequest.TO_WAGES -> {
                val amount = Economy.roundMoney(transferLeft * 0.25)
                if (amount < 52_000) return "Za mały budżet transferowy, żeby coś przesunąć."
                transferBudget -= amount
                wageBudget += Economy.roundWage(amount / 52.0)
                "Limit pensji rośnie o ${Economy.format(Economy.roundWage(amount / 52.0).toLong())}/tydz., budżet transferowy maleje o ${Economy.format(amount)}."
            }
            BoardRequest.TO_TRANSFERS -> {
                val used = world.squad(club).sumOf { game.loans.borrowerWage(it) }
                val room = wageBudget - used
                if (room < 2_000) return "Nie ma wolnego limitu pensji do przesunięcia."
                val weekly = Economy.roundWage(room / 2.0).toLong()
                wageBudget -= weekly
                transferBudget += weekly * 52
                "Budżet transferowy rośnie o ${Economy.format(weekly * 52)}, limit pensji maleje o ${Economy.format(weekly)}/tydz."
            }
            BoardRequest.TRAINING, BoardRequest.YOUTH -> {
                val f = if (r == BoardRequest.TRAINING) Facility.TRAINING else Facility.YOUTH
                if (club.stadium.level(f, club) >= f.max) return "${f.label}: najwyższy poziom."
                if (s < 0.6) return refuse("teraz nie ma na to pieniędzy.")
                val cost = game.finances.facilityCost(club, f)
                val share = if (club.owner == OwnerType.BENEFACTOR || s >= 0.9) 1.0 else 0.5
                val grant = Economy.roundMoney(cost * share)
                club.record(FinanceItem.INJECTION, grant)
                game.finances.upgradeFacility(club, f)?.let { err ->
                    club.record(FinanceItem.INJECTION, -grant)
                    return "Nie da się rozpocząć budowy: $err"
                }
                "Zarząd finansuje ${(share * 100).toInt()}% budowy (${Economy.format(grant)}): ${f.label}, kolejny poziom."
            }
        }
    }

    private fun patience(): Double = when (world.club(game.userClubId!!).owner) {
        OwnerType.CITY -> 0.7
        OwnerType.FANS -> 0.85
        OwnerType.PRIVATE -> 1.0
        OwnerType.BENEFACTOR -> 1.4
    }

    /** Nowy sezon ligi klubu gracza: cel z oczekiwanego miejsca (według reputacji), budżety z salda i przychodów. */
    fun seasonStart() {
        val club = world.club(game.userClubId ?: return)
        val league = world.league(club)
        val expected = league.clubIds.sortedByDescending { world.club(it).reputation }.indexOf(club.id) + 1
        val n = league.clubIds.size
        targetPosition = when {
            league.level > 1 && expected <= league.promoted + 1 -> max(1, league.promoted)
            expected <= 2 -> expected
            else -> minOf(n - league.relegated.coerceAtLeast(1), expected + 2)
        }
        objective = when {
            league.level > 1 && targetPosition <= league.promoted -> "awans"
            targetPosition == 1 -> "mistrzostwo"
            targetPosition >= n - league.relegated - 1 -> "utrzymanie"
            else -> "miejsce w pierwszej $targetPosition"
        }
        val ownerK = when (club.owner) { OwnerType.BENEFACTOR -> 1.5; OwnerType.CITY -> 0.7; OwnerType.FANS -> 0.8; OwnerType.PRIVATE -> 1.0 }
        transferBudget = Economy.roundMoney(max(0.0, club.balance * 0.5 * ownerK))
        transferSpent = 0
        val players = world.squad(club).sumOf { (it.contract?.wage ?: 0).toLong() }
        wageBudget = Economy.roundWage(max(players * 1.08, game.finances.revenueEstimate(club) * 0.7)).toLong()
        game.inbox.post(game.date, MessageType.SEASON, "Zarząd: cel na sezon – $objective",
            "Budżet transferowy: ${Economy.format(transferBudget)}. Limit pensji: ${Economy.format(wageBudget)}/tydz.")
    }

    /** Po meczu gracza: zwycięstwo +1,5, remis 0, porażka −1,5 (zmniejszone, gdy klub jest powyżej celu). */
    fun afterMatch(goalsFor: Int, goalsAgainst: Int) {
        val ls = game.seasons[world.club(game.userClubId ?: return).leagueId] ?: return
        val pos = ls.table.standings().indexOfFirst { it.clubId == game.userClubId } + 1
        val ahead = pos <= targetPosition
        val d = when {
            goalsFor > goalsAgainst -> 1.5
            goalsFor == goalsAgainst -> 0.0
            else -> if (ahead) -0.7 else -1.5
        }
        change(d / patience())
    }

    /** Tydzień: finanse i kibice. Saldo ujemne −1, nastrój kibiców poniżej 30 −0,5, powyżej 70 +0,3. */
    fun week() {
        val club = world.club(game.userClubId ?: return)
        var d = 0.0
        if (club.balance < 0) d -= 1.0
        if (club.fanMood < 30) d -= 0.5 else if (club.fanMood > 70) d += 0.3
        change(d)
    }

    /** Koniec sezonu: każde miejsce lepiej od celu +6, gorzej −8; cel zrealizowany co najmniej +10. */
    fun seasonEnd(position: Int) {
        val diff = targetPosition - position
        change(if (diff >= 0) 10.0 + diff * 6 else diff * 8 / patience())
        game.inbox.post(game.date, MessageType.SEASON, "Zarząd: ocena sezonu",
            "Cel: $objective (miejsce $targetPosition), wynik: $position. Zaufanie: ${confidence.toInt()}/100.")
    }

    /** Wydatek transferowy gracza zmniejsza budżet; sprzedaż oddaje 50% wpływów do budżetu. */
    fun spent(fee: Long) { transferSpent += fee }
    fun earned(fee: Long) { transferSpent -= fee / 2 }

    private fun change(d: Double) {
        if (game.userClubId == null) return
        val before = confidence
        confidence = (confidence + d).coerceIn(0.0, 100.0)
        if (before >= 35 && confidence < 35) game.inbox.post(game.date, MessageType.SEASON, "Zarząd traci cierpliwość", "Zaufanie: ${confidence.toInt()}/100.")
        if (confidence < 20) game.sackUser()
    }

    fun reset() { confidence = 60.0 }

    /** Deklaracje z rozmowy kwalifikacyjnej: ambitniejszy cel (ujemne przesunięcie) i budżet transferowy × [budgetMult]. */
    fun declare(targetShift: Int, budgetMult: Double) {
        val club = world.club(game.userClubId ?: return)
        val n = world.league(club).clubIds.size
        if (targetShift != 0) {
            targetPosition = (targetPosition + targetShift).coerceIn(1, n)
            objective = if (targetPosition == 1) "mistrzostwo" else "miejsce w pierwszej $targetPosition"
        }
        transferBudget = Economy.roundMoney(transferBudget * budgetMult)
        if (targetShift != 0 || budgetMult != 1.0) game.inbox.post(game.date, MessageType.SEASON, "Zarząd przyjmuje twoje deklaracje",
            "Cel: $objective. Budżet transferowy: ${Economy.format(transferBudget)}.")
    }
}
