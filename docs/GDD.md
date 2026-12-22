# Szkic gry: menedżer piłkarski offline na Androida

Wersja robocza z 17.12.2026. Źródło: dokument projektu w Claude Docs.

## Wizja i założenia

Offline’owy menedżer piłkarski na Androida (tytuł roboczy: **Szatnia**). Bierze z Sokkera czytelny model zawodnika, rozbudowę stadionu i tygodniowy rytm treningu, a z Football Managera negocjacje, sztab i dynamikę szatni. Jedna rozgrywka obejmuje od 15 do 40 sezonów.

**Filary projektu**

1. **Kompromis głębi.** Jest 18 widocznych atrybutów zamiast 36 z FM i 8 z Sokkera. Każdy ekran ma tryb prosty i tryb zaawansowany.
2. **Losowy świat.** Każda nowa gra generuje wszystkich zawodników, trenerów i agentów od zera. Prawdziwe są tylko miasta, kraje i struktura lig.
3. **Długofalowość.** Rozbudowa stadionu, akademia i reputacja klubu to projekty na lata, jak w Sokkerze.
4. **Rozgrywka na telefonie.** Sesja trwa 5–15 minut, a rozegranie tygodnia z jednym meczem zajmuje mniej niż 2 minuty.
5. **Działanie offline.** Gra nie wymaga konta, serwera ani reklam przy rozgrywce.

**Czego świadomie nie kopiujemy**

- Z FM24: przewagi szybkości i przyspieszenia nad resztą atrybutów (testy FM-Arena). Silnik ma od początku malejące korzyści z każdego atrybutu, a balans sprawdzamy automatycznymi symulacjami (sekcja Technologia).
- Z Sokkera: walkowerów za brak taktyki i ślepego czekania na wzrost umiejętności bez informacji zwrotnej.

## Świat gry: kraje i ligi

Świat obejmuje 49 krajów (opcjonalnie 52) i około 1730 klubów. Polska ma 5 poziomów, od IV ligi do Ekstraklasy. Dziewięć najsilniejszych lig ma 3 poziomy, reszta 2, a mikropaństwa po 1. Izrael i Kazachstan wypadają, bo leżą poza Europą. Gruzja, Armenia i Azerbejdżan są opcją do decyzji (sekcja ostatnia).

### Polska (254 kluby)

| Poziom | Liga | Grupy × kluby | Awans / spadek |
| --- | --- | --- | --- |
| 1 | Ekstraklasa | 1 × 18 | 3 spadają |
| 2 | I liga | 1 × 18 | 2 awansują + baraż o 3. miejsce (miejsca 3–6), 3 spadają |
| 3 | II liga | 1 × 18 | 2 awansują + baraż, 4 spadają |
| 4 | III liga | 4 × 18 (grupy regionalne) | zwycięzcy grup awansują, po 2 spadają z grupy |
| 5 | IV liga | 8 × 16 (makroregiony, po 2 województwa) | zwycięzcy grup awansują, bez spadków |

IV liga to piąty poziom rozgrywkowy w Polsce. Grupy III i IV ligi układają się automatycznie według współrzędnych miast. IV liga nie ma spadków, a na wypadek bankructwa klubu jest pula „rezerwowych” miast.

### Ligi 3-poziomowe (524 kluby)

| Kraj | Poziom 1 | Poziom 2 | Poziom 3 |
| --- | --- | --- | --- |
| Anglia | 20 | 24 | 24 |
| Hiszpania | 20 | 22 | 20 |
| Włochy | 20 | 20 | 20 |
| Turcja | 20 | 20 | 20 |
| Niemcy | 18 | 18 | 20 |
| Holandia | 18 | 20 | 18 |
| Portugalia | 18 | 18 | 20 |
| Francja | 18 | 18 | 18 |
| Rosja | 16 | 18 | 18 |

### Ligi 2-poziomowe (906 klubów, 35 krajów)

| Region | Kraje (poziom 1 / poziom 2) |
| --- | --- |
| Zachód | Belgia 16/16, Szkocja 12/10, Irlandia 10/10, Irlandia Płn. 12/10, Walia 12/16, Luksemburg 16/14 |
| Alpy i Europa Środkowa | Austria 12/16, Szwajcaria z klubami z Liechtensteinu 12/10, Czechy 16/16, Słowacja 12/16, Węgry 12/16, Słowenia 10/10 |
| Skandynawia i Bałtyk | Dania 12/12, Norwegia 16/16, Szwecja 16/16, Finlandia 12/12, Islandia 12/12, Litwa 10/10, Łotwa 10/10, Estonia 10/10 |
| Wschód | Ukraina 16/16, Białoruś 16/16, Mołdawia 8/10, Rumunia 16/16 |
| Bałkany | Chorwacja 10/12, Serbia 16/16, Bośnia i Hercegowina 12/16, Bułgaria 16/16, Macedonia Płn. 12/12, Albania 10/10, Czarnogóra 10/10, Kosowo 10/10, Grecja 14/16 |
| Południe | Cypr 14/16, Malta 14/12 |

Mikropaństwa mają 1 poziom (42 kluby): Andora 10, San Marino 12, Gibraltar 10, Wyspy Owcze 10. Kaukaz, jeśli wejdzie, to Gruzja, Armenia i Azerbejdżan po 10/10 (60 klubów).

### Kraje aktywne i tło

Przy nowej grze gracz zaznacza **kraje aktywne**, w których toczy się pełna symulacja: składy, transfery, statystyki i oferty pracy. Domyślnie jest to Polska plus 6–7 krajów wybranych przez gracza, czyli razem maksymalnie 8. Pozostałe kraje działają w **trybie tła**: wyniki liczy szybki model statystyczny, a składy aktualizują się raz na okno transferowe. Gdy menedżer przyjmie pracę w kraju z tła, kraj ten staje się aktywny (sekcja Kariera menedżera).

### Trzy poziomy symulacji

| Poziom | Mecze | Zawodnicy (trening, forma, rozwój) | Transfery i kontrakty | Gdzie |
| --- | --- | --- | --- | --- |
| Pełny | Silnik meczowy, akcja po akcji | Szczegółowo, co tydzień | Pełne AI | Ligi w krajach aktywnych i wszystkie puchary europejskie |
| Pośredni | Szybki model statystyczny z listą strzelców i minutami zawodników | Szczegółowo, co tydzień | Uproszczone AI | Domyślnie polska III i IV liga (200 klubów) |
| Tło | Szybki model statystyczny, sam wynik | Raz na okno transferowe | Uzupełnianie składów | Kraje nieaktywne |

Tryb pośredni zachowuje to, co ważne dla skautingu: talent z IV ligi trenuje i rozwija się jak w pełnej symulacji, a minuty i gole dają mu statystyki. Oszczędność bierze się z pominięcia silnika meczowego, najdroższej części tygodnia. Gdy menedżer obejmie klub w III lub IV lidze, jego liga przechodzi na pełną symulację od następnego tygodnia. Gracz może też ręcznie przypisać poziom symulacji do każdej ligi w ustawieniach, np. przenieść do trybu pośredniego drugi poziom zagranicznej ligi.

## Kluby, nazwy i generowanie kadr

Kluby siedzą w prawdziwych miastach, ale nazwy, herby i zawodnicy są fikcyjne. Każdy klub dostaje przy starcie kadrę, z której da się zestawić pełną osiemnastkę meczową (11 + 7) bez dziur na żadnej pozycji.

### Nazwy klubów

Kluby mają zmyślone nazwy, które nawiązują do prawdziwych klubów z tego samego miasta przez przydomek, barwy, symbol albo historię (np. Kolejarz Poznań – „Kolejorz”, Gwardia Warszawa – klub wojskowy, Biała Gwiazda Kraków – herb Wisły, Woolwich Artillery – Arsenal, Aslanlar Stambuł – „lwy” Galatasaray). Bez przekręconej pisowni prawdziwych nazw. Nazwy powstają w trzech warstwach:

- **Ręczna lista nazw** dla klubów z najwyższych poziomów, np. Kolejarz Poznań, Gwardia Warszawa, Biała Gwiazda Kraków (54 polskie i 180 zagranicznych). Na start ok. 300 nazw: cała piramida polska do II ligi i najwyższe ligi krajów aktywnych.
- **Generator** dla pozostałych klubów. Łączy prawdziwe miasto z typowymi członami polskiej tradycji klubowej (KS, MKS, GKS, Stal, Górnik, Polonia, Unia, Olimpia, Czarni), co daje nazwy w rodzaju „Stal Poznań”. Dla innych krajów ma własne wzorce: FC, SV, AC, Sporting, Dinamo, Spartak, Rapid.
- **Plik nazw (JSON)** do edycji przez gracza. Można w nim dopisać lub poprawić każdą nazwę bez ruszania kodu (lista w pliku krajów nazywa się `parodies` z powodów historycznych).

Herb powstaje proceduralnie: kształt tarczy, 2 kolory klubowe, symbol (np. kotwica dla miast portowych, młot i kilof dla górniczych) i rok założenia. Gracz może go edytować.

### Profil klubu przy starcie

| Cecha | Skala | Skąd się bierze |
| --- | --- | --- |
| Reputacja | 1–100 | Poziom ligi, wielkość miasta, losowy rozrzut ±10 |
| Baza kibiców | liczba | Populacja miasta × reputacja × współczynnik kraju |
| Stadion | sektory i miejsca | Szablon zależny od poziomu ligi (sekcja Stadion) |
| Budżet i dług | waluta gry | Poziom ligi i reputacja; 15% klubów zaczyna z długiem |
| Akademia | 1–10 | Reputacja i losowanie; w dużym mieście +1 |
| Ośrodek treningowy | 1–10 | Jak wyżej |
| Właściciel | typ | Miasto, prywatny, „bogaty sponsor”, akcjonariat kibiców |

W miastach mających kilka klubów (Kraków, Łódź, Warszawa, Londyn, Stambuł, Moskwa) generator tworzy derby, a jeden z klubów może dzielić stadion miejski z rywalem.

### Gwarantowany skład

Kadra seniorska liczy 22–28 zawodników (im wyższa liga, tym więcej), a do tego dochodzi 6–12 juniorów U19. Generator wypełnia najpierw obowiązkowy szablon pozycji, a dopiero potem dobiera resztę losowo:

| Pozycja | Minimum w kadrze seniorskiej |
| --- | --- |
| Bramkarz | 3 |
| Środkowy obrońca | 4 |
| Prawy i lewy obrońca / wahadłowy | 2 + 2 |
| Defensywny pomocnik | 2 |
| Środkowy pomocnik | 3 |
| Ofensywny pomocnik / skrzydłowy | 4 |
| Napastnik | 3 |

To daje razem 23. W ten sposób dowolne z 6 bazowych ustawień ma dwóch kandydatów na każdą pozycję. Siła kadry zależy od reputacji: średnie CA jedenastki to funkcja reputacji klubu plus rozrzut, więc w każdej lidze są i faworyci, i outsiderzy.

### Bezpiecznik zamiast walkowera

Gdy przez kontuzje i kartki dostępnych jest mniej niż 16 zawodników, gra najpierw ostrzega. Następnie proponuje awaryjne zgłoszenie juniora albo wolnego zawodnika na kontrakt tygodniowy. Kluby AI robią to automatycznie. Walkower grozi tylko wtedy, gdy gracz sam odrzuci wszystkie opcje.

### Zawodnicy, imiona i narodowości

Nazwiska losowane są z list częstości dla każdego kraju (ok. 300 imion i 1000 nazwisk na kraj), z filtrem kombinacji należących do znanych piłkarzy. Udział obcokrajowców zależy od zamożności ligi: od ok. 5% w IV lidze do ok. 60% w najlepszych ligach. Część z nich pochodzi spoza modelowanej Europy, z „wirtualnych” krajów, takich jak Brazylia czy Nigeria, które istnieją tylko jako źródło zawodników.

## Model zawodnika

Zawodnik ma 18 widocznych atrybutów w skali 1–20, 6 ukrytych cech, ukryte CA/PA w skali 1–200 oraz 4 stany zmienne. To mniej więcej połowa złożoności FM i ponad dwa razy więcej niż w Sokkerze.

### Atrybuty widoczne (1–20)

| Grupa | Atrybuty | Odpowiednik w Sokkerze |
| --- | --- | --- |
| Techniczne | Podania, Technika (drybling + przyjęcie), Wykończenie, Dośrodkowania, Odbiór, Gra głową, Stałe fragmenty | Podania, Technika, Strzały, Obrona |
| Mentalne | Wizja (rozgrywanie), Ustawianie się, Decyzje, Pracowitość, Opanowanie, Przywództwo | Rozgrywanie |
| Fizyczne | Szybkość, Wytrzymałość, Siła, Zwinność | Szybkość, Kondycja |
| Bramkarskie | Refleks, Gra na przedpolu, Wyprowadzanie piłki (zamiast 3 technicznych) | Bramkarz |

W trybie prostym gracz widzi 6 zbiorczych ocen (Atak, Rozegranie, Obrona, Fizyka, Mentalność, Bramkarz), każdą jako słowny poziom w stylu Sokkera, np. „solidny” albo „znakomity”. W trybie zaawansowanym widzi wszystkie 18 liczb.

### Ukryte cechy (1–20)

| Cecha | Na co wpływa |
| --- | --- |
| Profesjonalizm | Tempo rozwoju, spadek formy po 30. roku życia, zachowanie poza boiskiem |
| Ambicja | Żądania płacowe, chęć odejścia do lepszego klubu |
| Regularność | Rozrzut występów wokół formy |
| Odporność na presję | Mecze o stawkę: derby, finały, baraże |
| Podatność na kontuzje | Ryzyko i długość urazów |
| Lojalność | Zniżka przy przedłużeniu kontraktu, reakcja na oferty innych klubów |

Ukryte cechy składają się na opis osobowości („wzorowy profesjonalista”, „najemnik”, „chimeryk”). Raport skauta odsłania je stopniowo, zależnie od umiejętności skauta i czasu obserwacji.

### CA, PA i mgła wojny

- **CA (aktualna klasa) i PA (potencjał)** mają skalę 1–200 i są ukryte. Gracz widzi gwiazdki od skauta lub trenera z marginesem błędu, który maleje wraz z jakością sztabu.
- **Koszt atrybutów** w CA zależy od pozycji, jak w FM: obrońcy nie płacą dużo za Wykończenie, a napastnicy za Odbiór.
- **PA bywa ukryte jako przedział** (np. 140–170) i ustala się przy pierwszym wzroście w akademii. Dzięki temu dwie rozgrywki na tym samym ziarnie losowania nie są identyczne.

### Stany zmienne

| Stan | Skala | Mechanika |
| --- | --- | --- |
| Forma | 1–10 | Jak w Sokkerze: mnożnik wykorzystania umiejętności, od 0,85 do 1,08. Zmienia się co tydzień w zależności od minut, ocen meczowych i losu |
| Kondycja | 0–100% | Spada w meczu, regeneruje się w dni bez meczu. Szybkość regeneracji zależy od Wytrzymałości i wieku |
| Ogranie | 0–100% | Rośnie z minutami, spada bez gry. Poniżej 60% kara do decyzji i ryzyko kontuzji |
| Morale | 7 poziomów | Od „fatalne” do „znakomite”. Mnożnik od 0,95 do 1,04, celowo słabszy niż w FM |

### Krzywa wieku

| Wiek | Fizyczne | Techniczne | Mentalne |
| --- | --- | --- | --- |
| 16–21 | szybki wzrost | szybki wzrost | wolny wzrost |
| 22–27 | wzrost do szczytu ok. 25 | szczyt 26–28 | wzrost |
| 28–31 | Szybkość spada od 28 (jak w Sokkerze), reszta od 30 | stabilne | szczyt 30–32 |
| 32+ | wyraźny spadek | wolny spadek | stabilne |

