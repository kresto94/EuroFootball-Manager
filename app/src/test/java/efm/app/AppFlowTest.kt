package efm.app

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isDialog
import efm.app.ui.short
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import android.os.Looper
import org.junit.Rule
import org.robolectric.Shadows.shadowOf
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Przejście przez aplikację jak gracz: nowa gra, wybór klubu, wszystkie zakładki, „Dalej” do dnia meczu,
 * mecz na żywo, wynik, zapis i wczytanie kariery.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class AppFlowTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val c get() = (ApplicationProvider.getApplicationContext<EfmApp>()).controller

    private fun waitFor(timeoutMs: Long = 900_000, what: String, cond: () -> Boolean) {
        step("czekam: $what")
        val end = System.currentTimeMillis() + timeoutMs
        while (!cond()) {
            check(System.currentTimeMillis() < end) { "Nie doczekano się: $what (ekran ${c.screen.value}, busy ${c.busy.value})" }
            // Wyniki z wątku gry wracają przez kolejkę głównego wątku; w Robolectric trzeba ją obsłużyć ręcznie.
            shadowOf(Looper.getMainLooper()).idle()
            rule.mainClock.advanceTimeBy(50)
            Thread.sleep(20)
        }
        rule.mainClock.advanceTimeBy(100)
    }

    private val t0 = System.currentTimeMillis()
    private fun step(s: String) = println("KROK ${(System.currentTimeMillis() - t0) / 1000}s: $s")

    /** Strażnik: po 8 minutach wypisuje stosy wszystkich wątków (żeby log CI pokazał, gdzie test stoi). */
    private val watchdog = Thread {
        try {
            Thread.sleep(8 * 60_000)
            println("=== ZRZUT WĄTKÓW po 8 min ===")
            Thread.getAllStackTraces().forEach { (t, st) ->
                println("--- ${t.name} (${t.state})"); st.take(40).forEach { println("    at $it") }
            }
        } catch (_: InterruptedException) {}
    }.apply { isDaemon = true; start() }

    private fun dumpPoints(label: String) {
        val texts = rule.onAllNodesWithText("do rozdania", substring = true).fetchSemanticsNodes()
            .map { n -> n.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }.joinToString() }
        val plus = rule.onAllNodesWithText("+").fetchSemanticsNodes().map {
            "${it.id}:${it.config.contains(androidx.compose.ui.semantics.SemanticsProperties.Disabled)}:${it.config.contains(SemanticsActions.OnClick)}" }
        val minus = rule.onAllNodesWithText("−").fetchSemanticsNodes().map {
            "${it.id}:${it.config.contains(androidx.compose.ui.semantics.SemanticsProperties.Disabled)}" }
        step("punkty $label: $texts; plusy $plus; minusy $minus")
    }

    private fun click(text: String) {
        step("stuknięcie: $text")
        rule.onAllNodesWithText(text).onFirst().performClick()
        rule.mainClock.advanceTimeBy(100)
    }

    /** Stuknięcie przez akcję semantyczną (działa także dla elementu poza widocznym obszarem przewijanej listy). */
    private fun press(text: String, substring: Boolean = false) {
        step("akcja: $text")
        rule.onAllNodesWithText(text, substring = substring).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        shadowOf(Looper.getMainLooper()).idle()
        rule.mainClock.advanceTimeBy(100)
    }

    /** Stuknięcie w ostatni pasujący element: przycisk okna na wierzchu, gdy pod spodem jest drugie okno z takim samym napisem. */
    private fun pressTop(text: String) {
        step("akcja (wierzch): $text")
        rule.onAllNodesWithText(text).onLast().performSemanticsAction(SemanticsActions.OnClick)
        shadowOf(Looper.getMainLooper()).idle()
        rule.mainClock.advanceTimeBy(100)
    }

    private fun exists(text: String, substring: Boolean = false) =
        rule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun nowaGraMeczZapisIOdczyt() {
        rule.mainClock.autoAdvance = false
        waitFor(what = "ekran tytułowy") { c.screen.value is Screen.Title }
        click("Nowa gra")
        waitFor(what = "świat") { c.screen.value is Screen.NewGame && c.busy.value == null }
        val world = (c.screen.value as Screen.NewGame).world
        // Kreator menedżera: imię i nazwisko są wymagane, reszta ma wartości domyślne.
        rule.onNodeWithText("Imię").performTextInput("Jan")
        rule.onNodeWithText("Nazwisko").performTextInput("Testowy")
        rule.mainClock.advanceTimeBy(100)
        // Punkty: na start rozdane po równo; „−” oddaje punkt do puli, „+” go zabiera.
        rule.onNodeWithText("Umiejętności: do rozdania 0 z", substring = true).assertExists()
        rule.onAllNodesWithText("−").onFirst().performSemanticsAction(SemanticsActions.OnClick); rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithText("Umiejętności: do rozdania 1 z", substring = true).assertExists()
        dumpPoints("po −")
        rule.onAllNodesWithText("+").onFirst().performSemanticsAction(SemanticsActions.OnClick)
        shadowOf(Looper.getMainLooper()).idle(); rule.mainClock.advanceTimeBy(100)
        dumpPoints("po +")
        rule.onNodeWithText("Umiejętności: do rozdania 0 z", substring = true).assertExists()
        click("Dalej: wybór klubu")
        val league = world.leaguesOf("POL").first()
        val club = league.clubIds.map { world.club(it) }.maxBy { it.reputation }
        click(club.name)
        click("Rozpocznij w ${club.name}")
        waitFor(what = "pulpit") { c.screen.value == Screen.Hub && c.busy.value == null }
        rule.onNodeWithText("Dalej").assertExists()
        // Samouczek: podpowiedź pulpitu przy pierwszym wejściu; wyłączamy wszystkie.
        rule.onNodeWithText("Podpowiedź: Pulpit").assertExists()
        click("Wyłącz podpowiedzi")
        assertTrue(rule.onAllNodesWithText("Podpowiedź: Pulpit").fetchSemanticsNodes().isEmpty())

        // Wszystkie zakładki i podzakładki muszą się narysować bez wyjątku.
        for (tab in listOf("Kadra", "Rozgrywki", "Rynek", "Klub", "Pulpit")) {
            click(tab)
            when (tab) {
                "Kadra" -> listOf("Skład", "Taktyka", "Akademia", "Trening", "Zawodnicy").forEach { click(it) }
                "Rozgrywki" -> listOf("Terminarz", "Puchary", "Reprezentacje", "Tabela").forEach { click(it) }
                "Klub" -> listOf("Stadion", "Sztab", "Herb", "Kariera", "Nazwy klubów", "Finanse").forEach { click(it) }
            }
        }

        // Karta zawodnika (morale, przekwalifikowanie, nawyki) rysuje się i zamyka.
        click("Kadra"); click("Zawodnicy")
        val g = c.game!!
        val shown = g.world.squad(g.world.club(g.userClubId!!)).first { rule.onAllNodesWithText(it.name).fetchSemanticsNodes().isNotEmpty() }
        click(shown.name)
        rule.onNodeWithText("Ocena ogólna").assertExists()
        step("przekwalifikowanie na karcie: ${rule.onAllNodesWithText("Przekwalifik", substring = true).fetchSemanticsNodes().size}")
        // Rozmowa o morale i wypożyczenie: okna otwierają się i zamykają.
        press("Rozmowa")
        assertTrue("brak okna rozmowy", rule.onAllNodesWithText("Zamknij").fetchSemanticsNodes().size >= 2)
        pressTop("Zamknij")
        press("Wypożycz")
        assertTrue("brak okna wypożyczenia", rule.onAllNodesWithText("Zamknij").fetchSemanticsNodes().size >= 2)
        pressTop("Zamknij")
        press("Zamknij")

        // Prośba do zarządu: odpowiedź w oknie.
        click("Klub"); click("Finanse")
        press(efm.season.BoardRequest.MORE_BUDGET.label)
        assertTrue("brak odpowiedzi zarządu", exists("OK"))
        press("OK")
        assertTrue("prośba nie zablokowana na 8 tygodni", exists("(za ", substring = true))

        // Sparing z okna dialogowego: termin, potem rywal.
        click("Rozgrywki"); click("Puchary"); click("Umów sparing")
        rule.onNodeWithText("Sparing: wybierz termin").assertExists()
        val day = g.friendlyDates().first()
        step("termin sparingu: $day")
        rule.onAllNodes(hasText("${day.short()} (", substring = true) and hasAnyAncestor(isDialog())).onFirst().performClick()
        rule.mainClock.advanceTimeBy(100)
        val rival = g.friendlyOpponents(day).firstOrNull { kotlin.math.abs(g.world.club(it).reputation - g.world.club(g.userClubId!!).reputation) <= 10 }
        if (rival != null) {
            val name = g.world.club(rival).name
            step("rywal: $name")
            rule.onAllNodes(hasText(name) and hasAnyAncestor(isDialog())).onFirst().performClick()
            rule.mainClock.advanceTimeBy(100)
            assertTrue("sparing nieumówiony", g.pendingUserFriendlies().size == 1)
        } else click("Wstecz")
        click("Pulpit")

        // „Dalej” do dnia meczu.
        repeat(15) {
            if (c.screen.value is Screen.PreMatch) return@repeat
            click("Dalej")
            waitFor(what = "zatrzymanie") { c.busy.value == null }
        }
        assertTrue("Brak dnia meczu: ${c.screen.value}", c.screen.value is Screen.PreMatch)

        click("Oglądaj mecz")
        waitFor(what = "mecz na żywo") { c.screen.value is Screen.Live }
        val session = (c.screen.value as Screen.Live).session
        waitFor(what = "pierwsze ramki") { session.current != null }
        // Kontrolki meczu: tylko akcje (włącz i wyłącz), taktyka, statystyki, okno zmian.
        press("Tylko akcje"); repeat(20) { shadowOf(Looper.getMainLooper()).idle(); rule.mainClock.advanceTimeBy(200) }
        // Napis trybu jest ukryty, gdy akurat leci klip (powtórka akcji), więc sprawdzamy przełącznik i napis albo klip.
        assertTrue("tryb tylko akcje nie włączony", session.highlights)
        assertTrue("brak opisu trybu tylko akcje", exists("Tylko akcje: mecz biegnie w tle", substring = true) || exists("Pomiń"))
        press("Tylko akcje")
        press("Taktyka"); assertTrue(exists("Zastosuj")); press("Anuluj")
        press("Statystyki"); assertTrue(exists("Zamknij")); press("Zamknij")
        press("Zmiany (", substring = true); press("Anuluj")
        click("30×")
        click("Do końca")
        waitFor(what = "koniec meczu") { session.simFinished }
        waitFor(what = "przycisk Zakończ") { rule.onAllNodesWithText("Zakończ").fetchSemanticsNodes().isNotEmpty() }
        if (session.goalClips.isNotEmpty()) { press("Powtórki goli"); press("Zamknij") }
        click("Zakończ")
        waitFor(what = "wynik") { c.screen.value is Screen.Result && c.busy.value == null }
        val result = (c.screen.value as Screen.Result).result
        println("Mecz: $result")
        click("Oceny")
        click("Dalej")
        waitFor(what = "pulpit po meczu") { c.screen.value == Screen.Hub }

        // Zapis, menu główne, wczytanie.
        val date = c.game!!.date
        c.exitToTitle()
        waitFor(what = "menu po zapisie") { c.screen.value is Screen.Title && (c.screen.value as Screen.Title).slots.any { it.save != null } }
        click("Wczytaj")
        waitFor(what = "wczytanie") { c.screen.value == Screen.Hub && c.busy.value == null }
        assertTrue(c.game!!.date == date)
        println("Wczytano: ${c.game!!.date}, klub ${c.game!!.userClubId}")
    }
}
