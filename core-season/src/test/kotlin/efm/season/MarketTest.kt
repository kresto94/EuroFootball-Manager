package efm.season

import efm.gen.WorldGenerator
import efm.model.ContractTerms
import efm.model.Licence
import efm.model.StaffRole
import java.time.LocalDate
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MarketTest {
    private fun newGame(seed: Long = 21): Pair<Game, Int> {
        val w = WorldGenerator(seed).generatePoland()
        val game = Game(w, LocalDate.of(2026, 7, 1), parallel = false)
        val club = w.leagues.first { it.level == 1 }.clubIds.first()
        game.takeControl(club)
        return game to club
    }

    @Test
    fun `dalej zatrzymuje sie przed meczem gracza a nastepne dalej go rozgrywa`() {
        val (game, club) = newGame()
        game.stopOn.clear()
        val stop = game.continueGame()
        assertIs<Game.Stop.MatchDay>(stop)
        val f = stop.fixture
        assertTrue(f.home == club || f.away == club)
        assertEquals(f.date, game.date)
        assertTrue(!f.played)
        game.continueGame()
        assertTrue(f.played, "mecz rozegrany po drugim Dalej")
    }

    @Test
    fun `dalej zatrzymuje sie na wiadomosci wybranego rodzaju`() {
        val (game, _) = newGame()
        game.stopOn.clear()
        game.stopOn += MessageType.TRAINING
        var stop: Game.Stop
        do { stop = game.continueGame() } while (stop is Game.Stop.MatchDay)
        assertIs<Game.Stop.Messages>(stop)
        assertTrue(stop.messages.all { it.type == MessageType.TRAINING })
    }

    @Test
    fun `nizka oferta wyczerpuje cierpliwosc i blokuje rozmowy na 90 dni`() {
        val (game, club) = newGame()
        val w = game.world
        val p = w.squad(w.club(club)).filter { !it.isYouth }.maxBy { it.ca }
        val talks = assertIs<Game.Opening.Ok<PlayerTalks>>(game.contractTalks(p)).talks
        var r: TalkResponse
        do { r = talks.offer(talks.demand.copy(wage = talks.demand.wage / 3)) } while (r !is TalkResponse.Ended)
        assertTrue(talks.round <= talks.maxRounds)
        assertIs<Game.Opening.Refused>(game.contractTalks(p))
    }

    @Test
    fun `przedluzenie na warunkach zawodnika zmienia kontrakt`() {
        val (game, club) = newGame()
        val w = game.world
        val p = w.squad(w.club(club)).filter { !it.isYouth }.minBy { it.contract!!.expires }
        val before = p.contract!!.expires
        val talks = assertIs<Game.Opening.Ok<PlayerTalks>>(game.contractTalks(p)).talks
        assertIs<TalkResponse.Accepted>(talks.offer(talks.demand))
        assertTrue(p.contract!!.expires.isAfter(before))
        assertEquals(talks.demand.wage, p.contract!!.wage)
    }

    @Test
    fun `transfer z kontroferta klubu potem kontrakt i przeniesienie pieniedzy`() {
        val (game, club) = newGame()
        val w = game.world
        val buyer = w.club(club)
        buyer.balance = 50_000_000
        game.board.seasonStart()
        val room = game.board.wageBudget - w.squad(buyer).sumOf { (it.contract?.wage ?: 0).toLong() }
        val target = w.clubs.filter { it.id != club && it.reputation < buyer.reputation }
            .flatMap { w.squad(it) }.filter { !it.isYouth && game.market.refusalReason(it, buyer) == null && (game.market.askingPrice(it, game.date) ?: Long.MAX_VALUE) < game.board.transferLeft &&
                game.market.demand(it, buyer).wage * 1.1 < room }
            .maxBy { it.ca }
        val seller = w.club(target.clubId)
        val sellerBefore = seller.balance
        val ct = assertIs<Game.Opening.Ok<ClubTalks>>(game.bidFor(target)).talks
        val asking = game.market.askingPrice(target, game.date)!!
        val counter = ct.offer(TransferOffer((asking * 0.7).toLong()))
        assertIs<ClubResponse.Counter>(counter, counter.toString())
        assertIs<ClubResponse.Accepted>(ct.offer(counter.offer))
        val pt = ct.contractTalks()
        val r = pt.offer(pt.demand)
        assertIs<TalkResponse.Accepted>(r, r.toString())
        assertEquals(club, target.clubId)
        assertTrue(target.id in buyer.playerIds && target.id !in seller.playerIds)
        assertTrue(seller.balance >= sellerBefore + asking)
    }

    @Test
    fun `klauzula odstepnego jest akceptowana od razu`() {
        val (game, _) = newGame()
        val p = game.world.players.first { it.contract?.releaseClause != null }
        assertEquals(ClubResponse.Accepted, game.market.evaluate(p, TransferOffer(p.contract!!.releaseClause!!), game.date))
    }

    @Test
    fun `oferta AI za zawodnika gracza po akceptacji przenosi zawodnika`() {
        val (game, club) = newGame()
        val w = game.world
        val buyer = w.clubs.first { it.id != club && it.reputation > w.club(club).reputation }
        val p = w.squad(w.club(club)).filter { !it.isYouth }.minBy { it.ca }
        val bid = Bid(999, p.id, buyer.id, TransferOffer(100_000), game.date)
        game.market.bids[bid.id] = bid
        game.respondToBid(bid.id, accept = true)
        assertEquals(buyer.id, p.clubId)
        assertTrue(game.inbox.messages.any { it.type == MessageType.TRANSFER_DONE })
    }

    @Test
    fun `zawodnika gracza nie da sie sprzedac dwa razy`() {
        val (game, club) = newGame()
        val w = game.world
        val buyers = w.clubs.filter { it.id != club && it.reputation > w.club(club).reputation }.take(2)
        val p = w.squad(w.club(club)).filter { !it.isYouth }.minBy { it.ca }
        val a = Bid(901, p.id, buyers[0].id, TransferOffer(100_000), game.date)
        val b = Bid(902, p.id, buyers[1].id, TransferOffer(120_000), game.date)
        game.market.bids[a.id] = a
        game.market.bids[b.id] = b
        val balance = w.club(club).balance
        game.respondToBid(a.id, accept = true)
        assertEquals(buyers[0].id, p.clubId)
        // Druga oferta za tego samego zawodnika i ponowne kliknięcie pierwszej nic już nie robią.
        assertFalse(game.market.bidValid(b.id))
        game.respondToBid(b.id, accept = true)
        game.respondToBid(a.id, accept = true)
        assertEquals(buyers[0].id, p.clubId)
        assertEquals(balance + 100_000, w.club(club).balance)

        // Oferta za zawodnika, który odszedł inną drogą (rozwiązany kontrakt), przepada.
        val q = w.squad(w.club(club)).filter { !it.isYouth }.minBy { it.ca }
        val c = Bid(903, q.id, buyers[1].id, TransferOffer(90_000), game.date)
        game.market.bids[c.id] = c
        game.market.release(q, game.date)
        q.clubId = -1
        game.respondToBid(c.id, accept = true)
        assertEquals(-1, q.clubId)
    }

    @Test
    fun `emeryci znikaja a czesc z licencja wraca jako sztab`() {
        val (game, _) = newGame()
        val w = game.world
        val old = w.players.filter { !it.isYouth && it.age >= 30 }.take(400)
        old.forEach { it.licence = Licence.A }
        val report = LifecycleReport()
        val staffBefore = w.staff.size
        for (p in old) game.lifecycle.retire(p, Random(p.id), report)
        assertTrue(old.all { w.playerOrNull(it.id) == null })
        assertTrue(w.clubs.none { c -> c.playerIds.any { id -> w.playerOrNull(id) == null } })
        assertTrue(report.becameStaff in 120..330, "z licencją A do sztabu: ${report.becameStaff} z 400")
        val newStaff = w.staff.filter { it.formerPlayerId >= 0 }
        assertEquals(w.staff.size - staffBefore, newStaff.size)
        assertTrue(newStaff.all { it.licence == Licence.A && it.clubId < 0 })
        assertTrue(newStaff.any { it.role == StaffRole.MANAGER || it.role == StaffRole.ASSISTANT })
    }

    @Test
    fun `bezrobotny sztab znika po poltorej sezonu`() {
        val (game, _) = newGame()
        val w = game.world
        val s = w.staff.first { it.role == StaffRole.COACH && !it.isUser }
        game.staffMarket.dismiss(s, compensation = false)
        s.weeksUnemployed = StaffMarket.UNEMPLOYED_WEEKS
        game.staffMarket.week(Random(1))
        assertNull(w.staff.firstOrNull { it.id == s.id })
        val m = assertNotNull(game.userManager)
        m.weeksUnemployed = 500
        game.staffMarket.week(Random(1))
        assertTrue(w.staff.any { it.id == m.id }, "menedżer gracza nie znika")
    }

    @Test
    fun `zatrudnienie trenera po negocjacjach`() {
        val (game, club) = newGame()
        val w = game.world
        val s = w.staff.first { it.clubId != club && it.role == StaffRole.COACH && w.club(it.clubId).reputation <= w.club(club).reputation }
        val talks = assertIs<Game.Opening.Ok<StaffTalks>>(game.staffTalks(s, StaffRole.COACH)).talks
        assertIs<TalkResponse.Accepted>(talks.offer(ContractTerms(talks.demand.wage, talks.demand.years)))
        assertEquals(club, s.clubId)
        assertTrue(s.id in w.club(club).staffIds)
    }
}
