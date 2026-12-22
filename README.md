# EuroFootball Manager

Offline menedżer piłkarski na Androida łączący pomysły z Football Managera (negocjacje, sztab, taktyka) i Sokkera (rozbudowa stadionu, przejrzysty trening). Świat jest generowany losowo przy każdej nowej grze; kluby mają zmyślone nazwy w prawdziwych miastach, nawiązujące do przydomków, barw lub historii prawdziwych klubów (np. Kolejarz Poznań, Gwardia Warszawa).

Pełny projekt gry: [`docs/GDD.md`](docs/GDD.md).

## Stan

Fazy 1–8 z planu: silnik, świat, sezony, trening i akademia, transfery, kontrakty, negocjacje, sztab, finanse, stadion i zarząd, puchary krajowe i europejskie, reprezentacje, kariera menedżera oraz pierwsza grywalna wersja aplikacji na Androida.

| Moduł | Zawartość |
|---|---|
| `core-model` | Zawodnik (20 atrybutów + 6 ukrytych), pozycje, ocena na pozycji (CA), kluby, ligi, kraje, poziomy symulacji; kontrakty, licencje, sztab (9 ról), agenci, pensje i wartości rynkowe (`Economy`); stadion z trybunami, sektorami i obiektami, księga finansowa, kredyty, sponsorzy, typ właściciela |
| `core-gen` | Generator świata: Polska (254 kluby, 5 poziomów) i 48 krajów z `data/countries/countries.json` (razem 1726 klubów, ok. 60 tys. zawodników), kadry 23–28 + akademia U19, sztab (ok. 24 tys. osób), agenci, kontrakty, stadiony (pojemność, typy miejsc, obiekty, kultura kibicowska kraju) i finanse startowe |
| `core-sim` | Silnik meczu z ciągłym ruchem (krok 0,1 s, boisko 105×68 m), mapa taktyczna 7×5 stref, tryby FULL / COARSE; spalone, faule, kartki, karne, rzuty wolne i rożne, kontuzje, zmęczenie; zmiany na żywo (`LiveMatch`), polecenia warunkowe i asystent |
| `core-season` | Terminarze (każdy z każdym), kalendarz (jesień–wiosna / wiosna–jesień, przerwa zimowa), tabele, szybki model meczu, awanse, spadki i baraże; tydzień liczony dzień po dniu (regeneracja, urazy, zawieszenia, rotacja zmęczonych), mecze danego dnia równolegle; trening i regres z wiekiem, szkółka, nabór 1 kwietnia, emerytury i uzupełnianie kadr 1 lipca; „Dalej” do najbliższego zdarzenia (`continueGame`), skrzynka wiadomości; rynek transferowy AI, negocjacje z klubami, zawodnikami i sztabem, raty, klauzule, Bosman; karuzela trenerska, emeryci w sztabie; finanse (dzień meczowy, ceny, TV, sponsorzy, kredyty, budowy, licencje, kryzys, inwestycje AI) i zarząd (cel, budżety, zaufanie, zwolnienie); morale (1–7, minuty względem roli, wyniki, pensja, liderzy szatni; mnożnik w meczu 0,96–1,04), rozmowy i obietnice, prośby o transfer; wypożyczenia z podziałem pensji i opcją lub obowiązkiem wykupu (`LoanMarket`); premie warunkowe w transferach (występy, awans lub mistrzostwo); prośby do zarządu (budżet, przesunięcia transfery/pensje, dofinansowanie ośrodka i akademii); wpływ menedżera na mecz (Taktyka, Dyscyplina, Motywacja, kara językowa) i odprawy przed meczem i w przerwie (`TeamTalks`); puchary krajowe i superpuchary, 3 puchary europejskie z eliminacjami, fazą ligową i fazą pucharową, Superpuchar Europy, ranking krajów, nagrody, dogrywki i karne; reprezentacje (`National`: ranking Elo, okna FIFA z przerwą w lidze, Liga Federacji z awansami i turniejem finałowym, eliminacje i Mistrzostwa Europy co 4 lata, powołania i dowołania za kontuzjowanych, wpływ powołań na morale, selekcjonerzy AI i ich zwolnienia, progi reputacji dla gracza; gracz-selekcjoner: własne powołania, skład i ustawienie kadry, odprawy, wpływ Taktyki i Dyscypliny selekcjonerów); kariera menedżera (`ManagerCareer`: start w klubie lub jako bezrobotny z tłem zawodniczym, reputacja w każdym kraju i w Europie, aplikacje, rozmowy kwalifikacyjne, oferty i wygasające kontrakty, odszkodowania, zmiana kraju z limitem 8 aktywnych, języki, kursy licencyjne, oszczędności, osiągnięcia, emerytura do 85 lat) |
| `balance-harness` | Narzędzie do strojenia: sezony, wpływ atrybutów, kalibracja szybkiego modelu, symulacja całego świata |
| `app` | Aplikacja na Androida (Jetpack Compose, minSdk 26): nowa gra (klub albo start bez pracy), pulpit z „Dalej”, kadra, taktyka, akademia (wybór naboru do U19), trening, tabele, terminarze, puchary (w tym eliminacje regionalne do Pucharu Polski i turnieje zimowe z tabelami grup), reprezentacje, rynek z negocjacjami (raty, procent, premie warunkowe), wypożyczenia w obie strony, rozmowy z zawodnikami i obietnice, morale na liście kadry, finanse z prośbami do zarządu, stadion z budową sektorów, sztab, kariera i oferty pracy; ekran przedmeczowy ze zmianą składu (klub i reprezentacja, w kadrze także nastawienie i pressing); powołania do kadry przed każdym oknem; odprawa przed meczem; mecz 2D na żywo (odprawa w przerwie, płynna animacja, prędkość 1–30×, pauza, tryb „Tylko akcje”, powtórki goli ze zwolnionym tempem, statystyki na żywo, zmiany, nastawienie, pressing i ustawienie w trakcie, pominięcie do końca); wynik z ocenami; zapis automatyczny po każdym „Dalej” (`SaveGame`, Kryo + kompresja, ok. 10 MB) w 3 slotach karier z 3 rotacyjnymi kopiami, eksportem i importem; osiągnięcia, galeria sław i nowa kariera w tym samym świecie; nawyki zawodników i grupy mentorskie (także w klubach AI); przekwalifikowanie na nową pozycję; edytor nazw klubów; samouczek (podpowiedzi przy pierwszym wejściu). Każdy ekran ma układ pionowy i poziomy (w poziomie boczna nawigacja i dwa panele, mecz na całym ekranie). |

