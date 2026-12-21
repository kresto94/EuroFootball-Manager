package efm.season

import efm.model.Club
import efm.model.Economy
import efm.model.PlayerLoan
import efm.model.Player
import java.time.LocalDate
import kotlin.random.Random

/** Warunki wypożyczenia proponowane przez klub. */
data class LoanOffer(val clubId: Int, val wageShare: Int, val optionFee: Long? = null)

/**
 * Wypożyczenia (GDD: Wypożyczenia): zawodnik do końca sezonu gra w innym klubie; kontrakt zostaje w klubie
 * macierzystym, który płaci część pensji. Opcja wykupu: klub wypożyczający może ją wykorzystać w trakcie
 * wypożyczenia (gracz) albo na jego końcu (AI); wykup obowiązkowy następuje sam.
 * Wypożyczony zawodnik nie jest na sprzedaż, nie przedłuża kontraktu w klubie wypożyczającym i nie może zostać zwolniony.
 */
class LoanMarket(private val game: Game) {
    private val world get() = game.world
    /** Zawodnicy aktualnie wypożyczeni. */
    val active = ArrayList<Int>()
    var started = 0
        private set
    var bought = 0
        private set

    fun loanedOut(club: Club): List<Player> = active.mapNotNull { world.playerOrNull(it) }.filter { it.loan?.parentClubId == club.id }

    /** Koniec wypożyczenia: koniec sezonu w kalendarzu klubu macierzystego, nie później niż koniec kontraktu. */
    private fun until(parent: Club, p: Player, today: LocalDate): LocalDate {
        val end = Economy.expiry(today, 1, world.countries.getValue(parent.countryCode).calendar)
        return p.contract?.expires?.let { if (it.isBefore(end)) it else end } ?: end
    }

    /** Pensja tygodniowa płacona przez klub, w którym zawodnik gra. */
    fun borrowerWage(p: Player): Long {
        val w = (p.contract?.wage ?: 0).toLong()
        val l = p.loan ?: return w
        return w * l.wageShare / 100
    }

    /** Tygodniowa dopłata klubów macierzystych do pensji wypożyczonych (klub → kwota). */
    fun parentWages(): Map<Int, Long> {
        val m = HashMap<Int, Long>()
        for (id in active) {
            val p = world.playerOrNull(id) ?: continue
            val l = p.loan ?: continue
            m.merge(l.parentClubId, (p.contract?.wage ?: 0).toLong() - borrowerWage(p), Long::plus)
        }
        return m
    }

    fun start(p: Player, borrower: Club, offer: LoanOffer, obligatory: Boolean = false) {
        require(p.clubId >= 0 && p.loan == null && p.clubId != borrower.id)
        val parent = world.club(p.clubId)
        val today = game.date
        parent.playerIds.remove(p.id)
        borrower.playerIds += p.id
        p.clubId = borrower.id
        p.loan = PlayerLoan(parent.id, until(parent, p, today), offer.wageShare, offer.optionFee, obligatory)
        p.transferRequest = false
        game.market.bids.values.removeIf { it.playerId == p.id }
        game.morale.promises.removeIf { it.playerId == p.id }
        active += p.id
        started++
        val user = game.userClubId
        if (user != null && (parent.id == user || borrower.id == user)) {
            game.inbox.post(today, MessageType.TRANSFER_DONE, "Wypożyczenie: ${p.name} (${parent.name} → ${borrower.name})",
                "Do ${p.loan!!.until}. Klub wypożyczający płaci ${offer.wageShare}% pensji." +
                    (offer.optionFee?.let { " Opcja wykupu: ${Economy.format(it)}${if (obligatory) " (obowiązkowa)" else ""}." } ?: ""))
        }
    }

    /** Powrót do klubu macierzystego. */
    private fun end(p: Player) {
        val l = p.loan ?: return
        if (p.clubId >= 0) world.club(p.clubId).playerIds.remove(p.id)
        p.loan = null
        active.remove(p.id)
        if (p.retired) return
        val parent = world.club(l.parentClubId)
        parent.playerIds += p.id
        p.clubId = parent.id
    }

