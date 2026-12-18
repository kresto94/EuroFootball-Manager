package efm.season

import efm.gen.WorldGenerator
import efm.model.Licence
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CareerTest {
    @Test
    fun `bezrobotny aplikuje rozmowa kontrakt i rezygnacja`() {
        val w = WorldGenerator(31).generate()
        val game = Game(w, LocalDate.of(2026, 7, 1), parallel = false)
        val m = game.startUnemployed(ManagerBackground.PRO, "POL", age = 38)
        assertNull(game.userClubId)
        assertEquals(25, m.reputation)
        val career = game.career
        // Wakat w IV lidze (licencja C wystarcza).
        val club = w.clubs.filter { it.countryCode == "POL" && w.league(it).level == 5 }.maxBy { it.reputation }
        game.staffMarket.dismiss(w.manager(club)!!, compensation = false)
        assertTrue(club in career.vacancies("POL"))
        val interview = assertIs<ApplyResult.InterviewOffered>(career.apply(club.id)).interview
        assertEquals(3, interview.questions.size)
        val offered = assertIs<JobResult.Offered>(career.answer(interview, listOf(1, 1, 1)))
        assertIs<JobResult.Hired>(career.accept(offered.offer))
        assertEquals(club.id, game.userClubId)
        assertEquals(m, w.manager(club))
        assertEquals(1, career.spells.size)
        // Druga aplikacja do tego samego klubu w ciągu 60 dni jest blokowana; reprezentacja Polski wymaga reputacji 65.
        assertIs<JobResult.Rejected>(career.applyNational("POL"))
        repeat(2) { game.advanceWeek() }
        assertTrue(career.savings > 0)
        career.resign()
        assertNull(game.userClubId)
        assertTrue(career.spells.single().to != null)
        assertEquals("rezygnacja", career.spells.single().endReason)
        // Język: czeski po polsku to ta sama rodzina (26 tygodni), węgierski – język izolowany (78).
        assertEquals(26, career.languageWeeks(career.language("CZE")))
        assertEquals(78, career.languageWeeks(career.language("HUN")))
        assertNull(career.startLanguage("CZE"))
        assertTrue(career.startCourse() != null) // brak oszczędności na kurs B
    }

    @Test
    fun `praca w kraju z tla wymaga przelaczenia innego kraju`() {
        val w = WorldGenerator(33).generate()
        val game = Game(w, LocalDate.of(2026, 7, 1), parallel = false)
        val m = game.startUnemployed(ManagerBackground.INTERNATIONAL, "POL", age = 45)
        m.licence = Licence.PRO
        val career = game.career
        assertTrue("CZE" !in w.activeCountries && w.activeCountries.size == 8)
        val club = w.clubs.filter { it.countryCode == "CZE" && w.league(it).level == 1 }.minBy { it.reputation }
        game.staffMarket.dismiss(w.manager(club)!!, compensation = false)
        career.repByCountry["CZE"] = 99.0
        val interview = assertIs<ApplyResult.InterviewOffered>(career.apply(club.id)).interview
        val offer = assertIs<JobResult.Offered>(career.answer(interview, listOf(0, interview.preferredStyle, 1))).offer
        val need = assertIs<JobResult.NeedsDeactivation>(career.accept(offer))
        assertEquals("CZE", need.country)
        assertTrue("NED" in need.candidates)
        assertIs<JobResult.Hired>(career.accept(offer, deactivate = "NED"))
        assertTrue("CZE" in w.activeCountries && "NED" !in w.activeCountries)
        assertEquals(club.id, game.userClubId)
        // Deklaracja ambitnego celu przesuwa cel zarządu.
        assertTrue(game.board.targetPosition >= 1)
    }

    @Test
    fun `selekcjoner slabej reprezentacji rownolegle z klubem a czolowej po odejsciu z klubu`() {
        val w = WorldGenerator(35).generate()
        val game = Game(w, LocalDate.of(2026, 7, 1), parallel = false)
        val club = w.clubs.first { it.countryCode == "POL" && w.league(it).level == 2 }
        val m = game.takeControl(club.id)
        val career = game.career
        val nt = game.national
        val weak = nt.ranking().drop(35).first().code
        val top = nt.ranking().first().code
        nt.manager(weak)?.let { it.nationalTeam = null }
        nt.manager(top)?.let { it.nationalTeam = null }
        assertIs<JobResult.Rejected>(career.applyNational(weak)) // reputacja europejska za niska
        career.repByCountry.clear()
        repeat(200) { career.cupWon("test", european = true, countryCode = "POL") } // reputacja europejska 100
        assertIs<JobResult.Hired>(career.applyNational(weak))
        assertEquals(weak, m.nationalTeam)
        assertEquals(club.id, game.userClubId)
        assertIs<JobResult.NeedsResignation>(career.applyNational(top))
        assertIs<JobResult.Hired>(career.applyNational(top, resignClub = true))
        assertEquals(top, m.nationalTeam)
        assertNull(game.userClubId)
        assertTrue(nt.manager(weak) == null)
    }
}
