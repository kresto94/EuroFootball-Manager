package efm.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import efm.app.GameController
import efm.app.Screen
import efm.model.Player
import efm.model.PositionRating
import efm.season.Game
import efm.sim.EventType
import efm.sim.Formation
import efm.sim.TeamSheet

/** Ekran przedmeczowy: skład (zamiana dwóch zawodników dotknięciem), ustawienie, oglądanie albo wynik od razu. */
@Composable
fun PreMatchScreen(c: GameController, g: Game, s: Screen.PreMatch) {
    val f = s.fixture
    val nf = s.national
    val title: String
    val home: String
    val away: String
    if (f != null) {
        title = c.fixtureTitle(g, f); home = g.world.club(f.home).name; away = g.world.club(f.away).name
    } else {
        val n = nf!!
        title = "${n.comp.label}: ${n.stage}"
        home = g.world.countries[n.home]?.name ?: n.home; away = g.world.countries[n.away]?.name ?: n.away
    }
    val editable = f != null && g.userClubId != null
    var formation by remember { mutableStateOf(g.userFormation) }
    val eleven = remember { mutableStateListOf<Player>() }
    val bench = remember { mutableStateListOf<Player>() }
    val reserves = remember { mutableStateListOf<Player>() }
    var selected by remember { mutableStateOf<Player?>(null) }
    var loadedFor by remember { mutableStateOf<String?>(null) }
    if (editable && loadedFor != formation.name) {
        g.userFormation = formation
        val sheet = g.suggestedSheet()
        eleven.clear(); eleven.addAll(sheet.players)
        bench.clear(); bench.addAll(sheet.bench)
        reserves.clear(); reserves.addAll(g.world.squad(g.world.club(g.userClubId!!)).filter { it !in sheet.players && it !in sheet.bench })
        loadedFor = formation.name
    }

    fun tap(p: Player) {
        val sel = selected
        if (sel == null) { if (p.available) selected = p; return }
        if (sel == p || !p.available) { selected = null; return }
        val lists = listOf(eleven, bench, reserves)
        val a = lists.first { sel in it }; val ai = a.indexOf(sel)
        val b = lists.first { p in it }; val bi = b.indexOf(p)
        a[ai] = p; b[bi] = sel
        selected = null
    }

    fun sheet(): TeamSheet? = if (!editable) null else
        TeamSheet(g.world.club(g.userClubId!!).name, eleven.toList(), formation, instructions = g.userInstructions, bench = bench.toList())

    Adaptive { wide ->
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.bodySmall, color = Muted)
            Text("$home – $away", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (f != null) {
                val opp = g.world.club(if (f.home == g.userClubId) f.away else f.home)
                val row = g.seasons[opp.leagueId]?.table?.let { t -> t.standings().indexOfFirst { it.clubId == opp.id }.let { it + 1 to t.row(opp.id) } }
                Text("Rywal: reputacja ${opp.reputation}" + (row?.let { (pos, r) -> ", ${pos}. miejsce, forma " + r.recent.joinToString("") { p -> when (p) { 3 -> "W"; 1 -> "R"; else -> "P" } } } ?: ""),
                    style = MaterialTheme.typography.bodySmall)
            }
            if (editable) {
                ChipRow(Formation.ALL, Formation.ALL.firstOrNull { it.name == formation.name } ?: formation, { it.name }) { formation = it }
                Text("Dotknij dwóch zawodników, żeby ich zamienić (skład, ławka, rezerwa).", style = MaterialTheme.typography.bodySmall, color = Muted)
                val lineup: @Composable (Modifier) -> Unit = { m ->
                    LazyColumn(m) {
                        item { Text("Jedenastka", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) }
                        items(eleven.size) { i ->
                            val p = eleven[i]
                            val pos = formation.slots[i].position
                            LineupRow(p, pos.label, PositionRating.rating(p, pos).toInt(), p == selected) { tap(p) }
                        }
                    }
                }
                val subs: @Composable (Modifier) -> Unit = { m ->
                    LazyColumn(m) {
                        item { Text("Ławka (${bench.size})", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) }
                        items(bench.size) { i -> val p = bench[i]; LineupRow(p, p.mainPosition.label, p.ca, p == selected) { tap(p) } }
                        item { Text("Poza kadrą meczową", Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) }
                        items(reserves.size) { i -> val p = reserves[i]; LineupRow(p, p.mainPosition.label, p.ca, p == selected) { tap(p) } }
                    }
                }
                if (wide) Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) { lineup(Modifier.weight(1f)); subs(Modifier.weight(1f)) }
                else {
                    var sub by remember { mutableIntStateOf(0) }
                    PrimaryTabRow(sub) { listOf("Jedenastka", "Ławka i rezerwa").forEachIndexed { i, t -> Tab(sub == i, { sub = i }, text = { Text(t) }) } }
                    if (sub == 0) lineup(Modifier.weight(1f)) else subs(Modifier.weight(1f))
                }
            } else Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ c.playMatch(true, sheet()) }, Modifier.weight(1f)) { Text("Oglądaj mecz") }
                OutlinedButton({ c.playMatch(false, sheet()) }, Modifier.weight(1f)) { Text("Wynik od razu") }
            }
        }
    }
}

