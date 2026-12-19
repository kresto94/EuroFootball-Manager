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

11. Gole w dogrywce nie mają strzelców.
13. W lidze tła (kraje nieaktywne) nie ma kartek ani kontuzji.
14. AI nie korzysta z opcji wykupu (jej wypożyczenia są bez opcji); premie warunkowe pojawiają się tylko w transferach z udziałem gracza.
15. Odpraw używa tylko gracz; menedżerowie AI ich nie robią. Kara za brak znajomości języka dotyczy tylko menedżera gracza.
16. Odprawa w przerwie działa tylko w meczu oglądanym na żywo (przy „Wynik od razu” jest tylko odprawa przed meczem).

22. Reprezentacja: brak dowołań w trakcie okna – kontuzjowanego powołanego nikt nie zastępuje (gdy w kadrze zostaje mniej niż 16 zdolnych do gry, asystent dobiera zawodników spoza kadry).
23. Reprezentacja: gracz ustawia tylko formację i skład; instrukcji zespołowych i poleceń warunkowych dla kadry nie ma (gra z domyślnymi).
24. Reprezentacja: powołania nie wpływają na morale zawodników ani nie wywołują reakcji klubów (np. prośby o oszczędzanie zawodnika).
25. Mecz na żywo: zmiana ustawienia tylko między 3 formacjami; AI nigdy nie zmienia ustawienia w trakcie meczu (tylko nastawienie i zmiany).
29. Turnieje zimowe: kluby z krajów spoza trzech turniejów (np. Niemcy, Hiszpania, Anglia) nie grają zimą nic; kluby AI nie biorą też udziału w obozach ani sparingach.
30. Turnieje zimowe: w zakładce Puchary widać mecze i zwycięzcę, ale nie tabele grup.
32. Mentoring i nauka nawyków tylko u gracza; kluby AI nie tworzą grup mentorskich ani nie uczą nawyków (AI ma tylko nawyki z generatora i od mentorów gracza).
33. Brak przekwalifikowania zawodnika na nową pozycję (opisane w dokumencie, nie zrobione).
34. Nawyki z generatora podnoszą liczbę goli o ok. 6% (2,54 → 2,70 na mecz w 300 meczach Ekstraklasy) i strzałów o ok. 9%; sprawdzone na jednym ziarnie.
35. Test silnika „lepszy menedżer zmienia wynik” jest wrażliwy na każdą zmianę silnika (±2% siły na 40 meczach) – może losowo nie przejść po kolejnych zmianach.
26. „Tylko akcje”: klipy wybierane po rodzaju zdarzenia (każdy strzał), bez oceny groźności akcji; przy wielu strzałach mecz trwa dłużej (do ok. 4 minut).

## Aplikacja

17. Nabór do U19 klubu gracza jest automatyczny (AI wybiera), a według dokumentu wybór należy do gracza.
19. Po „Zakończ” w meczu na żywo gra dolicza resztę dnia w tle; czas czekania nie był mierzony na telefonie.
20. Nowe ekrany (morale, wypożyczenia, premie, zarząd, odprawy, powołania i skład reprezentacji) nie były sprawdzane na telefonie ani emulatorze – tylko kompilacja i test przepływu ekranów.
27. Powtórki: numery i obecność zawodników na boisku są z chwili oglądania, nie z chwili akcji (po zmianie w powtórce widać numer zmiennika); brak zwolnionego tempa i przybliżenia.
28. „Tylko akcje” i powtórki nie były sprawdzane na telefonie (czas liczenia meczu w tle, płynność odtwarzania).

31. Eliminacje regionalne i turnieje zimowe sprawdzone tylko testami silnika, nie na telefonie.
37. Proces: test przepływu ekranów na GitHubie był ustawiony tak, że jego błąd nie zmieniał statusu przebiegu (zielony mimo błędu); przez to od commita 9cec221 do bfdced6 test nie przechodził, a było to raportowane jako zaliczone. Status poprawiony – od teraz błąd testu oznacza czerwony przebieg.
36. Etap 7 (sloty, kopie, eksport/import, osiągnięcia, galeria sław, nowa kariera, edytor nazw, nawyki, grupy mentorskie, samouczek) sprawdzony testami silnika, testem logiki zapisu na JVM i testem przepływu ekranów – nie na telefonie. Eksport/import przez systemowe okno plików nie jest objęty żadnym testem.

## Wydajność

21. Najdłuższy tydzień gry urósł do ok. 7,5 s na komputerze (wcześniej ok. 6,5 s); średnio 2,7 s.
