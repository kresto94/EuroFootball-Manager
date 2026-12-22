package efm.season

import efm.model.Attr
import efm.model.Economy
import efm.model.Hidden
import efm.model.Player
import efm.model.SquadRole
import efm.model.StaffAttr
import java.time.LocalDate
import kotlin.random.Random
import kotlin.math.min

/** Obietnica menedżera złożona zawodnikowi (GDD: Morale i obietnice). */
enum class PromiseKind(val label: String, val weeks: Int) {
    PLAYING_TIME("Więcej minut na boisku", 10),
    SALE("Zgoda na odejście przy dobrej ofercie", 20),
}

class Promise(val playerId: Int, val kind: PromiseKind, val made: LocalDate, val deadline: LocalDate)

/** Rozmowa menedżera z zawodnikiem. */
enum class MoraleTalk(val label: String) {
    PRAISE("Pochwal"),
    CALM("Porozmawiaj o roli"),
    PROMISE_TIME("Obiecaj więcej gry"),
    PROMISE_SALE("Obiecaj zgodę na odejście"),
}

/**
 * Morale zawodników (GDD: Morale): skala 1–7, co tydzień dąży do wartości docelowej, na którą składają się
 * minuty względem roli z kontraktu, wyniki klubu, pensja względem rynku, obietnice i nastrój liderów szatni.
 * Profesjonaliści reagują słabiej. Morale zmienia siłę w meczu o −4%..+4%.
 * Niskie morale kończy się prośbą o transfer; złamana obietnica – dużym spadkiem i, u lidera, nastrojem całej kadry.
 */
class MoraleSystem(private val game: Game) {
    private val world get() = game.world
    val promises = ArrayList<Promise>()
    /** Nastrój po wynikach klubu, −1..1 (wygładzony). */
    private val resultMood = HashMap<Int, Double>()
    /** Mecze klubu w bieżącym tygodniu. */
    private val weekMatches = HashMap<Int, Int>()
    /** Do tego dnia (epoch day) nie można znowu rozmawiać z zawodnikiem. */
    private val talkCooldown = HashMap<Int, Long>()

    fun expectedShare(role: SquadRole?): Double = when (role) {
        SquadRole.STAR -> 0.8
        SquadRole.FIRST_TEAM -> 0.6
        SquadRole.ROTATION, null -> 0.3
        SquadRole.BACKUP -> 0.1
        SquadRole.PROSPECT -> 0.1
    }

    /** Wynik meczu klubu: zwycięstwo podnosi nastrój, porażka obniża. */
    fun result(clubId: Int, goalDiff: Int) {
        val r = if (goalDiff > 0) 1.0 else if (goalDiff < 0) -1.0 else 0.0
        resultMood[clubId] = (resultMood[clubId] ?: 0.0) * 0.75 + r * 0.25
        weekMatches.merge(clubId, 1, Int::plus)
    }

    /**
     * Przed sezonem kluby AI ustalają role według hierarchii kadry (oczekiwania zawodników odpowiadają rzeczywistej pozycji);
     * u gracza role zmieniają się tylko przy nowym kontrakcie.
     */
    fun aiRoles() {
        val user = game.userClubId
        for (club in world.clubs) {
            if (club.id == user) continue
            val seniors = world.squad(club).filter { !it.isYouth && it.loan == null && it.contract != null }.sortedByDescending { it.ca }
            seniors.forEachIndexed { rank, p -> p.contract!!.role = game.market.roleFor(rank, p.age) }
        }
    }

    fun promiseOf(p: Player): Promise? = promises.firstOrNull { it.playerId == p.id }

    /**
     * Składniki wartości docelowej (przed tłumieniem przez Profesjonalizm): minuty względem roli, wyniki, pensja,
     * obietnica, prośba o transfer, niezadowolony lider szatni.
     */
    fun components(p: Player, unhappyLeaderClubs: Set<Int> = emptySet()): DoubleArray {
        val c = DoubleArray(7)
        if (p.clubId < 0) return c
        val club = world.club(p.clubId)
        // Strefa tolerancji ±0,1 udziału: drobne różnice w minutach nie zmieniają nastroju.
        val gap = p.playShare - expectedShare(p.contract?.role)
        c[0] = when {
            gap < -0.1 -> (gap + 0.1) * (3.5 + (p[Hidden.AMBITION] - 10) * 0.15)
            gap > 0.1 -> min(gap - 0.1, 0.3) * 1.5
            else -> 0.0
        }
        c[1] = (resultMood[p.clubId] ?: 0.0) * 1.2
        p.contract?.let { k ->
            val ratio = k.wage.toDouble() / Economy.marketWage(p, club).coerceAtLeast(1)
            if (ratio < 0.75) c[2] = -(0.75 - ratio) * 3.0 * p[Hidden.AMBITION] / 10.0
            else if (ratio > 1.3) c[2] = 0.3
        }
        if (promiseOf(p) != null) c[3] = 0.6
        // Kara za prośbę tylko u gracza (napięcie z menedżerem); u AI zawodnik po prostu jest na liście transferowej.
        if (p.transferRequest && p.clubId == game.userClubId) c[4] = -0.5
        if (p.clubId in unhappyLeaderClubs && p[Attr.LEADERSHIP] < 15) c[5] = -0.3
        c[6] = outgrown(p, club)
        return c
    }

