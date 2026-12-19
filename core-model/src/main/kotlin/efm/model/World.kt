package efm.model

class Club(
    val id: Int,
    /** Nazwa i skrót można zmienić w grze (edytor nazw); nazwy klubów są unikalne. */
    var name: String,
    var shortName: String,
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
    /** Zastępcza ocena trenerów 1–20, gdy klub nie ma trenera danego obszaru. */
    var coaching: Int = 10,
) {
    val playerIds: MutableList<Int> = mutableListOf()
    val staffIds: MutableList<Int> = mutableListOf()
    /** Saldo w euro. */
    var balance: Long = 0
    /** Tygodniowy przychód przy reputacji [incomeReputation] (ustalany przy starcie: lista płac / 0,8). */
    var incomeBase: Long = 0
    var incomeReputation: Int = 0
    /** Część reputacji zdobyta w pucharach europejskich; co sezon wygasa w 20% (sława bez dalszych wyników blednie). */
    var europeRep: Double = 0.0
    /** Saldo na koniec poprzedniego tygodnia i bilans tygodnia (raport finansowy). */
    var lastWeekResult: Long = 0
    val finance = ClubFinance()
    var stadium: Stadium = Stadium("Stadion Miejski")
    val constructions: MutableList<Construction> = mutableListOf()
    /** Baza kibiców (liczba osób gotowych chodzić na mecze) i nastrój 0–100. */
    var fans: Int = 0
    var fanMood: Int = 60
    var owner: OwnerType = OwnerType.PRIVATE

    /** Zapis w bilansie: dodatnia kwota = przychód, ujemna = koszt. */
    fun record(item: FinanceItem, amount: Long) {
        balance += amount
        finance.week[item.ordinal] += amount
        finance.season[item.ordinal] += amount
    }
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

    /** Zawodnicy według id. Emeryci są usuwani, więc id nie są ciągłe. */
    private val playerMap = LinkedHashMap<Int, Player>()
    val players: Collection<Player> get() = playerMap.values
    var nextPlayerId: Int = 0
        private set
    /** Zawodnicy bez klubu (clubId = -1), do pozyskania za darmo. */
    val freeAgents: MutableList<Int> = mutableListOf()

    private val staffMap = LinkedHashMap<Int, Staff>()
    val staff: Collection<Staff> get() = staffMap.values
    var nextStaffId: Int = 0
        private set
    val agents: MutableList<Agent> = mutableListOf()

    /** Id rosną; mogą mieć luki (emeryci, bloki id klubów przy generowaniu świata). */
    fun addPlayer(p: Player) {
        require(p.id >= nextPlayerId) { "Zawodnik ${p.id}, oczekiwano co najmniej $nextPlayerId" }
        playerMap[p.id] = p
        nextPlayerId = p.id + 1
    }

    /** Usuwa zawodnika ze świata (emerytura); musi już nie należeć do klubu ani listy wolnych. */
    fun removePlayer(id: Int) {
        playerMap.remove(id)
    }

    fun playerOrNull(id: Int): Player? = playerMap[id]

    fun addStaff(s: Staff) {
        require(s.id == nextStaffId)
        staffMap[s.id] = s
        nextStaffId++
    }

    fun removeStaff(id: Int) {
        staffMap.remove(id)
    }

    fun staff(id: Int): Staff = staffMap.getValue(id)
    fun staffOf(club: Club): List<Staff> = club.staffIds.map { staffMap.getValue(it) }
    fun manager(club: Club): Staff? = staffOf(club).firstOrNull { it.role == StaffRole.MANAGER }
    fun league(club: Club): League = leagues[club.leagueId]

    fun club(id: Int): Club = clubs[id]
    fun player(id: Int): Player = playerMap.getValue(id)
    fun league(id: Int): League = leagues[id]
    fun squad(club: Club): List<Player> = club.playerIds.map { playerMap.getValue(it) }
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
