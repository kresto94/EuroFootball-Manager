package efm.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import efm.model.Player
import efm.model.PositionRating
import efm.season.Game
import efm.sim.Formation

/**
 * Stan edytora składu: jedenastka w kolejności slotów ustawienia, ławka (do 9) i reszta kadry.
 * Zamiana dwóch zawodników dotknięciem, także między boiskiem, ławką i rezerwą.
 */
class LineupState(
    val eleven: SnapshotStateList<Player>,
    val bench: SnapshotStateList<Player>,
    val reserves: SnapshotStateList<Player>,
    /** Zdolny do gry w najbliższym meczu (zawieszenia liczą się osobno w lidze i pucharach). */
    val canPlay: (Player) -> Boolean = { it.available },
) {
    var selected by mutableStateOf<Player?>(null)
    /** Licznik zmian: ekran zapisuje skład po każdej zamianie. */
    var changes by mutableStateOf(0)

    fun tap(p: Player) {
        val sel = selected
        if (sel == null) { if (canPlay(p) || p !in reserves) selected = p; return }
        if (sel == p) { selected = null; return }
        val lists = listOf(eleven, bench, reserves)
        val a = lists.first { sel in it }; val ai = a.indexOf(sel)
        val b = lists.first { p in it }; val bi = b.indexOf(p)
        // Niedostępny zawodnik (kontuzja, zawieszenie) nie wchodzi do kadry meczowej.
        if ((a === reserves && !canPlay(sel) && b !== reserves) || (b === reserves && !canPlay(p) && a !== reserves)) { selected = null; return }
        a[ai] = p; b[bi] = sel
        selected = null
        changes++
    }

    companion object {
        /** Skład z gry: zapamiętany skład gracza albo propozycja asystenta. */
        fun load(g: Game): LineupState {
            val comp = g.nextUserComp()
            val ok: (Player) -> Boolean = { it.availableIn(comp) }
            val sheet = g.suggestedSheet()
            val squad = g.world.squad(g.world.club(g.userClubId!!))
            val rest = squad.filter { it !in sheet.players && it !in sheet.bench && !it.isYouth }
                .sortedWith(compareBy<Player> { !ok(it) }.thenBy { it.mainPosition.order() }.thenByDescending { it.ca })
            return LineupState(
                mutableStateListOf<Player>().apply { addAll(sheet.players) },
                mutableStateListOf<Player>().apply { addAll(sheet.bench) },
                mutableStateListOf<Player>().apply { addAll(rest) },
                ok,
            )
        }

        /** Skład reprezentacji gracza: zapamiętany skład albo propozycja asystenta, rezerwa = reszta powołanych. */
        fun loadNational(g: Game): LineupState {
            val nt = g.national
            val sheet = nt.suggestedSheet()
            val rest = nt.squad(nt.userTeam!!).filter { it !in sheet.players && it !in sheet.bench }
                .sortedWith(compareBy<Player> { !it.available }.thenBy { it.mainPosition.order() }.thenByDescending { it.ca })
            return LineupState(
                mutableStateListOf<Player>().apply { addAll(sheet.players) },
                mutableStateListOf<Player>().apply { addAll(sheet.bench) },
                mutableStateListOf<Player>().apply { addAll(rest) },
            )
        }
    }
}

