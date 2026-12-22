package efm.season

import efm.model.Club
import efm.model.Contract
import efm.model.ContractTerms
import efm.model.Economy
import efm.model.FinanceItem
import efm.model.Hidden
import efm.model.Player
import efm.model.Position
import efm.model.SquadRole
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.random.Random

/**
 * Oferta transferowa: kwota, raty (do 36 miesięcy, 25% z góry), procent od następnego transferu i premie warunkowe:
 * [appsBonus] po [appsTarget] występach w nowym klubie oraz [successBonus] za awans albo mistrzostwo kupującego.
 * Premie obowiązują 2 lata i przepadają, gdy zawodnik wcześniej odejdzie.
 */
data class TransferOffer(
    val fee: Long,
    val installmentMonths: Int = 0,
    val sellOnPercent: Int = 0,
    val appsBonus: Long = 0,
    val appsTarget: Int = 0,
    val successBonus: Long = 0,
) {
    init {
        require(fee >= 0 && installmentMonths in 0..36 && sellOnPercent in 0..50 && appsBonus >= 0 && successBonus >= 0)
        require(appsBonus == 0L || appsTarget in 1..100)
    }

    val hasAddOns: Boolean get() = appsBonus > 0 || successBonus > 0

    /** Opis premii do wiadomości. */
    fun addOnsText(): String = listOfNotNull(
        if (appsBonus > 0) "${Economy.format(appsBonus)} po $appsTarget występach" else null,
        if (successBonus > 0) "${Economy.format(successBonus)} za awans lub mistrzostwo" else null,
    ).joinToString(", ")
}

/** Premia warunkowa czekająca na spełnienie warunku. */
class AddOn(
    val playerId: Int, val sellerId: Int, val buyerId: Int,
    var appsBonus: Long, val appsTarget: Int, var successBonus: Long,
    val until: LocalDate,
)

/** Odpowiedź klubu sprzedającego. */
sealed class ClubResponse {
    data object Accepted : ClubResponse()
    data class Counter(val offer: TransferOffer, val message: String) : ClubResponse()
    data class Rejected(val reason: String) : ClubResponse()
}

/** Oferta klubu AI za zawodnika gracza, czekająca na odpowiedź (7 dni). */
class Bid(val id: Int, val playerId: Int, val buyerId: Int, var offer: TransferOffer, val date: LocalDate) {
    val expires: LocalDate = date.plusDays(7)
}

class Installment(val fromClub: Int, val toClub: Int, val amount: Long, val due: LocalDate)

data class TransferRecord(
    val date: LocalDate, val playerId: Int, val playerName: String,
    val fromClub: Int, val toClub: Int, val fee: Long, val free: Boolean,
)

/**
 * Rynek transferowy (GDD: Transfery między klubami, Okna i wolni zawodnicy).
 * AI kupuje na pozycje, na których ma braki albo najsłabszego podstawowego zawodnika; płaci cenę
 * wywoławczą klubu sprzedającego, a zawodnik musi chcieć przejść. Oferty za zawodników gracza
 * trafiają do jego skrzynki.
 */
class TransferMarket(private val game: Game) {
    private val world get() = game.world
    val history = ArrayDeque<TransferRecord>()
    val installments = mutableListOf<Installment>()
    val bids = LinkedHashMap<Int, Bid>()
    private var bidSeq = 0
    /** Premie warunkowe (pole dopisane w wersji z premiami: w starszym zapisie puste). */
    private var _addOns: ArrayList<AddOn>? = null
    val addOns: ArrayList<AddOn> get() = _addOns ?: ArrayList<AddOn>().also { _addOns = it }
    var addOnsPaid = 0L
        private set
    /** Liczniki od początku gry (harness, testy). */
    var transfers = 0
        private set
    var freeSignings = 0
        private set
    var renewals = 0
    var payRises = 0
        private set
    var releases = 0
        private set
    var renewalsByUser = 0
        internal set

    // ---------- Ceny i oceny ----------

    /** Miejsce zawodnika w hierarchii kadry seniorów (0 = najlepszy). */
    fun squadRank(p: Player): Int {
        if (p.clubId < 0) return 99
        return world.squad(world.club(p.clubId)).filter { !it.isYouth }.count { it.ca > p.ca }
    }

