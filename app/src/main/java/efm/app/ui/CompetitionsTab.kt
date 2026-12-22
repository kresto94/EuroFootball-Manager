package efm.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import efm.season.Fixture
import efm.season.Game

@Composable
fun CompetitionsTab(c: efm.app.GameController, g: Game, v: Int) {
    var sub by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        PrimaryScrollableTabRow(selectedTabIndex = sub, edgePadding = 8.dp) {
            listOf("Tabela", "Terminarz", "Puchary", "Reprezentacje").forEachIndexed { i, t -> Tab(sub == i, { sub = i }, text = { Text(t) }) }
        }
        when (sub) {
            0 -> TablePanel(g)
            1 -> FixturesPanel(g)
            2 -> CupsPanel(c, g)
            3 -> NationalPanel(c, g)
        }
    }
}

@Composable
private fun TablePanel(g: Game) {
    val user = g.userClubId
    val home = user?.let { g.world.club(it).countryCode } ?: g.userManager?.nationality ?: "POL"
    var country by rememberSaveable { mutableStateOf(home) }
    val countries = g.world.countries.values.filter { it.leagueIds.isNotEmpty() }.sortedWith(compareBy({ it.code != home }, { it.name }))
    val leagues = g.world.leaguesOf(country)
    val userLeague = user?.let { g.world.club(it).leagueId }
    var leagueId by rememberSaveable(country) { mutableIntStateOf(leagues.firstOrNull { it.id == userLeague }?.id ?: leagues.first().id) }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Column(Modifier.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ChipRow(countries.map { it.code }, country, { g.world.countries.getValue(it).name }) { country = it }
            ChipRow(leagues.map { it.id }, leagueId, { g.world.league(it).fullName }) { leagueId = it }
        }
        val league = g.world.league(leagueId)
        val season = g.seasons[leagueId]
        if (season == null) { Text("Brak sezonu.", color = Muted); return }
        val rows = season.table.standings()
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Cell("#", 0.6f, color = Muted); Cell("Klub", 4f, color = Muted); Cell("M", 0.8f, color = Muted, end = true)
                    Cell("W-R-P", 1.8f, color = Muted, end = true); Cell("Bramki", 1.5f, color = Muted, end = true); Cell("Pkt", 0.9f, color = Muted, end = true)
                }
                HorizontalDivider()
            }
            items(rows.size) { i ->
                val r = rows[i]
                val club = g.world.club(r.clubId)
                val zone = when {
                    i < league.promoted -> Good.copy(alpha = 0.18f)
                    league.playoff?.contains(i + 1) == true -> Gold.copy(alpha = 0.12f)
                    i >= rows.size - league.relegated -> Bad.copy(alpha = 0.18f)
                    else -> Color.Transparent
                }
                Row(Modifier.fillMaxWidth().background(zone).padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cell("${i + 1}", 0.6f)
                    ClubCrest(g, club, 18.dp, Modifier.padding(end = 6.dp))
                    Cell(club.name, 4f, bold = club.id == user, color = if (club.id == user) Gold else Color.Unspecified)
                    Cell("${r.played}", 0.8f, end = true)
                    Cell("${r.won}-${r.drawn}-${r.lost}", 1.8f, end = true)
                    Cell("${r.goalsFor}:${r.goalsAgainst}", 1.5f, end = true)
                    Cell("${r.points}", 0.9f, bold = true, end = true)
                }
                HorizontalDivider()
            }
            item {
                Text("Zielone: awans, złote: baraże, czerwone: spadek.", Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = Muted)
            }
        }
    }
}

/** Mała tabela grupy (turnieje zimowe): zwycięzca grupy gra w finale. */
@Composable
private fun GroupTable(g: Game, title: String, table: efm.season.LeagueTable, user: Int?) {
    Text(title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleSmall)
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Cell("#", 0.6f, color = Muted); Cell("Klub", 4f, color = Muted); Cell("M", 0.8f, color = Muted, end = true)
        Cell("Bramki", 1.5f, color = Muted, end = true); Cell("Pkt", 0.9f, color = Muted, end = true)
    }
    table.standings().forEachIndexed { i, r ->
        val club = g.world.club(r.clubId)
        Row(Modifier.fillMaxWidth().background(if (i == 0 && r.played > 0) Good.copy(alpha = 0.18f) else Color.Transparent).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Cell("${i + 1}", 0.6f)
            Cell(club.name, 4f, bold = club.id == user, color = if (club.id == user) Gold else Color.Unspecified)
            Cell("${r.played}", 0.8f, end = true)
            Cell("${r.goalsFor}:${r.goalsAgainst}", 1.5f, end = true)
            Cell("${r.points}", 0.9f, bold = true, end = true)
        }
    }
}

