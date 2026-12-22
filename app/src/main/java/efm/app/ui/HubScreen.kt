package efm.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import efm.app.GameController
import efm.season.Game

enum class Tab(val label: String, val icon: ImageVector) {
    DASH("Pulpit", Icons.Filled.Home),
    SQUAD("Kadra", Icons.Filled.Person),
    COMPETITIONS("Rozgrywki", Icons.Filled.List),
    MARKET("Rynek", Icons.Filled.Search),
    CLUB("Klub", Icons.Filled.Settings),
    CAREER("Kariera", Icons.Filled.AccountCircle),
}

@Composable
fun HubScreen(c: GameController, g: Game, version: Int) {
    // Stan Compose [GameController.ver] zmienia się razem z [version]; odczyt tutaj gwarantuje, że zakładki
    // i nagłówek (saldo) odświeżą się po każdej akcji gracza.
    val v = version + c.ver
    val employed = g.userClubId != null
    val tabs = if (employed) listOf(Tab.DASH, Tab.SQUAD, Tab.COMPETITIONS, Tab.MARKET, Tab.CLUB)
    else listOf(Tab.DASH, Tab.COMPETITIONS, Tab.CAREER)
    var tab by rememberSaveable { mutableStateOf(Tab.DASH) }
    if (tab !in tabs) tab = Tab.DASH
    val content: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            TipCard(c, tab.label)
            Box(Modifier.weight(1f)) {
            when (tab) {
                Tab.DASH -> DashboardTab(c, g, v) { tab = it }
                Tab.SQUAD -> SquadTab(c, g, v)
                Tab.COMPETITIONS -> CompetitionsTab(c, g, v)
                Tab.MARKET -> MarketTab(c, g, v)
                Tab.CLUB -> ClubTab(c, g, v)
                Tab.CAREER -> CareerTab(c, g, v)
            }
            }
        }
    }
    Adaptive { wide ->
        if (wide) {
            Row(Modifier.fillMaxSize().safeDrawingPadding()) {
                NavigationRail {
                    tabs.forEach { t -> NavigationRailItem(t == tab, { tab = t }, { Icon(t.icon, null) }, label = { Text(t.label) }) }
                }
                Column(Modifier.weight(1f)) {
                    TopBar(c, g, v)
                    content(Modifier.weight(1f))
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) { TopBar(c, g, v) }
                content(Modifier.weight(1f))
                NavigationBar {
                    tabs.forEach { t -> NavigationBarItem(t == tab, { tab = t }, { Icon(t.icon, null) }, label = { Text(t.label, maxLines = 1) }) }
                }
            }
        }
    }
}

@Composable
private fun TopBar(c: GameController, g: Game, v: Int) {
    @Suppress("UNUSED_VARIABLE") val ver = c.ver
    var menu by remember { mutableStateOf(false) }
    val club = g.userClubId?.let { g.world.club(it) }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (club != null) { ClubCrest(g, club, 32.dp); Spacer(Modifier.width(10.dp)) }
            Column(Modifier.weight(1f)) {
                Text(club?.name ?: "Bez klubu – ${g.userManager?.name ?: ""}", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    g.date.pl() + (club?.let { " · " + money(it.balance) } ?: ""),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button({ c.advance() }) {
                Icon(Icons.Filled.PlayArrow, null)
                Spacer(Modifier.width(4.dp))
                Text("Dalej")
            }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, "Menu") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Zapisz teraz") }, { menu = false; c.saveNow() })
                    DropdownMenuItem({ Text("Menu główne") }, { menu = false; c.exitToTitle() })
                }
            }
        }
    }
}