    /**
     * Cena wywoławcza klubu: wartość rynkowa × znaczenie w kadrze. Null = klub nie sprzedaje
     * (kluczowy zawodnik w zimowym oknie, czyli w trakcie sezonu).
     */
    fun askingPrice(p: Player, today: LocalDate): Long? {
        if (p.clubId < 0) return 0
        if (p.loan != null) return null
        val seller = world.club(p.clubId)
        val rank = squadRank(p)
        // Nowy nabytek (mniej niż rok w klubie) nie jest na sprzedaż: koniec z przerzucaniem gwiazd między klubami.
        if (today.toEpochDay() - p.joinedDay < 365) return null
        val midSeason = !isSummer(world.countries.getValue(seller.countryCode), today)
        if (midSeason && rank < 3 && !p.isYouth) return null
        var price = max(2_000.0, Economy.value(p, today).toDouble())
        price *= when {
            p.isYouth -> 1.25
            rank < 3 -> 1.6
            rank < 11 -> 1.3
            rank < 18 -> 1.05
            else -> 0.85
        }
        if (seller.balance < 0) price *= if (seller.finance.weeksNegative >= 8 && seller.id != game.userClubId) 0.7 else 0.85
        // Zawodnik z prośbą o transfer (klub AI): niższa cena.
        if (p.transferRequest && seller.id != game.userClubId) price *= 0.85
        // Rynek gwiazd: powyżej 150 mln € cena rośnie o połowę wolniej (rekord świata to ok. 220 mln €).
        if (price > 150_000_000) price = 150_000_000 + (price - 150_000_000) * 0.5
        return Economy.roundMoney(price)
    }

    private fun isSummer(country: efm.model.Country, d: LocalDate) = when (country.calendar) {
        efm.model.SeasonCalendar.AUTUMN_SPRING -> d.monthValue in 6..8
        efm.model.SeasonCalendar.SPRING_AUTUMN -> d.monthValue in 1..3 || d.monthValue == 12
    }

    /**
     * Wartość oferty dla sprzedającego: raty obniżają ją o 2% na każde 6 miesięcy, procent od kolejnego transferu ją podnosi,
     * premie warunkowe liczą się w połowie (występy) i w ćwierci (awans lub mistrzostwo).
     */
    fun effectiveValue(o: TransferOffer, p: Player, today: LocalDate): Double =
        o.fee * (1 - 0.02 * o.installmentMonths / 6.0) + o.sellOnPercent / 100.0 * Economy.value(p, today) * 0.4 +
            o.appsBonus * 0.5 + o.successBonus * 0.25

    /** Ocena oferty przez klub AI. */
    fun evaluate(p: Player, offer: TransferOffer, today: LocalDate): ClubResponse {
        val clause = p.contract?.releaseClause
        if (clause != null && offer.fee >= clause && offer.installmentMonths == 0) return ClubResponse.Accepted
        val asking = askingPrice(p, today)
            ?: return ClubResponse.Rejected("Klub nie sprzedaje kluczowego zawodnika w trakcie sezonu.")
        val eff = effectiveValue(offer, p, today)
        return when {
            eff >= asking * 0.97 -> ClubResponse.Accepted
            eff >= asking * 0.6 -> {
                // Kontroferta zachowuje raty, procent i premie: klub podnosi tylko kwotę podstawową.
                val extras = effectiveValue(offer.copy(fee = 0), p, today)
                val fee = Economy.roundMoney(maxOf(asking * 0.5, (asking - extras) / (1 - 0.02 * offer.installmentMonths / 6.0)))
                val counter = offer.copy(fee = maxOf(fee, offer.fee))
                ClubResponse.Counter(counter, "Klub oczekuje ${Economy.format(counter.fee)}" +
                    (if (offer.hasAddOns || offer.installmentMonths > 0 || offer.sellOnPercent > 0) " przy tych samych pozostałych warunkach." else "."))
            }
            else -> ClubResponse.Rejected("Oferta jest daleko od oczekiwań klubu (${Economy.format(asking)}).")
        }
    }

    /** Czy zawodnik w ogóle rozmawia z klubem; null = tak, inaczej powód odmowy. */
    /**
     * Atrakcyjność klubu dla zawodnika: po połowie reputacja klubu i prestiż ligi (siła kraju, niżej o 14 na każdy poziom).
     * Dominator słabszej ligi, nawet z wysoką reputacją po sukcesach w Europie, przyciąga gorzej niż średniak z ligi silnej.
     */
    fun appeal(c: Club): Double {
        val league = world.league(c)
        val prestige = world.countries.getValue(c.countryCode).strength + 7.0 - 14.0 * (league.level - 1)
        return c.reputation * 0.5 + prestige * 0.5
    }

