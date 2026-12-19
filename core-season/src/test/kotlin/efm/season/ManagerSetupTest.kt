package efm.season

import efm.gen.WorldGenerator
import efm.model.Licence
import efm.model.StaffAttr
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ManagerSetupTest {
    private val today = LocalDate.of(2026, 7, 1)

    private fun setup(bg: ManagerBackground = ManagerBackground.PRO, licence: Licence = Licence.A, langs: Set<String> = setOf("angielski")) =
        ManagerSetup("Jan", "Kowalski", LocalDate.of(1984, 5, 20), "Poznań", "wielkopolskie", "POL", langs, licence, bg,
            ManagerSetup.balanced(bg, licence))

    @Test
    fun `pula punktow pilnuje atrybutow, licencji i jezykow`() {
        val s = setup()
        assertNull(s.problem(today))
        assertTrue(s.remaining in 0 until ManagerSetup.ATTRS.size)
        assertEquals(42, s.ageOn(today))
        // Więcej punktów niż pula.
        val tooMuch = s.copy(attrs = s.attrs + (StaffAttr.TACTICS to ManagerSetup.MAX_ATTR) + (StaffAttr.MOTIVATION to ManagerSetup.MAX_ATTR))
        assertNotNull(tooMuch.problem(today))
        // Wyższa przeszłość i licencja = większa pula; języki nie zmieniają puli.
        assertTrue(ManagerSetup.points(ManagerBackground.INTERNATIONAL, Licence.B) > ManagerSetup.points(ManagerBackground.NONE, Licence.B))
        assertTrue(ManagerSetup.points(ManagerBackground.PRO, Licence.PRO) > ManagerSetup.points(ManagerBackground.PRO, Licence.C))
        assertEquals(s.remaining, s.copy(extraLanguages = emptySet()).remaining)
        assertNotNull(s.copy(birthDate = LocalDate.of(2005, 1, 1)).problem(today))
        assertNotNull(s.copy(firstName = " ").problem(today))
    }

    @Test
    fun `menedzer z kreatora startuje w klubie i bez pracy`() {
        val w = WorldGenerator(5).generate()
        val game = Game(w, today, parallel = false)
        val club = w.clubs.first { it.countryCode == "POL" && w.league(it).level == 1 }
        val s = setup(licence = Licence.PRO, langs = setOf("angielski", "niemiecki")).let { it.copy(attrs = ManagerSetup.balanced(it.background, it.licence)) }
        val m = game.startWithManager(s, club.id)
        assertEquals("Jan Kowalski", m.name)
        assertEquals(42, m.age)
        assertEquals(Licence.PRO, m.licence)
        assertEquals("Poznań", m.birthCity)
        for (a in ManagerSetup.ATTRS) assertEquals(s.attrs[a], m[a])
        assertEquals(club.id, game.userClubId)
        assertTrue(game.career.knowsLanguageOf("GER") && game.career.knowsLanguageOf("ENG") && game.career.knowsLanguageOf("POL"))

        val w2 = WorldGenerator(6).generate()
        val g2 = Game(w2, today, parallel = false)
        val m2 = g2.startWithManager(setup(bg = ManagerBackground.AMATEUR), null)
        assertNull(g2.userClubId)
        assertEquals(ManagerBackground.AMATEUR.reputation, m2.reputation)
        // Klub z rodzinnego miasta ocenia kandydaturę wyżej.
        val home = w2.clubs.firstOrNull { it.city == "Poznań" && it.countryCode == "POL" }
        if (home != null) assertEquals(6.0, g2.career.homeBonus(home))
        val sameRegion = w2.clubs.firstOrNull { it.region == "wielkopolskie" && it.city != "Poznań" }
        if (sameRegion != null) assertEquals(3.0, g2.career.homeBonus(sameRegion))
    }
}
