package efm.season

import efm.model.Club
import efm.model.ContractTerms
import efm.model.Economy
import efm.model.FinanceItem
import efm.model.Licence
import efm.model.Staff
import efm.model.StaffAttr
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.random.Random

/** Przeszłość piłkarska menedżera przy starcie bez klubu (GDD: Start gry). */
enum class ManagerBackground(val label: String, val reputation: Int, val quality: Double) {
    NONE("Bez przeszłości piłkarskiej", 5, 11.0),
    AMATEUR("Były zawodnik amator", 12, 10.5),
    PRO("Były zawodnik zawodowy", 25, 10.0),
    INTERNATIONAL("Były reprezentant", 40, 9.5),
}

/**
 * Menedżer z kreatora (GDD: Start gry). Pula punktów na atrybuty rośnie z przeszłością piłkarską i licencją:
 * baza + premia za karierę + premia za licencję. Wyższy start = łatwiejsza gra. Języki obce nie kosztują punktów
 * (działają w grze: bez języka kraju płaci się tłumaczowi).
 */
data class ManagerSetup(
    val firstName: String,
    val lastName: String,
    val birthDate: LocalDate,
    val birthCity: String,
    val birthRegion: String,
    val nationality: String,
    val extraLanguages: Set<String>,
    val licence: Licence,
    val background: ManagerBackground,
    val attrs: Map<StaffAttr, Int>,
) {
    val pool: Int get() = points(background, licence)
    val spent: Int get() = ATTRS.sumOf { attrs[it] ?: MIN_ATTR }
    val remaining: Int get() = pool - spent

    fun ageOn(d: LocalDate): Int = java.time.Period.between(birthDate, d).years

    /** Błąd do pokazania w kreatorze albo null, gdy wszystko się zgadza. */
    fun problem(today: LocalDate): String? = when {
        firstName.isBlank() || lastName.isBlank() -> "Podaj imię i nazwisko."
        ageOn(today) !in MIN_AGE..MAX_AGE -> "Wiek menedżera: $MIN_AGE–$MAX_AGE lat."
        extraLanguages.size > MAX_LANGUAGES -> "Najwyżej $MAX_LANGUAGES języki obce."
        ATTRS.any { (attrs[it] ?: MIN_ATTR) !in MIN_ATTR..MAX_ATTR } -> "Atrybuty: $MIN_ATTR–$MAX_ATTR."
        remaining < 0 -> "Za dużo wydanych punktów (${-remaining} ponad pulę)."
        else -> null
    }

    companion object {
        /** Atrybuty menedżera rozdzielane w kreatorze. */
        val ATTRS = listOf(
            StaffAttr.TACTICS, StaffAttr.MOTIVATION, StaffAttr.JUDGING_ABILITY, StaffAttr.JUDGING_POTENTIAL,
            StaffAttr.YOUTH, StaffAttr.NEGOTIATION, StaffAttr.DISCIPLINE,
        )
        const val MIN_ATTR = 3
        const val MAX_ATTR = 18
        const val MIN_AGE = 28
        const val MAX_AGE = 65
        const val MAX_LANGUAGES = 2
        const val BASE_POINTS = 62

        /** Premia do puli za przeszłość piłkarską. */
        fun backgroundBonus(b: ManagerBackground): Int = when (b) {
            ManagerBackground.NONE -> 0
            ManagerBackground.AMATEUR -> 3
            ManagerBackground.PRO -> 6
            ManagerBackground.INTERNATIONAL -> 9
        }

        /** Premia do puli za licencję trenerską. */
        fun licenceBonus(l: Licence): Int = when (l) {
            Licence.NONE -> 0; Licence.C -> 3; Licence.B -> 6; Licence.A -> 10; Licence.PRO -> 14
        }

        fun points(b: ManagerBackground, l: Licence): Int = BASE_POINTS + backgroundBonus(b) + licenceBonus(l)

        /** Równy podział całej puli na atrybuty. */
        fun balanced(b: ManagerBackground, licence: Licence): Map<StaffAttr, Int> {
            val pool = points(b, licence)
            val base = (pool / ATTRS.size).coerceIn(MIN_ATTR, MAX_ATTR)
            var rest = (pool - base * ATTRS.size).coerceAtLeast(0)
            return ATTRS.associateWith { a -> if (rest > 0 && base < MAX_ATTR) { rest--; base + 1 } else base }
        }
    }
}

/** Okres pracy w klubie albo reprezentacji (historia kariery). */
class CareerSpell(val clubId: Int, val nationalTeam: String?, val name: String, val countryCode: String, val from: LocalDate) {
    var to: LocalDate? = null
    var played = 0
    var won = 0
    var drawn = 0
    var lost = 0
    var endReason = ""
    val trophies = ArrayList<String>()
    override fun toString() = "$name ($from – ${to ?: "obecnie"}): $played meczów, $won-$drawn-$lost" +
        (if (trophies.isEmpty()) "" else "; trofea: ${trophies.joinToString()}") + (if (endReason.isEmpty()) "" else "; $endReason")
}

