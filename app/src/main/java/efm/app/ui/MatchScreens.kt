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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
    val national = nf != null && g.national.userTeam != null
    val nt = g.national
    val editable = (f != null && g.userClubId != null) || national
    var formation by remember { mutableStateOf(if (national) nt.userFormation else g.userFormation) }
    var reload by remember { mutableIntStateOf(0) }
    var manual by remember { mutableStateOf(if (national) nt.userLineup != null else g.userLineup != null) }
    val state = if (editable) remember(formation.name, reload) {
        if (national) { nt.userFormation = formation; LineupState.loadNational(g) } else { g.userFormation = formation; LineupState.load(g) }
    } else null
    if (state != null) LaunchedEffect(state, state.changes) {
        // Zmiany z ekranu przedmeczowego też zostają zapamiętane na kolejne mecze.
        if (state.changes > 0) {
            if (national) nt.setUserLineup(state.eleven.toList(), state.bench.toList()) else g.setUserLineup(state.eleven.toList(), state.bench.toList())
            manual = true
        }
    }

    fun sheet(): TeamSheet? = when {
        state == null -> null
        national -> TeamSheet(g.world.countries[nt.userTeam!!]?.name ?: nt.userTeam!!, state.eleven.toList(), formation, instructions = nt.userInstructions, bench = state.bench.toList())
        else -> TeamSheet(g.world.club(g.userClubId!!).name, state.eleven.toList(), formation, instructions = g.userInstructions, bench = state.bench.toList())
    }

    Adaptive { wide ->
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.bodySmall, color = Muted)
            Text("$home – $away", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            TipCard(c, "Mecz")
            if (f != null) {
                val opp = g.world.club(if (f.home == g.userClubId) f.away else f.home)
                val row = g.seasons[opp.leagueId]?.table?.let { t -> t.standings().indexOfFirst { it.clubId == opp.id }.let { it + 1 to t.row(opp.id) } }
                Text("Rywal: reputacja ${opp.reputation}" + (row?.let { (pos, r) -> ", ${pos}. miejsce, forma " + r.recent.joinToString("") { p -> when (p) { 3 -> "W"; 1 -> "R"; else -> "P" } } } ?: ""),
                    style = MaterialTheme.typography.bodySmall)
            }
            if (nf != null) {
                val u = nt.userTeam
                if (u != null) {
                    val opp = if (nf.home == u) nf.away else nf.home
                    Text("Rywal: ${nt.rank(opp)}. w rankingu (Elo ${nt.team(opp).elo.toInt()}), my: ${nt.rank(u)}. (Elo ${nt.team(u).elo.toInt()})",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
            if (editable) {
                var talkText by remember { mutableStateOf(if (national) nt.prematchTalkReaction else g.prematchTalkReaction) }
                val said = talkText
                if (said == null) {
                    Text("Odprawa przed meczem", style = MaterialTheme.typography.titleSmall)
                    ChipRow(efm.season.TeamTalk.entries.filter { it.prematch }, null as efm.season.TeamTalk?, { it?.label ?: "" }) { t ->
                        if (t != null) talkText = if (national) nt.prematchTalk(nf!!, t) else g.prematchTalk(f!!, t)
                    }
                } else Text("Odprawa: $said", style = MaterialTheme.typography.bodySmall)
                ChipRow(Formation.ALL, Formation.ALL.firstOrNull { it.name == formation.name } ?: formation, { it.name }) { formation = it }
                if (national) {
                    // Reprezentacja: nastawienie i pressing (w klubie ustawia się je w zakładce Taktyka).
                    var instr by remember { mutableStateOf(nt.userInstructions) }
                    ChipRow((1..5).toList(), instr.mentality, { MENTALITY[it - 1] }) { instr = instr.copy(mentality = it); nt.userInstructions = instr }
                    ChipRow(listOf(0.25, 0.5, 0.8), listOf(0.25, 0.5, 0.8).minBy { kotlin.math.abs(it - instr.pressing) },
                        { when (it) { 0.25 -> "Niski pressing"; 0.5 -> "Średni pressing"; else -> "Wysoki pressing" } }) { instr = instr.copy(pressing = it); nt.userInstructions = instr }
                }
                LineupEditor(state!!, formation, manual, onReset = { if (national) nt.setUserLineup(null, null) else g.setUserLineup(null, null); manual = false; reload++ }, Modifier.weight(1f))
            } else Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ c.playMatch(true, sheet(), national) }, Modifier.weight(1f)) { Text("Oglądaj mecz") }
                OutlinedButton({ c.playMatch(false, sheet(), national) }, Modifier.weight(1f)) { Text("Wynik od razu") }
            }
            OutlinedButton({ c.playMatch(true, sheet(), national, highlights = true) }, Modifier.fillMaxWidth()) { Text("Tylko najważniejsze akcje") }
        }
    }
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