    fun refusalReason(p: Player, buyer: Club): String? {
        if (p.clubId == buyer.id) return null
        val threshold = -6.0 - (20 - p[Hidden.AMBITION]) * 0.6
        if (p.clubId < 0) {
            // Wolny zawodnik porównuje ofertę z klubem, z którego odszedł; z każdym tygodniem bez klubu godzi się na mniej.
            if (p.lastAppeal <= 0.0) return null
            return if (appeal(buyer) - p.lastAppeal < threshold - p.weeksFree * 0.6)
                "${p.name} czeka na ofertę z mocniejszej ligi (po dłuższym czasie bez klubu może zmienić zdanie)." else null
        }
        val current = world.club(p.clubId)
        val diff = appeal(buyer) - appeal(current)
        if (diff < threshold) return "${p.name} nie chce przejść do słabszego klubu."
        if (p[Hidden.LOYALTY] >= 16 && p.homegrownClubId == current.id && diff < 10) return "${p.name} jest przywiązany do swojego klubu."
        return null
    }

    /**
     * Oczekiwania kontraktowe zawodnika wobec klubu: pensja (rynkowa, nie mniej niż +10% obecnej przy zmianie klubu),
     * rola z przewidywanego miejsca w kadrze, długość według wieku, klauzula dla ambitnych w średnich klubach.
     */
    fun demand(p: Player, club: Club, renewal: Boolean = false): ContractTerms {
        var wage = Economy.marketWage(p, club).toDouble()
        val current = p.contract?.wage
        // Przedłużenie: zwykle +5%; klub ponad docelowym udziałem pensji proponuje stawkę rynkową, nawet niższą od obecnej.
        if (current != null) wage = if (renewal && game.finances.overWageTarget(club)) max(wage, current * 0.8) else max(wage, current * if (renewal) 1.05 else 1.1)
        // Przejście do mniej atrakcyjnego klubu lub ligi: zawodnik chce dopłaty (4% za każdy punkt różnicy).
        if (!renewal && p.clubId >= 0 && p.clubId != club.id) {
            val gap = appeal(world.club(p.clubId)) - appeal(club)
            if (gap > 0) wage *= 1 + 0.04 * gap
        } else if (!renewal && p.clubId < 0 && p.lastAppeal > 0.0) {
            // Wolny zawodnik też chce dopłaty za zejście ligę niżej, coraz mniejszej, im dłużej szuka klubu (zero po pół roku).
            val gap = (p.lastAppeal - appeal(club)) * max(0.0, 1.0 - p.weeksFree / 26.0)
            if (gap > 0) wage *= 1 + 0.04 * gap
        }
        wage *= 1 + (p[Hidden.AMBITION] - 10) * 0.015
        agent(p)?.let { wage *= 1 + (it.greed - 10) * 0.015 }
        // Klub AI ponad celem płac przedłuża bez podwyżki.
        if (renewal && current != null && club.id != game.userClubId && game.finances.overWageTarget(club)) wage = min(wage, current.toDouble())
        val rank = world.squad(club).filter { !it.isYouth && it.id != p.id }.count { it.ca > p.ca }
        val role = if (p.isYouth || p.age <= 19) SquadRole.PROSPECT else roleFor(rank, p.age)
        val years = when { p.age <= 28 -> 4; p.age <= 31 -> 3; else -> 2 }
        val clause = if (p[Hidden.AMBITION] >= 14 && club.reputation < 80) Economy.roundMoney(Economy.value(p, game.date).coerceAtLeast(10_000) * 2.0) else null
        val bonus = (wage * if (p.clubId < 0) 6 else 2).roundToLong()
        return ContractTerms(Economy.roundWage(wage), years, role, Economy.roundMoney(bonus.toDouble()), clause)
    }

    fun roleFor(rank: Int, age: Int): SquadRole = when {
        rank < 2 -> SquadRole.STAR
        rank < 11 -> SquadRole.FIRST_TEAM
        age <= 21 -> SquadRole.PROSPECT
        rank < 18 -> SquadRole.ROTATION
        else -> SquadRole.BACKUP
    }

    fun agent(p: Player) = if (p.agentId >= 0) world.agents.getOrNull(p.agentId) else null

