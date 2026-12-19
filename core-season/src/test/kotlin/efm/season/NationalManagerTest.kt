package efm.season

import efm.gen.WorldGenerator
import efm.model.Position
import efm.sim.Formation
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NationalManagerTest {
    @Test
    fun `selekcjoner gracza powoluje kadre ustawia sklad i prowadzi mecz`() {
        val w = WorldGenerator(41).generate()
        val game = Game(w, LocalDate.of(2026, 7, 1), parallel = false)
        game.startUnemployed(ManagerBackground.PRO, "POL", age = 45)
        val career = game.career
        val nt = game.national
        val code = nt.ranking()[20].code
        nt.manager(code)?.let { it.nationalTeam = null }
        repeat(200) { career.cupWon("test", european = true, countryCode = "POL") }
        assertIs<JobResult.Hired>(career.applyNational(code))

        // „Dalej” zatrzymuje się na powołaniach przed oknem.
        var stop: Game.Stop
        do stop = game.continueGame(120) while (stop !is Game.Stop.NationalCallUps)
        assertEquals(code, stop.code)
        assertEquals(23, stop.size)
        val callUpDay = game.date
        // Kadra gracza: 2 najlepszych bramkarzy i 18 zawodników z pola spoza czołówki (celowo inna niż asystenta).
        val cands = nt.callUpCandidates(code)
        val gks = cands.filter { it.mainPosition == Position.GK }.take(2)
        val outfield = cands.filter { it.mainPosition != Position.GK }.drop(5).take(18)
        assertNotNull(nt.setUserCallUps(listOf(gks[0].id) + outfield.take(10).map { it.id }, 23)) // za mało
        assertNotNull(nt.setUserCallUps(outfield.map { it.id }, 23)) // bez bramkarzy
        val chosen = gks + outfield
        assertNull(nt.setUserCallUps(chosen.map { it.id }, 23))

        do stop = game.continueGame(120) while (stop !is Game.Stop.NationalMatchDay)
        assertTrue(game.date.isAfter(callUpDay))
        assertEquals(chosen.map { it.id }.toSet(), nt.team(code).callups.toSet())
        val f = stop.fixture
        // Ustawienie i skład gracza z kadry.
        nt.userFormation = Formation.ALL.first { it.name != nt.userFormation.name }
        val sheet = nt.suggestedSheet()
        assertEquals(nt.userFormation.name, sheet.formation.name)
        assertTrue(sheet.players.all { it.id in nt.team(code).callups })
        nt.setUserLineup(sheet.players, sheet.bench)
        val reaction = nt.prematchTalk(f, TeamTalk.MOTIVATE)
        assertEquals(reaction, nt.prematchTalk(f, TeamTalk.CALM)) // jedna odprawa na mecz
        val capsBefore = w.players.filter { it.nationality == code }.associate { it.id to it.caps }
        game.continueGame(1)
        assertTrue(f.played)
        assertNull(nt.prematchTalkReaction)
        assertTrue(sheet.players.count { it.caps > 0 } >= 10)
        // Grają tylko powołani (kadra pełna, nikt spoza niej nie dochodzi).
        val played = w.players.filter { it.nationality == code && it.caps > capsBefore.getValue(it.id) }.map { it.id }
        assertTrue(played.size >= 11 && played.all { id -> chosen.any { it.id == id } })
        // Zapis: ustawienie i skład reprezentacji przetrwają.
        val out = ByteArrayOutputStream()
        SaveGame.write(game, out)
        val loaded = SaveGame.read(ByteArrayInputStream(out.toByteArray())).also { it.afterLoad() }
        assertEquals(nt.userFormation.name, loaded.national.userFormation.name)
        assertEquals(nt.userLineup, loaded.national.userLineup)
        // Kolejne okno: propozycja opiera się na poprzednich powołaniach.
        val next = loaded.national.proposedCallUps(code, 23)
        assertTrue(next.count { it.id in chosen.map { c -> c.id } } >= 15)
    }
}
