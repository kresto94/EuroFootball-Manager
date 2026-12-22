package efm.app.ui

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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import efm.app.GameController
import efm.season.ApplyResult
import efm.season.Game
import efm.season.Interview
import efm.season.JobResult
import kotlin.math.roundToInt

/** Kariera menedżera (GDD: Kariera): profil, reputacja, języki, licencje, wakaty, rozmowy, reprezentacje. */
@Composable
fun CareerTab(c: GameController, g: Game, v: Int) {
    val career = g.career
    val m = g.userManager ?: return
    val home = g.userClubId?.let { g.world.club(it).countryCode } ?: m.nationality
    var country by rememberSaveable { mutableStateOf(home) }
    var interview by remember { mutableStateOf<Interview?>(null) }
    var confirm by remember { mutableStateOf<String?>(null) }
    var nationalResign by remember { mutableStateOf<String?>(null) }
    var showHall by remember { mutableStateOf(false) }
    if (showHall) HallOfFameDialog(c.hallOfFame.entries()) { showHall = false }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("") }
        item {
            SectionCard("${m.name}, ${m.age} lat") {
                m.birthDate?.let { b -> KeyValue("Urodzony", b.plLong() + (m.birthCity?.let { ", $it" } ?: "")) }
                KeyValue("Narodowość", g.world.countries[m.nationality]?.name ?: m.nationality)
                KeyValue("Licencja", m.licence.label)
                KeyValue("Doświadczenie", "${m.experience}")
                for (a in efm.season.ManagerSetup.ATTRS) KeyValue(a.label, "${m[a]}", attrColor(m[a]))
                KeyValue("Reputacja w kraju (${g.world.countries[home]?.name})", "${career.rep(home).roundToInt()}")
                KeyValue("Reputacja europejska", "${career.repEurope.roundToInt()}")
                KeyValue("Oszczędności", money(career.savings))
                KeyValue("Języki", career.languages.joinToString().ifEmpty { "—" })
                career.learning?.let { KeyValue("Nauka języka", "$it, zostało ${career.learningWeeks} tyg.") }
                career.course?.let { KeyValue("Kurs licencyjny", "${it.label}, zostało ${career.courseWeeks} tyg.") }
                m.nationalTeam?.let { KeyValue("Reprezentacja", g.world.countries[it]?.name ?: it, Gold) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton({ c.toast(career.startCourse() ?: "Kurs rozpoczęty."); c.changed() }) { Text("Kurs licencji") }
                    val local = g.userClubId?.let { g.world.club(it).countryCode }
                    if (local != null && !career.knowsLanguageOf(local)) TextButton({ c.toast(career.startLanguage(local) ?: "Nauka rozpoczęta."); c.changed() }) { Text("Ucz się języka") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (g.userClubId != null) OutlinedButton({ confirm = "resign" }) { Text("Rezygnuj z klubu") }
                    OutlinedButton({ confirm = "retire" }) { Text("Emerytura") }
                }
            }
        }
        if (career.spells.isNotEmpty()) item {
            SectionCard("Przebieg kariery") {
                career.spells.asReversed().forEach { s ->
                    Text(s.name, fontWeight = FontWeight.Medium)
                    Text("${s.from.year}–${s.to?.year ?: "obecnie"} · ${s.played} meczów (${s.won}-${s.drawn}-${s.lost})" +
                        (if (s.trophies.isNotEmpty()) " · " + s.trophies.joinToString() else "") + (if (s.endReason.isNotEmpty()) " · ${s.endReason}" else ""),
                        style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
        }
        item {
            val all = efm.season.Achievements.ALL
            SectionCard("Osiągnięcia (${all.count { it.title in career.achievements }}/${all.size})") {
                all.sortedBy { it.title !in career.achievements }.forEach { a ->
                    val got = a.title in career.achievements
                    Text((if (got) "★ " else "☆ ") + a.title, fontWeight = if (got) FontWeight.Medium else FontWeight.Normal,
                        color = if (got) Gold else Muted)
                    Text(a.description + (career.achievedOn(a.title)?.let { " · ${it.pl()}" } ?: ""),
                        style = MaterialTheme.typography.bodySmall, color = Muted)
                }
                // Osiągnięcia spoza katalogu (zapisy sprzed etapu 7).
                career.achievements.filter { t -> all.none { it.title == t } }.forEach { Text("★ $it", color = Gold) }
            }
        }
        career.hallOfFame?.let { entry -> item { SectionCard("Galeria sław") { Text(entry) } } }
        item { TextButton({ showHall = true }) { Text("Galeria sław wszystkich karier") } }
        if (career.retired) item {
            Button({ c.newCareerSameWorld() }, Modifier.fillMaxWidth()) { Text("Nowa kariera w tym świecie") }
        }
        item {
            Text("Wakaty", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            ChipRow(g.world.countries.keys.sortedWith(compareBy({ it != home }, { g.world.countries.getValue(it).name })), country,
                { g.world.countries.getValue(it).name }) { country = it }
        }
        val vacancies = career.vacancies(country).take(30)
        if (vacancies.isEmpty()) item { Text("Brak wolnych posad w tym kraju.", color = Muted) }
        items(vacancies, key = { it.id }) { club ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(club.name, fontWeight = FontWeight.Medium)
                    Text("${g.world.league(club).fullName} · reputacja ${club.reputation}", style = MaterialTheme.typography.bodySmall, color = Muted)
                }
                TextButton({
                    when (val r = career.apply(club.id)) {
                        is ApplyResult.Rejected -> c.toast(r.reason)
                        is ApplyResult.InterviewOffered -> interview = r.interview
                    }
                }) { Text("Aplikuj") }
            }
            HorizontalDivider()
        }
        val nt = g.national.vacancies()
        if (nt.isNotEmpty()) {
            item { Text("Reprezentacje bez selekcjonera", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
            items(nt, key = { "nt-$it" }) { code ->
                val (ok, why) = g.national.requirement(code, career)
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(g.world.countries[code]?.name ?: code, fontWeight = FontWeight.Medium)
                        Text("Ranking ${g.national.rank(code)} · $why", style = MaterialTheme.typography.bodySmall, color = if (ok) Good else Muted)
                    }
                    if (ok) TextButton({ applyNational(c, g, code) { nationalResign = it } }) { Text("Obejmij") }
                }
                HorizontalDivider()
            }
        }
        item { Text("") }
    }

    interview?.let { iv -> InterviewDialog(c, g, iv) { interview = null } }
    confirm?.let { what ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (what == "resign") "Rezygnacja z klubu" else "Zakończenie kariery") },
            text = { Text(if (what == "resign") "Odchodzisz bez odprawy i zostajesz bez pracy." else "Kariera trafi do Galerii sław. Tego nie da się cofnąć.") },
            confirmButton = { Button({ if (what == "resign") career.resign() else career.retire(); confirm = null; c.changed() }) { Text("Potwierdź") } },
            dismissButton = { TextButton({ confirm = null }) { Text("Anuluj") } },
        )
    }
    nationalResign?.let { code ->
        AlertDialog(
            onDismissRequest = { nationalResign = null },
            title = { Text("Reprezentacja i klub") },
            text = { Text("Ta reprezentacja wymaga odejścia z klubu.") },
            confirmButton = { Button({ report(c, g.career.applyNational(code, resignClub = true)); nationalResign = null; c.changed() }) { Text("Odchodzę z klubu") } },
            dismissButton = { TextButton({ nationalResign = null }) { Text("Anuluj") } },
        )
    }
}