@Composable
private fun LineupRow(p: Player, label: String, rating: Int, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(if (selected) Gold.copy(alpha = 0.2f) else Color.Transparent).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.width(44.dp), color = MaterialTheme.colorScheme.secondary)
        Column(Modifier.weight(1f)) {
            Text(p.name, maxLines = 1, color = if (p.available) Color.Unspecified else Muted)
            val st = p.status()
            Text(if (st.isNotEmpty()) st else "kondycja ${percent(p.condition)} · forma ${p.form}", style = MaterialTheme.typography.bodySmall,
                color = if (st.isNotEmpty() || p.condition < 0.75) Bad else Muted)
        }
        Text("$rating", fontWeight = FontWeight.Bold)
    }
    HorizontalDivider()
}

/** Wynik meczu gracza: statystyki, gole i kartki, oceny zawodników. */
@Composable
fun ResultScreen(c: GameController, s: Screen.Result) {
    val r = s.result
    val user = s.userTeam
    Adaptive { wide ->
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(s.title, style = MaterialTheme.typography.bodySmall, color = Muted)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(r.homeName, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = if (user == 0) FontWeight.Bold else null)
                Text("${r.homeGoals} : ${r.awayGoals}", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, color = Gold)
                Text(r.awayName, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.End, fontWeight = if (user == 1) FontWeight.Bold else null)
            }
            val stats: @Composable (Modifier) -> Unit = { m ->
                Column(m.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionCard("Statystyki") {
                        StatRow("Posiadanie", "${(r.homePossession * 100).toInt()}%", "${100 - (r.homePossession * 100).toInt()}%")
                        StatRow("Strzały (celne)", "${r.home.shots} (${r.home.shotsOnTarget})", "${r.away.shots} (${r.away.shotsOnTarget})")
                        StatRow("xG", "%.2f".format(r.home.xg), "%.2f".format(r.away.xg))
                        StatRow("Podania celne", "${r.home.passesCompleted}/${r.home.passes}", "${r.away.passesCompleted}/${r.away.passes}")
                        StatRow("Rożne", "${r.home.corners}", "${r.away.corners}")
                        StatRow("Faule", "${r.home.fouls}", "${r.away.fouls}")
                        StatRow("Spalone", "${r.home.offsides}", "${r.away.offsides}")
                        StatRow("Kartki", "${r.home.yellowCards} / ${r.home.redCards}", "${r.away.yellowCards} / ${r.away.redCards}")
                    }
                    SectionCard("Przebieg") {
                        r.events.filter { it.type in KEY_EVENTS }.forEach { e ->
                            Text("${e.minute}'  ${e.text}", style = MaterialTheme.typography.bodySmall, color = if (e.type == EventType.GOAL) Gold else Color.Unspecified)
                        }
                    }
                }
            }
            val ratings: @Composable (Modifier) -> Unit = { m ->
                LazyColumn(m) {
                    item { Text("Oceny", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) }
                    items(r.ratings.filter { it.team == user && it.minutes > 0 }.sortedByDescending { it.rating }) { pr ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                            Cell(pr.name, 4f)
                            Cell("${pr.minutes}'", 1f, color = Muted, end = true)
                            Cell((if (pr.goals > 0) "⚽${pr.goals} " else "") + (if (pr.assists > 0) "A${pr.assists}" else ""), 1.2f, end = true)
                            Cell("%.1f".format(pr.rating), 1f, bold = true, end = true, color = if (pr.rating >= 7.5) Good else if (pr.rating < 6) Bad else Color.Unspecified)
                        }
                        HorizontalDivider()
                    }
                }
            }
            if (wide) Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) { stats(Modifier.weight(1f)); ratings(Modifier.weight(1f)) }
            else {
                var sub by remember { mutableIntStateOf(0) }
                PrimaryTabRow(sub) { listOf("Mecz", "Oceny").forEachIndexed { i, t -> Tab(sub == i, { sub = i }, text = { Text(t) }) } }
                Box(Modifier.weight(1f)) { if (sub == 0) stats(Modifier.fillMaxSize()) else ratings(Modifier.fillMaxSize()) }
            }
            Button({ c.closeResult() }, Modifier.fillMaxWidth()) { Text("Dalej") }
        }
    }
}

val KEY_EVENTS = setOf(EventType.GOAL, EventType.YELLOW_CARD, EventType.RED_CARD, EventType.PENALTY, EventType.INJURY, EventType.SUBSTITUTION, EventType.HALF_TIME, EventType.FULL_TIME)

@Composable
private fun StatRow(label: String, home: String, away: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(home, Modifier.weight(1f), fontWeight = FontWeight.Bold)
        Text(label, Modifier.weight(2f), textAlign = TextAlign.Center, color = Muted, style = MaterialTheme.typography.bodySmall)
        Text(away, Modifier.weight(1f), textAlign = TextAlign.End, fontWeight = FontWeight.Bold)
    }
}