Bramkarze dostają przesunięcie o 3 lata. Profesjonalizm 17+ opóźnia spadek o 1–2 lata.

### Balans silnika

Zasada z testów FM-Arena: żaden pojedynczy atrybut nie może przesuwać wyniku sezonu bardziej niż dwa inne razem wzięte. Wpływ atrybutów na akcję liczony jest przez krzywą logistyczną, więc skok z 8 na 14 daje więcej niż skok z 14 na 20. Szybkość wpływa na sprinty i kontrataki, ale nie na każdą akcję.

## Trening i rozwój

Trening ma rytm tygodniowy jak w Sokkerze: jedna decyzja na tydzień, wynik widoczny w poniedziałek. Do tego dochodzą indywidualne plany i wpływ sztabu z FM. Gracz, który nie chce się tym zajmować, oddaje trening asystentowi.

### Trzy warstwy treningu

| Warstwa | Kogo dotyczy | Co wybiera gracz | Siła efektu |
| --- | --- | --- | --- |
| Grupa specjalna | do 10 zawodników (jak trening zaawansowany w Sokkerze) | jeden obszar dla każdego zawodnika z listy 9 | 100% |
| Trening formacji | reszta kadry, według formacji (BR, OBR, POM, NAP) | jeden obszar na formację | 40% |
| Trening drużynowy | cała kadra | nacisk tygodnia: taktyka, regeneracja, stałe fragmenty, przygotowanie pod rywala | wpływ na zgranie, kondycję i formę, nie na atrybuty |

Obszary treningu: Atak, Rozegranie, Podania i technika, Obrona, Gra w powietrzu, Szybkość, Wytrzymałość i siła, Mentalność, Bramkarz. Każdy obszar rozwija przypisane mu atrybuty według wag.

### Formuła przyrostu

Tygodniowy przyrost atrybutu to iloczyn:

- **Bazy obszaru** (stała)
- **Wieku**: 1,6× dla 17 lat, 1,0× dla 23 lat, 0,3× dla 30 lat
- **Minut w meczach**: limit 100 punktów tygodniowo jak w Sokkerze. Mecz ligowy daje 1,0 za minutę, pucharowy 1,0, towarzyski 0,8, młodzieżowy 0,7, a minimum to 1 mecz w tygodniu
- **Trenera obszaru**: jego umiejętność w tym obszarze, nie ogólna ocena (wzór z Sokkera)
- **Ośrodka treningowego**: od 0,85 dla poziomu 1 do 1,15 dla poziomu 10
- **Profesjonalizmu i Ambicji**: od 0,8 do 1,2
- **Luki do PA**: im bliżej sufitu, tym wolniej; przy CA = PA przyrost spada niemal do zera

Zapas potencjału (PA − CA) losowany przy tworzeniu zawodnika zależy od wieku i jest skalowany jego poziomem (×0,5 przy CA 50 do ×1,3 przy CA 130): utalentowany 19-latek z IV ligi zwykle gra już wyżej. Średni potencjał naboru w akademii to poziom klubu − 8 + 0,15 × (poziom klubu − 100) + ośrodek młodzieżowy + siła ligi, więc małe akademie dają juniorów wyraźnie poniżej poziomu pierwszej drużyny, a duże blisko niego. Bez tych dwóch zasad w 7-letnim przebiegu niższe ligi polskie zyskiwały 6–7 pkt poziomu, a czołowe ligi traciły 5.
- **Poziomu atrybutu**: każdy kolejny punkt wymaga ok. 7,5% więcej pracy, jak w Sokkerze

Postęp liczony jest w ułamkach punktu. Gracz widzi pasek do następnego punktu, a moment awansu („pop”) pokazuje powiadomienie w poniedziałek. To najbardziej satysfakcjonujący element Sokkera i zostaje w całości.

### Obciążenie i ryzyko

Intensywność ma 3 poziomy. Wysoka daje +15% przyrostu i więcej kontuzji oraz zmęczenia, niska odwrotnie. Zawodnik z kondycją poniżej 70% trenujący wysoko dostaje ostrzeżenie od trenera przygotowania fizycznego.

### Regres z wiekiem

Każdy atrybut ma pasek postępu także w dół. Najwcześniej słabnie Szybkość (od 28 lat), potem Wytrzymałość, Siła i Zwinność (od 30), technika (od 32), a atrybuty mentalne dopiero po 35. Bramkarze starzeją się o 3 lata wolniej. Wysoki Profesjonalizm przesuwa regres o pół roku do półtora roku. Mentalne atrybuty rosną dłużej: ich krzywa wieku jest przesunięta o 4 lata.

Kalibracja (cały świat, 5 lat gry): 17-latek z PA o ok. 55 wyżej od CA ma po roku ok. 61% potencjału, w wieku 20 lat ok. 68%, w wieku 22 lat ok. 77%. Zawodnik 30-letni traci w 3 lata ok. 8 punktów CA. Średni poziom lig zostaje stały: Ekstraklasa ok. 115, Premier League ok. 143.

### Mentoring i nauka cech

- **Grupy mentorskie** liczą 3–5 zawodników. Starszy zawodnik z wysokim Przywództwem i Profesjonalizmem przez kilka miesięcy przenosi część swoich ukrytych cech na młodszych.
- **Nawyki** (np. „schodzi do środka”, „dośrodkowuje z głębi”) można wyuczyć w 8–16 tygodni. Nawyk wpływa na zachowanie zawodnika w silniku meczowym, a nie na jego CA.
- **Przekwalifikowanie** na nową pozycję trwa 3–9 miesięcy. Poziomy znajomości pozycji: obca, słaba, przyzwoita, naturalna.

### Mentoring i nawyki (stan implementacji, etap 7)

- **Nawyki** (6): strzela z dystansu, często prowadzi piłkę, schodzi do środka, dośrodkowuje z głębi, szuka prostopadłych podań, gra prosto. Zawodnik ma najwyżej 3. Generator daje ok. 35% zawodników jeden albo dwa nawyki typowe dla pozycji (częściej starszym), z osobnego ziarna, więc reszta losowania świata się nie zmienia. W silniku nawyk zmienia ocenę decyzji zawodnika z piłką (strzał, podanie, prowadzenie, dośrodkowanie, kierunek dryblingu). Test 30 meczów, gdy nawyk ma cała drużyna: strzały z dystansu +35% strzałów, gra prosto −16% strzałów i więcej celnych podań. Nawyki z generatora w 300 meczach Ekstraklasy: 2,70 gola na mecz zamiast 2,54 bez nawyków (+6%), strzałów +9%.
- **Nauka nawyku**: gracz wybiera nawyk w karcie zawodnika; trwa 8–16 tygodni (dłużej u starszych i mniej profesjonalnych), na koniec szansa 30–95% (profesjonalizm, wiek). Oduczenie jest natychmiastowe.
- **Grupy mentorskie**: mentor (24+ lata) i 1–4 podopiecznych (do 23 lat, co najmniej 4 lata młodszych) z tego samego klubu. Co tydzień podopieczny może zyskać punkt Profesjonalizmu, Ambicji, Regularności lub Odporności na presję, jeśli mentor ma ją wyższą (szansa rośnie z Przywództwem i Profesjonalizmem mentora); słaby mentor rzadziej obniża te cechy. Rzadko podopieczny przejmuje nawyk mentora. Grupa traci zawodników, którzy odeszli z klubu.
- **Stan implementacji:** przekwalifikowanie w karcie zawodnika (Pozycje): znajomość rośnie co tydzień, pełny kurs od pozycji obcej trwa 13–39 tygodni (18 w tej samej formacji, 30 w innej; młodzi do 21 lat ×0,75, od 30 lat ×1,3; profesjonalizm skraca), uraz powyżej tygodnia wstrzymuje postęp; poziomy: obca (0–5), słaba (6–12), przyzwoita (13–19), naturalna (20). Znajomość pozycji obniża ocenę na pozycji do 55% (obca). Kluby AI na początku każdego sezonu tworzą do 2 grup mentorskich (weteran 27+ o wpływie co najmniej 60% i do 3 najzdolniejszych młodych), a w ok. 30% klubów jeden młody zawodnik uczy się nawyku typowego dla pozycji. Kluby AI nie przekwalifikowują zawodników.

## Akademia

Akademia łączy stały nabór z Sokkera (junior siedzi w szkółce tygodniami i rośnie na oczach gracza) z dorocznym naborem z FM. Pierwszy daje ciągłe zaangażowanie, drugi „dzień prawdy” raz w sezonie.

### Trzy szczeble

1. **Szkółka (12–15 lat).** Do 30 miejsc, jak w Sokkerze. Juniorzy przychodzą co tydzień z naboru, a ich liczba zależy od sieci skautów młodzieżowych i reputacji akademii. Gracz widzi tylko ogólny poziom i pasek talentu, czyli ile tygodni zajmuje jeden wzrost. Szkółka nie ma kontraktów, tylko koszt utrzymania na głowę.
2. **Drużyna U19 (16–18 lat).** Gra w lidze młodzieżowej kraju (symulacja uproszczona). Zawodnicy mają już pełne atrybuty i podpisują pierwszy kontrakt.
3. **Rezerwy (opcjonalnie, od akademii 6+).** Drużyna rezerw gra w prawdziwej lidze, w Polsce najniżej III liga, bez prawa awansu do ligi, w której gra pierwszy zespół. To daje minuty seniorskie dla zawodników 18–21.

### Dzień naboru

Raz w sezonie (1 kwietnia) szkółka „wypuszcza” rocznik 15-latków: gracz wybiera, kto przechodzi do U19, a reszta odchodzi. AI przyjmuje do 5 juniorów na nabór, a kadra U19 liczy do 12 zawodników. Wtedy odsłania się pozycja, osobowość i pełne atrybuty. W grze gracz ma 14 dni na wybór (Kadra → Akademia: lista całego rocznika z oceną i szacunkiem potencjału, zaznaczanie do liczby wolnych miejsc w U19); bez decyzji wybiera asystent, tak jak AI. Rocznik ma 0–2 „złote talenty” (PA 160+), a ich szansa rośnie z poziomem akademii i z Szefem akademii. W silniku szansa jest dodatkowo mnożona przez reputację klubu i siłę ligi kraju (od ×0,02 w małym klubie z niskiej ligi do ×1,6 w czołowym klubie mocnej ligi), żeby setki małych polskich akademii nie produkowały gwiazd kadry.

### Cykl roczny (1 lipca)

- Wszyscy zawodnicy i juniorzy szkółki są o rok starsi.
- Emerytury: od 32 lat, z rosnącą szansą (5% w wieku 32 lat, 38% w wieku 35 lat, 90% od 38 lat); bramkarze 2 lata później.
- 19-latkowie z U19 przechodzą do pierwszej drużyny, jeśli dorównują rezerwowym albo mają wyraźny potencjał. Pozostali trafiają na listę wolnych zawodników.
- Wolni zawodnicy bez klubu co tydzień mogą skończyć z zawodową piłką: 34+ lat 25% na tydzień, 31+ lat po 8 tygodniach 10%, po 12 tygodniach 2%, po 26 tygodniach 8%, po roku bez klubu każdy. Kluby AI przy uzupełnianiu kadry najpierw biorą wolnych w szerszym przedziale poziomu (−30/+10 CA), dopiero potem generują nowych zawodników. Efekt: ok. 600–1000 wolnych i stała liczba zawodników w pamięci.
- Wolny zawodnik pamięta atrakcyjność ostatniego klubu (reputacja, siła ligi, poziom rozgrywek). Ofertę z wyraźnie słabszego klubu odrzuca, a od nieco słabszego żąda wyższej pensji (+4% za punkt różnicy). Oba warunki słabną z każdym tygodniem bez klubu i znikają po pół roku. Wcześniej kluby z III–IV ligi podpisywały za darmo młodzież zwolnioną przez kluby z całej Europy, przez co poziom tych lig rósł z roku na rok.
- AI uzupełnia braki na pozycjach: najpierw wolni zawodnicy na poziomie zmiennika (do 4 pkt poniżej średniej 15 najlepszych w klubie), potem nowo wygenerowani zawodnicy (regeny) ok. 12 pkt poniżej tej średniej, młodsi niż 24 lata jeszcze niżej (2,5 pkt za rok). Kadra seniorów liczy najwyżej 28 osób.
- **Stały poziom świata:** przy generowaniu młodzi seniorzy startują poniżej szczytu (18 lat: −16 pkt względem średniej klubu, dochodzą do niej ok. 24. roku życia, szczyt 25–30 lat), a zapas potencjału maleje z wiekiem (do 19 lat +15–50, do 23 lat +3–25, do 27 lat +0–7). Potencjał juniora w akademii zależy od poziomu klubu: średnio poziom − 8 + obiekty akademii, odchylenie 16, plus rzadkie wielkie talenty. W 7-letniej symulacji średni poziom lig zostaje stały (wcześniej czołówka rosła o ok. 20 pkt, a z nią pensje, przez co niższe ligi popadały w długi).
- Wolny zawodnik kończy karierę w wieku 33+ albo po roku bez klubu (do 23 lat po 78 tygodniach).
- **Emeryci znikają ze świata gry** (nie zajmują pamięci telefonu). Część zostaje w piłce jako bezrobotni trenerzy, asystenci, menedżerowie albo skauci. Szansa zależy od licencji zdobytej w trakcie kariery: bez licencji ok. 6%, z licencją C ok. 30%, B ok. 45%, A ok. 60%, więcej dla liderów i byłych gwiazd. Rola wynika z kariery: były bramkarz z licencją zostaje trenerem bramkarzy, lider z licencją B lub A menedżerem albo asystentem, zawodnik bez licencji skautem. Atrybuty trenerskie biorą się z jego atrybutów piłkarskich (np. taktyka z Decyzji i Ustawiania się, motywacja z Przywództwa), a reputacja z najwyższego CA w karierze. W symulacji świata do sztabu przechodzi ok. 5% emerytów.
- **Kursy trenerskie w trakcie kariery**: od 25 lat zawodnik może co roku zdobyć kolejny poziom licencji (C, B, A; Pro dopiero po karierze). Szansa ok. 3% rocznie, do 12% u profesjonalnych liderów.

### Czynniki jakości

| Czynnik | Skala | Na co wpływa |
| --- | --- | --- |
| Obiekty akademii | 1–10 | Sufit PA rocznika i tempo wzrostu |
| Szef akademii (sztab) | atrybuty trenerskie + osobowość | Osobowość juniorów, szansa na złoty talent |
| Trener juniorów | ogólna ocena (jak w Sokkerze) | Tempo wzrostu w szkółce |
| Sieć rekrutacji | lokalna / regionalna / krajowa / międzynarodowa | Liczba i zróżnicowanie napływu |
| Budżet akademii | waluta / tydzień | Koszt wszystkich powyższych |

### Zasady ligowe i reguła młodzieżowca

Liga może mieć regułę młodzieżowca, czyli obowiązek wystawienia zawodnika U22 w jedenastce. Każdy kraj ma ją włączoną albo wyłączoną, a gracz może to zmienić przy nowej grze. Do tego dochodzą limity zawodników spoza kraju i obowiązek „wychowanków” w kadrze europejskiej (min. 4 z akademii klubu).

### Sprzedaż i wypożyczenia wychowanków

Wychowanek ma znacznik „wychowanek klubu” na całą karierę. Przy jego kolejnych transferach klub dostaje automatycznie 5% od każdej kwoty (uproszczona solidarność). To nagradza dobrą akademię w słabym klubie: tak buduje się klub z IV ligi.

## Stadion i infrastruktura

Stadion rozbudowuje się jak w Sokkerze: cztery trybuny, każda podzielona na sektory, każdy sektor z własnym typem miejsc, kosztem i czasem budowy. Ponad to dochodzą wymogi licencyjne lig, które zmuszają klub z ambicjami do inwestycji.

