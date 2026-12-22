package efm.gen

import efm.model.Club
import efm.model.Economy
import efm.model.SquadRole
import java.time.LocalDate
import efm.model.Country
import efm.model.League
import efm.model.Position
import efm.model.SeasonCalendar
import efm.model.World
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Generator świata (GDD: Świat gry). Polska: 5 poziomów, 254 kluby. Pozostałe 48 krajów z pliku
 * data/countries/countries.json: 1–3 poziomy. Ten sam seed daje ten sam świat.
 */
class WorldGenerator(private val seed: Long, private val start: LocalDate = LocalDate.of(2026, 7, 1)) {
    private val rng = Random(seed)
    private val names = DataFiles.names()
    private val players = PlayerGenerator(rng, names)
    private val staffGen = StaffGenerator(rng, players)

    /** Sama Polska (testy, szybkie prototypy). */
    fun generatePoland(): World {
        val world = World(seed)
        buildPoland(world)
        world.activeCountries += "POL"
        generateSquads(world)
        finishWorld(world)
        return world
    }

    /**
     * Cały świat: Polska i 48 krajów. [active] to kraje aktywne (pełna symulacja), maks. 8, zawsze z Polską.
     */
    fun generate(active: Set<String> = DEFAULT_ACTIVE): World {
        require(active.size <= MAX_ACTIVE) { "Maksymalnie $MAX_ACTIVE krajów aktywnych" }
        val world = World(seed)
        buildPoland(world)
        for (seed in DataFiles.countries()) buildCountry(world, seed)
        val unknown = active - world.countries.keys
        require(unknown.isEmpty()) { "Nieznane kraje: $unknown" }
        world.activeCountries += "POL"
        world.activeCountries += active
        generateSquads(world)
        finishWorld(world)
        return world
    }

    /**
     * Agenci, kontrakty, stadiony, sztab i finanse startowe. Kontrakty i stadiony liczą się równolegle
     * (ziarno na klub, jak kadry); sztab i finanse po kolei, bo sztab dostaje kolejne id ze wspólnej puli.
     */
    private fun finishWorld(world: World) {
        staffGen.createAgents(world, maxOf(20, world.players.size / 40))
        val clubs = world.clubs.toList()
        java.util.stream.IntStream.range(0, clubs.size).parallel().forEach { i ->
            val club = clubs[i]
            val r = Random(seed * 999_983L + club.id * 104_729L + 5)
            val sg = StaffGenerator(r, players)
            val level = world.league(club).level
            club.owner = StadiumBuilder.owner(club, level, r)
            club.stadium = StadiumBuilder.build(club, level, world.countries.getValue(club.countryCode).strength, r)
            club.stadiumCapacity = club.stadium.nominalCapacity
            club.fans = StadiumBuilder.fans(club, r)
            val seniors = world.squad(club).filter { !it.isYouth }.sortedByDescending { it.ca }
            for ((rank, p) in seniors.withIndex()) sg.initialContract(world, p, club, sg.roleFor(rank, p.age), start)
            for (p in world.squad(club).filter { it.isYouth }) sg.initialContract(world, p, club, SquadRole.PROSPECT, start)
        }
        for (club in clubs) {
            staffGen.staffClub(world, club, start)
            val bill = world.squad(club).sumOf { (it.contract?.wage ?: 0).toLong() } + world.staffOf(club).sumOf { (it.contract?.wage ?: 0).toLong() }
            club.incomeBase = (bill / 0.8 * (0.97 + 0.1 * rng.nextDouble())).toLong()
            club.incomeReputation = club.reputation
            club.balance = (club.incomeBase * 52 * 0.2 * (0.5 + rng.nextDouble())).toLong()
        }
    }

    // ---------- Polska ----------

