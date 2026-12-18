# EuroFootball Manager

Offline menedżer piłkarski na Androida łączący pomysły z Football Managera (negocjacje, sztab, taktyka) i Sokkera (rozbudowa stadionu, przejrzysty trening). Świat jest generowany losowo przy każdej nowej grze; kluby mają parodystyczne nazwy w prawdziwych miastach.

Pełny projekt gry: [`docs/GDD.md`](docs/GDD.md).

## Stan

Fazy 1–6 z planu: silnik, świat, sezony, trening i akademia, transfery, kontrakty, negocjacje, sztab, finanse, stadion i zarząd oraz puchary krajowe i europejskie; bez interfejsu.

| Moduł | Zawartość |
|---|---|
| `core-model` | Zawodnik (20 atrybutów + 6 ukrytych), pozycje, ocena na pozycji (CA), kluby, ligi, kraje, poziomy symulacji; kontrakty, licencje, sztab (9 ról), agenci, pensje i wartości rynkowe (`Economy`); stadion z trybunami, sektorami i obiektami, księga finansowa, kredyty, sponsorzy, typ właściciela |
| `core-gen` | Generator świata: Polska (254 kluby, 5 poziomów) i 48 krajów z `data/countries/countries.json` (razem 1726 klubów, ok. 60 tys. zawodników), kadry 23–28 + akademia U19, sztab (ok. 24 tys. osób), agenci, kontrakty, stadiony (pojemność, typy miejsc, obiekty, kultura kibicowska kraju) i finanse startowe |
| `core-sim` | Silnik meczu z ciągłym ruchem (krok 0,1 s, boisko 105×68 m), mapa taktyczna 7×5 stref, tryby FULL / COARSE; spalone, faule, kartki, karne, rzuty wolne i rożne, kontuzje, zmęczenie; zmiany na żywo (`LiveMatch`), polecenia warunkowe i asystent |
| `core-season` | Terminarze (każdy z każdym), kalendarz (jesień–wiosna / wiosna–jesień, przerwa zimowa), tabele, szybki model meczu, awanse, spadki i baraże; tydzień liczony dzień po dniu (regeneracja, urazy, zawieszenia, rotacja zmęczonych), mecze danego dnia równolegle; trening i regres z wiekiem, szkółka, nabór 1 kwietnia, emerytury i uzupełnianie kadr 1 lipca; „Dalej” do najbliższego zdarzenia (`continueGame`), skrzynka wiadomości; rynek transferowy AI, negocjacje z klubami, zawodnikami i sztabem, raty, klauzule, Bosman; karuzela trenerska, emeryci w sztabie; finanse (dzień meczowy, ceny, TV, sponsorzy, kredyty, budowy, licencje, kryzys, inwestycje AI) i zarząd (cel, budżety, zaufanie, zwolnienie); puchary krajowe i superpuchary, 3 puchary europejskie z eliminacjami, fazą ligową i fazą pucharową, Superpuchar Europy, ranking krajów, nagrody, dogrywki i karne |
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
./gradlew :balance-harness:run --args="cups 2"          # 2 sezony pucharów: ranking, kluby z Polski, zwycięzcy, nagrody
./gradlew :balance-harness:run --args="drift 5"         # skąd bierze się zmiana poziomu lig: źródła zawodników, rozwój, finanse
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

Finanse z realnymi prawami TV (`years 4`, saldo średnie na klub po kolejnych latach):

| Liga | Start | Rok 1 | Rok 2 | Rok 3 | Rok 4 | Pensje / przychód (rok 4) | Struktura przychodu (rok 4) |
|---|---|---|---|---|---|---|---|
| Ekstraklasa | 2,2 | 4,7 | 3,3 | 6,4 | 4,2 mln € | 73% | TV 34%, sponsorzy 24%, bilety i karnety 28%, Europa 8% |
| I liga | 0,31 | 0,57 | 0,52 | 0,63 | 0,75 mln € | 72% | TV 34%, sponsorzy 30%, bilety i karnety 28% |
| Premier League | 96 | 149 | 212 | 269 | 286 mln € | 67% | TV 38%, sponsorzy 31%, bilety i karnety 24%, Europa 3% |
| Bundesliga | 50 | 41 | 73 | 86 | 107 mln € | 68% | TV 32%, sponsorzy 31%, bilety i karnety 27%, Europa 6% |
| LaLiga | 48 | 78 | 100 | 109 | 173 mln € | 65% | TV 30%, sponsorzy 33%, bilety i karnety 28% |

