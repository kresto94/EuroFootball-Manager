package efm.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import efm.app.GameController
import efm.app.LiveSession
import efm.sim.EventType
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import efm.app.PlatformBackHandler
import efm.sim.MatchEvent
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private const val L = 105f
private const val W = 68f
private const val MARGIN = 3f

/** Prędkości: sekundy gry na sekundę (1× = 90 minut, 6× = skrót ok. 15 minut, 30× = 3 minuty). */
private val SPEEDS = listOf(1.0 to "1×", 3.0 to "3×", 6.0 to "6×", 12.0 to "12×", 30.0 to "30×")

/** Stan nakładki odświeżany kilka razy na sekundę (rysowanie boiska idzie osobno, w każdej klatce). */
private data class Hud(
    val minute: Int,
    val score: Pair<Int, Int>,
    val lastEvents: List<MatchEvent>,
    val banner: MatchEvent?,
    val finished: Boolean,
    val subsLeft: Int,
    val mentality: Int,
    val replay: String?,
    val goalClips: Int,
)

/**
 * Mecz 2D na żywo (GDD: Widok meczu): zawodnicy i piłka poruszają się płynnie (interpolacja między ramkami
 * silnika co 0,1 s gry), piłka ma wysokość (cień i większa piłka w powietrzu). W pionie boisko stoi pionowo,
 * w poziomie zajmuje cały ekran, a nakładki chowają się po dotknięciu boiska.
 */
