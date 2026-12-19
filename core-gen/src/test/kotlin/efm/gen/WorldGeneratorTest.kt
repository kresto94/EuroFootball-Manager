package efm.gen

import efm.model.Position
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WorldGeneratorTest {
    private val world = WorldGenerator(seed = 42).generatePoland()

    @Test
    fun `polska ma 254 kluby na 5 poziomach`() {
        assertEquals(254, world.clubs.size)
        val byLevel = world.leagues.groupBy { it.level }.mapValues { (_, ls) -> ls.sumOf { it.clubIds.size } }
        assertEquals(mapOf(1 to 18, 2 to 18, 3 to 18, 4 to 72, 5 to 128), byLevel)
        assertEquals(4, world.leagues.count { it.level == 4 })
        assertEquals(8, world.leagues.count { it.level == 5 })
    }

    @Test
    fun `kazdy klub moze wystawic pelna osiemnastke na kazda pozycje`() {
        for (club in world.clubs) {
            val seniors = world.squad(club).filter { !it.isYouth }
            assertTrue(seniors.size >= 23, "${club.name}: ${seniors.size} seniorów")
            val count = seniors.groupingBy { it.mainPosition }.eachCount()
            for ((pos, min) in WorldGenerator.SQUAD_TEMPLATE.groupingBy { it }.eachCount()) {
                assertTrue(count.getOrDefault(pos, 0) >= min, "${club.name}: za mało ${pos.label}")
            }
            assertTrue(world.squad(club).any { it.isYouth && it.mainPosition == Position.GK }, "${club.name}: brak bramkarza U19")
        }
    }

    @Test
    fun `ten sam seed daje ten sam swiat, inny seed inny`() {
        val again = WorldGenerator(seed = 42).generatePoland()
        assertEquals(world.players.map { it.name }, again.players.map { it.name })
        val other = WorldGenerator(seed = 43).generatePoland()
        assertTrue(world.players.take(50).map { it.name } != other.players.take(50).map { it.name })
    }

    @Test
    fun `nazwy z pliku klubow i brak zablokowanych nazwisk`() {
        assertEquals("Kolejarz Poznań", world.clubs.first().name)
        assertEquals(world.clubs.size, world.clubs.map { it.name }.toSet().size)
        val blocked = DataFiles.names().blocked
        assertTrue(world.players.none { it.name in blocked })
    }

    @Test
    fun `wyzsza liga jest silniejsza`() {
        fun avgCa(level: Int) = world.leagues.filter { it.level == level }
            .flatMap { l -> l.clubIds.flatMap { world.squad(world.club(it)) } }
            .filter { !it.isYouth }.map { it.ca }.average()
        val levels = (1..5).map { avgCa(it) }
        assertTrue(levels.zipWithNext().all { (a, b) -> a > b }, "Średnie CA: $levels")
        assertTrue(world.players.all { it.pa >= it.ca && it.ca in 1..200 })
    }

    @Test
    fun `caly swiat ma 49 krajow i 1726 klubow z pelnymi kadrami`() {
        val all = WorldGenerator(seed = 1).generate()
        assertEquals(49, all.countries.size)
        assertEquals(1726, all.clubs.size)
        assertEquals(WorldGenerator.DEFAULT_ACTIVE, all.activeCountries)
        for (seed in DataFiles.countries()) {
            val leagues = all.leaguesOf(seed.code)
            assertEquals(seed.tiers.map { it.size }, leagues.map { it.clubIds.size }, seed.code)
            // Nazwy klubów w kraju są unikalne.
            val names = leagues.flatMap { it.clubIds }.map { all.club(it).name }
            assertEquals(names.size, names.toSet().size, "${seed.code}: powtórzone nazwy klubów")
        }
        assertTrue(all.clubs.any { it.name == "FC Isar Monachium" })
        for (club in all.clubs) {
            val seniors = all.squad(club).filter { !it.isYouth }
            val count = seniors.groupingBy { it.mainPosition }.eachCount()
            for ((pos, min) in WorldGenerator.SQUAD_TEMPLATE.groupingBy { it }.eachCount()) {
                assertTrue(count.getOrDefault(pos, 0) >= min, "${club.name}: za mało ${pos.label}")
            }
        }
        // Angielska ekstraklasa silniejsza od polskiej, polska od andorskiej.
        fun topCa(code: String) = all.leaguesOf(code).first().clubIds.flatMap { all.squad(all.club(it)) }
            .filter { !it.isYouth }.map { it.ca }.average()
        assertTrue(topCa("ENG") > topCa("POL") && topCa("POL") > topCa("AND"))
    }
}