    fun wageBill(club: Club): Long =
        world.squad(club).sumOf { game.loans.borrowerWage(it) } + world.staffOf(club).sumOf { (it.contract?.wage ?: 0).toLong() }

    /** Miejsce na pensje: 75% przychodu minus obecne pensje. */
    /** Miejsce na pensje przy zakupie AI: do celu ligi + 7 pkt proc. (najwyżej 75% przychodu; bogaty klub zawsze 75%). */
    fun wageRoom(club: Club): Long {
        // Klub na minusie kupuje tylko w granicach celu płac minus 3 pkt proc.; inaczej cel plus 3 pkt proc. (wcześniej plus 7,
        // przez co II liga dochodziła do 68–71% przychodu na pensje i 28% klubów kończyło rok na minusie).
        val share = when {
            rich(club) -> 0.75
            club.balance < 0 -> game.finances.wageTarget(club) - 0.03
            else -> min(0.75, game.finances.wageTarget(club) + 0.03)
        }
        return (game.finances.revenueEstimate(club) * share).roundToLong() - wageBill(club)
    }

    /** Budżet transferowy AI: 60% salda plus miesiąc przychodów; przy ujemnym saldzie – zero. */
    fun transferBudget(club: Club): Long {
        val income = game.finances.revenueEstimate(club)
        // Klub na minusie nie wydaje na kwoty odstępnego (wolni zawodnicy nadal możliwi).
        return if (club.balance < 0 && club.id != game.userClubId) 0 else max(0L, (club.balance * 0.6).roundToLong() + income * 4)
    }

    // ---------- Wykonanie ----------

    /**
     * Przeprowadza transfer: pieniądze (z góry albo 25% + raty), procent od kolejnego transferu dla poprzedniego klubu,
     * 5% solidarności dla klubu wychowawcy, prowizja agenta, premia za podpis, nowy kontrakt.
     */
    fun complete(p: Player, buyer: Club, offer: TransferOffer, terms: ContractTerms, today: LocalDate) {
        val sellerId = p.clubId
        val fee = offer.fee
        if (sellerId >= 0) {
            val seller = world.club(sellerId)
            if (offer.installmentMonths > 0) {
                val upfront = (fee * 0.25).roundToLong()
                pay(buyer, seller, upfront)
                val rest = fee - upfront
                val per = rest / offer.installmentMonths
                for (m in 1..offer.installmentMonths) {
                    val amount = if (m == offer.installmentMonths) rest - per * (m - 1) else per
                    installments += Installment(buyer.id, seller.id, amount, today.plusMonths(m.toLong()).withDayOfMonth(1))
                }
            } else pay(buyer, seller, fee)
            if (p.sellOnClubId >= 0 && p.sellOnClubId != sellerId && p.sellOnClubId != buyer.id) {
                pay(seller, world.club(p.sellOnClubId), fee * p.sellOnPercent / 100)
            }
            if (p.homegrownClubId >= 0 && p.homegrownClubId != sellerId && p.homegrownClubId != buyer.id) {
                pay(seller, world.club(p.homegrownClubId), fee / 20)
            }
            seller.playerIds.remove(p.id)
        } else {
            world.freeAgents.remove(p.id)
        }
        agent(p)?.let { a -> buyer.record(FinanceItem.AGENTS, -(if (fee > 0) (fee * a.commission).roundToLong() else (terms.wage * 52 * a.commission).roundToLong())) }
        buyer.record(FinanceItem.BONUSES, -terms.signingBonus)
        p.sellOnClubId = if (offer.sellOnPercent > 0 && sellerId >= 0) sellerId else -1
        p.sellOnPercent = if (p.sellOnClubId >= 0) offer.sellOnPercent else 0
        if (offer.hasAddOns && sellerId >= 0)
            addOns += AddOn(p.id, sellerId, buyer.id, offer.appsBonus, offer.appsTarget, offer.successBonus, today.plusYears(2))
        p.clubId = buyer.id
        p.clubApps = 0
        p.transferRequest = false
        p.joinedDay = game.date.toEpochDay()
        p.weeksFree = 0
        p.preContractClubId = -1
        p.preContract = null
        if (p.age >= 19) p.isYouth = false
        p.contract = Contract.from(terms, Economy.expiry(today, terms.years, world.countries.getValue(buyer.countryCode).calendar))
        buyer.playerIds += p.id
        bids.values.removeIf { it.playerId == p.id }

        if (sellerId >= 0) transfers++ else freeSignings++
        history.addLast(TransferRecord(today, p.id, p.name, sellerId, buyer.id, fee, sellerId < 0))
        while (history.size > 3000) history.removeFirst()
        val user = game.userClubId
        if (user != null && (buyer.id == user || sellerId == user)) {
            val from = if (sellerId >= 0) world.club(sellerId).name else "wolny zawodnik"
            game.inbox.post(today, MessageType.TRANSFER_DONE, "${p.name}: $from → ${buyer.name}",
                if (fee > 0) "Kwota: ${Economy.format(fee)}" else "Bez kwoty odstępnego")
        }
    }

