package efm.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import efm.app.GameController
import efm.model.Intensity
import efm.model.Line
import efm.model.Player
import efm.model.TrainingArea
import efm.model.TrainingPlan
import efm.model.PositionRating
import efm.season.Game
import efm.sim.Formation

@Composable
fun SquadTab(c: GameController, g: Game, v: Int) {
    var sub by rememberSaveable { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Player?>(null) }
    Column(Modifier.fillMaxSize()) {
        PrimaryScrollableTabRow(selectedTabIndex = sub, edgePadding = 8.dp) {
            listOf("Zawodnicy", "Skład", "Taktyka", "Akademia", "Trening").forEachIndexed { i, t -> Tab(sub == i, { sub = i }, text = { Text(t) }) }
        }
        when (sub) {
            0 -> {
                val club = g.world.club(g.userClubId!!)
                // Kadra seniorów plus własni zawodnicy na wypożyczeniach w innych klubach.
                PlayerList(g, g.world.squad(club).filter { !it.isYouth } + g.loans.loanedOut(club), v) { selected = it }
            }
            1 -> LineupPanel(g, v)
            2 -> TacticsPanel(c, g, v)
            3 -> AcademyPanel(c, g, v) { selected = it }
            4 -> TrainingPanel(c, g, v)
        }
    }
    selected?.let { p -> PlayerDialog(c, g, p) { selected = null } }
}