Pensje w tabeli to tylko zawodnicy; sztab dokłada ok. 11–17% przychodu. Frekwencja: Ekstraklasa ok. 13–14,5 tys. (rzeczywistość 2024/25 ok. 12,7 tys., 2025/26 ok. 13,6 tys.), Premier League ok. 46–54 tys., Bundesliga ok. 44–47 tys.

Ekstraklasa przez 4 lata (z realnymi nagrodami UEFA): mistrzowie Wisełka, Śląsg, Stalka, Widzef, czołowa czwórka mieści się w 5–9 punktach poziomu (start 119–124, po 4 latach 121–129).

Mechanizmy równowagi: poziom płac klubu dopasowuje się do przychodu (cel 60% / 63% / 66%), atrakcyjność klubu dla zawodnika liczy się po połowie z reputacji klubu i prestiżu ligi (dopłata 4% pensji za punkt różnicy), reputacja z Europy wygasa o 20% na sezon, prawa TV, sponsorzy i nagrody UEFA są w realnych kwotach, klub AI z nadwyżką gotówki płaci więcej, nowy nabytek nie jest na sprzedaż przez rok, po spadku pensje maleją o 30%, kluby AI kupują i uzupełniają kadry w losowej kolejności (wcześniej kluby polskie, utworzone jako pierwsze, miały codziennie pierwszeństwo na rynku).

Dryf poziomu lig (`drift 5`, najwyższa liga, 5 lat): Polska +1,6, Anglia +2,6, Czechy +1,8, Austria +1,8, Belgia +2,6, Dania +0,8, Szkocja +0,7.

Puchary (`cups 2`): w każdej fazie ligowej 36 drużyn, ok. 1800 meczów europejskich na sezon, 3,0 gola na mecz, ok. 5% meczów z dogrywką. Bogate kluby AI (saldo ponad pół roku przychodów) częściej kupują i celują w lepszych zawodników, żeby nagrody nie gromadziły się na kontach.

Cały świat z pucharami: tydzień średnio ok. 2,7 s, najcięższy ok. 5,5 s na komputerze.

Znane braki:
- W lidze tła (kraje nieaktywne) nie ma kartek ani kontuzji, tylko minuty dla treningu.
- Poziom najwyższych lig rośnie powoli (o ok. 1–2,5 punktu w 5 lat), bo najlepsi zawodnicy z niższych lig trafiają wyżej.
- Salda w czołowych ligach rosną przez pierwsze 3 lata (Premier League średnio 96 → 286 mln € w 4 lata, przyrost hamuje: +63, +57, +17), bo poziom płac dogania nowe przychody z opóźnieniem. W rzeczywistości kluby Premier League łącznie tracą pieniądze, a kluby Bundesligi zarabiają ok. 16 mln € na klub rocznie.
- W I lidze pensje dochodzą do 72–76% przychodu, a 3–5 klubów z 18 jest na minusie.
- Brak jeszcze interfejsu do próśb do zarządu i podziału budżetu transfery/pensje.
- Brak zimowych turniejów regionalnych; zawieszenia wspólne dla lig i pucharów; gole w dogrywce bez strzelców.
- Liczba zawodników w pamięci rośnie wolno (60 → 72 tys. w 3 lata), głównie przez wolnych zawodników.
- Wypożyczenia, premie warunkowe w transferach, obietnice i morale nie są jeszcze zaimplementowane.
- Atrybuty menedżera nie wpływają jeszcze na mecz (tylko Negocjacje na rozmowy).
- Pojedyncze atrybuty mają po normalizacji poziomu mały wpływ (+4 w jednym atrybucie: 0,0–0,2 gola różnicy na mecz); ogólna siła drużyny działa mocno.
