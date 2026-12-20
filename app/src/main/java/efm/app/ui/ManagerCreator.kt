package efm.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import efm.model.Licence
import efm.model.StaffAttr
import efm.model.World
import efm.season.ManagerBackground
import efm.season.ManagerCareer
import efm.season.ManagerSetup
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Stan kreatora menedżera (przeżywa przejście do wyboru klubu i z powrotem). */
class CreatorState(world: World, val today: LocalDate) {
    var first by mutableStateOf("")
    var last by mutableStateOf("")
    var birthDate by mutableStateOf(today.minusYears(40).withMonth(3).withDayOfMonth(14))
    var nationality by mutableStateOf("POL")
    var birthCity by mutableStateOf("")
    var birthRegion by mutableStateOf("")
    val languages = mutableStateMapOf<String, Boolean>()
    var licence by mutableStateOf(Licence.B)
    var background by mutableStateOf(ManagerBackground.PRO)
    val attrs = mutableStateMapOf<StaffAttr, Int>().apply { putAll(ManagerSetup.balanced(ManagerBackground.PRO, Licence.B)) }

    init {
        world.clubs.firstOrNull { it.countryCode == "POL" && it.city == "Poznań" }?.let { birthCity = it.city; birthRegion = it.region }
    }

    fun setup() = ManagerSetup(
        first, last, birthDate, birthCity, birthRegion, nationality,
        languages.filterValues { it }.keys.toSet(), licence, background, attrs.toMap(),
    )

    /** Wolne punkty liczone wprost ze stanu (bez budowania całej konfiguracji). */
    fun remaining(): Int = ManagerSetup.points(background, licence) - ManagerSetup.ATTRS.sumOf { attrs[it] ?: ManagerSetup.MIN_ATTR }

    fun rebalance() {
        attrs.clear()
        attrs.putAll(ManagerSetup.balanced(background, licence))
    }

    /** Po zmianie przeszłości albo licencji: rozdane punkty zostają; gdy pula zmalała poniżej wydanych, ścinamy najwyższe atrybuty. */
    fun fitPool() {
        var over = -setup().remaining
        while (over > 0) {
            val top = ManagerSetup.ATTRS.maxBy { attrs[it] ?: ManagerSetup.MIN_ATTR }
            val v = attrs[top] ?: ManagerSetup.MIN_ATTR
            if (v <= ManagerSetup.MIN_ATTR) break
            attrs[top] = v - 1; over--
        }
    }
}

/** Miasta kraju (z klubów świata) z regionem, alfabetycznie. */
private fun citiesOf(world: World, code: String): List<Pair<String, String>> =
    world.clubs.filter { it.countryCode == code }.map { it.city to it.region }.distinctBy { it.first }.sortedBy { it.first }

/** Kreator menedżera (GDD: Start gry): dane osobowe, pochodzenie, języki, licencja, przeszłość i punkty atrybutów. */
@Composable
fun ManagerCreator(world: World, st: CreatorState, modifier: Modifier = Modifier) {
    val setup = st.setup()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionCard("Dane osobowe") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(st.first, { st.first = it }, Modifier.weight(1f), label = { Text("Imię") }, singleLine = true)
                OutlinedTextField(st.last, { st.last = it }, Modifier.weight(1f), label = { Text("Nazwisko") }, singleLine = true)
            }
            BirthDateField(st)
            CountryField(world, st)
            CityField(world, st)
        }

        SectionCard("Przeszłość piłkarska") {
            ChipRow(ManagerBackground.entries, st.background, { it.label }) { st.background = it; st.fitPool() }
            Text(
                "Reputacja na start (bez klubu): ${st.background.reputation}. Premia do puli punktów: +${ManagerSetup.backgroundBonus(st.background)}.",
                style = MaterialTheme.typography.bodySmall, color = Muted,
            )
        }

        SectionCard("Licencja trenerska") {
            ChipRow(Licence.entries, st.licence, { "${it.label} (+${ManagerSetup.licenceBonus(it)})" }) { st.licence = it; st.fitPool() }
            Text("Ekstraklasa i inne najwyższe ligi wymagają UEFA Pro, drugi poziom A, trzeci B, niżej C. Bez wymaganej licencji klub płaci karę, a kurs możesz zrobić w trakcie gry.",
                style = MaterialTheme.typography.bodySmall, color = Muted)
        }

        SectionCard("Języki obce (najwyżej ${ManagerSetup.MAX_LANGUAGES})") {
            val native = ManagerCareer.LANGUAGE[st.nationality]
            val all = ManagerCareer.LANGUAGE.values.distinct().filter { it != native }.sortedBy { if (it == "angielski") "" else it }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(all) { lang ->
                    val on = st.languages[lang] == true
                    FilterChip(on, {
                        if (on) st.languages[lang] = false
                        else if (st.languages.count { it.value } < ManagerSetup.MAX_LANGUAGES) st.languages[lang] = true
                    }, label = { Text(lang) })
                }
            }
            Text("Język ojczysty: ${native ?: "—"}. Bez języka kraju klubu rozmowy i odprawy działają słabiej, a naukę możesz zacząć w trakcie gry.",
                style = MaterialTheme.typography.bodySmall, color = Muted)
        }

        SectionCard("Umiejętności: do rozdania ${setup.remaining} z ${setup.pool} pkt") {
            Text("Pula = ${ManagerSetup.BASE_POINTS} bazowe + ${ManagerSetup.backgroundBonus(st.background)} za karierę piłkarską + ${ManagerSetup.licenceBonus(st.licence)} za licencję. " +
                "Wydane: ${setup.spent}. „+” przy atrybucie bierze punkt z puli, „−” oddaje go do puli. " +
                "Na start punkty są rozdane po równo – żeby podnieść jeden atrybut, najpierw obniż inny.",
                style = MaterialTheme.typography.bodySmall, color = Muted)
            for (a in ManagerSetup.ATTRS) {
                val v = st.attrs[a] ?: ManagerSetup.MIN_ATTR
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(a.label, Modifier.weight(1f))
                    FilledTonalIconButton({
                        val now = st.attrs[a] ?: ManagerSetup.MIN_ATTR
                        if (now > ManagerSetup.MIN_ATTR) st.attrs[a] = now - 1
                    }, enabled = v > ManagerSetup.MIN_ATTR) { Text("−") }
                    Text("$v", Modifier.width(36.dp), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold, color = attrColor(v))
                    // Stan liczony w chwili stuknięcia (szybkie stuknięcia nie przekroczą puli).
                    FilledTonalIconButton({
                        val now = st.attrs[a] ?: ManagerSetup.MIN_ATTR
                        if (now < ManagerSetup.MAX_ATTR && st.remaining() > 0) st.attrs[a] = now + 1
                    }, enabled = v < ManagerSetup.MAX_ATTR && setup.remaining > 0) { Text("+") }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(ATTR_HELP, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Muted)
                TextButton({ st.rebalance() }) { Text("Po równo") }
            }
        }
        setup.problem(st.today)?.let { Text(it, color = Bad) }
    }
}

