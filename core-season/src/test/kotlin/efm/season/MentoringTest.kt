package efm.season

import efm.gen.WorldGenerator
import efm.model.Attr
import efm.model.Habit
import efm.model.Hidden
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Mentoring, nawyki i ich zapis; edytor nazw klubów. */
class MentoringTest {
    private fun newGame(): Pair<Game, Int> {
        val w = WorldGenerator(41).generatePoland()
        val game = Game(w, LocalDate.of(2026, 7, 1), parallel = false)
        val club = w.leagues.first { it.level == 1 }.clubIds.first()
        game.takeControl(club)
        return game to club
    }

    @Test
    fun `generator daje czesci zawodnikow nawyki typowe dla pozycji`() {
        val w = WorldGenerator(41).generatePoland()
        val players = w.players.toList()
        val share = players.count { it.habits != 0 }.toDouble() / players.size
        assertTrue(share in 0.2..0.6, "udział z nawykami: $share")
        assertTrue(players.all { it.habitList.size <= Habit.MAX })
        assertTrue(players.filter { it.habits != 0 }.all { p -> p.habitList.all { it in Habit.typicalFor(p.mainPosition) } })
    }

    @Test
    fun `mentor przenosi cechy na podopiecznych`() {
        val (game, club) = newGame()
        val squad = game.world.squad(game.world.club(club))
        val mentor = squad.filter { it.age >= 27 }.maxBy { it[Attr.LEADERSHIP] }
        Hidden.entries.forEach { mentor.hidden[it.ordinal] = 19 }
        mentor.attrs[Attr.LEADERSHIP.ordinal] = 18
        val mentees = game.mentoring.candidates(mentor).take(3)
        assertTrue(mentees.isNotEmpty())
        mentees.forEach { p -> MentoringSystem.TRANSFERRED.forEach { p.hidden[it.ordinal] = 6 } }
        assertNull(game.mentoring.create(mentor, mentees))
        // Ten sam zawodnik nie może być w dwóch grupach, a 30-latek nie jest podopiecznym.
        assertNotNull(game.mentoring.create(mentor, mentees))
        val before = mentees.sumOf { p -> MentoringSystem.TRANSFERRED.sumOf { p[it] } }
        val rng = Random(3)
        repeat(30) { game.mentoring.week(rng) }
        val after = mentees.sumOf { p -> MentoringSystem.TRANSFERRED.sumOf { p[it] } }
        println("Mentoring: suma cech podopiecznych $before -> $after po 30 tygodniach")
        assertTrue(after >= before + mentees.size * 3, "$before -> $after")
        assertTrue(mentees.all { p -> MentoringSystem.TRANSFERRED.all { p[it] <= 20 } })
    }

    @Test
    fun `nauka nawyku trwa tygodnie i zapisuje sie w grze`() {
        val (game, club) = newGame()
        val p = game.world.squad(game.world.club(club)).first { it.age <= 22 && it.habitList.isEmpty() }
        p.hidden[Hidden.PROFESSIONALISM.ordinal] = 20
        assertNull(game.mentoring.startHabit(p, Habit.KILLER_BALLS))
        assertNotNull(game.mentoring.startHabit(p, Habit.RUNS_WITH_BALL))
        val weeks = p.habitWeeks
        assertTrue(weeks in 8..16)
        // Zapis w trakcie nauki.
        val out = ByteArrayOutputStream(); SaveGame.write(game, out)
        val loaded = SaveGame.read(ByteArrayInputStream(out.toByteArray())).also { it.afterLoad() }
        val q = loaded.world.player(p.id)
        assertEquals(Habit.KILLER_BALLS, q.habitInTraining)
        val rng = Random(5)
        repeat(weeks) { loaded.mentoring.week(rng) }
        assertNull(q.habitInTraining)
        assertTrue(q.has(Habit.KILLER_BALLS) || loaded.inbox.messages.any { "nie przyswoił" in it.title })
        loaded.mentoring.forgetHabit(q, Habit.KILLER_BALLS)
        assertTrue(!q.has(Habit.KILLER_BALLS))
    }

