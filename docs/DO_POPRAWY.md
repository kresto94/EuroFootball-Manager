# Do poprawy

Lista narastająca: rzeczy znalezione w trakcie prac, do załatwienia na etapie łatania błędów (po zakończeniu planu).
Punkt znika dopiero po poprawieniu i sprawdzeniu. Funkcje zaplanowane w kolejnych etapach planu (reprezentacja gracza,
dodatki do meczu na żywo, kalendarz, szlif) nie są tu powtarzane.

## Balans i ekonomia

2. LaLiga nadal rośnie, choć wolniej: 49 → 64 → 58 → 67 → 76 mln € w 4 lata (przebieg z 21.12). Premier League po zmianie kosztów operacyjnych i płac klubów z nadwyżką: 91 → 93 → 101 → 107 → 109 mln € (wcześniej do 214).
42. Championship: saldo 10,6 → 38,8 mln € w 4 lata (rzeczywiste kluby Championship tracą pieniądze).
3. Saldo Ekstraklasy: w ostatnim przebiegu 1,8 → 5,1 → 4,9 → 4,2 → 3,4 mln € (stabilnie), wcześniej jeden klub doszedł do ok. 51 mln € – do obserwacji na kilku ziarnach.
4. I liga: pensje 62–73% przychodu, w 4. roku 6 klubów z 18 na minusie (wcześniej 3–5) – do sprawdzenia, czy to nie za dużo.
5. Poziom najwyższych lig powoli rośnie (Ekstraklasa 112 → 114, Premier League 143 → 147 w 4 lata; wcześniej 117 i 149 w 5 lat).
38. Liczba juniorów (U19) w klubach rośnie: 15,6 tys. → 21,4 tys. w 4 lata, przy stałej liczbie seniorów (limit 12 na klub ogranicza wzrost) – do obserwacji.
7. Ekstraklasa: w jednym przebiegu ten sam klub zdobył 3 tytuły z rzędu (w innych 3–4 różnych mistrzów) – do obserwacji na kilku ziarnach.
8. Prośby o transfer: ok. 6% seniorów, lekko rośnie (2,4 → 2,9 tys. w 3 lata) – do obserwacji w dłuższej symulacji.
9. Pojedyncze atrybuty mają po normalizacji mały wpływ na wynik (+4 w jednym atrybucie: 0,0–0,2 gola różnicy na mecz).

## Uproszczenia w symulacji

13. W lidze tła (kraje nieaktywne) nie ma kartek ani kontuzji.
14. AI nie korzysta z opcji wykupu (jej wypożyczenia są bez opcji); premie warunkowe pojawiają się tylko w transferach z udziałem gracza.
15. Odpraw używa tylko gracz; menedżerowie AI ich nie robią. Kara za brak znajomości języka dotyczy tylko menedżera gracza.
16. Odprawa w przerwie działa tylko w meczu oglądanym na żywo (przy „Wynik od razu” jest tylko odprawa przed meczem).

23. Reprezentacja: gracz ustawia tylko formację i skład; instrukcji zespołowych i poleceń warunkowych dla kadry nie ma (gra z domyślnymi).
24. Reprezentacja: powołania nie wywołują reakcji klubów (np. prośby o oszczędzanie zawodnika); dowołania w kadrze gracza robi tylko asystent.
25. Mecz na żywo: zmiana ustawienia tylko między 3 formacjami; AI nigdy nie zmienia ustawienia w trakcie meczu (tylko nastawienie i zmiany).
29. Turnieje zimowe: kluby z krajów spoza trzech turniejów (np. Niemcy, Hiszpania, Anglia) nie grają zimą nic; kluby AI nie biorą też udziału w obozach ani sparingach.
34. Nawyki z generatora podnoszą liczbę goli o ok. 6% (2,54 → 2,70 na mecz w 300 meczach Ekstraklasy) i strzałów o ok. 9%; sprawdzone na jednym ziarnie.
35. Test silnika „lepszy menedżer zmienia wynik” jest wrażliwy na każdą zmianę silnika (±2% siły na 40 meczach) – może losowo nie przejść po kolejnych zmianach.
26. „Tylko akcje”: klipy wybierane po rodzaju zdarzenia (każdy strzał), bez oceny groźności akcji; przy wielu strzałach mecz trwa dłużej (do ok. 4 minut).

## Aplikacja

19. Po „Zakończ” w meczu na żywo gra dolicza resztę dnia w tle; czas czekania nie był mierzony na telefonie.
20. Nowe ekrany (morale, wypożyczenia, premie, zarząd, odprawy, powołania i skład reprezentacji) nie były sprawdzane na telefonie ani emulatorze – tylko kompilacja i test przepływu ekranów.
27. Powtórki: numery i obecność zawodników na boisku są z chwili oglądania, nie z chwili akcji (po zmianie w powtórce widać numer zmiennika); brak zwolnionego tempa i przybliżenia.
28. „Tylko akcje” i powtórki nie były sprawdzane na telefonie (czas liczenia meczu w tle, płynność odtwarzania).

31. Eliminacje regionalne i turnieje zimowe sprawdzone tylko testami silnika, nie na telefonie.
36. Etap 7 (sloty, kopie, eksport/import, osiągnięcia, galeria sław, nowa kariera, edytor nazw, nawyki, grupy mentorskie, samouczek) sprawdzony testami silnika, testem logiki zapisu na JVM i testem przepływu ekranów – nie na telefonie. Eksport/import przez systemowe okno plików nie jest objęty żadnym testem.
39. Nabór do U19, tabele grup turniejów zimowych, dowołania i morale po powołaniach sprawdzone testami silnika i kompilacją – nie na telefonie.
41. Przekwalifikowanie na nową pozycję (karta zawodnika) i grupy mentorskie w klubach AI sprawdzone testami silnika i kompilacją – nie na telefonie. Kluby AI nie przekwalifikowują zawodników.
40. Kreator menedżera: „+” nie dodawał punktu po wcześniejszym „−” (wykryte testem ekranów). Po zmianie obsługi „+” i dodatkowej obsłudze kolejki w teście przechodzi, ale nie wiadomo, która z dwóch zmian usunęła przyczynę – do sprawdzenia na telefonie.

## Wydajność

21. Najdłuższy tydzień gry: ok. 7,1–7,5 s na komputerze (wcześniej ok. 6,5 s); średnio 2,7–2,8 s.
