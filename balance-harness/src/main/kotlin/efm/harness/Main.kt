package efm.harness

import efm.gen.WorldGenerator
import efm.model.SimLevel
import efm.season.Game
import efm.season.QuickSim
import java.time.LocalDate
import kotlin.math.exp
import kotlin.math.ln
import kotlin.random.Random
import efm.model.Attr
import efm.model.Player
import efm.model.World
import efm.sim.Formation
import efm.sim.MatchEngine
import efm.sim.MatchResult
import efm.sim.SimMode
import efm.sim.SquadSelector
import efm.sim.TeamSheet
import java.util.Locale
import kotlin.system.measureTimeMillis

/**
 * Balance-harness (GDD: Technologia). Uruchamianie:
 *   ./gradlew :balance-harness:run --args="season 3"
 *   ./gradlew :balance-harness:run --args="attrs 200"
 *   ./gradlew :balance-harness:run --args="match"
 *   ./gradlew :balance-harness:run --args="calibrate 1500"
 *   ./gradlew :balance-harness:run --args="world 52"
 */
fun main(args: Array<String>) {
    Locale.setDefault(Locale.forLanguageTag("pl-PL"))
    val cmd = args.getOrNull(0) ?: "season"
    val count = args.getOrNull(1)?.toIntOrNull()
    if (cmd == "audit") { audit(count ?: 7, args.getOrNull(2)?.toLongOrNull() ?: 2026L); return }
    if (cmd == "gentime") {
        // Czas tworzenia świata (cel z GDD: 20 s na telefonie) i powtarzalność: ten sam seed, ten sam świat.
        repeat(3) { val ms = measureTimeMillis { WorldGenerator(seed = 2026L + it).generate() }; println("generate: $ms ms") }
        fun fp(w: efm.model.World) = w.players.sumOf { it.id.toLong() * 31 + it.ca + it.lastName.hashCode() + (it.contract?.wage ?: 0) } + w.clubs.sumOf { it.balance + it.stadium.nominalCapacity }
        println("powtarzalność: " + (fp(WorldGenerator(7).generate()) == fp(WorldGenerator(7).generate())))
        return
    }
    val world = WorldGenerator(seed = 2026).generatePoland()
    when (cmd) {
        "season" -> seasons(world, count ?: 2)
        "attrs" -> attributeImpact(world, count ?: 200, args.getOrNull(2)?.split(",")?.map { n -> Attr.valueOf(n) })
        "match" -> singleMatch(world)
        "calibrate" -> calibrate(world, count ?: 1500)
        "world" -> worldSeason(count ?: 52)
        "years" -> years(count ?: 5)
        "cups" -> cups(count ?: 1)
        "drift" -> drift(count ?: 3)
        "morale" -> moraleDiag(count ?: 20)
        "habits" -> habitsImpact(count ?: 300)
        "attrmean" -> {
            val xis = world.leaguesOf("POL").first().clubIds.map { sheetFor(world, it).players }
            println(Attr.entries.joinToString(", ") { a -> "%.2f".format(Locale.ROOT, xis.flatten().map { it[a] }.average()) })
        }
        else -> println("Nieznane polecenie: $cmd (season | attrs | match | calibrate | world)")
    }
}

private val engine = MatchEngine()

private fun sheetFor(world: World, clubId: Int, formation: Formation = Formation.F4231): TeamSheet {
    val club = world.club(clubId)
    val squad = world.squad(club).filter { !it.isYouth }
    val eleven = SquadSelector.bestEleven(squad, formation)
    return TeamSheet(club.name, eleven, formation, bench = SquadSelector.bench(squad, eleven))
}

private fun singleMatch(world: World) {
    val ek = world.leaguesOf("POL").first()
    val home = sheetFor(world, ek.clubIds[0])
    val away = sheetFor(world, ek.clubIds[1])
    lateinit var r: MatchResult
    val ms = measureTimeMillis { r = engine.play(home, away, seed = 1, mode = SimMode.FULL) }
    println(r)
    r.events.filter { it.type.name in setOf("GOAL", "HALF_TIME", "FULL_TIME", "YELLOW_CARD", "RED_CARD", "PENALTY", "INJURY", "SUBSTITUTION", "TACTICS") }
        .forEach { println("${it.minute.toString().padStart(3)}'  ${it.text}") }
    printStats(r)
    println("\nOceny:")
    r.ratings.sortedByDescending { it.rating }.take(6).forEach {
        println("  ${it.name.padEnd(20)} ${"%.1f".format(it.rating)}  gole ${it.goals}  asysty ${it.assists}  min. ${it.minutes}  kondycja ${"%.0f".format(it.endCondition * 100)}%")
    }
    println("\nCzas symulacji (FULL): $ms ms")
}

private fun printStats(r: MatchResult) {
    fun line(label: String, h: Any, a: Any) = println("  ${label.padEnd(16)} ${h.toString().padStart(6)} ${a.toString().padStart(6)}")
    println()
    line("Posiadanie", "%.0f%%".format(r.homePossession * 100), "%.0f%%".format((1 - r.homePossession) * 100))
    line("Strzały", r.home.shots, r.away.shots)
    line("Celne", r.home.shotsOnTarget, r.away.shotsOnTarget)
    line("xG", "%.2f".format(r.home.xg), "%.2f".format(r.away.xg))
    line("Podania", r.home.passes, r.away.passes)
    line("Celne podania", "%.0f%%".format(100.0 * r.home.passesCompleted / r.home.passes.coerceAtLeast(1)),
        "%.0f%%".format(100.0 * r.away.passesCompleted / r.away.passes.coerceAtLeast(1)))
    line("Rożne", r.home.corners, r.away.corners)
    line("Faule", r.home.fouls, r.away.fouls)
    line("Żółte / czerwone", "${r.home.yellowCards}/${r.home.redCards}", "${r.away.yellowCards}/${r.away.redCards}")
    line("Spalone", r.home.offsides, r.away.offsides)
    line("Zmiany", r.home.substitutions, r.away.substitutions)
}