    @Test
    fun `przekwalifikowanie podnosi znajomosc pozycji w 3 do 9 miesiecy`() {
        val (game, club) = newGame()
        val p = game.world.squad(game.world.club(club)).first { it.mainPosition == efm.model.Position.CB && it.age in 22..28 }
        val to = efm.model.Position.DM
        assertNotNull(game.mentoring.startRetrain(p, efm.model.Position.GK))
        val before = p.familiarity(to)
        val ratingBefore = efm.model.PositionRating.rating(p, to)
        assertNull(game.mentoring.startRetrain(p, to))
        // Zapis w trakcie przekwalifikowania.
        val out = ByteArrayOutputStream(); SaveGame.write(game, out)
        val loaded = SaveGame.read(ByteArrayInputStream(out.toByteArray())).also { it.afterLoad() }
        val q = loaded.world.player(p.id)
        assertEquals(to, q.retrainPosition)
        val rng = Random(9)
        var weeks = 0
        while (q.retrainPosition != null && weeks < 60) { q.injuryDays = 0; loaded.mentoring.week(rng); weeks++ }
        assertEquals(20, q.familiarity(to))
        val expected = (20 - before) * loaded.mentoring.retrainWeeks(q, to) / 20
        assertTrue(weeks in (expected * 0.6).toInt()..(expected * 1.5 + 2).toInt(), "$weeks tygodni, oczekiwano ok. $expected")
        assertTrue(efm.model.PositionRating.rating(q, to) > ratingBefore)
        assertTrue(loaded.inbox.messages.any { "zna już pozycję" in it.title })
    }

    @Test
    fun `kluby AI tworza grupy mentorskie`() {
        val (game, club) = newGame()
        game.mentoring.aiSeason(Random(3))
        val groups = game.mentoring.groups
        val clubs = groups.map { game.world.player(it.mentorId).clubId }.toSet()
        assertTrue(club !in clubs, "grupy gracza ustawia gracz")
        assertTrue(clubs.size > game.world.clubs.size / 3, "grupy w ${clubs.size} z ${game.world.clubs.size} klubów")
        assertTrue(game.world.players.none { it.retrainPosition != null && it.clubId == club }, "nie za gracza")
        // Brak prawych obrońców w kadrze AI: klub przekwalifikowuje kogoś z nadmiarowej pozycji.
        val squads = game.world.clubs.filter { it.id != club }.map { c ->
            game.world.squad(c).filter { it.mainPosition != efm.model.Position.RB && it.retrainPosition == null }
        }
        val squad = squads.first { sq ->
            val seniors = sq.filter { !it.isYouth }
            val n = seniors.groupingBy { it.mainPosition }.eachCount()
            seniors.none { it.retrainPosition != null } && seniors.any { it.mainPosition != efm.model.Position.GK && it.age <= 28 &&
                n.getValue(it.mainPosition) > (Lifecycle.TEMPLATE[it.mainPosition] ?: 0) }
        }
        game.mentoring.aiRetrain(squad)
        val r = squad.singleOrNull { it.retrainPosition != null }
        assertTrue(r != null && r.retrainPosition == efm.model.Position.RB && r.age <= 28, "przekwalifikowanie AI: $r")
        val seen = HashSet<Int>()
        for (g in groups) {
            val m = game.world.player(g.mentorId)
            assertTrue(seen.add(m.id))
            for (id in g.menteeIds) {
                assertTrue(seen.add(id), "zawodnik w dwóch grupach")
                assertTrue(game.mentoring.canBeMentored(game.world.player(id), m))
            }
        }
        // Kolejny sezon: grupy AI ustawiane od nowa, bez duplikatów.
        val n = groups.size
        game.mentoring.aiSeason(Random(4))
        assertTrue(game.mentoring.groups.size in (n * 0.8).toInt()..(n * 1.2).toInt())
    }

    @Test
    fun `edytor nazw zmienia nazwe i pilnuje unikalnosci`() {
        val (game, club) = newGame()
        val other = game.world.clubs.first { it.id != club }
        assertNotNull(game.renameClub(club, other.name.uppercase(), "ABC"))
        assertNotNull(game.renameClub(club, "Ok", "ABC"))
        assertNotNull(game.renameClub(club, "Nowa Nazwa", "A"))
        assertNull(game.renameClub(club, "  Nowa   Nazwa ", "nn1"))
        assertEquals("Nowa Nazwa", game.world.club(club).name)
        assertEquals("NN1", game.world.club(club).shortName)
        val out = ByteArrayOutputStream(); SaveGame.write(game, out)
        val loaded = SaveGame.read(ByteArrayInputStream(out.toByteArray()))
        assertEquals("Nowa Nazwa", loaded.world.club(club).name)
    }
}
