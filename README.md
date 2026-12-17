# EuroFootball Manager

Offline menedżer piłkarski na Androida łączący pomysły z Football Managera (negocjacje, sztab, taktyka) i Sokkera (rozbudowa stadionu, przejrzysty trening). Świat jest generowany losowo przy każdej nowej grze; kluby mają parodystyczne nazwy w prawdziwych miastach.

Pełny projekt gry: [`docs/GDD.md`](docs/GDD.md).

## Stan

Faza 1 z planu: silnik bez interfejsu.

| Moduł | Zawartość |
|---|---|
| `core-model` | Zawodnik (20 atrybutów + 6 ukrytych), pozycje, ocena na pozycji (CA), kluby, ligi, świat |
| `core-gen` | Generator Polski: 254 kluby na 5 poziomach (Ekstraklasa – IV liga), kadry 23–28 + akademia U19 |
| `core-sim` | Silnik meczu z ciągłym ruchem (krok 0,1 s, boisko 105×68 m), mapa taktyczna 7×5 stref, tryby FULL / COARSE |
| `balance-harness` | Narzędzie do strojenia: symulacja sezonów, wpływ atrybutów, pojedynczy mecz z relacją |

Moduł `app` (Jetpack Compose, widok 2D na żywo, orientacja pionowa i pozioma) powstanie w kolejnej fazie.

## Uruchamianie

Wymagany JDK 17+.

```bash
./gradlew test                                        # testy
./gradlew :balance-harness:run --args="season 1"      # sezon Ekstraklasy, statystyki ligowe
./gradlew :balance-harness:run --args="attrs 300"     # wpływ +4 w każdym atrybucie
./gradlew :balance-harness:run --args="match"         # jeden mecz z relacją i ocenami
```

APK będzie budowane lokalnie w Android Studio albo przez GitHub Actions.

## Kalibracja silnika (seed 2026, 1 sezon Ekstraklasy)

| Miara | Silnik | Prawdziwe ligi |
|---|---|---|
| Gole/mecz | 2,9 | 2,5–3,0 |
| Strzały/mecz | 21 | 22–26 |
| Celność podań | 75% | 78–84% |
| Gospodarze / remisy / goście | 52 / 22 / 26% | 45 / 27 / 28% |

Znane problemy:
- Zwinność ma za duży wpływ na wynik (zasada z GDD: najsilniejszy atrybut ≤ suma dwóch kolejnych – jeszcze niespełniona).
- Za dużo podań na mecz (~1800–2000 zamiast ~900).
- Tryb COARSE: ~40 ms/mecz na komputerze; na telefonie trzeba zmierzyć i ewentualnie przejść na model stref dla meczów w tle.