## Uruchamianie

Wymagany JDK 17+.

```bash
./gradlew test                                          # testy
./gradlew :balance-harness:run --args="season 1"        # sezon Ekstraklasy w silniku, statystyki
./gradlew :balance-harness:run --args="attrs 400"       # wpływ +4 w każdym atrybucie
./gradlew :balance-harness:run --args="match"           # jeden mecz z relacją i ocenami
./gradlew :balance-harness:run --args="calibrate 2000"  # dopasowanie szybkiego modelu do silnika
./gradlew :balance-harness:run --args="world 52"        # cały świat, 52 tygodnie, czasy tygodni
./gradlew :balance-harness:run --args="years 5"         # cały świat przez 5 lat: rozwój, wiek, akademie, rynek, finanse i frekwencja
./gradlew :balance-harness:run --args="cups 2"          # 2 sezony pucharów: ranking, kluby z Polski, zwycięzcy, nagrody
./gradlew :balance-harness:run --args="drift 5"         # skąd bierze się zmiana poziomu lig: źródła zawodników, rozwój, finanse
```

### Aplikacja

- **Gotowy plik:** każdy push na `main` buduje APK (`.github/workflows/android.yml`) i wystawia go jako wydanie *Najnowsza wersja* (prawa kolumna strony repozytorium → *Releases*, albo `/releases/latest`). Na telefonie, zalogowany w przeglądarce na GitHub, pobierz `EuroFootball-Manager.apk` i zainstaluj (trzeba zezwolić na instalację z nieznanych źródeł). Kolejne wersje instalują się na poprzednią bez utraty zapisu (stały klucz testowy `app/debug.keystore`).
- **Wersja:** CI buduje wariant *release* (bez trybu debugowania, podpisany tym samym kluczem). Na emulatorze tworzenie świata szło w nim 2,3 raza szybciej niż w wersji debug, a z równoległym generowaniem kadr ok. 3 razy szybciej (467 s → 158 s na emulatorze bez akceleracji; na komputerze ok. 0,3 s). `./gradlew :balance-harness:run --args="gentime"` mierzy czas i sprawdza, że ten sam seed daje ten sam świat.
- **Lokalnie:** Android Studio albo Android SDK (platforma 35) z `sdk.dir` w `local.properties` lub zmienną `ANDROID_HOME`, potem `./gradlew :app:assembleDebug`. Bez SDK moduł `app` jest pomijany, a reszta projektu buduje się normalnie.
- **Testy aplikacji:** `./gradlew :app:testDebugUnitTest` przechodzi całą ścieżkę gracza w Robolectric (nowa gra, wszystkie zakładki, „Dalej” do meczu, mecz na żywo, wynik, zapis i wczytanie). W wersji debug `adb shell am start -n pl.eurofootball.manager/efm.app.MainActivity --ez demo true` od razu otwiera mecz pokazowy na żywo z zapisanej kariery (bez zmiany jej stanu).