### Trybuny i sektory

Każda trybuna (północna, południowa, wschodnia, zachodnia) ma 1–6 sektorów. Sektor ma rozmiar i jeden typ miejsc:

| Typ miejsc | Pojemność na moduł | Koszt budowy (względny) | Czas budowy | Cena biletu (mnożnik) | Uwagi |
| --- | --- | --- | --- | --- | --- |
| Miejsca stojące | 1000 | 1× | 2 tyg. | 0,6× | Zakazane w Ekstraklasie i pucharach europejskich |
| Ławki | 800 | 1,5× | 3 tyg. | 0,8× | Minimum dla II ligi |
| Krzesełka | 700 | 2,5× | 4 tyg. | 1,0× | Wymagane od I ligi |
| Krzesełka zadaszone | 700 | 4× | 6 tyg. | 1,3× | Mniejszy spadek frekwencji przy złej pogodzie |
| Loże VIP | 40 | 10× | 8 tyg. | 8× | Przychód sezonowy, przyciąga sponsorów |
| Sektor gości | 500 | 2× | 3 tyg. | 1,0× | Obowiązkowe min. 5% pojemności |

W trakcie budowy sektor jest zamknięty, a jego miejsca są niedostępne. Klub może budować jeden sektor naraz, a od reputacji 60 dwa. Tak jak w Sokkerze, opłaca się planować budowę na przerwę między rundami.

### Infrastruktura dodatkowa

| Obiekt | Poziomy | Efekt |
| --- | --- | --- |
| Oświetlenie | 0 / 500 / 1200 / 1400 lx | Wymóg licencji; bez niego tylko mecze w dzień |
| Murawa | naturalna / z podgrzewaniem / hybrydowa | Kontuzje, mecze zimowe, styl gry (krótkie podania działają lepiej na hybrydzie) |
| Telebim | brak / mały / duży | Frekwencja +2–4%, przychód z reklam |
| Sklep klubowy | 1–5 | Przychód z pamiątek, zależny od bazy kibiców |
| Gastronomia | 1–5 | Przychód na kibica w dniu meczu |
| Parking i dojazd | 1–3 | Pułap frekwencji przy dużych stadionach |
| Ośrodek treningowy | 1–10 | Trening i kontuzje (sekcja Trening) |
| Obiekty akademii | 1–10 | Sekcja Akademia |
| Centrum medyczne | 1–5 | Krótsze kontuzje |

### Licencje

Każda liga ma minimalne wymagania, sprawdzane przed rozpoczęciem sezonu. Przykład dla Polski (wartości gry, uproszczone względem prawdziwych przepisów licencyjnych):

| Liga | Min. pojemność | Miejsca | Oświetlenie | Podgrzewana murawa |
| --- | --- | --- | --- | --- |
| Ekstraklasa | 4500 | tylko siedzące, min. 50% zadaszonych | 1200 lx | tak |
| I liga | 2500 | tylko siedzące | 500 lx | nie |
| II liga | 1000 | ławki dozwolone | 500 lx | nie |
| III i IV liga | brak | dowolne | brak | nie |

Klub bez licencji ma dwie opcje: grać na wynajętym stadionie innego miasta (koszt i spadek frekwencji o 40%) albo nie dostać awansu. Puchary europejskie mają własne kategorie stadionu (sekcja Puchary).

### Stadion miejski

Część klubów, zwłaszcza w Polsce i na Wschodzie, gra na stadionie miejskim. Taki klub płaci czynsz (procent od biletów) i nie może sam rozbudowywać trybun. Może za to wnioskować do miasta o modernizację: decyzja zależy od wyników, frekwencji i budżetu miasta i zapada raz w roku. Może też wykupić stadion za dużą jednorazową kwotę.

### Finansowanie budowy

Budowę można sfinansować gotówką, kredytem bankowym (oprocentowanie zależne od zadłużenia, 3–10 lat), sprzedażą nazwy stadionu sponsorowi (kontrakt 3–5 lat) albo dotacją miejską (tylko przy stadionie miejskim i awansie do wyższej ligi).

### Popyt na bilety

Frekwencja na mecz to minimum z pojemności i popytu. Popyt zależy od:

- bazy kibiców i reputacji klubu,
- formy (ostatnie 5 meczów) i pozycji w tabeli,
- rangi rywala, derby (×1,5) i stawki meczu,
- dnia tygodnia, pory roku i pogody (z wyjątkiem miejsc zadaszonych),
- ceny biletu względem oczekiwań kibiców: krzywa elastyczności dla każdego typu miejsc osobno.

Gracz ustala cenę dla każdego typu miejsc, a także karnetów (sprzedawanych latem, 15–30% kibiców, stały przychód). Asystent podpowiada cenę maksymalizującą przychód i pokazuje, co jest maksymalizowane: przychód czy frekwencja. Wysoka frekwencja buduje bazę kibiców na przyszłość.

## Negocjacje: zawodnicy, sztab, transfery
- Pula bezrobotnych sztabowców: co tydzień uzupełniana do 30 osób w każdej roli w Europie i 4 w kraju klubu gracza (jakość nieco poniżej sztabu klubów, z których pochodzą). Wcześniej bezrobotni pojawiali się tylko po zwolnieniach, więc na starcie gry nie było kogo zatrudnić.

Negocjacje są głębokie jak w FM, ale trwają 3–5 rund zamiast dowolnej liczby. Każda strona ma pasek cierpliwości, a agent ma osobowość. Ten sam silnik obsługuje kontrakty zawodników, sztabu i transfery między klubami.

### Kontrakt zawodnika

| Element | Opcje |
| --- | --- |
| Pensja tygodniowa | kwota |
| Długość | 1–5 lat (U18 maks. 3) |
| Premia za podpis | kwota jednorazowa |
| Rola w drużynie | gwiazda, podstawowy, rotacyjny, rezerwowy, perspektywiczny |
| Premie | za występ, za gola lub czyste konto, za awans, za utrzymanie |
| Klauzula odstępnego | kwota; osobno dla klubów krajowych i zagranicznych |
| Podwyżka roczna | 0–15% |
| Zmiana pensji przy awansie lub spadku | +X% / −X% |
| Opcja przedłużenia | jednostronna dla klubu, o 1 rok |
| Obietnice | minuty, wzmocnienia, odejście przy dobrej ofercie, rozwój (np. przekwalifikowanie) |

### Przebieg negocjacji

1. **Rozmowa wstępna.** Zawodnik lub agent podaje oczekiwania. Ich wysokość zależy od CA, reputacji, Ambicji, obecnej pensji i konkurencyjnych ofert.
2. **Rundy ofert (maks. 5).** Każda oferta jest oceniana jako „łączna wartość dla zawodnika”. Elementy mają różne wagi zależne od osobowości: najemnik patrzy na pensję i premię, ambitny na rolę i klauzulę, lojalny na długość kontraktu.
3. **Cierpliwość.** Spada przy ofertach wyraźnie poniżej oczekiwań. Gdy dojdzie do zera, rozmowy kończą się, a zawodnik nie wróci do stołu przez 3 miesiące.
4. **Podsumowanie.** Widać, które obietnice padły; trafiają one do zakładki „Obietnice” z terminem.

Złamana obietnica obniża morale zawodnika, a pośrednio całej szatni, jeśli zawodnik ma wysoką pozycję w hierarchii.

### Agenci

Agenci są generowani jak zawodnicy: mają nazwisko i cechy (Chciwość, Cierpliwość, Wpływ). Jeden agent prowadzi wielu zawodników, więc relacja z nim (od -10 do +10) przenosi się na kolejne rozmowy. Agent bierze prowizję (5–15% przy transferze), którą klub płaci przy podpisaniu.

### Sztab

| Rola | Kluczowe atrybuty | Limit (rośnie z reputacją) |
| --- | --- | --- |
| Asystent trenera | Taktyka, Ocena zawodników, Motywacja | 1 |
| Trener (obszary treningu) | po jednej umiejętności na każdy z 9 obszarów, jak w Sokkerze | 2–6 |
| Trener bramkarzy | Bramkarz | 1–2 |
| Trener przygotowania fizycznego | Fizyczne, Medycyna sportowa | 1–2 |
| Trener stałych fragmentów | Stałe fragmenty, Taktyka | 0–1 |
| Fizjoterapeuta / lekarz | Medycyna sportowa | 1–4 |
| Skaut | Ocena potencjału, Ocena umiejętności, znajomość regionu | 1–8 |
| Szef akademii | Praca z młodzieżą, osobowość | 1 |
| Trener juniorów | Praca z młodzieżą (jako jedna ocena ogólna) | 1–3 |
| Dyrektor sportowy (opcjonalny) | Negocjacje, Ocena zawodników | 0–1 |

Negocjacje ze sztabem są krótsze: pensja, długość, rola i maks. 3 rundy. Dyrektor sportowy może przejąć rozmowy kontraktowe i transferowe, gdy gracz nie chce się nimi zajmować. Wynik zależy od jego atrybutu Negocjacje.

### Transfery między klubami

Oferta transferowa może zawierać:

- kwotę gotówkową, płatną od razu albo w ratach (do 36 miesięcy),
- bonusy warunkowe: po X występach, po awansie, po powołaniu do reprezentacji,
- procent od kolejnego transferu (sell-on, 5–50%),
- zawodnika w rozliczeniu,
- wypożyczenie z opcją lub obowiązkiem wykupu, z podziałem pensji.

Klub AI ocenia ofertę według potrzeb kadrowych, sytuacji finansowej, wartości rynkowej i znaczenia zawodnika dla drużyny. Odpowiada kontrofertą albo odmową z powodem („nie sprzedajemy kluczowego zawodnika w trakcie sezonu”). Wartość rynkowa liczona jest z CA, wieku, długości kontraktu, reputacji ligi i formy, a następnie korygowana przez faktyczne transakcje w świecie gry.

### Okna i wolni zawodnicy

Kalendarz ma dwa okna transferowe (lato: 1.07–31.08, zima: 1.01–31.01). Zawodnik z kontraktem kończącym się za mniej niż 6 miesięcy może podpisać umowę wstępną z innym klubem (zasada Bosmana). Wolni zawodnicy dostępni są przez cały rok.


Okna w kalendarzu wiosna–jesień: 15.01–31.03 (przed sezonem) i 1.07–31.07. Kontrakty kończą się 30 czerwca albo 31 grudnia, zależnie od kalendarza kraju.

### Rynek AI i pieniądze (stan implementacji)

- **Cena wywoławcza** = wartość rynkowa × znaczenie w kadrze: 3 najlepszych ×1,6, podstawowi ×1,3, rotacja ×1,05, rezerwowi ×0,85, juniorzy ×1,25. Zadłużony klub schodzi z ceny o 15%. W zimowym oknie kluby nie sprzedają 3 najlepszych zawodników (chyba że ktoś zapłaci klauzulę).
- **Ocena oferty**: raty obniżają jej wartość o 2% na każde 6 miesięcy, procent od kolejnego transferu ją podnosi. Od 97% ceny klub akceptuje, od 60% składa kontrofertę, poniżej odrzuca z podaniem powodu. Maksymalnie 3 rundy.
- **Przepływy pieniędzy**: 25% z góry i reszta w ratach miesięcznych (do 36), procent od kolejnego transferu dla poprzedniego klubu, 5% solidarności dla klubu, który wychował zawodnika, prowizja agenta (5–15%), premia za podpis.
- **Kluby AI** kupują na pozycji z największą potrzebą (brak minimum w kadrze albo najsłabszy podstawowy zawodnik). Płacą cenę wywoławczą, mają budżet (60% salda + miesiąc przychodów) i limit pensji (75% przychodu). Nie sprzedają, gdy zostałyby z kadrą poniżej 22 seniorów albo poniżej minimum na pozycji. Za zawodnika gracza składają ofertę do skrzynki, ważną 7 dni; gracz przyjmuje, odrzuca albo kontruje, a AI przyjmuje kontrofertę do 125% ceny.
- **Wygasające kontrakty AI**: przydatnych zawodników klub zwykle przedłuża (80%), resztę puszcza wolno. Wychowanek U19 w wieku 19 lat dostaje pierwszy zawodowy kontrakt na 3 lata albo odchodzi.
- **Przychody** pochodzą z modułu finansów (sekcja „Finanse (stan implementacji)”); budżety AI liczą się ze średniego przychodu z ostatnich tygodni. Awans daje +3 reputacji, spadek −3.
- **Wartość rynkowa** zależy od CA, wieku, potencjału młodych i długości kontraktu: średnio ok. 0,6 mln € w Ekstraklasie i ok. 30 mln € w Premier League.

## Taktyka i silnik meczowy

Silnik symuluje mecz w sposób ciągły: 22 zawodników i piłka mają pozycje na boisku przeliczane 10 razy na sekundę czasu gry. Widok 2D pokazuje mecz na żywo, jak w Sokkerze 2D, go2goal czy trybie 2D w FM, a nie strzałkami. Siatka 5×7 (35 pozycji piłki z taktyki) mówi, gdzie zawodnik powinien być, a silnik decyduje, jak i kiedy tam dobiegnie.

### Taktyka w dwóch trybach

**Tryb prosty (FM-lite):**

- ustawienie z listy 12 formacji albo własne,
- rola i zadanie dla każdego zawodnika (ok. 25 ról, np. rozgrywający z głębi, wahadłowy, fałszywa dziewiątka, ofensywny obrońca),
- mentalność w 5 poziomach (od bardzo defensywnej do bardzo ofensywnej),
- 8 instrukcji drużynowych: tempo, szerokość, długość podań, wysokość linii obrony, pressing, pułapka ofsajdowa, gra na kontrę, wejścia za plecy.

**Tryb zaawansowany (Sokker):**

- edytor 35 pozycji piłki: dla każdej strefy z piłką ustawiasz pozycję każdego zawodnika,
- narzędzia z Sokkera: kopiowanie, odbicie lustrzane, przesuwanie całej linii, a do tego interpolacja (ustawiasz 6 kluczowych stref, resztę gra wylicza sama),
- kontrola płynności: ostrzeżenie, gdy zawodnik musi przebiec za dużo między sąsiednimi strefami.

Tryb prosty generuje pod spodem mapę pozycji, więc gracz może zacząć od prostego i dopracować taktykę w edytorze.

### Zgranie taktyczne

Można trenować 3 taktyki naraz, z podziałem 60/20/20 jak w FM24. Zgranie rośnie z treningiem drużynowym i wspólnymi minutami. Niskie zgranie zwiększa liczbę błędów pozycyjnych i niecelnych podań. Nowy zawodnik potrzebuje ok. 6 tygodni na pełne zgranie.

### Jak liczy się mecz