private const val ATTR_HELP = "Taktyka: zgranie i zmiany w meczu. Motywacja: rozmowy i odprawy. Ocena umiejętności i potencjału: dokładność gwiazdek. " +
    "Młodzież: rozwój do 21 lat. Negocjacje: kontrakty i transfery. Dyscyplina: reakcja szatni."

@Composable
private fun BirthDateField(st: CreatorState) {
    var open by remember { mutableStateOf(false) }
    val age = java.time.Period.between(st.birthDate, st.today).years
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Data urodzenia", style = MaterialTheme.typography.bodySmall, color = Muted)
            Text("${st.birthDate.plLong()} · $age lat", style = MaterialTheme.typography.titleMedium)
        }
        OutlinedButton({ open = true }) { Text("Zmień") }
    }
    if (open) {
        val minYear = st.today.year - ManagerSetup.MAX_AGE
        val maxYear = st.today.year - ManagerSetup.MIN_AGE
        val state = rememberDatePickerState(
            initialSelectedDateMillis = st.birthDate.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
            yearRange = minYear..maxYear,
            initialDisplayMode = DisplayMode.Input,
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton({
                    state.selectedDateMillis?.let { st.birthDate = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    open = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton({ open = false }) { Text("Anuluj") } },
        ) { DatePicker(state, title = { Text("Data urodzenia", Modifier.padding(16.dp)) }) }
    }
}

@Composable
private fun CountryField(world: World, st: CreatorState) {
    var expanded by remember { mutableStateOf(false) }
    val countries = world.countries.values.sortedBy { it.name }
    ExposedDropdownMenuBox(expanded, { expanded = it }) {
        OutlinedTextField(
            world.countries[st.nationality]?.name ?: st.nationality, {}, readOnly = true,
            label = { Text("Narodowość") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded, { expanded = false }) {
            for (c in countries) DropdownMenuItem({ Text(c.name) }, {
                if (st.nationality != c.code) {
                    st.nationality = c.code
                    st.languages.remove(ManagerCareer.LANGUAGE[c.code])
                    val first = citiesOf(world, c.code).firstOrNull()
                    st.birthCity = first?.first ?: ""; st.birthRegion = first?.second ?: ""
                }
                expanded = false
            })
        }
    }
}

@Composable
private fun CityField(world: World, st: CreatorState) {
    var expanded by remember { mutableStateOf(false) }
    var query by remember(st.nationality) { mutableStateOf(st.birthCity) }
    val cities = remember(st.nationality) { citiesOf(world, st.nationality) }
    val shown = cities.filter { query.isBlank() || it.first.contains(query.trim(), ignoreCase = true) }.take(40)
    ExposedDropdownMenuBox(expanded, { expanded = it }) {
        OutlinedTextField(
            query, { query = it; expanded = true },
            label = { Text("Miejsce urodzenia") },
            supportingText = { Text(if (st.birthRegion.isNotEmpty()) "${st.birthCity}, ${st.birthRegion} · klub z rodzinnego miasta: +6 do oceny kandydatury, z regionu: +3" else "Wybierz miasto z listy") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryEditable),
        )
        if (shown.isNotEmpty()) ExposedDropdownMenu(expanded, { expanded = false }) {
            for ((city, region) in shown) DropdownMenuItem({ Text("$city ($region)") }, {
                st.birthCity = city; st.birthRegion = region; query = city; expanded = false
            })
        }
    }
}