    private fun buildPoland(world: World) {
        val country = Country("POL", "Polska", strength = 65, winterBreak = true)
        world.countries[country.code] = country

        val seeds = DataFiles.polishClubs()
        require(seeds.size >= 54) { "clubs.json musi mieć co najmniej 54 kluby (3 najwyższe poziomy)" }
        val towns = DataFiles.polishTowns()

        // Zasady awansów i spadków (GDD: tabela Polski).
        val ek = newLeague(world, country, "Ekstraklasa", 1, null, relegated = 3)
        val l1 = newLeague(world, country, "I liga", 2, null, promoted = 2, playoff = 3..6, relegated = 3)
        val l2 = newLeague(world, country, "II liga", 3, null, promoted = 2, playoff = 3..6, relegated = 4)
        for ((i, league) in listOf(ek, l1, l2).withIndex()) {
            seeds.subList(i * 18, i * 18 + 18).forEach { s ->
                addClub(world, league, s.name, s.short, s.city, s.region, polishReputation(league.level))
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
            val league = newLeague(world, country, "III liga", 4, group.name, group.regions, promoted = 1, relegated = 2)
            var r = 0
            while (league.clubIds.size < 18) {
                val region = group.regions[r % group.regions.size]
                addGeneratedClub(world, league, nextTown(region), region, towns.clubNamePatterns, polishReputation(4))
                r++
            }
        }
        for (group in towns.fourthLeagueGroups) {
            val league = newLeague(world, country, "IV liga", 5, group.name, group.regions, promoted = 1)
            for (region in group.regions) repeat(8) {
                addGeneratedClub(world, league, nextTown(region), region, towns.clubNamePatterns, polishReputation(5))
            }
        }
    }

    private fun polishReputation(level: Int): () -> Int {
        val (lo, hi) = when (level) {
            1 -> 58 to 76
            2 -> 40 to 60
            3 -> 30 to 48
            4 -> 18 to 35
            else -> 8 to 24
        }
        return { rng.nextInt(lo, hi + 1) }
    }

    // ---------- Pozostałe kraje ----------

    private fun buildCountry(world: World, seed: CountrySeed) {
        val country = Country(
            seed.code, seed.name, seed.strength,
            if (seed.springAutumn) SeasonCalendar.SPRING_AUTUMN else SeasonCalendar.AUTUMN_SPRING,
            seed.winterBreak,
        )
        world.countries[country.code] = country
        countrySeeds[country.code] = seed

        val leagues = seed.tiers.mapIndexed { i, tier ->
            val down = seed.swaps.getOrNull(i) ?: 0
            val up = if (i == 0) 0 else seed.swaps[i - 1]
            // Przy wymianie 3+ drużyn: bezpośredni awans o jedno miejsce mniej, plus baraż o miejsca 3–6.
            val (promoted, playoff) = if (up >= 3) (up - 1) to (up..up + 3) else up to null
            newLeague(world, country, tier.name, i + 1, null, promoted = promoted, playoff = playoff, relegated = down)
        }

        // Ręczne nazwy czołowych klubów trafiają do najwyższej ligi, z najwyższą reputacją.
        val top = leagues.first()
        for (p in seed.parodies.take(seed.tiers[0].size)) {
            addClub(world, top, p.name, p.short, p.city, "", reputation(seed.strength, 1, bonus = 7))
        }

        // Reszta z wzorców nazw i listy miast: najpierw duże miasta (lista od największego), maks. 3 kluby w mieście.
        val usedNames = world.clubs.filter { it.countryCode == seed.code }.map { it.name }.toMutableSet()
        val perCity = HashMap<String, Int>()
        for (p in seed.parodies) perCity.merge(p.city, 1, Int::plus)
        var cityIdx = 0
        for ((i, league) in leagues.withIndex()) {
            while (league.clubIds.size < seed.tiers[i].size) {
                val city = pickCity(seed.cities, perCity, cityIdx).also { cityIdx++ }
                var name: String
                var tries = 0
                do {
                    name = seed.patterns.random(rng).replace("{city}", city)
                    tries++
                } while (name in usedNames && tries < 30)
                if (name in usedNames) name = "$name ${usedNames.count { it.startsWith(name) } + 1}"
                usedNames += name
                perCity.merge(city, 1, Int::plus)
                val short = city.filter { it.isLetter() }.take(3).uppercase()
                addClub(world, league, name, short, city, "", reputation(seed.strength, i + 1, bonus = 0))
            }
        }
    }

    private fun pickCity(cities: List<String>, perCity: Map<String, Int>, idx: Int): String {
        // Przechodzimy listę cyklicznie; miasto z listy pojawia się kolejny raz dopiero po wyczerpaniu wszystkich.
        for (k in cities.indices) {
            val c = cities[(idx + k) % cities.size]
            val limit = if (cities.indexOf(c) < 5) 3 else 2
            if (perCity.getOrDefault(c, 0) < limit || cities.toSet().size == 1) return c
        }
        return cities[idx % cities.size]
    }

    private fun reputation(strength: Int, level: Int, bonus: Int): () -> Int {
        val center = strength - 14 * (level - 1) + bonus
        return { (center + rng.nextInt(-10, 11)).coerceIn(3, 99) }
    }

    private val countrySeeds = HashMap<String, CountrySeed>()

    // ---------- Wspólne ----------

    private fun newLeague(
        world: World, country: Country, name: String, level: Int, group: String?,
        regions: List<String> = emptyList(), promoted: Int = 0, playoff: IntRange? = null, relegated: Int = 0,
    ): League {
        val league = League(world.leagues.size, country.code, name, level, group, regions = regions,
            promoted = promoted, playoff = playoff, relegated = relegated)
        world.leagues += league
        country.leagueIds += league.id
        return league
    }

    private fun addGeneratedClub(world: World, league: League, town: String, region: String, patterns: List<String>, rep: () -> Int) {
        val prefix = patterns.random(rng)
        val name = "$prefix $town"
        val short = town.filter { it.isLetter() }.take(3).uppercase()
        addClub(world, league, name, short, town, region, rep)
    }

    private fun addClub(world: World, league: League, name: String, short: String, city: String, region: String, rep: () -> Int) {
        val reputation = rep()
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
            trainingFacilities = facility(reputation),
            youthFacilities = facility(reputation),
            youthRecruitment = when { reputation < 30 -> 1; reputation < 55 -> 2; reputation < 78 -> 3; else -> 4 },
            coaching = (reputation / 5.0 + rng.nextDouble(-2.5, 2.5)).roundToInt().coerceIn(1, 20),
        )
        world.clubs += club
        league.clubIds += club.id
    }

