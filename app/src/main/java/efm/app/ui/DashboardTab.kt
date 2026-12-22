package efm.app.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import efm.app.GameController
import efm.season.Fixture
import efm.season.Game
import efm.season.JobOffer
import efm.season.JobResult
import efm.season.Message

/** Najbliższy mecz klubu gracza (liga i puchary). */
fun nextFixture(g: Game): Fixture? {
    val user = g.userClubId ?: return null
    val league = g.seasons[g.world.club(user).leagueId]?.fixtures.orEmpty()
    val cups = g.cups.flatMap { it.fixtures }
    return (league + cups).filter { !it.played && it.involves(user) && !it.date.isBefore(g.date) }.minByOrNull { it.date }
}

@Composable
fun DashboardTab(c: GameController, g: Game, v: Int, goTo: (Tab) -> Unit) {
    val stops by c.stopMessages.collectAsState()
    var pendingOffer by remember { mutableStateOf<Pair<JobOffer, JobResult>?>(null) }
    val club = g.userClubId?.let { g.world.club(it) }

    fun acceptOffer(o: JobOffer, deactivate: String? = null, resign: Boolean = false) {
        when (val r = g.career.accept(o, deactivate, resign)) {
            is JobResult.Hired -> { c.toast(r.description); pendingOffer = null }
            is JobResult.Rejected -> { c.toast(r.reason); pendingOffer = null }
            is JobResult.NeedsDeactivation, is JobResult.NeedsResignation -> pendingOffer = o to r
            is JobResult.Offered -> pendingOffer = null
        }
        c.changed()
    }

    Adaptive { wide ->
        val cards: @Composable (Modifier) -> Unit = { m ->
            LazyColumn(m.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Spacer8() }
                if (club != null) {
                    item {
                        val f = nextFixture(g)
                        SectionCard("Najbliższy mecz") {
                            if (f == null) Text("Brak zaplanowanych meczów.", color = Muted)
                            else {
                                val home = g.world.club(f.home); val away = g.world.club(f.away)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ClubCrest(g, home, 28.dp)
                                    Text("${home.name} – ${away.name}", Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    ClubCrest(g, away, 28.dp)
                                }
                                Text("${c.fixtureTitle(g, f)} · ${f.date.pl()}", color = Muted, style = MaterialTheme.typography.bodySmall)
                                val table = g.seasons[club.leagueId]?.table
                                val opp = if (f.home == club.id) away else home
                                if (table != null && opp.leagueId == club.leagueId) {
                                    val st = table.standings()
                                    val pos = st.indexOfFirst { it.clubId == opp.id } + 1
                                    val started = st.any { it.played > 0 }
                                    Text(if (started) "Rywal: $pos. miejsce w tabeli, reputacja ${opp.reputation}" else "Rywal: reputacja ${opp.reputation}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    item {
                        SectionCard("Zarząd") {
                            KeyValue("Cel", g.board.objective.ifEmpty { "—" })
                            KeyValue("Zaufanie", "${g.board.confidence.toInt()}/100", if (g.board.confidence < 35) Bad else if (g.board.confidence > 70) Good else androidx.compose.ui.graphics.Color.Unspecified)
                            KeyValue("Budżet transferowy", money(g.board.transferLeft))
                            KeyValue("Budżet płac", weekly(g.board.wageBudget.toInt()))
                        }
                    }
                } else {
                    item {
                        SectionCard("Bez klubu") {
                            Text("Szukasz pracy. Oferty przychodzą, gdy kluby zwalniają trenerów; możesz też aplikować na wakaty.")
                            KeyValue("Tygodnie bez pracy", "${g.career.weeksUnemployed}")
                            Button({ goTo(Tab.CAREER) }) { Text("Wakaty i aplikacje") }
                        }
                    }
                }
                if (g.sponsorOffers.isNotEmpty()) item {
                    SectionCard("Oferty sponsora głównego") {
                        g.sponsorOffers.forEachIndexed { i, s ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text(s.name, fontWeight = FontWeight.Medium)
                                    Text("${money(s.weekly)}/tydz. · ${s.kind.label} · do ${s.expires.pl()}", style = MaterialTheme.typography.bodySmall, color = Muted)
                                }
                                TextButton({ g.chooseSponsor(i); c.changed() }) { Text("Wybierz") }
                            }
                        }
                    }
                }
                if (g.career.offers.isNotEmpty()) item {
                    SectionCard("Oferty pracy") {
                        g.career.offers.toList().forEach { o ->
                            val name = o.nationalTeam?.let { "Reprezentacja: " + g.world.countries.getValue(it).name } ?: g.world.club(o.clubId).name
                            Text(name, fontWeight = FontWeight.Bold)
                            Text("${weekly(o.terms.wage)} · ${o.terms.years} l. · ważna do ${o.expires.pl()} · ${o.source}", style = MaterialTheme.typography.bodySmall, color = Muted)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button({ acceptOffer(o) }) { Text("Przyjmij") }
                                OutlinedButton({ g.career.decline(o); c.changed() }) { Text("Odrzuć") }
                            }
                        }
                    }
                }
                if (stops.isNotEmpty()) item {
                    SectionCard("Nowe (${stops.size})") {
                        stops.forEach { m -> MessageItem(c, g, m, startOpen = stops.size == 1) }
                    }
                }
                if (!wide) inboxItems(c, g)
                item { Spacer8() }
            }
        }
        if (wide) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            cards(Modifier.weight(1f))
            LazyColumn(Modifier.weight(1f).padding(end = 12.dp)) {
                item { Spacer8() }
                inboxItems(c, g)
            }
        } else cards(Modifier.fillMaxSize())
    }

    pendingOffer?.let { (o, r) ->
        when (r) {
            is JobResult.NeedsDeactivation -> AlertDialog(
                onDismissRequest = { pendingOffer = null },
                title = { Text("Limit aktywnych krajów") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Praca w kraju ${g.world.countries[r.country]?.name ?: r.country} wymaga pełnej symulacji jego lig. Aktywnych może być najwyżej 8 krajów: wybierz, który przejdzie na szybką symulację.")
                        r.candidates.forEach { code ->
                            OutlinedButton({ acceptOffer(o, deactivate = code) }, Modifier.fillMaxWidth()) { Text(g.world.countries[code]?.name ?: code) }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton({ pendingOffer = null }) { Text("Anuluj") } },
            )
            is JobResult.NeedsResignation -> AlertDialog(
                onDismissRequest = { pendingOffer = null },
                title = { Text("Odejście z obecnej pracy") },
                text = { Text(r.reason) },
                confirmButton = { Button({ acceptOffer(o, resign = true) }) { Text("Odchodzę i przyjmuję") } },
                dismissButton = { TextButton({ pendingOffer = null }) { Text("Anuluj") } },
            )
            else -> pendingOffer = null
        }
    }
}

