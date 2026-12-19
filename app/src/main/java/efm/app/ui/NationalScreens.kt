package efm.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import efm.app.GameController
import efm.model.Line
import efm.model.Player
import efm.season.Game

private enum class CallUpFilter(val label: String) { ALL("Wszyscy"), PICKED("Powołani"), GK("BR"), DEF("OBR"), MID("POM"), ATT("NAP") }

/**
 * Powołania do reprezentacji gracza (poniedziałek przed oknem): lista kandydatów z obywatelstwem kraju,
 * zaznaczanie dotknięciem, propozycja na start = poprzednia kadra dopełniona przez asystenta.
 */
@Composable
fun CallUpScreen(c: GameController, g: Game, code: String, size: Int) {
    val nt = g.national
    val country = g.world.countries[code]?.name ?: code
    val picked = remember(code, size) { mutableStateListOf<Int>().apply { addAll(nt.proposedCallUps(code, size).map { it.id }) } }
    val candidates = remember(code) {
        val base = nt.callUpCandidates(code)
        base + picked.mapNotNull { g.world.playerOrNull(it) }.filter { it !in base }
    }
    var filter by remember { mutableStateOf(CallUpFilter.ALL) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<Player?>(null) }
    val gk = picked.count { id -> g.world.playerOrNull(id)?.mainPosition?.line == Line.GK }
    val fixtures = nt.fixtures.filter { !it.played && it.involves(code) && !it.date.isBefore(g.date) && it.date.isBefore(g.date.plusDays(10)) }

    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Powołania: $country", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        for (f in fixtures) {
            val opp = if (f.home == code) f.away else f.home
            Text("${f.date.short()} · ${f.comp.label}: ${if (f.home == code) "u siebie" else "na wyjeździe"} z ${g.world.countries[opp]?.name ?: opp} (${nt.rank(opp)}. w rankingu)",
                style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        Text("Wybrano ${picked.size}/$size (min. 18) · bramkarze: $gk (min. 2)",
            color = if (picked.size in 18..size && gk >= 2) Good else Bad, style = MaterialTheme.typography.bodyMedium)
        error?.let { Text(it, color = Bad, style = MaterialTheme.typography.bodySmall) }
        ChipRow(CallUpFilter.entries, filter, { it.label }) { filter = it }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text("", Modifier.padding(end = 40.dp))
            Cell("Poz.", 0.9f, color = Muted); Cell("Zawodnik / klub", 4f, color = Muted); Cell("Wiek", 0.9f, color = Muted)
            Cell("Ocena", 1.1f, color = Muted, end = true); Cell("Forma", 1.1f, color = Muted, end = true)
        }
        val shown = candidates.filter { p ->
            when (filter) {
                CallUpFilter.ALL -> true
                CallUpFilter.PICKED -> p.id in picked
                CallUpFilter.GK -> p.mainPosition.line == Line.GK
                CallUpFilter.DEF -> p.mainPosition.line == Line.DEF
                CallUpFilter.MID -> p.mainPosition.line == Line.MID
                CallUpFilter.ATT -> p.mainPosition.line == Line.ATT
            }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(shown, key = { it.id }) { p ->
                val on = p.id in picked
                fun toggle() { error = null; if (on) picked.remove(p.id) else if (picked.size < size) picked.add(p.id) else error = "Kadra pełna ($size)" }
                Row(Modifier.fillMaxWidth().clickable { toggle() }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(on, { toggle() })
                    Cell(p.mainPosition.label, 0.9f, color = MaterialTheme.colorScheme.secondary)
                    Column(Modifier.weight(4f).clickable { info = p }) {
                        Text(p.name + if (!p.available) " · ${p.status()}" else "", fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                            color = if (p.injuryDays > 0) Bad else Color.Unspecified, maxLines = 1)
                        Text(if (p.clubId >= 0) g.world.club(p.clubId).name else "bez klubu", style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 1)
                    }
                    Cell("${p.age}", 0.9f)
                    Cell("${p.ca}", 1.1f, bold = true, end = true)
                    Cell("${p.form}", 1.1f, end = true, color = if (p.form >= 8) Good else if (p.form <= 3) Bad else Color.Unspecified)
                }
                HorizontalDivider()
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ error = null; picked.clear(); picked.addAll(nt.suggestedSquad(candidates, size).map { it.id }) }, Modifier.weight(1f)) {
                Text("Propozycja asystenta")
            }
            Button({ error = c.confirmCallUps(picked.toList(), size) }, Modifier.weight(1f)) { Text("Powołaj") }
        }
        TextButton({ c.confirmCallUps(null, size) }, Modifier.fillMaxWidth()) { Text("Niech wybierze asystent") }
    }
    info?.let { p -> PlayerDialog(c, g, p) { info = null } }
}