/** Oferta pracy: od klubu (wakat, przedłużenie) albo od federacji ([nationalTeam]). */
class JobOffer(
    val id: Int,
    val clubId: Int,
    val nationalTeam: String?,
    val terms: ContractTerms,
    /** Odstępne, które nowy klub płaci obecnemu. */
    val compensation: Long,
    val expires: LocalDate,
    val source: String,
    /** Deklaracje z rozmowy kwalifikacyjnej: przesunięcie celu (ujemne = ambitniej) i mnożnik budżetu transferowego. */
    val targetShift: Int = 0,
    val budgetMult: Double = 1.0,
)

class InterviewQuestion(val text: String, val answers: List<String>)

/** Rozmowa kwalifikacyjna: 3 pytania (cel, styl gry, budżet); deklaracje stają się oczekiwaniami zarządu. */
class Interview(val clubId: Int, val questions: List<InterviewQuestion>, internal val score: Double, internal val preferredStyle: Int)

sealed class ApplyResult {
    data class Rejected(val reason: String) : ApplyResult()
    class InterviewOffered(val interview: Interview) : ApplyResult()
}

sealed class JobResult {
    data class Hired(val description: String) : JobResult()
    /** Udana rozmowa kwalifikacyjna: oferta czeka w [ManagerCareer.offers]. */
    class Offered(val offer: JobOffer) : JobResult()
    data class Rejected(val reason: String) : JobResult()
    /** Praca w kraju z tła przy 8 aktywnych krajach: gracz wybiera kraj do przełączenia w tło. */
    data class NeedsDeactivation(val country: String, val candidates: List<String>) : JobResult()
    /** Reprezentacja z czołowej 30 wymaga odejścia z klubu: powtórz z resignClub = true. */
    data class NeedsResignation(val reason: String) : JobResult()
}

/**
 * Kariera menedżera gracza (GDD: Kariera menedżera): reputacja w każdym kraju i w Europie, języki, kursy licencji,
 * rynek pracy (wakaty, aplikacje, rozmowy, oferty przychodzące, odstępne, przedłużenia, zwolnienia), historia,
 * osiągnięcia, praca selekcjonera i emerytura.
 */
class ManagerCareer(private val game: Game) {
    private val world get() = game.world
    val repByCountry = HashMap<String, Double>()
    var repEurope = 0.0
        private set
    val languages = LinkedHashSet<String>()
    var learning: String? = null
        private set
    var learningWeeks = 0
        private set
    var course: Licence? = null
        private set
    var courseWeeks = 0
        private set
    /** Oszczędności menedżera (pensje), z nich płaci za kursy. */
    var savings = 0L
        private set
    val spells = ArrayList<CareerSpell>()
    val offers = ArrayList<JobOffer>()
    val achievements = LinkedHashSet<String>()
    /** Daty zdobycia osiągnięć (zapisy sprzed etapu 7: brak dat). */
    private var _achievementDates: HashMap<String, LocalDate>? = null
    fun achievedOn(title: String): LocalDate? = _achievementDates?.get(title)

    /** Nowe osiągnięcie: data i wiadomość w skrzynce (raz). */
    internal fun award(a: Achievement) {
        if (!achievements.add(a.title)) return
        (_achievementDates ?: HashMap<String, LocalDate>().also { _achievementDates = it })[a.title] = game.date
        game.inbox.post(game.date, MessageType.CAREER, "Osiągnięcie: ${a.title}", a.description)
    }
    var retired = false
        private set
    var hallOfFame: String? = null
        private set
    /** Wpis trafił już do galerii sław aplikacji (wspólnej dla karier). */
    var hallOfFameRecorded: Boolean = false
    var weeksUnemployed = 0
        private set
    private val applied = HashMap<Int, LocalDate>()
    private var offerSeq = 0
    private var seasonMatches = 0
    private var renewalAsked: LocalDate? = null

    private val manager: Staff? get() = game.userManager

    // ---------- Start ----------

    internal fun startAtClub(club: Club, nativeLanguages: Set<String>) {
        repByCountry[club.countryCode] = club.reputation.toDouble()
        repEurope = club.reputation * 0.6
        languages += nativeLanguages
        languages += language(manager!!.nationality)
        openSpell(club.id, null)
    }