/** Sezony Ekstraklasy (każdy z każdym, mecz i rewanż) w trybie COARSE. */
private fun seasons(world: World, n: Int) {
    val ek = world.leaguesOf("POL").first()
    val ids = ek.clubIds
    val sheets = ids.associateWith { sheetFor(world, it) }
    var matches = 0
    var goals = 0
    var homeW = 0
    var draws = 0
    var awayW = 0
    var shots = 0
    var xg = 0.0
    var passAcc = 0.0
    var passes = 0
    var fouls = 0; var yellows = 0; var reds = 0; var offsides = 0; var injuries = 0; var subs = 0; var pens = 0; var secondYellow = 0
    val points = ids.associateWith { 0 }.toMutableMap()
    val ms = measureTimeMillis {
        for (s in 0 until n) for (h in ids) for (a in ids) {
            if (h == a) continue
            val r = engine.play(sheets.getValue(h), sheets.getValue(a), seed = (s * 1_000_003L + h * 997L + a), mode = SimMode.COARSE)
            matches++
            goals += r.homeGoals + r.awayGoals
            shots += r.home.shots + r.away.shots
            xg += r.home.xg + r.away.xg
            passes += r.home.passes + r.away.passes
            for (st in listOf(r.home, r.away)) {
                fouls += st.fouls; yellows += st.yellowCards; reds += st.redCards; offsides += st.offsides
                injuries += st.injuries; subs += st.substitutions; pens += st.penalties
            }
            secondYellow += r.events.count { it.type.name == "RED_CARD" && "druga" in it.text.lowercase() }
            passAcc += (r.home.passesCompleted + r.away.passesCompleted).toDouble() / (r.home.passes + r.away.passes).coerceAtLeast(1)
            when {
                r.homeGoals > r.awayGoals -> { homeW++; points.merge(h, 3, Int::plus) }
                r.homeGoals < r.awayGoals -> { awayW++; points.merge(a, 3, Int::plus) }
                else -> { draws++; points.merge(h, 1, Int::plus); points.merge(a, 1, Int::plus) }
            }
        }
    }
    println("Sezony: $n, mecze: $matches, czas: ${ms / 1000.0} s (${"%.1f".format(ms.toDouble() / matches)} ms/mecz, COARSE)")
    println("Gole/mecz: ${"%.2f".format(goals.toDouble() / matches)}   (prawdziwe ligi: ok. 2,5–3,0)")
    println("Strzały/mecz: ${"%.1f".format(shots.toDouble() / matches)}   xG/mecz: ${"%.2f".format(xg / matches)}")
    println("Podania/mecz: ${passes / matches}   celność: ${"%.0f".format(passAcc / matches * 100)}%   (prawdziwe: ok. 900, 78–84%)")
    fun per(v: Int) = "%.2f".format(v.toDouble() / matches / 2)
    println("Na drużynę/mecz: faule ${per(fouls)} (prawdz. 10–13), żółte ${per(yellows)} (1,8–2,2), czerwone ${per(reds)} (0,05–0,1), spalone ${per(offsides)} (1,5–2,5), karne ${per(pens)} (0,12–0,15), kontuzje ${per(injuries)} (ok. 0,2–0,3), zmiany ${per(subs)}; czerwone z dwóch żółtych: $secondYellow z $reds")
    println("Gospodarze/remisy/goście: ${pct(homeW, matches)} / ${pct(draws, matches)} / ${pct(awayW, matches)}   (prawdziwe: ok. 45 / 27 / 28)")
    println("\nTabela (punkty na sezon) vs reputacja i średnie CA jedenastki:")
    points.entries.sortedByDescending { it.value }.forEach { (id, pts) ->
        val c = world.club(id)
        val avgCa = sheets.getValue(id).players.map(Player::ca).average()
        println("  ${c.name.padEnd(26)} ${"%.1f".format(pts.toDouble() / n).padStart(5)} pkt   rep ${c.reputation}   CA ${"%.0f".format(avgCa)}")
    }
}

private fun pct(a: Int, b: Int) = "%.0f%%".format(100.0 * a / b)

/**
 * Test wpływu atrybutów (wzór: FM-Arena): drużyna bazowa kontra jej kopia z atrybutem +4 u wszystkich zawodników.
 * Wynik: różnica bramek na mecz drużyny wzmocnionej. Celem balansu jest, by żaden atrybut nie dominował.
 */
