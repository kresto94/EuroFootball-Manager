package efm.app.ui

import androidx.compose.foundation.clickable
import androidx.activity.compose.BackHandler
import efm.model.Licence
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
import efm.app.SlotInfo
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext

@Composable
fun TitleScreen(c: GameController, slots: List<SlotInfo>) {
    val context = LocalContext.current
    var pending by remember { mutableIntStateOf(1) }
    var confirmNew by remember { mutableStateOf<Int?>(null) }
    var confirmDelete by remember { mutableStateOf<Int?>(null) }
    var backups by remember { mutableStateOf<SlotInfo?>(null) }
    var hall by remember { mutableStateOf(false) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) c.exportSlot(pending) { context.contentResolver.openOutputStream(uri) }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) c.importSlot(pending) { context.contentResolver.openInputStream(uri) }
    }
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 460.dp).padding(24.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("EuroFootball", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
            Text("MANAGER", style = MaterialTheme.typography.titleLarge, color = Gold, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            for (s in slots) SectionCard("Kariera ${s.slot}") {
                val save = s.save
                if (save != null) {
                    Text(listOfNotNull(save.managerName, save.clubName ?: "bez klubu", save.date.pl()).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = Muted)
                    Button({ c.load(s.slot) }, Modifier.fillMaxWidth()) { Text("Wczytaj") }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton({ confirmNew = s.slot }) { Text("Nowa gra") }
                        if (s.backups.isNotEmpty()) TextButton({ backups = s }) { Text("Kopie (${s.backups.size})") }
                        TextButton({ pending = s.slot; exporter.launch("kariera${s.slot}_${save.date}.efm") }) { Text("Eksportuj") }
                        TextButton({ pending = s.slot; importer.launch(arrayOf("*/*")) }) { Text("Importuj") }
                        TextButton({ confirmDelete = s.slot }) { Text("Usuń") }
                    }
                } else {
                    Text("Pusty slot", style = MaterialTheme.typography.bodySmall, color = Muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ c.newWorld(s.slot) }) { Text("Nowa gra") }
                        TextButton({ pending = s.slot; importer.launch(arrayOf("*/*")) }) { Text("Importuj") }
                        if (s.backups.isNotEmpty()) TextButton({ backups = s }) { Text("Kopie") }
                    }
                }
            }
            Row {
                TextButton({ hall = true }) { Text("Galeria sław") }
                TextButton({ c.tips.reset(); c.toast("Podpowiedzi pokażą się ponownie.") }) { Text("Pokaż podpowiedzi") }
            }
            Text(
                "Świat jest losowany przy każdej nowej grze: kluby w prawdziwych miastach, zawodnicy i sztab wygenerowani od zera. " +
                    "Gra zapisuje się po każdym „Dalej” i trzyma 3 kopie z poprzednich tygodni.",
                style = MaterialTheme.typography.bodySmall, color = Muted, textAlign = TextAlign.Center,
            )
        }
    }
    confirmNew?.let { slot ->
        AlertDialog(
            onDismissRequest = { confirmNew = null },
            title = { Text("Nowa gra w slocie $slot") },
            text = { Text("Obecna kariera w tym slocie zostanie zastąpiona po rozpoczęciu sezonu (zostanie jako najnowsza kopia).") },
            confirmButton = { Button({ confirmNew = null; c.newWorld(slot) }) { Text("Nowa gra") } },
            dismissButton = { TextButton({ confirmNew = null }) { Text("Anuluj") } },
        )
    }
    confirmDelete?.let { slot ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Usunąć karierę $slot?") },
            text = { Text("Zapis i wszystkie jego kopie zostaną usunięte. Tego nie da się cofnąć.") },
            confirmButton = { Button({ confirmDelete = null; c.deleteSlot(slot) }) { Text("Usuń") } },
            dismissButton = { TextButton({ confirmDelete = null }) { Text("Anuluj") } },
        )
    }
    backups?.let { s ->
        AlertDialog(
            onDismissRequest = { backups = null },
            title = { Text("Kopie kariery ${s.slot}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Przywrócona kopia staje się zapisem głównym, a obecny zapis – najnowszą kopią.", style = MaterialTheme.typography.bodySmall, color = Muted)
                    s.backups.forEachIndexed { i, b ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${b.date.pl()} · ${b.clubName ?: "bez klubu"}", Modifier.weight(1f))
                            TextButton({ backups = null; c.restoreBackup(s.slot, i + 1) }) { Text("Przywróć") }
                        }
                    }
                }
            },
            confirmButton = { TextButton({ backups = null }) { Text("Zamknij") } },
        )
    }
    if (hall) HallOfFameDialog(c.hallOfFame.entries()) { hall = false }
}

