package efm.season

/** Osiągnięcie menedżera: [title] jest też kluczem w [ManagerCareer.achievements] (zapisy sprzed etapu 7). */
class Achievement(val title: String, val description: String)

/** Katalog osiągnięć kariery (GDD: Kariera menedżera – historia i osiągnięcia). Kolejność = kolejność w interfejsie. */
object Achievements {
    val FIRST_WIN = Achievement("Pierwsze zwycięstwo", "Wygraj pierwszy mecz jako trener klubu.")
    val FIRST_TROPHY = Achievement("Pierwsze trofeum", "Zdobądź dowolne trofeum (awans, puchar, mistrzostwo).")
    val FIRST_STEP = Achievement("Pierwszy krok: awans z najniższej ligi", "Wygraj najniższą ligę (IV liga w Polsce).")
    val CLIMB = Achievement("Od niższych lig do elity z jednym klubem", "Trzy awanse z jednym klubem, ostatni do najwyższej ligi.")
    val CHAMPION = Achievement("Mistrz kraju", "Wygraj najwyższą ligę dowolnego kraju.")
    val DOMESTIC_CUP = Achievement("Zdobywca pucharu kraju", "Wygraj puchar krajowy.")
    val WINTER = Achievement("Zimowy triumf", "Wygraj turniej zimowy.")
    val EUROPE = Achievement("Trofeum europejskie", "Wygraj Ligę Elity, Puchar Kontynentalny albo Puchar Federacji.")
    val ELITE = Achievement("Na szczycie Europy", "Wygraj Ligę Elity.")
    val THREE_COUNTRIES = Achievement("Trofea w 3 krajach", "Zdobądź trofea w trzech różnych krajach.")
    val TEN_TROPHIES = Achievement("10 trofeów", "Zdobądź łącznie 10 trofeów.")
    val MATCHES_100 = Achievement("100 meczów", "Poprowadź drużyny w 100 meczach.")
    val MATCHES_500 = Achievement("500 meczów", "Poprowadź drużyny w 500 meczach.")
    val LOYAL = Achievement("Wierny barwom", "Przepracuj 10 sezonów w jednym klubie.")
    val NATIONAL = Achievement("Selekcjoner", "Obejmij reprezentację.")
    val POLYGLOT = Achievement("Poliglota", "Mów w czterech językach.")
    val PRO = Achievement("Licencja Pro", "Zdobądź najwyższą licencję trenerską.")
    val EX_INTERNATIONAL = Achievement("Były reprezentant kraju", "Przeszłość piłkarska: reprezentant kraju (wybór w kreatorze).")

    val ALL = listOf(FIRST_WIN, FIRST_TROPHY, FIRST_STEP, CLIMB, CHAMPION, DOMESTIC_CUP, WINTER, EUROPE, ELITE, THREE_COUNTRIES,
        TEN_TROPHIES, MATCHES_100, MATCHES_500, LOYAL, NATIONAL, POLYGLOT, PRO, EX_INTERNATIONAL)
}
