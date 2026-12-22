package efm.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import efm.app.GameController
import efm.model.Club
import efm.season.Game
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * Herby klubów (inspiracja: kreatory herbów z gier przeglądarkowych): kształt tarczy, podział pola, dwa kolory
 * klubu, kolor obramowania, godło i litery na wstędze. Domyślny herb wynika z nazwy i barw klubu (zawsze ten sam
 * dla danego klubu, bez zmian w zapisie); gracz może przerobić herb swojego klubu w zakładce Klub → Herb.
 */

enum class CrestShape(val label: String) { SHIELD("Tarcza"), ROUND("Koło"), POINTED("Ostra tarcza"), SQUARE("Kwadrat"), OVAL("Owal"), BADGE("Odznaka") }
enum class CrestPattern(val label: String) {
    PLAIN("Jednolite"), STRIPES("Pasy pionowe"), HALVES("Pół na pół"), HALVES_H("Góra–dół"), DIAGONAL("Skos"),
    SASH("Szarfa"), QUARTERS("Ćwiartki"), CHEVRON("Krokiew"), CROSS("Krzyż"), HOOPS("Pasy poziome"),
}
enum class CrestSymbol(val label: String) { NONE("Brak"), STAR("Gwiazda"), STARS("Trzy gwiazdy"), BALL("Piłka"), CROWN("Korona"), BOLT("Błyskawica"), TOWER("Baszta") }

data class CrestSpec(
    val shape: CrestShape,
    val pattern: CrestPattern,
    val c1: Long,
    val c2: Long,
    val accent: Long,
    val symbol: CrestSymbol,
    val text: String,
) {
    fun encode(): String = listOf(shape.name, pattern.name, c1.toString(16), c2.toString(16), accent.toString(16), symbol.name, text).joinToString("|")

    companion object {
        fun decode(s: String): CrestSpec? = runCatching {
            val p = s.split("|")
            CrestSpec(CrestShape.valueOf(p[0]), CrestPattern.valueOf(p[1]), p[2].toLong(16), p[3].toLong(16), p[4].toLong(16), CrestSymbol.valueOf(p[5]), p.getOrElse(6) { "" })
        }.getOrNull()

        /** Domyślny herb klubu: deterministyczny z nazwy, w barwach klubu. */
        fun default(club: Club): CrestSpec {
            val h = club.name.fold(17L) { a, ch -> a * 31 + ch.code }.let { if (it < 0) -it else it }
            val c1 = GameController.parseColor(club.primaryColor, 0xFFB71C1CL)
            var c2 = GameController.parseColor(club.secondaryColor, 0xFFFFFFFFL)
            if (c1 == c2) c2 = if (Color(c1).luminance() > 0.5f) 0xFF111111L else 0xFFFFFFFFL
            val accents = longArrayOf(0xFFE8C547L, 0xFF111111L, 0xFFFFFFFFL, 0xFF1B2A20L)
            val letters = club.shortName.take(3).uppercase()
            return CrestSpec(
                CrestShape.entries[(h % CrestShape.entries.size).toInt()],
                CrestPattern.entries[((h / 7) % CrestPattern.entries.size).toInt()],
                c1, c2,
                accents[((h / 61) % accents.size).toInt()],
                CrestSymbol.entries[((h / 389) % CrestSymbol.entries.size).toInt()],
                letters,
            )
        }

        val PALETTE = longArrayOf(
            0xFFB71C1C, 0xFFE53935, 0xFFFF7043, 0xFFFDD835, 0xFFE8C547, 0xFF2E7D32, 0xFF66BB6A, 0xFF00897B,
            0xFF1565C0, 0xFF42A5F5, 0xFF0D1B4C, 0xFF6A1B9A, 0xFF8D6E63, 0xFF757575, 0xFF111111, 0xFFFFFFFF,
        )
    }
}

/** Herb klubu z uwzględnieniem herbu zmienionego przez gracza. */
fun crestFor(g: Game?, club: Club): CrestSpec =
    g?.crestOverrides?.get(club.id)?.let { CrestSpec.decode(it) } ?: CrestSpec.default(club)