### Wersja na Windowsa

- **Gotowe pliki:** to samo wydanie *Najnowsza wersja* zawiera `EuroFootball-Manager-Windows.msi` (instalator: skrót w menu Start i na pulpicie, kolejne wersje aktualizują poprzednią) i `EuroFootball-Manager-Windows-przenosna.zip` (bez instalacji: rozpakuj i uruchom `EuroFootball Manager.exe`). Obie mają wbudowaną Javę, nic więcej nie trzeba instalować. Pliki buduje zadanie `windows` w CI (jpackage działa tylko na Windowsie), kilka minut po APK.
- **Gra:** te same ekrany i ta sama logika co na Androidzie (moduł `desktop`, Compose Multiplatform; kod wspólny w `app/src/main/java`, a elementy zależne od platformy w `app/src/android/java/efm/app/Platform.kt` i `desktop/src/main/kotlin/efm/app/Platform.kt`). Okno 1280×820 (najmniej 800×600) w układzie poziomym; Esc działa jak przycisk Wstecz; eksport i import zapisu przez okno plików Windows. Zapisy w `%APPDATA%\EuroFootballManager` (format ten sam co na telefonie, więc kariera przenosi się eksportem i importem). Zamknięcie okna zapisuje karierę.
- **Lokalnie:** `./gradlew :desktop:run` (dowolny system z JDK 17+), `./gradlew :desktop:packageMsi` (tylko na Windowsie), `./gradlew :desktop:test` – przejście przez grę w oknie (nowa gra, zakładki, mecz na żywo, wynik, zapis i wczytanie).

## Dane

Wszystkie nazwy są w edytowalnych plikach JSON w `core-gen/src/main/resources/data`:
- `pl/clubs.json`, `pl/towns.json` – Polska (nazwy klubów trzech najwyższych lig, miasta według województw),
- `countries/countries.json` – pozostałe kraje: ligi, siła, kalendarz, wzorce nazw, miasta, nazwy czołowych klubów (`parodies`),
- `names/names.json` – pule imion i nazwisk dla 49 narodowości, lista zablokowanych nazwisk prawdziwych piłkarzy.

## Kalibracja (seed 2026)

Silnik, sezon Ekstraklasy:

