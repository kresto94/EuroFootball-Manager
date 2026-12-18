package efm.season

import efm.model.Club
import efm.model.Contract
import efm.model.ContractTerms
import efm.model.Economy
import efm.model.Hidden
import efm.model.Player
import efm.model.SquadRole
import efm.model.Staff
import efm.model.StaffAttr
import efm.model.StaffRole
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Odpowiedź w negocjacjach kontraktowych. */
sealed class TalkResponse {
    data object Accepted : TalkResponse()
    data class Counter(val terms: ContractTerms, val message: String) : TalkResponse()
    /** Odrzucona oferta; rozmowy trwają, cierpliwość spadła. */
    data class Rejected(val message: String) : TalkResponse()
    /** Koniec rozmów: zerwane (cierpliwość, limit rund) albo niemożliwe. */
    data class Ended(val message: String) : TalkResponse()
}

enum class TalkKind { TRANSFER, FREE_AGENT, RENEWAL, PRE_CONTRACT }

/**
 * Negocjacje kontraktu zawodnika (GDD: Przebieg negocjacji). Maksymalnie 5 rund; każda oferta jest oceniana jako
 * „łączna wartość dla zawodnika” z wagami zależnymi od osobowości: najemnik patrzy na pensję i premię,
 * ambitny na rolę i klauzulę, lojalny na długość. Cierpliwość spada przy ofertach poniżej oczekiwań;
 * po zerwaniu zawodnik nie wraca do stołu przez 90 dni.
 */