private fun applyNational(c: GameController, g: Game, code: String, needsResignation: (String) -> Unit) {
    when (val r = g.career.applyNational(code)) {
        is JobResult.NeedsResignation -> needsResignation(code)
        else -> report(c, r)
    }
    c.changed()
}

private fun report(c: GameController, r: JobResult) {
    c.toast(when (r) {
        is JobResult.Hired -> r.description
        is JobResult.Rejected -> r.reason
        is JobResult.NeedsResignation -> r.reason
        is JobResult.NeedsDeactivation -> "Trzeba wyłączyć jeden z aktywnych krajów."
        is JobResult.Offered -> "Otrzymujesz ofertę (Pulpit)."
    })
}

@Composable
private fun InterviewDialog(c: GameController, g: Game, iv: Interview, onClose: () -> Unit) {
    DialogGuard(c)
    @Suppress("UNUSED_VARIABLE") val ver = c.ver
    val answers = remember { mutableStateListOf(1, 1, 1) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Rozmowa: ${g.world.club(iv.clubId).name}") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(iv.questions.size) { qi ->
                    val q = iv.questions[qi]
                    Text(q.text, fontWeight = FontWeight.Bold)
                    q.answers.forEachIndexed { ai, a ->
                        Row(Modifier.fillMaxWidth().clickable { answers[qi] = ai }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(answers[qi] == ai, { answers[qi] = ai })
                            Text(a)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button({
                when (val r = g.career.answer(iv, answers.toList())) {
                    is JobResult.Offered -> c.toast("${g.world.club(iv.clubId).name} składa ofertę: zobacz Pulpit.")
                    else -> report(c, r)
                }
                c.changed(); onClose()
            }) { Text("Zakończ rozmowę") }
        },
        dismissButton = { TextButton(onClose) { Text("Wycofaj się") } },
    )
}
