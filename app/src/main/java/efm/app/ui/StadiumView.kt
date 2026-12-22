package efm.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import efm.model.Club
import efm.model.SeatType
import efm.model.Stand
import efm.model.StandSide
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/*
 * Widok stadionu 2,5D (rzut dimetryczny, rysowany w Canvas). Każdy sektor to bryła trybuny: głębokość i wysokość
 * rosną z liczbą modułów, kolor oznacza typ miejsc, zadaszone mają dach, budowane są w żółto-czarne pasy.
 * Dotknięcie sektora otwiera okno budowy; przerywany obrys to miejsce na następny sektor.
 */

private const val L = 105f
private const val W = 68f
private const val MARGIN = 7f
private const val SLOTS = Stand.MAX_SECTORS

fun seatColor(t: SeatType): Color = when (t) {
    SeatType.STANDING -> Color(0xFF8D8F86)
    SeatType.BENCH -> Color(0xFFB07A45)
    SeatType.SEAT -> Color(0xFF3F7FD0)
    SeatType.COVERED -> Color(0xFF2E5FA8)
    SeatType.VIP -> Color(0xFF8E5BC8) // fiolet: wyraźnie inny niż żółty „w budowie”
    SeatType.AWAY -> Color(0xFFC0473F)
}

private class Frame3(val ox: Float, val oy: Float, val ax: Float, val ay: Float, val nx: Float, val ny: Float, val length: Float, val near: Boolean)

private fun frameOf(side: StandSide) = when (side) {
    StandSide.NORTH -> Frame3(0f, -MARGIN, 1f, 0f, 0f, -1f, L, false)
    StandSide.WEST -> Frame3(-MARGIN, 0f, 0f, 1f, -1f, 0f, W, false)
    StandSide.SOUTH -> Frame3(0f, W + MARGIN, 1f, 0f, 0f, 1f, L, true)
    StandSide.EAST -> Frame3(L + MARGIN, 0f, 0f, 1f, 1f, 0f, W, true)
}

private fun depthOf(modules: Int) = 5f + modules * 2.2f
private fun heightOf(modules: Int) = 1.2f + depthOf(modules) * 0.42f

/** Obszar dotyku: wielokąt na ekranie → (trybuna, indeks sektora). */
private class Hit(val poly: List<Offset>, val side: StandSide, val index: Int)

private class Projector(size: androidx.compose.ui.geometry.Size) {
    private val ext = depthOf(12) + 4f
    private fun rawX(x: Float, y: Float) = (x - y) * 0.87f
    private fun rawY(x: Float, y: Float, z: Float) = (x + y) * 0.5f - z
    private val minX = rawX(-MARGIN - ext, W + MARGIN + ext)
    private val maxX = rawX(L + MARGIN + ext, -MARGIN - ext)
    private val minY = rawY(-MARGIN - ext, -MARGIN - ext, 30f)
    private val maxY = rawY(L + MARGIN + ext, W + MARGIN + ext, 0f)
    private val s = min(size.width / (maxX - minX), size.height / (maxY - minY))
    private val dx = (size.width - (maxX - minX) * s) / 2 - minX * s
    private val dy = (size.height - (maxY - minY) * s) / 2 - minY * s
    fun p(x: Float, y: Float, z: Float = 0f) = Offset(rawX(x, y) * s + dx, rawY(x, y, z) * s + dy)
}

private fun poly(pts: List<Offset>) = Path().apply { pts.forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }; close() }

private fun inside(pt: Offset, poly: List<Offset>): Boolean {
    var c = false
    var j = poly.size - 1
    for (i in poly.indices) {
        val a = poly[i]; val b = poly[j]
        if ((a.y > pt.y) != (b.y > pt.y) && pt.x < (b.x - a.x) * (pt.y - a.y) / (b.y - a.y) + a.x) c = !c
        j = i
    }
    return c
}

@Composable
fun StadiumView(club: Club, version: Int, modifier: Modifier = Modifier, onSector: (Stand, Int) -> Unit) {
    val st = club.stadium
    val hits = remember { ArrayList<Hit>() }
    Column(modifier) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1.55f)
                .background(Color(0xFF0E1712), MaterialTheme.shapes.medium)
                .pointerInput(club.id, version) {
                    detectTapGestures { pt ->
                        // Ostatnio narysowane leżą najbliżej widza: sprawdzamy od końca.
                        hits.lastOrNull { inside(pt, it.poly) }?.let { h -> onSector(st.stands.first { it.side == h.side }, h.index) }
                    }
                },
        ) {
            Canvas(Modifier.matchParentSize()) {
                version // przerysowanie po zmianie
                hits.clear()
                val pr = Projector(size)
                drawGround(pr)
                val order = listOf(StandSide.NORTH, StandSide.WEST)
                order.forEach { drawStand(pr, st.stands.first { s -> s.side == it }, !st.municipal, hits) }
                drawPitch(pr)
                listOf(StandSide.SOUTH, StandSide.EAST).forEach { drawStand(pr, st.stands.first { s -> s.side == it }, !st.municipal, hits) }
                if (st.lights > 0) drawLights(pr, st.lights)
                if (st.screen > 0) drawScreen(pr, st.screen)
            }
        }
        Spacer(Modifier.size(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SeatType.entries.forEach { t ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(seatColor(t)))
                    Spacer(Modifier.width(4.dp))
                    Text(t.label, style = MaterialTheme.typography.labelSmall, color = Muted)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(Color(0xFFE6B800)))
                Spacer(Modifier.width(4.dp))
                Text("w budowie", style = MaterialTheme.typography.labelSmall, color = Muted)
            }
        }
        Text("Dotknij sektora, żeby go przebudować" + if (!st.municipal) ", albo obrysu, żeby dobudować nowy." else ".",
            style = MaterialTheme.typography.labelSmall, color = Muted)
    }
}