    /** Wykup: koniec wypożyczenia i transfer za kwotę opcji; zawodnik przyjmuje warunki zbliżone do obecnych. */
    private fun buy(p: Player, fee: Long) {
        val borrower = world.club(p.clubId)
        end(p)
        game.market.complete(p, borrower, TransferOffer(fee), game.market.demand(p, borrower).let { it.copy(wage = maxOf(it.wage, p.contract?.wage ?: 0)) }, game.date)
        bought++
    }

    /** Codziennie: wypożyczenia kończące się dzisiaj (przed wygasaniem kontraktów). */
    fun day(today: LocalDate) {
        for (id in active.toList()) {
            val p = world.playerOrNull(id)
            if (p == null || p.retired || p.loan == null) { active.remove(id); p?.loan = null; continue }
            val l = p.loan!!
            if (l.until.isAfter(today)) continue
            val borrower = world.club(p.clubId)
            val user = game.userClubId
            val fee = l.optionFee
            when {
                fee != null && l.obligatory && borrower.balance >= fee -> buy(p, fee)
                fee != null && borrower.id != user && wantsToBuy(borrower, p, fee) -> buy(p, fee)
                else -> {
                    end(p)
                    if (user != null && (l.parentClubId == user || borrower.id == user))
                        game.inbox.post(today, MessageType.TRANSFER_DONE, "${p.name} wraca z wypożyczenia do ${world.club(l.parentClubId).name}")
                }
            }
        }
    }

    private fun wantsToBuy(borrower: Club, p: Player, fee: Long): Boolean =
        p.ca >= game.lifecycle.clubLevel(borrower) - 4 && fee <= game.market.transferBudget(borrower) && p.age <= 30

    /** Gracz wykorzystuje opcję wykupu wypożyczonego zawodnika. */
    fun exerciseOption(p: Player): String {
        val l = p.loan ?: return "Zawodnik nie jest wypożyczony."
        val fee = l.optionFee ?: return "Wypożyczenie nie ma opcji wykupu."
        if (p.clubId != game.userClubId) return "To nie jest zawodnik wypożyczony do twojego klubu."
        if (fee > game.board.transferLeft) return "Budżet transferowy (${Economy.format(game.board.transferLeft)}) nie wystarcza na wykup za ${Economy.format(fee)}."
        buy(p, fee)
        return "${p.name} wykupiony za ${Economy.format(fee)}."
    }

    // ---------- Gracz wypożycza ----------

    /** Czy klub macierzysty (AI) zgodzi się wypożyczyć zawodnika; null = tak, inaczej powód. */
    fun parentRefusal(p: Player, borrower: Club, offer: LoanOffer): String? {
        if (p.clubId < 0) return "Wolnego zawodnika się nie wypożycza: podpisz z nim kontrakt."
        if (p.loan != null) return "${p.name} jest już wypożyczony."
        if (p.isYouth) return "Junior z akademii nie jest do wypożyczenia."
        val parent = world.club(p.clubId)
        val rank = game.market.squadRank(p)
        val young = p.age <= 21
        if (rank < 11 && !(young && rank >= 7)) return "${parent.name} nie wypożycza zawodnika podstawowego składu."
        if (loanedOut(parent).size >= 6) return "${parent.name} ma już 6 zawodników na wypożyczeniach."
        val needShare = if (game.market.appeal(borrower) >= game.market.appeal(parent) - 8) 50 else 75
        if (offer.wageShare < needShare) return "${parent.name} chce, żebyś płacił co najmniej $needShare% pensji."
        offer.optionFee?.let { fee ->
            val asking = game.market.askingPrice(p, game.date) ?: return "${parent.name} nie zgadza się na opcję wykupu."
            if (fee < asking) return "${parent.name} zgodzi się na opcję wykupu od ${Economy.format(asking)}."
        }
        return null
    }

