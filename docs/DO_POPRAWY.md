# Do poprawy

Lista narastająca: rzeczy znalezione w trakcie prac, do załatwienia na etapie łatania błędów (po zakończeniu planu).
Punkt znika dopiero po poprawieniu i sprawdzeniu. Funkcje zaplanowane w kolejnych etapach planu (reprezentacja gracza,
dodatki do meczu na żywo, kalendarz, szlif) nie są tu powtarzane.

## Balans i ekonomia

1. Salda w Premier League rosną (średnio 91 → 140 mln € w 3 lata). W rzeczywistości kluby Premier League łącznie tracą pieniądze.
2. LaLiga rośnie podobnie (48 → 109 mln € w 4 lata).
3. Saldo Ekstraklasy rośnie szybciej niż wcześniej (1,8 → 6,1 mln € w 3 lata), jeden klub doszedł do ok. 51 mln €. Nie sprawdzono, czy to skutek morale i wypożyczeń.
4. I liga: pensje 72–76% przychodu, 3–5 klubów z 18 na minusie (do sprawdzenia, czy to nie za dużo).
5. Poziom najwyższych lig powoli rośnie (Ekstraklasa 112 → 117, Premier League 143 → 149 w 5 lat).
6. Reprezentacja Polski jest w rankingu Elo za wysoko (5.–10. miejsce, w rzeczywistości ok. 30.).
7. Ekstraklasa: w jednym przebiegu ten sam klub zdobył 3 tytuły z rzędu (w innych 3–4 różnych mistrzów) – do obserwacji na kilku ziarnach.
8. Prośby o transfer: ok. 6% seniorów, lekko rośnie (2,4 → 2,9 tys. w 3 lata) – do obserwacji w dłuższej symulacji.
9. Pojedyncze atrybuty mają po normalizacji mały wpływ na wynik (+4 w jednym atrybucie: 0,0–0,2 gola różnicy na mecz).

## Uproszczenia w symulacji

10. Kartki z lig i pucharów liczą się razem do zawieszeń.
11. Gole w dogrywce nie mają strzelców.
12. 10 klubów z niższych lig do Pucharu Polski jest losowanych zamiast eliminacji regionalnych.
13. W lidze tła (kraje nieaktywne) nie ma kartek ani kontuzji.
14. AI nie korzysta z opcji wykupu (jej wypożyczenia są bez opcji); premie warunkowe pojawiają się tylko w transferach z udziałem gracza.
15. Odpraw używa tylko gracz; menedżerowie AI ich nie robią. Kara za brak znajomości języka dotyczy tylko menedżera gracza.
16. Odprawa w przerwie działa tylko w meczu oglądanym na żywo (przy „Wynik od razu” jest tylko odprawa przed meczem).

22. Reprezentacja: brak dowołań w trakcie okna – kontuzjowanego powołanego nikt nie zastępuje (gdy w kadrze zostaje mniej niż 16 zdolnych do gry, asystent dobiera zawodników spoza kadry).
23. Reprezentacja: gracz ustawia tylko formację i skład; instrukcji zespołowych i poleceń warunkowych dla kadry nie ma (gra z domyślnymi).
24. Reprezentacja: powołania nie wpływają na morale zawodników ani nie wywołują reakcji klubów (np. prośby o oszczędzanie zawodnika).

## Aplikacja

17. Nabór do U19 klubu gracza jest automatyczny (AI wybiera), a według dokumentu wybór należy do gracza.
18. Nowa gra nadpisuje poprzedni zapis (jeden slot, brak kopii).
19. Po „Zakończ” w meczu na żywo gra dolicza resztę dnia w tle; czas czekania nie był mierzony na telefonie.
20. Nowe ekrany (morale, wypożyczenia, premie, zarząd, odprawy, powołania i skład reprezentacji) nie były sprawdzane na telefonie ani emulatorze – tylko kompilacja i test przepływu ekranów.

## Wydajność

21. Najdłuższy tydzień gry urósł do ok. 7,5 s na komputerze (wcześniej ok. 6,5 s); średnio 2,7 s.