1. **Krok symulacji to 0,1 s czasu gry**, czyli 54 000 kroków na 90 minut.
2. **Cel ruchu**: każdy zawodnik dostaje punkt docelowy z mapy pozycji dla strefy, w której jest piłka. Silnik koryguje go o krycie, pressing, wbieganie w wolne miejsce i instrukcje. Ustawianie się i Pracowitość decydują, jak trafnie i jak chętnie zawodnik to robi.
3. **Ruch**: przyspieszenie i prędkość maksymalna wynikają z Szybkości i Zwinności i spadają wraz z kondycją. Zawodnicy omijają się nawzajem.
4. **Decyzje**: zawodnik z piłką decyduje co 0,5–1 s albo od razu, gdy jest pod presją. Wybiera podanie, drybling, dośrodkowanie, strzał albo wybicie na podstawie rzeczywistego ustawienia rywali: linii podań i odległości. Wpływ mają Decyzje, Wizja, rola, nawyki i instrukcje.
5. **Piłka**: prosty model 2,5D z prędkością, tarciem i wysokością lotu dla górnych podań i dośrodkowań. Przechwyt następuje, gdy rywal zdąży do toru piłki, a o wyniku starcia decyduje pojedynek atrybutów (Odbiór, Ustawianie się, Technika, Podania, Gra głową). Każdy atrybut działa tam, gdzie powinien, a nie przez częstotliwość ryzykownych zagrań: Podania decydują o celności i łatwości przyjęcia, Wizja o tym, jak trudno przeciąć podanie i czy zawodnik widzi spalonego partnera, Decyzje o utrzymaniu się przy piłce pod presją i mniejszym szumie wyboru, Dośrodkowania o tym, czy piłka trafi do partnera w polu karnym i jak dobra będzie okazja do strzału głową. Pomiar (1500–2000 meczów na atrybut, rywal to ta sama drużyna): +4 w jednym atrybucie u wszystkich zawodników daje od +0,03 (Dośrodkowania) do +0,26 gola na mecz (Technika), żaden atrybut nie pogarsza wyniku; +1 we wszystkich atrybutach daje ok. +0,5 gola na mecz.
6. **Strzał**: model xG z pozycji strzelca i ustawienia obrońców oraz bramkarza, a potem Wykończenie kontra Refleks bramkarza.
7. **Modyfikatory**: forma, kondycja, morale, ogranie, zgranie, murawa i presja meczu.

**Balans szybkości.** W ruchu ciągłym Szybkość ma fizyczne znaczenie, więc ryzyko jej dominacji, znanej z testów FM24, jest większe. Przeciwdziałamy temu na trzy sposoby. Rozpiętość prędkości maksymalnej jest zawężona (atrybut 1–20 daje ok. 7,0–9,0 m/s). Sprint szybko zużywa kondycję. Zawodnik z dobrym Ustawianiem się rusza wcześniej, bo przewiduje akcję. Balance-harness sprawdza wpływ Szybkości na wyniki w każdej wersji silnika.

**Mecze, których gracz nie ogląda**, liczy ten sam silnik w trybie zgrubnym: 2 kroki na sekundę zamiast 10, bez wygładzania ruchu. Balance-harness pilnuje, by oba tryby dawały te same rozkłady wyników. Jeśli prototyp pokaże, że tryb zgrubny jest za wolny na telefonie przy 8 krajach aktywnych, zapasowym rozwiązaniem jest model posiadań oparty na strefach.

**Normalizacja poziomu.** Przed meczem atrybuty obu drużyn przesuwane są tak, by średnia meczu równała się średniej jedenastek Ekstraklasy. O przewadze decyduje różnica umiejętności, a nie poziom ligi. Bez tego słabe drużyny strzelały w silniku o połowę mniej goli, a w prawdziwej piłce niższe ligi mają podobną liczbę bramek co najwyższe.

### Widok meczu

- **Na żywo 2D (domyślny)**: boisko z góry, zawodnicy jako kółka z numerami (opcjonalnie z nazwiskiem pod spodem), piłka z cieniem pokazującym wysokość lotu. Animacja w 60 klatkach na sekundę, wygładzana między krokami symulacji. Kamera pokazuje całe boisko albo śledzi piłkę z przybliżeniem.
- **Tempo oglądania**:
  - pełny mecz przy 1× trwa 90 minut, dla chętnych,
  - domyślny skrót to 6× (ok. 15 minut), a spokojne fragmenty przewijają się automatycznie szybciej,
  - tryb „tylko najważniejsze akcje” trwa 3–5 minut,
  - pauza i przełączanie tempa są dostępne w każdej chwili.
- **Powtórki**: gra trzyma w pamięci ostatnie 20 s pozycji, więc gol albo kontrowersyjna sytuacja ma natychmiastową powtórkę. Zapisywane są tylko najważniejsze akcje (ok. 10 s każda), nie cały mecz.
- **Komentarz tekstowy** jako pasek pod boiskiem albo osobny tryb oglądania.
- **Wynik natychmiastowy** dla meczów, których gracz nie chce oglądać.
- **Statystyki**: posiadanie, strzały, xG, mapa podań, przewaga w czasie, oceny zawodników 1–10.

W trakcie meczu gracz może zrobić 5 zmian w 3 okienkach, zmienić mentalność, instrukcje i taktykę na jedną z wytrenowanych oraz dać krótkie polecenie (“spokojnie”, “naciskać”). Zmiana działa od razu i jest widoczna na boisku, bo zawodnicy przesuwają się do nowych pozycji.

### Widok meczu (stan implementacji, etap 5)

- **Tryb „Tylko akcje”** (przycisk na ekranie przedmeczowym albo przełącznik w trakcie meczu): mecz liczy się w tle bez rysowania, a ekran odtwarza 2× szybciej klipy akcji – gole, obrony bramkarza, niecelne strzały, rzuty karne i czerwone kartki. Niegroźne strzały nie robią klipu: niecelne poniżej 0,10 xG i obronione poniżej 0,06 xG. Klip obejmuje ok. 10 s przed zdarzeniem i 2,5 s po nim; dobitki i karne po faulu łączą się w jeden klip z podpisem najważniejszego zdarzenia. Klipów jest mniej niż strzałów (szacunek bez pomiaru na telefonie: ok. 10–20 na mecz). Klip można pominąć. Na komputerze sam mecz liczy się w 1–2 s.
- **Powtórki goli**: sesja trzyma w buforze ostatnie 14 s ramek (co 0,1 s). Każdy gol zapisuje klip (ok. 125 ramek, ok. 25 KB) i można go obejrzeć w tempie 1× w trakcie meczu („Powtórki”) i po końcowym gwizdku („Powtórki goli”). Klip zapamiętuje ustawienie zawodników z chwili akcji (numery, kto był na boisku), a ostatnie 4,5 s przed golem leci w zwolnionym tempie (0,5×) z płynnym przybliżeniem na piłkę (×1,9).
- **Statystyki na żywo** (odświeżane co pół sekundy): posiadanie, strzały i celne, xG, podania i ich celność, odbiory, rożne, faule, spalone, kartki, zmiany.
- **Taktyka z boiska**: nastawienie (5 poziomów), pressing (niski, średni, wysoki) i ustawienie (4-4-2, 4-2-3-1, 4-3-3). Zmiana ustawienia działa od razu: bramkarz zostaje, a zawodnicy z pola dostają nowe role według dopasowania do pozycji (zachłannie, od najlepiej pasujących par). W relacji pojawia się wpis o zmianie ustawienia i pressingu.

### Zmiany: na żywo i polecenia warunkowe

Decyzja: model hybrydowy. Mecz oglądany jest liczony na bieżąco, więc zmiany na żywo działają jak w FM. Zmiana zgłoszona w trakcie akcji wchodzi przy najbliższej przerwie w grze (aut, faul, gol), jak w prawdziwym meczu. Meczów, których gracz nie ogląda, nie da się prowadzić ręcznie, więc przed meczem ustawia polecenia warunkowe w stylu Sokkera:

| Warunek | Przykład |
| --- | --- |
| Przedział minut | „od 60. do 75. minuty” |
| Stan wyniku | wygrywamy, remis, przegrywamy, nie wygrywamy, nie przegrywamy, dowolny |
| Kondycja zawodnika | „gdy kondycja spadnie poniżej 65%” |
| Kartka | „gdy zawodnik ma żółtą kartkę” (ochrona przed czerwoną) |

Polecenie to zmiana zawodnika albo zmiana instrukcji (mentalność, pressing, tempo, szerokość). Polecenie wykonuje się raz, przy pierwszej przerwie w grze, gdy wszystkie warunki są spełnione. Limit 5 zmian w 3 okienkach obowiązuje w obu trybach.

Bez poleceń mecz prowadzi asystent: od 58. minuty zdejmuje najbardziej zmęczonych (kondycja poniżej 66%), przy porażce po 70. minucie przechodzi na grę ofensywną, przy prowadzeniu po 80. minucie na defensywną. Gdy gracz sam zmieni w trakcie meczu ustawienie albo instrukcje, asystent już ich nie rusza (dalej zdejmuje zmęczonych). Zmiany po kontuzji są zawsze automatyczne. Po czerwonej kartce dla bramkarza wchodzi bramkarz z ławki, a gdy nie ma już zmian, do bramki staje zawodnik z pola.

### Przepisy w silniku

- **Spalony**: linia spalonego to przedostatni obrońca (nie bliżej niż połowa boiska). Napastnicy trzymają się linii, a ich błąd zależy od Ustawiania się; podający z wysoką Wizją i Decyzjami rzadziej zagrywa na spalonego. Spalonego nie ma po aucie, rzucie od bramki i rzucie rożnym.
- **Faule**: szansa faulu przy odbiorze rośnie przy słabym Odbiorze, w tercji ataku rywala, a maleje w polu karnym i u zawodnika z żółtą kartką (gra ostrożniej). Faul w polu karnym to rzut karny.
- **Kartki**: żółta za faul taktyczny i przerwanie akcji, czerwona za faul na ostatnim obrońcy przy czystej sytuacji (część przypadków) i rzadki brutalny faul. Druga żółta = czerwona.
- **Zawieszenia**: czerwona za dwie żółte – 1 mecz, bezpośrednia – 2 mecze, co 4. żółta w lidze – 1 mecz.
- **Stałe fragmenty**: rzut wolny do 32 m na wprost to strzał bezpośredni albo dośrodkowanie, z boku pola – dośrodkowanie, dalej – rozegranie. Rzut rożny jest dośrodkowaniem albo (16%) krótkim rozegraniem. Karne wykonuje najlepszy egzekutor (Stałe fragmenty, Wykończenie, Opanowanie), skuteczność 55–92% zależnie od pojedynku z Refleksem bramkarza.
- **Zmęczenie**: kondycja spada z biegiem i sprintem, wolniej przy wysokiej Wytrzymałości. Zmęczony zawodnik ma niższe atrybuty (do −15%) i wolniej biega. Po meczu kondycja wraca dzień po dniu, szybciej przy wysokiej Wytrzymałości, wolniej po 28. roku życia. Przy meczu co 3 dni zawodnik wychodzi na boisko z ok. 80–85% kondycji.
- **Kontuzje**: kontaktowe (po faulu, częstsze przy zmęczeniu i u podatnych na urazy) i bezkontaktowe (sprint przy kondycji poniżej 75%). Długość: ok. 55% do 10 dni, 30% do 5 tygodni, 12% do 3 miesięcy, 3% dłużej. Dochodzą urazy treningowe, częstsze przy wysokiej intensywności.
- **Czas efektywny**: auty, rzuty od bramki, rożne, faule, gole, kontuzje i zmiany zatrzymują grę, więc piłka jest w grze ok. 55–60 minut.

### Orientacja ekranu

Cała gra działa w pionie i w poziomie, a mecz najlepiej ogląda się w poziomie.

| Ekran | Pion | Poziom |
| --- | --- | --- |
| Mecz | Boisko pionowo, pod nim komentarz i sterowanie | Boisko poziomo na całą szerokość; wynik, komentarz i sterowanie jako półprzezroczyste nakładki, które chowają się po dotknięciu boiska |
| Kadra, transfery, tabele | Lista, szczegóły na osobnym ekranie | Dwa panele: lista po lewej, szczegóły po prawej; tabele z dodatkowymi kolumnami |
| Taktyka i edytor 35 pozycji | Boisko pionowo, ławka pod spodem | Boisko poziomo, ławka i instrukcje z boku |
| Stadion | Rzut trybun, lista sektorów pod spodem | Rzut trybun i panel sektora obok siebie |

Obrót ekranu w trakcie meczu nie przerywa symulacji ani animacji. Te same układy dwupanelowe obsługują tablety.

### Stałe fragmenty

Kreator stałych fragmentów jest uproszczony względem FM24 (którego kreator recenzenci krytykowali jako przekombinowany): 4 warianty rzutów rożnych, 3 rzutów wolnych pośrednich, wykonawcy i jeden schemat obrony (strefa, krycie indywidualne, mieszany). Można też zdać się na trenera stałych fragmentów.

## Puchary krajowe i rozgrywki międzynarodowe

Gra ma 3 fikcyjne puchary europejskie w formacie z fazą ligową, superpuchar oraz 3 zimowe turnieje regionalne. Nazwy są fikcyjne i można je zmienić w pliku nazw. Miejsca w pucharach rozdziela ranking krajów liczony z wyników z 5 lat, jak współczynnik UEFA.

### Puchary europejskie

| Rozgrywki | Drużyny w fazie ligowej | Format | Kto gra |
| --- | --- | --- | --- |
| Liga Elity Europy | 36 | 8 meczów w fazie ligowej, miejsca 1–8 do 1/8, miejsca 9–24 w barażu, potem pary do finału | mistrzowie i czołówka najsilniejszych lig, mistrzowie słabszych lig przez eliminacje |
| Puchar Kontynentalny | 36 | jak wyżej | zdobywcy pucharów krajowych, miejsca 3–5, przegrani z eliminacji Ligi Elity |
| Trofeum Federacji | 36 | 6 meczów w fazie ligowej, dalej jak wyżej | miejsca 4–6, mistrzowie najsłabszych lig, przegrani z eliminacji Pucharu Kontynentalnego |
| Superpuchar Europy | 2 | jeden mecz w sierpniu | zwycięzcy Ligi Elity i Pucharu Kontynentalnego |

Eliminacje rozgrywane są w lipcu i sierpniu: 2–4 rundy dwumeczów, zależnie od rankingu kraju. To główna droga do Europy dla klubu z Polski. Miejsca Polski zależą od losowego rankingu startowego; przy ziarnie 2026 Polska startuje z 12. miejsca (2 miejsca w Lidze Elity, 2 w Pucharze Kontynentalnym i 1 w Trofeum Federacji), na poziomie Czech i Austrii.

### Ranking krajów

Ranking na starcie gry to fikcyjne wartości ułożone mniej więcej według siły lig (Anglia, Hiszpania, Włochy i Niemcy na górze). Później zmienia się już tylko na podstawie wyników klubów w grze. Rozkład miejsc według rankingu:

| Miejsce kraju w rankingu | Miejsca w pucharach (Elita / Kontynentalny / Federacji) |
| --- | --- |
| 1–4 | 4 / 2 / 1 |
| 5–6 | 3 / 2 / 1 |
| 7–15 | 2 / 2 / 1 |
| 16–33 | 1 / 1 / 2 |
| 34+ | 1 / 0 / 2 |

### Wymogi stadionu w pucharach

Najwyższa kategoria stadionu wymaga 8000 miejsc siedzących i zadaszonych oraz oświetlenia 1400 lx. Klub, który się nie kwalifikuje, gra na wynajętym stadionie innego klubu w kraju. To bezpośrednie połączenie pucharów z systemem rozbudowy stadionu.

### Turnieje regionalne w przerwie zimowej

To propozycja ponad wzór z FM i Sokkera: 3 zaproszeniowe turnieje w styczniu, rozgrywane w krajach z przerwą zimową. Dają pieniądze, minuty dla zawodników i reputację, ale nie punkty do rankingu.

- **Puchar Bałtycki**: Polska, Litwa, Łotwa, Estonia, Finlandia, Szwecja, Dania, Białoruś. 8 drużyn, 2 grupy plus finał.
- **Puchar Dunaju**: Austria, Węgry, Słowacja, Czechy, Serbia, Chorwacja, Rumunia, Bułgaria.
- **Puchar Wschodu**: Rosja, Ukraina, Białoruś, Mołdawia, Turcja i opcjonalnie Kaukaz.

Zaproszenie dostaje najlepszy klub z kraju, który w danym sezonie nie gra w europejskiej fazie ligowej. Turnieje odbywają się na neutralnym terenie, w ciepłym klimacie (Turcja, Cypr).

### Puchary krajowe

