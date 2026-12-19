package efm.season

import efm.gen.WorldGenerator
import efm.model.Player
import efm.model.SquadRole
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Wypożyczenia, premie warunkowe, morale i obietnice, prośby do zarządu. */
class SquadLifeTest {
    private fun newGame(seed: Long = 31): Pair<Game, Int> {
        val w = WorldGenerator(seed).generatePoland()
        val game = Game(w, LocalDate.of(2026, 7, 1), parallel = false)
        val club = w.leagues.first { it.level == 1 }.clubIds.first()
        game.takeControl(club)
        return game to club
    }

    /** Rezerwowy innego klubu Ekstraklasy (do wypożyczenia). */
    private fun reserve(game: Game, user: Int): Player {
        val w = game.world
        val other = w.leagues.first { it.level == 1 }.clubIds.first { it != user }
        val p = w.squad(w.club(other)).filter { !it.isYouth }.sortedByDescending { it.ca }.drop(14).first()
        p.joinedDay = game.date.toEpochDay() - 1000
        return p
    }

    @Test
    fun `wypozyczenie dziala do konca sezonu a pensje dziela kluby`() {
        val (game, user) = newGame()
        val w = game.world
        val p = reserve(game, user)
        val parent = p.clubId
        val msg = game.requestLoan(p, LoanOffer(user, 50))
        assertEquals(user, p.clubId, msg)
        val loan = assertNotNull(p.loan)
        assertEquals(parent, loan.parentClubId)
        assertEquals(LocalDate.of(2027, 6, 30), loan.until)
        assertTrue(p.id in w.club(user).playerIds && p.id !in w.club(parent).playerIds)
        // Nie na sprzedaż, nie do zwolnienia, dopłata klubu macierzystego.
        assertNull(game.market.askingPrice(p, game.date))
        assertIs<Game.Opening.Refused>(game.contractTalks(p))
        val wage = p.contract!!.wage.toLong()
        assertEquals(wage / 2, game.loans.borrowerWage(p))
        assertEquals(wage - wage / 2, game.loans.parentWages()[parent])
        // Koniec wypożyczenia: powrót.
        game.loans.day(loan.until)
        assertEquals(parent, p.clubId)
        assertNull(p.loan)
        assertTrue(p.id in w.club(parent).playerIds && p.id !in w.club(user).playerIds)
    }

    @Test
    fun `obowiazkowy wykup przenosi zawodnika na koniec wypozyczenia`() {
        val (game, user) = newGame()
        val w = game.world
        val p = reserve(game, user)
        val parent = w.club(p.clubId)
        val borrower = w.leagues.first { it.level == 1 }.clubIds.map { w.club(it) }.first { it.id != user && it.id != parent.id }
        borrower.balance = 50_000_000
        game.loans.start(p, borrower, LoanOffer(borrower.id, 100, 300_000), obligatory = true)
        val before = parent.balance
        game.loans.day(p.loan!!.until)
        assertNull(p.loan)
        assertEquals(borrower.id, p.clubId)
        assertTrue(parent.balance >= before + 300_000 * 0.9, "klub macierzysty dostał kwotę wykupu")
    }

    @Test
    fun `premia za wystepy jest placona po spelnieniu warunku a kontroferta ja zachowuje`() {
        val (game, user) = newGame()
        val w = game.world
        val p = reserve(game, user)
        val seller = w.club(p.clubId)
        val buyer = w.club(user)
        buyer.balance = 50_000_000
        val asking = game.market.askingPrice(p, game.date)!!
        val low = TransferOffer(asking / 2, appsBonus = asking / 4, appsTarget = 10)
        val r = game.market.evaluate(p, low, game.date)
        val counter = assertIs<ClubResponse.Counter>(r).offer
        assertEquals(low.appsBonus, counter.appsBonus)
        assertEquals(10, counter.appsTarget)
        assertTrue(game.market.effectiveValue(counter, p, game.date) >= asking * 0.97)

        game.market.complete(p, buyer, TransferOffer(asking, appsBonus = 100_000, appsTarget = 2), game.market.demand(p, buyer), game.date)
        assertEquals(1, game.market.addOns.size)
        game.market.processAddOns(game.date)
        assertEquals(1, game.market.addOns.size, "warunek jeszcze niespełniony")
        p.clubApps = 2
        val before = seller.balance
        game.market.processAddOns(game.date)
        assertEquals(before + 100_000, seller.balance)
        assertTrue(game.market.addOns.isEmpty())
    }

    @Test
    fun `gwiazda bez minut traci morale a zlamana obietnica odejscia boli`() {
        val (game, user) = newGame()
        val w = game.world
        val squad = w.squad(w.club(user)).filter { !it.isYouth }
        val star = squad.maxBy { it.ca }
        star.contract!!.role = SquadRole.STAR
        star.playShare = 0.0
        val rng = Random(1)
        repeat(8) {
            game.morale.result(user, 0)
            game.morale.week(emptyMap(), rng)
        }
        assertTrue(star.morale < 3.3, "morale gwiazdy bez gry: ${star.morale}")

        val other = squad.first { it.id != star.id }
        other.morale = 4.0
        assertTrue(game.moraleTalk(other, MoraleTalk.PROMISE_SALE).startsWith("Obietnica"))
        assertNotNull(game.morale.promiseOf(other))
        val buyer = w.clubs.first { it.id != user }
        val bid = Bid(9999, other.id, buyer.id, TransferOffer(efm.model.Economy.value(other, game.date) * 2), game.date)
        game.market.bids[bid.id] = bid
        game.respondToBid(bid.id, accept = false)
        assertNull(game.morale.promiseOf(other))
        assertTrue(other.transferRequest)
        assertTrue(other.morale < 3.5)
        // Druga rozmowa w ciągu 14 dni jest odrzucana.
        assertTrue(game.moraleTalk(other, MoraleTalk.CALM).contains("nie chce"))
    }

    @Test
    fun `prosby do zarzadu przesuwaja budzety i maja okres karencji`() {
        val (game, _) = newGame()
        val b = game.board
        val transfer = b.transferLeft
        val wage = b.wageBudget
        val msg = game.askBoard(BoardRequest.TO_WAGES)
        if (transfer >= 208_000) {
            assertTrue(b.transferLeft < transfer, msg)
            assertTrue(b.wageBudget > wage, msg)
        }
        assertTrue(game.askBoard(BoardRequest.TO_WAGES).contains("za 56 dni"))
        assertTrue(b.waitDays(BoardRequest.MORE_BUDGET) == 0L)
    }

    @Test
    fun `wypozyczenie i morale przechodza przez zapis`() {
        val (game, user) = newGame()
        val p = reserve(game, user)
        game.requestLoan(p, LoanOffer(user, 100))
        p.morale = 5.5
        val bytes = ByteArrayOutputStream().also { SaveGame.write(game, it) }.toByteArray()
        val copy = SaveGame.read(ByteArrayInputStream(bytes))
        val q = copy.world.player(p.id)
        assertEquals(user, q.clubId)
        assertEquals(p.loan!!.parentClubId, q.loan!!.parentClubId)
        assertEquals(5.5, q.morale)
        assertTrue(p.id in copy.loans.active)
    }
}