class PlayerTalks internal constructor(
    private val game: Game,
    val player: Player,
    val club: Club,
    val kind: TalkKind,
    /** Kwota uzgodniona z klubem sprzedającym (tylko przy transferze). */
    val agreedFee: TransferOffer?,
) {
    private val market = game.market
    val demand: ContractTerms = market.demand(player, club, renewal = kind == TalkKind.RENEWAL)
    val maxRounds = 5
    var round = 0
        private set
    /** Cierpliwość 0..1; przy 0 rozmowy się kończą. */
    var patience: Double
        private set
    var finished = false
        private set
    var signed = false
        private set
    private var ask: ContractTerms = demand

    private val wageW: Double
    private val roleW: Double
    private val lengthW: Double
    private val clauseW: Double

    init {
        val loyalty = player[Hidden.LOYALTY]
        val ambition = player[Hidden.AMBITION]
        wageW = 0.45 + (20 - loyalty) / 40.0
        roleW = 0.15 + ambition / 50.0
        lengthW = 0.1 + loyalty / 50.0
        clauseW = if (demand.releaseClause != null) 0.1 + ambition / 80.0 else 0.0
        val agent = market.agent(player)
        val managerNeg = game.userManager?.get(StaffAttr.NEGOTIATION) ?: 10
        patience = (0.8 + (agent?.patience ?: 10) / 50.0) * (1 + (managerNeg - 10) * 0.03) * (1 + (agent?.relation ?: 0) * 0.02)
    }

    /** Oczekiwania pokazywane graczowi przed pierwszą ofertą (agent mówi wprost). */
    val opening: String
        get() = "Oczekiwania: ${demand.wage} €/tydz., ${demand.years} lata, rola: ${demand.role.label}" +
            (demand.releaseClause?.let { ", klauzula ok. ${Economy.format(it)}" } ?: "") +
            ", premia za podpis ${Economy.format(demand.signingBonus)}."

    /** Wartość oferty względem oczekiwań: 1.0 = dokładnie to, czego chce zawodnik. */
    fun score(t: ContractTerms): Double {
        val perWeek = t.wage + t.signingBonus / (52.0 * max(1, t.years)) + t.appearanceBonus * 0.6 + t.goalBonus * goalRate() +
            t.wage * t.yearlyRaise / 100.0 * (t.years - 1) / 2.0
        val askWeek = ask.wage + ask.signingBonus / (52.0 * max(1, ask.years))
        val wageS = min(1.3, perWeek / askWeek)
        val roleS = if (t.role.rank <= ask.role.rank) 1.0 else 1.0 - 0.18 * (t.role.rank - ask.role.rank)
        val lengthS = 1.0 - 0.1 * abs(t.years - ask.years)
        val want = ask.releaseClause
        val got = t.releaseClause
        val clauseS = when {
            want == null -> 1.0
            got == null -> 0.75
            got <= want * 1.2 -> 1.05
            else -> 0.9
        }
        return (wageS * wageW + roleS * roleW + lengthS * lengthW + clauseS * clauseW) / (wageW + roleW + lengthW + clauseW)
    }

    private fun goalRate(): Double = when (player.mainPosition.line) {
        efm.model.Line.ATT -> 0.4
        efm.model.Line.MID -> 0.15
        else -> 0.04
    }

    fun offer(t: ContractTerms): TalkResponse {
        check(!finished) { "Rozmowy zakończone" }
        val maxYears = if (player.age < 18) 3 else 5
        if (t.years !in 1..maxYears) return TalkResponse.Rejected("Kontrakt może trwać od 1 do $maxYears lat.")
        if (club.balance < t.signingBonus) return TalkResponse.Rejected("Klubu nie stać na taką premię za podpis.")
        if (club.id == game.userClubId) {
            val current = if (player.clubId == club.id) player.contract?.wage ?: 0 else 0
            val bill = game.world.squad(club).sumOf { (it.contract?.wage ?: 0).toLong() } - current + t.wage
            if (bill > game.board.wageBudget) return TalkResponse.Rejected("Zarząd nie zgadza się: pensje przekroczyłyby limit ${Economy.format(game.board.wageBudget)}/tydz.")
        }
        round++
        val s = score(t)
        if (s >= 0.995) return accept(t)
        if (round >= maxRounds) return end("Agent kończy rozmowy: nie doszliśmy do porozumienia w $maxRounds rundach.")
        patience -= (1.0 - s) * 1.6 + 0.05
        if (patience <= 0) return end("Zawodnik czuje się zlekceważony i zrywa rozmowy.")
        // Agent schodzi z oczekiwań o 3% na rundę, gdy rozmowy idą w dobrą stronę.
        if (s >= 0.85) {
            ask = ask.copy(wage = Economy.roundWage(max(t.wage.toDouble(), ask.wage * 0.97)), signingBonus = (ask.signingBonus * 0.9).toLong())
            return TalkResponse.Counter(ask, "Jesteśmy blisko. Kontrpropozycja: ${ask.wage} €/tydz., ${ask.years} lata, rola: ${ask.role.label}.")
        }
        return TalkResponse.Rejected(if (s < 0.7) "Ta oferta to nieporozumienie." else "Oferta jest wyraźnie poniżej oczekiwań.")
    }

    private fun end(msg: String): TalkResponse {
        finished = true
        player.talksBlockedUntil = game.date.toEpochDay() + 90
        market.agent(player)?.let { it.relation = max(-10, it.relation - 1) }
        return TalkResponse.Ended(msg)
    }

    private fun accept(t: ContractTerms): TalkResponse {
        finished = true
        signed = true
        market.agent(player)?.let { it.relation = min(10, it.relation + 1) }
        val today = game.date
        when (kind) {
            TalkKind.RENEWAL -> {
                club.record(efm.model.FinanceItem.BONUSES, -t.signingBonus)
                val cal = game.world.countries.getValue(club.countryCode).calendar
                player.contract = Contract.from(t, Economy.expiry(today, t.years, cal))
                market.renewalsByUser++
            }
            TalkKind.PRE_CONTRACT -> {
                player.preContractClubId = club.id
                player.preContract = t
                game.inbox.post(today, MessageType.TRANSFER_DONE, "${player.name} podpisał umowę wstępną",
                    "Dołączy po wygaśnięciu obecnego kontraktu (${player.contract?.expires}).")
            }
            TalkKind.FREE_AGENT -> market.complete(player, club, TransferOffer(0), t, today)
            TalkKind.TRANSFER -> market.complete(player, club, agreedFee!!, t, today)
        }
        return TalkResponse.Accepted
    }
}