- **Puchar Polski**: 64 drużyny w 1/32 finału, czyli wszystkie z Ekstraklasy, I i II ligi (54) plus 10 z regionalnych eliminacji w III i IV lidze. Mecz jednorazowy u niżej notowanego klubu, finał na neutralnym stadionie w maju. Zdobywca jedzie do Pucharu Kontynentalnego.
- **Superpuchar Polski**: mistrz kontra zdobywca pucharu, w lipcu.
- **Inne kraje**: jeden puchar krajowy i superpuchar. W ligach 3-poziomowych gra w nim pełna piramida, w 2-poziomowych obie ligi.

### Puchary (stan implementacji)

- **Kalendarz:** Liga Elity gra we wtorki, pozostałe puchary europejskie w czwartki. Eliminacje od 7 lipca co 2 tygodnie (dwumecze). Faza ligowa od połowy września do końca stycznia (8 kolejek, w Trofeum Federacji 6), baraż w lutym, 1/8 w marcu, ćwierćfinały w kwietniu, półfinały na przełomie kwietnia i maja, finały pod koniec maja na neutralnym stadionie. Superpuchar Europy w sierpniu.
- **Puchary krajowe** grają we wtorki, które nie kolidują z Ligą Elity ani przerwą zimową. Najwyżej rozstawieni dostają wolny los do najbliższej potęgi dwójki, mecz u niżej notowanego, finał na neutralnym. Kolizja terminów przesuwa mecz o niższym priorytecie o dzień (europejski > krajowy puchar > liga).
- **Rozstrzygnięcie:** dwumecz liczony sumą goli, bez reguły bramek na wyjeździe, potem dogrywka i karne. Pojedynczy mecz od razu dogrywka i karne.
- **Faza ligowa:** losowanie wybiera z 25 prób układ z najmniejszą liczbą meczów drużyn z tego samego kraju. Miejsca 1–8 do 1/8 finału, 9–24 do barażu (gospodarzem rewanżu jest wyżej sklasyfikowany), w 1/8 czołowa ósemka gra ze zwycięzcami barażu, bez par z jednego kraju.
- **Przepływ przegranych:** przegrani z eliminacji Ligi Elity trafiają do eliminacji Pucharu Kontynentalnego, a przegrani stamtąd do Trofeum Federacji; przegrani z ostatniej rundy eliminacji Pucharu Kontynentalnego wchodzą od razu do fazy ligowej Trofeum.
- **Nagrody** (kwoty UEFA 2024/25): Liga Elity 18,6 mln € za fazę ligową, 2,1 mln € za zwycięstwo, 11 / 12,5 / 15 / 18,5 mln € za 1/8, ćwierćfinał, półfinał i finał, 6,5 mln € za wygraną. Puchar Kontynentalny ok. 1/4, Trofeum Federacji ok. 1/6 tych kwot. Puchar krajowy: za wygraną rundę 0,08 stawki bazowej ligi × 1,5^(runda−1), zwycięzca 1,2 stawki, finalista 0,6, superpuchar 0,5 / 0,25; zwycięzca pucharu dostaje łącznie ok. 4 mln € w Anglii i ok. 0,6 mln € w Polsce. Kluby grają na wynajętym stadionie, jeśli nie spełniają wymogów (eliminacje: 3000 miejsc siedzących i oświetlenie poziomu 2; Liga Elity: 8000 zadaszonych i VIP oraz oświetlenie poziomu 3; reszta: 4500 siedzących).
- **Ranking:** zwycięstwo 2 pkt, remis 1 (w eliminacjach połowa), bonusy za fazę ligową i każdą rundę pucharową; wartość sezonu to punkty podzielone przez liczbę klubów z kraju, ranking sumuje 5 sezonów.
- **Zawieszenia (etap 6)** liczą się osobno dla ligi, pucharu krajowego i pucharów europejskich: kartki z ligi nie blokują gry w pucharze i odwrotnie (limit żółtych w pucharach 3, w lidze 4). Status zawodnika pokazuje każde zawieszenie osobno, a skład AI i propozycja składu gracza patrzą na rozgrywki najbliższego meczu.
- **Eliminacje regionalne do Pucharu Polski (etap 6):** w każdej z 8 grup IV ligi puchar dla jej klubów i klubów III ligi z tych województw; mecze w środy u klubu z niższej ligi. Zwycięzcy (8) i 2 najlepsi finaliści (wyżej w piramidzie, wyższa reputacja) grają w Pucharze Polski następnego sezonu; zwycięzca dostaje 30 tys. €. W pierwszym sezonie gry (brak eliminacji) 10 miejsc jest losowanych z wagą reputacji; klub, który w międzyczasie awansował do II ligi, gra już jako jej członek, a jego miejsce dostaje kolejny finalista.
- **Turnieje zimowe (etap 6), 14–23 stycznia, neutralny teren:** Puchar Bałtycki (POL, LTU, LVA, EST, FIN, SWE, DEN, BLR), Puchar Dunaju (AUT, HUN, SVK, CZE, SRB, CRO, ROU, BUL), Puchar Wschodu (RUS, UKR, BLR, MDA, TUR). Zaproszenie dostaje najlepszy klub najwyższej ligi kraju spoza fazy ligowej pucharów europejskich (i spoza krajów wykluczonych); wolne miejsca do 8 biorą kolejne kluby z najsilniejszych lig. Dwie grupy po 4 (rozstawienie wężykiem), 3 kolejki, finał zwycięzców grup. W zakładce Puchary widać tabele obu grup. Startowe 150 tys. €, 50 tys. € za zwycięstwo, 400 tys. € dla zwycięzcy (finalista połowę), zwycięzca +1 reputacji; bez punktów do rankingu UEFA.
- **Sparingi zimowe:** kluby dwóch najwyższych lig każdego kraju, które nie grają w turnieju zimowym, dostają 2 stycznia do 3 sparingów (10–28 stycznia, co 3 dni) z rywalami o podobnej reputacji, także zagranicznymi, tylko w dni, w które oba kluby są wolne (±1 dzień od meczów o punkty). Na stadionie gospodarza z biletami (ok. 1/3 zainteresowania meczem ligowym, karnety nie obowiązują, mecz nie wchodzi do średniej frekwencji); bez nagród, zwycięzcy i zawieszeń; kartki z innych rozgrywek nie obowiązują. Sparingi bez udziału gracza liczone są w tle (sam wynik). Klub gracza dostaje listę sparingów w skrzynce, a w zakładce Puchary widzi tylko własne mecze.
- **Sparingi gracza:** w zakładce Rozgrywki → Puchary gracz umawia sparing: wybiera wolny termin (3–60 dni naprzód, bez dni meczów ±1 i okien reprezentacyjnych) i rywala z dwóch najwyższych lig Europy, wolnego w tym dniu. Rywal zgadza się zawsze, gdy jest najwyżej 10 pkt reputacji wyżej, potem szansa spada o 4% na punkt. Najwyżej 4 umówione sparingi naraz; zasady jak w sparingach zimowych.
- **Obozy przygotowawcze:** w tej samej zakładce gracz wysyła drużynę na 7-dniowy obóz, gdy w tym czasie nie gra meczu o stawkę (okres przygotowawczy, przerwa zimowa). Krajowy: trening w warunkach ośrodka 8/10, morale seniorów +0,3, koszt ćwierć tygodniowego przychodu (min. 15 tys. €). Zagraniczny: ośrodek 10/10, morale +0,6, 60% tygodniowego przychodu (min. 40 tys. €). Najwyżej raz na 4 miesiące; lepszy własny ośrodek nie traci na obozie.
- **Strzelcy w dogrywce:** losowani z boiska ważeni pozycją (napastnik 6, pomocnik 2,5, obrońca 0,7) i wykończeniem.

### Rosja i Białoruś

W rzeczywistości kluby z tych krajów są od 2022 roku wykluczone z rozgrywek UEFA. Gra ma przełącznik przy nowej grze: domyślnie biorą udział w pucharach (świat fikcyjny), ale można je wyłączyć. Wtedy ich miejsca przechodzą na kolejne kraje w rankingu.

### Reprezentacje

Każdy z 49 krajów ma reprezentację, złożoną z zawodników tej narodowości z całego świata gry, także z krajów w tle. Powołania podnoszą reputację i wartość zawodnika oraz zabierają go klubowi na przerwy reprezentacyjne.

Pracę w reprezentacji menedżer dostaje dopiero po zdobyciu odpowiedniej reputacji:

| Reprezentacja | Wymagana reputacja |
| --- | --- |
| Własnego kraju | krajowa 65+ |
| Słaba (miejsce w rankingu 31+) | europejska 50+ |
| Średnia (miejsca 11–30) | europejska 65+ |
| Czołowa (miejsca 1–10) | europejska 80+ |

Reprezentację z miejsc 31+ można prowadzić równolegle z klubem. Wyższe wymagają rezygnacji z pracy w klubie.

**Rozgrywki reprezentacji:**

- **Mistrzostwa Europy** co 4 lata, 24 drużyny. Eliminacje toczy się w grupach przez 2 lata poprzedzające turniej.
- **Liga Federacji** w latach bez Mistrzostw: dywizje A–D z awansami i spadkami.
- **Mecze towarzyskie** w pozostałych terminach.

Praca selekcjonera opiera się na powołaniach (kadra 23–26 zawodników), taktyce i morale. Nie ma w niej transferów ani tygodniowego treningu, są tylko krótkie zgrupowania. Federacja pełni rolę zarządu i stawia cel zależny od rankingu, np. awans na Mistrzostwa albo wyjście z grupy.

### Reprezentacje (stan implementacji)

- **Ranking Elo** 49 reprezentacji (start: 1000 + 12 × (siła kraju − 50)); waga meczu: towarzyski 20, Liga Federacji 35, eliminacje 40, turniej finałowy LF 45, ME 55; mnożnik różnicy bramek; przewaga gospodarza 60 punktów.
- **Okna reprezentacyjne**: marzec, czerwiec, wrzesień, październik, listopad; mecze w czwartek i niedzielę. Powołania w poniedziałek przed oknem: 23 zawodników (3 bramkarzy, co najmniej 7 obrońców, 7 pomocników, 3 napastników), na ME 26 (8 czerwca). Gracz-selekcjoner może podać własną listę, inaczej wybiera asystent. Uraz na co najmniej 7 dni w meczu kadry oznacza dowołanie: na miejsce kontuzjowanego przychodzi najlepszy zdrowy rodak z tej samej formacji (w kadrze gracza dowołuje asystent, gracz dostaje wiadomość). Powołanie podnosi morale (+0,3, debiutant +0,6), a pominięcie zawodnika z poprzedniej kadry obniża je zależnie od ambicji (do −0,3).
- **Zamiany i reakcje klubów:** gracz-selekcjoner może w trakcie okna zamienić kontuzjowanego albo dowołanego przez asystenta na zdrowego rodaka (Rozgrywki → Reprezentacje → „Zamień”). Kluby AI proszą o oszczędzanie zmęczonych (kondycja < 80%), weteranów (33+) i leczących uraz (60% szans na prośbę); jeśli taki zawodnik zagra 60+ minut, klub skarży się do federacji (−1 zaufania, raz na zawodnika w oknie). W drugą stronę klub gracza może poprosić selekcjonera AI o oszczędzanie powołanego zawodnika (karta zawodnika, raz w oknie): zgoda 25% + 30% przed meczem towarzyskim + 20% przy kondycji < 80% + reputacja/400 (5–90%); po zgodzie zawodnik zaczyna na ławce.
- **Przerwy w ligach**: dwa najwyższe poziomy nie grają w soboty okien ani w czasie ME (12 czerwca–10 lipca); gdy terminów brakuje, liga gra mimo to.
- **Cykl 4-letni** (ME w 2028, 2032…): rok ME – turniej (6 grup po 4, 1/8 z 4 najlepszymi trzecimi, mecze 14 czerwca–9 lipca) i jesienna Liga Federacji z turniejem finałowym w czerwcu następnego roku; rok +2 – Liga Federacji bez finałów; rok przed ME – eliminacje (10 kolejek, grupy po 5–6, awans: 2 pierwsze miejsca + najlepsze trzecie do 24 z gospodarzem).
- **Liga Federacji**: dywizje A, B, C po 16 drużyn (grupy po 4, ostatnia grupa mniejsza), awans zwycięzców grup B i C, spadek ostatnich z A i B.
- **Mecze** liczy silnik meczowy (mecz reprezentacji gracza w trybie pełnym, z zatrzymaniem „Dalej”). Występy (`caps`) i gole w kadrze; reprezentant zyskuje do +20% wartości rynkowej. Urazy z kadry wracają do klubów.
- **Selekcjonerzy AI**: brak awansu na ME przy miejscu w top 20 – zwolnienie z szansą 60%; odpadnięcie z ME wcześniej, niż wynika z rankingu – 40–80%. Wakat czeka 3 tygodnie (czas dla gracza), potem bierze go najlepszy wolny menedżer (rodak z premią).
- **Gracz-selekcjoner**: progi reputacji jak w tabeli wyżej; reprezentację z miejsc 31+ można łączyć z klubem, wyższą tylko po odejściu z klubu. Federacja stawia cel z rankingu (od utrzymania w dywizji po półfinał ME) i ocenia mecze względem oczekiwań Elo; awans na ME +20, brak awansu −45, ME ±12 za każdą rundę względem celu. Zaufanie poniżej 20 – zwolnienie.
- **Prowadzenie kadry przez gracza (etap 4)**:
  - **Powołania**: w poniedziałek przed oknem (i 8 czerwca przed ME, jeśli kadra awansowała) „Dalej” zatrzymuje się na ekranie powołań. Lista 250 najlepszych zawodników z obywatelstwem kraju, filtr po formacjach, karta zawodnika po dotknięciu nazwiska. Kadra: 18–23 zawodników (na ME do 26), co najmniej 2 bramkarzy. Na start podpowiedź: poprzednie powołania gracza (zdolni do gry), dopełnione przez asystenta; przycisk „Propozycja asystenta” i „Niech wybierze asystent”.
  - **Skład meczowy**: ekran przedmeczowy reprezentacji jak w klubie – ustawienie, jedenastka i ławka (9) z powołanych, zamiana dotknięciem; skład i ustawienie zapamiętywane między meczami kadry osobno od klubu. Niedostępnych zastępuje najlepszy wolny z kadry na tę pozycję.
  - **Odprawy**: przed meczem (sytuacja z różnicy Elo: 40 punktów ≈ 1 poziom klubu, gospodarz ±2; na ME gospodarzem jest tylko kraj-organizator) i w przerwie meczu oglądanego na żywo; skuteczność zależy od Motywacji i znajomości języka kraju reprezentacji.
  - **Wpływ selekcjonera**: Taktyka i Dyscyplina działają tak jak w klubach, także u selekcjonerów AI; u gracza bez języka kraju kadry skuteczność 80%. Selekcjonerzy AI i asystent gracza robią odprawy w przerwie (jak trenerzy AI w klubach).
  - Zakładka Rozgrywki → Reprezentacje: zaufanie federacji i cel, najbliższe mecze, ostatnie wyniki, aktualna kadra z liczbą występów.

## Finanse, zarząd i kibice

Finanse są czytelne jak w Sokkerze: tygodniowy bilans z kilkunastoma pozycjami. Zarząd z FM pilnuje oczekiwań i może zwolnić gracza. Pieniądze to główne ograniczenie rozwoju klubu z niższej ligi.

### Przychody i koszty

