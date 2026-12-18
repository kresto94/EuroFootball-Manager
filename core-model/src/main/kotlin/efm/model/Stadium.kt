package efm.model

/** Typy miejsc (GDD: Trybuny i sektory). Koszt modułu względem modułu stojącego, utrzymanie €/miejsce/tydzień przy cenie 1,0. */
enum class SeatType(
    val label: String,
    val perModule: Int,
    val costMult: Double,
    val buildWeeks: Int,
    val priceMult: Double,
    val upkeepPerSeat: Double,
) {
    STANDING("Miejsca stojące", 1000, 1.0, 2, 0.6, 0.05),
    BENCH("Ławki", 800, 1.5, 3, 0.8, 0.08),
    SEAT("Krzesełka", 700, 2.5, 4, 1.0, 0.12),
    COVERED("Krzesełka zadaszone", 700, 4.0, 6, 1.3, 0.18),
    VIP("Loże VIP", 40, 10.0, 8, 8.0, 3.0),
    AWAY("Sektor gości", 500, 2.0, 3, 1.0, 0.10);

    val seated: Boolean get() = this != STANDING
}

enum class StandSide(val label: String) { NORTH("północna"), SOUTH("południowa"), EAST("wschodnia"), WEST("zachodnia") }

enum class PitchType(val label: String) { NATURAL("naturalna"), HEATED("z podgrzewaniem"), HYBRID("hybrydowa") }

/** Sektor: jeden typ miejsc, pojemność w modułach. W trakcie budowy zamknięty. */
class Sector(var type: SeatType, var modules: Int) {
    var closed: Boolean = false
    val capacity: Int get() = if (closed) 0 else type.perModule * modules
    val nominal: Int get() = type.perModule * modules
}

class Stand(val side: StandSide) {
    val sectors: MutableList<Sector> = mutableListOf()
    companion object { const val MAX_SECTORS = 6 }
}

/** Obiekty dodatkowe (GDD: Infrastruktura dodatkowa) i ich zakres poziomów. */
enum class Facility(val label: String, val max: Int) {
    LIGHTS("Oświetlenie", 3),
    PITCH("Murawa", 2),
    SCREEN("Telebim", 2),
    SHOP("Sklep klubowy", 5),
    CATERING("Gastronomia", 5),
    PARKING("Parking i dojazd", 3),
    TRAINING("Ośrodek treningowy", 10),
    YOUTH("Obiekty akademii", 10),
    MEDICAL("Centrum medyczne", 5),
}

/**
 * Stadion: 4 trybuny po 1–6 sektorów i obiekty dodatkowe. Stadion miejski: klub płaci czynsz (25% biletów)
 * i nie rozbudowuje trybun sam.
 */
class Stadium(var name: String) {
    val stands: List<Stand> = StandSide.entries.map { Stand(it) }
    /** Oświetlenie: 0 = brak, 1 = 500 lx, 2 = 1200 lx, 3 = 1400 lx. */
    var lights: Int = 0
    var pitch: PitchType = PitchType.NATURAL
    var screen: Int = 0
    var shop: Int = 1
    var catering: Int = 1
    var parking: Int = 1
    var medical: Int = 1
    var municipal: Boolean = false
    /** Klub gra na wynajętym obiekcie (brak licencji): frekwencja −40%, czynsz. */
    var rented: Boolean = false

    val sectors: List<Sector> get() = stands.flatMap { it.sectors }
    val capacity: Int get() = sectors.sumOf { it.capacity }
    val nominalCapacity: Int get() = sectors.sumOf { it.nominal }
    fun capacity(t: SeatType): Int = sectors.filter { it.type == t }.sumOf { it.capacity }
    fun nominal(t: SeatType): Int = sectors.filter { it.type == t }.sumOf { it.nominal }
    val lux: Int get() = intArrayOf(0, 500, 1200, 1400)[lights]

    fun level(f: Facility, club: Club): Int = when (f) {
        Facility.LIGHTS -> lights
        Facility.PITCH -> pitch.ordinal
        Facility.SCREEN -> screen
        Facility.SHOP -> shop
        Facility.CATERING -> catering
        Facility.PARKING -> parking
        Facility.TRAINING -> club.trainingFacilities
        Facility.YOUTH -> club.youthFacilities
        Facility.MEDICAL -> medical
    }

    fun setLevel(f: Facility, club: Club, v: Int) {
        when (f) {
            Facility.LIGHTS -> lights = v
            Facility.PITCH -> pitch = PitchType.entries[v]
            Facility.SCREEN -> screen = v
            Facility.SHOP -> shop = v
            Facility.CATERING -> catering = v
            Facility.PARKING -> parking = v
            Facility.TRAINING -> club.trainingFacilities = v
            Facility.YOUTH -> club.youthFacilities = v
            Facility.MEDICAL -> medical = v
        }
    }
}

/** Budowa: sektor (nowy typ i liczba modułów) albo podniesienie obiektu o poziom. */
class Construction(
    val label: String,
    val cost: Long,
    var weeksLeft: Int,
    val side: StandSide? = null,
    /** Indeks sektora w trybunie; równy liczbie sektorów = nowy sektor. */
    val sectorIndex: Int = -1,
    val newType: SeatType? = null,
    val newModules: Int = 0,
    val facility: Facility? = null,
)

/** Typ właściciela (GDD: Zarząd). */
enum class OwnerType(val label: String) {
    CITY("Miasto"),
    PRIVATE("Prywatny właściciel"),
    BENEFACTOR("Bogaty sponsor"),
    FANS("Akcjonariat kibiców"),
}