@Composable
fun HallOfFameDialog(entries: List<String>, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Galeria sław") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (entries.isEmpty()) Text("Pusto. Kariera trafia tu po przejściu menedżera na emeryturę.", color = Muted)
                entries.asReversed().forEach { Text(it, style = MaterialTheme.typography.bodySmall); HorizontalDivider() }
            }
        },
        confirmButton = { TextButton(onClose) { Text("Zamknij") } },
    )
}

@Composable
fun NewGameScreen(c: GameController, world: World, continuing: Boolean = false) {
    val today = if (continuing) c.game?.date ?: java.time.LocalDate.of(2026, 7, 1) else java.time.LocalDate.of(2026, 7, 1)
    val creator = remember(world) { CreatorState(world, today) }
    var step by remember { mutableIntStateOf(0) }
    var unemployed by remember { mutableStateOf(false) }
    val active = world.activeCountries.toList()
    var country by remember { mutableStateOf("POL") }
    val leagues = world.leaguesOf(country)
    var leagueIdx by remember(country) { mutableIntStateOf(0) }
    var club by remember { mutableStateOf<Club?>(null) }
    BackHandler(step == 1) { step = 0 }

    Adaptive { wide ->
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (step == 0) "Nowa gra: menedżer" else "Nowa gra: gdzie zaczynasz", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            if (step == 0) {
                ManagerCreator(world, creator, Modifier.weight(1f).verticalScroll(rememberScrollState()))
                val problem = creator.setup().problem(creator.today)
                Button({ step = 1 }, Modifier.fillMaxWidth(), enabled = problem == null) { Text("Dalej: wybór klubu") }
                OutlinedButton({ if (continuing) c.backToHub() else c.toTitle() }, Modifier.fillMaxWidth()) { Text("Wróć") }
                return@Column
            }
            val setup = creator.setup()
            Text("${setup.firstName} ${setup.lastName} · ${setup.ageOn(creator.today)} lat · ${setup.licence.label} · ${setup.background.label}",
                style = MaterialTheme.typography.bodySmall, color = Muted)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(!unemployed, { unemployed = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Prowadź klub") }
                SegmentedButton(unemployed, { unemployed = true }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Bez klubu") }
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
                                ClubCrest(null, cl, 30.dp)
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
                            val req = Licence.requiredFor(world.league(cl).level)
                            if (setup.licence < req) Text("Liga wymaga licencji ${req.label}: klub będzie płacił karę, dopóki nie zrobisz kursu.", color = Bad,
                                style = MaterialTheme.typography.bodySmall)
                            Button({ c.start(world, setup, cl.id) }, Modifier.fillMaxWidth()) { Text("Rozpocznij w ${cl.name}") }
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
                    Text("Zaczynasz bez pracy 1 lipca 2026 z reputacją ${setup.background.reputation} w kraju (${world.countries[setup.nationality]?.name}). " +
                        "Oferty przychodzą, gdy kluby zwalniają trenerów; możesz też aplikować na wakaty w zakładce Kariera.", color = Muted)
                }
                Button({ c.start(world, setup, null) }, Modifier.fillMaxWidth()) { Text("Rozpocznij bez klubu") }
            }
            OutlinedButton({ step = 0 }, Modifier.fillMaxWidth()) { Text("Wróć do menedżera") }
        }
    }
}
