package efm.app

import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Orientacja pozioma (telefon obrócony): nowa gra, wszystkie zakładki, mecz na żywo z kontrolkami i wynik.
 * Ekran 891×411 dp odpowiada telefonowi takiemu jak Motorola g56 w poziomie.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w891dp-h411dp-land")
class LandscapeFlowTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val c get() = (ApplicationProvider.getApplicationContext<EfmApp>()).controller

    private fun waitFor(what: String, cond: () -> Boolean) {
        println("POZIOMO czekam: $what")
        val end = System.currentTimeMillis() + 900_000
        while (!cond()) {
            check(System.currentTimeMillis() < end) { "Nie doczekano się: $what (ekran ${c.screen.value})" }
            shadowOf(Looper.getMainLooper()).idle()
            rule.mainClock.advanceTimeBy(50)
            Thread.sleep(20)
        }
        rule.mainClock.advanceTimeBy(100)
    }

    private fun click(text: String) {
        rule.onAllNodesWithText(text).onFirst().performClick()
        rule.mainClock.advanceTimeBy(100)
    }

    private fun press(text: String, substring: Boolean = false) {
        rule.onAllNodesWithText(text, substring = substring).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        shadowOf(Looper.getMainLooper()).idle()
        rule.mainClock.advanceTimeBy(100)
    }

    @Test
    fun poziomoOdNowejGryDoWyniku() {
        rule.mainClock.autoAdvance = false
        waitFor("ekran tytułowy") { c.screen.value is Screen.Title }
        click("Nowa gra")
        waitFor("świat") { c.screen.value is Screen.NewGame && c.busy.value == null }
        val world = (c.screen.value as Screen.NewGame).world
        rule.onNodeWithText("Imię").performTextInput("Jan")
        rule.onNodeWithText("Nazwisko").performTextInput("Poziomy")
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
        press("Taktyka"); press("Anuluj")
        press("Statystyki"); press("Zamknij")
        press("30×")
        press("Do końca")
        waitFor("koniec meczu") { session.simFinished }
        waitFor("przycisk Zakończ") { rule.onAllNodesWithText("Zakończ").fetchSemanticsNodes().isNotEmpty() }
        press("Zakończ")
        waitFor("wynik") { c.screen.value is Screen.Result && c.busy.value == null }
        println("POZIOMO mecz: ${(c.screen.value as Screen.Result).result}")
    }
}