/** Licznik zmian herbów: odczyt w [ClubCrest] sprawia, że wszystkie herby odświeżają się po zapisie w edytorze. */
private val crestRevision = androidx.compose.runtime.mutableIntStateOf(0)

private fun saveCrest(g: Game, clubId: Int, code: String?) {
    g.setCrest(clubId, code)
    crestRevision.intValue++
}

@Composable
fun ClubCrest(g: Game?, club: Club, size: Dp = 24.dp, modifier: Modifier = Modifier) {
    val rev = crestRevision.intValue
    CrestView(remember(club.id, rev, g) { crestFor(g, club) }, size, modifier)
}

@Composable
fun CrestView(spec: CrestSpec, size: Dp, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier.size(size, size * 1.12f)) {
        val outline = shapePath(spec.shape, this.size)
        val c1 = Color(spec.c1); val c2 = Color(spec.c2); val accent = Color(spec.accent)
        clipPath(outline) {
            drawRect(c1)
            drawPattern(spec.pattern, c1, c2)
        }
        val stroke = this.size.minDimension * 0.07f
        drawPath(outline, accent, style = Stroke(stroke))
        drawSymbol(spec.symbol, if (spec.text.isEmpty()) Offset(this.size.width / 2, this.size.height * 0.48f) else Offset(this.size.width / 2, this.size.height * 0.3f),
            this.size.minDimension * (if (spec.text.isEmpty()) 0.42f else 0.3f), accent)
        if (spec.text.isNotEmpty() && size >= 20.dp) {
            // Wstęga z literami w dolnej części.
            val bandH = this.size.height * 0.2f
            val top = this.size.height * 0.52f
            drawRect(accent, Offset(this.size.width * 0.08f, top), Size(this.size.width * 0.84f, bandH))
            val textColor = if (accent.luminance() > 0.5f) Color(0xFF111111) else Color.White
            val fontPx = bandH * 0.78f
            val layout = measurer.measure(spec.text, TextStyle(color = textColor, fontSize = (fontPx / density).sp, fontWeight = FontWeight.Black, letterSpacing = 0.5.sp))
            drawText(layout, topLeft = Offset((this.size.width - layout.size.width) / 2f, top + (bandH - layout.size.height) / 2f))
        }
    }
}

private fun shapePath(shape: CrestShape, s: Size): Path = Path().apply {
    val w = s.width; val h = s.height
    val m = s.minDimension * 0.05f
    when (shape) {
        CrestShape.SHIELD -> {
            moveTo(m, m); lineTo(w - m, m); lineTo(w - m, h * 0.55f)
            quadraticTo(w - m, h * 0.85f, w / 2, h - m); quadraticTo(m, h * 0.85f, m, h * 0.55f); close()
        }
        CrestShape.POINTED -> {
            moveTo(m, m); quadraticTo(w / 2, m + h * 0.08f, w - m, m); lineTo(w - m, h * 0.45f)
            lineTo(w / 2, h - m); lineTo(m, h * 0.45f); close()
        }
        CrestShape.ROUND -> addOval(Rect(m, (h - (w - 2 * m)) / 2, w - m, (h + (w - 2 * m)) / 2))
        CrestShape.OVAL -> addOval(Rect(m, m, w - m, h - m))
        CrestShape.SQUARE -> addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(m, m + h * 0.05f, w - m, h - m - h * 0.05f), androidx.compose.ui.geometry.CornerRadius(w * 0.16f)))
        CrestShape.BADGE -> {
            moveTo(w / 2, m); lineTo(w - m, h * 0.2f); lineTo(w - m, h * 0.62f)
            lineTo(w / 2, h - m); lineTo(m, h * 0.62f); lineTo(m, h * 0.2f); close()
        }
    }
}

