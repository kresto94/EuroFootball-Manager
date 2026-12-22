package efm.desktop

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import efm.app.GameController
import efm.app.Screen
import efm.app.ui.AppRoot
import efm.app.ui.EfmTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.nio.file.Files

/**
 * Wersja na Windowsa: przejście przez grę jak gracz w oknie 1280×820 – nowa gra, wybór klubu, wszystkie zakładki,
 * „Dalej” do dnia meczu, mecz na żywo z kontrolkami, wynik, zapis, menu główne i wczytanie kariery.
 */
class DesktopFlowTest {
    @get:Rule
    val rule = createComposeRule()

    private val t0 = System.currentTimeMillis()
    private fun step(s: String) = println("KROK ${(System.currentTimeMillis() - t0) / 1000}s: $s")

    // Zegar animacji przesuwany ręcznie: mecz na żywo animuje się bez przerwy, więc czekanie na „bezczynny ekran”
    // nigdy by się nie skończyło. Wyniki wątku gry wracają przez wątek okna (Swing), który tu działa normalnie.
    private fun waitFor(what: String, cond: () -> Boolean) {
        step("czekam: $what")
        val end = System.currentTimeMillis() + 900_000
        while (!cond()) {
            check(System.currentTimeMillis() < end) { "Nie doczekano się: $what" }
            rule.mainClock.advanceTimeBy(50)
            Thread.sleep(20)
        }
        rule.mainClock.advanceTimeBy(100)
    }

    private fun press(text: String, substring: Boolean = false) {
        step("akcja: $text")
        rule.onAllNodesWithText(text, substring = substring).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(100)
    }

    private fun exists(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun nowaGraMeczZapisIOdczyt() {
        val c = GameController(Files.createTempDirectory("efm-desktop").toFile())
        rule.mainClock.autoAdvance = false
        rule.setContent { EfmTheme { AppRoot(c) } }
        waitFor("ekran tytułowy") { c.screen.value is Screen.Title }
        press("Nowa gra")
        waitFor("świat") { c.screen.value is Screen.NewGame && c.busy.value == null }
        val world = (c.screen.value as Screen.NewGame).world
        rule.onNodeWithText("Imię").performTextInput("Jan")
        rule.onNodeWithText("Nazwisko").performTextInput("Pecetowy")
        rule.mainClock.advanceTimeBy(100)
        press("Dalej: wybór klubu")
        val club = world.leaguesOf("POL").first().clubIds.map { world.club(it) }.maxBy { it.reputation }
        press(club.name)
        press("Rozpocznij w ${club.name}")
        waitFor("pulpit") { c.screen.value == Screen.Hub && c.busy.value == null }
        press("Wyłącz podpowiedzi")
        for (tab in listOf("Kadra", "Rozgrywki", "Rynek", "Klub", "Pulpit")) {
            press(tab)
            when (tab) {
                "Kadra" -> listOf("Skład", "Taktyka", "Akademia", "Trening", "Zawodnicy").forEach { press(it) }
                "Rozgrywki" -> listOf("Terminarz", "Puchary", "Reprezentacje", "Tabela").forEach { press(it) }
                "Klub" -> listOf("Stadion", "Sztab", "Herb", "Kariera", "Nazwy klubów", "Finanse").forEach { press(it) }
            }
        }
        repeat(15) {
            if (c.screen.value is Screen.PreMatch) return@repeat
            press("Dalej")
            waitFor("zatrzymanie") { c.busy.value == null }
        }
        assertTrue("Brak dnia meczu: ${c.screen.value}", c.screen.value is Screen.PreMatch)
        press("Oglądaj mecz")
        waitFor("mecz na żywo") { c.screen.value is Screen.Live }
        val session = (c.screen.value as Screen.Live).session
        waitFor("pierwsze ramki") { session.current != null }
        press("Taktyka"); assertTrue(exists("Zastosuj")); press("Anuluj")
        press("Statystyki"); press("Zamknij")
        press("30×")
        press("Do końca")
        waitFor("koniec meczu") { session.simFinished }
        waitFor("przycisk Zakończ") { exists("Zakończ") }
        press("Zakończ")
        waitFor("wynik") { c.screen.value is Screen.Result && c.busy.value == null }
        println("Mecz: ${(c.screen.value as Screen.Result).result}")
        press("Dalej")
        waitFor("pulpit po meczu") { c.screen.value == Screen.Hub }
        val date = c.game!!.date
        c.exitToTitle()
        waitFor("menu po zapisie") { (c.screen.value as? Screen.Title)?.slots?.any { it.save != null } == true }
        press("Wczytaj")
        waitFor("wczytanie") { c.screen.value == Screen.Hub && c.busy.value == null }
        assertTrue(c.game!!.date == date)
        println("Wczytano: ${c.game!!.date}")
    }
}