| Miara | Silnik | Prawdziwe ligi |
|---|---|---|
| Gole/mecz | 2,6 | 2,5–3,0 |
| Strzały/mecz | 24 | 22–26 |
| Podania/mecz, celność | ok. 1100, 79% | ok. 900, 78–84% |
| Gospodarze / remisy / goście | 45 / 29 / 26% | 45 / 27 / 28% |
| Faule / żółte / czerwone na drużynę | 9,4 / 1,8 / 0,10 | 10–12 / 1,8–2,2 / 0,08–0,12 |
| Spalone na drużynę | 1,2 | 1,5–2,0 |
| Karne na mecz | 0,18 | 0,25–0,3 |

Szybki model (tryb pośredni i tło) jest dopasowany do silnika na 2000 meczach między klubami z różnych poziomów.

Cały świat (8 krajów aktywnych, 4 rdzenie, JVM na komputerze), z treningiem i akademiami: tydzień średnio ok. 1,9 s, najcięższy ok. 4 s (tydzień z przełomem roku). Cel na telefonie: do 45 s.

Rozwój (`years 5`): talent 17-letni z PA o ok. 55 wyżej dochodzi do ok. 77% potencjału w wieku 22 lat; średni poziom lig stały przez 5 lat.

Rynek i sztab (`years 3`): ok. 1,7–3 tys. transferów i 1,6–3,5 tys. wolnych podpisań rocznie na całym świecie, żadna liga z top-2 Polski i Anglii nie wpada w długi; ok. 200 zwolnień menedżerów rocznie; ok. 5% emerytów zostaje w sztabie, reszta znika z pamięci.

Finanse z realnymi prawami TV (`years 4`, saldo średnie na klub po kolejnych latach):

| Liga | Start | Rok 1 | Rok 2 | Rok 3 | Rok 4 | Pensje / przychód (rok 4) | Struktura przychodu (rok 4) |
|---|---|---|---|---|---|---|---|
| Ekstraklasa | 2,2 | 2,9 | 2,6 | 3,6 | 4,2 mln € | 62% | TV 30%, sponsorzy 23%, bilety i karnety 27%, Europa 15% |
| I liga | 0,31 | 0,48 | 0,71 | 0,42 | 0,52 mln € | 66% | TV 36%, sponsorzy 30%, bilety i karnety 28% |
| Premier League | 96 | 115 | 154 | 179 | 189 mln € | 63% | TV 38%, sponsorzy 32%, bilety i karnety 24%, Europa 3% |
| Bundesliga | 50 | 68 | 83 | 59 | 69 mln € | 60% | TV 26%, sponsorzy 31%, bilety i karnety 33%, Europa 5% |
| LaLiga | 48 | 68 | 87 | 100 | 109 mln € | 59% | TV 30%, sponsorzy 33%, bilety i karnety 27%, Europa 5% |
| Serie A | – | 60 | 63 | 93 | 93 mln € | 62% | TV 27%, sponsorzy 34%, bilety i karnety 27%, Europa 6% |

Koszty operacyjne (administracja, utrzymanie, podróże, marketing) to 4–14% przychodu, zależnie od reputacji klubu. Ceny gwiazd mają miękkie limity: wartość powyżej 100 mln € i cena wywoławcza powyżej 150 mln € rosną o połowę wolniej; najdroższe transfery w 4 lata to 125–174 mln €.

Pensje w tabeli to tylko zawodnicy; sztab dokłada ok. 11–17% przychodu. Frekwencja: Ekstraklasa ok. 13–14,5 tys. (rzeczywistość 2024/25 ok. 12,7 tys., 2025/26 ok. 13,6 tys.), Premier League ok. 46–54 tys., Bundesliga ok. 44–47 tys.

Ekstraklasa przez 4 lata: mistrzowie Książęta Gliwice, potem 3 razy Zieloni Wrocław; czołowa czwórka mieści się w 5–10 punktach poziomu (po 4 latach 120–130).

