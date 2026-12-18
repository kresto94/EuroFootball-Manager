package efm.model

class Club(
    val id: Int,
    val name: String,
    val shortName: String,
    val city: String,
    val region: String,
    val countryCode: String,
    /** Reputacja 1–100. */
    var reputation: Int,
    val primaryColor: String,
    val secondaryColor: String,
    var stadiumCapacity: Int,
    var leagueId: Int = -1,
    /** Ośrodek treningowy 1–10 (GDD: Infrastruktura). */
    var trainingFacilities: Int = 5,
    /** Obiekty akademii 1–10. */
    var youthFacilities: Int = 5,
    /** Sieć rekrutacji młodzieży: 1 lokalna, 2 regionalna, 3 krajowa, 4 międzynarodowa. */
    var youthRecruitment: Int = 2,
    /** Jakość trenerów 1–20 (do czasu modułu sztabu: jedna ocena dla klubu). */
    var coaching: Int = 10,
) {
    val playerIds: MutableList<Int> = mutableListOf()
    /** Szkółka (12–15 lat): juniorzy bez pełnych atrybutów, do 30 miejsc. */
    val school: MutableList<Prospect> = mutableListOf()
    var trainingPlan: TrainingPlan = TrainingPlan()
    override fun toString(): String = name
}

/**
 * Pełny: silnik meczowy. Pośredni: szybki model ze strzelcami i minutami. Tło: szybki model, sam wynik
 * (GDD: Trzy poziomy symulacji).
 */
enum class SimLevel { FULL, INTERMEDIATE, BACKGROUND }

/** Jesień–wiosna (większość Europy) albo wiosna–jesień (Skandynawia, Bałtyk, Irlandia, Białoruś). */
enum class SeasonCalendar { AUTUMN_SPRING, SPRING_AUTUMN }

class League(
    val id: Int,
    val countryCode: String,
    val name: String,
    /** Poziom rozgrywkowy, 1 = najwyższy. */
    val level: Int,
    /** Nazwa grupy dla lig regionalnych, np. "grupa I". */
    val group: String?,
    val clubIds: MutableList<Int> = mutableListOf(),
    /** Regiony (województwa) grupy regionalnej; puste dla lig ogólnokrajowych. */
    val regions: List<String> = emptyList(),
    /** Liczba drużyn awansujących bezpośrednio. */
    val promoted: Int = 0,
    /** Miejsca barażowe o jeszcze jeden awans, np. 3..6; null = brak barażu. */
    val playoff: IntRange? = null,
    /** Liczba drużyn spadających. */
    val relegated: Int = 0,
) {
    val fullName: String get() = if (group == null) name else "$name, $group"
    override fun toString(): String = fullName
}

class Country(
    val code: String,
    val name: String,
    /** Siła ligi: środek reputacji klubów najwyższego poziomu (Polska ok. 67). */
    val strength: Int = 67,
    val calendar: SeasonCalendar = SeasonCalendar.AUTUMN_SPRING,
    /** Długa przerwa zimowa (połowa grudnia – koniec lutego). */
    val winterBreak: Boolean = false,
    val leagueIds: MutableList<Int> = mutableListOf(),
)

/** Cały świat gry jednej rozgrywki. Generowany od zera przy każdej nowej grze. */
class World(val seed: Long) {
    val countries: MutableMap<String, Country> = linkedMapOf()
    val leagues: MutableList<League> = mutableListOf()
    val clubs: MutableList<Club> = mutableListOf()
    val players: MutableList<Player> = mutableListOf()
    /** Zawodnicy bez klubu (clubId = -1), do pozyskania za darmo. */
    val freeAgents: MutableList<Int> = mutableListOf()

    fun club(id: Int): Club = clubs[id]
    fun player(id: Int): Player = players[id]
    fun league(id: Int): League = leagues[id]
    fun squad(club: Club): List<Player> = club.playerIds.map { players[it] }
    fun leaguesOf(countryCode: String): List<League> =
        countries.getValue(countryCode).leagueIds.map { leagues[it] }

    /** Kraje z pełną symulacją; maksymalnie 8 (GDD: Kraje aktywne i tło). */
    val activeCountries: MutableSet<String> = linkedSetOf()

    /** Ręczne ustawienia poziomu symulacji dla lig (ustawienia gracza). */
    val simLevelOverrides: MutableMap<Int, SimLevel> = hashMapOf()

    fun simLevel(league: League): SimLevel = simLevelOverrides[league.id] ?: when {
        league.countryCode !in activeCountries -> SimLevel.BACKGROUND
        league.countryCode == "POL" && league.level >= 4 -> SimLevel.INTERMEDIATE
        else -> SimLevel.FULL
    }
}

/**
 * Junior w szkółce (GDD: Akademia, szczebel 1). Gracz widzi tylko ogólny poziom i pasek talentu;
 * pozycja, osobowość i pełne atrybuty odsłaniają się w dniu naboru.
 */
class Prospect(
    var age: Int,
    /** Ogólny poziom 0–15, rośnie co [talentWeeks] tygodni. */
    var level: Int,
    /** Tygodnie na jeden wzrost poziomu (mniej = większy talent). */
    val talentWeeks: Int,
    /** Ukryty potencjał 1–200. */
    val pa: Int,
) {
    var weeks: Int = 0
}