private fun DrawScope.drawGround(pr: Projector) {
    val e = MARGIN + depthOf(12) + 2f
    drawPath(poly(listOf(pr.p(-e, -e), pr.p(L + e, -e), pr.p(L + e, W + e), pr.p(-e, W + e))), Color(0xFF1C2A20))
}

private fun DrawScope.drawPitch(pr: Projector) {
    val m = 3f
    drawPath(poly(listOf(pr.p(-m, -m), pr.p(L + m, -m), pr.p(L + m, W + m), pr.p(-m, W + m))), Color(0xFF2F7A3A))
    for (i in 0 until 10) if (i % 2 == 0) {
        val x0 = L * i / 10f; val x1 = L * (i + 1) / 10f
        drawPath(poly(listOf(pr.p(x0, 0f), pr.p(x1, 0f), pr.p(x1, W), pr.p(x0, W))), Color(0xFF358742))
    }
    val line = Color.White.copy(alpha = 0.85f)
    val sw = 1.3f
    fun seg(a: Offset, b: Offset) = drawLine(line, a, b, sw)
    fun rect(x0: Float, y0: Float, x1: Float, y1: Float) = drawPath(poly(listOf(pr.p(x0, y0), pr.p(x1, y0), pr.p(x1, y1), pr.p(x0, y1))), line, style = Stroke(sw))
    rect(0f, 0f, L, W)
    seg(pr.p(L / 2, 0f), pr.p(L / 2, W))
    rect(0f, W / 2 - 20.16f, 16.5f, W / 2 + 20.16f)
    rect(L - 16.5f, W / 2 - 20.16f, L, W / 2 + 20.16f)
    rect(0f, W / 2 - 9.16f, 5.5f, W / 2 + 9.16f)
    rect(L - 5.5f, W / 2 - 9.16f, L, W / 2 + 9.16f)
    val circle = (0..32).map { i -> val a = i * 2 * PI / 32; pr.p(L / 2 + 9.15f * cos(a).toFloat(), W / 2 + 9.15f * sin(a).toFloat()) }
    drawPath(Path().apply { circle.forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) } }, line, style = Stroke(sw))
    // Bramki
    for (gx in listOf(0f, L)) {
        val a = pr.p(gx, W / 2 - 3.66f); val b = pr.p(gx, W / 2 + 3.66f)
        val a2 = pr.p(gx, W / 2 - 3.66f, 2.44f); val b2 = pr.p(gx, W / 2 + 3.66f, 2.44f)
        drawLine(Color.White, a, a2, 2f); drawLine(Color.White, b, b2, 2f); drawLine(Color.White, a2, b2, 2f)
    }
}