@Composable
fun FixtureRow(g: Game, f: Fixture, user: Int?, title: String) {
    val home = g.world.club(f.home); val away = g.world.club(f.away)
    Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
        Text("${f.date.short()} · $title", style = MaterialTheme.typography.bodySmall, color = Muted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(home.name, Modifier.weight(1f), fontWeight = if (home.id == user) FontWeight.Bold else null, maxLines = 1)
            Text(if (f.played) f.scoreLine() else "–", Modifier.padding(horizontal = 8.dp), fontWeight = FontWeight.Bold,
                color = if (!f.played || user == null) Color.Unspecified else resultColor(f, user))
            Text(away.name, Modifier.weight(1f), fontWeight = if (away.id == user) FontWeight.Bold else null, maxLines = 1,
                textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
    }
}

private fun resultColor(f: Fixture, user: Int): Color {
    val (own, other) = if (f.home == user) f.homeGoals to f.awayGoals else f.awayGoals to f.homeGoals
    return when { f.winner == user || own > other -> Good; (f.winner >= 0 && f.winner != user) || own < other -> Bad; else -> Gold }
}

private fun cupTitle(g: Game, f: Fixture): String =
    if (f.isCup) g.cup(f.cupId).name + if (f.stage.isNotEmpty()) ", ${f.stage}" else "" else "${f.round}. kolejka"

@Composable
private fun FixturesPanel(g: Game) {
    val user = g.userClubId
    if (user == null) { Text("Terminarz pokazuje mecze twojego klubu.", Modifier.padding(16.dp), color = Muted); return }
    val league = g.seasons[g.world.club(user).leagueId]?.fixtures.orEmpty()
    val all = (league + g.cups.flatMap { it.fixtures }).filter { it.involves(user) }.sortedBy { it.date }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        items(all, key = { it.id }) { f -> FixtureRow(g, f, user, cupTitle(g, f)); HorizontalDivider() }
    }
}

