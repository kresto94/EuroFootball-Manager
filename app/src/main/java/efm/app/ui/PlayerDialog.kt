package efm.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import efm.app.GameController
import efm.model.Attr
import efm.model.ContractTerms
import efm.model.Economy
import efm.model.Player
import efm.model.Position
import efm.model.SquadRole
import efm.model.TrainingArea
import efm.model.TrainingPlan
import efm.season.ClubResponse
import efm.season.ClubTalks
import efm.season.Game
import efm.season.PlayerTalks
import efm.season.TalkResponse
import efm.season.TransferOffer

/** Karta zawodnika (pełny ekran): atrybuty, kontrakt, statystyki i akcje zależne od klubu zawodnika. */
@Composable
fun PlayerDialog(c: GameController, g: Game, p: Player, onClose: () -> Unit) {
    var clubTalks by remember { mutableStateOf<ClubTalks?>(null) }
    var playerTalks by remember { mutableStateOf<PlayerTalks?>(null) }
    var confirmRelease by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    val own = p.clubId == g.userClubId
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Adaptive { wide ->
                Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "${p.mainPosition.label} · ${p.age} lat · ${g.world.countries[p.nationality]?.name ?: p.nationality} · " +
                                    (if (p.clubId >= 0) g.world.club(p.clubId).name else "wolny zawodnik"),
                                color = Muted, style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        TextButton(onClose) { Text("Zamknij") }
                    }
                    val attrs: @Composable (Modifier) -> Unit = { m ->
                        Column(m, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            val groups = if (p.mainPosition == Position.GK) listOf("Bramkarskie" to GOALKEEPING, "Mentalne" to MENTAL, "Fizyczne" to PHYSICAL, "Techniczne" to TECHNICAL)
                            else listOf("Techniczne" to TECHNICAL, "Mentalne" to MENTAL, "Fizyczne" to PHYSICAL)
                            groups.forEach { (title, list) -> SectionCard(title) { list.forEach { a -> AttrRow(p, a) } } }
                        }
                    }
                    val info: @Composable (Modifier) -> Unit = { m ->
                        Column(m, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SectionCard("Stan") {
                                KeyValue("Ocena ogólna", "${p.ca}")
                                if (own) KeyValue("Potencjał (ocena sztabu)", "ok. ${(p.pa + 5) / 10 * 10}")
                                KeyValue("Kondycja", percent(p.condition))
                                KeyValue("Forma", "${p.form}/10")
                                if (p.status().isNotEmpty()) KeyValue("Dostępność", p.status(), Bad)
                                KeyValue("Wartość", money(Economy.value(p, g.date)))
                                if (p.caps > 0) KeyValue("Reprezentacja", "${p.caps} wyst., ${p.internationalGoals} goli")
                            }
                            SectionCard("Kontrakt") {
                                val k = p.contract
                                if (k == null) Text("Brak kontraktu.", color = Muted)
                                else {
                                    KeyValue("Pensja", weekly(k.wage))
                                    KeyValue("Do", k.expires.pl())
                                    KeyValue("Rola", k.role.label)
                                    k.releaseClause?.let { KeyValue("Klauzula odstępnego", money(it)) }
                                }
                            }
                            val stats = g.seasons[g.world.clubs.getOrNull(p.clubId)?.leagueId ?: -1]?.playerStats?.get(p.id)
                            if (stats != null) SectionCard("Sezon ligowy") {
                                KeyValue("Mecze", "${stats.apps}")
                                KeyValue("Gole / asysty", "${stats.goals} / ${stats.assists}")
                                if (!stats.averageRating.isNaN()) KeyValue("Średnia ocena", "%.2f".format(stats.averageRating))
                                KeyValue("Kartki", "${stats.yellows} ż. / ${stats.reds} cz.")
                            }
                            if (own && !p.isYouth) SectionCard("Trening indywidualny") {
                                val plan = g.world.club(p.clubId).trainingPlan
                                val current = plan.specialGroup[p.id]
                                androidx.compose.runtime.key(tick) {
                                    ChipRow(listOf<TrainingArea?>(null) + TrainingArea.entries, current, { it?.label ?: "brak" }) { area ->
                                        if (area == null) plan.specialGroup.remove(p.id)
                                        else if (plan.specialGroup.size < TrainingPlan.SPECIAL_GROUP_SIZE || p.id in plan.specialGroup) {
                                            plan.assistant = false
                                            plan.specialGroup[p.id] = area
                                        } else c.toast("Grupa specjalna jest pełna (10).")
                                        tick++
                                        c.changed()
                                    }
                                }
                            }
                            Actions(c, g, p, own, onBid = { clubTalks = it }, onTalks = { playerTalks = it }, onRelease = { confirmRelease = true })
                        }
                    }
                    if (wide) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { attrs(Modifier.weight(1f)); info(Modifier.weight(1f)) }
                    else { info(Modifier); attrs(Modifier) }
                }
            }
        }
    }
    clubTalks?.let { t -> ClubTalksDialog(c, g, t, onClose = { clubTalks = null }, onAgreed = { clubTalks = null; playerTalks = t.contractTalks() }) }
    playerTalks?.let { t -> PlayerTalksDialog(c, t) { playerTalks = null; if (t.signed) onClose() } }
    if (confirmRelease) AlertDialog(
        onDismissRequest = { confirmRelease = false },
        title = { Text("Rozwiązać kontrakt?") },
        text = { Text("${p.name} odejdzie za porozumieniem; klub wypłaci odprawę z reszty kontraktu.") },
        confirmButton = { Button({ g.releasePlayer(p); c.changed(); confirmRelease = false; onClose() }) { Text("Rozwiąż") } },
        dismissButton = { TextButton({ confirmRelease = false }) { Text("Anuluj") } },
    )
}

