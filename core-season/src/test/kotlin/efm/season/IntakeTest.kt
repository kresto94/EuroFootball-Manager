package efm.season

import efm.gen.WorldGenerator
import efm.model.Prospect
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Nabór do U19: gracz wybiera z całego rocznika, bez decyzji wybiera asystent. */
class IntakeTest {
    private fun setup(): Pair<Game, Int> {
        val w = WorldGenerator(43).generatePoland()
        val game = Game(w, LocalDate.of(2026, 7, 1), parallel = false)
        val clubId = w.leagues.first { it.level == 1 }.clubIds.first()
        game.takeControl(clubId)
        val club = w.club(clubId)
        club.school.clear()
        repeat(7) { club.school += Prospect(15, 6 + it, 10, 90 + it * 5) }
        return game to clubId
    }

    @Test
    fun `gracz wybiera juniorow z rocznika a reszta odchodzi`() {
        val (game, clubId) = setup()
        val w = game.world
        val before = w.players.size
        game.lifecycle.intakeDay(Random(1), game.lastLifecycle, game.date)
        val cands = game.intakeCandidates
        assertEquals(7, cands.size, "cały rocznik do wyboru")
        assertTrue(cands.all { it.clubId == clubId && it.isYouth })
        assertNotNull(game.intakeDeadline)

        // Zapis w trakcie otwartego naboru.
        val out = ByteArrayOutputStream(); SaveGame.write(game, out)
        val loaded = SaveGame.read(ByteArrayInputStream(out.toByteArray())).also { it.afterLoad() }
        assertEquals(cands.map { it.id }, loaded.intakeCandidates.map { it.id })

        assertNotNull(game.decideIntake(emptyList()), "trzeba zatrzymać kogoś")
        assertNotNull(game.decideIntake(listOf(-5)), "obcy zawodnik")
        val room = game.intakeRoom
        if (room < cands.size) assertNotNull(game.decideIntake(cands.take(room + 1).map { it.id }), "limit U19")
        val keep = cands.takeLast(2).map { it.id }
        assertNull(game.decideIntake(keep))
        assertNull(game.intakePending)
        assertEquals(before + 2, w.players.size)
        assertTrue(keep.all { w.player(it).clubId == clubId })
        assertTrue(cands.filter { it.id !in keep }.all { w.playerOrNull(it.id) == null && it.id !in w.club(clubId).playerIds })
    }

    @Test
    fun `bez decyzji asystent wybiera po terminie`() {
        val (game, clubId) = setup()
        game.lifecycle.intakeDay(Random(2), game.lastLifecycle, game.date)
        val ids = game.intakeCandidates.map { it.id }
        val n = ids.size
        repeat(Lifecycle.INTAKE_DAYS.toInt() + 1) { game.advanceDay() }
        assertNull(game.intakePending)
        val youthNew = ids.count { game.world.playerOrNull(it)?.clubId == clubId }
        // Przełom roku 1.07 w trakcie naboru zwalnia miejsca w U19, więc limit liczymy po terminie.
        assertTrue(youthNew in 1..Lifecycle.MAX_INTAKE && youthNew < n, "asystent zatrzymał $youthNew z $n")
        assertTrue(game.inbox.messages.any { it.title.contains("wybrał asystent") })
    }
}
