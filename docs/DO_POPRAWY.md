# Do poprawy

Lista narastająca: rzeczy znalezione w trakcie prac, do załatwienia na etapie łatania błędów (po zakończeniu planu).
Punkt znika dopiero po poprawieniu i sprawdzeniu. Funkcje zaplanowane w kolejnych etapach planu (reprezentacja gracza,
dodatki do meczu na żywo, kalendarz, szlif) nie są tu powtarzane.

## Balans i ekonomia

2. Premier League nadal gromadzi gotówkę: saldo średnio 91 → 103 → 108 → 130 → 137 mln € w 4 lata (przebieg z 21.12 po hamulcach płacowych), czołowe kluby 130–200 mln €. Rozrzut między przebiegami duży (wcześniej 109 i 146 mln € w 4. roku). LaLiga wcześniej 49 → 76 mln €.
42. Championship: po hamulcach płacowych AI (limit pensji przy zakupie zależny od ligi, przedłużenia bez podwyżek ponad celem) saldo 10,6 → 16,2 → 19,4 → 16,9 → 25,6 mln €, w 4. roku 4 z 24 klubów na minusie (wcześniej 5–7), pensje/przychód ok. 70%. Realnie większość klubów Championship traci pieniądze – gra jest łagodniejsza.
3. Ekstraklasa: saldo średnio 1,8 → 3,7 → 3,3 → 6,7 → 5,4 mln €; mistrz i wicemistrz dochodzą do 26–68 mln € (puchary), reszta 2–7 mln € – czołówka ucieka finansowo, ale poziomem tylko o kilka punktów (136/135/127/123).
4. I liga: po hamulcach płacowych w 4. roku 4 kluby z 18 na minusie (wcześniej 6–7), saldo średnio 183 tys. €, pensje rosną 17 → 34 tys. €/tydz. (poziom płac 1,7–1,8) – do obserwacji w dłuższej symulacji.
5. Poziom najwyższych lig powoli rośnie (czołówka Ekstraklasy 127 → 136, Premier League 153 → 161 w 4 lata).
38. Juniorzy (U19): 15,6 tys. → 20,3 tys. w 4 lata, ale średnio 11,8 na klub, czyli poniżej limitu 12 (wcześniej 12,4). Wzrost to dochodzenie od 9 na klub na starcie do limitu – do obserwacji, czy się zatrzyma.
7. Ekstraklasa: mistrzowie w ostatnim przebiegu RDK, WLO, ZIE, WLO – kilku różnych, ale dwa kluby z pucharowymi pieniędzmi odjeżdżają reszcie (do obserwacji).
8. Prośby o transfer: ok. 6% seniorów, lekko rośnie (2,4 → 2,9 tys. w 3 lata) – do obserwacji w dłuższej symulacji.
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
45. Sparingi: gracz umawia je sam (termin i rywal), mecz na stadionie gospodarza z biletami (ok. 1/3 zainteresowania meczem ligowym, karnety nie obowiązują). Nie ma obozów przygotowawczych. Umawianie sprawdzone testem przepływu ekranów na CI, nie na telefonie.
47. Reprezentacja: prośby klubów i zamiany w kadrze sprawdzone testami silnika i kompilacją, nie na telefonie. Skarga klubu kosztuje tylko zaufanie federacji (bez wpływu na relacje z klubem, których gra nie modeluje).
41. Przekwalifikowanie na nową pozycję (karta zawodnika) i grupy mentorskie oraz przekwalifikowania w klubach AI (gdy brakuje zawodnika na pozycji) – sprawdzone testami silnika; karta zawodnika otwierana w teście przepływu ekranów, nie na telefonie.
40. Kreator menedżera: „+” nie dodawał punktu po wcześniejszym „−” (wykryte testem ekranów). Po zmianie obsługi „+” i dodatkowej obsłudze kolejki w teście przechodzi, ale nie wiadomo, która z dwóch zmian usunęła przyczynę – do sprawdzenia na telefonie.

## Wydajność

21. Najdłuższy tydzień gry: ok. 7,1–7,5 s na komputerze, średnio 2,7–2,8 s; na telefonie nie mierzone (limit gracza: 45 s).