    internal fun startUnemployed(background: ManagerBackground, nationality: String, nativeLanguages: Set<String>) {
        repByCountry[nationality] = background.reputation.toDouble()
        repEurope = background.reputation * 0.5
        languages += language(nationality)
        languages += nativeLanguages
        if (background == ManagerBackground.INTERNATIONAL) award(Achievements.EX_INTERNATIONAL)
    }

    // ---------- Reputacja ----------

    /** Reputacja w kraju: własna albo połowa europejskiej (+5 w kraju ojczystym). */
    fun rep(code: String): Double {
        val own = repByCountry[code] ?: 0.0
        val fromEurope = repEurope * 0.5 + (if (manager?.nationality == code) 5.0 else 0.0)
        return max(own, fromEurope)
    }

    private fun addRep(code: String, d: Double) {
        repByCountry[code] = (rep(code) + d).coerceIn(1.0, 100.0)
        val weight = world.countries[code]?.strength?.let { it / 90.0 } ?: 0.5
        repEurope = (repEurope + d * 0.35 * weight).coerceIn(1.0, 100.0)
        syncStaffRep()
    }

    private fun syncStaffRep() {
        val m = manager ?: return
        val club = game.userClubId?.let { world.club(it) }
        m.reputation = rep(club?.countryCode ?: m.nationality).roundToInt().coerceIn(1, 100)
    }

    // ---------- Języki ----------

    fun language(country: String): String = LANGUAGE[country] ?: country.lowercase()

    fun knowsLanguageOf(country: String) = language(country) in languages

    /** Skuteczność rozmów i odpraw w kraju klubu: 80% bez znajomości języka (GDD: Zmiana kraju). */
    fun effectiveness(): Double {
        val club = game.userClubId?.let { world.club(it) } ?: return 1.0
        return if (knowsLanguageOf(club.countryCode)) 1.0 else 0.8
    }

    /** Nauka języka: 26 tygodni w tej samej rodzinie co znany język, 52 w innej, 78 dla języków izolowanych. */
    fun languageWeeks(lang: String): Int {
        val family = FAMILY[lang] ?: return 78
        return if (languages.any { FAMILY[it] == family }) 26 else 52
    }

    fun startLanguage(country: String): String? {
        val lang = language(country)
        if (lang in languages) return "Znasz już ten język."
        if (learning != null) return "Uczysz się już innego języka."
        learning = lang
        learningWeeks = languageWeeks(lang)
        return null
    }

    // ---------- Licencje ----------

    fun courseCost(l: Licence): Long = when (l) { Licence.C -> 2_000; Licence.B -> 5_000; Licence.A -> 12_000; Licence.PRO -> 30_000; else -> 0 }
    fun courseLength(l: Licence): Int = when (l) { Licence.C -> 4; Licence.B -> 8; Licence.A -> 16; Licence.PRO -> 26; else -> 0 }

    fun startCourse(): String? {
        val m = manager ?: return "Brak menedżera."
        if (m.licence == Licence.PRO) return "Masz już najwyższą licencję."
        if (course != null) return "Kurs już trwa."
        val next = m.licence.next()
        val cost = courseCost(next)
        if (savings < cost) return "Kurs ${next.label} kosztuje ${Economy.format(cost)}, masz ${Economy.format(savings)}."
        savings -= cost
        course = next
        courseWeeks = courseLength(next)
        return null
    }

    // ---------- Rynek pracy ----------

    /** Wolne posady (klub bez menedżera), opcjonalnie w jednym kraju, od najlepszych. */
    fun vacancies(country: String? = null): List<Club> = world.clubs.filter {
        it.id != game.userClubId && world.manager(it) == null && (country == null || it.countryCode == country)
    }.sortedByDescending { it.reputation }

    /** Ocena kandydatury: reputacja wobec klubu, licencja, język, trofea, doświadczenie. */
    private fun evaluate(club: Club): Double {
        val m = manager ?: return -100.0
        val required = Licence.requiredFor(world.league(club).level)
        var s = rep(club.countryCode) - club.reputation
        s += when { m.licence >= required -> 3.0; m.licence.ordinal == required.ordinal - 1 -> -4.0; else -> -40.0 }
        s += if (knowsLanguageOf(club.countryCode)) 2.0 else -4.0
        s += spells.sumOf { it.trophies.size } * 1.5
        s += (m.experience - 8) * 0.4
        s += homeBonus(club)
        if (spells.lastOrNull()?.endReason?.startsWith("zwolniony") == true && spells.last().to?.isAfter(game.date.minusMonths(6)) == true) s -= 5
        return s
    }

    /** Klub z rodzinnego miasta chętniej zatrudnia swojego (+6), z rodzinnego regionu w kraju urodzenia +3. */
    fun homeBonus(club: Club): Double {
        val m = manager ?: return 0.0
        return when {
            m.birthCity != null && club.city == m.birthCity && club.countryCode == m.nationality -> 6.0
            m.birthRegion != null && club.region == m.birthRegion && club.countryCode == m.nationality -> 3.0
            else -> 0.0
        }
    }