private fun attributeImpact(world: World, matchesPerAttr: Int, only: List<Attr>? = null) {
    val ek = world.leaguesOf("POL").first()
    val baseId = ek.clubIds[ek.clubIds.size / 2]
    val base0 = sheetFor(world, baseId)
    // Rywal z tych samych kopii co drużyna z premią: kopia gubi morale i nawyki, więc porównanie kopii z oryginałem
    // dawało każdemu atrybutowi ok. −0,07 gola na mecz.
    val base = TeamSheet(base0.name, base0.players.map { boostCopy(it, Attr.PACE, 0) }, base0.formation)
    val tested = only ?: listOf(
        Attr.PACE, Attr.PASSING, Attr.TECHNIQUE, Attr.FINISHING, Attr.TACKLING, Attr.POSITIONING,
        Attr.DECISIONS, Attr.VISION, Attr.STAMINA, Attr.AGILITY, Attr.HEADING, Attr.CROSSING, Attr.REFLEXES,
    )
    println("Drużyna bazowa: ${base.name}. Mecze na atrybut: $matchesPerAttr (połowa u siebie).")
    val results = mutableListOf<Pair<Attr, Double>>()
    for (attr in tested) {
        val boosted = TeamSheet(base.name + " +", base.players.map { boostCopy(it, attr, 4) }, base.formation)
        var gd = 0
        val acc = DoubleArray(10)
        for (m in 0 until matchesPerAttr) {
            val home = m % 2 == 0
            val r = if (home) engine.play(boosted, base, seed = m.toLong(), mode = SimMode.COARSE)
            else engine.play(base, boosted, seed = m.toLong(), mode = SimMode.COARSE)
            gd += if (home) r.homeGoals - r.awayGoals else r.awayGoals - r.homeGoals
            val (us, them) = if (home) r.home to r.away else r.away to r.home
            acc[0] += us.shots - them.shots.toDouble(); acc[1] += us.xg - them.xg
            acc[2] += us.passesCompleted.toDouble() / us.passes.coerceAtLeast(1) - them.passesCompleted.toDouble() / them.passes.coerceAtLeast(1)
            acc[3] += (us.possessionSeconds - them.possessionSeconds) / (us.possessionSeconds + them.possessionSeconds).coerceAtLeast(1.0)
            acc[4] += us.offsides - them.offsides.toDouble(); acc[5] += us.corners - them.corners.toDouble()
            acc[6] += us.passes - them.passes.toDouble()
        }
        val perMatch = gd.toDouble() / matchesPerAttr
        results += attr to perMatch
        val k = matchesPerAttr.toDouble()
        println("  ${attr.label.padEnd(22)} +4: różnica bramek/mecz ${"%+.2f".format(perMatch)}   [strzały ${"%+.2f".format(acc[0] / k)}, xG ${"%+.2f".format(acc[1] / k)}, cel. podań ${"%+.1f".format(acc[2] / k * 100)} pp, posiadanie ${"%+.1f".format(acc[3] / k * 100)} pp, podania ${"%+.0f".format(acc[6] / k)}, spalone ${"%+.2f".format(acc[4] / k)}, rożne ${"%+.2f".format(acc[5] / k)}]")
    }
    // Skala odniesienia: +1 we wszystkich atrybutach (ok. +10 CA) i rzeczywista różnica bramek przy różnicy poziomów.
    run {
        val all = TeamSheet(base.name + " ++", base.players.map { p -> Attr.entries.fold(p) { acc, a -> boostCopy(acc, a, 1) } }, base.formation)
        var gd = 0
        for (m in 0 until matchesPerAttr) {
            val home = m % 2 == 0
            val r = if (home) engine.play(all, base, seed = m.toLong(), mode = SimMode.COARSE) else engine.play(base, all, seed = m.toLong(), mode = SimMode.COARSE)
            gd += if (home) r.homeGoals - r.awayGoals else r.awayGoals - r.homeGoals
        }
        println("  ${"wszystkie +1".padEnd(22)}   : różnica bramek/mecz ${"%+.2f".format(gd.toDouble() / matchesPerAttr)}")
    }
    val sorted = results.sortedByDescending { it.second }
    if (sorted.size < 3) return
    val top = sorted[0].second
    val nextTwo = sorted[1].second + sorted[2].second
    println("\nNajmocniejszy: ${sorted[0].first.label}. Zasada GDD: najmocniejszy ≤ suma dwóch kolejnych -> " +
        if (top <= nextTwo) "SPEŁNIONA" else "NIESPEŁNIONA (${"%.2f".format(top)} > ${"%.2f".format(nextTwo)})")
}

private fun boostCopy(p: Player, attr: Attr, delta: Int): Player {
    val attrs = p.attrs.copyOf()
    attrs[attr.ordinal] = (attrs[attr.ordinal] + delta).coerceAtMost(20)
    return Player(p.id, p.firstName, p.lastName, p.nationality, p.age, attrs, p.hidden.copyOf(), p.mainPosition,
        p.positionFamiliarity.copyOf(), p.ca, p.pa, p.clubId, p.isYouth, p.form, p.condition)
}

/**
 * Kalibracja szybkiego modelu do silnika: mecze silnika między klubami z tej samej ligi i z sąsiednich poziomów,
 * potem dopasowanie parametrów QuickSim metodą największej wiarygodności (siatka).
 */
private fun calibrate(world: World, n: Int) {
    val rng = Random(11)
    val leagues = world.leaguesOf("POL")
    data class M(val d: Double, val hg: Int, val ag: Int)
    val ms = ArrayList<M>()
    val strength = HashMap<Int, Double>()
    fun str(id: Int) = strength.getOrPut(id) { sheetFor(world, id).players.map { it.ca }.average() }
    val t = measureTimeMillis {
        repeat(n) { i ->
            val l1 = leagues.random(rng)
            val l2 = if (i % 2 == 0) l1 else leagues.filter { kotlin.math.abs(it.level - l1.level) == 1 }.random(rng)
            val h = l1.clubIds.random(rng)
            val a = l2.clubIds.filter { it != h }.random(rng)
            val r = engine.play(sheetFor(world, h), sheetFor(world, a), seed = i.toLong(), mode = SimMode.COARSE)
            ms += M(str(h) - str(a), r.homeGoals, r.awayGoals)
        }
    }
    fun logFact(k: Int) = (2..k).sumOf { ln(it.toDouble()) }
    var best = Triple(0.0, 0.0, 0.0)
    var bestLl = Double.NEGATIVE_INFINITY
    var base = 1.0
    while (base <= 1.8) {
        var beta = 0.05
        while (beta <= 0.9) {
            var h = 0.0
            while (h <= 0.3) {
                var ll = 0.0
                for (m in ms) {
                    val lh = base * exp(beta * m.d / 20 + h)
                    val la = base * exp(-beta * m.d / 20 - h)
                    ll += m.hg * ln(lh) - lh - logFact(m.hg) + m.ag * ln(la) - la - logFact(m.ag)
                }
                if (ll > bestLl) { bestLl = ll; best = Triple(base, beta, h) }
                h += 0.01
            }
            beta += 0.01
        }
        base += 0.02
    }
    println("Mecze silnika: $n (${t / 1000} s). Dopasowanie QuickSim: baseGoals=${"%.2f".format(best.first)}, beta=${"%.2f".format(best.second)}, homeEdge=${"%.2f".format(best.third)}")
    val q = QuickSim(best.first, best.second, best.third)
    println("Różnica siły (CA)   mecze   silnik: gole gosp.-gości   QuickSim")
    for ((lo, hi) in listOf(-60 to -20, -20 to -8, -8 to -2, -2 to 2, 2 to 8, 8 to 20, 20 to 60)) {
        val b = ms.filter { it.d >= lo && it.d < hi }
        if (b.isEmpty()) continue
        val (eh, ea) = q.expectedGoals(b.map { it.d }.average(), 0.0)
        println("  ${"[%d, %d)".format(lo, hi).padEnd(12)} ${b.size.toString().padStart(6)}   ${"%.2f – %.2f".format(b.map { it.hg }.average(), b.map { it.ag }.average()).padStart(14)}   ${"%.2f – %.2f".format(eh, ea)}")
    }
}

