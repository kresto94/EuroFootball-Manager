package efm.model

/** Linia formacji, jak w Sokkerze (BR / OBR / POM / NAP). */
enum class Line { GK, DEF, MID, ATT }

enum class Position(val label: String, val line: Line) {
    GK("BR", Line.GK),
    CB("ŚO", Line.DEF),
    RB("PO", Line.DEF),
    LB("LO", Line.DEF),
    DM("ŚPD", Line.MID),
    CM("ŚP", Line.MID),
    AMC("ŚPO", Line.MID),
    RW("PS", Line.ATT),
    LW("LS", Line.ATT),
    ST("N", Line.ATT),
}

/**
 * Widoczne atrybuty, skala 1–20 (GDD: Model zawodnika).
 * Ostatnie trzy to atrybuty bramkarskie; u zawodników z pola są niskie.
 */
enum class Attr(val label: String) {
    // techniczne
    PASSING("Podania"),
    TECHNIQUE("Technika"),
    FINISHING("Wykończenie"),
    CROSSING("Dośrodkowania"),
    TACKLING("Odbiór"),
    HEADING("Gra głową"),
    SET_PIECES("Stałe fragmenty"),
    // mentalne
    VISION("Wizja"),
    POSITIONING("Ustawianie się"),
    DECISIONS("Decyzje"),
    WORK_RATE("Pracowitość"),
    COMPOSURE("Opanowanie"),
    LEADERSHIP("Przywództwo"),
    // fizyczne
    PACE("Szybkość"),
    STAMINA("Wytrzymałość"),
    STRENGTH("Siła"),
    AGILITY("Zwinność"),
    // bramkarskie
    REFLEXES("Refleks"),
    AERIAL("Gra na przedpolu"),
    DISTRIBUTION("Wyprowadzanie piłki"),
}

/** Ukryte cechy, skala 1–20. */
enum class Hidden(val label: String) {
    PROFESSIONALISM("Profesjonalizm"),
    AMBITION("Ambicja"),
    CONSISTENCY("Regularność"),
    PRESSURE("Odporność na presję"),
    INJURY_PRONENESS("Podatność na kontuzje"),
    LOYALTY("Lojalność"),
}