    private fun pay(from: Club, to: Club, amount: Long) {
        from.record(FinanceItem.TRANSFERS_OUT, -amount)
        to.record(FinanceItem.TRANSFERS_IN, amount)
        if (from.id == game.userClubId) game.board.spent(amount)
        if (to.id == game.userClubId) game.board.earned(amount)
    }

    /** Raty płatne pierwszego dnia miesiąca. */
    fun processInstallments(today: LocalDate) {
        val due = installments.filter { !it.due.isAfter(today) }
        for (i in due) pay(world.club(i.fromClub), world.club(i.toClub), i.amount)
        installments.removeAll(due.toSet())
    }

    /** Zwolnienie zawodnika przez klub: odprawa 50% pozostałej pensji. */
    fun release(p: Player, today: LocalDate, compensation: Boolean = true) {
        if (p.clubId < 0 || p.loan != null) return
        val club = world.club(p.clubId)
        val c = p.contract
        if (compensation && c != null) club.record(FinanceItem.COMPENSATION, -(c.wage * max(0L, c.daysLeft(today)) / 7 / 2))
        club.playerIds.remove(p.id)
        bids.values.removeIf { it.playerId == p.id }
        p.lastAppeal = appeal(club)
        p.clubId = -1
        p.isYouth = false
        p.weeksFree = 0
        p.contract = null
        world.freeAgents += p.id
        releases++
    }

    // ---------- Wygasające kontrakty ----------

    /**
     * Kontrakty kończące się dzisiaj (30.06 albo 31.12). Umowa wstępna: przejście do nowego klubu.
     * Klub AI przedłuża przydatnych (zwykle 80%), resztę puszcza wolno. Juniorzy U19 dostają kolejny rok.
     */
    fun processExpiries(today: LocalDate, rng: Random) {
        val expiring = world.players.filter { it.contract?.expires == today }
        for (p in expiring) {
            if (p.preContractClubId >= 0) {
                val terms = p.preContract!!
                val target = world.club(p.preContractClubId)
                if (p.clubId >= 0) world.club(p.clubId).playerIds.remove(p.id) else world.freeAgents.remove(p.id)
                p.clubId = -1
                world.freeAgents += p.id
                complete(p, target, TransferOffer(0), terms, today.plusDays(1))
                continue
            }
            if (p.clubId < 0) { p.contract = null; continue }
            val club = world.club(p.clubId)
            val cal = world.countries.getValue(club.countryCode).calendar
            if (p.isYouth) {
                p.contract!!.expires = Economy.expiry(today.plusDays(1), 1, cal)
                continue
            }
            if (club.id == game.userClubId) {
                game.inbox.post(today, MessageType.CONTRACT, "${p.name} odchodzi: kontrakt wygasł")
                release(p, today, compensation = false)
                continue
            }
            val level = game.lifecycle.clubLevel(club)
            // Klub ponad celem płac zatrzymuje tylko kluczowych zawodników.
            val over = game.finances.overWageTarget(club)
            val useful = p.age <= 32 && (p.ca >= level - (if (over) 5 else 15) || (p.age <= 23 && p.pa - p.ca >= (if (over) 30 else 20)))
            if (useful && rng.nextDouble() < 0.8) {
                val d = demand(p, club, renewal = true)
                p.contract = Contract.from(d.copy(years = if (p.age >= 30) 1 + rng.nextInt(2) else d.years.coerceAtMost(3)),
                    Economy.expiry(today.plusDays(1), if (p.age >= 30) 1 else 2 + rng.nextInt(2), cal))
                renewals++
            } else {
                release(p, today, compensation = false)
            }
        }
    }