    /** Średni poziom klubów w lidze, liczony raz w tygodniu (do ambicji zawodników). */
    private val leagueLevel = HashMap<Int, Double>()

    /**
     * Ambitny zawodnik (Ambicja 11+, do 30 lat), wyraźnie lepszy od swojego otoczenia (średnia poziomu klubu i ligi plus 12),
     * chce grać wyżej: do −2,2 morale. Tak najlepsi zawodnicy dominatora małej ligi trafiają na listę transferową i są
     * sprzedawani do mocniejszych lig, jak w rzeczywistości. Wcześniej jeden klub Ekstraklasy potrafił zdobyć 6 tytułów w 7 sezonach.
     */
    fun outgrown(p: Player, club: efm.model.Club): Double {
        if (p.age > 30 || p[Hidden.AMBITION] <= 10) return 0.0
        val league = leagueLevel[club.leagueId] ?: return 0.0
        val ref = 0.5 * game.lifecycle.clubLevel(club) + 0.5 * league
        val excess = ((p.ca - ref - 12.0) / 12.0).coerceIn(0.0, 1.0)
        val amb = ((p[Hidden.AMBITION] - 10) / 8.0).coerceIn(0.0, 1.0)
        return -2.2 * excess * amb
    }

    /** Wartość docelowa morale. */
    fun target(p: Player, unhappyLeaderClubs: Set<Int> = emptySet()): Double {
        if (p.clubId < 0) return 4.0
        val t = 4.0 + components(p, unhappyLeaderClubs).sum()
        // Profesjonalista: mniejsze wahania.
        return (4.0 + (t - 4.0) * (1.0 - (p[Hidden.PROFESSIONALISM] - 10) * 0.025)).coerceIn(1.0, 7.0)
    }

    /** Niedziela: minuty tygodnia, morale, prośby o transfer, terminy obietnic. */
    fun week(minutes: Map<Int, Int>, rng: Random) {
        val today = game.date
        val user = game.userClubId
        val leaders = HashSet<Int>()
        leagueLevel.clear()
        for (l in world.leagues) leagueLevel[l.id] = l.clubIds.map { game.lifecycle.clubLevel(world.club(it)) }.average()
        for (p in world.players) if (p.clubId >= 0 && !p.isYouth && p[Attr.LEADERSHIP] >= 15 && p.morale < 2.5) leaders += p.clubId
        for (p in world.players) {
            if (p.clubId < 0 || p.isYouth) { p.morale += (4.0 - p.morale) * 0.2; continue }
            val games = weekMatches[p.clubId] ?: 0
            if (games > 0) {
                val share = min(1.0, (minutes[p.id] ?: 0) / (90.0 * games))
                p.playShare = p.playShare * 0.85 + share * 0.15
            }
            p.morale = (p.morale + (target(p, leaders) - p.morale) * 0.25).coerceIn(1.0, 7.0)
            if (p.clubId == user) {
                if (!p.transferRequest && p.morale < 2.3 && rng.nextDouble() < 0.35 && promiseOf(p) == null) {
                    p.transferRequest = true
                    game.inbox.post(today, MessageType.MORALE, "${p.name} prosi o transfer",
                        "Morale: ${p.moraleLabel}. Porozmawiaj z nim albo poszukaj kupca.")
                } else if (p.transferRequest && p.morale > 4.3) p.transferRequest = false
            } else {
                // Klub AI: zawodnik niezadowolony trafia na listę transferową (niższa cena), zadowolony z niej schodzi.
                if (!p.transferRequest && p.morale < 2.3) p.transferRequest = true
                else if (p.transferRequest && p.morale > 3.0) p.transferRequest = false
            }
        }
        weekMatches.clear()
        checkPromises(today)
    }

