package efm.app

import efm.gen.WorldGenerator
import efm.model.World
import efm.season.Fixture
import efm.season.Game
import efm.season.ManagerSetup
import efm.season.Message
import efm.season.NationalFixture
import efm.season.SaveGame
import efm.season.SaveInfo
import efm.sim.MatchEngine
import efm.sim.MatchResult
import efm.sim.SimMode
import efm.sim.TeamSheet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.util.concurrent.Executors

/** Ekrany aplikacji (nawigacja stanem, bez biblioteki nawigacji). */
sealed interface Screen {
    data class Title(val slots: List<SlotInfo>) : Screen
    /** Kreator menedżera: nowa gra albo ([continuing]) nowa kariera w świecie bieżącej gry po emeryturze. */
    data class NewGame(val world: World, val continuing: Boolean = false) : Screen
    data object Hub : Screen
    /** Dzień meczu gracza: skład, taktyka, oglądanie albo wynik od razu. */
    data class PreMatch(val fixture: Fixture?, val national: NationalFixture?) : Screen
    /** Powołania do reprezentacji gracza przed oknem: [size] miejsc. */
    data class CallUps(val code: String, val size: Int) : Screen
    data class Live(val session: LiveSession) : Screen
    data class Result(val title: String, val result: MatchResult, val userTeam: Int) : Screen
}

/** Trwa praca w wątku gry (symulacja, tworzenie świata, zapis): ekran pokazuje postęp i blokuje akcje. */
/** [canStop]: symulację dni można zatrzymać przyciskiem (po bieżącym dniu); [stopping]: prośba już wysłana. */
data class Busy(val text: String, val date: LocalDate? = null, val canStop: Boolean = false, val stopping: Boolean = false)

/**
 * Most między interfejsem a silnikiem. Cały stan gry ([Game]) zmienia się w jednym wątku gry, a interfejs czyta go
 * tylko wtedy, gdy wątek gry nic nie liczy ([busy] == null) – wtedy ekrany są zasłonięte ekranem postępu.
 * Krótkie akcje gracza (oferta, zmiana taktyki) wykonują się w wątku interfejsu, też tylko przy wolnym wątku gry.
 */
class GameController(private val dir: File) {
    private val executor = Executors.newSingleThreadExecutor { r ->
        // Duży stos: zapis gry (Kryo) schodzi rekurencyjnie po grafie obiektów.
        Thread(null, r, "efm-game", 64L shl 20)
    }
    private val gameDispatcher = executor.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine = MatchEngine()

    var game: Game? = null
        private set

    val screen = MutableStateFlow<Screen>(Screen.Title(emptyList()))
    val busy = MutableStateFlow<Busy?>(null)
    /** Licznik zmian stanu gry: ekrany czytające [game] odświeżają się po każdej zmianie. */
    val version = MutableStateFlow(0)
    private val verState = androidx.compose.runtime.mutableIntStateOf(0)
    /**
     * Ten sam licznik jako stan Compose. Kompilator Compose (Kotlin 2) pomija przerysowanie funkcji, której parametry
     * się nie zmieniły, a elementy list i okna dialogowe mają własne zakresy odświeżania: odczyt [ver] w takim miejscu
     * gwarantuje, że po akcji gracza (obóz, umowa, rozmowa) ekran pokaże nowy stan, a nie stary.
     */
    val ver: Int get() = verState.intValue
    val toasts = MutableSharedFlow<String>(extraBufferCapacity = 16)
    /** Wiadomości, na których zatrzymało się „Dalej” (pokazywane na pulpicie). */
    val stopMessages = MutableStateFlow<List<Message>>(emptyList())

    val saves = SaveStore(dir)
    /** Slot zapisu bieżącej kariery (1..[SaveStore.SLOTS]). */
    var slot = 1
        private set

    init {
        scope.launch {
            val slots = withContext(gameDispatcher) { saves.migrate(); saves.slots() }
            if (screen.value is Screen.Title) screen.value = Screen.Title(slots)
        }
    }

    val hallOfFame = HallOfFame(dir)
    val tips = Tips(dir)