| Przychody | Koszty |
| --- | --- |
| Bilety i karnety | Pensje zawodników i sztabu |
| Prawa telewizyjne (zależne od ligi i miejsca w tabeli) | Utrzymanie stadionu (od liczby i typu miejsc) |
| Sponsor główny i sponsorzy pomniejsi | Utrzymanie ośrodka, akademii, centrum medycznego |
| Nazwa stadionu (opcjonalnie) | Raty kredytów i odsetki |
| Sklep, gastronomia, loże VIP | Prowizje agentów, premie |
| Transfery i procent od kolejnych transferów | Czynsz za stadion miejski |
| Nagrody za puchary i turnieje | Organizacja meczów, podróże (zależne od odległości miast) |
| Dotacja miejska (dla klubów miejskich) | Kary dyscyplinarne |

### Sponsorzy

Raz w roku klub dostaje 3 oferty sponsora głównego, a gracz wybiera jedną. Oferty różnią się strukturą: stała kwota, kwota z premią za wynik albo wyższa kwota z wymogiem (np. awans w 2 lata, inaczej kara). Kwota zależy od reputacji, bazy kibiców i lóż VIP.

### Zarząd

- **Na początku sezonu** zarząd ustala cel (np. „utrzymanie” albo „awans”) i budżet: transferowy i płacowy. Gracz może negocjować podział między nimi.
- **Zaufanie zarządu** (0–100) zależy od wyników względem celu, finansów i stosunku do kibiców. Spadek poniżej 20 oznacza zwolnienie, a gracz szuka nowej pracy w innym klubie.
- **Typ właściciela** zmienia zachowanie zarządu: miasto jest cierpliwe, ale ma mały budżet; „bogaty sponsor” daje zastrzyki pieniędzy, ale wymaga szybkich wyników i może się wycofać; akcjonariat kibiców ceni wychowanków i niskie ceny biletów.
- **Prośby do zarządu**: rozbudowa stadionu, większy budżet akademii, dodatkowy skaut. Zarząd odpowiada zależnie od zaufania i finansów.

### Kryzys finansowy

Gdy saldo jest ujemne przez 8 tygodni, zarząd wymusza sprzedaż zawodników albo obcięcie kosztów (jak ujemny budżet w FM24). Jeśli to nie wystarczy, klub traci punkty (w implementacji −5 raz na sezon; degradacja administracyjna do rozważenia). To realny scenariusz dla klubu, który przeinwestował w stadion.

### Finanse (stan implementacji)

- **Księga tygodniowa**: każdy ruch pieniędzy trafia do jednej z ok. 25 pozycji (bilety, karnety, VIP, gastronomia, sklep, TV, sponsor, nazwa stadionu, dotacja, dopłata właściciela, transfery, kredyt; pensje, pensje sztabu, utrzymanie stadionu i obiektów, czynsz, organizacja meczów, podróże, agenci, premie, odprawy, budowy, raty, kary). Klub ma bilans tygodnia, sezonu, poprzedniego sezonu i 12 ostatnich tygodni.
- **Dzień meczowy**: popyt = baza kibiców × forma × miejsce w tabeli × ranga rywala × derby (×1,5) × dzień tygodnia × pogoda × nastrój × telebim; wynajęty stadion −40%. Frekwencja liczona osobno dla każdego typu miejsc z elastycznością cenową i pułapem dojazdu (parking). Posiadacze karnetów nie płacą za bilet. Stadion miejski bierze 25% wpływów z biletów, wynajęty +15%.
- **Ceny**: gracz ustawia cenę każdego typu miejsc albo zostawia asystentowi, który maksymalizuje wpływy (0,5–3 × cena referencyjna ligi). Przy słabym popycie asystent obniża ceny, więc stadiony są zwykle dość pełne, a różnice widać w przychodzie z biletów.
- **Kultura kibicowska kraju** mnoży bazę kibiców: Anglia i Niemcy 1,25, Hiszpania, Holandia, Szkocja, Turcja 1,0, reszta Zachodu 0,85, Polska 0,68, Wschód 0,55.
- **Prawa TV w realnych kwotach** (średnio na klub rocznie, sezony 2024/25–2025/26): Premier League 165 mln €, LaLiga 75, Bundesliga 60, Serie A 55, Ligue 1 25, Portugalia 12, Turcja 10, Holandia 7, Belgia 6, Rosja 4, Ekstraklasa 3,6 mln €; drugie poziomy: Championship 9 mln € (z odprawami spadkowymi), 2. Bundesliga 14, Hiszpania 6, Włochy 4, Francja 3, I liga 0,35 mln €; II liga 50 tys. €. Pozostałe ligi: 3 mln € × e^(0,11 × (siła kraju − 65)), drugi poziom 10%, trzeci 1,5%. 75% w równych ratach tygodniowych, 25% po sezonie według miejsca.
- **Sponsorzy (przychody komercyjne)** to co najmniej 25–55% pozostałych przychodów, rosnąco z reputacją klubu (ok. 30–35% przychodu czołowych klubów, jak w rzeczywistości).
- **Sponsor główny**: przy wygaśnięciu 3 oferty (stała kwota; 80% kwoty + premia 35% rocznej wartości za miejsce; 125% kwoty z wymogiem i karą 30%). Gracz ma 14 dni, potem asystent bierze stałą kwotę. Kwota rośnie o 4% za punkt reputacji i z kibicami i lożami VIP względem stanu z początku gry.
- **Wypłaty właściciela** (tylko kluby AI): na starcie sezonu właściciel zabiera 30% gotówki ponad półroczny przychód klubu (pozycja „Właściciel: dopłaty i wypłaty”). Bez tego kluby z bogatych lig gromadziły setki milionów, których nie miały na co wydać.
- **Typ właściciela**: miasto (dotacja 12% skali klubu, stadion miejski, mniejszy budżet transferowy ×0,7), prywatny, bogaty sponsor (zastrzyk na starcie sezonu, gdy saldo spadnie, budżet ×1,5), akcjonariat kibiców (Niemcy 60%; ceny i wychowankowie mocniej wpływają na nastrój).
- **Kredyty**: do 1,5 rocznego przychodu minus obecny dług, 3–10 lat, oprocentowanie 4–10% zależne od zadłużenia, równe raty tygodniowe.
- **Budowy**: moduł sektora kosztuje 120 tys. € × poziom cen ligi × mnożnik typu miejsc (stojące 1, ławki 1,5, siedzące 2,5, zadaszone 4, VIP 10); budowa trwa 2–8 tygodni plus 1 tydzień na każde 2 moduły ponad 2; przebudowywany sektor jest zamknięty. Obiekty (oświetlenie, murawa, telebim, sklep, gastronomia, parking, ośrodek, akademia, centrum medyczne) mają poziomy z rosnącym kosztem. Klub z reputacją 60+ prowadzi 2 budowy naraz, mniejszy 1. Stadion miejski rozbudowuje tylko miasto.
- **Licencje**: wymogi pojemności, miejsc siedzących i zadaszonych, oświetlenia i podgrzewanej murawy rosną z poziomem ligi. Po awansie bez licencji klub gra na wynajętym obiekcie; miasto modernizuje swój stadion z szansą 70%.
- **AI inwestuje** nadwyżki: przy stadionie pełnym w ponad 90% albo brakach licencyjnych dobudowuje sektory (w razie potrzeby na kredyt), potem oświetlenie i murawę, a przy saldzie ponad pół roku przychodów ośrodek, akademię i centrum medyczne.
- **Kryzys**: po 8 tygodniach na minusie zarząd gracza żąda cięć, a klub AI co 2 tygodnie zwalnia najdroższego zbędnego zawodnika w wieku 24+ i sprzedaje taniej (cena ×0,7 zamiast ×0,85 przy ujemnym saldzie). Młodych zawodników w kryzysie się nie oddaje za darmo: wcześniej kluby z minusem zwalniały ok. 200 młodych zawodników klasy CA 115+ rocznie, a ci zasilali za darmo słabsze ligi. Po 26 tygodniach na minusie i długu ponad pół roku przychodów: −5 punktów, raz na sezon.
- **Zarząd gracza**: cel na sezon z oczekiwanego miejsca (według reputacji), budżet transferowy 50% salda × typ właściciela, limit pensji = większe z: obecne pensje +8% i 70% przychodu. Zarząd blokuje oferty ponad budżet i kontrakty ponad limit. Zaufanie: ±1,5 za mecz, tygodniowo za finanse, na koniec sezonu za cel; poniżej 20 zwolnienie.
- **Kalibracja startowa**: TV, bilety, sklep, dotacja i sponsorzy to przychody zewnętrzne. Jeśli przekraczają potrzeby klubu, pensje rosną tak, żeby razem z kosztami pozapłacowymi zjadały ok. 90% przychodu (poziom płac do 5,0). Tak jak w rzeczywistości pieniądze z TV napędzają płace: poziom płac na starcie ok. 2,8–3,1 w Premier League, 2,5 w Bundeslidze, 2,2 w Ekstraklasie. W słabszych ligach sponsor dopełnia różnicę do listy płac / 0,9 + koszty pozapłacowe. Saldo startowe skaluje się z nowym przychodem.
- **Poziom płac klubu**: mnożnik pensji rynkowej (0,75–5,0), korygowany przed każdym sezonem tak, żeby pensje zawodników dochodziły do 62% przychodu w najwyższej lidze, 63–89% na drugim poziomie (więcej, im większa różnica w pieniądzach z TV między ligami, jak w Championship) i 66% niżej. Zmiana najwyżej −10% / +20% na sezon, a gdy płace są o 10 pkt proc. ponad celem – do −20%. Klub, który zarabia więcej, płaci więcej przy nowych kontraktach i przedłużeniach, także klub gracza. Klub AI wyraźnie poniżej celu daje przed sezonem podwyżki najlepszym zawodnikom zarabiającym poniżej stawki. Dzięki temu nagrody i rosnące wpływy z biletów zamieniają się w pensje, a nie gromadzą na koncie.
- **Bogaty klub AI** (saldo ponad pół roku przychodów) kupuje dwa razy częściej i celuje w zawodników o ok. 6 punktów CA lepszych.
- **Atrakcyjność klubu dla zawodnika** to po połowie reputacja klubu i prestiż ligi (siła kraju, niżej o 14 na każdy poziom). Zawodnik przechodzący do mniej atrakcyjnego klubu żąda 4% wyższej pensji za każdy punkt różnicy, a przy dużej różnicy odmawia. Bez twardego limitu wydatków: dominator słabszej ligi może kupić gwiazdę, ale drożej, a gwiazdy z najmocniejszych lig do niego nie przyjdą.
- **Reputacja z Europy wygasa** o 20% na sezon, więc klub utrzymuje ją tylko kolejnymi wynikami.
- **Klauzula spadkowa**: po spadku pensje zawodników maleją o 30%. Klub AI ponad docelowym udziałem pensji przedłuża kontrakty bez podwyżki (stawka rynkowa, do −20% obecnej pensji) i tylko z kluczowymi zawodnikami (do 5 pkt CA poniżej poziomu klubu albo młodzi z dużym potencjałem). Przy zakupie AI mieści pensje do celu ligi + 7 pkt proc. przychodu (najwyżej 75%; bogaty klub zawsze 75%).
- **Równe szanse na rynku**: kluby AI kupują i uzupełniają kadry w losowej kolejności. Przy stałej kolejności kluby utworzone jako pierwsze (polskie) codziennie wybierały z rynku przed resztą świata, przez co Ekstraklasa rosła 3 razy szybciej niż inne ligi.
- **Wyrównana Ekstraklasa na starcie**: reputacja klubów 58–76 (rozrzut poziomu ok. 18 punktów, mniejszy niż w Premier League), więc o tytuł walczy kilka klubów.
- **Skala ekonomii gry**: przychody, pensje i nagrody europejskie w realnych kwotach (nagrody UEFA 2024/25 bez przeliczania; Liga Elity 18,6 mln € za fazę ligową).
- **Nadwyżka gotówki podnosi płace**: klub AI z saldem ponad 25% rocznych przychodów podnosi docelowy udział pensji o 25% nadwyżki (najwyżej +35 pkt proc.), a poziom płac rośnie wtedy do +30% na sezon. Klub gracza decyduje sam.
- **Nowy nabytek nie jest na sprzedaż** przez rok od transferu (wcześniej ta sama gwiazda potrafiła zmienić klub 3 razy w sezonie).
- **Koszty operacyjne** (administracja, podróże, akademia, dział komercyjny): 4% przychodu w małych klubach, do 14% w największych (reputacja 100). Bez nich czołowe kluby miały ok. 20% marży, której nie wydawały.
- **Rynek gwiazd**: wartość rynkowa powyżej 100 mln € i cena wywoławcza powyżej 150 mln € rosną o połowę wolniej (rekord świata ok. 220 mln €).

### Kibice i szatnia

- **Nastrój kibiców** (0–100) wpływa na frekwencję i zaufanie zarządu. Zależy od wyników, cen biletów, sprzedaży ulubieńców i liczby wychowanków.
- **Hierarchia w szatni** ma 4 poziomy jak w FM24: liderzy, bardzo wpływowi, wpływowi, pozostali. Spójność zespołu zależy od stażu w klubie, wspólnej narodowości lub języka i wyników.
- **Rozmowy z zawodnikiem**: pochwała, krytyka, rozmowa o roli lub kontrakcie. Odpowiedź zależy od osobowości zawodnika i jego pozycji w hierarchii. Gra ma 6 typów rozmów zamiast kilkunastu z FM.

### Morale, obietnice, wypożyczenia, premie i zarząd (stan implementacji)

**Morale** (skala 1–7, od „fatalne” do „znakomite”) co tydzień przesuwa się o 25% w stronę wartości docelowej. Składniki wartości docelowej:

| Składnik | Wpływ |
| --- | --- |
| Minuty względem roli z kontraktu (oczekiwany udział: gwiazda 80%, podstawowy 60%, rotacyjny 30%, rezerwowy i perspektywiczny 10%; ±10 pkt proc. bez zmian) | brak minut gwiazdy: ok. −2,5; ambitni reagują mocniej; gra ponad oczekiwania do +0,45 |
| Wyniki klubu (wygładzone) | od −1,2 do +1,2 |
| Pensja poniżej 75% stawki rynkowej | do ok. −1,5 u ambitnych; powyżej 130% +0,3 |
| Aktywna obietnica | +0,6 |
| Prośba o transfer | −0,5 |
| Niezadowolony lider szatni (Przywództwo 15+) | −0,3 dla reszty kadry |
| Ambicja: zawodnik (Ambicja 11+, do 30 lat) o CA wyraźnie wyższym niż otoczenie (średnia poziomu klubu i ligi + 12) chce grać wyżej | do −2,2 (pełna kara przy przewadze 24+ i Ambicji 18+) |

- Profesjonalizm tłumi wahania (20 pkt: o 25% słabsze).
- Składnik ambicji to mechanizm odpływu gwiazd z małych lig: najlepsi zawodnicy dominatora Ekstraklasy (albo gwiazdy drugich lig) z czasem proszą o transfer i są sprzedawani do mocniejszych klubów. Dotyczy też kadry gracza: lider ligi musi liczyć się z prośbami swoich najlepszych zawodników, jak w FM.
- Kluby AI z ujemnym saldem nie płacą kwot odstępnego (budżet transferowy 0, wolni zawodnicy nadal dostępni) i kupują tylko w granicach celu płac minus 3 pkt proc.; z dodatnim saldem – do celu plus 3 pkt proc.
- W meczu morale mnoży atrybuty od 0,96 do 1,04 (4 = bez zmian); w szybkich trybach symulacji to ±3 pkt CA. Celowo słabiej niż w FM.
- Zawodnik gracza z morale poniżej 2,3 może poprosić o transfer (wiadomość „Morale i obietnice”). U klubów AI taki zawodnik trafia na listę transferową z ceną niższą o 15%.
- **Rozmowy** (raz na 14 dni): pochwała (działa przy formie 7+ albo dobrym morale), rozmowa o roli (skuteczność zależy od Motywacji menedżera i Profesjonalizmu zawodnika), obietnica więcej gry (rozliczana po 10 tygodniach), obietnica zgody na odejście (przez 20 tygodni nie wolno odrzucić oferty za co najmniej 90% wartości).
- Dotrzymana obietnica: +0,5. Złamana: −2, prośba o transfer, a u lidera szatni −0,4 dla całej kadry.

