# Do poprawy

Lista narastająca: rzeczy znalezione w trakcie prac, do załatwienia na etapie łatania błędów (po zakończeniu planu).
Punkt znika dopiero po poprawieniu i sprawdzeniu. Funkcje zaplanowane w kolejnych etapach planu (reprezentacja gracza,
dodatki do meczu na żywo, kalendarz, szlif) nie są tu powtarzane.

## Balans i ekonomia

2. LaLiga nadal rośnie, choć wolniej: 49 → 64 → 58 → 67 → 76 mln € w 4 lata (przebieg z 21.12). Premier League po zmianie kosztów operacyjnych i płac klubów z nadwyżką: 91 → 93 → 101 → 107 → 109 mln € (wcześniej do 214). W kolejnym przebiegu (21.12, inne zmiany w AI) 91 → 74 → 85 → 101 → 146 mln € – rozrzut między przebiegami duży, do obserwacji.
42. Championship: po podniesieniu docelowych płac w drugich ligach (zależnie od różnicy w pieniądzach z TV) saldo 10,6 → 21,9 → 15,7 → 22,7 → 16,3 mln € w 4 lata, 5 z 24 klubów na minusie (wcześniej do 38,8 mln €). Lepiej, ale realnie większość klubów Championship traci pieniądze.
3. Saldo Ekstraklasy: w ostatnim przebiegu 1,8 → 5,1 → 4,9 → 4,2 → 3,4 mln € (stabilnie), wcześniej jeden klub doszedł do ok. 51 mln € – do obserwacji na kilku ziarnach.
4. I liga: w 4. roku 7 klubów z 18 na minusie (przebieg z 21.12; wcześniej 3–6), saldo średnio 252 tys. € – do sprawdzenia, czy to nie za dużo.
5. Poziom najwyższych lig powoli rośnie (Ekstraklasa 112 → 114, Premier League 143 → 147 w 4 lata; wcześniej 117 i 149 w 5 lat).
38. Juniorzy (U19): 15,6 tys. → 20,3 tys. w 4 lata, ale średnio 11,8 na klub, czyli poniżej limitu 12 (wcześniej 12,4). Wzrost to dochodzenie od 9 na klub na starcie do limitu – do obserwacji, czy się zatrzyma.
7. Ekstraklasa: w jednym przebiegu ten sam klub zdobył 3 tytuły z rzędu (w innych 3–4 różnych mistrzów) – do obserwacji na kilku ziarnach.
8. Prośby o transfer: ok. 6% seniorów, lekko rośnie (2,4 → 2,9 tys. w 3 lata) – do obserwacji w dłuższej symulacji.
9. Pojedyncze atrybuty mają po normalizacji mały wpływ na wynik (+4 w jednym atrybucie: 0,0–0,2 gola różnicy na mecz).

## Uproszczenia w symulacji

16. Odprawa w przerwie działa tylko w meczu oglądanym na żywo (przy „Wynik od razu” jest tylko odprawa przed meczem).

24. Reprezentacja: powołania nie wywołują reakcji klubów (np. prośby o oszczędzanie zawodnika); dowołania w kadrze gracza robi tylko asystent.
34. Nawyki z generatora podnoszą liczbę goli o ok. 6% (2,54 → 2,70 na mecz w 300 meczach Ekstraklasy) i strzałów o ok. 9%; sprawdzone na jednym ziarnie.
35. Test silnika „lepszy menedżer zmienia wynik” jest wrażliwy na każdą zmianę silnika (±2% siły na 40 meczach) – może losowo nie przejść po kolejnych zmianach.

## Aplikacja

19. Po „Zakończ” w meczu na żywo gra dolicza resztę dnia w tle; czas czekania nie był mierzony na telefonie.
20. Nowe ekrany (morale, wypożyczenia, premie, zarząd, odprawy, powołania i skład reprezentacji) nie były sprawdzane na telefonie ani emulatorze – tylko kompilacja i test przepływu ekranów.
27. Powtórki: jest zwolnione tempo ostatnich 4,5 s gola i ustawienie z chwili akcji; nie ma przybliżenia (zoom) na akcję.
28. „Tylko akcje” i powtórki nie były sprawdzane na telefonie (czas liczenia meczu w tle, płynność odtwarzania). Dotyczy też instrukcji kadry (nastawienie, pressing) i zwolnionego tempa powtórek.

31. Eliminacje regionalne i turnieje zimowe sprawdzone tylko testami silnika, nie na telefonie.
36. Etap 7 (sloty, kopie, eksport/import, osiągnięcia, galeria sław, nowa kariera, edytor nazw, nawyki, grupy mentorskie, samouczek) sprawdzony testami silnika, testem logiki zapisu na JVM i testem przepływu ekranów – nie na telefonie. Eksport/import przez systemowe okno plików nie jest objęty żadnym testem.
39. Nabór do U19, tabele grup turniejów zimowych, dowołania i morale po powołaniach sprawdzone testami silnika i kompilacją – nie na telefonie.
43. Menedżerowie AI: kara językowa uproszczona (stałe 90%, bez nauki języka), odpraw w przerwie AI nie robi.
44. „Tylko akcje” (filtr niegroźnych strzałów), 6 ustawień, zmiana ustawienia przez AI, odprawy AI, kartki i urazy w lidze tła, wykupy i premie AI – sprawdzone testami silnika i kompilacją, nie na telefonie; liczby klipów na mecz nie mierzono.
45. Sparingi zimowe przydziela gra; gracz nie umawia sam rywali ani terminów i nie ma obozów przygotowawczych.
46. GitHub Actions nie uruchamia budowania od 21.12 (komunikat GitHuba: nieudana płatność albo limit wydatków na koncie). Releases → Najnowsza wersja zostaje na commicie 5b8a34b (sesja Claude nie może edytować wydań); nowsze APK budowane lokalnie. Test przepływu ekranów (Robolectric) od tej pory nie był uruchamiany.
41. Przekwalifikowanie na nową pozycję (karta zawodnika) i grupy mentorskie w klubach AI sprawdzone testami silnika i kompilacją – nie na telefonie. Kluby AI nie przekwalifikowują zawodników.
40. Kreator menedżera: „+” nie dodawał punktu po wcześniejszym „−” (wykryte testem ekranów). Po zmianie obsługi „+” i dodatkowej obsłudze kolejki w teście przechodzi, ale nie wiadomo, która z dwóch zmian usunęła przyczynę – do sprawdzenia na telefonie.

## Wydajność

21. Najdłuższy tydzień gry: ok. 7,1–7,5 s na komputerze (wcześniej ok. 6,5 s); średnio 2,7–2,8 s.
