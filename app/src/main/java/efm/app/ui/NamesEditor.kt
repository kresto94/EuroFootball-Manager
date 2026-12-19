package efm.app.ui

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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import efm.app.GameController
import efm.model.Club
import efm.season.Game

/** Edytor nazw klubów (GDD: plik nazw do edycji przez gracza): nazwa i skrót dowolnego klubu, w trakcie kariery. */
@Composable
fun NamesEditor(c: GameController, g: Game, v: Int) {
    val home = g.userClubId?.let { g.world.club(it).countryCode } ?: "POL"
    var country by rememberSaveable { mutableStateOf(home) }
    val leagues = g.world.leaguesOf(country)
    var leagueIdx by rememberSaveable(country) { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<Club?>(null) }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Text("Zmień nazwę i skrót dowolnego klubu. Zmiana działa od razu w tabelach, terminarzach i meczach.",
            Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = Muted)
        ChipRow(g.world.countries.keys.sortedWith(compareBy({ it != home }, { g.world.countries.getValue(it).name })), country,
            { g.world.countries.getValue(it).name }) { country = it }
        ChipRow(leagues.indices.toList(), leagueIdx.coerceAtMost(leagues.lastIndex.coerceAtLeast(0)), { leagues[it].fullName }) { leagueIdx = it }
        val clubs = leagues.getOrNull(leagueIdx)?.clubIds?.map { g.world.club(it) }?.sortedBy { it.name }.orEmpty()
        LazyColumn(Modifier.weight(1f)) {
            items(clubs, key = { it.id }) { club ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(club.name, fontWeight = FontWeight.Medium)
                        Text("${club.shortName} · ${club.city}", style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                    TextButton({ editing = club }) { Text("Zmień") }
                }
                HorizontalDivider()
            }
        }
    }
    editing?.let { club ->
        var name by remember(club.id) { mutableStateOf(club.name) }
        var short by remember(club.id) { mutableStateOf(club.shortName) }
        var error by remember(club.id) { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Nazwa klubu") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it.take(40) }, label = { Text("Nazwa") }, singleLine = true)
                    OutlinedTextField(short, { short = it.take(4).uppercase() }, label = { Text("Skrót (2–4 znaki)") }, singleLine = true)
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                Button({
                    error = g.renameClub(club.id, name, short)
                    if (error == null) { editing = null; c.changed() }
                }) { Text("Zapisz") }
            },
            dismissButton = { TextButton({ editing = null }) { Text("Anuluj") } },
        )
    }
}