    private fun checkPromises(today: LocalDate) {
        val user = game.userClubId
        for (pr in promises.toList()) {
            val p = world.playerOrNull(pr.playerId)
            if (p == null || p.clubId != user) { promises.remove(pr); continue }
            if (today.isBefore(pr.deadline)) continue
            promises.remove(pr)
            when (pr.kind) {
                PromiseKind.PLAYING_TIME ->
                    if (p.playShare >= expectedShare(p.contract?.role) - 0.05 || p.playShare >= 0.55) kept(p, pr) else broken(p, pr)
                PromiseKind.SALE -> kept(p, pr)
            }
        }
    }

    private fun kept(p: Player, pr: Promise) {
        p.morale = (p.morale + 0.5).coerceAtMost(7.0)
        game.inbox.post(game.date, MessageType.MORALE, "${p.name}: obietnica dotrzymana", "${pr.kind.label}. Zawodnik to docenia.")
    }

    private fun broken(p: Player, pr: Promise) {
        promises.remove(pr)
        p.morale = (p.morale - 2.0).coerceAtLeast(1.0)
        p.transferRequest = true
        var body = "${pr.kind.label}: obietnica niedotrzymana. Zawodnik prosi o transfer."
        if (p[Attr.LEADERSHIP] >= 15) {
            for (o in world.squad(world.club(p.clubId))) if (o.id != p.id && !o.isYouth) o.morale = (o.morale - 0.4).coerceAtLeast(1.0)
            body += " To lider szatni: spada morale całej kadry."
        }
        game.inbox.post(game.date, MessageType.MORALE, "${p.name}: złamana obietnica", body)
    }

    /** Gracz odrzucił ofertę: złamana obietnica odejścia, jeśli oferta była przyzwoita (co najmniej 90% wartości). */
    fun onBidRejected(p: Player, fee: Long) {
        val pr = promiseOf(p) ?: return
        if (pr.kind == PromiseKind.SALE && fee >= Economy.value(p, game.date) * 0.9) broken(p, pr)
    }

    /** Ile dni do kolejnej rozmowy z zawodnikiem (0 = można). */
    fun talkWait(p: Player): Long = maxOf(0L, (talkCooldown[p.id] ?: 0L) - game.date.toEpochDay())

    /** Rozmowa menedżera z zawodnikiem klubu gracza. Skuteczność zależy od Motywacji menedżera i charakteru zawodnika. */
    fun talk(p: Player, kind: MoraleTalk, rng: Random): String {
        require(p.clubId == game.userClubId) { "To nie jest zawodnik twojego klubu" }
        if (talkWait(p) > 0) return "${p.name} nie chce teraz kolejnej rozmowy (za ${talkWait(p)} dni)."
        talkCooldown[p.id] = game.date.toEpochDay() + 14
        val motivation = game.userManager?.get(StaffAttr.MOTIVATION) ?: 10
        // Bez znajomości języka kraju klubu rozmowa jest mniej skuteczna (80%).
        val chance = ((0.45 + (motivation - 10) * 0.03 + (p[Hidden.PROFESSIONALISM] - 10) * 0.01) * game.career.effectiveness()).coerceIn(0.15, 0.9)
        return when (kind) {
            MoraleTalk.PRAISE -> {
                if (p.form >= 7 || p.morale >= 4.5) { p.morale = (p.morale + 0.4).coerceAtMost(7.0); "${p.name} cieszy się z pochwały." }
                else { p.morale = (p.morale - 0.1).coerceAtLeast(1.0); "${p.name} uważa pochwałę za nieszczerą: ostatnio gra słabo." }
            }
            MoraleTalk.CALM -> if (rng.nextDouble() < chance) {
                p.morale = (p.morale + 0.6).coerceAtMost(7.0)
                if (p.morale > 3.0) p.transferRequest = false
                "${p.name} rozumie swoją rolę i jest spokojniejszy."
            } else {
                p.morale = (p.morale - 0.3).coerceAtLeast(1.0)
                "Rozmowa nie przekonała zawodnika (${p.name})."
            }
            MoraleTalk.PROMISE_TIME, MoraleTalk.PROMISE_SALE -> {
                if (promiseOf(p) != null) return "${p.name} ma już twoją obietnicę."
                val pk = if (kind == MoraleTalk.PROMISE_TIME) PromiseKind.PLAYING_TIME else PromiseKind.SALE
                promises += Promise(p.id, pk, game.date, game.date.plusWeeks(pk.weeks.toLong()))
                p.morale = (p.morale + 0.8).coerceAtMost(7.0)
                if (p.morale >= 3.0) p.transferRequest = false
                "Obietnica: ${pk.label} (do ${game.date.plusWeeks(pk.weeks.toLong())}). ${p.name} czeka na efekty."
            }
        }
    }
}
