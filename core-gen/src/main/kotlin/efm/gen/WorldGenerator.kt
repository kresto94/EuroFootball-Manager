package efm.gen

import efm.model.Club
import efm.model.Country
import efm.model.League
import efm.model.Position
import efm.model.World
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Generator świata. Faza 2 planu MVP: Polska, 5 poziomów lig (254 kluby).
 * Ten sam seed daje ten sam świat.
 */
class WorldGenerator(private val seed: Long) {
    private val rng = Random(seed)
    private val names = DataFiles.names()
    private val players = PlayerGenerator(rng, names)

    fun generatePoland(): World {
        val world = World(seed)
        val country = Country("POL", "Polska")
        world.countries[country.code] = country

        val seeds = DataFiles.polishClubs()
        require(seeds.size >= 54) { "clubs.json musi mieć co najmniej 54 kluby (3 najwyższe poziomy)" }
        val towns = DataFiles.polishTowns()

        val top = listOf("Ekstraklasa", "I liga", "II liga")
        for ((i, leagueName) in top.withIndex()) {
            val league = newLeague(world, country, leagueName, i + 1, null)
            seeds.subList(i * 18, i * 18 + 18).forEach { s ->
                addClub(world, league, s.name, s.short, s.city, s.region)
            }
        }

        // Miasta zużywane po kolei z list województw: najpierw III liga, potem IV liga.
        val cursor = towns.regions.keys.associateWith { 0 }.toMutableMap()
        fun nextTown(region: String): String {
            val list = towns.regions.getValue(region)
            val i = cursor.getValue(region)
            require(i < list.size) { "Za mało miast w województwie $region w towns.json" }
            cursor[region] = i + 1
            return list[i]
        }

        for (group in towns.thirdLeagueGroups) {
            val league = newLeague(world, country, "III liga", 4, group.name)
            var r = 0
            while (league.clubIds.size < 18) {
                val region = group.regions[r % group.regions.size]
                addGeneratedClub(world, league, nextTown(region), region, towns.clubNamePatterns)
                r++
            }
        }
        for (group in towns.fourthLeagueGroups) {
            val league = newLeague(world, country, "IV liga", 5, group.name)
            for (region in group.regions) repeat(8) {
                addGeneratedClub(world, league, nextTown(region), region, towns.clubNamePatterns)
            }
        }

        for (club in world.clubs) generateSquad(world, club, world.league(club.leagueId).level)
        return world
    }

    private fun newLeague(world: World, country: Country, name: String, level: Int, group: String?): League {
        val league = League(world.leagues.size, country.code, name, level, group)
        world.leagues += league
        country.leagueIds += league.id
        return league
    }

    private fun addGeneratedClub(world: World, league: League, town: String, region: String, patterns: List<String>) {
        val prefix = patterns.random(rng)
        val name = "$prefix $town"
        val short = town.filter { it.isLetter() }.take(3).uppercase()
        addClub(world, league, name, short, town, region)
    }

    private fun addClub(world: World, league: League, name: String, short: String, city: String, region: String) {
        val (lo, hi) = reputationRange(league.level)
        val reputation = rng.nextInt(lo, hi + 1)
        val colors = COLORS.shuffled(rng).take(2)
        val club = Club(
            id = world.clubs.size,
            name = name,
            shortName = short,
            city = city,
            region = region,
            countryCode = league.countryCode,
            reputation = reputation,
            primaryColor = colors[0],
            secondaryColor = colors[1],
            stadiumCapacity = stadiumCapacity(league.level, reputation),
            leagueId = league.id,
        )
        world.clubs += club
        league.clubIds += club.id
    }

    private fun reputationRange(level: Int): Pair<Int, Int> = when (level) {
        1 -> 55 to 80
        2 -> 40 to 60
        3 -> 30 to 48
        4 -> 18 to 35
        else -> 8 to 24
    }