/** Pełny świat (Polska + 48 krajów, 8 aktywnych), symulacja [weeks] tygodni od 1 lipca 2026. */
private fun worldSeason(weeks: Int) {
    lateinit var w: World
    val gen = measureTimeMillis { w = WorldGenerator(seed = 2026).generate() }
    println("Świat: ${w.countries.size} krajów, ${w.leagues.size} lig, ${w.clubs.size} klubów, ${w.players.size} zawodników. Generowanie: $gen ms")
    println("Kraje aktywne: ${w.activeCountries.joinToString()}; rdzenie: ${Runtime.getRuntime().availableProcessors()}")
    val game = Game(w, LocalDate.of(2026, 7, 1))
    val times = ArrayList<Long>()
    var worst = 0L
    var worstLine = ""
    for (i in 0 until weeks) {
        val r = game.advanceWeek()
        times += r.millis
        val line = "${r.from}: pełne ${r.matches[SimLevel.FULL] ?: 0}, pośrednie ${r.matches[SimLevel.INTERMEDIATE] ?: 0}, tło ${r.matches[SimLevel.BACKGROUND] ?: 0}, ${r.millis} ms" +
            if (r.seasonsEnded.isNotEmpty()) "  koniec sezonu: ${r.seasonsEnded.joinToString()}" else ""
        if (r.millis > worst) { worst = r.millis; worstLine = line }
        if (i < 6 || r.seasonsEnded.isNotEmpty()) println("  $line")
    }
    println("Tydzień: średnio ${times.average().toLong()} ms, najwolniejszy: $worstLine")
    println()
    val pol = game.history.filter { it.countryCode == "POL" && it.year == 2026 }
    for (o in pol.take(3)) {
        val l = w.league(o.leagueId)
        println("${l.fullName} 2026/27: mistrz ${w.club(o.champion).name}; awans: ${o.promoted.joinToString { w.club(it).name }}; spadek: ${o.relegated.joinToString { w.club(it).name }}" +
            (o.playoffWinner?.let { "; baraż: ${w.club(it).name}" } ?: ""))
    }
    for (code in listOf("ENG", "ESP", "GER")) {
        game.history.firstOrNull { it.countryCode == code && w.league(it.leagueId).level == 1 }?.let {
            println("${w.countries.getValue(code).name}: mistrz ${w.club(it.champion).name}")
        }
    }
}

/**
 * Wieloletnia symulacja świata: stabilność kadr, rozwój i starzenie, akademie, emerytury.
 * Kohorta: zawodnicy 17-letni na starcie z luką PA−CA ≥ 40, śledzeni rok po roku.
 */