@Composable
private fun AttrRow(p: Player, a: Attr) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(a.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        AttrBadge(p[a])
    }
}

@Composable
private fun Actions(c: GameController, g: Game, p: Player, own: Boolean, onBid: (ClubTalks) -> Unit, onTalks: (PlayerTalks) -> Unit, onRelease: () -> Unit) {
    if (g.userClubId == null) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (own) {
            Button({ when (val o = g.contractTalks(p)) { is Game.Opening.Ok -> onTalks(o.talks); is Game.Opening.Refused -> c.toast(o.reason) } }) { Text("Przedłuż kontrakt") }
            OutlinedButton(onRelease) { Text("Rozwiąż") }
        } else if (p.clubId < 0) {
            Button({ when (val o = g.contractTalks(p)) { is Game.Opening.Ok -> onTalks(o.talks); is Game.Opening.Refused -> c.toast(o.reason) } }) { Text("Negocjuj kontrakt") }
        } else {
            Button({ when (val o = g.bidFor(p)) { is Game.Opening.Ok -> onBid(o.talks); is Game.Opening.Refused -> c.toast(o.reason) } }) { Text("Złóż ofertę") }
            if ((p.contract?.daysLeft(g.date) ?: 999) <= 183) OutlinedButton({
                when (val o = g.contractTalks(p)) { is Game.Opening.Ok -> onTalks(o.talks); is Game.Opening.Refused -> c.toast(o.reason) }
            }) { Text("Umowa wstępna") }
        }
    }
}

private fun parseThousands(s: String): Long? = s.replace(" ", "").replace(",", ".").toDoubleOrNull()?.let { (it * 1000).toLong() }
private fun thousands(v: Long): String = if (v % 1000 == 0L) "${v / 1000}" else "%.1f".format(v / 1000.0)