    fun apply(clubId: Int): ApplyResult {
        val club = world.club(clubId)
        if (retired) return ApplyResult.Rejected("Jesteś na emeryturze.")
        if (world.manager(club) != null) return ApplyResult.Rejected("${club.name} nie szuka menedżera.")
        applied[clubId]?.let { if (it.plusDays(60).isAfter(game.date)) return ApplyResult.Rejected("Klub odrzucił już twoją kandydaturę (spróbuj po 60 dniach od ${it}).") }
        applied[clubId] = game.date
        val s = evaluate(club)
        val m = manager!!
        if (m.licence.ordinal < Licence.requiredFor(world.league(club).level).ordinal - 1)
            return ApplyResult.Rejected("Liga wymaga licencji ${Licence.requiredFor(world.league(club).level).label}; masz ${m.licence.label}.")
        if (s < -12) return ApplyResult.Rejected("Zarząd szuka kogoś z większą renomą (twoja reputacja w kraju: ${rep(club.countryCode).roundToInt()}, oczekiwana ok. ${club.reputation}).")
        val style = Random(world.seed + clubId * 31L).nextInt(3)
        return ApplyResult.InterviewOffered(Interview(clubId, QUESTIONS, s, style))
    }

    /** Odpowiedzi na 3 pytania (indeksy 0–2). Dobra rozmowa kończy się ofertą kontraktu. */
    fun answer(interview: Interview, answers: List<Int>): JobResult {
        require(answers.size == 3)
        val club = world.club(interview.clubId)
        var s = interview.score
        val targetShift = when (answers[0]) { 0 -> { s += 6; -2 }; 1 -> { s += 2; 0 }; else -> { s -= 3; 1 } }
        if (answers[1] == interview.preferredStyle) s += 5 else s -= 1
        val budgetMult = when (answers[2]) { 0 -> { s -= 3; 1.3 }; 1 -> { s += 2; 1.0 }; else -> { s += 3; 0.8 } }
        if (s < -6) return JobResult.Rejected("${club.name} wybiera innego kandydata.")
        val m = manager!!
        val wage = Economy.roundWage(Economy.staffWage(m, club) * (0.9 + 0.2 * (s.coerceIn(-6.0, 12.0) + 6) / 18))
        val offer = JobOffer(offerSeq++, club.id, null, ContractTerms(wage, if (s > 5) 3 else 2), 0, game.date.plusDays(7),
            "rozmowa kwalifikacyjna", targetShift, budgetMult)
        offers += offer
        game.inbox.post(game.date, MessageType.CAREER, "${club.name} proponuje ci kontrakt",
            "${Economy.format(wage.toLong())}/tydz., ${offer.terms.years} lata. Oferta ważna 7 dni.")
        return JobResult.Offered(offer)
    }

    /** Przyjęcie oferty. Praca w kraju z tła aktywuje go (przy 8 aktywnych trzeba wskazać kraj do tła). */
    fun accept(offer: JobOffer, deactivate: String? = null, resignClub: Boolean = false): JobResult {
        if (offer !in offers) return JobResult.Rejected("Oferta wygasła.")
        val m = manager ?: return JobResult.Rejected("Brak menedżera.")
        offer.nationalTeam?.let { code -> return takeNational(code, resignClub).also { if (it is JobResult.Hired) offers.remove(offer) } }
        val club = world.club(offer.clubId)
        if (offer.source != "przedłużenie" && world.manager(club)?.isUser == false) return JobResult.Rejected("Posada jest już zajęta.")
        if (offer.source == "przedłużenie") {
            val cal = world.countries.getValue(club.countryCode).calendar
            m.contract?.let { it.wage = offer.terms.wage; it.expires = Economy.expiry(game.date, offer.terms.years, cal) }
            offers.remove(offer)
            renewalAsked = null
            return JobResult.Hired("Nowy kontrakt z ${club.name} do ${m.contract?.expires}")
        }
        val code = club.countryCode
        if (code !in world.activeCountries) {
            if (world.activeCountries.size >= MAX_ACTIVE && deactivate == null)
                return JobResult.NeedsDeactivation(code, world.activeCountries.filter { it != currentCountry() })
            if (deactivate != null) {
                if (deactivate == currentCountry() || deactivate !in world.activeCountries) return JobResult.Rejected("Nie można przełączyć tego kraju w tło.")
                world.activeCountries.remove(deactivate)
            }
            world.activeCountries += code
            game.inbox.post(game.date, MessageType.CAREER, "${world.countries.getValue(code).name}: pełna symulacja od następnego tygodnia")
        }
        // Reprezentacja z czołowej 30 nie pozwala na pracę w klubie.
        game.national.userTeam?.let { nt ->
            if (!game.national.parallelAllowed(nt)) {
                game.inbox.post(game.date, MessageType.NATIONAL, "Odchodzisz z reprezentacji ${world.countries.getValue(nt).name}", "Praca w klubie wyklucza tę posadę.")
                closeSpell(null, nt, "odszedł do klubu")
                game.national.userLeaves()
            }
        }
        game.userClubId?.let { old ->
            world.club(old).record(FinanceItem.COMPENSATION, offer.compensation)
            club.record(FinanceItem.COMPENSATION, -offer.compensation)
            closeSpell(old, null, "odszedł do ${club.name}")
            game.leaveClub()
        }
        offers.remove(offer)
        game.takeControl(club.id, m, offer.terms)
        game.board.declare(offer.targetShift, offer.budgetMult)
        openSpell(club.id, null)
        syncStaffRep()
        val required = Licence.requiredFor(world.league(club).level)
        if (m.licence < required) game.inbox.post(game.date, MessageType.CAREER, "Brak licencji ${required.label}",
            "Klub płaci karę tygodniową, dopóki nie zdobędziesz licencji.")
        if (!knowsLanguageOf(code)) game.inbox.post(game.date, MessageType.CAREER, "Nie znasz języka: klub zatrudnia tłumacza",
            "Rozmowy i odprawy działają ze skutecznością 80%. Nauka języka: ${languageWeeks(language(code))} tygodni.")
        return JobResult.Hired("Nowy klub: ${club.name}")
    }