**Wypożyczenia**:
- Trwają do końca sezonu w kalendarzu klubu macierzystego (nie dłużej niż kontrakt). Kontrakt zostaje w klubie macierzystym, a klub wypożyczający płaci 50–100% pensji.
- Gracz może wypożyczyć zawodnika spoza pierwszej jedenastki klubu AI (u młodych do 21 lat od 8. miejsca w kadrze). Klub AI chce co najmniej 50% pensji, a od klubu wyraźnie mniej atrakcyjnego 75%. Opcja wykupu jest możliwa od ceny wywoławczej; gracz wykorzystuje ją w trakcie wypożyczenia, AI na jego końcu.
- Własnego zawodnika gracz oddaje na wypożyczenie, wybierając jedną z maks. 3 ofert klubów z otwartym oknem.
- AI w oknie wypożycza młodych (do 22 lat, z potencjałem) spoza najlepszej szesnastki do klubów z tego samego lub 1–2 niższych poziomów.
- Wypożyczony nie jest na sprzedaż, nie może zostać zwolniony ani przedłużyć kontraktu w klubie wypożyczającym; jego występy nie liczą się do premii transferowych klubu macierzystego.

**Premie warunkowe w transferach**: za X występów w nowym klubie i za awans albo mistrzostwo kupującego, ważne 2 lata. Przepadają, gdy zawodnik wcześniej odejdzie. Sprzedający liczy premię za występy w połowie, a za sukces w ćwierci wartości; kontroferta zachowuje premie i podnosi tylko kwotę podstawową. Co trzecia oferta AI za zawodnika gracza ma premię za występy (20% kwoty po 25 występach) przy niższej kwocie z góry.

**Prośby do zarządu** (każdą można ponowić po 8 tygodniach), ocena = zaufanie/100 + typ właściciela (bogaty sponsor +0,25, prywatny +0,05, kibice 0, miasto −0,1) + finanse (saldo ujemne −0,3, ponad 3 miesiące przychodów +0,15):
- większy budżet transferowy (od 0,65; 30% budżetu albo miesiąc przychodów, u bogatego sponsora z jego kieszeni),
- przesunięcie 25% budżetu transferowego na pensje albo połowy wolnego limitu pensji na transfery (zawsze),
- dofinansowanie ośrodka treningowego albo akademii (od 0,6: 50% kosztu, przy 0,9 lub bogatym sponsorze 100%).
Odmowa przy ocenie poniżej 0,45 dodatkowo obniża zaufanie o 2.

**Wyniki 3 lat symulacji całego świata** (seed 2026): średnie morale seniorów 3,89 / 3,88 / 3,87; ok. 0,7% zawodników z morale „fatalne”, 17% „dobre” i lepsze; prośby o transfer 2,4–2,9 tys. (ok. 6% seniorów). Wypożyczonych jest naraz 0,8–1,3 tys. zawodników (3 tys. wypożyczeń w 3 lata). Kluby AI przed każdym sezonem ustalają role w kontraktach według hierarchii kadry; bez tego morale spadało co roku (3,87 → 3,74), a próśb o transfer przybywało do 5 tys.

## Kariera menedżera

Menedżer to osobna postać, niezwiązana na stałe z klubem. Może zmieniać kluby i kraje, zostać zwolniony, odejść po końcu kontraktu, przyjąć ofertę innego klubu albo zacząć grę jako bezrobotny. Kluby AI też mają menedżerów, generowanych według tego samego modelu, którzy zmieniają pracę. Dzięki temu w świecie działa karuzela trenerska i pojawiają się wakaty.

### Start gry

| Opcja startu | Reputacja początkowa (0–100) | Typowe oferty na start |
| --- | --- | --- |
| Wybrany klub | ustalana pod klub | dowolny klub w krajach aktywnych |
| Bezrobotny, bez przeszłości piłkarskiej | 5 | IV i III liga, najniższe ligi zagraniczne |
| Bezrobotny, były zawodnik amator | 12 | jak wyżej + dół II ligi |
| Bezrobotny, były zawodnik zawodowy | 25 | II i I liga, drugie poziomy za granicą |
| Bezrobotny, były reprezentant | 40 | I liga, słabsze kluby Ekstraklasy, najwyższe ligi małych krajów |

Przy starcie gracz wybiera też narodowość menedżera, 0–2 języki obce i poziom licencji trenerskiej. Wyższa przeszłość piłkarska i wyższa licencja dają więcej punktów na atrybuty menedżera (łatwiejszy start). Bezrobotny start zaczyna się 1 lipca: przez pierwsze tygodnie gracz składa aplikacje, a kluby AI zwalniają trenerów w trakcie sezonu, więc oferty pojawiają się z czasem.

### Profil menedżera

| Atrybut (1–20) | Na co wpływa |
| --- | --- |
| Taktyka | Tempo zgrania taktycznego, skuteczność zmian w meczu |
| Motywacja | Efekt rozmów z zawodnikami i odpraw przed meczem |
| Ocena zawodników | Margines błędu przy gwiazdkach CA/PA (mgła wojny) |
| Praca z młodzieżą | Rozwój zawodników do 21 lat |
| Negocjacje | Cierpliwość drugiej strony, liczba rund |
| Dyscyplina | Reakcja szatni na kary i krytykę |

Atrybuty rosną powoli z doświadczeniem (mecze, sezony, trofea) i na kursach. Licencja trenerska ma poziomy C, B, A i Pro. Najwyższe ligi krajów aktywnych wymagają Pro, drugie poziomy A, trzecie B, a niższe C. Klub może zatrudnić menedżera bez wymaganej licencji, ale płaci wtedy karę tygodniową. Kursy trwają od 4 tygodni (C) do 26 tygodni (Pro), kosztują i można je robić w trakcie pracy albo jako bezrobotny.

### Reputacja

Reputacja jest liczona osobno dla każdego kraju i dla Europy. Rośnie z wyników względem oczekiwań zarządu, trofeów i wyników w pucharach. W kraju, w którym menedżer nie pracował, liczy się połowa reputacji europejskiej, z premią dla krajów sąsiednich. Długie bezrobocie powoli ją obniża.

### Rynek pracy

- **Wakaty:** lista wolnych posad we wszystkich krajach z filtrem. Menedżer aplikuje, a klub ocenia reputację, licencję, języki i historię. Przy dobrej ocenie odbywa się rozmowa kwalifikacyjna z 3 pytaniami (cel, styl gry, budżet). Złożone deklaracje stają się oczekiwaniami zarządu.
- **Oferty przychodzące:** gdy reputacja menedżera przewyższa poziom klubu, inne kluby same się zgłaszają, również w trakcie sezonu. Jeśli menedżer ma ważny kontrakt, nowy klub płaci odstępne z kontraktu. Ofertę można przyjąć, odrzucić albo wykorzystać do renegocjacji w obecnym klubie.
- **Kontrakt menedżera:** pensja, długość, premie za cele, klauzula odejścia, odprawa przy zwolnieniu (procent pozostałej pensji), zadeklarowany budżet transferowy i zakres kontroli nad transferami (pełna albo wspólnie z dyrektorem sportowym). Negocjacje działają tym samym silnikiem co kontrakty zawodników.
- **Koniec kontraktu:** pół roku przed końcem zarząd proponuje przedłużenie albo milczy. Menedżer może odejść jako wolny i od razu przyjąć ofertę innego klubu.
- **Zwolnienie:** zaufanie zarządu poniżej 20 kończy pracę z odprawą i spadkiem reputacji. Menedżer staje się bezrobotny.
- **Bezrobocie:** czas płynie dalej. Menedżer może robić kursy licencji, obserwować ligi (zmniejsza to mgłę wojny w danym kraju), uczyć się języka i aplikować.

### Karuzela trenerska AI (stan implementacji)

- **W trakcie sezonu**: po co najmniej 1/3 kolejek klub w strefie spadkowej, który według reputacji powinien być w górnej połowie, zwalnia menedżera z szansą 8% na tydzień.
- **Po sezonie**: miejsce gorsze od oczekiwanego o co najmniej 30% tabeli oznacza zwolnienie z szansą 60%. Reputacja menedżera rośnie przy wynikach ponad oczekiwania, a za mistrzostwo dodatkowo +4.
- **Wakaty**: co tydzień kluby szukają wśród bezrobotnych menedżerów z odpowiednią licencją (dopuszczalny jeden poziom niżej, wtedy z karą tygodniową) i pasującą reputacją. Gdy nie ma kandydata, awansuje asystent, a w ostateczności pojawia się nowa osoba.
- **Bezrobocie**: trener albo menedżer bez pracy przez 78 tygodni (1,5 sezonu) znika ze świata. Nie dotyczy menedżera gracza.
- **Emerytury sztabu**: od 65 lat z rosnącą szansą; od 60 lat atrybuty spadają o ok. 1 punkt na 5–8 lat, a doświadczenie nie maleje. Menedżer gracza przechodzi na emeryturę dopiero po 85 latach.

### Zmiana kraju

- **Język:** w kraju, którego języka menedżer nie zna, rozmowy z zawodnikami i odprawy działają ze skutecznością 80%, a klub musi zatrudnić tłumacza. Nauka języka trwa 6–18 miesięcy, zależnie od podobieństwa do znanych języków (np. czeski po polsku idzie szybciej).
- **Znajomość ligi:** w nowym kraju mgła wojny wokół zawodników jest większa. Zmniejsza się z czasem i dzięki skautom.
- **Kraj z tła:** oferty przychodzą także z krajów nieaktywnych. Po przyjęciu pracy kraj staje się aktywny od następnego tygodnia, a gra dogenerowuje pełne dane. Jeśli przekracza to limit 8 krajów aktywnych, gra prosi o przełączenie innego kraju w tryb tła. Nie może to być kraj, w którym menedżer pracuje.
- **Historia kariery:** wszystkie kluby, trofea, bilans i najlepsze transfery widoczne są w profilu menedżera. Do tego dochodzi lista osiągnięć, np. awans z IV ligi do Ekstraklasy z jednym klubem albo trofea w 3 krajach.

### Wiek i emerytura

- **Wiek startowy:** gracz wybiera wiek od 30 do 55 lat.
- **Doświadczenie (1–20):** siódmy atrybut menedżera. Rośnie z każdym sezonem pracy i szybciej w meczach o stawkę. Wzmacnia zaufanie zarządu, autorytet w szatni i spokój zespołu w końcówkach meczów. Nie maleje z wiekiem.
- **Starzenie się:** od 60. roku życia pozostałe atrybuty spadają bardzo powoli, o ok. 1 punkt na 5–8 lat każdy, losowo. Doświadczenie częściowo to kompensuje, więc 75-latek nadal może być skuteczny.
- **Emerytura:** na własną decyzję w dowolnym momencie albo obowiązkowo po skończeniu 85 lat, z końcem trwającego sezonu. Potem gra pokazuje podsumowanie kariery i wpis do Galerii sław. Można też rozpocząć nową karierę nowym menedżerem w tym samym świecie.

### Kariera menedżera (stan implementacji)

- **Osiągnięcia (etap 7):** katalog 18 osiągnięć (m.in. pierwsze zwycięstwo, pierwsze trofeum, mistrz kraju, puchar kraju, turniej zimowy, trofeum europejskie, 100 i 500 meczów, 10 sezonów w jednym klubie, selekcjoner, 4 języki, licencja Pro) z datą zdobycia i wiadomością w skrzynce; w zakładce Kariera widać zdobyte i brakujące.
- **Galeria sław (etap 7):** po emeryturze wpis trafia do galerii wspólnej dla wszystkich karier na telefonie (zostaje po usunięciu zapisu); widoczna w menu głównym i w zakładce Kariera. Po emeryturze można zacząć nową karierę nowym menedżerem w tym samym świecie.
- **Edytor nazw (etap 7):** Klub → Nazwy klubów: nazwa (3–40 znaków, unikalna) i skrót (2–4 znaki) dowolnego klubu w trakcie gry.
- **Samouczek (etap 7):** podpowiedź przy pierwszym wejściu do każdej zakładki i na ekran przedmeczowy; „Wyłącz podpowiedzi” chowa wszystkie, reset w menu głównym.

- **Start**: wybrany klub (reputacja = reputacja klubu, europejska 60% tego) albo bez klubu z przeszłością piłkarską (reputacja 5 / 12 / 25 / 40, atrybuty tym niższe, im bogatsza przeszłość), narodowością, wiekiem 30–55, językami i licencją.
- **Reputacja** w każdym kraju i w Europie (waga ligi rośnie z siłą kraju); w kraju, w którym menedżer nie pracował, liczy się połowa europejskiej (+5 w ojczyźnie). Sezon: (oczekiwane − zajęte miejsce) × 15 / liczba drużyn, mistrzostwo +6, awans +4, puchar krajowy +4, europejski +10 do reputacji europejskiej, zwolnienie −5. Bezrobocie: −2,5 rocznie.
- **Wakaty**: klub AI bez menedżera czeka 2 tygodnie na zgłoszenia. Aplikacja: ocena z reputacji w kraju względem reputacji klubu, licencji (dopuszczalna jeden poziom niżej, wtedy kara tygodniowa dla klubu), języka, trofeów i doświadczenia. Ponowna aplikacja do tego samego klubu po 60 dniach.
- **Rozmowa kwalifikacyjna**: 3 pytania (cel, styl gry, budżet). Ambitny cel podnosi ocenę i przesuwa cel zarządu o 2 miejsca w górę; styl zgodny z preferencją klubu +5; żądanie pieniędzy obniża ocenę, ale budżet transferowy ×1,3; „sprzedam, żeby kupić” – ×0,8. Udana rozmowa kończy się ofertą (ważna 7 dni).
- **Oferty przychodzące**: co tydzień wakat w klubie co najmniej o 5 punktów reputacji lepszym, jeśli ocena kandydatury jest wyraźnie dobra (szansa 50%); nowy klub płaci obecnemu odstępne (połowa pozostałej pensji). Federacje z wakatem proponują posadę selekcjonera, gdy menedżer spełnia progi.
- **Kontrakt**: pół roku przed końcem zarząd proponuje przedłużenie (zaufanie ≥ 45) albo milczy; po wygaśnięciu menedżer jest wolny. Rezygnacja w dowolnej chwili.
- **Kraj z tła**: przyjęcie pracy aktywuje kraj; przy 8 aktywnych gracz wskazuje kraj do przełączenia w tło (nie ten, w którym pracuje).
- **Języki**: 47 krajów przypisanych do języków; bez znajomości języka skuteczność rozmów 80%, a klub płaci za tłumacza. Nauka: 26 tygodni w rodzinie znanego języka (słowiańskie, germańskie, romańskie, bałtyckie), 52 w innej, 78 dla języków izolowanych (węgierski, fiński, turecki…).
- **Kursy licencji** C / B / A / Pro: 4 / 8 / 16 / 26 tygodni, 2 / 5 / 12 / 30 tys. €, płatne z oszczędności menedżera (jego pensje).
- **Rozwój**: po przepracowanym sezonie (20+ meczów) doświadczenie +1 i szansa na +1 w dwóch atrybutach (do 60 lat); od 60 lat powolny spadek. Emerytura na żądanie albo obowiązkowo po 85 latach, z podsumowaniem do Galerii sław.
- **Historia**: kluby i reprezentacje z bilansem, trofea (mistrzostwa, awanse, puchary), osiągnięcia (np. trofea w 3 krajach, 10 trofeów).
- **Jeszcze nie działa**: atrybuty menedżera (poza Negocjacjami) i skuteczność 80% nie wpływają na mecz; brak interfejsu.