class Player(
    val id: Int,
    val firstName: String,
    val lastName: String,
    val nationality: String,
    var age: Int,
    /** Wartości indeksowane przez [Attr.ordinal]. */
    val attrs: IntArray,
    /** Wartości indeksowane przez [Hidden.ordinal]. */
    val hidden: IntArray,
    val mainPosition: Position,
    /** Znajomość pozycji 0–20 (20 = naturalna), indeksowana przez [Position.ordinal]. */
    val positionFamiliarity: IntArray,
    var ca: Int,
    var pa: Int,
    var clubId: Int,
    var isYouth: Boolean = false,
    /** Forma 1–10, jak w Sokkerze. */
    var form: Int = 6,
    /** Kondycja 0.0–1.0. */
    var condition: Double = 1.0,
) {
    /** Dni do końca kontuzji; 0 = zdrowy. */
    var injuryDays: Int = 0
    /** Liczba meczów ligowych zawieszenia za kartki. */
    var suspendedMatches: Int = 0
    /** Ułamkowy postęp każdego atrybutu do następnego punktu (ujemny = spadek), jak pasek w Sokkerze. */
    val progress: DoubleArray = DoubleArray(Attr.entries.size)
    /** Klub, którego akademię ukończył (wychowanek); -1 = brak. */
    var homegrownClubId: Int = -1
    var retired: Boolean = false
    /** Tygodnie bez klubu (wolny zawodnik). */
    var weeksFree: Int = 0
    /**
     * Atrakcyjność ostatniego klubu (liga, kraj, reputacja) wolnego zawodnika; 0 = nieznana (np. stary zapis).
     * Zwolniony z mocnej ligi nie idzie od razu grać w dużo słabszej – dopiero po długim czasie bez klubu.
     */
    var lastAppeal: Double = 0.0
    var contract: Contract? = null
    var agentId: Int = -1
    /** Licencja trenerska zdobywana jeszcze w trakcie kariery (szansa na pracę w sztabie po emeryturze). */
    var licence: Licence = Licence.NONE
    /** Najwyższe CA w karierze (reputacja po zakończeniu gry). */
    var peakCa: Int = ca
    /** Do tego dnia (epoch day) zawodnik nie wraca do rozmów z graczem po zerwanych negocjacjach. */
    var talksBlockedUntil: Long = 0
    /** Dzień (epoch day) przejścia do obecnego klubu; nowy nabytek nie jest na sprzedaż przez rok. */
    var joinedDay: Long = Long.MIN_VALUE / 2
    /** Występy i gole w reprezentacji. */
    var caps: Int = 0
    var internationalGoals: Int = 0
    /** Umowa wstępna (Bosman): klub, do którego przejdzie po wygaśnięciu kontraktu; -1 = brak. */
    var preContractClubId: Int = -1
    var preContract: ContractTerms? = null
    /** Klub z procentem od następnego transferu i ten procent. */
    var sellOnClubId: Int = -1
    var sellOnPercent: Int = 0
    /** Morale 1–7 (GDD: Morale): 4 = w porządku; zmienia siłę w meczu o −4%..+4%. */
    var morale: Double = 4.0
    /** Wygładzony udział w minutach meczów klubu, 0..1 (porównywany z rolą z kontraktu). */
    var playShare: Double = 0.5
    /** Zawodnik prosi o transfer (niskie morale albo złamana obietnica). */
    var transferRequest: Boolean = false
    /** Występy w obecnym klubie od transferu (premie warunkowe za występy). */
    var clubApps: Int = 0
    /** Wypożyczenie: zawodnik gra w [clubId], kontrakt ma z klubem macierzystym. */
    var loan: PlayerLoan? = null

    /** Nawyki (maska bitowa po [Habit.ordinal]); zapisy sprzed etapu 7 mają 0 = brak nawyków. */
    var habits: Int = 0
    /** Nawyk w nauce: ordinal + 1 (0 = żaden, bo stare zapisy mają tu 0) i tygodnie do końca nauki. */
    var learningHabit: Int = 0
    var habitWeeks: Int = 0
    /** Przekwalifikowanie: pozycja docelowa jako ordinal + 1 (0 = brak; stare zapisy mają 0). */
    var retrainTo: Int = 0
    val retrainPosition: Position? get() = if (retrainTo > 0) Position.entries.getOrNull(retrainTo - 1) else null

    fun has(h: Habit): Boolean = habits and h.bit != 0
    val habitList: List<Habit> get() = Habit.entries.filter { has(it) }
    val habitInTraining: Habit? get() = if (learningHabit > 0) Habit.entries.getOrNull(learningHabit - 1) else null

    val moraleLabel: String get() = MORALE_LABELS[(morale.coerceIn(1.0, 7.0) + 0.5).toInt().coerceIn(1, 7) - 1]

    val available: Boolean get() = injuryDays == 0 && suspendedMatches == 0

    /**
     * Zawieszenia w pucharach liczone osobno od ligi: [0] puchar krajowy (z superpucharem), [1] puchary europejskie.
     * Pole nullowalne: zapisy sprzed etapu 6 (zawieszenia pucharowe wliczały się do ligowych).
     */
    private var _cupBans: IntArray? = null

    /** Zawieszenie w rozgrywkach [comp] (0 liga, 1 puchar krajowy, 2 puchary europejskie). */
    fun ban(comp: Int): Int = if (comp == COMP_LEAGUE) suspendedMatches else _cupBans?.getOrNull(comp - 1) ?: 0

    fun addBan(comp: Int, matches: Int) {
        if (comp == COMP_FRIENDLY) return
        if (comp == COMP_LEAGUE) { suspendedMatches = (suspendedMatches + matches).coerceAtLeast(0); return }
        val b = _cupBans ?: IntArray(2).also { _cupBans = it }
        b[comp - 1] = (b[comp - 1] + matches).coerceAtLeast(0)
    }

    fun availableIn(comp: Int): Boolean = injuryDays == 0 && ban(comp) == 0

    val name: String get() = "$firstName $lastName"
    val shortName: String get() = "${firstName.first()}. $lastName"

    operator fun get(a: Attr): Int = attrs[a.ordinal]
    operator fun get(h: Hidden): Int = hidden[h.ordinal]
    fun familiarity(p: Position): Int = positionFamiliarity[p.ordinal]

    override fun toString(): String = "$name (${mainPosition.label}, $age, CA $ca/PA $pa)"

    companion object {
        val MORALE_LABELS = listOf("fatalne", "bardzo słabe", "słabe", "w porządku", "dobre", "bardzo dobre", "znakomite")
    }
}

/** Rozgrywki dla zawieszeń za kartki. */
const val COMP_LEAGUE = 0
const val COMP_DOMESTIC_CUP = 1
const val COMP_EUROPE = 2
/** Sparingi: kartki bez zawieszeń, zawieszenia z innych rozgrywek nie obowiązują. */
const val COMP_FRIENDLY = 3