    fun requestLoan(p: Player, offer: LoanOffer): String {
        val user = world.club(checkNotNull(game.userClubId))
        if (!TransferWindows.isOpen(world.countries.getValue(user.countryCode), game.date)) return "Okno transferowe jest zamknięte."
        parentRefusal(p, user, offer)?.let { return it }
        val parent = world.club(p.clubId)
        // Zawodnik: młody chce grać i godzi się łatwiej; starszy – jak przy transferze.
        if (p.age > 23) game.market.refusalReason(p, user)?.let { return it }
        val wage = (p.contract?.wage ?: 0).toLong() * offer.wageShare / 100
        val bill = world.squad(user).sumOf { borrowerWage(it) }
        if (bill + wage > game.board.wageBudget) return "Zarząd nie zgadza się: limit pensji to ${Economy.format(game.board.wageBudget)}/tydz."
        start(p, user, offer)
        return "${p.name} wypożyczony z ${parent.name} do ${p.loan!!.until}."
    }

    /** Kluby AI zainteresowane wypożyczeniem zawodnika gracza (najwyżej 3), z warunkami. */
    fun offersFor(p: Player): List<LoanOffer> {
        if (p.loan != null || p.isYouth || p.clubId < 0) return emptyList()
        val parent = world.club(p.clubId)
        val today = game.date
        val rng = Random(world.seed + p.id * 31L + today.toEpochDay() / 7)
        val candidates = world.clubs.filter { c ->
            c.id != parent.id && TransferWindows.isOpen(world.countries.getValue(c.countryCode), today) &&
                world.squad(c).count { !it.isYouth } < Lifecycle.MAX_SENIORS &&
                game.lifecycle.clubLevel(c).let { lvl -> p.ca.toDouble() in (lvl - 6)..(lvl + 15) } &&
                game.market.appeal(c) <= game.market.appeal(parent) + 5
        }.shuffled(rng).take(3)
        return candidates.map { c ->
            val share = if (game.market.wageRoom(c) > (p.contract?.wage ?: 0)) 100 else if (c.balance > 0) 75 else 50
            val option = if (rng.nextDouble() < 0.35) game.market.askingPrice(p, today)?.let { Economy.roundMoney(it * 1.1) } else null
            LoanOffer(c.id, share, option)
        }
    }

    fun acceptOffer(p: Player, offer: LoanOffer): String {
        require(p.clubId == game.userClubId)
        val c = world.club(offer.clubId)
        if (!TransferWindows.isOpen(world.countries.getValue(c.countryCode), game.date)) return "Okno transferowe ${c.name} jest zamknięte."
        start(p, c, offer)
        return "${p.name} odchodzi na wypożyczenie do ${c.name}."
    }

    // ---------- AI ----------

    /** Dzień okna: klub AI z nadmiarem młodych zawodników wypożycza jednego do słabszego klubu, który go potrzebuje. */
    fun aiDay(today: LocalDate, rng: Random, open: Set<String>) {
        val user = game.userClubId
        for (club in world.clubs) {
            if (club.countryCode !in open || club.id == user || rng.nextDouble() > 0.02) continue
            if (loanedOut(club).size >= 4) continue
            val seniors = world.squad(club).filter { !it.isYouth && it.loan == null }.sortedByDescending { it.ca }
            if (seniors.size < 22) continue
            val p = seniors.drop(16).filter { it.age <= 22 && it.pa - it.ca >= 10 && it.injuryDays == 0 }.maxByOrNull { it.pa } ?: continue
            val league = world.league(club)
            val borrower = world.leaguesOf(club.countryCode).filter { it.level in league.level..league.level + 2 }
                .flatMap { it.clubIds }.map { world.club(it) }
                .filter { c ->
                    c.id != club.id && c.id != user && world.squad(c).count { !it.isYouth } < Lifecycle.MAX_SENIORS &&
                        game.lifecycle.clubLevel(c).let { lvl -> p.ca.toDouble() in (lvl - 5)..(lvl + 12) }
                }
                .shuffled(rng).firstOrNull() ?: continue
            val share = if (game.market.wageRoom(borrower) > (p.contract?.wage ?: 0)) 100 else 50
            // Co trzecie wypożyczenie AI ma opcję wykupu (cena wywoławcza +10%); wykup przy końcu, jeśli zawodnik pasuje i stać klub.
            val option = if (rng.nextDouble() < 0.33) game.market.askingPrice(p, today)?.let { Economy.roundMoney(it * 1.1) } else null
            start(p, borrower, LoanOffer(borrower.id, share, option))
        }
    }
}