private fun DrawScope.drawPattern(p: CrestPattern, c1: Color, c2: Color) {
    val w = size.width; val h = size.height
    when (p) {
        CrestPattern.PLAIN -> Unit
        CrestPattern.STRIPES -> for (i in 0 until 5) if (i % 2 == 1) drawRect(c2, Offset(w * i / 5f, 0f), Size(w / 5f, h))
        CrestPattern.HALVES -> drawRect(c2, Offset(w / 2, 0f), Size(w / 2, h))
        CrestPattern.HALVES_H -> drawRect(c2, Offset(0f, h / 2), Size(w, h / 2))
        CrestPattern.DIAGONAL -> drawPath(Path().apply { moveTo(w, 0f); lineTo(w, h); lineTo(0f, h); close() }, c2)
        CrestPattern.SASH -> rotate(-35f) { drawRect(c2, Offset(-w, h / 2 - h * 0.11f), Size(w * 3, h * 0.22f)) }
        CrestPattern.QUARTERS -> { drawRect(c2, Offset(w / 2, 0f), Size(w / 2, h / 2)); drawRect(c2, Offset(0f, h / 2), Size(w / 2, h / 2)) }
        CrestPattern.CHEVRON -> drawPath(Path().apply {
            moveTo(0f, h * 0.55f); lineTo(w / 2, h * 0.28f); lineTo(w, h * 0.55f); lineTo(w, h * 0.75f); lineTo(w / 2, h * 0.48f); lineTo(0f, h * 0.75f); close()
        }, c2)
        CrestPattern.CROSS -> { drawRect(c2, Offset(w * 0.4f, 0f), Size(w * 0.2f, h)); drawRect(c2, Offset(0f, h * 0.36f), Size(w, h * 0.18f)) }
        CrestPattern.HOOPS -> for (i in 0 until 6) if (i % 2 == 1) drawRect(c2, Offset(0f, h * i / 6f), Size(w, h / 6f))
    }
}