### Wpływ menedżera na mecz (stan implementacji)

- **Taktyka** menedżera mnoży atrybuty całej drużyny od 0,982 (1) do 1,02 (20); działa dla wszystkich klubów i we wszystkich trybach symulacji. Klub bez menedżera: 0,99. W teście 40 meczów skrajności (1,02 wobec 0,98) dały ok. 0,45 gola różnicy na mecz; typowa różnica w jednej lidze jest kilka razy mniejsza.
- **Dyscyplina** zmienia szansę na żółtą kartkę od +18% (1) do −18% (20).
- **Motywacja** decyduje o sile odpraw i skuteczności rozmów z zawodnikami.
- **Język**: menedżer gracza bez znajomości języka kraju klubu ma 80% wpływu Taktyki, dodatkowo −1% siły, a odprawy i rozmowy działają w 80%. Menedżer AI z innego kraju językowego ma 90% (uproszczenie: zakładamy, że częściowo zna język; nauki u AI nie śledzimy).
- **Odprawy AI**: w meczach liczonych pełnym silnikiem menedżer AI też robi odprawę przed meczem; trafia w sytuację z prawdopodobieństwem 40% + 3% × Motywacja (43–100%), inaczej wybiera losowo. Odpraw w przerwie AI nie robi.
- **Ustawienia (stan implementacji):** 6 formacji: 4-2-3-1, 4-3-3, 4-4-2, 4-1-4-1, 3-5-2, 5-3-2. Klub AI gra ulubionym ustawieniem menedżera (30% 4-2-3-1, 25% 4-3-3, 20% 4-4-2, 12% 4-1-4-1, 8% 3-5-2, 5% 5-3-2). Asystent przy przegranej po 70. minucie przechodzi z ustawienia defensywnego na 4-3-3 (z 4-3-3 na 4-4-2), a przy prowadzeniu jedną bramką po 80. minucie z ofensywnego na 4-1-4-1.
- **Odprawy** (jedna przed meczem na ekranie przedmeczowym, jedna w przerwie meczu na żywo – mecz sam staje w przerwie):

| Sytuacja | Trafione (+2) | Dobre (+1) | Chybione |
| --- | --- | --- | --- |
| Faworyt | Spokojnie | Zmotywuj, Wymagam zwycięstwa | Bez presji (−1) |
| Mecz wyrównany | Zmotywuj | Spokojnie | – |
| Słabszy | Zmotywuj, Bez presji | – | Wymagam zwycięstwa (−2) |
| Prowadzenie (przerwa) | Pochwal | Spokojnie, Zmotywuj | Wymagam (−1), Skrytykuj (−2) |
| Remis (przerwa) | Zmotywuj | Wymagam, Pochwal | – |
| Przegrywacie (przerwa) | Zmotywuj, Skrytykuj | Wymagam | Pochwal (−2) |

Efekt: mnożnik atrybutów ±0,8% na punkt × jakość (0,6 przy Motywacji 1, 1,4 przy 20, × 0,8 bez języka), czyli do ok. ±2,2%. Co siódma odprawa wypada o punkt gorzej. Odprawa w przerwie zastępuje efekt odprawy przed meczem. Gdy gracz nie daje odprawy w przerwie (wynik od razu albo pominięta w meczu na żywo), robi to asystent; w klubach AI menedżer. Wybór jak przed meczem: najlepsza odprawa dla sytuacji z szansą 40% + 3% za punkt Motywacji, inaczej losowa. W reprezentacjach odprawę w przerwie robi selekcjoner AI albo asystent gracza (poza meczem gracza na żywo). Menedżer AI w kraju, którego języka nie zna, ma na starcie 90% skuteczności i uczy się języka: pełna skuteczność po 78 tygodniach. Faworyt i słabszy: różnica poziomu klubów większa niż 5 pkt (gospodarz +2).

## Upływ czasu

Przycisk „Dalej” działa jak w FM: przewija grę dzień po dniu, aż do najbliższego zdarzenia, które wymaga decyzji gracza. Bez takich zdarzeń leci nawet kilka tygodni naraz (np. przerwa zimowa).

**Zatrzymania:**
- Dzień meczu klubu gracza, przed meczem: skład, taktyka, polecenia warunkowe, a potem oglądanie meczu albo wynik od razu. Kolejne „Dalej” rozgrywa mecz.
- Wiadomości w skrzynce, każdy rodzaj osobno włączany w ustawieniach:

| Rodzaj | Domyślnie zatrzymuje |
| --- | --- |
| Kontuzja (mecz i trening), zawieszenie | tak |
| Oferta za zawodnika (ważna 7 dni) | tak |
| Kończące się kontrakty (1 stycznia i 1 lipca), odejście po wygaśnięciu | tak |
| Otwarcie i ostatni dzień okna transferowego | tak |
| Nabór do akademii, awans juniora do pierwszej drużyny | tak |
| Koniec sezonu, emerytura zawodnika | tak |
| Podsumowanie treningu (poniedziałek: zmiany atrybutów) | tak |
| Zakończony transfer, zmiany w sztabie, finanse | nie |

**Kolejność w ciągu dnia:**
1. Regeneracja kondycji i leczenie urazów.
2. Daty specjalne: raty transferowe (1. dzień miesiąca), nabór (1.04), przełom roku (1.07).
3. Transfery AI w otwartych oknach.
4. Mecze dnia, liczone równolegle.
5. Koniec sezonów.
6. Wygasające kontrakty (30.06, 31.12).

W niedzielę dochodzą trening tygodnia, szkółki, finanse i rynek sztabu. Długość oczekiwania na „Dalej” zależy od liczby dni meczowych po drodze. Dzień bez meczów liczy się w ułamku sekundy.

## Technologia: Android offline

Proponowany stos: Kotlin z Jetpack Compose. Silnik gry siedzi w osobnym module czystego Kotlina, bez zależności od Androida, więc można go testować i balansować na komputerze tysiącami symulacji. Gra nie potrzebuje silnika typu Unity, bo jej grafika to UI plus prosty widok 2D.

### Moduły

| Moduł | Zawartość | Technologia |
| --- | --- | --- |
| core-model | Encje: zawodnik, klub, liga, kontrakt, stadion | Kotlin, kotlinx.serialization |
| core-sim | Silnik meczowy, trening, rozwój, AI transferowe, kalendarz | czysty Kotlin, deterministyczny generator liczb losowych z ziarnem |
| core-gen | Generator świata: kluby, nazwy, zawodnicy, sztab, herby | czysty Kotlin + pliki danych (miasta, nazwiska) w JSON |
| data | Zapis gry, zapytania, migracje | Room (SQLite) |
| app | Ekrany, nawigacja, widok meczu 2D | Jetpack Compose, Canvas |
| balance-harness | Symulacje tysięcy sezonów, raporty wpływu atrybutów (wzór: FM-Arena) | aplikacja JVM uruchamiana w CI |

### Rozmiar i wydajność

- **Świat** to ok. 1730 klubów, ok. 45 tys. zawodników seniorskich, ok. 14 tys. juniorów i ok. 17 tys. osób sztabu. Zapis szacuję na 30–60 MB w SQLite; dokładną liczbę da prototyp.
- **Generowanie nowej gry** ma zmieścić się w 20 sekundach na telefonie ze średniej półki (np. Motorola g56), z paskiem postępu.
- **Tydzień gry** ma trwać do 45 sekund przy 8 krajach aktywnych (decyzja z 17.12.2026), nie licząc oglądania meczu. Mecze tygodnia liczą się równolegle na wszystkich rdzeniach telefonu. Oglądany mecz liczy się na bieżąco, kilka sekund przed tym, co widać na ekranie. Pełny silnik obsługuje tylko ligi na poziomie pełnym i puchary europejskie. Polska III i IV liga oraz kraje w tle idą przez szybki model statystyczny (poziomy symulacji w sekcji Świat gry).
- **Obliczenia** idą na Dispatchers.Default w korutynach. Symulację wielu lig w tle można zrównoleglić, bo każda liga ma własne ziarno losowania.
- **Historia** jest kompresowana: pełne statystyki trzymane są przez 3 sezony, potem tylko podsumowania. Zapobiega to puchnięciu zapisu po 30 sezonach.

### Zapis i odporność

Gra zapisuje się automatycznie co tydzień, trzyma 3 rotacyjne kopie, a gracz może ręcznie wyeksportować zapis do pliku. Ziarno losowania jest w zapisie, więc wczytanie gry odtwarza ten sam przebieg (ważne przy szukaniu błędów).

### Aplikacja (stan implementacji)

- **Zapis gry:** jeden plik `kariera.efm` w pamięci aplikacji, zapisywany po każdym „Dalej” i po meczu (najpierw do pliku tymczasowego, potem podmiana, więc przerwany zapis nie psuje kariery). Format: binarny zrzut całego stanu (Kryo) z kompresją, ok. 10 MB przy ok. 60 tys. zawodników, zamiast planowanego SQLite. Od etapu 7: 3 sloty karier (`saves/slotN/`), w każdym 3 rotacyjne kopie z kolejnych tygodni gry (zapis z nowego tygodnia odkłada poprzedni jako kopię), przywracanie kopii, eksport do pliku i import z pliku (systemowe okno wyboru pliku; import sprawdza nagłówek i wersję zapisu). Stary pojedynczy zapis trafia do slotu 1.
- **Wątki:** symulacja dnia biegnie na osobnym wątku gry; interfejs czyta stan tylko wtedy, gdy gra stoi. Oglądany mecz liczy się na własnym wątku w tempie wybranej prędkości (1–30×), a zmiany i nastawienie trafiają do niego przez kolejkę poleceń.
- **Ekrany:** start (nowa gra albo kontynuacja), nowa gra (klub albo start bez pracy z tłem zawodniczym), pulpit, kadra, taktyka, akademia, trening, tabele, terminarze, puchary, ranking reprezentacji, rynek z negocjacjami (kluby, zawodnicy, sztab), finanse z kredytem, stadion z budową sektorów i obiektów, sztab, kariera (licencje, języki, wakaty, rozmowy kwalifikacyjne, oferty), ekran przedmeczowy, mecz 2D, wynik.
- **Orientacja:** w pionie dolny pasek nawigacji, w poziomie boczna szyna i dwa panele obok siebie; mecz w poziomie zajmuje cały ekran, a sterowanie chowa się po dotknięciu boiska. Obrót telefonu nie przerywa meczu ani symulacji.
- **Dystrybucja:** APK (wariant release, bez trybu debugowania) budowany przez GitHub Actions przy każdym pushu na `main`, instalowany z pliku; numer wersji rośnie z każdym buildem.
- **Tworzenie świata:** kadry, kontrakty i stadiony liczą się równolegle na wszystkich rdzeniach; każdy klub ma własne ziarno losowania i blok id zawodników, więc ten sam seed daje ten sam świat. Pomiar na emulatorze: debug 467 s, release 206 s, release równolegle 158 s. Cel z GDD (20 s na telefonie) wymaga pomiaru na prawdziwym telefonie.
- **Skład meczowy:** zakładka Kadra → Skład (i ekran przedmeczowy) pokazuje boisko z jedenastką w ustawieniu oraz ławkę 9 rezerwowych. Zamiana: dotknij jednego zawodnika, potem drugiego. Skład jest zapamiętywany; przy kontuzji albo zawieszeniu asystent łata tylko tę jedną pozycję. Przycisk „Asystent” wraca do składu dobieranego automatycznie.
- **Kreator menedżera:** imię, nazwisko, data i miejsce urodzenia, narodowość, języki obce (0–2), licencja, przeszłość piłkarska i rozdział punktów na 7 atrybutów menedżera. Pula = 62 bazowe + premia za karierę piłkarską (0/3/6/9) + premia za licencję (0/3/6/10/14); języki nie kosztują punktów. Zmiana przeszłości albo licencji nie kasuje rozdanych punktów. Miejsce urodzenia daje premię w ocenie kandydata przez zarząd: +6 w klubie z rodzinnego miasta, +3 w rodzinnym województwie/regionie.
- **Zatrzymanie symulacji:** podczas „Dalej” przycisk „Zatrzymaj” przerywa przewijanie po bieżącym dniu.
- **Herby:** każdy klub ma herb generowany z nazwy i barw (6 kształtów, 10 podziałów pola, 7 godeł, wstęga z literami). Herb własnego klubu można przerobić w Klub → Herb.
- **Stadion 2,5D:** rzut izometryczny rysowany w Canvas: boisko, 4 trybuny, każdy sektor jako bryła, której głębokość i wysokość rosną z liczbą modułów. Kolor = typ miejsc, dach nad zadaszonymi i lożami, żółto-czarne pasy w budowie, maszty oświetlenia i telebim według poziomu obiektów. Dotknięcie sektora otwiera budowę, przerywany obrys to miejsce na nowy sektor. Pełne 3D (OpenGL/Filament) odrzucone: dużo pracy i większe APK przy małym zysku dla ekranu, który się ogląda kilka razy w sezonie.
- **Braki:** skład reprezentacji wybiera na razie asystent; nie ma trybu samych najważniejszych akcji, powtórek, próśb do zarządu ani eksportu zapisu.

### Dane zewnętrzne

Miasta i współrzędne pochodzą z otwartych zbiorów (np. GeoNames, licencja CC BY), z filtrem populacji. Listy imion i nazwisk pochodzą z otwartych zestawień częstości dla każdego kraju. Pliki danych są w JSON, więc społeczność może je podmieniać (plik nazw klubów z sekcji o klubach).

## Plan MVP i otwarte decyzje

Zaczynamy od Polski: 5 poziomów lig, silnik, trening i podstawowe transfery. Każda kolejna faza dokłada jeden duży system. Europa wchodzi dopiero wtedy, gdy pętla jednego sezonu w Polsce jest grywalna i zbalansowana.

### Fazy

1. **Prototyp silnika (bez UI).** core-sim i balance-harness. Kryterium wyjścia: w 1000 symulowanych sezonów rozkład goli, remisów i przewagi własnego boiska jest zbliżony do prawdziwych lig, a żaden atrybut nie dominuje (zasada z sekcji Model zawodnika).
2. **Polska grywalna.** Generator świata dla Polski z listą nazw, 5 poziomów lig i Puchar Polski, taktyka w trybie prostym, trening, kontrakty i transfery krajowe, komentarz tekstowy. Do tego start z klubem albo jako bezrobotny, wakaty i zwolnienia w Polsce.
3. **Systemy długofalowe.** Stadion z licencjami, akademia ze szkółką i dniem naboru, pełne negocjacje z agentami i sztabem, zarząd i sponsorzy, licencje trenerskie i atrybuty menedżera.
4. **Europa.** Pozostałe 48 krajów (6–7 aktywnych, reszta w tle), puchary europejskie, ranking krajów, turnieje zimowe, transfery międzynarodowe. Zmiana kraju pracy z językami i aktywacją kraju z tła.
5. **Aplikacja (zrobione w pierwszej wersji):** wszystkie ekrany zarządzania, mecz 2D na żywo, zapis gry, oba układy ekranu.
6. **Szlif.** Tryb najważniejszych akcji i powtórki, edytor 35 pozycji piłki, nawyki i mentoring, edycja pliku nazw w grze, samouczek, osiągnięcia kariery, prowadzenie reprezentacji.

### Decyzje do podjęcia

- [ ] Kaukaz (Gruzja, Armenia, Azerbejdżan): w grze czy poza nią?
- [ ] Mikropaństwa z 1 poziomem: zostają czy wypadają dla uproszczenia?
- [ ] Rosja i Białoruś w pucharach europejskich: domyślnie włączone czy wyłączone?
- [ ] Waluta gry: złotówki w Polsce i euro dla reszty czy jedna fikcyjna waluta?