private fun DrawScope.drawStand(pr: Projector, stand: Stand, canBuild: Boolean, hits: MutableList<Hit>) {
    val f = frameOf(stand.side)
    val n = stand.sectors.size
    val placeholder = canBuild && n < SLOTS
    val shown = if (placeholder) n + 1 else n
    // Sektory dzielą całą długość trybuny; miejsce na nowy sektor jest o połowę węższe.
    val units = n + if (placeholder) 0.5f else 0f
    val unit = if (units > 0f) f.length / units else f.length
    fun startOf(i: Int) = i * unit
    fun endOf(i: Int) = if (i < n) (i + 1) * unit else f.length
    fun pt(t: Float, u: Float, z: Float) = pr.p(f.ox + f.ax * t + f.nx * u, f.oy + f.ay * t + f.ny * u, z)
    // Kolejność rysowania: od dalszych do bliższych (rosnące x + y).
    val indices = (0 until shown).toList().let { l -> if (f.ax + f.ay > 0) l else l.reversed() }
    for (i in indices) {
        val t0 = startOf(i) + 0.5f
        val t1 = endOf(i) - 0.5f
        val sector = stand.sectors.getOrNull(i)
        if (sector == null) {
            val d = depthOf(2)
            val ground = listOf(pt(t0, 0f, 0f), pt(t1, 0f, 0f), pt(t1, d, 0f), pt(t0, d, 0f))
            drawPath(poly(ground), Color.White.copy(alpha = 0.55f), style = Stroke(1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))))
            val c = Offset(ground.map { it.x }.average().toFloat(), ground.map { it.y }.average().toFloat())
            drawLine(Color.White.copy(alpha = 0.7f), c - Offset(7f, 0f), c + Offset(7f, 0f), 2f)
            drawLine(Color.White.copy(alpha = 0.7f), c - Offset(0f, 7f), c + Offset(0f, 7f), 2f)
            hits += Hit(ground, stand.side, i)
            continue
        }
        val d = depthOf(sector.modules); val h = heightOf(sector.modules); val z0 = 0.8f
        val base = if (sector.closed) Color(0xFFE6B800) else seatColor(sector.type)
        val top = listOf(pt(t0, 0f, z0), pt(t1, 0f, z0), pt(t1, d, h), pt(t0, d, h))
        val back = listOf(pt(t0, d, 0f), pt(t1, d, 0f), pt(t1, d, h), pt(t0, d, h))
        val sideA = listOf(pt(t0, 0f, 0f), pt(t0, 0f, z0), pt(t0, d, h), pt(t0, d, 0f))
        val sideB = listOf(pt(t1, 0f, 0f), pt(t1, 0f, z0), pt(t1, d, h), pt(t1, d, 0f))
        val wall = Color(0xFF59605A)
        if (!f.near) drawPath(poly(back), lerp(wall, Color.Black, 0.35f))
        drawPath(poly(sideA), lerp(wall, Color.Black, 0.2f))
        drawPath(poly(sideB), lerp(wall, Color.Black, 0.2f))
        drawPath(poly(top), base)
        // Rzędy siedzisk
        val rows = 3 + sector.modules
        for (r in 1 until rows) {
            val u = d * r / rows; val z = z0 + (h - z0) * r / rows
            drawLine(lerp(base, Color.Black, 0.28f), pt(t0, u, z), pt(t1, u, z), 1f)
        }
        if (sector.closed) {
            // Pasy budowy
            for (k in 0..6) {
                val a = t0 + (t1 - t0) * k / 6f
                drawLine(Color.Black.copy(alpha = 0.55f), pt(a, 0f, z0), pt(min(t1, a + (t1 - t0) / 6f), d, h), 2f)
            }
        }
        if (f.near) drawPath(poly(back), lerp(wall, Color.Black, 0.1f))
        if (!sector.closed && (sector.type == SeatType.COVERED || sector.type == SeatType.VIP)) {
            val rz = h + 3.2f
            val roof = listOf(pt(t0, d * 0.25f, rz - 0.8f), pt(t1, d * 0.25f, rz - 0.8f), pt(t1, d + 0.5f, rz), pt(t0, d + 0.5f, rz))
            drawPath(poly(roof), Color(0xFFCFD6D2).copy(alpha = if (f.near) 0.45f else 0.8f))
            drawPath(poly(roof), Color(0xFF8E9993), style = Stroke(1f))
        }
        drawPath(poly(top), Color.Black.copy(alpha = 0.35f), style = Stroke(1f))
        hits += Hit(top, stand.side, i)
    }
}

private fun DrawScope.drawLights(pr: Projector, level: Int) {
    val e = MARGIN + 3f
    val height = 18f + level * 6f
    for ((x, y) in listOf(-e to -e, L + e to -e, -e to W + e, L + e to W + e)) {
        val foot = pr.p(x, y); val head = pr.p(x, y, height)
        drawLine(Color(0xFFB8BEB9), foot, head, 2.2f)
        drawRect(Color(0xFFFFF4C2), head - Offset(5f, 4f), androidx.compose.ui.geometry.Size(10f, 6f))
    }
}

private fun DrawScope.drawScreen(pr: Projector, level: Int) {
    // Telebim w narożniku północno-zachodnim, ustawiony skośnie do boiska (nie zasłania trybun).
    val w = 7f + level * 3f
    val e = MARGIN + 2f
    val a = Offset(-e - w * 0.35f, -e + w * 0.35f); val b = Offset(-e + w * 0.35f, -e - w * 0.35f)
    val z0 = 7f; val z1 = z0 + w * 0.5f
    val pts = listOf(pr.p(a.x, a.y, z0), pr.p(b.x, b.y, z0), pr.p(b.x, b.y, z1), pr.p(a.x, a.y, z1))
    drawLine(Color(0xFF6B716D), pr.p(-e, -e), pr.p(-e, -e, z0), 2.5f)
    drawPath(poly(pts), Color(0xFF111111))
    drawPath(poly(pts), Color(0xFF64B5F6).copy(alpha = 0.6f), style = Stroke(1.5f))
}