    fun decline(offer: JobOffer) { offers.remove(offer) }

    private fun currentCountry(): String? = game.userClubId?.let { world.club(it).countryCode }

    /** Rezygnacja z pracy w klubie (bez odprawy). */
    fun resign() {
        val club = game.userClubId ?: return
        closeSpell(club, null, "rezygnacja")
        game.leaveClub()
    }

    // ---------- Reprezentacja ----------

    fun applyNational(code: String, resignClub: Boolean = false): JobResult {
        if (game.national.manager(code) != null) return JobResult.Rejected("Federacja nie szuka selekcjonera.")
        return takeNational(code, resignClub)
    }

    private fun takeNational(code: String, resignClub: Boolean): JobResult {
        val m = manager ?: return JobResult.Rejected("Brak menedżera.")
        val (ok, why) = game.national.requirement(code, this)
        if (!ok) return JobResult.Rejected("Za niska reputacja: $why.")
        if (game.userClubId != null && !game.national.parallelAllowed(code)) {
            if (!resignClub) return JobResult.NeedsResignation("Reprezentacja z miejsca ${game.national.rank(code)} w rankingu wymaga odejścia z klubu.")
            resign()
        }
        game.national.userTeam?.let { closeSpell(null, it, "zmiana reprezentacji"); game.national.userLeaves() }
        game.national.appointUser(code, m)
        openSpell(-1, code)
        award(Achievements.NATIONAL)
        return JobResult.Hired("Selekcjoner: ${world.countries.getValue(code).name}")
    }

    internal fun nationalSacked() {
        val nt = game.national.userTeam ?: return
        closeSpell(null, nt, "zwolniony przez federację")
        repEurope = (repEurope - 4).coerceAtLeast(1.0)
    }

    // ---------- Wydarzenia ----------

    internal fun matchResult(gf: Int, ga: Int, national: Boolean) {
        val spell = spells.lastOrNull { it.to == null && (if (national) it.nationalTeam != null else it.nationalTeam == null) } ?: return
        spell.played++
        when { gf > ga -> spell.won++; gf < ga -> spell.lost++; else -> spell.drawn++ }
        if (!national) seasonMatches++
        if (!national && gf > ga) award(Achievements.FIRST_WIN)
        val total = spells.sumOf { it.played }
        if (total >= 100) award(Achievements.MATCHES_100)
        if (total >= 500) award(Achievements.MATCHES_500)
    }

    internal fun sacked() {
        val club = game.userClubId ?: return
        closeSpell(club, null, "zwolniony")
        addRep(world.club(club).countryCode, -5.0)
    }

    internal fun contractEnded() {
        val club = game.userClubId ?: return
        closeSpell(club, null, "koniec kontraktu")
        game.inbox.post(game.date, MessageType.CAREER, "Kontrakt z ${world.club(club).name} wygasł", "Jesteś wolnym menedżerem.")
    }