@Composable
fun PlayerList(g: Game, players: List<Player>, v: Int, showClub: Boolean = false, byPosition: Boolean = true, onClick: (Player) -> Unit) {
    val sorted = if (byPosition) players.sortedWith(compareBy<Player> { it.mainPosition.order() }.thenByDescending { it.ca }) else players
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Cell("Poz.", 0.9f, color = Muted); Cell("Zawodnik", 4f, color = Muted); Cell("Wiek", 0.9f, color = Muted)
                Cell("Ocena", 1.1f, color = Muted, end = true); Cell("Kond.", 1.1f, color = Muted, end = true); Cell("Forma", 1.1f, color = Muted, end = true)
            }
            HorizontalDivider()
        }
        items(sorted, key = { it.id }) { p ->
            Row(Modifier.fillMaxWidth().clickable { onClick(p) }.padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Cell(p.mainPosition.label, 0.9f, color = MaterialTheme.colorScheme.secondary)
                Column(Modifier.weight(4f).padding(end = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!showClub && p.clubId >= 0) { ColorDot(moraleColor(p.morale).takeIf { it != Color.Unspecified } ?: Muted.copy(alpha = 0.4f), 8.dp); Spacer(Modifier.width(6.dp)) }
                        Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    }
                    val loan = p.loan
                    val sub = listOfNotNull(
                        if (showClub) (if (p.clubId >= 0) g.world.club(p.clubId).shortName else "wolny") else null,
                        loan?.let { if (it.parentClubId == g.userClubId) "wyp. do ${g.world.club(p.clubId).shortName}" else "wyp. z ${g.world.club(it.parentClubId).shortName}" },
                        if (!showClub && p.transferRequest) "chce odejść" else null,
                        p.status().ifEmpty { null },
                        p.contract?.let { "do ${it.expires.year}" },
                    ).joinToString(" · ")
                    if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = if (p.status().isNotEmpty()) Bad else Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Cell("${p.age}", 0.9f)
                Cell("${p.ca}", 1.1f, bold = true, end = true)
                Cell(percent(p.condition), 1.1f, end = true, color = if (p.condition < 0.75) Bad else Color.Unspecified)
                Cell("${p.form}", 1.1f, end = true, color = if (p.form >= 8) Good else if (p.form <= 3) Bad else Color.Unspecified)
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun TacticsPanel(c: GameController, g: Game, v: Int) {
    var formation by remember(v) { mutableStateOf(g.userFormation) }
    var mentality by remember(v) { mutableFloatStateOf(g.userInstructions.mentality.toFloat()) }
    var pressing by remember(v) { mutableFloatStateOf(g.userInstructions.pressing.toFloat()) }
    fun store() {
        g.userFormation = formation
        g.userInstructions = g.userInstructions.copy(mentality = mentality.toInt(), pressing = pressing.toDouble())
    }
    Adaptive { wide ->
        val settings: @Composable (Modifier) -> Unit = { m ->
            Column(m.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionCard("Ustawienie") {
                    ChipRow(Formation.ALL, Formation.ALL.firstOrNull { it.name == formation.name } ?: formation, { it.name }) { formation = it; store() }
                }
                SectionCard("Nastawienie: ${MENTALITY[mentality.toInt() - 1]}") {
                    Slider(mentality, { mentality = it }, valueRange = 1f..5f, steps = 3, onValueChangeFinished = { store() })
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(MENTALITY.first(), style = MaterialTheme.typography.bodySmall, color = Muted)
                        Text(MENTALITY.last(), style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
                SectionCard("Pressing: ${(pressing * 100).toInt()}%") {
                    Slider(pressing, { pressing = it }, valueRange = 0f..1f, onValueChangeFinished = { store() })
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("niski", style = MaterialTheme.typography.bodySmall, color = Muted)
                        Text("wysoki", style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                    Text("Wyższy pressing odbiera piłkę wyżej, ale szybciej męczy zawodników.", style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
        }
        if (wide) Row(Modifier.fillMaxSize()) {
            settings(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()))
            Column(Modifier.weight(1f).padding(12.dp)) {
                Text("Skład ustawisz w zakładce „Skład”: zapamiętuje się do kolejnych meczów, a na ekranie przedmeczowym możesz go jeszcze poprawić.",
                    style = MaterialTheme.typography.bodySmall, color = Muted)
            }
        }
        else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { settings(Modifier) }
    }
}

/** Skład zapamiętywany między meczami (boisko, ławka, rezerwa). */
@Composable
private fun LineupPanel(g: Game, v: Int) {
    var reload by remember { mutableIntStateOf(0) }
    var manual by remember(v) { mutableStateOf(g.userLineup != null) }
    val state = remember(v, reload, g.userFormation.name) { runCatching { LineupState.load(g) }.getOrNull() }
    if (state == null) { Text("Za mało zdrowych zawodników do składu.", Modifier.padding(16.dp), color = Bad); return }
    LaunchedEffect(state, state.changes) {
        if (state.changes > 0) { g.setUserLineup(state.eleven.toList(), state.bench.toList()); manual = true }
    }
    LineupEditor(state, g.userFormation, manual, onReset = { g.setUserLineup(null, null); manual = false; reload++ },
        Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 6.dp))
}

@Composable
private fun AcademyPanel(c: GameController, g: Game, v: Int, onClick: (Player) -> Unit) {
    val club = g.world.club(g.userClubId!!)
    Column(Modifier.fillMaxSize()) {
        Text(
            "Drużyna U19 (${g.world.squad(club).count { it.isYouth }}) · szkółka 12–15 lat: ${club.school.size} juniorów · nabór 1 kwietnia, przejście do seniorów 1 lipca.",
            Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall, color = Muted,
        )
        if (g.intakePending != null) { IntakePanel(c, g, onClick); return@Column }
        PlayerList(g, g.world.squad(club).filter { it.isYouth }, v, onClick = onClick)
    }
}

/** Nabór do U19: gracz zaznacza, kogo zatrzymać z rocznika; reszta odchodzi z akademii. */
@Composable
private fun IntakePanel(c: GameController, g: Game, onClick: (Player) -> Unit) {
    @Suppress("UNUSED_VARIABLE") val ver = c.ver
    val cands = remember(g.intakePending) { g.intakeCandidates.sortedByDescending { it.ca * 2 + it.pa } }
    val room = g.intakeRoom
    var keep by remember(g.intakePending) { mutableStateOf(cands.take(minOf(room, efm.season.Lifecycle.MAX_INTAKE)).map { it.id }.toSet()) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        SectionCard("Nabór do U19: wybierz juniorów") {
            Text("Zaznaczonych: ${keep.size} z $room miejsc. Niezaznaczeni odejdą z akademii. " +
                "Bez decyzji do ${g.intakeDeadline} wybierze asystent.", style = MaterialTheme.typography.bodySmall, color = Muted)
            error?.let { Text(it, color = Bad) }
            androidx.compose.material3.Button({
                error = g.decideIntake(keep)
                if (error == null) c.changed()
            }, enabled = keep.isNotEmpty() && keep.size <= room) { Text("Zatwierdź nabór (${keep.size})") }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(cands, key = { it.id }) { p ->
                Row(Modifier.fillMaxWidth().clickable { onClick(p) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(p.id in keep, { on -> keep = if (on) keep + p.id else keep - p.id },
                        Modifier.testTag("nabor_${p.id}"))
                    Cell(p.mainPosition.label, 0.9f, color = MaterialTheme.colorScheme.secondary)
                    Text(p.name, Modifier.weight(4f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    Cell("${p.ca}", 1.1f, bold = true, end = true)
                    Cell("ok. ${(p.pa + 5) / 10 * 10}", 1.6f, end = true, color = Muted)
                }
                HorizontalDivider()
            }
        }
    }
}

val LINE_LABEL = mapOf(Line.GK to "Bramkarze", Line.DEF to "Obrona", Line.MID to "Pomoc", Line.ATT to "Atak")

@Composable
private fun TrainingPanel(c: GameController, g: Game, v: Int) {
    val club = g.world.club(g.userClubId!!)
    val plan = club.trainingPlan
    var tick by remember { mutableIntStateOf(0) }
    var newGroup by remember { mutableStateOf(false) }
    if (newGroup) MentorGroupDialog(c, g, club) { newGroup = false; tick++ }
    fun edit(block: () -> Unit) { plan.assistant = false; block(); tick++; c.changed() }
    key(tick, v) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionCard("Plan treningu") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Asystent układa plan co tydzień", Modifier.weight(1f))
                    Switch(plan.assistant, { plan.assistant = it; tick++; c.changed() })
                }
                Text("Intensywność", style = MaterialTheme.typography.titleSmall)
                ChipRow(Intensity.entries, plan.intensity, { it.label }) { edit { plan.intensity = it } }
                Text("Wysoka: +15% postępu, prawie dwa razy więcej urazów na treningu.", style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            SectionCard("Trening formacji (40% efektu)") {
                Line.entries.forEach { line ->
                    Text(LINE_LABEL.getValue(line), style = MaterialTheme.typography.titleSmall)
                    ChipRow(TrainingArea.entries, plan.lineFocus.getValue(line), { it.label }) { edit { plan.lineFocus[line] = it } }
                }
            }
            SectionCard("Grupa specjalna (${plan.specialGroup.size}/${TrainingPlan.SPECIAL_GROUP_SIZE}, 100% efektu)") {
                if (plan.specialGroup.isEmpty()) Text("Pusta. Zawodnika dodasz z jego karty (Kadra → zawodnik).", color = Muted)
                plan.specialGroup.toList().forEach { (id, area) ->
                    val p = g.world.playerOrNull(id) ?: return@forEach
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${p.mainPosition.label} ${p.name}", Modifier.weight(1f))
                        Text(area.label, color = MaterialTheme.colorScheme.secondary)
                        androidx.compose.material3.TextButton({ edit { plan.specialGroup.remove(id) } }) { Text("Usuń") }
                    }
                }
            }
            SectionCard("Grupy mentorskie") {
                Text("Doświadczony zawodnik (${efm.season.MentoringSystem.MENTOR_AGE}+) przenosi na młodszych (do ${efm.season.MentoringSystem.MENTEE_AGE} lat) " +
                    "profesjonalizm, ambicję, regularność i odporność na presję; czasem też swój nawyk.",
                    style = MaterialTheme.typography.bodySmall, color = Muted)
                val groups = g.mentoring.groupsOf(club.id)
                groups.forEach { grp ->
                    val mentor = g.world.playerOrNull(grp.mentorId) ?: return@forEach
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${mentor.name} (wpływ ${(g.mentoring.influence(mentor) * 100).toInt()}%)", fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
                            Text(grp.menteeIds.mapNotNull { g.world.playerOrNull(it)?.shortName }.joinToString() + " · ${grp.weeks} tyg.",
                                style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                        androidx.compose.material3.TextButton({ g.mentoring.dissolve(grp); tick++; c.changed() }) { Text("Rozwiąż") }
                    }
                }
                androidx.compose.material3.OutlinedButton({ newGroup = true }) { Text("Nowa grupa") }
            }
            SectionCard("Obiekty") {
                KeyValue("Baza treningowa", "${club.trainingFacilities}/10")
                KeyValue("Akademia", "${club.youthFacilities}/10")
                KeyValue("Rekrutacja juniorów", "${club.youthRecruitment}")
            }
        }
    }
}

/** Nowa grupa mentorska: mentor, potem 1–4 podopiecznych z tego samego klubu. */
@Composable
private fun MentorGroupDialog(c: GameController, g: Game, club: efm.model.Club, onClose: () -> Unit) {
    DialogGuard(c)
    @Suppress("UNUSED_VARIABLE") val ver = c.ver
    var mentor by remember { mutableStateOf<efm.model.Player?>(null) }
    val chosen = remember { androidx.compose.runtime.mutableStateListOf<Int>() }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (mentor == null) "Wybierz mentora" else "Podopieczni: ${mentor!!.shortName}") },
        text = {
            androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 420.dp)) {
                val m = mentor
                if (m == null) {
                    val list = g.world.squad(club).filter { g.mentoring.canMentor(it) && g.mentoring.groupOf(it.id) == null }
                        .sortedByDescending { g.mentoring.influence(it) }
                    if (list.isEmpty()) item { Text("Brak wolnych zawodników w wieku ${efm.season.MentoringSystem.MENTOR_AGE}+.", color = Muted) }
                    items(list.size) { i ->
                        val p = list[i]
                        Row(Modifier.fillMaxWidth().clickable { mentor = p }.padding(vertical = 8.dp)) {
                            Text("${p.mainPosition.label} ${p.name}, ${p.age}", Modifier.weight(1f))
                            Text("wpływ ${(g.mentoring.influence(p) * 100).toInt()}%", color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                } else {
                    val list = g.mentoring.candidates(m)
                    if (list.isEmpty()) item { Text("Brak młodszych zawodników (do ${efm.season.MentoringSystem.MENTEE_AGE} lat, 4+ lata młodszych).", color = Muted) }
                    items(list.size) { i ->
                        val p = list[i]
                        Row(Modifier.fillMaxWidth().clickable {
                            if (p.id in chosen) chosen.remove(p.id) else if (chosen.size < efm.season.MentoringSystem.MAX_MENTEES) chosen.add(p.id)
                        }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.Checkbox(p.id in chosen, null)
                            Text("${p.mainPosition.label} ${p.name}, ${p.age}" + if (p.isYouth) " (U19)" else "", Modifier.weight(1f))
                        }
                    }
                }
            }
        },
        confirmButton = {
            val m = mentor
            if (m != null) androidx.compose.material3.Button({
                val err = g.mentoring.create(m, chosen.map { g.world.player(it) })
                if (err != null) c.toast(err) else { c.changed(); onClose() }
            }, enabled = chosen.isNotEmpty()) { Text("Utwórz") }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClose) { Text("Anuluj") } },
    )
}
