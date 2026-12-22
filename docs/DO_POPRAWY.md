# Do poprawy

Lista narastająca: rzeczy znalezione w trakcie prac, do załatwienia na etapie łatania błędów (po zakończeniu planu).
Punkt znika dopiero po poprawieniu i sprawdzeniu. Funkcje zaplanowane w kolejnych etapach planu (reprezentacja gracza,
dodatki do meczu na żywo, kalendarz, szlif) nie są tu powtarzane.

## Balans i ekonomia

2. Premier League: saldo średnio 91 → 112 → 131 → 176 → 249 → 243 → 212 → 242 mln € w 7 lat (przebieg z 22.12 po ustabilizowaniu poziomu świata i podniesieniu limitu poziomu płac do 5,0). Przestaje rosnąć po 4–5 latach, ale zatrzymuje się wysoko: pojedyncze kluby mają 350–470 mln €.
42. Championship: w 7-letnim przebiegu z 22.12 część klubów na minusie (do 1/3), średnie saldo dodatnie – realnie większość klubów Championship traci pieniądze, gra jest łagodniejsza.
3. Ekstraklasa: mistrz i wicemistrz dochodzą okresowo do 25–35 mln € (puchary), reszta kilka mln € – czołówka ucieka finansowo, ale poziomem tylko o kilka punktów; mistrzowie w 7 latach: WLO, ZIE, WLO, ZIE, WLO, SKR, ZIE.
4. Niższe ligi polskie: pensje 69–77% przychodu (wcześniej do 128%), ale w III i IV lidze ok. połowa klubów kończy sezon z lekkim minusem (saldo średnio ok. 0) – do obserwacji.
9. Pojedyncze atrybuty mają po normalizacji mały wpływ na wynik (+4 w jednym atrybucie: 0,0–0,2 gola różnicy na mecz).

## Aplikacja

19. Po „Zakończ” w meczu na żywo gra dolicza resztę dnia w tle; czas czekania nie był mierzony na telefonie.
20. Nowe ekrany (morale, wypożyczenia, premie, zarząd, odprawy, powołania i skład reprezentacji) nie były sprawdzane na telefonie ani emulatorze – tylko kompilacja i test przepływu ekranów.
28. „Tylko akcje” i powtórki nie były sprawdzane na telefonie (czas liczenia meczu w tle, płynność odtwarzania). Dotyczy też instrukcji kadry (nastawienie, pressing) oraz zwolnionego tempa i przybliżenia w powtórkach.
31. Eliminacje regionalne i turnieje zimowe sprawdzone tylko testami silnika, nie na telefonie.
36. Etap 7 (sloty, kopie, eksport/import, osiągnięcia, galeria sław, nowa kariera, edytor nazw, nawyki, grupy mentorskie, samouczek) sprawdzony testami silnika, testem logiki zapisu na JVM i testem przepływu ekranów – nie na telefonie. Eksport/import przez systemowe okno plików nie jest objęty żadnym testem.
39. Nabór do U19, tabele grup turniejów zimowych, dowołania i morale po powołaniach sprawdzone testami silnika i kompilacją – nie na telefonie.
43. Reprezentacje AI i asystent gracza robią odprawy w przerwie, a menedżerowie AI uczą się języka (pełna skuteczność po ok. 1,5 roku) – sprawdzone testami silnika, nie na telefonie.
44. „Tylko akcje” (filtr niegroźnych strzałów), 6 ustawień, zmiana ustawienia przez AI (asystent nie rusza ustawienia zmienionego przez gracza), odprawy AI, kartki i urazy w lidze tła, wykupy i premie AI – sprawdzone testami silnika i kompilacją, nie na telefonie; liczby klipów na mecz nie mierzono.
45. Sparingi i obozy przygotowawcze (krajowy, zagraniczny): umawianie sparingu sprawdzone testem przepływu ekranów na CI, obozy testem silnika – oba nie na telefonie.
47. Reprezentacja: prośby klubów i zamiany w kadrze sprawdzone testami silnika i kompilacją, nie na telefonie. Skarga klubu kosztuje tylko zaufanie federacji (bez wpływu na relacje z klubem, których gra nie modeluje).
41. Przekwalifikowanie na nową pozycję (karta zawodnika) i grupy mentorskie oraz przekwalifikowania w klubach AI (gdy brakuje zawodnika na pozycji) – sprawdzone testami silnika; karta zawodnika otwierana w teście przepływu ekranów, nie na telefonie.
40. Kreator menedżera: „+” nie dodawał punktu po wcześniejszym „−” (wykryte testem ekranów). Po zmianie obsługi „+” i dodatkowej obsłudze kolejki w teście przechodzi, ale nie wiadomo, która z dwóch zmian usunęła przyczynę – do sprawdzenia na telefonie.

## Wydajność

21. Najdłuższy tydzień gry: 8,2 s na komputerze (wcześniej 23 s przez sparingi zimowe liczone pełnym silnikiem), średnio 3,4 s; na telefonie nie mierzone (limit gracza: 45 s).
