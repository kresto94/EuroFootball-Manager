package efm.app.ui

import efm.app.GameController
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Szeroki układ: orientacja pozioma albo tablet (dwa panele obok siebie, GDD: orientacja pozioma). */
@Composable
fun Adaptive(modifier: Modifier = Modifier, content: @Composable (wide: Boolean) -> Unit) {
    // Modyfikator (np. weight z kolumny rodzica) musi trafić na zewnętrzny kontener, inaczej jest ignorowany.
    BoxWithConstraints(modifier) { content(maxWidth > maxHeight && maxWidth >= 600.dp) }
}

@Composable
fun SectionCard(title: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (title != null) Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
fun KeyValue(key: String, value: String, valueColor: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(key, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = valueColor)
    }
}

/** Atrybut 1–20 w kolorze jak w FM: słaby czerwony, przeciętny jasny, dobry zielony, wybitny złoty. */
fun attrColor(v: Int): Color = when {
    v >= 16 -> Gold
    v >= 13 -> Good
    v >= 8 -> Color(0xFFE3EDE5)
    else -> Bad
}

@Composable
fun AttrBadge(v: Int, width: Dp = 30.dp) {
    Box(
        Modifier.width(width).clip(RoundedCornerShape(4.dp)).background(Color(0xFF203127)).padding(vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) { Text("$v", color = attrColor(v), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
fun ColorDot(color: Color, size: Dp = 12.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(50)).background(color))
}

@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
fun <T> ChipRow(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    // Kilka opcji (formacje, pozycje, intensywność): zawijanie, żeby na wąskim ekranie było widać wszystkie (wcześniej
    // ostatnie były ucięte). Długie listy (kraje, ligi): przewijanie w bok, żeby nie zajęły pół ekranu.
    if (options.size <= 8) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { o ->
            FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(label(o)) })
        }
    } else androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(options.size) { i ->
            val o = options[i]
            FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(label(o)) })
        }
    }
}

@Composable
fun RowScope.Cell(text: String, weight: Float, bold: Boolean = false, color: Color = Color.Unspecified, end: Boolean = false) {
    Text(
        text,
        Modifier.weight(weight),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        fontWeight = if (bold) FontWeight.Bold else null,
        color = color,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = if (end) androidx.compose.ui.text.style.TextAlign.End else null,
    )
}


/** Wywołaj na początku okna dialogowego: komunikaty z [GameController.toast] będą widoczne nad oknem. */
@Composable
fun DialogGuard(c: GameController) {
    androidx.compose.runtime.DisposableEffect(Unit) {
        c.dialogDepth++
        onDispose { c.dialogDepth-- }
    }
}