@Composable
fun MatchScreen(c: GameController, s: LiveSession) {
    var nanos by remember { mutableLongStateOf(0L) }
    var hud by remember { mutableStateOf(Hud(1, 0 to 0, emptyList(), null, false, 0, 3, null, 0)) }
    var statsDialog by remember { mutableStateOf(false) }
    var replayDialog by remember { mutableStateOf(false) }
    var highlights by remember { mutableStateOf(s.highlights) }
    var showControls by remember { mutableStateOf(true) }
    var subDialog by remember { mutableStateOf(false) }
    var tacticsDialog by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(s.paused) }
    var halftime by remember { mutableStateOf(false) }
    var speedLabel by remember { mutableStateOf(SPEEDS.first { it.first == s.speed }.second) }

    LaunchedEffect(s) { while (true) withFrameNanos { nanos = it } }
    LaunchedEffect(s) {
        var seen = 0
        var bannerUntil = 0L
        var banner: MatchEvent? = null
        while (true) {
            val events = s.events
            if (events.size > seen) {
                events.subList(seen, events.size).lastOrNull { it.type in BANNER && (!s.highlights || it.type == EventType.HALF_TIME) }?.let { banner = it; bannerUntil = System.nanoTime() + 3_500_000_000L }
                seen = events.size
            }
            if (System.nanoTime() > bannerUntil) banner = null
            hud = Hud(
                minute = ((s.clock / 60).toInt() + 1).coerceAtMost(90),
                score = s.score,
                lastEvents = events.filter { it.type in KEY_EVENTS || it.type == EventType.TACTICS }.takeLast(6),
                banner = banner,
                finished = s.simFinished,
                subsLeft = s.subsLeft,
                mentality = s.mentality,
                replay = s.replayLabel,
                goalClips = s.goalClips.size,
            )
            halftime = s.halfTimeWaiting
            s.error?.let { c.toast("Błąd meczu: ${it.message}") }
            kotlinx.coroutines.delay(150)
        }
    }
    PlatformBackHandler { if (hud.finished) c.leaveLive(s) else s.instant = true }

    val homeColor = Color(s.homeColor)
    val awayColor = remember(s) { contrasting(homeColor, Color(s.awayColor)) }

    val numbers = rememberTextMeasurer(cacheSize = 64)
    val pitch: @Composable (Modifier) -> Unit = { m ->
        Canvas(m.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { showControls = !showControls }) {
            nanos // odczyt stanu: przerysowanie w każdej klatce
            drawPitchAndPlayers(s, homeColor, awayColor, numbers)
        }
    }

    val scoreBar: @Composable () -> Unit = {
        Row(
            Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xCC0F1A14)).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val gm = c.game
            val homeClub = remember(s) { gm?.world?.clubs?.firstOrNull { it.name == s.home.name } }
            val awayClub = remember(s) { gm?.world?.clubs?.firstOrNull { it.name == s.away.name } }
            if (homeClub != null) ClubCrest(gm, homeClub, 22.dp) else ColorDot(homeColor)
            Text(s.home.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Text("${hud.score.first} : ${hud.score.second}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, color = Gold)
            Text(s.away.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (awayClub != null) ClubCrest(gm, awayClub, 22.dp) else ColorDot(awayColor)
            Text(if (hud.finished) "KONIEC" else "${hud.minute}'", color = MaterialTheme.colorScheme.secondary)
        }
    }

    val controls: @Composable () -> Unit = {
        Column(Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xCC0F1A14)).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (hud.replay != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(hud.replay!!, Modifier.weight(1f), color = Gold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                    TextButton({ s.skipClip = true }) { Text("Pomiń") }
                }
            }
            if (hud.finished) {
                Text("Koniec meczu ${hud.score.first}:${hud.score.second}", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton({ statsDialog = true }) { Text("Statystyki") }
                    OutlinedButton({ replayDialog = true }, enabled = hud.goalClips > 0) { Text("Powtórki goli") }
                }
                Button({ c.leaveLive(s) }, Modifier.fillMaxWidth()) { Text("Zakończ") }
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    item {
                        FilterChip(paused, { paused = !paused; s.paused = paused }, label = { Text(if (paused) "▶ Wznów" else "❚❚ Pauza") })
                    }
                    item { FilterChip(highlights, { highlights = !highlights; s.highlights = highlights }, label = { Text("Tylko akcje") }) }
                    if (!highlights) SPEEDS.forEach { (v, label) ->
                        item { FilterChip(speedLabel == label, { s.speed = v; speedLabel = label }, label = { Text(label) }) }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton({ subDialog = true }, enabled = hud.subsLeft > 0) { Text("Zmiany (${hud.subsLeft})") }
                    OutlinedButton({ tacticsDialog = true }) { Text("Taktyka") }
                    OutlinedButton({ statsDialog = true }) { Text("Statystyki") }
                    if (hud.goalClips > 0) OutlinedButton({ replayDialog = true }, enabled = hud.replay == null) { Text("Powtórki") }
                    TextButton({ s.instant = true }) { Text("Do końca") }
                }
                if (highlights && hud.replay == null) Text("Tylko akcje: mecz biegnie w tle, ${hud.minute}. minuta…", style = MaterialTheme.typography.bodySmall, color = Muted)
            }
        }
    }

    val banner: @Composable () -> Unit = {
        hud.banner?.let { e ->
            Text(
                (if (e.type == EventType.GOAL) "GOL! " else "") + e.text,
                Modifier.clip(RoundedCornerShape(8.dp)).background(if (e.type == EventType.GOAL) Gold else Color(0xE6213328)).padding(10.dp),
                color = if (e.type == EventType.GOAL) Color.Black else Color.White, fontWeight = FontWeight.Bold,
            )
        }
    }

    Adaptive { wide ->
        if (wide) {
            Box(Modifier.fillMaxSize().background(PitchDark)) {
                pitch(Modifier.fillMaxSize().safeDrawingPadding())
                Box(Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 6.dp)) { scoreBar() }
                Box(Modifier.align(Alignment.Center)) { banner() }
                if (showControls || hud.finished) Box(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(8.dp)) { controls() }
            }
        } else {
            Column(Modifier.fillMaxSize().safeDrawingPadding(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), contentAlignment = Alignment.Center) { scoreBar() }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    pitch(Modifier.fillMaxSize().background(PitchDark))
                    Box(Modifier.align(Alignment.Center)) { banner() }
                }
                Column(Modifier.padding(horizontal = 10.dp)) {
                    hud.lastEvents.takeLast(3).forEach { e ->
                        Text("${e.minute}'  ${e.text}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (e.type == EventType.GOAL) Gold else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Box(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) { controls() }
            }
        }
    }

    if (subDialog) SubstitutionDialog(c, s) { subDialog = false }
    if (halftime) AlertDialog(
        onDismissRequest = {},
        title = { Text("Przerwa ${hud.score.first}:${hud.score.second} – odprawa") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                efm.season.TeamTalk.entries.filter { it.halftime }.forEach { t ->
                    OutlinedButton({ c.toast(s.giveHalftimeTalk(t)); halftime = false }, Modifier.fillMaxWidth()) { Text(t.label) }
                }
            }
        },
        confirmButton = { TextButton({ s.resumeAfterHalftime(); halftime = false }) { Text("Bez odprawy") } },
    )
    if (tacticsDialog) TacticsDialog(s, hud.mentality) { tacticsDialog = false }
    if (statsDialog) StatsDialog(s) { statsDialog = false }
    if (replayDialog) AlertDialog(
        onDismissRequest = { replayDialog = false },
        title = { Text("Powtórki goli") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                s.goalClips.forEach { clip ->
                    TextButton({ s.replay(clip); replayDialog = false }) { Text("${clip.minute}'  ${clip.label}") }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton({ replayDialog = false }) { Text("Zamknij") } },
    )
}