    private fun stadiumCapacity(level: Int, reputation: Int): Int {
        val (lo, hi) = when (level) {
            1 -> 8_000 to 42_000
            2 -> 3_000 to 15_000
            3 -> 1_500 to 6_000
            4 -> 500 to 3_000
            else -> 200 to 1_500
        }
        val t = (reputation / 100.0 + rng.nextDouble() * 0.3).coerceIn(0.0, 1.0)
        return ((lo + (hi - lo) * t) / 100).roundToInt() * 100
    }

    /**
     * Kadra z gwarancją pozycji (GDD: Gwarantowany skład): najpierw obowiązkowy szablon 23 zawodników,
     * potem dodatkowi seniorzy i juniorzy U19.
     */
    private fun generateSquad(world: World, club: Club, level: Int) {
        val meanCa = 40.0 + club.reputation * 1.1
        val seniorSize = when (level) { 1 -> 26; 2 -> 25; 3 -> 24; else -> 23 } + rng.nextInt(0, 3)
        val positions = SQUAD_TEMPLATE.toMutableList()
        while (positions.size < seniorSize) positions += EXTRA_POSITIONS.random(rng)

        val depth = HashMap<Position, Int>()
        for (pos in positions) {
            val d = depth.getOrDefault(pos, 0)
            depth[pos] = d + 1
            val offset = when (d) { 0 -> 0.0; 1 -> -10.0; else -> -18.0 }
            val ca = (meanCa + offset + players.gaussian() * 8.0).coerceIn(15.0, 190.0)
            addPlayer(world, club, pos, ca, seniorAge(), level, isYouth = false)
        }

        val youthCount = rng.nextInt(6, 13)
        repeat(youthCount) { i ->
            val pos = if (i == 0) Position.GK else Position.entries.filter { it != Position.GK }.random(rng)
            val ca = (meanCa * 0.6 + players.gaussian() * 8.0).coerceIn(10.0, 150.0)
            addPlayer(world, club, pos, ca, rng.nextInt(16, 19), level, isYouth = true)
        }
    }

    private fun addPlayer(world: World, club: Club, pos: Position, ca: Double, age: Int, level: Int, isYouth: Boolean) {
        val nationality = if (!isYouth && rng.nextDouble() < foreignShare(level)) FOREIGN.random(rng) else "POL"
        val p = players.create(pos, ca, age, nationality, club.id, isYouth)
        check(p.id == world.players.size)
        world.players += p
        club.playerIds += p.id
    }

    private fun seniorAge(): Int {
        // Rozkład trójkątny 17–35 ze szczytem ok. 25 lat.
        val a = rng.nextInt(17, 36)
        val b = rng.nextInt(17, 36)
        return ((a + b) / 2.0).roundToInt()
    }

    private fun foreignShare(level: Int): Double = when (level) {
        1 -> 0.30; 2 -> 0.15; 3 -> 0.08; 4 -> 0.04; else -> 0.02
    }

    companion object {
        /** Minimalny skład: 23 zawodników, po dwóch kandydatów na każdą pozycję w 6 bazowych ustawieniach. */
        val SQUAD_TEMPLATE: List<Position> = buildList {
            repeat(3) { add(Position.GK) }
            repeat(4) { add(Position.CB) }
            repeat(2) { add(Position.RB) }
            repeat(2) { add(Position.LB) }
            repeat(2) { add(Position.DM) }
            repeat(3) { add(Position.CM) }
            repeat(2) { add(Position.AMC) }
            add(Position.RW)
            add(Position.LW)
            repeat(3) { add(Position.ST) }
        }

        private val EXTRA_POSITIONS = listOf(
            Position.CB, Position.CM, Position.RW, Position.LW, Position.ST, Position.DM, Position.RB, Position.LB,
        )
        private val FOREIGN = listOf("BRA", "UKR", "SVK", "ESP")
        private val COLORS = listOf(
            "#1F4FA3", "#C62828", "#2E7D32", "#F9A825", "#FFFFFF", "#111111",
            "#6A1B9A", "#00838F", "#EF6C00", "#5D4037", "#90CAF9", "#AD1457",
        )
    }
}