    /**
     * Klub AI, który płaci wyraźnie mniej niż docelowy udział pensji w przychodzie, daje przed sezonem podwyżki
     * (nowe warunki przy tej samej dacie końca kontraktu): najpierw najlepszym zawodnikom zarabiającym poniżej
     * stawki rynkowej klubu, aż roczna lista płac dojdzie do celu.
     */
    fun aiPayRises(club: Club, revenue: Long, target: Double) {
        var bill = world.squad(club).sumOf { (it.contract?.wage ?: 0).toLong() } * 52
        val limit = (revenue * target).roundToLong()
        for (p in world.squad(club).filter { !it.isYouth && it.contract != null && it.loan == null }.sortedByDescending { it.ca }) {
            if (bill >= limit) break
            val c = p.contract!!
            val market = Economy.marketWage(p, club)
            if (c.wage >= market * 0.9) continue
            val raise = min(market - c.wage, ((limit - bill) / 52).toInt())
            if (raise <= 0) break
            c.wage = Economy.roundWage((c.wage + raise).toDouble())
            bill += raise.toLong() * 52
            payRises++
        }
    }

    /** Pół roku przed końcem: lista zawodników gracza z kończącymi się kontraktami. */
    fun warnExpiring(today: LocalDate) {
        val user = game.userClubId ?: return
        val club = world.club(user)
        val soon = world.squad(club).filter { !it.isYouth && (it.contract?.daysLeft(today) ?: 999) in 0..183 }
        if (soon.isNotEmpty()) game.inbox.post(today, MessageType.CONTRACT, "Kończące się kontrakty: ${soon.size}",
            soon.joinToString("\n") { "${it.name} (${it.mainPosition.label}, ${it.age}) do ${it.contract!!.expires}" })
    }

    // ---------- AI ----------

    private var index: Map<Position, List<Player>> = emptyMap()
    private val movedToday = HashSet<Int>()

    /** Dzień okna: kluby AI z otwartym oknem kupują z prawdopodobieństwem ok. 8% dziennie. */
    fun aiDay(today: LocalDate, rng: Random) {
        val open = world.countries.values.filter { TransferWindows.isOpen(it, today) }.map { it.code }.toSet()
        if (open.isEmpty()) return
        index = world.players.asSequence()
            .filter { !it.retired && (!it.isYouth || it.age >= 17) && it.preContractClubId < 0 }
            .groupBy { it.mainPosition }
            .mapValues { (_, l) -> l.sortedBy { it.ca } }
        movedToday.clear()
        // Losowa kolejność: inaczej kluby utworzone jako pierwsze (Polska) codziennie wybierałyby z rynku przed resztą świata.
        for (club in world.clubs.shuffled(rng)) {
            if (club.countryCode !in open || club.id == game.userClubId) continue
            if (rng.nextDouble() < (if (rich(club)) 0.16 else 0.08)) tryBuy(club, today, rng)
        }
        game.loans.aiDay(today, rng, open)
        expireBids(today)
    }

    private fun rich(club: Club) = club.balance > game.finances.revenueEstimate(club) * 26

