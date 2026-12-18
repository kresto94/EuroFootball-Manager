package efm.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import efm.model.Club
import efm.model.World
import efm.season.ManagerBackground
import efm.season.SaveInfo

@Composable
fun TitleScreen(c: GameController, save: SaveInfo?) {
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 420.dp).padding(24.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("EuroFootball", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
            Text("MANAGER", style = MaterialTheme.typography.titleLarge, color = Gold, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            if (save != null) {
                Button({ c.load() }, Modifier.fillMaxWidth()) { Text("Kontynuuj karierę") }
                Text(
                    listOfNotNull(save.managerName, save.clubName ?: "bez klubu", save.date.pl()).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = Muted, textAlign = TextAlign.Center,
                )
            }
            OutlinedButton({ c.newWorld() }, Modifier.fillMaxWidth()) { Text("Nowa gra") }
            if (save != null) Text("Nowa gra zastąpi obecny zapis po rozpoczęciu sezonu.", style = MaterialTheme.typography.bodySmall, color = Muted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(
                "Świat jest losowany przy każdej nowej grze: kluby w prawdziwych miastach, zawodnicy i sztab wygenerowani od zera.",
                style = MaterialTheme.typography.bodySmall, color = Muted, textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun NewGameScreen(c: GameController, world: World) {
    var unemployed by remember { mutableStateOf(false) }
    var first by remember { mutableStateOf("") }
    var last by remember { mutableStateOf("") }
    val active = world.activeCountries.toList()
    var country by remember { mutableStateOf("POL") }
    val leagues = world.leaguesOf(country)
    var leagueIdx by remember(country) { mutableIntStateOf(0) }
    var club by remember { mutableStateOf<Club?>(null) }
    var background by remember { mutableStateOf(ManagerBackground.PRO) }
    var nationality by remember { mutableStateOf("POL") }
    var age by remember { mutableFloatStateOf(40f) }

    Adaptive { wide ->
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Nowa gra", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(!unemployed, { unemployed = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Prowadź klub") }
                SegmentedButton(unemployed, { unemployed = true }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Bez klubu") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(first, { first = it }, Modifier.weight(1f), label = { Text("Imię") }, singleLine = true)
                OutlinedTextField(last, { last = it }, Modifier.weight(1f), label = { Text("Nazwisko") }, singleLine = true)
            }
            if (!unemployed) {
                ChipRow(active, country, { world.countries.getValue(it).name }) { country = it; club = null }
                ChipRow(leagues.indices.toList(), leagueIdx, { leagues[it].fullName }) { leagueIdx = it; club = null }
                val clubs = leagues.getOrNull(leagueIdx)?.clubIds?.map { world.club(it) }?.sortedByDescending { it.reputation }.orEmpty()
                val list: @Composable (Modifier) -> Unit = { m ->
                    LazyColumn(m) {
                        items(clubs, key = { it.id }) { cl ->
                            Row(
                                Modifier.fillMaxWidth().clickable { club = cl }.padding(vertical = 10.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                ColorDot(Color(GameController.parseColor(cl.primaryColor, 0xFF888888)), 16.dp)
                                Column(Modifier.weight(1f)) {
                                    Text(cl.name, fontWeight = if (cl == club) FontWeight.Bold else null, color = if (cl == club) Gold else Color.Unspecified)
                                    Text("${cl.city} · stadion ${cl.stadium.capacity} miejsc", style = MaterialTheme.typography.bodySmall, color = Muted)
                                }
                                Text("rep. ${cl.reputation}", style = MaterialTheme.typography.bodySmall)
                            }
                            HorizontalDivider()
                        }
                    }
                }
                val details: @Composable (Modifier) -> Unit = { m ->
                    Column(m, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val cl = club
                        if (cl == null) Text("Wybierz klub z listy.", color = Muted)
                        else {
                            SectionCard(cl.name) {
                                KeyValue("Miasto", "${cl.city}, ${cl.region}")
                                KeyValue("Liga", world.league(cl).fullName)
                                KeyValue("Reputacja", "${cl.reputation}")
                                KeyValue("Saldo", money(cl.balance))
                                KeyValue("Stadion", "${cl.stadium.name}, ${cl.stadium.capacity} miejsc")
                                KeyValue("Właściciel", cl.owner.label)
                                KeyValue("Kadra", "${cl.playerIds.size} zawodników")
                            }
                            Button({ c.startAtClub(world, cl.id, first, last) }, Modifier.fillMaxWidth()) { Text("Rozpocznij w ${cl.name}") }
                        }
                    }
                }
                if (wide) Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    list(Modifier.weight(1f)); details(Modifier.weight(1f))
                } else {
                    list(Modifier.weight(1f))
                    details(Modifier)
                }
            } else {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Przeszłość piłkarska", style = MaterialTheme.typography.titleSmall)
                    ChipRow(ManagerBackground.entries, background, { it.label }) { background = it }
                    Text("Startowa reputacja ${background.reputation}. Oferty przychodzą, gdy kluby zwalniają trenerów; możesz też aplikować na wakaty.",
                        style = MaterialTheme.typography.bodySmall, color = Muted)
                    Text("Narodowość", style = MaterialTheme.typography.titleSmall)
                    ChipRow(world.countries.keys.sortedBy { world.countries.getValue(it).name }, nationality, { world.countries.getValue(it).name }) { nationality = it }
                    Text("Wiek: ${age.toInt()}", style = MaterialTheme.typography.titleSmall)
                    Slider(age, { age = it }, valueRange = 30f..55f, steps = 24)
                }
                Button({ c.startUnemployed(world, background, nationality, age.toInt(), first, last) }, Modifier.fillMaxWidth()) { Text("Rozpocznij bez klubu") }
            }
            OutlinedButton({ c.toTitle() }, Modifier.fillMaxWidth()) { Text("Wróć") }
        }
    }
}