    fun changed() {
        // Emerytura (na żądanie albo po 85. roku życia): wpis do galerii sław, raz na karierę.
        game?.career?.let { cr -> cr.hallOfFame?.takeIf { !cr.hallOfFameRecorded }?.let { hallOfFame.add("${game!!.date.year}: $it"); cr.hallOfFameRecorded = true } }
        version.value++
        verState.intValue++
    }

    fun toast(text: String) { toasts.tryEmit(text) }

    /**
     * Liczba otwartych okien dialogowych. Pasek komunikatów ekranu głównego leży pod oknem dialogowym, więc komunikat
     * (np. odmowa rozmów po „Złóż ofertę”) był niewidoczny; przy otwartym oknie AppRoot pokazuje go jako systemowy Toast.
     */
    var dialogDepth = 0

    /** Praca w wątku gry z ekranem postępu. */
    /**
     * Gracz wychodzi z meczu na żywo. Wątek gry liczy jeszcze pozostałe mecze dnia i zapisuje grę, co na telefonie
     * trwa kilka–kilkadziesiąt sekund: ekran meczu od razu ustępuje komunikatowi postępu, a potem przychodzi wynik.
     */
    fun leaveLive(s: LiveSession) {
        s.close()
        busy.value = Busy("Mecz zakończony.\nLiczę pozostałe mecze dnia i zapisuję grę…", game?.date)
        if (screen.value is Screen.Live) screen.value = Screen.Hub
    }