    private fun tryBuy(club: Club, today: LocalDate, rng: Random) {
        val seniors = world.squad(club).filter { !it.isYouth }
        if (seniors.size >= Lifecycle.MAX_SENIORS + 1) return
        // Bogaty klub (saldo ponad pół roku przychodów, np. po pucharach) celuje wyżej: wzmacnia skład, a nie tylko łata braki.
        val level = game.lifecycle.clubLevel(club) + (if (rich(club)) 6 else 0)
        // Pozycja z największą potrzebą: brak minimum albo słaby najlepszy zawodnik.
        var bestPos: Position? = null
        var bestNeed = 4.0
        var bestAt = 0.0
        for (pos in Position.entries) {
            val at = seniors.filter { it.mainPosition == pos }
            val top = at.maxOfOrNull { it.ca }?.toDouble() ?: 0.0
            val short = (Lifecycle.TEMPLATE[pos] ?: 0) - at.size
            val need = (level - top) + 15.0 * max(0, short)
            if (need > bestNeed) { bestNeed = need; bestPos = pos; bestAt = top }
        }
        val pos = bestPos ?: return
        val budget = transferBudget(club)
        val room = wageRoom(club)
        val short = seniors.count { it.mainPosition == pos } < (Lifecycle.TEMPLATE[pos] ?: 0)
        val lo = if (short) level - 20 else max(bestAt + 2, level - 20)
        val hi = level + 12
        val list = index[pos] ?: return
        var i = lowerBound(list, lo)
        var best: Player? = null
        var bestScore = Double.NEGATIVE_INFINITY
        var bestPrice = 0L
        var seen = 0
        // Próbka kandydatów z przedziału CA, żeby nie przeglądać całej listy.
        while (i < list.size && list[i].ca <= hi && seen < 400) {
            val p = list[i++]
            if (rng.nextDouble() > 0.5) continue
            seen++
            if (p.id in movedToday || p.clubId == club.id || p.injuryDays > 30 || p.age > 33 || p.retired) continue
            if (p.clubId >= 0 && appeal(world.club(p.clubId)) > appeal(club) + 6) continue
            // Klub AI nie sprzedaje, gdy zostałby z kadrą poniżej 22 seniorów albo bez minimum na pozycji.
            if (p.clubId >= 0 && p.clubId != game.userClubId && !p.isYouth) {
                val sellerSquad = world.squad(world.club(p.clubId)).filter { !it.isYouth }
                if (sellerSquad.size <= 22 || sellerSquad.count { it.mainPosition == pos } <= (Lifecycle.TEMPLATE[pos] ?: 0)) continue
            }
            if (refusalReason(p, club) != null) continue
            val price = askingPrice(p, today) ?: continue
            if (price > budget) continue
            val wage = demand(p, club).wage
            if (wage > room + 200) continue
            val score = p.ca + (if (p.age <= 23) (p.pa - p.ca) * 0.3 else 0.0) - (if (budget > 0) price.toDouble() / budget * 8 else 0.0) -
                (if (p.age >= 30) (p.age - 29) * 2.0 else 0.0)
            if (score > bestScore) { bestScore = score; best = p; bestPrice = price }
        }
        val target = best ?: return
        val terms = demand(target, club)
        if (target.clubId == game.userClubId) {
            if (bids.values.none { it.playerId == target.id }) {
                var offer = TransferOffer(Economy.roundMoney(bestPrice * (0.85 + 0.2 * rng.nextDouble())))
                // Co trzecia oferta: niższa kwota z góry plus premia za występy (czasem też za sukces).
                if (rng.nextDouble() < 0.33 && offer.fee >= 50_000) offer = TransferOffer(Economy.roundMoney(offer.fee * 0.88),
                    appsBonus = Economy.roundMoney(offer.fee * 0.2), appsTarget = 25,
                    successBonus = if (rng.nextDouble() < 0.4) Economy.roundMoney(offer.fee * 0.1) else 0)
                val bid = Bid(bidSeq++, target.id, club.id, offer, today)
                bids[bid.id] = bid
                game.inbox.post(today, MessageType.TRANSFER_BID, "${club.name} oferuje ${Economy.format(offer.fee)} za ${target.name}",
                    (if (offer.hasAddOns) "Premie: ${offer.addOnsText()}. " else "") + "Oferta ważna do ${bid.expires}.", bid.id)
            }
            return
        }
        val fee = if (target.clubId < 0) 0L else Economy.roundMoney(bestPrice * (0.95 + 0.15 * rng.nextDouble()))
        movedToday += target.id
        // Między klubami AI co czwarty transfer też ma premie (niższa kwota z góry, premia za występy i czasem za sukces).
        val offer = if (fee >= 50_000 && rng.nextDouble() < 0.25) TransferOffer(Economy.roundMoney(fee * 0.88),
            appsBonus = Economy.roundMoney(fee * 0.2), appsTarget = 25,
            successBonus = if (rng.nextDouble() < 0.4) Economy.roundMoney(fee * 0.1) else 0) else TransferOffer(fee)
        complete(target, club, offer, terms, today)
        // Za duża kadra po zakupie: AI zwalnia najsłabszego na pozycji z nadmiarem.
        if (world.squad(club).count { !it.isYouth } > Lifecycle.MAX_SENIORS) game.lifecycle.trimSquad(club, null, today)
    }