private fun years(n: Int) {
    val w = WorldGenerator(seed = 2026).generate()
    val game = Game(w, LocalDate.of(2026, 7, 1))
    val cohort = w.players.filter { it.age == 17 && it.pa - it.ca >= 40 }.map { it.id }
    val veterans = w.players.filter { it.age == 30 && !it.isYouth }.map { it.id }
    fun snapshot(label: String) {
        val active = w.players.filter { it.clubId >= 0 }
        val byAge = active.filter { !it.isYouth }.groupBy { (it.age / 3) * 3 }.toSortedMap()
        println("== $label: zawodników w klubach ${active.size} (juniorów ${active.count { it.isYouth }}), wolnych ${w.freeAgents.size}, w pamięci ${w.players.size}; wolni rezygnujący w sezonie ${game.lastLifecycle.freeQuit}")
        val seniors = active.filter { !it.isYouth }
        val hist = IntArray(7); seniors.forEach { hist[(it.morale + 0.5).toInt().coerceIn(1, 7) - 1]++ }
        println("   morale: śr. %.2f, rozkład 1..7 %s, prośby o transfer %d; wypożyczeni teraz %d (od startu %d, wykupy %d); premie wypłacone %s, czekające %d".format(
            seniors.map { it.morale }.average(), hist.joinToString("/"), seniors.count { it.transferRequest },
            game.loans.active.size, game.loans.started, game.loans.bought, efm.model.Economy.format(game.market.addOnsPaid), game.market.addOns.size))
        println("   CA wg wieku: " + byAge.entries.joinToString { (a, l) -> "$a–${a + 2}: %.0f (%d)".format(l.map { it.ca }.average(), l.size) })
        for (code in listOf("POL", "ENG")) {
            for (league in w.leaguesOf(code).filter { it.level == 1 || (code == "POL" && it.level == 5) }.take(2)) {
                val cas = league.clubIds.map { game.lifecycle.clubLevel(w.club(it)) }
                println("   ${league.fullName}: średni poziom klubu %.0f (min %.0f, max %.0f)".format(cas.average(), cas.min(), cas.max()))
                if (league.level == 1) {
                    val top = league.clubIds.map { w.club(it) }.sortedByDescending { game.lifecycle.clubLevel(it) }.take(4)
                    println("     czołówka: " + top.joinToString { "${it.shortName} %.0f (rep ${it.reputation}, saldo ${efm.model.Economy.format(it.balance)})".format(game.lifecycle.clubLevel(it)) } +
                        "; mistrz poprzedniego sezonu: ${game.lastTopStandings[code]?.firstOrNull()?.let { w.club(it).shortName } ?: "-"}")
                }
            }
        }
        val c = cohort.mapNotNull { w.playerOrNull(it) }
        if (c.isNotEmpty()) println("   kohorta talentów (${c.size}): wiek ${c.first().age}, CA %.0f, PA %.0f, realizacja %.0f%%".format(
            c.map { it.ca }.average(), c.map { it.pa }.average(), 100.0 * c.sumOf { it.ca } / c.sumOf { it.pa }))
        val v = veterans.mapNotNull { w.playerOrNull(it) }
        println("   weterani z 30 l. na starcie: aktywnych ${v.size}/${veterans.size}, CA %.0f".format(if (v.isEmpty()) 0.0 else v.map { it.ca }.average()))
        val m = game.market
        val sm = game.staffMarket
        println("   rynek: transfery ${m.transfers}, wolni podpisani ${m.freeSignings}, przedłużenia ${m.renewals}, podwyżki ${m.payRises}, zwolnienia ${m.releases}; " +
            "najdroższe: " + m.history.sortedByDescending { it.fee }.take(3).joinToString { "${it.playerName} ${efm.model.Economy.format(it.fee)} (${w.club(it.fromClub).shortName}→${w.club(it.toClub).shortName})" })
        println("   sztab: ${w.staff.size} (bezrobotni ${sm.unemployed.size}, byli zawodnicy ${w.staff.count { it.formerPlayerId >= 0 }}); zwolnieni menedżerowie ${sm.sacked}, " +
            "usunięci po 78 tyg. ${sm.removed}, emerytury ${sm.retired}; kluby bez menedżera ${w.clubs.count { w.manager(it) == null }}")
        val nt = game.national
        println("   reprezentacje: ranking ${nt.ranking().take(5).joinToString { "${it.code} ${it.elo.toInt()}" }}; Polska ${nt.rank("POL")}. (${nt.team("POL").elo.toInt()}); " +
            "trofea: ${nt.history.joinToString { "${it.year} ${it.comp.label}: ${it.winner}" }.ifEmpty { "-" }}; zwolnieni selekcjonerzy ${sm.ntSacked}; " +
            "rekordziści występów: ${w.players.sortedByDescending { it.caps }.take(3).joinToString { "${it.name} (${it.nationality}) ${it.caps}" }}")
        for (code in listOf("POL", "ENG")) for (league in w.leaguesOf(code).filter { it.level <= 2 }) {
            val bal = league.clubIds.map { w.club(it).balance }
            val wages = league.clubIds.map { game.market.wageBill(w.club(it)).toDouble() }
            println("   ${league.fullName}: saldo śr. ${efm.model.Economy.format(bal.average().toLong())}, na minusie ${bal.count { it < 0 }}/${bal.size}, pensje śr. ${efm.model.Economy.format(wages.average().toLong())}/tydz.")
        }
        for (code in listOf("POL", "ENG", "GER", "ESP", "ITA", "FRA")) for (league in w.leaguesOf(code).filter { it.level <= (when (code) { "POL" -> 5; "ENG", "GER" -> 2; else -> 1 }) }) {
            val cl = league.clubIds.map { w.club(it) }
            val att = cl.sumOf { it.finance.lastAverageAttendance } / cl.size
            val inc = efm.model.FinanceItem.entries.filter { it.income && it != efm.model.FinanceItem.TRANSFERS_IN && it != efm.model.FinanceItem.LOAN_IN }
            val tot = inc.sumOf { i -> cl.sumOf { it.finance.lastSeason[i.ordinal] } }.coerceAtLeast(1)
            val wagesShare = -cl.sumOf { it.finance.lastSeason[efm.model.FinanceItem.WAGES.ordinal] } * 100.0 / tot
            val mix = "pensje/przychód %.0f%%; ".format(wagesShare) + inc.map { i -> i to cl.sumOf { it.finance.lastSeason[i.ordinal] } * 100.0 / tot }.filter { it.second >= 1 }
                .sortedByDescending { it.second }.joinToString { "${it.first.label} %.0f%%".format(it.second) }.let { m -> m }
            val gateItems = listOf(efm.model.FinanceItem.TICKETS, efm.model.FinanceItem.VIP, efm.model.FinanceItem.CATERING, efm.model.FinanceItem.SEASON_TICKETS)
            val gateAct = gateItems.sumOf { i -> cl.sumOf { it.finance.lastSeason[i.ordinal] } } / 52.0
            val gateExp = cl.sumOf { game.finances.expectedGate(it) }
            val sp = cl.sumOf { it.finance.lastSeason[efm.model.FinanceItem.SPONSOR.ordinal] } / 52.0
            val spBase = cl.sumOf { it.finance.sponsorBase }.toDouble()
            fun sum(i: efm.model.FinanceItem) = cl.sumOf { it.finance.lastSeason[i.ordinal] }.toDouble()
            val all = efm.model.FinanceItem.entries.sumOf { sum(it) }
            val trNet = sum(efm.model.FinanceItem.TRANSFERS_IN) + sum(efm.model.FinanceItem.TRANSFERS_OUT)
            val op = all - trNet - sum(efm.model.FinanceItem.LOAN_IN) - sum(efm.model.FinanceItem.CONSTRUCTION)
            println("     kalibracja: przychód/cel %.2f, bramki faktyczne/oczek. %.2f, sponsor/baza %.2f; wynik operacyjny/przychód %.0f%%, transfery netto/przychód %.0f%%, sztab/przychód %.0f%%".format(
                tot / 52.0 / cl.sumOf { it.incomeBase }, gateAct / gateExp, sp / spBase, op * 100 / tot, trNet * 100 / tot, -sum(efm.model.FinanceItem.STAFF_WAGES) * 100 / tot))
            println("   ${league.fullName}: frekw. $att / poj. ${cl.sumOf { it.stadium.capacity } / cl.size}, wynajęte ${cl.count { it.stadium.rented }}, budowy ${cl.sumOf { it.constructions.size }}, kredyty ${cl.count { it.finance.loans.isNotEmpty() }}, saldo śr. ${efm.model.Economy.format(cl.map { it.balance }.average().toLong())}, minus ${cl.count { it.balance < 0 }}, poziom płac ${"%.2f".format(cl.map { it.finance.wageLevel }.average())}; przychód: $mix")
        }
        val clubs = w.clubs.map { cl -> w.squad(cl) }
        println("   kadra: seniorzy %.1f (min %d), U19 %.1f, szkółka %.1f; kontuzjowani %d, zawieszeni %d".format(
            clubs.map { sq -> sq.count { !it.isYouth } }.average(), clubs.minOf { sq -> sq.count { !it.isYouth } },
            clubs.map { sq -> sq.count { it.isYouth } }.average(), w.clubs.map { it.school.size }.average(),
            active.count { it.injuryDays > 0 }, active.count { it.suspendedMatches > 0 }))
    }
    snapshot("start 2026")
    val times = ArrayList<Long>()
    for (y in 1..n) {
        repeat(52) { times += game.advanceWeek().millis }
        val r = game.lastLifecycle
        println("Przełom roku: emerytury ${r.retired} (do sztabu ${r.becameStaff}), licencje ${r.licences}, awanse z U19 ${r.promoted}, zwolnieni ${r.released}, wolni podpisani ${r.signedFree}, regeny ${r.regens}, nabór ${r.intake}")
        snapshot("po roku $y (${game.date})")
    }
    println("Tydzień: średnio ${times.average().toLong()} ms, max ${times.max()} ms")
}

