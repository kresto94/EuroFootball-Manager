package efm.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import efm.app.GameController
import efm.model.Economy
import efm.model.Line
import efm.model.Player
import efm.season.Game
import efm.season.TransferWindows

/** Wyszukiwarka zawodników (rynek): filtry formacji, wieku, kraju i ceny; najlepsze 100 wyników. */
@Composable
fun MarketTab(c: GameController, g: Game, v: Int) {
    val club = g.world.club(g.userClubId!!)
    var line by rememberSaveable { mutableStateOf<Line?>(null) }
    var maxAge by rememberSaveable { mutableFloatStateOf(34f) }
    var freeOnly by rememberSaveable { mutableStateOf(false) }
    var homeOnly by rememberSaveable { mutableStateOf(false) }
    var maxPriceM by rememberSaveable { mutableFloatStateOf(0f) }
    var selected by remember { mutableStateOf<Player?>(null) }
    val budgetCap = maxOf(g.board.transferLeft, 1_000_000L)
    val results = remember(v, line, maxAge.toInt(), freeOnly, homeOnly, maxPriceM) {
        val limit = if (maxPriceM <= 0f) Long.MAX_VALUE else (maxPriceM * budgetCap).toLong()
        g.world.players.asSequence()
            .filter { !it.retired && !it.isYouth && it.clubId != club.id && it.age <= maxAge.toInt() }
            .filter { line == null || it.mainPosition.line == line }
            .filter { !freeOnly || it.clubId < 0 }
            .filter { !homeOnly || it.nationality == club.countryCode || (it.clubId >= 0 && g.world.club(it.clubId).countryCode == club.countryCode) }
            .filter { limit == Long.MAX_VALUE || Economy.value(it, g.date) <= limit }
            .sortedByDescending { it.ca }
            .take(100)
            .toList()
    }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val open = TransferWindows.isOpen(g.world.countries.getValue(club.countryCode), g.date)
            Text(
                "Okno transferowe: ${if (open) "otwarte" else "zamknięte"} · budżet ${money(g.board.transferLeft)} · płace ${weekly(g.board.wageBudget.toInt())}",
                style = MaterialTheme.typography.bodySmall, color = if (open) Good else Muted,
            )
            ChipRow(listOf<Line?>(null) + Line.entries, line, { it?.let { l -> LINE_LABEL.getValue(l) } ?: "Wszyscy" }) { line = it }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(freeOnly, { freeOnly = !freeOnly }, label = { Text("Wolni") })
                FilterChip(homeOnly, { homeOnly = !homeOnly }, label = { Text("Krajowi") })
                Text("Wiek ≤ ${maxAge.toInt()}", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall)
                Slider(maxAge, { maxAge = it }, Modifier.weight(1f), valueRange = 17f..38f)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (maxPriceM <= 0f) "Cena: bez limitu" else "Wartość ≤ ${money((maxPriceM * budgetCap).toLong())}",
                    Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodySmall,
                )
                Slider(maxPriceM, { maxPriceM = it }, Modifier.weight(1f), valueRange = 0f..1f)
            }
        }
        if (results.isEmpty()) {
            // Pusta lista bez słowa wyglądała na błąd (np. „Wolni” w pierwszym dniu gry, zanim wygasną pierwsze kontrakty).
            Text(
                if (freeOnly) "Brak wolnych zawodników spełniających filtry. Wolni pojawiają się, gdy wygasają kontrakty (koniec sezonu) i gdy kluby zwalniają zawodników."
                else "Brak zawodników spełniających filtry. Poluzuj wiek, cenę albo formację.",
                Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = Muted,
            )
        } else PlayerList(g, results, v, showClub = true, byPosition = false) { selected = it }
    }
    selected?.let { PlayerDialog(c, g, it) { selected = null } }
}