    private fun lowerBound(list: List<Player>, ca: Double): Int {
        var lo = 0
        var hi = list.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (list[mid].ca < ca) lo = mid + 1 else hi = mid
        }
        return lo
    }

    // ---------- Oferty za zawodników gracza ----------

    /**
     * Odpowiedź gracza na ofertę klubu AI. Kontroferta: AI przyjmuje do 125% ceny wywoławczej, inaczej się wycofuje.
     * Po akceptacji kwoty zawodnik negocjuje z kupującym sam (AI spełnia jego oczekiwania), chyba że odmówi.
     */
    fun respondToBid(bidId: Int, accept: Boolean, counterFee: Long? = null): String {
        val bid = bids[bidId] ?: return "Oferta wygasła."
        val p = world.playerOrNull(bid.playerId)
        // Zawodnik mógł już odejść (inna sprzedaż, umowa wstępna, rozwiązany kontrakt, emerytura): oferta przepada.
        if (p == null || p.clubId < 0 || p.clubId != game.userClubId) {
            bids.remove(bidId)
            return "Oferta nieaktualna: zawodnika nie ma już w Twoim klubie."
        }
        val buyer = world.club(bid.buyerId)
        val today = game.date
        if (!accept && counterFee == null) {
            game.morale.onBidRejected(p, bid.offer.fee + bid.offer.appsBonus / 2)
            bids.remove(bidId)
            return "Odrzucono ofertę ${buyer.name}."
        }
        if (counterFee != null) {
            val max = (askingPrice(p, today) ?: Economy.value(p, today)) * 1.25
            if (counterFee > max || counterFee > buyer.balance) {
                bids.remove(bidId)
                return "${buyer.name} wycofuje się z rozmów."
            }
            bid.offer = bid.offer.copy(fee = counterFee)
        }
        if (!TransferWindows.isOpen(world.countries.getValue(buyer.countryCode), today)) {
            bids.remove(bidId)
            return "Okno transferowe ${buyer.name} jest zamknięte."
        }
        refusalReason(p, buyer)?.let { bids.remove(bidId); return it }
        bids.remove(bidId)
        complete(p, buyer, bid.offer, demand(p, buyer), today)
        return "${p.name} przechodzi do ${buyer.name} za ${Economy.format(bid.offer.fee)}."
    }

    // ---------- Premie warunkowe ----------

    /** Niedziela: premie za występy po spełnieniu warunku; wygasłe albo nieaktualne (zawodnik odszedł) przepadają. */
    fun processAddOns(today: LocalDate) {
        val it = addOns.iterator()
        while (it.hasNext()) {
            val a = it.next()
            val p = world.playerOrNull(a.playerId)
            if (p == null || p.clubId != a.buyerId && p.loan?.parentClubId != a.buyerId || today.isAfter(a.until)) { it.remove(); continue }
            if (a.appsBonus > 0 && p.clubApps >= a.appsTarget) {
                payAddOn(a, a.appsBonus, "${p.name}: ${a.appsTarget} występów")
                a.appsBonus = 0
            }
            if (a.appsBonus == 0L && a.successBonus == 0L) it.remove()
        }
    }

    /** Koniec sezonu w kraju: premie za awans albo mistrzostwo kupującego. */
    fun seasonAddOns(countryCode: String, champions: Set<Int>, promoted: Set<Int>) {
        for (a in addOns) {
            if (a.successBonus <= 0) continue
            val buyer = world.club(a.buyerId)
            if (buyer.countryCode != countryCode || (a.buyerId !in champions && a.buyerId !in promoted)) continue
            val p = world.playerOrNull(a.playerId) ?: continue
            payAddOn(a, a.successBonus, "${p.name}: ${if (a.buyerId in champions) "mistrzostwo" else "awans"} ${buyer.name}")
            a.successBonus = 0
        }
        addOns.removeIf { it.appsBonus == 0L && it.successBonus == 0L }
    }

    private fun payAddOn(a: AddOn, amount: Long, why: String) {
        val buyer = world.club(a.buyerId)
        val seller = world.club(a.sellerId)
        pay(buyer, seller, amount)
        addOnsPaid += amount
        val user = game.userClubId
        if (user == a.buyerId || user == a.sellerId)
            game.inbox.post(game.date, MessageType.FINANCE, "Premia transferowa: ${Economy.format(amount)}", "$why (${buyer.name} → ${seller.name}).")
    }

    private fun expireBids(today: LocalDate) {
        bids.values.removeIf { b -> b.expires.isBefore(today) || world.playerOrNull(b.playerId)?.clubId.let { it == null || it != game.userClubId } }
    }

    /** Oferta wciąż do przyjęcia: istnieje, a zawodnik jest w klubie gracza. */
    fun bidValid(bidId: Int): Boolean {
        val b = bids[bidId] ?: return false
        val p = world.playerOrNull(b.playerId) ?: return false
        return p.clubId >= 0 && p.clubId == game.userClubId
    }
}
