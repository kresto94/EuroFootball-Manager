# Do poprawy

Lista narastająca: rzeczy znalezione w trakcie prac, do załatwienia na etapie łatania błędów (po zakończeniu planu).
Punkt znika dopiero po poprawieniu i sprawdzeniu. Funkcje zaplanowane w kolejnych etapach planu (reprezentacja gracza,
dodatki do meczu na żywo, kalendarz, szlif) nie są tu powtarzane.

Balans sprawdza `balance-harness audit 7 <ziarno>`: 7 sezonów całego świata, wskaźniki co rok i werdykt według stałych
kryteriów (dryf poziomu lig ≤ 4 pkt, gotówka czołowych lig ≤ 0,6 rocznego przychodu, pensje 50–75% w czołowych ligach
i 50–85% w Polsce, na minusie ≤ 25% klubów w Polsce i ≤ 40% w drugich ligach, co najmniej 3 różnych mistrzów w 7 latach).
Ostatni pomiar (22.12): 3 światy (ziarna 2026, 7, 99), po 5, 2 i 3 niespełnione kryteria; przed poprawkami z 22.12
było ich 12 na jednym świecie.

## Balans i ekonomia

3. Ekstraklasa: w jednym z trzech światów ten sam klub zdobył 6 tytułów w 7 sezonach (saldo do 43 mln € przy średniej 5 mln €). W pozostałych dwóch po 5–6 różnych mistrzów. Próba z 22.12 (ambitne gwiazdy proszą o transfer do mocniejszych lig) nie pomogła: w Polsce bez zmian, a w Anglii i Niemczech pojawili się dominatorzy (5 tytułów z rzędu), bo bogate kluby tanio skupowały gwiazdy z listy transferowej. Zmiana cofnięta. Następne podejście: sprzedaż gwiazd tylko do klubów z innych krajów, bez obniżki ceny.
4. Niższe ligi polskie: II liga kończy rok z 22–28% klubów na minusie (cel ≤ 25%), pensje 68–71% przychodu mimo docelowych 62%. III i IV liga 15–18% na minusie (wcześniej do 53% w IV lidze). Próba z 22.12 (zakaz kupowania za odstępne przy ujemnym saldzie, węższy limit płac) dała 28–33%, czyli bez poprawy, więc cofnięta. Przyczyna leży raczej w kontraktach przenoszonych przy spadku z I ligi niż w zakupach.
42. Championship: na minusie 13–17% klubów, średnie saldo dodatnie. W rzeczywistości większość klubów Championship traci pieniądze, więc gra jest łagodniejsza. To świadomy wybór, do decyzji, czy zaostrzać.
49. Poziom lig w 7 latach: czołowe ligi (LaLiga, Bundesliga, Ligue 1, Serie A) tracą 4–5 pkt (granica kryterium to 4), 2. Bundesliga zyskuje 6,7 pkt w jednym z trzech światów, I–III liga polska do +4,4. Wcześniej IV liga zyskiwała 13,7 pkt, a czołowe ligi traciły do 6,4.

## Aplikacja

Sprawdzone 22.12 na emulatorze (Android 11, bez przyspieszenia sprzętowego): kreator menedżera, wybór klubu, pulpit, kadra, karta zawodnika, przekwalifikowanie, skład (boisko i ławka), taktyka, trening, akademia, rynek z ofertą, puchary, sparing, obóz, finanse, stadion, sztab, herb, kariera z osiągnięciami, edytor nazw, galeria sław, zapis, menu główne, eksport i import zapisu przez systemowe okno plików, ekran startowy w orientacji poziomej.

19. Po „Zakończ” w meczu na żywo gra dolicza resztę dnia w tle; czas czekania nie był mierzony na telefonie.
20. Ekrany wypożyczeń, premii transferowych, odpraw oraz powołań i składu reprezentacji nie były sprawdzane na telefonie. Okno rozmowy o morale, okno wypożyczenia i prośba do zarządu przechodzą test przepływu ekranów.
28. „Tylko akcje” i powtórki nie były sprawdzane na telefonie (czas liczenia meczu w tle, płynność odtwarzania, zwolnione tempo i przybliżenie). Przełączanie „Tylko akcje”, okna taktyki, statystyk, zmian i powtórek goli przechodzą test przepływu ekranów.
31. Eliminacje regionalne i turnieje zimowe sprawdzone tylko testami silnika, nie na telefonie.
36. Etap 7: nie sprawdzono na emulatorze przywracania kopii zapisu i nowej kariery po emeryturze.
39. Nabór do U19, tabele grup turniejów zimowych, dowołania i morale po powołaniach sprawdzone testami silnika i kompilacją, nie na telefonie.
41. Grupy mentorskie i przekwalifikowania w klubach AI sprawdzone tylko testami silnika (samo rozpoczęcie przekwalifikowania sprawdzone na emulatorze).
43. Reprezentacje AI i asystent gracza robią odprawy w przerwie, a menedżerowie AI uczą się języka (pełna skuteczność po ok. 1,5 roku). Sprawdzone testami silnika, nie na telefonie.
44. „Tylko akcje” (filtr niegroźnych strzałów), 6 ustawień, zmiana ustawienia przez AI, odprawy AI, kartki i urazy w lidze tła, wykupy i premie AI sprawdzone testami silnika i kompilacją, nie na telefonie; liczby klipów na mecz nie mierzono.
47. Reprezentacja: prośby klubów i zamiany w kadrze sprawdzone testami silnika i kompilacją, nie na telefonie. Skarga klubu kosztuje tylko zaufanie federacji (bez wpływu na relacje z klubem, których gra nie modeluje).
50. Mecz na żywo i „Dalej” do dnia meczu nie były sprawdzone na emulatorze (bez przyspieszenia sprzętowego tydzień gry trwał ponad 10 minut). Oba przechodzą test przepływu ekranów w pionie i w poziomie (ekran 891×411 dp, wszystkie zakładki, mecz na żywo z taktyką i statystykami, wynik). Płynności animacji na telefonie test nie sprawdza.

## Wersja na Windowsa

52. Wersja na Windowsa (od 22.12): instalator i plik .exe nie mają podpisu cyfrowego, więc Windows SmartScreen przy pierwszym uruchomieniu pokaże ostrzeżenie „System Windows ochronił ten komputer” (trzeba kliknąć „Więcej informacji” → „Uruchom mimo to”). Podpis wymaga płatnego certyfikatu.
53. Wersja na Windowsa: przejście przez grę sprawdzone testem w oknie (Linux i Windows w CI), nie ręcznie na komputerze z Windowsem. Do sprawdzenia: wygląd czcionek, skalowanie przy powiększeniu ekranu 125–150%, okno eksportu i importu, Esc jako Wstecz, zapis przy zamknięciu okna. Ekrany są te same co na telefonie w poziomie; na dużym monitorze zostaje dużo pustego miejsca po bokach.

## Wydajność

21. Najdłuższy tydzień gry: 9,0 s na komputerze, średnio 3,8 s (pomiar 22.12, jeden proces; wcześniej 8,2 s i 3,4 s); na telefonie nie mierzone (limit gracza: 45 s).