private val PRESSING = listOf(0.25 to "Niski", 0.5 to "Średni", 0.8 to "Wysoki")

/** Taktyka w trakcie meczu: nastawienie, pressing i ustawienie (zmiana ustawienia przydziela nowe role od razu). */
@Composable
private fun TacticsDialog(s: LiveSession, mentality: Int, onClose: () -> Unit) {
    var m by remember { mutableIntStateOf(mentality) }
    var press by remember { mutableStateOf(PRESSING.minBy { abs(it.first - s.pressing) }.first) }
    var formation by remember { mutableStateOf(s.formationName) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Taktyka") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Nastawienie", style = MaterialTheme.typography.titleSmall)
                MENTALITY.forEachIndexed { i, label ->
                    FilterChip(m == i + 1, { m = i + 1 }, label = { Text(label) })
                }
                Text("Pressing", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PRESSING.forEach { (v, label) -> FilterChip(press == v, { press = v }, label = { Text(label) }) }
                }
                Text("Ustawienie", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    efm.sim.Formation.ALL.forEach { f -> FilterChip(formation == f.name, { formation = f.name }, label = { Text(f.name) }) }
                }
            }
        },
        confirmButton = {
            Button({
                if (m != mentality) s.setMentality(m)
                if (abs(press - s.pressing) > 0.01) s.setPressing(press)
                if (formation != s.formationName) efm.sim.Formation.ALL.firstOrNull { it.name == formation }?.let { s.setFormation(it) }
                onClose()
            }) { Text("Zastosuj") }
        },
        dismissButton = { TextButton(onClose) { Text("Anuluj") } },
    )
}

/** Statystyki na żywo (odświeżane co pół sekundy). */
@Composable
private fun StatsDialog(s: LiveSession, onClose: () -> Unit) {
    var st by remember { mutableStateOf(s.stats) }
    LaunchedEffect(s) { while (true) { st = s.stats; kotlinx.coroutines.delay(500) } }
    val (h, a) = st
    val poss = if (h.possessionSeconds + a.possessionSeconds > 0) h.possessionSeconds / (h.possessionSeconds + a.possessionSeconds) else 0.5
    fun pct(done: Int, all: Int) = if (all == 0) "–" else "${done * 100 / all}%"
    val rows = listOf(
        Triple("Posiadanie piłki", "${(poss * 100).toInt()}%", "${100 - (poss * 100).toInt()}%"),
        Triple("Strzały (celne)", "${h.shots} (${h.shotsOnTarget})", "${a.shots} (${a.shotsOnTarget})"),
        Triple("Oczekiwane gole (xG)", "%.2f".format(h.xg), "%.2f".format(a.xg)),
        Triple("Podania (celne)", "${h.passes} (${pct(h.passesCompleted, h.passes)})", "${a.passes} (${pct(a.passesCompleted, a.passes)})"),
        Triple("Odbiory", "${h.tacklesWon}", "${a.tacklesWon}"),
        Triple("Rzuty rożne", "${h.corners}", "${a.corners}"),
        Triple("Faule", "${h.fouls}", "${a.fouls}"),
        Triple("Spalone", "${h.offsides}", "${a.offsides}"),
        Triple("Kartki (ż/cz)", "${h.yellowCards}/${h.redCards}", "${a.yellowCards}/${a.redCards}"),
        Triple("Zmiany", "${h.substitutions}", "${a.substitutions}"),
    )
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("${s.home.name} – ${s.away.name}", maxLines = 2) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                rows.forEach { (label, hv, av) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(hv, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        Text(label, Modifier.weight(2f), style = MaterialTheme.typography.bodySmall, color = Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Text(av, Modifier.weight(1f), fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClose) { Text("Zamknij") } },
    )
}

private val BANNER = setOf(EventType.GOAL, EventType.RED_CARD, EventType.PENALTY, EventType.HALF_TIME, EventType.INJURY)

@Composable
private fun SubstitutionDialog(c: GameController, s: LiveSession, onClose: () -> Unit) {
    DialogGuard(c)
    var out by remember { mutableIntStateOf(-1) }
    val base = if (s.userTeam == 0) 0 else 11
    val onPitch = s.slots.subList(base, base + 11).filter { it.active }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (out < 0) "Kto schodzi?" else "Kto wchodzi?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (out < 0) onPitch.forEach { p ->
                    TextButton({ out = p.playerId }) { Text("${p.number}. ${p.name} · kondycja ${percent(p.condition)}", color = if (p.condition < 0.7) Bad else Color.Unspecified) }
                } else s.bench.forEach { p ->
                    TextButton({
                        s.substitute(out, p.id) { ok -> c.toast(if (ok) "Zmiana przy najbliższej przerwie w grze: ${p.shortName}" else "Zmiana niemożliwa (limit zmian lub okienek).") }
                        onClose()
                    }) { Text("${s.number(p.id)}. ${p.name} (${p.mainPosition.label}, ${p.ca})") }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClose) { Text("Anuluj") } },
    )
}