    private fun work(text: String, block: suspend () -> Unit) {
        if (busy.value != null) return
        busy.value = Busy(text)
        scope.launch {
            try {
                withContext(gameDispatcher) { block() }
            } catch (e: Throwable) {
                logError("Błąd w wątku gry", e)
                toast("Błąd: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                busy.value = null
                changed()
            }
        }
    }

    private suspend fun main(block: () -> Unit) = withContext(Dispatchers.Main) { block() }

    // ---------- Nowa gra, wczytanie, zapis ----------

    fun newWorld(slot: Int = this.slot) = work("Tworzenie świata: 49 krajów, ok. 1700 klubów…") {
        this.slot = slot
        val world = WorldGenerator(System.nanoTime() and 0xFFFFFFFFL).generate()
        main { screen.value = Screen.NewGame(world) }
    }

    /** Start nowej kariery z menedżerem z kreatora: w klubie [clubId] albo bez pracy (null). */
    fun start(world: World, setup: ManagerSetup, clubId: Int?) = work("Przygotowanie sezonu…") {
        val current = game
        if (current != null && current.world === world && current.career.retired) {
            current.newCareer(setup, clubId)
            begin(current)
            return@work
        }
        val g = Game(world)
        g.startWithManager(setup, clubId)
        begin(g)
    }

    fun backToHub() { if (game != null && busy.value == null) screen.value = Screen.Hub }

    /** Po emeryturze: kreator nowego menedżera w tym samym świecie. */
    fun newCareerSameWorld() {
        val g = game ?: return
        if (busy.value != null || !g.career.retired) return
        screen.value = Screen.NewGame(g.world, continuing = true)
    }

    private suspend fun begin(g: Game) {
        game = g
        save(g)
        main {
            stopMessages.value = emptyList()
            screen.value = Screen.Hub
        }
    }

    fun load(slot: Int = this.slot) = work("Wczytywanie kariery…") {
        val g = saves.read(slot)
        this.slot = slot
        game = g
        main { screen.value = Screen.Hub }
    }

    /** Zapis do pliku tymczasowego i podmiana: przerwany zapis nie niszczy poprzedniego. */
    private fun save(g: Game) = saves.write(slot, g)

    fun saveNow() = work("Zapis…") { game?.let { save(it) } }

    /**
     * Zamknięcie okna gry na komputerze: zapis bieżącej kariery w wątku gry (czeka najwyżej 2 minuty, bo zapis może
     * czekać na koniec liczonego tygodnia). W trakcie meczu na żywo bez zapisu: zostaje ostatni zapis sprzed meczu.
     */
    fun saveBeforeExit() {
        val g = game ?: return
        if (screen.value is Screen.Title || screen.value is Screen.Live) return
        runCatching { executor.submit { save(g) }.get(120, java.util.concurrent.TimeUnit.SECONDS) }
    }

    // ---------- Sloty: kopie, usuwanie, eksport, import (menu główne) ----------

    private fun refreshTitle() { val slots = saves.slots(); scope.launch { screen.value = Screen.Title(slots) } }

    fun restoreBackup(slot: Int, n: Int) = work("Przywracanie kopii…") { saves.restore(slot, n); refreshTitle(); toast("Przywrócono kopię.") }

    fun deleteSlot(slot: Int) = work("Usuwanie…") { saves.delete(slot); refreshTitle() }

    /** Eksport do pliku wybranego przez gracza (strumień z systemowego okna zapisu). */
    fun exportSlot(slot: Int, out: () -> java.io.OutputStream?) = work("Eksport zapisu…") {
        out()?.use { saves.export(slot, it) } ?: error("Nie można otworzyć pliku.")
        toast("Zapis wyeksportowany.")
    }

    fun importSlot(slot: Int, input: () -> java.io.InputStream?) = work("Import zapisu…") {
        val info = input()?.use { saves.import(slot, it) } ?: error("Nie można otworzyć pliku.")
        refreshTitle()
        toast("Zaimportowano: ${listOfNotNull(info.managerName, info.clubName).joinToString(", ")}")
    }

    /** Zapis i powrót do menu głównego. */
    fun exitToTitle() = work("Zapis…") {
        game?.let { save(it) }
        game = null
        val slots = saves.slots()
        main { screen.value = Screen.Title(slots) }
    }

    fun toTitle() {
        if (busy.value != null) return
        game = null
        scope.launch {
            val slots = withContext(gameDispatcher) { saves.slots() }
            screen.value = Screen.Title(slots)
        }
    }

    // ---------- Upływ czasu ----------

    /** „Dalej”: dzień po dniu do najbliższego zdarzenia (GDD: Upływ czasu), potem autozapis. */
    @Volatile private var stopRequested = false

    /** Gracz zatrzymuje „Dalej”: gra kończy bieżący dzień, zapisuje się i wraca na pulpit. */
    fun requestStop() {
        val b = busy.value ?: return
        if (!b.canStop) return
        stopRequested = true
        busy.value = b.copy(stopping = true)
    }

    fun advance() {
        if (busy.value != null) return
        stopMessages.value = emptyList()
        advanceDays()
    }

    private fun advanceDays() = work("Symulacja…") {
        val g = checkNotNull(game)
        var stop: Game.Stop
        var days = 0
        stopRequested = false
        busy.value = Busy("Symulacja…", g.date, canStop = true)
        while (true) {
            stop = g.continueGame(1)
            if (stop !is Game.Stop.Limit || ++days >= 120 || stopRequested) break
            busy.value = Busy("Symulacja…", g.date, canStop = true)
        }
        stopRequested = false
        save(g)
        main { handle(stop) }
    }

    private fun handle(stop: Game.Stop) {
        when (stop) {
            is Game.Stop.MatchDay -> screen.value = Screen.PreMatch(stop.fixture, null)
            is Game.Stop.NationalMatchDay -> screen.value = Screen.PreMatch(null, stop.fixture)
            is Game.Stop.NationalCallUps -> screen.value = Screen.CallUps(stop.code, stop.size)
            is Game.Stop.Messages -> {
                stopMessages.value = stop.messages
                screen.value = Screen.Hub
            }
            Game.Stop.Limit -> screen.value = Screen.Hub
        }
    }

    /**
     * Mecz gracza: [watch] = widok 2D na żywo, inaczej wynik od razu (ten sam silnik w trybie pełnym).
     * [sheet] = skład ustawiony na ekranie przedmeczowym (null = asystent).
     * Gra liczy cały dzień meczowy (pozostałe mecze równolegle) i pokazuje wynik.
     */
    /**
     * Powołania gracza ([ids]; null = wybiera asystent). Zwraca błąd albo null; po zatwierdzeniu „Dalej” rusza dalej.
     */
    fun confirmCallUps(ids: List<Int>?, size: Int): String? {
        val g = game ?: return null
        if (busy.value != null) return null
        if (ids != null) g.national.setUserCallUps(ids, size)?.let { return it }
        else g.national.userCallups = null
        screen.value = Screen.Hub
        advance()
        return null
    }

    fun playMatch(watch: Boolean, sheet: TeamSheet?, national: Boolean = false, highlights: Boolean = false) = work(if (watch) "Mecz…" else "Mecz: symulacja…") {
        val g = checkNotNull(game)
        var outcome: Screen.Result? = null
        fun handler(title: String, userIsHome: Boolean, talk: ((efm.season.TeamTalk, Int, Int) -> efm.season.TalkOutcome)?): (TeamSheet, TeamSheet, Long) -> MatchResult = { hs, aws, seed ->
            val userTeam = if (userIsHome) 0 else 1
            val r = if (watch) {
                val session = LiveSession(engine, hs, aws, seed, userTeam, title, teamColor(g, hs.name, true), teamColor(g, aws.name, false))
                session.halftimeTalk = talk
                session.highlights = highlights
                session.runBlocking { scope.launch { screen.value = Screen.Live(session) } }
            } else engine.play(hs, aws, seed, SimMode.FULL)
            outcome = Screen.Result(title, r, userTeam)
            r
        }
        g.userMatchHandler = { f, hs, aws, seed ->
            handler(fixtureTitle(g, f), f.home == g.userClubId) { t, gf, ga -> g.halftimeTalk(f.id, t, gf, ga) }(hs, aws, seed)
        }
        g.national.userMatchHandler = { f, hs, aws, seed ->
            handler("${f.comp.label}: ${f.stage}", f.home == g.national.userTeam) { t, gf, ga -> g.national.halftimeTalk(f, t, gf, ga) }(hs, aws, seed)
        }
        if (national) g.national.userSheet = sheet else g.userSheet = sheet
        val stop = try {
            g.continueGame(1)
        } finally {
            g.userMatchHandler = null
            g.national.userMatchHandler = null
        }
        save(g)
        main {
            if (stop is Game.Stop.Messages) stopMessages.value = stop.messages
            screen.value = outcome ?: Screen.Hub
        }
    }

    /**
     * Mecz pokazowy na żywo (tylko wersja debug, uruchamiany z adb): klub gracza z zapisu kontra
     * najsilniejszy rywal z ligi. Nie zmienia stanu kariery. Służy do sprawdzania widoku meczu na urządzeniu.
     */
    fun demoMatch() = work("Mecz pokazowy…") {
        val g = game ?: saves.read(slot).also { game = it }
        val user = checkNotNull(g.userClubId)
        val league = g.world.league(g.world.club(user).leagueId)
        val rival = league.clubIds.filter { it != user }.maxBy { g.world.club(it).reputation }
        val hs = g.sheetFor(user)
        val aws = g.sheetFor(rival)
        val session = LiveSession(engine, hs, aws, System.nanoTime(), 0, "Mecz pokazowy", teamColor(g, hs.name, true), teamColor(g, aws.name, false))
        val r = session.runBlocking { scope.launch { screen.value = Screen.Live(session) } }
        main { screen.value = Screen.Result("Mecz pokazowy", r, 0) }
    }

    fun closeResult() {
        screen.value = Screen.Hub
    }

    // ---------- Pomocnicze ----------

    fun fixtureTitle(g: Game, f: Fixture): String =
        if (f.isCup) "${g.cup(f.cupId).name}${if (f.stage.isNotEmpty()) ", ${f.stage}" else ""}"
        else "${g.world.league(f.leagueId).fullName}, ${f.round}. kolejka"

    private fun teamColor(g: Game, name: String, home: Boolean): Long {
        val club = g.world.clubs.firstOrNull { it.name == name } ?: return if (home) 0xFFD32F2FL else 0xFF1565C0L
        return parseColor(club.primaryColor, if (home) 0xFFD32F2FL else 0xFF1565C0L)
    }

    companion object {
        fun parseColor(hex: String, fallback: Long): Long =
            runCatching { 0xFF000000L or hex.removePrefix("#").toLong(16) }.getOrDefault(fallback)
    }
}