/** Puchary: n sezonów całego świata; uczestnicy, faza ligowa według krajów, zwycięzcy, droga klubów polskich. */
private fun cups(n: Int) {
    val w = efm.gen.WorldGenerator(2026).generate()
    val game = efm.season.Game(w, java.time.LocalDate.of(2026, 7, 1))
    val euroFixtures = ArrayList<efm.season.Fixture>()
    val times = ArrayList<Long>()
    for (y in 0 until n) {
        val rank = game.europe.ranking()
        println("== Sezon ${2026 + y}/${2027 + y}; ranking: " + rank.take(16).withIndex().joinToString { (i, c) -> "${i + 1}. $c %.1f".format(game.europe.coefficient(c)) } +
            "; POL: ${game.europe.rank("POL")}. miejsce")
        repeat(52) {
            if (game.date.monthValue == 9 && game.date.dayOfMonth in 15..21) {
                for (c in game.europe.cups) if (c.leagueTeams.isNotEmpty() && c.table != null && game.date.dayOfMonth == 15) {
                    println("   ${c.name}: uczestników ${c.entrants.size}, faza ligowa: " + c.leagueTeams.groupingBy { w.club(it).countryCode }.eachCount()
                        .entries.sortedByDescending { it.value }.joinToString { "${it.key} ${it.value}" })
                    println("     z Polski: " + c.entrants.filter { w.club(it).countryCode == "POL" }.joinToString { w.club(it).name + (if (it in c.leagueTeams) " (faza ligowa)" else "") })
                }
            }
            val r = game.advanceWeek()
            times += r.millis
            for (c in game.europe.cups) euroFixtures += c.fixtures.filter { it.played && it !in euroFixtures }
        }
        for (res in game.cupHistory.filter { it.year == 2026 + y || (it.kind == efm.season.CupKind.DOMESTIC && it.year == 2026 + y) }) {
            if (res.kind.european || res.countryCode in setOf("POL", "ENG", "GER", "ESP"))
                println("   ${res.name} ${res.year}: ${w.club(res.winner).name} (${w.club(res.winner).countryCode})" +
                    (if (res.runnerUp >= 0) " – finał z ${w.club(res.runnerUp).name} (${w.club(res.runnerUp).countryCode})" else ""))
        }
        val top = efm.model.FinanceItem.PRIZES.ordinal
        val prizes = w.clubs.map { it to (it.finance.season[top] + it.finance.lastSeason[top]) }.sortedByDescending { it.second }.take(5)
        println("   nagrody (sezon): " + prizes.joinToString { "${it.first.shortName} ${efm.model.Economy.format(it.second)}" })
    }
    val played = euroFixtures.distinct()
    val goals = played.sumOf { it.homeGoals + it.awayGoals }.toDouble() / played.size
    println("Mecze europejskie: ${played.size}, gole/mecz %.2f, dogrywki ${played.count { it.extraTime }}, karne ${played.count { it.penaltiesHome >= 0 }}".format(goals))
    println("Tydzień: średnio ${times.average().toLong()} ms, max ${times.max()} ms")
}


/**
 * Skąd bierze się zmiana poziomu lig: dla najwyższej ligi wybranych krajów co rok rozkład 15 najlepszych zawodników
 * każdego klubu według źródła (ten sam klub, inny klub z kraju, zagranica, własna młodzież, nowy/wolny) oraz
 * rozwój zawodników, którzy zostali w klubie (ΔCA według wieku).
 */
private fun drift(n: Int) {
    val w = WorldGenerator(seed = 2026).generate()
    val game = Game(w, LocalDate.of(2026, 7, 1))
    val codes = listOf("POL", "ENG", "GER", "NED", "POR", "CZE", "AUT", "BEL", "DEN", "TUR", "SCO")
    class Snap(val ca: Double, val clubId: Int, val country: String?, val youth: Boolean, val age: Int)
    fun level(code: String) = w.leaguesOf(code).first { it.level == 1 }.clubIds.map { game.lifecycle.clubLevel(w.club(it)) }.average()
    for (y in 1..n) {
        val before = w.players.associate { it.id to Snap(it.ca.toDouble(), it.clubId, if (it.clubId >= 0) w.club(it.clubId).countryCode else null, it.isYouth, it.age) }
        val lvBefore = codes.associateWith { level(it) }
        repeat(52) { game.advanceWeek() }
        println("== rok $y")
        for (code in codes) {
            val league = w.leaguesOf(code).first { it.level == 1 }
            val src = HashMap<String, MutableList<Double>>()
            val dev = HashMap<String, MutableList<Double>>()
            for (cid in league.clubIds) {
                val top = w.squad(w.club(cid)).filter { !it.isYouth }.sortedByDescending { it.ca }.take(15)
                for (p in top) {
                    val b = before[p.id]
                    val key = when {
                        b == null -> "nowy"
                        b.clubId == cid && b.youth -> "z U19"
                        b.clubId == cid -> "został"
                        b.clubId < 0 -> "wolny"
                        b.country == code -> "z kraju"
                        else -> "z zagranicy"
                    }
                    src.getOrPut(key) { ArrayList() }.add(p.ca.toDouble())
                    if (key == "został") dev.getOrPut(when { b!!.age <= 21 -> "≤21"; b.age <= 25 -> "22–25"; b.age <= 29 -> "26–29"; else -> "30+" }) { ArrayList<Double>() }.add(p.ca - b.ca)
                }
            }
            val gone = before.entries.count { (id, b) -> b.country == code && b.clubId in league.clubIds && !b.youth &&
                w.playerOrNull(id)?.let { it.clubId >= 0 && w.club(it.clubId).countryCode != code } == true }
            val goneCa = before.entries.filter { (id, b) -> b.country == code && b.clubId in league.clubIds && !b.youth &&
                w.playerOrNull(id)?.let { it.clubId >= 0 && w.club(it.clubId).countryCode != code } == true }.map { it.value.ca }
            println("  $code: poziom %.1f → %.1f; źródła: ".format(lvBefore.getValue(code), level(code)) +
                listOf("został", "z U19", "z kraju", "z zagranicy", "wolny", "nowy").filter { it in src }.joinToString { "$it ${src.getValue(it).size} (CA %.0f)".format(src.getValue(it).average()) } +
                "; odeszli za granicę $gone (CA %.0f)".format(if (goneCa.isEmpty()) 0.0 else goneCa.average()) +
                "; rozwój: " + listOf("≤21", "22–25", "26–29", "30+").filter { it in dev }.joinToString { "$it %+.1f".format(dev.getValue(it).average()) })
            val cl = league.clubIds.map { w.club(it) }
            fun sum(c: efm.model.Club, i: efm.model.FinanceItem) = c.finance.lastSeason[i.ordinal].toDouble()
            val inc = efm.model.FinanceItem.entries.filter { it.income && it != efm.model.FinanceItem.TRANSFERS_IN && it != efm.model.FinanceItem.LOAN_IN }
            val rev = cl.sumOf { c -> inc.sumOf { sum(c, it) } }
            println("      finanse: poziom płac %.2f, przychód/cel %.2f, saldo/przychód %.0f tyg., nagrody eur. %.0f%%, bilety+karnety %.0f%%, transfery netto %.0f%% przychodu, rep śr. %.0f, bogatych %d/%d".format(
                cl.map { it.finance.wageLevel }.average(), rev / 52.0 / cl.sumOf { it.incomeBase }, cl.sumOf { it.balance } / (rev / 52.0),
                cl.sumOf { sum(it, efm.model.FinanceItem.PRIZES_EUROPE) } * 100 / rev,
                cl.sumOf { sum(it, efm.model.FinanceItem.TICKETS) + sum(it, efm.model.FinanceItem.SEASON_TICKETS) } * 100 / rev,
                cl.sumOf { sum(it, efm.model.FinanceItem.TRANSFERS_IN) + sum(it, efm.model.FinanceItem.TRANSFERS_OUT) } * 100 / rev,
                cl.map { it.reputation }.average(), cl.count { it.balance > game.finances.revenueEstimate(it) * 26 }, cl.size))
        }
    }
}