/** Drugi kolor drużyny gości, gdy koszulki są zbyt podobne. */
private fun contrasting(home: Color, away: Color): Color {
    val d = abs(home.red - away.red) + abs(home.green - away.green) + abs(home.blue - away.blue)
    if (d > 0.6f) return away
    val lum = 0.3f * home.red + 0.59f * home.green + 0.11f * home.blue
    return if (lum > 0.5f) Color(0xFF1A237E) else Color(0xFFF5F5F5)
}


/** Przybliżenie w powtórce gola: płynny najazd na piłkę (×1,9) w fazie zwolnionego tempa. */
private fun DrawScope.drawPitchAndPlayers(s: LiveSession, homeColor: Color, awayColor: Color, tm: TextMeasurer) {
    val target = if (s.replayZoom) 1.9f else 1f
    s.zoomLevel += (target - s.zoomLevel) * 0.08f
    if (abs(s.zoomLevel - target) < 0.005f) s.zoomLevel = target
    val z = s.zoomLevel
    val cur = s.current
    if (z <= 1.001f || cur == null) { drawPitchCore(s, homeColor, awayColor, tm); return }
    val vertical = size.height > size.width
    val lenPx = if (vertical) size.height else size.width
    val widPx = if (vertical) size.width else size.height
    val scale = min(lenPx / (L + 2 * MARGIN), widPx / (W + 2 * MARGIN))
    val offL = (lenPx - L * scale) / 2
    val offW = (widPx - W * scale) / 2
    val ball = if (vertical) Offset(offW + cur.by * scale, offL + (L - cur.bx) * scale) else Offset(offL + cur.bx * scale, offW + cur.by * scale)
    // Piłka przesuwa się ku środkowi ekranu proporcjonalnie do przybliżenia.
    val t = (z - 1f) / 0.9f
    val shift = (center - ball) * t
    clipRect {
        withTransform({ translate(shift.x, shift.y); scale(z, z, pivot = ball) }) { drawPitchCore(s, homeColor, awayColor, tm) }
    }
}

