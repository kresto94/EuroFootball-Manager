package efm.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import efm.app.GameController
import efm.app.Tips

/** Podpowiedź samouczka dla ekranu [key] (raz; „Wyłącz” chowa wszystkie). */
@Composable
fun TipCard(c: GameController, key: String) {
    var tick by remember { mutableIntStateOf(0) }
    if (tick < 0 || !c.tips.shouldShow(key)) return
    val (title, text) = Tips.TEXTS.getValue(key)
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(12.dp)) {
            Text("Podpowiedź: $title", fontWeight = FontWeight.Bold)
            Text(text, style = MaterialTheme.typography.bodySmall)
            Row {
                TextButton({ c.tips.dismiss(key); tick++ }) { Text("Rozumiem") }
                TextButton({ c.tips.disableAll(); tick++ }) { Text("Wyłącz podpowiedzi") }
            }
        }
    }
}