    /** Koniec sezonu ligi klubu gracza: reputacja z miejsca względem oczekiwań, mistrzostwo, awans. */
    internal fun seasonReview(clubId: Int, pos: Int, expected: Int, size: Int) {
        val club = world.club(clubId)
        val level = world.league(club).level
        val d = (expected - pos) * 15.0 / size + (if (pos == 0) 6.0 else 0.0)
        addRep(club.countryCode, d)
        if (pos == 0) trophy("Mistrzostwo: ${world.league(club).fullName} ${game.date.year}", club.countryCode)
        if (seasonMatches >= 20) manager?.let { it.experience = minOf(20, it.experience + 1) }
        seasonMatches = 0
        if (pos == 0 && world.leagues.none { it.countryCode == club.countryCode && it.level > level }) award(Achievements.FIRST_STEP)
        if (pos == 0 && level == 1) award(Achievements.CHAMPION)
    }

    internal fun promoted(clubId: Int, toLevel: Int) {
        val club = world.club(clubId)
        trophy("Awans do ${world.leagues.first { it.countryCode == club.countryCode && it.level == toLevel }.name}", club.countryCode)
        addRep(club.countryCode, 4.0)
        val spell = spells.lastOrNull { it.clubId == clubId && it.to == null }
        if (spell != null && toLevel == 1 && spell.trophies.count { it.startsWith("Awans") } >= 3) award(Achievements.CLIMB)
    }

    internal fun cupWon(name: String, european: Boolean, countryCode: String, kind: CupKind? = null) {
        trophy(name, countryCode)
        when (kind) {
            CupKind.DOMESTIC -> award(Achievements.DOMESTIC_CUP)
            CupKind.WINTER -> award(Achievements.WINTER)
            CupKind.ELITE -> { award(Achievements.EUROPE); award(Achievements.ELITE) }
            CupKind.CONTINENTAL, CupKind.FEDERATION -> award(Achievements.EUROPE)
            else -> {}
        }
        if (european) repEurope = (repEurope + 10).coerceAtMost(100.0) else addRep(countryCode, 4.0)
    }

    private fun trophy(name: String, countryCode: String) {
        val spell = spells.lastOrNull { it.to == null && it.nationalTeam == null } ?: return
        spell.trophies += name
        game.inbox.post(game.date, MessageType.CAREER, "Trofeum: $name")
        val countries = spells.filter { it.trophies.isNotEmpty() }.map { it.countryCode }.toSet()
        award(Achievements.FIRST_TROPHY)
        if (countries.size >= 3) award(Achievements.THREE_COUNTRIES)
        if (spells.sumOf { it.trophies.size } >= 10) award(Achievements.TEN_TROPHIES)
    }

    private fun openSpell(clubId: Int, nt: String?) {
        val name = nt?.let { "Reprezentacja: ${world.countries.getValue(it).name}" } ?: world.club(clubId).name
        val country = nt ?: world.club(clubId).countryCode
        spells += CareerSpell(clubId, nt, name, country, game.date)
    }

    private fun closeSpell(clubId: Int?, nt: String?, reason: String) {
        val s = spells.lastOrNull { it.to == null && (if (nt != null) it.nationalTeam == nt else it.clubId == clubId && it.nationalTeam == null) } ?: return
        s.to = game.date
        s.endReason = reason
    }

    // ---------- Tydzień i przełom roku ----------

    internal fun week(rng: Random) {
        val m = manager ?: return
        if (retired) return
        val clubId = game.userClubId
        val club = clubId?.let { world.club(it) }
        // Pensje (klub i reprezentacja) trafiają na konto menedżera.
        savings += m.contract?.wage?.toLong() ?: 0
        game.national.userTeam?.let { savings += nationalWage(it) }
        if (club == null && game.national.userTeam == null) {
            weeksUnemployed++
            // Długie bezrobocie powoli obniża reputację (ok. 2,5 punktu rocznie).
            for (k in repByCountry.keys.toList()) repByCountry[k] = (repByCountry.getValue(k) - 0.05).coerceAtLeast(1.0)
            repEurope = (repEurope - 0.05).coerceAtLeast(1.0)
        } else weeksUnemployed = 0
        if (club != null) {
            val required = Licence.requiredFor(world.league(club).level)
            if (m.licence < required) club.record(FinanceItem.FINES, -(game.finances.scale(club.reputation) * 0.01).roundToLong())
            if (!knowsLanguageOf(club.countryCode)) club.record(FinanceItem.STAFF_WAGES, -(600 * game.finances.priceLevel(club)).roundToLong())
        }
        course?.let { l ->
            if (--courseWeeks <= 0) {
                m.licence = l
                course = null
                game.inbox.post(game.date, MessageType.CAREER, "Kurs ukończony: licencja ${l.label}")
                if (l == Licence.PRO) award(Achievements.PRO)
            }
        }
        learning?.let { lang ->
            if (--learningWeeks <= 0) {
                languages += lang
                learning = null
                game.inbox.post(game.date, MessageType.CAREER, "Nauczyłeś się nowego języka ($lang)")
                if (languages.size >= 4) award(Achievements.POLYGLOT)
            }
        }
        offers.removeAll { it.expires.isBefore(game.date) }
        renewal()
        incomingOffers(rng)
        syncStaffRep()
    }