private fun DrawScope.drawPitchCore(s: LiveSession, homeColor: Color, awayColor: Color, tm: TextMeasurer) {
    val vertical = size.height > size.width
    val lenPx = if (vertical) size.height else size.width
    val widPx = if (vertical) size.width else size.height
    val scale = min(lenPx / (L + 2 * MARGIN), widPx / (W + 2 * MARGIN))
    val offL = (lenPx - L * scale) / 2
    val offW = (widPx - W * scale) / 2
    // Współrzędne boiska (x wzdłuż, y wszerz) -> ekran. W pionie gospodarze atakują w górę.
    fun pt(x: Float, y: Float): Offset =
        if (vertical) Offset(offW + y * scale, offL + (L - x) * scale) else Offset(offL + x * scale, offW + y * scale)

    // Murawa w pasy.
    val stripes = 12
    for (i in 0 until stripes) {
        val a = pt(L * i / stripes, 0f); val b = pt(L * (i + 1) / stripes, W)
        drawRect(if (i % 2 == 0) Pitch else PitchDark, topLeft = Offset(min(a.x, b.x), min(a.y, b.y)), size = Size(abs(b.x - a.x), abs(b.y - a.y)))
    }
    val line = Color(0xCCFFFFFF)
    val sw = max(1.5f, 0.12f * scale)
    fun rect(x1: Float, y1: Float, x2: Float, y2: Float) {
        val a = pt(x1, y1); val b = pt(x2, y2)
        drawRect(line, Offset(min(a.x, b.x), min(a.y, b.y)), Size(abs(b.x - a.x), abs(b.y - a.y)), style = Stroke(sw))
    }
    rect(0f, 0f, L, W)
    drawLine(line, pt(L / 2, 0f), pt(L / 2, W), sw)
    drawCircle(line, 9.15f * scale, pt(L / 2, W / 2), style = Stroke(sw))
    drawCircle(line, 0.3f * scale + 1f, pt(L / 2, W / 2))
    for (end in listOf(0f, L)) {
        val dir = if (end == 0f) 1f else -1f
        rect(end, W / 2 - 20.16f, end + dir * 16.5f, W / 2 + 20.16f)
        rect(end, W / 2 - 9.16f, end + dir * 5.5f, W / 2 + 9.16f)
        drawCircle(line, 0.3f * scale + 1f, pt(end + dir * 11f, W / 2))
        // Bramka.
        val g1 = pt(end, W / 2 - 3.66f); val g2 = pt(end - dir * 1.5f, W / 2 + 3.66f)
        drawRect(Color.White, Offset(min(g1.x, g2.x), min(g1.y, g2.y)), Size(abs(g2.x - g1.x), abs(g2.y - g1.y)), style = Stroke(sw * 1.6f))
    }

    val prev = s.previous
    val cur = s.current ?: return
    val now = System.nanoTime()
    val alpha = if (prev == null) 1f else {
        val interval = max(1_000_000L, cur.nanos - prev.nanos)
        ((now - cur.nanos).toFloat() / interval).coerceIn(0f, 1f)
    }
    fun lerp(a: Float, b: Float) = a + (b - a) * alpha
    val slots = s.replaySlots ?: s.slots
    val radius = max(1.15f * scale, 7.dp.toPx())
    // Numery na koszulkach: TextMeasurer działa tak samo na Androidzie i na komputerze.
    val numberSize = (radius * 1.1f / density).sp
    for (i in 0 until 22) {
        val info = slots.getOrNull(i) ?: continue
        if (!info.active) continue
        val x = if (prev != null) lerp(prev.xs[i], cur.xs[i]) else cur.xs[i]
        val y = if (prev != null) lerp(prev.ys[i], cur.ys[i]) else cur.ys[i]
        val home = i < 11
        val keeper = i == 0 || i == 11
        val color = when {
            keeper && home -> Color(0xFFFFEB3B)
            keeper -> Color(0xFFFF9800)
            home -> homeColor
            else -> awayColor
        }
        val p = pt(x, y)
        drawCircle(Color(0x66000000), radius, p + Offset(radius * 0.15f, radius * 0.2f))
        drawCircle(color, radius, p)
        drawCircle(if (i == cur.owner) Gold else Color(0x99000000), radius, p, style = Stroke(if (i == cur.owner) radius * 0.28f else radius * 0.12f))
        val lum = 0.3f * color.red + 0.59f * color.green + 0.11f * color.blue
        val layout = tm.measure("${info.number}", TextStyle(fontSize = numberSize, fontWeight = FontWeight.Bold, color = if (lum > 0.55f) Color.Black else Color.White))
        drawText(layout, topLeft = Offset(p.x - layout.size.width / 2f, p.y - layout.size.height / 2f))
    }
    // Piłka: cień na murawie, piłka uniesiona o wysokość lotu i większa w powietrzu.
    val bx = if (prev != null) lerp(prev.bx, cur.bx) else cur.bx
    val by = if (prev != null) lerp(prev.by, cur.by) else cur.by
    val bz = if (prev != null) lerp(prev.bz, cur.bz) else cur.bz
    val ground = pt(bx, by)
    val br = max(0.6f * scale, 5.dp.toPx()) * (1f + min(bz, 12f) * 0.06f)
    drawCircle(Color(0x88000000), br * 0.9f, ground)
    val lift = bz * scale * 0.45f
    val ball = if (vertical) ground + Offset(lift * 0.4f, -lift) else ground + Offset(lift * 0.3f, -lift)
    // Wyraźny obrys i łata w środku: piłka nie zlewa się z białymi koszulkami.
    drawCircle(Color.Black, br * 1.25f, ball)
    drawCircle(Color.White, br, ball)
    drawCircle(Color(0xFF111111), br * 0.38f, ball)
}
