package efm.app

import java.io.File

/**
 * Samouczek: krótkie podpowiedzi przy pierwszym wejściu na ekran. Zapamiętane w pliku aplikacji (wspólne dla karier):
 * przeczytane klucze, a „OFF” wyłącza wszystkie. Reset z menu głównego.
 */
class Tips(dir: File) {
    private val file = File(dir, "podpowiedzi.txt")
    private val seen: MutableSet<String> = if (file.exists()) file.readLines().filter { it.isNotBlank() }.toMutableSet() else mutableSetOf()

    fun shouldShow(key: String): Boolean = OFF !in seen && key !in seen && key in TEXTS

    fun dismiss(key: String) { seen += key; persist() }
    fun disableAll() { seen += OFF; persist() }
    fun reset() { seen.clear(); persist() }

    private fun persist() = runCatching { file.writeText(seen.joinToString("\n")) }

    companion object {
        private const val OFF = "OFF"

        /** Tytuł i treść podpowiedzi dla ekranu. */
        val TEXTS: Map<String, Pair<String, String>> = mapOf(
            "Pulpit" to ("Pulpit" to "„Dalej” przesuwa czas dzień po dniu aż do ważnego wydarzenia (mecz, oferta, kontuzja). " +
                "Symulację możesz zatrzymać przyciskiem na ekranie postępu. Gra zapisuje się po każdym „Dalej”."),
            "Kadra" to ("Kadra" to "Skład ustawiasz w podzakładce Skład (stuknij dwóch zawodników, żeby ich zamienić). " +
                "Taktyka: formacja i instrukcje. Trening: plan, grupa specjalna i grupy mentorskie. Akademia: juniorzy U19. " +
                "Stuknięcie zawodnika otwiera jego kartę: kontrakt, rozmowa, nawyki, wypożyczenie."),
            "Rozgrywki" to ("Rozgrywki" to "Tabele, terminarz, puchary (krajowe, europejskie, turnieje zimowe) i reprezentacje. " +
                "Reprezentację możesz objąć w zakładce Kariera, gdy masz wystarczającą reputację."),
            "Rynek" to ("Rynek" to "Szukaj zawodników po pozycji i ocenie. Oferta to najpierw rozmowa z klubem (kwota, raty, premie), " +
                "potem z zawodnikiem (pensja, rola, premie). Wolnych zawodników i wypożyczenia też znajdziesz tutaj."),
            "Klub" to ("Klub" to "Finanse z prośbami do zarządu, rozbudowa stadionu sektor po sektorze, sztab, herb, " +
                "Twoja kariera oraz edytor nazw klubów."),
            "Kariera" to ("Kariera" to "Bez klubu szukasz pracy: aplikujesz na wakaty i odpowiadasz na pytania zarządu. " +
                "Ucz się języków i zdobywaj licencje – otwierają lepsze posady."),
            "Mecz" to ("Przed meczem" to "Możesz zmienić skład, wygłosić odprawę i obejrzeć mecz na żywo albo od razu poznać wynik. " +
                "W meczu na żywo: prędkość 1–30×, pauza, zmiany, taktyka, statystyki, tryb samych akcji i powtórki goli."),
        )
    }
}