/** Diagnoza morale: po [weeks] tygodniach średnie składniki wartości docelowej według roli z kontraktu. */
private fun moraleDiag(weeks: Int) {
    val w = efm.gen.WorldGenerator(2026).generate()
    val game = efm.season.Game(w, java.time.LocalDate.of(2026, 7, 1))
    repeat(weeks) { game.advanceWeek() }
    val seniors = w.players.filter { it.clubId >= 0 && !it.isYouth }
    println("Po $weeks tyg.: seniorów ${seniors.size}, morale śr. %.2f, prośby %d".format(seniors.map { it.morale }.average(), seniors.count { it.transferRequest }))
    val names = listOf("minuty", "wyniki", "pensja", "obietnica", "prośba", "lider")
    for ((role, list) in seniors.groupBy { it.contract?.role }) {
        val comps = list.map { game.morale.components(it) }
        val avg = DoubleArray(6) { i -> comps.map { it[i] }.average() }
        val ratio = list.mapNotNull { p -> p.contract?.let { it.wage.toDouble() / efm.model.Economy.marketWage(p, w.club(p.clubId)) } }.sorted()
        println("  %-16s n=%5d morale %.2f udział %.2f (oczek. %.2f) | %s | pensja/rynek mediana %.2f, <0,75: %d%%".format(
            role?.label ?: "brak", list.size, list.map { it.morale }.average(), list.map { it.playShare }.average(),
            game.morale.expectedShare(role), names.indices.joinToString(" ") { "%s %.2f".format(names[it], avg[it]) },
            ratio[ratio.size / 2], ratio.count { it < 0.75 } * 100 / ratio.size))
    }
    val byLevel = seniors.groupBy { w.league(w.club(it.clubId)).level.coerceAtMost(3) }
    for ((lvl, l) in byLevel.toSortedMap()) println("  poziom $lvl: morale %.2f, udział %.2f".format(l.map { it.morale }.average(), l.map { it.playShare }.average()))
}


/** Wpływ nawyków z generatora: te same mecze Ekstraklasy z nawykami i bez nich, na kilku ziarnach świata. */
private fun habitsImpact(n: Int) {
    for (seed in listOf(2026L, 7L, 99L, 1234L)) {
        val w = WorldGenerator(seed).generatePoland()
        val clubs = w.leaguesOf("POL").first { it.level == 1 }.clubIds
        fun run(): Pair<Double, Double> {
            val rng = Random(5)
            var goals = 0; var shots = 0
            repeat(n) { i ->
                val h = clubs.random(rng); val a = clubs.filter { it != h }.random(rng)
                val r = engine.play(sheetFor(w, h), sheetFor(w, a), seed = i.toLong(), mode = SimMode.COARSE)
                goals += r.homeGoals + r.awayGoals; shots += r.home.shots + r.away.shots
            }
            return goals.toDouble() / n to shots.toDouble() / n
        }
        val with = run()
        val players = w.players.toList()
        val saved = players.map { it.habits }
        val share = players.count { it.habits != 0 }.toDouble() / players.size
        players.forEach { it.habits = 0 }
        val without = run()
        players.forEachIndexed { i, p -> p.habits = saved[i] }
        println("ziarno $seed (nawyki ma ${"%.0f".format(share * 100)}% zawodników): gole ${"%.2f".format(without.first)} → ${"%.2f".format(with.first)} " +
            "(${"%+.1f".format((with.first / without.first - 1) * 100)}%), strzały ${"%.1f".format(without.second)} → ${"%.1f".format(with.second)} " +
            "(${"%+.1f".format((with.second / without.second - 1) * 100)}%)")
    }
}


/**
 * Audyt balansu: [years] sezonów pełnego świata z ziarnem [seed], zwięzłe wskaźniki lig co rok i werdykt według
 * stałych kryteriów (poziom świata, gotówka czołowych lig, długi niższych lig, rotacja mistrzów).
 */