@Composable
private fun Spacer8() = androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 4.dp))

private fun androidx.compose.foundation.lazy.LazyListScope.inboxItems(c: GameController, g: Game) {
    item { Text("Wiadomości", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 4.dp)) }
    val list = g.inbox.messages.asReversed().take(80)
    if (list.isEmpty()) item { Text("Brak wiadomości.", color = Muted) }
    items(list, key = { it.id }) { m ->
        MessageItem(c, g, m, startOpen = false)
        HorizontalDivider()
    }
}

@Composable
fun MessageItem(c: GameController, g: Game, m: Message, startOpen: Boolean) {
    @Suppress("UNUSED_VARIABLE") val ver = c.ver
    var open by remember(m.id) { mutableStateOf(startOpen) }
    Column(
        Modifier.fillMaxWidth().clickable { open = !open; m.read = true }.padding(vertical = 8.dp).animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(m.date.short(), style = MaterialTheme.typography.bodySmall, color = Muted)
            Text(m.type.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
        }
        Text(m.title, fontWeight = if (m.read) null else FontWeight.Bold)
        if (open && m.body.isNotEmpty()) Text(m.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (open && m.bidId >= 0 && g.market.bidValid(m.bidId)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ c.toast(g.respondToBid(m.bidId, true)); c.changed() }) { Text("Sprzedaj") }
                OutlinedButton({ c.toast(g.respondToBid(m.bidId, false)); c.changed() }) { Text("Odrzuć") }
            }
        }
    }
}