@Composable
private fun CupsPanel(c: efm.app.GameController, g: Game) {
    @Suppress("UNUSED_VARIABLE") val ver = c.ver
    val user = g.userClubId
    var arranging by rememberSaveable { mutableStateOf(false) }
    var pickedDay by rememberSaveable { mutableStateOf<Long?>(null) }
    if (arranging && user != null) {
        val day = pickedDay?.let { java.time.LocalDate.ofEpochDay(it) }
        val dates = androidx.compose.runtime.remember(g.date) { g.friendlyDates().take(24) }
        val opps = androidx.compose.runtime.remember(day) { day?.let { g.friendlyOpponents(it) } ?: emptyList() }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { arranging = false; pickedDay = null },
            confirmButton = {},
            dismissButton = { androidx.compose.material3.TextButton({ if (day != null) pickedDay = null else arranging = false }) { Text(if (day != null) "Wstecz" else "Anuluj") } },
            title = { Text(if (day == null) "Sparing: wybierz termin" else "Sparing ${day.short()}: wybierz rywala") },
            text = {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    if (day == null) {
                        if (dates.isEmpty()) item { c.ver.let { };  Text("Brak wolnych terminów w najbliższych 60 dniach.", color = Muted) }
                        items(dates, key = { it.toEpochDay() }) { d -> c.ver.let { }; 
                            Text("${d.short()} (${d.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale("pl"))})",
                                Modifier.fillMaxWidth().clickable { pickedDay = d.toEpochDay() }.padding(vertical = 10.dp))
                            HorizontalDivider()
                        }
                    } else {
                        if (opps.isEmpty()) item { c.ver.let { };  Text("Żaden klub nie jest wolny w tym terminie.", color = Muted) }
                        items(opps, key = { it }) { id -> c.ver.let { }; 
                            val cl = g.world.club(id)
                            Row(Modifier.fillMaxWidth().clickable {
                                c.toast(g.arrangeFriendly(id, day))
                                arranging = false; pickedDay = null
                                c.changed()
                            }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Cell(cl.name, 4f)
                                Cell(g.world.countries[cl.countryCode]?.name ?: cl.countryCode, 2f, color = Muted)
                                Cell("rep. ${cl.reputation}", 1.4f, end = true)
                            }
                            HorizontalDivider()
                        }
                    }
                }
            },
        )
    }
    val country = user?.let { g.world.club(it).countryCode } ?: g.userManager?.nationality
    // 8 grup eliminacji regionalnych PP i sparingi zimowe pokazujemy tylko klubowi, który w nich gra.
    val cups = g.cups.filter { (it.countryCode == null || it.countryCode == country) &&
        ((it.kind != efm.season.CupKind.REGIONAL && it.kind != efm.season.CupKind.FRIENDLY) || (user != null && it.fixtures.any { f -> f.involves(user) })) &&
        it.name != Game.USER_FRIENDLIES }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { c.ver.let { };  Text("") }
        if (user != null) item { c.ver.let { }; 
            SectionCard("Sparingi") {
                val pending = g.pendingUserFriendlies()
                if (pending.isEmpty()) Text("Brak umówionych sparingów. Rywal zgadza się, gdy nie jest dużo bardziej znany (najwyżej 4 naraz).", color = Muted)
                pending.forEach { FixtureRow(g, it, user, it.stage) }
                androidx.compose.material3.OutlinedButton({ arranging = true }, enabled = pending.size < 4) { Text("Umów sparing") }
            }
        }
        if (user != null) item { c.ver.let { }; 
            SectionCard("Obóz przygotowawczy") {
                val active = g.activeCamp
                if (active != null) Text("${active.label} trwa: trening w warunkach ośrodka ${active.facility}/10.", color = Gold)
                else Text("7 dni bez meczów o stawkę: lepsze warunki treningu i morale drużyny. Najwyżej raz na 4 miesiące.", color = Muted)
                Game.CampKind.entries.forEach { k ->
                    val blocker = g.campBlocker(k)
                    androidx.compose.material3.OutlinedButton({ c.toast(g.bookCamp(k)); c.changed() }, enabled = blocker == null) {
                        Text("${k.label} (${efm.model.Economy.format(g.campCost(k))})")
                    }
                }
                if (active == null) g.campBlocker(Game.CampKind.HOME)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Muted) }
            }
        }
        items(cups, key = { it.id }) { cup -> c.ver.let { }; 
            SectionCard(cup.name) {
                if (cup.winner >= 0) KeyValue("Zwycięzca", g.world.club(cup.winner).name, Gold)
                if (cup is efm.season.WinterCup) cup.tables.forEachIndexed { i, t -> GroupTable(g, "Grupa ${'A' + i}", t, user) }
                val own = if (user != null) cup.fixtures.filter { it.involves(user) } else emptyList()
                val shown = own.ifEmpty { cup.fixtures.filter { it.played }.sortedByDescending { it.date }.take(6) }
                if (shown.isEmpty()) Text("Mecze jeszcze nie rozlosowane.", color = Muted)
                if (own.isEmpty() && shown.isNotEmpty()) Text("Ostatnie wyniki", style = MaterialTheme.typography.bodySmall, color = Muted)
                shown.forEach { FixtureRow(g, it, user, it.stage) }
            }
        }
        if (g.cupHistory.isNotEmpty()) item { c.ver.let { }; 
            SectionCard("Historia") {
                g.cupHistory.filter { (it.countryCode == null || it.countryCode == country) && it.kind != efm.season.CupKind.REGIONAL && it.winner >= 0 && it.runnerUp >= 0 }.takeLast(12).asReversed().forEach {
                    Text("${it.year}/${(it.year + 1) % 100} ${it.name}: ${g.world.club(it.winner).name} (finał z ${g.world.club(it.runnerUp).name})", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun NationalPanel(c: efm.app.GameController, g: Game) {
    @Suppress("UNUSED_VARIABLE") val ver = c.ver
    val nt = g.national
    var replacing by androidx.compose.runtime.remember { mutableStateOf<efm.model.Player?>(null) }
    val ranking = nt.ranking()
    val mine = g.userManager?.nationalTeam
    val out = replacing
    if (mine != null && out != null) {
        val inSquad = nt.team(mine).callups.toSet()
        val cands = androidx.compose.runtime.remember(out.id) {
            nt.callUpCandidates(mine, 300).filter { it.id !in inSquad && it.injuryDays == 0 }
                .sortedWith(compareByDescending<efm.model.Player> { it.mainPosition.line == out.mainPosition.line }.thenByDescending { it.ca }).take(40)
        }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { replacing = null },
            confirmButton = {},
            dismissButton = { androidx.compose.material3.TextButton({ replacing = null }) { Text("Anuluj") } },
            title = { Text("Za: ${out.name}") },
            text = {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    items(cands, key = { it.id }) { p -> c.ver.let { }; 
                        Row(Modifier.fillMaxWidth().clickable {
                            val err = nt.userReplace(out.id, p.id)
                            c.toast(err ?: "Dowołany: ${p.name} za ${out.name}")
                            replacing = null
                            c.changed()
                        }.padding(vertical = 8.dp)) {
                            Cell(p.mainPosition.label, 0.9f, color = MaterialTheme.colorScheme.secondary)
                            Cell(p.name, 4f)
                            Cell("${p.age} l.", 1f, end = true)
                            Cell("${p.ca}", 0.9f, bold = true, end = true)
                        }
                        HorizontalDivider()
                    }
                }
            },
        )
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        if (mine != null) {
            val name = g.world.countries[mine]?.name ?: mine
            item { c.ver.let { };  Text("Twoja reprezentacja: $name", Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.titleMedium, color = Gold) }
            item { c.ver.let { }; 
                Text("Zaufanie federacji ${nt.federationConfidence.toInt()}/100 · cel: ${nt.federationObjective}", style = MaterialTheme.typography.bodySmall)
            }
            val next = nt.fixtures.filter { !it.played && it.involves(mine) }.sortedBy { it.date }.take(4)
            val last = nt.fixtures.filter { it.played && it.involves(mine) }.sortedByDescending { it.date }.take(4)
            if (next.isNotEmpty()) item { c.ver.let { };  Text("Najbliższe mecze", Modifier.padding(top = 6.dp), fontWeight = FontWeight.Bold) }
            items(next.size) { i -> c.ver.let { };  val f = next[i]
                Text("${f.date.short()} · ${g.world.countries[f.home]?.name} – ${g.world.countries[f.away]?.name} · ${f.comp.label}", style = MaterialTheme.typography.bodySmall)
            }
            if (last.isNotEmpty()) item { c.ver.let { };  Text("Ostatnie wyniki", Modifier.padding(top = 6.dp), fontWeight = FontWeight.Bold) }
            items(last.size) { i -> c.ver.let { };  val f = last[i]
                Text("${f.date.short()} · ${g.world.countries[f.home]?.name} ${f.homeGoals}:${f.awayGoals} ${g.world.countries[f.away]?.name}", style = MaterialTheme.typography.bodySmall)
            }
            val squad = nt.squad(mine)
            if (squad.isNotEmpty()) {
                item { c.ver.let { };  Text("Kadra (${squad.size}) – powołania przed każdym oknem", Modifier.padding(top = 6.dp), fontWeight = FontWeight.Bold) }
                item { c.ver.let { };  Text("Kontuzjowanego albo dowołanego przez asystenta możesz zamienić. Pomarańczowe: klub prosi o oszczędzanie (najwyżej 60 minut).",
                    style = MaterialTheme.typography.bodySmall, color = Muted) }
                items(squad.size) { i -> c.ver.let { };  val p = squad[i]
                    val canSwap = p.injuryDays > 0 || p.id in nt.assistantSubs
                    val request = p.id in nt.clubRequests
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Cell(p.mainPosition.label, 0.9f, color = MaterialTheme.colorScheme.secondary)
                        Cell(p.name + (if (p.injuryDays > 0) " (uraz ${p.injuryDays} dni)" else "") + (if (p.id in nt.assistantSubs) " · dowołany" else ""),
                            4f, color = if (request) Gold else Color.Unspecified)
                        Cell("${p.caps} wyst.", 1.4f, end = true)
                        Cell("${p.ca}", 0.9f, bold = true, end = true)
                        if (canSwap) androidx.compose.material3.TextButton({ replacing = p }) { Text("Zamień") }
                    }
                }
            }
        }
        item { c.ver.let { };  Text("Ranking reprezentacji (Elo)", Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
        items(ranking.size) { i -> c.ver.let { }; 
            val t = ranking[i]
            val name = g.world.countries[t.code]?.name ?: t.code
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Cell("${i + 1}", 0.7f)
                Cell(name, 4f, bold = t.code == mine, color = if (t.code == mine) Gold else Color.Unspecified)
                Cell("${t.elo.toInt()}", 1.2f, end = true)
            }
            HorizontalDivider()
        }
    }
}