private fun audit(years: Int, seed: Long) {
    val w = WorldGenerator(seed = seed).generate()
    val game = Game(w, LocalDate.of(2026, 7, 1))
    val inc = efm.model.FinanceItem.entries.filter { it.income && it != efm.model.FinanceItem.TRANSFERS_IN && it != efm.model.FinanceItem.LOAN_IN && it != efm.model.FinanceItem.INJECTION }
    data class Group(val name: String, val clubs: () -> List<efm.model.Club>)
    fun lv(code: String, level: Int) = Group("$code$level") { w.leaguesOf(code).filter { it.level == level }.flatMap { it.clubIds }.map { w.club(it) } }
    val groups = listOf(lv("ENG", 1), lv("ESP", 1), lv("GER", 1), lv("ITA", 1), lv("FRA", 1), lv("ENG", 2), lv("GER", 2), lv("POL", 1), lv("POL", 2), lv("POL", 3), lv("POL", 4), lv("POL", 5))
    class Kpi(val lvl: Double, val rev: Double, val cash: Double, val maxCash: Double, val neg: Double, val wages: Double, val op: Double)
    fun kpi(g: Group): Kpi {
        val cl = g.clubs()
        val rev = cl.sumOf { c -> inc.sumOf { c.finance.lastSeason[it.ordinal] } }.toDouble().coerceAtLeast(1.0)
        fun sum(i: efm.model.FinanceItem) = cl.sumOf { it.finance.lastSeason[i.ordinal] }.toDouble()
        val all = efm.model.FinanceItem.entries.sumOf { sum(it) }
        val op = all - sum(efm.model.FinanceItem.TRANSFERS_IN) - sum(efm.model.FinanceItem.TRANSFERS_OUT) - sum(efm.model.FinanceItem.LOAN_IN) -
            sum(efm.model.FinanceItem.CONSTRUCTION) - sum(efm.model.FinanceItem.INJECTION)
        return Kpi(cl.map { game.lifecycle.clubLevel(it) }.average(), rev / cl.size, cl.map { it.balance.toDouble() }.average(),
            cl.maxOf { it.balance }.toDouble(), cl.count { it.balance < 0 }.toDouble() / cl.size, -sum(efm.model.FinanceItem.WAGES) / rev, op / rev)
    }
    fun m(v: Double) = if (kotlin.math.abs(v) >= 1e6) "%.0fM".format(v / 1e6) else "%.0fk".format(v / 1e3)
    val start = groups.associate { it.name to kpi(it).lvl }
    val champions = HashMap<String, MutableList<String>>()
    var last = emptyMap<String, Kpi>()
    val times = ArrayList<Long>()
    println("audyt: ziarno $seed, ${w.clubs.size} klubów")
    val firstNewId = w.nextPlayerId
    fun tierOf(clubId: Int): String? = if (clubId < 0) null else w.club(clubId).let { c -> w.leaguesOf(c.countryCode).firstOrNull { c.id in it.clubIds }?.let { "${c.countryCode}${it.level}" } }
    val startTier = w.players.associate { it.id to (tierOf(it.clubId) ?: "-") }
    fun origins(g: Group) {
        val rows = g.clubs().flatMap { c -> w.squad(c).filter { !it.isYouth }.sortedByDescending { it.ca }.take(15).map { c to it } }
        val cat = rows.groupBy { (c, p) -> when {
            p.loan != null -> "wypożyczony"
            p.id >= firstNewId && p.homegrownClubId == c.id -> "akademia własna"
            p.id >= firstNewId && p.homegrownClubId >= 0 -> "akademia innego"
            p.id >= firstNewId -> "regen/uzupełnienie"
            startTier[p.id] == g.name -> "ze startu, ta liga"
            else -> "ze startu, z ${startTier[p.id]?.let { t -> if (t.take(3) == g.name.take(3) && t.drop(3) < g.name.drop(3)) "wyższej" else t }}"
        } }
        println("  pochodzenie 15 najlepszych w ${g.name}: " + cat.entries.sortedByDescending { it.value.size }.joinToString("; ") { (k, v) ->
            "$k %.0f%% (CA %.0f, wiek %.1f)".format(100.0 * v.size / rows.size, v.map { it.second.ca }.average(), v.map { it.second.age }.average()) })
    }
    for (y in 1..years) {
        repeat(52) { times += game.advanceWeek().millis }
        for (code in listOf("POL", "ENG", "ESP", "GER")) game.lastTopStandings[code]?.firstOrNull()?.let { champions.getOrPut(code) { ArrayList() } += w.club(it).shortName }
        last = groups.associate { it.name to kpi(it) }
        println("rok $y  " + groups.joinToString("  ") { g -> val k = last.getValue(g.name)
            "${g.name}: poz %.0f, przych %s, saldo %s (max %s, %.1f× przych.), minus %.0f%%, pensje %.0f%%, wynik %+.0f%%".format(
                k.lvl, m(k.rev), m(k.cash), m(k.maxCash), k.cash / k.rev, k.neg * 100, k.wages * 100, k.op * 100) })
    }
    for (g in groups.filter { it.name in setOf("ESP1", "GER1", "GER2", "POL3", "POL4", "POL5") }) origins(g)
    println("mistrzowie: " + champions.entries.joinToString("; ") { "${it.key} ${it.value.joinToString(",")}" })
    println("tydzień: średnio ${times.average().toLong()} ms, max ${times.max()} ms")
    // Kryteria (cel: realistyczna, stabilna gra długoterminowa).
    val fails = ArrayList<String>()
    for (g in groups) {
        val k = last.getValue(g.name)
        val drift = k.lvl - start.getValue(g.name)
        if (kotlin.math.abs(drift) > 4) fails += "${g.name}: dryf poziomu %+.1f".format(drift)
        val top = g.name.endsWith("1") && !g.name.startsWith("POL")
        if (top && k.cash / k.rev > 0.6) fails += "${g.name}: gotówka %.1f× rocznego przychodu (cel ≤ 0,6)".format(k.cash / k.rev)
        if (top && k.wages !in 0.50..0.75) fails += "${g.name}: pensje %.0f%% (cel 50–75%%)".format(k.wages * 100)
        if (g.name.startsWith("POL") && k.neg > 0.25) fails += "${g.name}: na minusie %.0f%% klubów (cel ≤ 25%%)".format(k.neg * 100)
        if (g.name.startsWith("POL") && k.wages !in 0.50..0.85) fails += "${g.name}: pensje %.0f%% (cel 50–85%%)".format(k.wages * 100)
        if (g.name.endsWith("2") && !g.name.startsWith("POL") && k.neg > 0.4) fails += "${g.name}: na minusie %.0f%% (cel ≤ 40%%)".format(k.neg * 100)
    }
    for ((code, list) in champions) if (list.size >= 5 && list.toSet().size < 3) fails += "$code: tylko ${list.toSet().size} różnych mistrzów w ${list.size} sezonach"
    println(if (fails.isEmpty()) "WERDYKT: OK" else "WERDYKT: ${fails.size} niespełnionych:\n  " + fails.joinToString("\n  "))
}