/** Rozmowy z klubem sprzedającym: maks. 3 rundy, potem rozmowy kontraktowe z zawodnikiem. */
class ClubTalks internal constructor(private val game: Game, val player: Player, val buyer: Club) {
    var round = 0
        private set
    var agreed: TransferOffer? = null
        private set
    var finished = false
        private set

    fun offer(o: TransferOffer): ClubResponse {
        check(!finished) { "Rozmowy zakończone" }
        if (o.fee > buyer.balance * 1.0 && o.installmentMonths == 0) return ClubResponse.Rejected("Klubu nie stać na taką kwotę.")
        val upfront = if (o.installmentMonths > 0) o.fee / 4 else o.fee
        if (buyer.id == game.userClubId && upfront > game.board.transferLeft) return ClubResponse.Rejected("Zarząd nie zgadza się: budżet transferowy to ${Economy.format(game.board.transferLeft)}.")
        round++
        val r = game.market.evaluate(player, o, game.date)
        when (r) {
            ClubResponse.Accepted -> { agreed = o; finished = true }
            is ClubResponse.Rejected -> if (round >= 3) finished = true
            is ClubResponse.Counter -> if (round >= 3) { finished = true; return ClubResponse.Rejected("Klub kończy rozmowy po 3 rundach. ${r.message}") }
        }
        return r
    }

    /** Po uzgodnieniu kwoty: rozmowy kontraktowe z zawodnikiem. */
    fun contractTalks(): PlayerTalks {
        val fee = checkNotNull(agreed) { "Kwota nie jest uzgodniona" }
        return PlayerTalks(game, player, buyer, TalkKind.TRANSFER, fee)
    }
}

/** Rozmowy ze sztabem: pensja, długość, maks. 3 rundy. Zatrudniony pracownik kosztuje odstępne (50% reszty kontraktu). */
class StaffTalks internal constructor(private val game: Game, val staff: Staff, val club: Club, val role: StaffRole) {
    val demand: ContractTerms
    var round = 0
        private set
    var finished = false
        private set
    private var patience = 1.0 + ((game.userManager?.get(StaffAttr.NEGOTIATION) ?: 10) - 10) * 0.03
    val compensation: Long

    init {
        val base = Economy.staffWage(staff, club) * (if (staff.clubId >= 0) 1.15 else 1.0)
        demand = ContractTerms(Economy.roundWage(base), if (staff.age >= 60) 1 else 2, SquadRole.FIRST_TEAM)
        val c = staff.contract
        compensation = if (staff.clubId >= 0 && c != null) c.wage * max(0L, c.daysLeft(game.date)) / 7 / 2 else 0
    }

    fun offer(t: ContractTerms): TalkResponse {
        check(!finished)
        if (club.balance < compensation) return TalkResponse.Ended("Klubu nie stać na odstępne (${Economy.format(compensation)}).")
        round++
        val s = min(1.3, t.wage.toDouble() / demand.wage) * 0.8 + (1.0 - 0.1 * abs(t.years - demand.years)) * 0.2
        if (s >= 0.995) {
            finished = true
            game.staffMarket.hire(staff, club, role, t, compensation)
            return TalkResponse.Accepted
        }
        patience -= (1.0 - s) * 1.8 + 0.05
        if (round >= 3 || patience <= 0) {
            finished = true
            return TalkResponse.Ended("${staff.name} rezygnuje z rozmów.")
        }
        return TalkResponse.Counter(demand, "Oczekuję ${demand.wage} €/tydz. na ${demand.years} lata.")
    }
}