Reprezentacje (`years 4`): Liga Federacji 2026 – Hiszpania, Euro 2028 – Portugalia, turniej finałowy Ligi Federacji 2029 – Hiszpania; 4 zwolnionych selekcjonerów; rekordziści mają ok. 46 występów po 4 latach. Ligi dwóch najwyższych poziomów nie grają w soboty okien reprezentacyjnych ani w czasie Euro.

Mechanizmy równowagi: poziom płac klubu dopasowuje się do przychodu (cel 60% / 63% / 66%), atrakcyjność klubu dla zawodnika liczy się po połowie z reputacji klubu i prestiżu ligi (dopłata 4% pensji za punkt różnicy), reputacja z Europy wygasa o 20% na sezon, prawa TV, sponsorzy i nagrody UEFA są w realnych kwotach, klub AI z nadwyżką gotówki płaci więcej, nowy nabytek nie jest na sprzedaż przez rok, po spadku pensje maleją o 30%, kluby AI kupują i uzupełniają kadry w losowej kolejności (wcześniej kluby polskie, utworzone jako pierwsze, miały codziennie pierwszeństwo na rynku).

Dryf poziomu lig (`drift 5`, najwyższa liga, 5 lat): Polska +1,6, Anglia +2,6, Czechy +1,8, Austria +1,8, Belgia +2,6, Dania +0,8, Szkocja +0,7.

Puchary (`cups 2`): w każdej fazie ligowej 36 drużyn, ok. 1800 meczów europejskich na sezon, 3,0 gola na mecz, ok. 5% meczów z dogrywką. Bogate kluby AI (saldo ponad pół roku przychodów) częściej kupują i celują w lepszych zawodników, żeby nagrody nie gromadziły się na kontach.

Cały świat z pucharami: tydzień średnio ok. 2,7 s, najcięższy ok. 5,5 s na komputerze.

Znane braki (pełna lista rzeczy do poprawy: [`docs/DO_POPRAWY.md`](docs/DO_POPRAWY.md)):
- W lidze tła (kraje nieaktywne): minuty, uproszczone kartki (ok. 1,9 żółtej i 0,08 czerwonej na drużynę) i urazy (ok. 12% meczów drużyny), bez statystyk sezonu.
- Poziom najwyższych lig rośnie powoli (o ok. 1–2,5 punktu w 5 lat), bo najlepsi zawodnicy z niższych lig trafiają wyżej.
- Salda w Premier League po 4 latach: 91 → 109 mln € (przyrost hamuje: +2, +8, +6, +1,5); koszty operacyjne do 18% przychodu, a kluby AI z gotówką ponad 30% rocznego przychodu mocniej podnoszą płace. LaLiga 49 → 76 mln €, Bundesliga stabilna (49 → 42).
- Reprezentacja Polski w rankingu Elo: 16.–24. miejsce przez 4 lata symulacji (szansa na „złoty talent” w akademii zależy od reputacji klubu i siły ligi kraju).
- W Ekstraklasie jeden klub zdobył 3 tytuły z rzędu w tym przebiegu; poprzednio 4 różnych mistrzów w 4 lata – do obserwacji.
- W I lidze pensje dochodzą do 64–73% przychodu, a 2–4 kluby z 18 są na minusie.
- Liczba zawodników w pamięci jest stabilna: 60,5 tys. na starcie, ok. 63,8 tys. po 4–5 latach (limit kadr 28 seniorów + 12 juniorów). Wolnych zawodników jest ok. 600–1000: kto nie znajdzie klubu, kończy z zawodową piłką (szybko po 31–34 latach, młodsi po 3–12 miesiącach, po roku bez klubu każdy).
- Morale (3 lata świata): średnio 3,87–3,89, prośby o transfer ok. 6% seniorów; co trzecie wypożyczenie AI ma opcję wykupu (132 wykupy w 2 lata), co czwarty transfer między klubami AI ma premie warunkowe.
- Pojedyncze atrybuty mają po normalizacji poziomu mały wpływ (+4 w jednym atrybucie: 0,0–0,2 gola różnicy na mecz); ogólna siła drużyny działa mocno.