@Composable
fun ClubTalksDialog(c: GameController, g: Game, t: ClubTalks, onClose: () -> Unit, onAgreed: () -> Unit) {
    val p = t.player
    var fee by remember { mutableStateOf(thousands(Economy.value(p, g.date))) }
    var months by remember { mutableIntStateOf(0) }
    var sellOn by remember { mutableIntStateOf(0) }
    val log = remember { mutableStateListOf<String>() }
    var agreed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Oferta za: ${p.name}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${g.world.club(p.clubId).name} · wartość ${money(Economy.value(p, g.date))} · budżet ${money(g.board.transferLeft)} · runda ${t.round}/3",
                    style = MaterialTheme.typography.bodySmall, color = Muted)
                OutlinedTextField(fee, { fee = it }, label = { Text("Kwota (tys. €)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Text("Raty", style = MaterialTheme.typography.titleSmall)
                ChipRow(listOf(0, 12, 24, 36), months, { if (it == 0) "jednorazowo" else "$it mies." }) { months = it }
                Text("Procent od następnego transferu", style = MaterialTheme.typography.titleSmall)
                ChipRow(listOf(0, 10, 20, 30), sellOn, { "$it%" }) { sellOn = it }
                log.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = {
            if (agreed) Button(onAgreed) { Text("Rozmowy z zawodnikiem") }
            else Button(enabled = !t.finished, onClick = {
                val amount = parseThousands(fee) ?: return@Button c.toast("Podaj kwotę w tysiącach euro.")
                when (val r = t.offer(TransferOffer(amount, months, sellOn))) {
                    ClubResponse.Accepted -> { log += "Kluby uzgodniły kwotę ${money(amount)}."; agreed = true }
                    is ClubResponse.Counter -> { log += r.message; fee = thousands(r.offer.fee); months = r.offer.installmentMonths; sellOn = r.offer.sellOnPercent }
                    is ClubResponse.Rejected -> log += r.reason
                }
            }) { Text("Złóż ofertę") }
        },
        dismissButton = { TextButton(onClose) { Text("Zamknij") } },
    )
}

@Composable
fun PlayerTalksDialog(c: GameController, t: PlayerTalks, onClose: () -> Unit) {
    var wage by remember { mutableStateOf("${t.demand.wage}") }
    var years by remember { mutableIntStateOf(t.demand.years) }
    var role by remember { mutableStateOf(t.demand.role) }
    var bonus by remember { mutableStateOf(thousands(t.demand.signingBonus)) }
    var clause by remember { mutableStateOf(t.demand.releaseClause?.let { thousands(it) } ?: "") }
    val log = remember { mutableStateListOf(t.opening) }
    var tick by remember { mutableIntStateOf(0) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Kontrakt: ${t.player.name}") },
        text = {
            androidx.compose.runtime.key(tick) {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Oczekiwania: ${weekly(t.demand.wage)}, ${t.demand.years} l., ${t.demand.role.label} · runda ${t.round}/${t.maxRounds} · cierpliwość ${(t.patience * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall, color = Muted)
                    OutlinedTextField(wage, { wage = it }, label = { Text("Pensja (€ tygodniowo)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    Text("Długość", style = MaterialTheme.typography.titleSmall)
                    ChipRow((1..5).toList(), years, { "$it l." }) { years = it }
                    Text("Rola w drużynie", style = MaterialTheme.typography.titleSmall)
                    ChipRow(SquadRole.entries, role, { it.label }) { role = it }
                    OutlinedTextField(bonus, { bonus = it }, label = { Text("Premia za podpis (tys. €)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedTextField(clause, { clause = it }, label = { Text("Klauzula odstępnego (tys. €, puste = brak)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    HorizontalDivider()
                    log.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        },
        confirmButton = {
            Button(enabled = !t.finished, onClick = {
                val w = wage.trim().toIntOrNull() ?: return@Button c.toast("Podaj pensję w euro.")
                val terms = ContractTerms(w, years, role, signingBonus = parseThousands(bonus) ?: 0, releaseClause = clause.takeIf { it.isNotBlank() }?.let { parseThousands(it) })
                when (val r = t.offer(terms)) {
                    TalkResponse.Accepted -> { log += "Podpisane: ${weekly(w)}, $years l."; c.changed() }
                    is TalkResponse.Counter -> {
                        log += r.message
                        wage = "${r.terms.wage}"; years = r.terms.years; role = r.terms.role
                        bonus = thousands(r.terms.signingBonus); clause = r.terms.releaseClause?.let { thousands(it) } ?: ""
                    }
                    is TalkResponse.Rejected -> log += r.message
                    is TalkResponse.Ended -> { log += r.message; c.changed() }
                }
                tick++
            }) { Text("Złóż ofertę") }
        },
        dismissButton = { TextButton(onClose) { Text(if (t.finished) "Zamknij" else "Przerwij") } },
    )
}
