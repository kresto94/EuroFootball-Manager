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
) {
    val playerIds: MutableList<Int> = mutableListOf()
    override fun toString(): String = name
}

class League(
    val id: Int,
    val countryCode: String,
    val name: String,
    /** Poziom rozgrywkowy, 1 = najwyższy. */
    val level: Int,
    /** Nazwa grupy dla lig regionalnych, np. "grupa I". */
    val group: String?,
    val clubIds: MutableList<Int> = mutableListOf(),
) {
    val fullName: String get() = if (group == null) name else "$name, $group"
    override fun toString(): String = fullName
}

class Country(
    val code: String,
    val name: String,
    val leagueIds: MutableList<Int> = mutableListOf(),
)

/** Cały świat gry jednej rozgrywki. Generowany od zera przy każdej nowej grze. */
class World(val seed: Long) {
    val countries: MutableMap<String, Country> = linkedMapOf()
    val leagues: MutableList<League> = mutableListOf()
    val clubs: MutableList<Club> = mutableListOf()
    val players: MutableList<Player> = mutableListOf()

    fun club(id: Int): Club = clubs[id]
    fun player(id: Int): Player = players[id]
    fun league(id: Int): League = leagues[id]
    fun squad(club: Club): List<Player> = club.playerIds.map { players[it] }
    fun leaguesOf(countryCode: String): List<League> =
        countries.getValue(countryCode).leagueIds.map { leagues[it] }
}
