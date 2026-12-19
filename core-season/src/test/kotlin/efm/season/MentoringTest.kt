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