    /** Pół roku przed końcem kontraktu zarząd proponuje przedłużenie (zaufanie ≥ 45) albo milczy. */
    private fun renewal() {
        val m = manager ?: return
        val clubId = game.userClubId ?: return
        val c = m.contract ?: return
        val days = c.daysLeft(game.date)
        if (days !in 150..183 || renewalAsked != null) return
        renewalAsked = game.date
        val club = world.club(clubId)
        if (game.board.confidence >= 45) {
            val wage = Economy.roundWage(max(c.wage.toDouble(), Economy.staffWage(m, club) * 1.1))
            offers += JobOffer(offerSeq++, clubId, null, ContractTerms(wage, 2), 0, game.date.plusDays(60), "przedłużenie")
            game.inbox.post(game.date, MessageType.CAREER, "Zarząd ${club.name} proponuje przedłużenie kontraktu",
                "${Economy.format(wage.toLong())}/tydz., 2 lata. Oferta ważna 60 dni.")
        } else game.inbox.post(game.date, MessageType.CAREER, "Zarząd milczy w sprawie twojego kontraktu", "Kontrakt wygasa ${c.expires}.")
    }

    /** Oferty przychodzące: wakat w klubie wyraźnie lepszym niż obecny, gdy reputacja menedżera przewyższa poziom klubu. */
    private fun incomingOffers(rng: Random) {
        val m = manager ?: return
        if (offers.count { it.source == "oferta" } >= 2) return
        val current = game.userClubId?.let { world.club(it) }
        val candidates = vacancies().filter { c ->
            (current == null || c.reputation >= current.reputation + 5) && evaluate(c) >= 4 && offers.none { it.clubId == c.id }
        }
        val pick = candidates.firstOrNull() ?: run {
            nationalOffer(rng)
            return
        }
        if (rng.nextDouble() > 0.5) return
        val wage = Economy.roundWage(Economy.staffWage(m, pick) * 1.1)
        val comp = m.contract?.let { (it.wage * max(0L, it.daysLeft(game.date)) / 7 / 2) } ?: 0L
        offers += JobOffer(offerSeq++, pick.id, null, ContractTerms(wage, 3), if (current != null) comp else 0, game.date.plusDays(10), "oferta")
        game.inbox.post(game.date, MessageType.CAREER, "${pick.name} chce cię zatrudnić",
            "${Economy.format(wage.toLong())}/tydz., 3 lata" + (if (current != null) "; odstępne dla ${current.name}: ${Economy.format(comp)}" else "") + ". Oferta ważna 10 dni.")
    }

    private fun nationalOffer(rng: Random) {
        if (game.national.userTeam != null || offers.any { it.nationalTeam != null } || rng.nextDouble() > 0.3) return
        val code = game.national.vacancies().filter { game.national.requirement(it, this).first }.maxByOrNull { -game.national.rank(it) } ?: return
        offers += JobOffer(offerSeq++, -1, code, ContractTerms(nationalWage(code).toInt(), 2), 0, game.date.plusDays(21), "federacja")
        game.inbox.post(game.date, MessageType.NATIONAL, "Federacja: ${world.countries.getValue(code).name} proponuje ci posadę selekcjonera",
            "Miejsce w rankingu: ${game.national.rank(code)}." + if (game.userClubId != null && !game.national.parallelAllowed(code)) " Wymaga odejścia z klubu." else " Można łączyć z pracą w klubie.")
    }

    private fun nationalWage(code: String): Long =
        Economy.roundWage(Economy.baseWage(Economy.referenceCa(world.countries.getValue(code).strength)) * 0.8).toLong()

    /** 1 lipca: rozwój atrybutów po przepracowanym sezonie, obowiązkowa emerytura po 85. roku życia. */
    internal fun rollover(rng: Random) {
        val m = manager ?: return
        if (retired) return
        if (game.userClubId != null || game.national.userTeam != null) {
            val focus = listOf(StaffAttr.TACTICS, StaffAttr.MOTIVATION, StaffAttr.JUDGING_ABILITY, StaffAttr.YOUTH, StaffAttr.NEGOTIATION, StaffAttr.DISCIPLINE)
            if (m.age < 60) repeat(2) { if (rng.nextDouble() < 0.5) focus.random(rng).let { a -> m.attrs[a.ordinal] = minOf(20, m.attrs[a.ordinal] + 1) } }
        }
        spells.lastOrNull { it.to == null && it.nationalTeam == null }?.let { if (game.date.year - it.from.year >= 10) award(Achievements.LOYAL) }
        if (m.age >= 85) retire("obowiązkowa emerytura (85 lat)")
    }

