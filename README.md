# EuroFootball Manager

Offline menedżer piłkarski na Androida łączący pomysły z Football Managera (negocjacje, sztab, taktyka) i Sokkera (rozbudowa stadionu, przejrzysty trening). Świat jest generowany losowo przy każdej nowej grze; kluby mają parodystyczne nazwy w prawdziwych miastach.

Pełny projekt gry: [`docs/GDD.md`](docs/GDD.md).

## Stan

Fazy 1–5 z planu: silnik, świat, sezony, trening i akademia, transfery, kontrakty, negocjacje, sztab oraz finanse, stadion i zarząd; bez interfejsu.

| Moduł | Zawartość |
|---|---|
| `core-model` | Zawodnik (20 atrybutów + 6 ukrytych), pozycje, ocena na pozycji (CA), kluby, ligi, kraje, poziomy symulacji; kontrakty, licencje, sztab (9 ról), agenci, pensje i wartości rynkowe (`Economy`); stadion z trybunami, sektorami i obiektami, księga finansowa, kredyty, sponsorzy, typ właściciela |
| `core-gen` | Generator świata: Polska (254 kluby, 5 poziomów) i 48 krajów z `data/countries/countries.json` (razem 1726 klubów, ok. 60 tys. zawodników), kadry 23–28 + akademia U19, sztab (ok. 24 tys. osób), agenci, kontrakty, stadiony (pojemność, typy miejsc, obiekty, kultura kibicowska kraju) i finanse startowe |
| `core-sim` | Silnik meczu z ciągłym ruchem (krok 0,1 s, boisko 105×68 m), mapa taktyczna 7×5 stref, tryby FULL / COARSE; spalone, faule, kartki, karne, rzuty wolne i rożne, kontuzje, zmęczenie; zmiany na żywo (`LiveMatch`), polecenia warunkowe i asystent |
| `core-season` | Terminarze (każdy z każdym), kalendarz (jesień–wiosna / wiosna–jesień, przerwa zimowa), tabele, szybki model meczu, awanse, spadki i baraże; tydzień liczony dzień po dniu (regeneracja, urazy, zawieszenia, rotacja zmęczonych), mecze danego dnia równolegle; trening i regres z wiekiem, szkółka, nabór 1 kwietnia, emerytury i uzupełnianie kadr 1 lipca; „Dalej” do najbliższego zdarzenia (`continueGame`), skrzynka wiadomości; rynek transferowy AI, negocjacje z klubami, zawodnikami i sztabem, raty, klauzule, Bosman; karuzela trenerska, emeryci w sztabie; finanse (dzień meczowy, ceny, TV, sponsorzy, kredyty, budowy, licencje, kryzys, inwestycje AI) i zarząd (cel, budżety, zaufanie, zwolnienie) |
| `balance-harness` | Narzędzie do strojenia: sezony, wpływ atrybutów, kalibracja szybkiego modelu, symulacja całego świata |

Moduł `app` (Jetpack Compose, widok 2D na żywo, orientacja pionowa i pozioma) powstanie w kolejnej fazie.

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
```

APK będzie budowane lokalnie w Android Studio albo przez GitHub Actions.

## Dane

Wszystkie nazwy są w edytowalnych plikach JSON w `core-gen/src/main/resources/data`:
- `pl/clubs.json`, `pl/towns.json` – Polska (parodie trzech najwyższych lig, miasta według województw),
- `countries/countries.json` – pozostałe kraje: ligi, siła, kalendarz, wzorce nazw, miasta, parodie znanych klubów,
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

Finanse (`years 2`, poprzedni pełny sezon):

| Liga | Frekwencja / pojemność | Pensje / przychód | Główne przychody | Saldo śr. (start → 2 lata) |
|---|---|---|---|---|
| Ekstraklasa | 14,4 tys. / 16,5 tys. | 61% | bilety 37%, sponsor 31%, TV 15% | 1,6 → 2,6 mln € |
| I liga | 5,7 tys. / 6,7 tys. | 65% | bilety 36%, TV 25%, sponsor 19% | 0,24 → 0,32 mln € |
| IV liga | ok. 1,2 tys. / 1,3 tys. | ok. 70% | sponsor ok. 75%, bilety ok. 17% | stabilne |
| Premier League | 48,8 tys. / 53,6 tys. | 51% | sponsor 35%, bilety 25%, TV 19% | 42,7 → 59,7 mln € |
| Bundesliga | 46,9 tys. / 52,4 tys. | 58% | bilety 31%, TV 22%, sponsor 22% | 31,3 → 29,9 mln € |

Znane braki:
- W lidze tła (kraje nieaktywne) nie ma kartek ani kontuzji, tylko minuty dla treningu.
- Salda w Premier League nadal rosną (ok. +8 mln € rocznie na klub); w Polsce i Niemczech są stabilne.
- Frekwencja w Polsce jest wyższa niż w rzeczywistości (Ekstraklasa ok. 14 tys. zamiast ok. 9–10 tys.), bo asystent obniża ceny, żeby zapełnić stadion. Prawa TV w czołowych ligach są za niskie względem rzeczywistości (ok. 20% przychodu zamiast 40–55%).
- Brak jeszcze interfejsu do próśb do zarządu, podziału budżetu transfery/pensje i nagród pucharowych (puchary w kolejnej fazie).
- Liczba zawodników w pamięci rośnie wolno (60 → 72 tys. w 3 lata), głównie przez wolnych zawodników.
- Wypożyczenia, premie warunkowe w transferach, obietnice i morale nie są jeszcze zaimplementowane.
- Atrybuty menedżera nie wpływają jeszcze na mecz (tylko Negocjacje na rozmowy).
- Pojedyncze atrybuty mają po normalizacji poziomu mały wpływ (+4 w jednym atrybucie: 0,0–0,2 gola różnicy na mecz); ogólna siła drużyny działa mocno.