    private fun facility(reputation: Int) = (reputation / 10.0 + rng.nextDouble(-1.5, 1.5)).roundToInt().coerceIn(1, 10)

    private fun stadiumCapacity(level: Int, reputation: Int): Int {
        // Pojemność rośnie z reputacją; poziom ligi tylko ją ogranicza (mały kraj = mniejsze stadiony).
        val raw = 300.0 * Math.pow(1.06, reputation.toDouble())
        // Powyżej 25 tys. wzrost spłaszczony: czołowe ligi średnio ok. 40–50 tys., największe areny 60–80 tys.
        val base = if (raw > 25_000) 25_000 + (raw - 25_000) * 0.55 else raw
        val cap = when (level) { 1 -> 90_000; 2 -> 35_000; 3 -> 15_000; 4 -> 5_000; else -> 2_500 }
        val v = (base * (0.7 + rng.nextDouble() * 0.6)).coerceIn(200.0, cap.toDouble())
        return (v / 100).roundToInt() * 100
    }

    /**
     * Kadry wszystkich klubów, liczone równolegle na wszystkich rdzeniach. Każdy klub ma własny generator
     * z ziarnem zależnym od seeda świata i numeru klubu oraz własny blok id zawodników, więc wynik nie zależy
     * od kolejności wątków: ten sam seed daje ten sam świat.
     */
    private fun generateSquads(world: World) {
        val clubs = world.clubs.toList()
        val base = world.nextPlayerId
        val results = arrayOfNulls<List<efm.model.Player>>(clubs.size)
        java.util.stream.IntStream.range(0, clubs.size).parallel().forEach { i ->
            val clubRng = Random(seed * 1_000_003L + clubs[i].id * 7919L + 17)
            val gen = PlayerGenerator(clubRng, names).also { it.nextId = base + i * ID_BLOCK }
            results[i] = SquadGen(world, clubRng, gen).generate(clubs[i])
        }
        for ((i, club) in clubs.withIndex()) for (p in results[i]!!) {
            world.addPlayer(p)
            club.playerIds += p.id
        }
    }

