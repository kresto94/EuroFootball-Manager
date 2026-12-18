package efm.season

import efm.gen.WorldGenerator
import efm.model.Facility
import efm.model.FinanceItem
import efm.model.SeatType
import efm.model.StandSide
import java.time.LocalDate
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFalse

class FinanceTest {
    private fun newGame(): Game {
        val w = WorldGenerator(33).generatePoland()
        return Game(w, LocalDate.of(2026, 7, 1), parallel = false)
    }

    @Test
    fun `frekwencja nie przekracza pojemnosci a ceny ja obnizaja`() {
        val g = newGame()
        for (league in g.world.leagues) for (id in league.clubIds.take(3)) {
            val home = g.world.club(id)
            val away = g.world.club(league.clubIds.last())
            val gate = g.finances.gate(home, away, LocalDate.of(2026, 9, 5))
            assertTrue(gate.attendance <= home.stadium.capacity, "${home.name}: ${gate.attendance} > ${home.stadium.capacity}")
        }
        val home = g.world.club(g.world.leagues.first { it.level == 1 }.clubIds[5])
        val away = g.world.club(g.world.leagues.first { it.level == 1 }.clubIds[6])
        val before = g.finances.gate(home, away, LocalDate.of(2026, 9, 5)).attendance
        for (t in SeatType.entries) home.finance.prices[t.ordinal] *= 3
        val after = g.finances.gate(home, away, LocalDate.of(2026, 9, 5)).attendance
        assertTrue(after < before, "$after >= $before")
    }

    @Test
    fun `budowa sektora konczy sie i podnosi pojemnosc`() {
        val g = newGame()
        val club = g.world.clubs.first { !it.stadium.municipal && it.stadium.stands.any { s -> s.sectors.size < 6 } }
        g.takeControl(club.id)
        club.balance = 50_000_000
        val stand = club.stadium.stands.first { it.sectors.size < 6 }
        val cap = club.stadium.capacity
        assertNull(g.finances.buildSector(club, stand.side, stand.sectors.size, SeatType.SEAT, 4))
        assertEquals(cap, club.stadium.capacity)
        repeat(12) { g.advanceWeek() }
        assertTrue(club.constructions.isEmpty())
        assertEquals(cap + 4 * SeatType.SEAT.perModule, club.stadium.capacity)
        assertTrue(club.finance.season[FinanceItem.CONSTRUCTION.ordinal] < 0)
    }

    @Test
    fun `budowa bez pieniedzy jest odrzucana`() {
        val g = newGame()
        val club = g.world.clubs.first { !it.stadium.municipal }
        club.balance = 0
        assertNotNull(g.finances.upgradeFacility(club, Facility.TRAINING))
    }

    @Test
    fun `kredyt wplywa na konto i jest splacany ratami`() {
        val g = newGame()
        val club = g.world.club(g.world.leagues.first { it.level == 1 }.clubIds[0])
        val before = club.balance
        val loan = assertNotNull(g.finances.takeLoan(club, 1_000_000, 5))
        assertEquals(before + 1_000_000, club.balance)
        assertTrue(loan.ratePercent in 4.0..10.0)
        val debt = club.finance.debt
        g.advanceWeek()
        assertTrue(club.finance.season[FinanceItem.LOAN.ordinal] < 0)
        assertTrue(club.finance.debt < debt)
        assertTrue(g.finances.takeLoan(club, Long.MAX_VALUE / 4, 5) == null)
    }

    @Test
    fun `brak licencji po awansie oznacza wynajety stadion`() {
        val g = newGame()
        val league = g.world.leagues.first { it.level == 1 }
        val club = g.world.club(league.clubIds.first())
        club.stadium.municipal = false
        for (st in club.stadium.stands) st.sectors.clear()
        assertTrue(g.finances.licenceGaps(club, league).isNotEmpty())
        g.finances.checkLicences(club.countryCode, Random(1))
        assertTrue(club.stadium.rented)
    }

    @Test
    fun `dlugie zadluzenie konczy sie ujemnymi punktami`() {
        val g = newGame()
        val club = g.world.club(g.world.leagues.first { it.level == 2 }.clubIds[3])
        club.balance = -50_000_000
        repeat(28) { g.advanceWeek() }
        val row = g.season(g.world.league(club)).table.row(club.id)
        assertEquals(5, row.deducted)
    }

    @Test
    fun `zarzad blokuje transfer ponad budzet`() {
        val g = newGame()
        val w = g.world
        val mine = w.leagues.first { it.level == 3 }.clubIds.first()
        g.takeControl(mine)
        val target = w.leagues.first { it.level == 1 }.clubIds.flatMap { w.squad(w.club(it)) }.filter { !it.isYouth }.maxBy { it.ca }
        w.club(mine).balance = 100_000_000
        val opening = g.bidFor(target)
        if (opening is Game.Opening.Ok) {
            val r = opening.talks.offer(TransferOffer(g.market.askingPrice(target, g.date) ?: 1_000_000_000))
            assertTrue(r is ClubResponse.Rejected && (r as ClubResponse.Rejected).reason.contains("Zarząd"), r.toString())
        }
        assertFalse(g.board.transferLeft > 100_000_000)
    }

    @Test
    fun `swiat po roku ma sensowne finanse`() {
        val g = newGame()
        repeat(30) { g.advanceWeek() }
        val top = g.world.leagues.first { it.level == 1 }.clubIds.map { g.world.club(it) }
        val negative = top.count { it.balance < 0 }
        assertTrue(negative <= 4, "ujemne saldo w Ekstraklasie: $negative")
        val att = top.sumOf { it.finance.attendanceSum } / top.sumOf { it.finance.homeMatches }.coerceAtLeast(1)
        assertTrue(att in 4000..25000, "frekwencja $att")
    }
}
