package efm.harness

import efm.gen.WorldGenerator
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
 */
fun main(args: Array<String>) {
    Locale.setDefault(Locale.forLanguageTag("pl-PL"))
    val cmd = args.getOrNull(0) ?: "season"
    val count = args.getOrNull(1)?.toIntOrNull()
    val world = WorldGenerator(seed = 2026).generatePoland()
    when (cmd) {
        "season" -> seasons(world, count ?: 2)
        "attrs" -> attributeImpact(world, count ?: 200)
        "match" -> singleMatch(world)
        else -> println("Nieznane polecenie: $cmd (season | attrs | match)")
    }
}

private val engine = MatchEngine()

private fun sheetFor(world: World, clubId: Int, formation: Formation = Formation.F4231): TeamSheet {
    val club = world.club(clubId)
    val squad = world.squad(club).filter { !it.isYouth }
    return TeamSheet(club.name, SquadSelector.bestEleven(squad, formation), formation)
}

private fun singleMatch(world: World) {
    val ek = world.leaguesOf("POL").first()
    val home = sheetFor(world, ek.clubIds[0])
    val away = sheetFor(world, ek.clubIds[1])
    lateinit var r: MatchResult
    val ms = measureTimeMillis { r = engine.play(home, away, seed = 1, mode = SimMode.FULL) }
    println(r)
    r.events.filter { it.type.name in setOf("GOAL", "SAVE", "HALF_TIME", "FULL_TIME") }
        .forEach { println("${it.minute.toString().padStart(3)}'  ${it.text}") }
    printStats(r)
    println("\nOceny:")
    r.ratings.sortedByDescending { it.rating }.take(6).forEach {
        println("  ${it.name.padEnd(20)} ${"%.1f".format(it.rating)}  gole ${it.goals}  asysty ${it.assists}")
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
private fun attributeImpact(world: World, matchesPerAttr: Int) {
    val ek = world.leaguesOf("POL").first()
    val baseId = ek.clubIds[ek.clubIds.size / 2]
    val base = sheetFor(world, baseId)
    val tested = listOf(
        Attr.PACE, Attr.PASSING, Attr.TECHNIQUE, Attr.FINISHING, Attr.TACKLING, Attr.POSITIONING,
        Attr.DECISIONS, Attr.VISION, Attr.STAMINA, Attr.AGILITY, Attr.HEADING, Attr.CROSSING, Attr.REFLEXES,
    )
    println("Drużyna bazowa: ${base.name}. Mecze na atrybut: $matchesPerAttr (połowa u siebie).")
    val results = mutableListOf<Pair<Attr, Double>>()
    for (attr in tested) {
        val boosted = TeamSheet(base.name + " +", base.players.map { boostCopy(it, attr, 4) }, base.formation)
        var gd = 0
        for (m in 0 until matchesPerAttr) {
            val home = m % 2 == 0
            val r = if (home) engine.play(boosted, base, seed = m.toLong(), mode = SimMode.COARSE)
            else engine.play(base, boosted, seed = m.toLong(), mode = SimMode.COARSE)
            gd += if (home) r.homeGoals - r.awayGoals else r.awayGoals - r.homeGoals
        }
        val perMatch = gd.toDouble() / matchesPerAttr
        results += attr to perMatch
        println("  ${attr.label.padEnd(22)} +4: różnica bramek/mecz ${"%+.2f".format(perMatch)}")
    }
    val sorted = results.sortedByDescending { it.second }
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