    /** Generator jednej kadry (GDD: Gwarantowany skład): szablon 23 zawodników, dodatkowi seniorzy, juniorzy U19. */
    private inner class SquadGen(val world: World, val rng: Random, val players: PlayerGenerator) {
        val out = ArrayList<efm.model.Player>()

        fun generate(club: Club): List<efm.model.Player> {
            val level = world.league(club.leagueId).level
            val meanCa = 40.0 + club.reputation * 1.1
            val seniorSize = when (level) { 1 -> 26; 2 -> 25; 3 -> 24; else -> 23 } + rng.nextInt(0, 3)
            val positions = SQUAD_TEMPLATE.toMutableList()
            while (positions.size < seniorSize) positions += EXTRA_POSITIONS.random(rng)

            val depth = HashMap<Position, Int>()
            for (pos in positions) {
                val d = depth.getOrDefault(pos, 0)
                depth[pos] = d + 1
                val offset = when (d) { 0 -> 0.0; 1 -> -10.0; else -> -18.0 }
                val age = seniorAge()
                val ca = (meanCa + offset + ageCurve(age) + players.gaussian() * 8.0).coerceIn(15.0, 190.0)
                add(club, pos, ca, age, level, isYouth = false)
            }

            // Szkółka na start: kilku juniorów 12–15 lat.
            repeat(rng.nextInt(4, 12)) { club.school += Academy.newProspect(club, world.countries.getValue(club.countryCode).strength, rng, meanCa) }

            val youthCount = rng.nextInt(6, 13)
            repeat(youthCount) { i ->
                val pos = if (i == 0) Position.GK else Position.entries.filter { it != Position.GK }.random(rng)
                val ca = (meanCa * 0.6 + players.gaussian() * 8.0).coerceIn(10.0, 150.0)
                add(club, pos, ca, rng.nextInt(16, 19), level, isYouth = true)
            }
            check(out.size <= ID_BLOCK) { "Kadra ${club.name} przekracza blok id" }
            return out
        }

        private fun add(club: Club, pos: Position, ca: Double, age: Int, level: Int, isYouth: Boolean) {
            val nationality = nationalityFor(club, level, isYouth)
            val p = players.create(pos, ca, age, nationality, club.id, isYouth)
            if (isYouth) p.homegrownClubId = club.id
            out += p
        }

        private fun nationalityFor(club: Club, level: Int, isYouth: Boolean): String {
            val code = club.countryCode
            if (code == "POL") {
                return if (!isYouth && rng.nextDouble() < polishForeignShare(level)) POLISH_IMPORTS.random(rng) else "POL"
            }
            val seed = countrySeeds.getValue(code)
            if (isYouth) return if (rng.nextDouble() < 0.9) code else weighted(seed.namePools)
            // Bogatsze ligi sprowadzają więcej zawodników z zagranicy (poza pulami z pliku danych).
            val country = world.countries.getValue(code)
            val importShare = ((country.strength - 55) / 100.0).coerceAtLeast(0.0) * Math.pow(0.5, (level - 1).toDouble())
            if (rng.nextDouble() < importShare) return weighted(GLOBAL_IMPORTS)
            return weighted(seed.namePools)
        }

        private fun weighted(weights: Map<String, Int>): String {
            var r = rng.nextInt(weights.values.sum())
            for ((k, w) in weights) { r -= w; if (r < 0) return k }
            return weights.keys.first()
        }

        /**
         * Krzywa wieku przy generowaniu: młodzi poniżej szczytu, który przypada na 25–30 lat. Bez niej 20-latkowie
         * startowali na poziomie klubu i z zapasem potencjału, przez co poziom świata rósł o ok. 20 pkt w 7 lat.
         */
        private fun ageCurve(age: Int): Double = when {
            age <= 18 -> -16.0
            age <= 23 -> -16.0 + (age - 18) * 2.8
            age <= 30 -> 1.0
            age <= 32 -> 0.0
            else -> -3.0
        }

        private fun seniorAge(): Int {
            // Rozkład trójkątny 17–35 ze szczytem ok. 25 lat.
            val a = rng.nextInt(17, 36)
            val b = rng.nextInt(17, 36)
            return ((a + b) / 2.0).roundToInt()
        }
    }

    private fun polishForeignShare(level: Int): Double = when (level) {
        1 -> 0.30; 2 -> 0.15; 3 -> 0.08; 4 -> 0.04; else -> 0.02
    }

    companion object {
        const val MAX_ACTIVE = 8
        /** Blok id zawodników na klub przy generowaniu świata (kadra ma najwyżej ok. 40 osób). */
        const val ID_BLOCK = 48
        /** Domyślnie: Polska i 7 krajów z najsilniejszymi ligami. */
        val DEFAULT_ACTIVE = setOf("POL", "ENG", "ESP", "ITA", "GER", "FRA", "POR", "NED")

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
        private val POLISH_IMPORTS = listOf("BRA", "UKR", "SVK", "ESP", "POR", "CRO", "SRB", "CZE", "NGA", "BLR")
        private val GLOBAL_IMPORTS = mapOf(
            "BRA" to 14, "ARG" to 9, "FRA" to 9, "POR" to 7, "ESP" to 6, "NED" to 5, "BEL" to 4, "SEN" to 7,
            "NGA" to 7, "SRB" to 5, "CRO" to 5, "DEN" to 3, "SWE" to 3, "NOR" to 3, "GER" to 4, "ITA" to 3,
            "POL" to 4, "CZE" to 2, "UKR" to 3, "TUR" to 2, "SCO" to 2, "IRL" to 2,
        )
        private val COLORS = listOf(
            "#1F4FA3", "#C62828", "#2E7D32", "#F9A825", "#FFFFFF", "#111111",
            "#6A1B9A", "#00838F", "#EF6C00", "#5D4037", "#90CAF9", "#AD1457",
        )
    }
}
