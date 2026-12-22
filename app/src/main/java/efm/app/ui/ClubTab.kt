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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import efm.app.GameController
import efm.model.Club
import efm.model.ContractTerms
import efm.model.Facility
import efm.model.FinanceItem
import efm.model.SeatType
import efm.model.Staff
import efm.model.StaffAttr
import efm.model.StaffRole
import efm.model.Stand
import efm.season.Game
import efm.season.StaffTalks
import efm.season.TalkResponse

@Composable
fun ClubTab(c: GameController, g: Game, v: Int) {
    var sub by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        PrimaryScrollableTabRow(selectedTabIndex = sub, edgePadding = 8.dp) {
            listOf("Finanse", "Stadion", "Sztab", "Herb", "Kariera", "Nazwy klubów").forEachIndexed { i, t -> Tab(sub == i, { sub = i }, text = { Text(t) }) }
        }
        val club = g.world.club(g.userClubId!!)
        when (sub) {
            0 -> FinancePanel(c, g, club, v)
            1 -> StadiumPanel(c, g, club, v)
            2 -> StaffPanel(c, g, club, v)
            3 -> CrestEditor(c, g, club)
            4 -> CareerTab(c, g, v)
            5 -> NamesEditor(c, g, v)
        }
    }
}

@Composable
private fun FinancePanel(c: GameController, g: Game, club: Club, v: Int) {
    val f = club.finance
    var loanDialog by remember { mutableStateOf(false) }
    var boardMsg by remember { mutableStateOf<String?>(null) }
    boardMsg?.let { m ->
        androidx.compose.material3.AlertDialog(onDismissRequest = { boardMsg = null }, title = { Text("Zarząd") }, text = { Text(m) },
            confirmButton = { TextButton({ boardMsg = null }) { Text("OK") } })
    }
    Adaptive { wide ->
        val summary: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionCard("Stan") {
                    KeyValue("Saldo", money(club.balance), if (club.balance < 0) Bad else Good)
                    KeyValue("Wynik ostatniego tygodnia", money(club.lastWeekResult), if (club.lastWeekResult < 0) Bad else Good)
                    KeyValue("Średni przychód tygodniowy", money(f.averageRevenue()))
                    KeyValue("Pensje zawodników", weekly(g.world.squad(club).sumOf { g.loans.borrowerWage(it) }.toInt()))
                    KeyValue("Pensje sztabu", weekly(g.world.staffOf(club).sumOf { it.contract?.wage ?: 0 }))
                    KeyValue("Zadłużenie", money(f.debt))
                    KeyValue("Właściciel", club.owner.label)
                    f.sponsor?.let { KeyValue("Sponsor", "${it.name}, ${money(it.weekly)}/tydz.") }
                    KeyValue("Frekwencja (średnia)", if (f.homeMatches > 0) "${f.attendanceSum / f.homeMatches}" else "—")
                    TextButton({ loanDialog = true }) { Text("Kredyt…") }
                }
                if (club.id == g.userClubId) SectionCard("Zarząd") {
                    val b = g.board
                    KeyValue("Zaufanie", "${b.confidence.toInt()}/100", if (b.confidence < 35) Bad else Color.Unspecified)
                    KeyValue("Cel", b.objective)
                    KeyValue("Budżet transferowy (zostało)", money(b.transferLeft))
                    KeyValue("Limit pensji zawodników", weekly(b.wageBudget.toInt()))
                    Text("Prośby (każdą można ponowić po 8 tygodniach)", style = MaterialTheme.typography.titleSmall)
                    efm.season.BoardRequest.entries.forEach { r ->
                        val wait = b.waitDays(r)
                        OutlinedButton({ boardMsg = g.askBoard(r); c.changed() }, Modifier.fillMaxWidth(), enabled = wait == 0L) {
                            Text(if (wait > 0) "${r.label} (za $wait dni)" else r.label, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        val ledger: @Composable (Modifier) -> Unit = { m ->
            SectionCard("Bilans sezonu", m) {
                FinanceItem.entries.filter { f.season[it.ordinal] != 0L }.forEach { item ->
                    KeyValue(item.label, money(f.season[item.ordinal]), if (f.season[item.ordinal] < 0) Bad else Good)
                }
                HorizontalDivider()
                KeyValue("Razem", money(f.season.sum()))
            }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (wide) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { summary(Modifier.weight(1f)); ledger(Modifier.weight(1f)) }
            else { summary(Modifier); ledger(Modifier) }
        }
    }
    if (loanDialog) {
        val max = g.finances.maxLoan(club)
        var share by remember { mutableFloatStateOf(0.3f) }
        var years by remember { mutableIntStateOf(3) }
        AlertDialog(
            onDismissRequest = { loanDialog = false },
            title = { Text("Kredyt") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Oprocentowanie ${"%.1f".format(g.finances.loanRate(club))}% rocznie · maksymalnie ${money(max)}")
                    Text("Kwota: ${money((max * share).toLong())}", fontWeight = FontWeight.Bold)
                    Slider(share, { share = it }, valueRange = 0.05f..1f)
                    ChipRow(listOf(1, 2, 3, 5, 10), years, { "$it l." }) { years = it }
                }
            },
            confirmButton = {
                Button({
                    val loan = g.finances.takeLoan(club, (max * share).toLong(), years)
                    c.toast(if (loan != null) "Kredyt przyznany: rata ${money(loan.weeklyPayment)}/tydz." else "Bank odmawia kredytu.")
                    loanDialog = false; c.changed()
                }, enabled = max > 0) { Text("Weź kredyt") }
            },
            dismissButton = { TextButton({ loanDialog = false }) { Text("Anuluj") } },
        )
    }
}

/** Stadion jak w Sokkerze: 4 trybuny, do 6 sektorów, typy miejsc, obiekty dodatkowe, budowy. */
@Composable
private fun StadiumPanel(c: GameController, g: Game, club: Club, v: Int) {
    val st = club.stadium
    var build by remember { mutableStateOf<Pair<Stand, Int>?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    androidx.compose.runtime.key(tick, v) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StadiumView(club, tick * 1000 + v) { stand, index -> build = stand to index }
            SectionCard(st.name) {
                KeyValue("Pojemność", "${st.capacity} (nominalnie ${st.nominalCapacity})")
                SeatType.entries.filter { st.nominal(it) > 0 }.forEach { KeyValue(it.label, "${st.capacity(it)}") }
                if (st.municipal) Text("Stadion miejski: trybuny rozbudowuje miasto, klub płaci czynsz.", style = MaterialTheme.typography.bodySmall, color = Muted)
                if (st.rented) Text("Klub gra na wynajętym obiekcie (brak licencji).", style = MaterialTheme.typography.bodySmall, color = Bad)
                val gaps = g.finances.licenceGaps(club, g.world.league(club))
                if (gaps.isNotEmpty()) Text("Licencja: " + gaps.joinToString("; "), style = MaterialTheme.typography.bodySmall, color = Bad)
            }
            if (club.constructions.isNotEmpty()) SectionCard("Budowy (${club.constructions.size}/${g.finances.maxConstructions(club)})") {
                club.constructions.forEach { KeyValue(it.label, "${it.weeksLeft} tyg.") }
            }
            st.stands.forEach { stand ->
                SectionCard("Trybuna ${stand.side.label}") {
                    stand.sectors.forEachIndexed { i, s ->
                        Row(Modifier.fillMaxWidth().clickable { build = stand to i }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Sektor ${i + 1}", Modifier.weight(1f))
                            Text("${s.type.label}, ${s.modules} mod. = ${s.nominal}" + if (s.closed) " (zamknięty)" else "",
                                style = MaterialTheme.typography.bodySmall, color = if (s.closed) Bad else Muted)
                        }
                    }
                    if (stand.sectors.size < Stand.MAX_SECTORS && !st.municipal)
                        TextButton({ build = stand to stand.sectors.size }) { Text("+ Nowy sektor") }
                }
            }
            SectionCard("Obiekty") {
                Facility.entries.forEach { fac ->
                    val level = st.level(fac, club)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(fac.label)
                            Text("poziom $level/${fac.max}", style = MaterialTheme.typography.bodySmall, color = Muted)
                        }
                        if (level < fac.max) TextButton({
                            c.toast(g.finances.upgradeFacility(club, fac) ?: "Budowa rozpoczęta: ${fac.label}")
                            tick++; c.changed()
                        }) { Text("Rozbuduj · ${money(g.finances.facilityCost(club, fac))}") }
                    }
                }
            }
        }
    }
    build?.let { (stand, index) ->
        val existing = stand.sectors.getOrNull(index)
        var type by remember(stand, index) { mutableStateOf(existing?.type ?: SeatType.SEAT) }
        var modules by remember(stand, index) { mutableFloatStateOf((existing?.modules ?: 2).toFloat()) }
        AlertDialog(
            onDismissRequest = { build = null },
            title = { Text("Trybuna ${stand.side.label}, sektor ${index + 1}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChipRow(SeatType.entries, type, { it.label }) { type = it }
                    Text("Moduły: ${modules.toInt()} = ${type.perModule * modules.toInt()} miejsc")
                    Slider(modules, { modules = it }, valueRange = 1f..12f, steps = 10)
                    Text("Moduł: ${money(g.finances.moduleCost(club, type))}, budowa ok. ${type.buildWeeks + maxOf(0, modules.toInt() - 2) / 2} tyg. Sektor jest zamknięty do końca budowy.",
                        style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            },
            confirmButton = {
                Button({
                    c.toast(g.finances.buildSector(club, stand.side, index, type, modules.toInt()) ?: "Budowa rozpoczęta.")
                    build = null; tick++; c.changed()
                }) { Text("Buduj") }
            },
            dismissButton = { TextButton({ build = null }) { Text("Anuluj") } },
        )
    }
}

@Composable
private fun StaffPanel(c: GameController, g: Game, club: Club, v: Int) {
    var role by rememberSaveable { mutableStateOf(StaffRole.COACH) }
    var talks by remember { mutableStateOf<StaffTalks?>(null) }
    var fire by remember { mutableStateOf<Staff?>(null) }
    val staff = g.world.staffOf(club).filter { !it.isUser }.sortedBy { it.role.ordinal }
    val candidates = remember(v, role) {
        g.staffMarket.unemployed.filter { it.role == role || role == StaffRole.COACH && it.role == StaffRole.ASSISTANT }
            .sortedByDescending { it.rating() }.take(40)
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item { Text("Twój sztab", Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }
        items(staff, key = { it.id }) { s ->
            StaffRow(s) { fire = s }
            HorizontalDivider()
        }
        item {
            Text("Bezrobotni", Modifier.padding(top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            ChipRow(StaffRole.entries.filter { it != StaffRole.MANAGER }, role, { it.label }) { role = it }
        }
        items(candidates, key = { it.id }) { s ->
            StaffRow(s) {
                when (val o = g.staffTalks(s, role)) {
                    is Game.Opening.Ok -> talks = o.talks
                    is Game.Opening.Refused -> c.toast(o.reason)
                }
            }
            HorizontalDivider()
        }
    }
    talks?.let { t -> StaffTalksDialog(c, t) { talks = null } }
    fire?.let { s ->
        AlertDialog(
            onDismissRequest = { fire = null },
            title = { Text("Zwolnić: ${s.name}?") },
            text = { Text("${s.role.label}. Klub wypłaci odprawę z reszty kontraktu.") },
            confirmButton = { Button({ g.dismissStaff(s); fire = null; c.changed() }) { Text("Zwolnij") } },
            dismissButton = { TextButton({ fire = null }) { Text("Anuluj") } },
        )
    }
}

@Composable
private fun StaffRow(s: Staff, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(s.name, fontWeight = FontWeight.Medium)
            Text("${s.role.label} · ${s.age} l. · ${s.licence.label}" + (s.contract?.let { " · ${weekly(it.wage)}" } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        AttrBadge(s.rating().toInt())
    }
}

@Composable
private fun StaffTalksDialog(c: GameController, t: StaffTalks, onClose: () -> Unit) {
    DialogGuard(c)
    @Suppress("UNUSED_VARIABLE") val ver = c.ver
    var wage by remember { mutableStateOf("${t.demand.wage}") }
    var years by remember { mutableIntStateOf(t.demand.years) }
    val log = remember { mutableStateListOf<String>() }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("${t.staff.name}: ${t.role.label}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Oczekuje ${weekly(t.demand.wage)} na ${t.demand.years} l." + if (t.compensation > 0) " Odstępne: ${money(t.compensation)}." else "",
                    style = MaterialTheme.typography.bodySmall, color = Muted)
                val s = t.staff
                listOf(StaffAttr.TACTICS, StaffAttr.MOTIVATION, StaffAttr.JUDGING_ABILITY, StaffAttr.JUDGING_POTENTIAL, StaffAttr.YOUTH,
                    StaffAttr.FITNESS, StaffAttr.MEDICINE, StaffAttr.GOALKEEPING).forEach { a ->
                    Row { Text(a.label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall); AttrBadge(s[a]) }
                }
                OutlinedTextField(wage, { wage = it }, label = { Text("Pensja (€ tygodniowo)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                ChipRow((1..4).toList(), years, { "$it l." }) { years = it }
                log.forEach { Text(it) }
            }
        },
        confirmButton = {
            Button(enabled = !t.finished, onClick = {
                val w = wage.toIntOrNull() ?: return@Button c.toast("Podaj pensję w euro.")
                when (val r = t.offer(ContractTerms(w, years))) {
                    TalkResponse.Accepted -> { c.toast("Zatrudniony: ${t.staff.name}"); c.changed(); onClose() }
                    is TalkResponse.Counter -> { log += r.message; wage = "${r.terms.wage}"; years = r.terms.years }
                    is TalkResponse.Rejected -> log += r.message
                    is TalkResponse.Ended -> log += r.message
                }
            }) { Text("Złóż ofertę") }
        },
        dismissButton = { TextButton(onClose) { Text("Zamknij") } },
    )
}