/** Boisko z jedenastką (pionowo, własna bramka na dole). */
@Composable
fun LineupPitch(state: LineupState, formation: Formation, modifier: Modifier = Modifier, fitHeight: Boolean = false) {
    BoxWithConstraints(modifier.aspectRatio(68f / 92f, matchHeightConstraintsFirst = fitHeight).background(Pitch, RoundedCornerShape(8.dp)).drawBehind {
        val line = Color.White.copy(alpha = 0.5f)
        val st = Stroke(1.5.dp.toPx())
        drawRect(line, Offset(8f, 8f), Size(size.width - 16f, size.height - 16f), style = st)
        drawLine(line, Offset(8f, size.height * 0.12f), Offset(size.width - 8f, size.height * 0.12f), 1.5.dp.toPx())
        drawCircle(line, size.width * 0.13f, Offset(size.width / 2, size.height * 0.12f), style = st)
        val bw = size.width * 0.55f
        drawRect(line, Offset((size.width - bw) / 2, size.height - 8f - size.height * 0.16f), Size(bw, size.height * 0.16f), style = st)
    }) {
        val w = maxWidth; val h = maxHeight
        // Szerokość karty z geometrii: najmniejszy odstęp w poziomie między pozycjami, które leżą na tyle blisko
        // w pionie, że ich karty by się zetknęły. Dzięki temu karty nie nachodzą na siebie w żadnej formacji i orientacji.
        val chipH = 40.dp
        val minDx = formation.slots.indices.flatMap { i -> (i + 1 until formation.slots.size).map { j -> i to j } }
            .filter { (i, j) -> h * kotlin.math.abs(formation.slots[i].x - formation.slots[j].x).toFloat() < chipH + 2.dp }
            .minOfOrNull { (i, j) -> w * kotlin.math.abs(formation.slots[i].y - formation.slots[j].y).toFloat() } ?: w
        val chipW = (minDx - 4.dp).coerceIn(44.dp, 80.dp)
        val small = chipW < 60.dp
        formation.slots.forEachIndexed { i, slot ->
            val p = state.eleven.getOrNull(i) ?: return@forEachIndexed
            // x slotu: 0 = własna bramka, ~0.8 = napastnik; y: 0..1 w poprzek (prawa strona = prawa krawędź ekranu).
            val cx = (w * slot.y.toFloat()).coerceIn(chipW / 2 + 2.dp, w - chipW / 2 - 2.dp)
            val cy = (h * (0.93f - slot.x.toFloat() * 1.0f)).coerceIn(chipH / 2 + 2.dp, h - chipH / 2 - 2.dp)
            val rating = PositionRating.rating(p, slot.position).toInt()
            val sel = state.selected == p
            Column(
                Modifier.width(chipW).offset(cx - chipW / 2, cy - chipH / 2)
                    .background(if (sel) Gold.copy(alpha = 0.9f) else Color(0xCC0E1A12), RoundedCornerShape(6.dp))
                    .border(1.dp, if (!state.canPlay(p)) Bad else if (p.condition < 0.75) Bad.copy(alpha = 0.6f) else Color.Transparent, RoundedCornerShape(6.dp))
                    .clickable { state.tap(p) }.padding(horizontal = 3.dp, vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("${slot.position.label} · $rating", fontSize = if (small) 9.sp else 10.sp, color = if (sel) Color.Black else MaterialTheme.colorScheme.secondary, maxLines = 1)
                Text(p.lastName, fontSize = if (small) 11.sp else 12.sp, fontWeight = FontWeight.Medium, color = if (sel) Color.Black else Color.White,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Ławka i reszta kadry jako lista. */
@Composable
fun LineupBench(state: LineupState, modifier: Modifier = Modifier) {
    LazyColumn(modifier) { benchItems(state) }
}

private fun LazyListScope.benchItems(state: LineupState) {
    item { Text("Ławka (${state.bench.size}/9)", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 4.dp)) }
    items(state.bench.size) { i -> val p = state.bench[i]; BenchRow(p, state.selected == p) { state.tap(p) } }
    item { Text("Poza kadrą meczową", Modifier.padding(top = 10.dp, bottom = 4.dp), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) }
    items(state.reserves.size) { i -> val p = state.reserves[i]; BenchRow(p, state.selected == p) { state.tap(p) } }
}

@Composable
private fun BenchRow(p: Player, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(if (selected) Gold.copy(alpha = 0.2f) else Color.Transparent).clickable(onClick = onClick).padding(vertical = 7.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(p.mainPosition.label, Modifier.width(40.dp), color = MaterialTheme.colorScheme.secondary)
        Column(Modifier.weight(1f)) {
            Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (p.available) Color.Unspecified else Muted)
            val st = p.status()
            Text(if (st.isNotEmpty()) st else "kondycja ${percent(p.condition)} · forma ${p.form}", style = MaterialTheme.typography.bodySmall,
                color = if (st.isNotEmpty() || p.condition < 0.75) Bad else Muted)
        }
        Text("${p.ca}", fontWeight = FontWeight.Bold)
    }
    HorizontalDivider()
}

/**
 * Pełny edytor: boisko i ławka obok siebie (poziomo) albo jedno pod drugim (pionowo, boisko przewijane razem z listą
 * nie jest potrzebne: lista ma własne przewijanie). [onReset] przywraca skład asystenta.
 */
@Composable
fun LineupEditor(state: LineupState, formation: Formation, manual: Boolean, onReset: () -> Unit, modifier: Modifier = Modifier) {
    Adaptive(modifier) { wide ->
        val header: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    (if (manual) "Skład ustawiony przez ciebie. " else "Skład proponuje asystent. ") + "Dotknij dwóch zawodników, żeby ich zamienić.",
                    Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Muted,
                )
                if (manual) TextButton(onReset) { Text("Asystent") }
            }
        }
        if (wide) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.Center) { LineupPitch(state, formation, Modifier, fitHeight = true) }
            Column(Modifier.weight(1f)) { header(); LineupBench(state, Modifier.weight(1f)) }
        } else LazyColumn(Modifier.fillMaxSize()) {
            // Pionowo boisko na całą szerokość ekranu (karty się mieszczą) i przewija się razem z ławką.
            item { header() }
            item { LineupPitch(state, formation, Modifier.fillMaxWidth()) }
            benchItems(state)
        }
    }
}