private fun star(c: Offset, r: Float): Path = Path().apply {
    for (i in 0 until 10) {
        val rr = if (i % 2 == 0) r else r * 0.45f
        val a = -PI / 2 + i * PI / 5
        val x = c.x + (rr * cos(a)).toFloat(); val y = c.y + (rr * sin(a)).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private fun DrawScope.drawSymbol(s: CrestSymbol, c: Offset, r: Float, color: Color) {
    val dark = Color(0xFF111111)
    val edge = Stroke(r * 0.08f)
    when (s) {
        CrestSymbol.NONE -> Unit
        CrestSymbol.STAR -> { val p = star(c, r * 0.5f); drawPath(p, color); drawPath(p, dark.copy(alpha = 0.5f), style = edge) }
        CrestSymbol.STARS -> for (dx in listOf(-0.42f, 0f, 0.42f)) {
            val p = star(Offset(c.x + dx * r, c.y + if (dx == 0f) -r * 0.08f else r * 0.04f), r * 0.2f); drawPath(p, color); drawPath(p, dark.copy(alpha = 0.5f), style = Stroke(r * 0.04f))
        }
        CrestSymbol.BALL -> {
            drawCircle(Color.White, r * 0.42f, c); drawCircle(dark, r * 0.42f, c, style = edge)
            drawPath(Path().apply {
                for (i in 0 until 5) { val a = -PI / 2 + i * 2 * PI / 5; val x = c.x + (r * 0.16f * cos(a)).toFloat(); val y = c.y + (r * 0.16f * sin(a)).toFloat(); if (i == 0) moveTo(x, y) else lineTo(x, y) }
                close()
            }, dark)
        }
        CrestSymbol.CROWN -> {
            val w = r * 0.9f; val h = r * 0.6f; val x0 = c.x - w / 2; val y0 = c.y - h / 2
            val p = Path().apply {
                moveTo(x0, y0 + h); lineTo(x0, y0 + h * 0.25f); lineTo(x0 + w * 0.25f, y0 + h * 0.6f); lineTo(x0 + w / 2, y0)
                lineTo(x0 + w * 0.75f, y0 + h * 0.6f); lineTo(x0 + w, y0 + h * 0.25f); lineTo(x0 + w, y0 + h); close()
            }
            drawPath(p, color); drawPath(p, dark.copy(alpha = 0.5f), style = edge)
        }
        CrestSymbol.BOLT -> {
            val p = Path().apply {
                moveTo(c.x + r * 0.12f, c.y - r * 0.5f); lineTo(c.x - r * 0.25f, c.y + r * 0.06f); lineTo(c.x, c.y + r * 0.06f)
                lineTo(c.x - r * 0.12f, c.y + r * 0.5f); lineTo(c.x + r * 0.25f, c.y - r * 0.08f); lineTo(c.x, c.y - r * 0.08f); close()
            }
            drawPath(p, color); drawPath(p, dark.copy(alpha = 0.5f), style = edge)
        }
        CrestSymbol.TOWER -> {
            val w = r * 0.62f; val h = r * 0.8f; val x0 = c.x - w / 2; val y0 = c.y - h / 2; val t = w / 5
            val p = Path().apply {
                moveTo(x0, y0 + h); lineTo(x0, y0)
                for (i in 0 until 5) { val x = x0 + i * t; if (i % 2 == 0) { lineTo(x + t, y0) } else { lineTo(x, y0 + t); lineTo(x + t, y0 + t); lineTo(x + t, y0) } }
                lineTo(x0 + w, y0 + h); close()
            }
            drawPath(p, color); drawPath(p, dark.copy(alpha = 0.5f), style = edge)
            drawRect(dark.copy(alpha = 0.7f), Offset(c.x - w * 0.14f, y0 + h * 0.6f), Size(w * 0.28f, h * 0.4f))
        }
    }
}

/** Edytor herbu własnego klubu: kształt, podział, kolory, godło, litery. */
@Composable
fun CrestEditor(c: GameController, g: Game, club: Club) {
    @Suppress("UNUSED_VARIABLE") val ver = c.ver
    var spec by rememberSaveable(club.id, stateSaver = Saver<CrestSpec, String>({ it.encode() }, { CrestSpec.decode(it) })) {
        mutableStateOf(crestFor(g, club))
    }
    val saved = crestFor(g, club)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            CrestView(spec, 110.dp)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(club.name, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CrestView(spec, 40.dp); CrestView(spec, 24.dp); CrestView(spec, 16.dp)
                }
                Button({ saveCrest(g, club.id, spec.encode()); c.changed(); c.toast("Herb zapisany.") }, enabled = spec != saved) { Text("Zapisz herb") }
                TextButton({ spec = CrestSpec.default(club); saveCrest(g, club.id, null); c.changed() }) { Text("Przywróć domyślny") }
            }
        }
        SectionCard("Kształt") { ChipRow(CrestShape.entries, spec.shape, { it.label }) { spec = spec.copy(shape = it) } }
        SectionCard("Podział pola") { ChipRow(CrestPattern.entries, spec.pattern, { it.label }) { spec = spec.copy(pattern = it) } }
        SectionCard("Kolor 1") { ColorPicker(spec.c1) { spec = spec.copy(c1 = it) } }
        SectionCard("Kolor 2") { ColorPicker(spec.c2) { spec = spec.copy(c2 = it) } }
        SectionCard("Obramowanie, godło i wstęga") { ColorPicker(spec.accent) { spec = spec.copy(accent = it) } }
        SectionCard("Godło") { ChipRow(CrestSymbol.entries, spec.symbol, { it.label }) { spec = spec.copy(symbol = it) } }
        SectionCard("Litery na wstędze (0–4)") {
            OutlinedTextField(spec.text, { t -> spec = spec.copy(text = t.filter { it.isLetterOrDigit() || it == '.' }.take(4).uppercase()) },
                singleLine = true, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ColorPicker(selected: Long, onPick: (Long) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        CrestSpec.PALETTE.forEach { col ->
            Box(
                Modifier.size(30.dp)
                    .border(if (col == selected) 3.dp else 1.dp, if (col == selected) Gold else Color(0x55FFFFFF))
                    .background(Color(col))
                    .clickable { onPick(col) },
            )
        }
    }
}