    /** Emerytura: na własną decyzję albo po 85. roku życia. Podsumowanie trafia do Galerii sław. */
    fun retire(reason: String = "decyzja menedżera") {
        if (retired) return
        game.userClubId?.let { closeSpell(it, null, "emerytura"); game.leaveClub() }
        game.national.userTeam?.let { closeSpell(null, it, "emerytura"); game.national.userLeaves() }
        retired = true
        val m = manager
        val total = spells.sumOf { it.played }
        val won = spells.sumOf { it.won }
        hallOfFame = "${m?.name}: ${spells.size} posad, $total meczów ($won zwycięstw), ${spells.sumOf { it.trophies.size }} trofeów. " +
            "Osiągnięcia: ${achievements.joinToString().ifEmpty { "brak" }}. Powód: $reason."
        game.inbox.post(game.date, MessageType.CAREER, "Koniec kariery", hallOfFame!!)
    }

    fun summary(): String = buildString {
        val m = manager
        appendLine("${m?.name}, ${m?.age} lat, licencja ${m?.licence?.label}, doświadczenie ${m?.experience}")
        appendLine("Reputacja europejska ${repEurope.roundToInt()}; w krajach: " + repByCountry.entries.sortedByDescending { it.value }.take(5).joinToString { "${it.key} ${it.value.roundToInt()}" })
        appendLine("Języki: ${languages.joinToString()}" + (learning?.let { " (nauka: $it, $learningWeeks tyg.)" } ?: ""))
        spells.forEach { appendLine(" - $it") }
        if (achievements.isNotEmpty()) appendLine("Osiągnięcia: ${achievements.joinToString()}")
    }

    companion object {
        const val MAX_ACTIVE = 8

        private val QUESTIONS = listOf(
            InterviewQuestion("Jaki cel stawia pan sobie na pierwszy sezon?", listOf("Walka o więcej, niż zakłada zarząd", "Cel zarządu", "Spokojna budowa drużyny")),
            InterviewQuestion("Jak ma grać pana drużyna?", listOf("Ofensywnie, wysoki pressing", "Zrównoważenie", "Najpierw obrona, kontry")),
            InterviewQuestion("Czego oczekuje pan w sprawie budżetu?", listOf("Pieniędzy na wzmocnienia", "Pracuję z tym, co jest", "Sprzedam, żeby kupić")),
        )

        /** Język urzędowy kraju (uproszczenie: jeden główny język). */
        val LANGUAGE = mapOf(
            "ENG" to "angielski", "SCO" to "angielski", "WAL" to "angielski", "NIR" to "angielski", "IRL" to "angielski", "GIB" to "angielski", "MLT" to "angielski",
            "GER" to "niemiecki", "AUT" to "niemiecki", "SUI" to "niemiecki", "FRA" to "francuski", "BEL" to "francuski", "LUX" to "francuski",
            "ESP" to "hiszpański", "AND" to "hiszpański", "POR" to "portugalski", "ITA" to "włoski", "SMR" to "włoski", "NED" to "niderlandzki",
            "POL" to "polski", "CZE" to "czeski", "SVK" to "słowacki", "RUS" to "rosyjski", "BLR" to "rosyjski", "UKR" to "ukraiński",
            "SRB" to "serbski", "MNE" to "serbski", "BIH" to "chorwacki", "CRO" to "chorwacki", "SLO" to "słoweński", "BUL" to "bułgarski", "MKD" to "macedoński",
            "ROU" to "rumuński", "MDA" to "rumuński", "HUN" to "węgierski", "GRE" to "grecki", "CYP" to "grecki", "TUR" to "turecki",
            "ALB" to "albański", "KOS" to "albański", "DEN" to "duński", "FRO" to "duński", "NOR" to "norweski", "SWE" to "szwedzki", "ISL" to "islandzki",
            "FIN" to "fiński", "EST" to "estoński", "LVA" to "łotewski", "LTU" to "litewski",
        )

        private val FAMILY = buildMap {
            listOf("polski", "czeski", "słowacki", "rosyjski", "ukraiński", "serbski", "chorwacki", "słoweński", "bułgarski", "macedoński").forEach { put(it, "słowiańskie") }
            listOf("angielski", "niemiecki", "niderlandzki", "duński", "norweski", "szwedzki", "islandzki").forEach { put(it, "germańskie") }
            listOf("francuski", "hiszpański", "portugalski", "włoski", "rumuński").forEach { put(it, "romańskie") }
            listOf("łotewski", "litewski").forEach { put(it, "bałtyckie") }
        }
    }
}
