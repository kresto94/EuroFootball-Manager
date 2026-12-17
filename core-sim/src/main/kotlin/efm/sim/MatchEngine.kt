package efm.sim

import efm.model.Attr
import efm.model.Position
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

data class EngineConfig(
    /** Premia gospodarzy do pojedynków (0,04 = 4%). */
    val homeAdvantage: Double = 0.10,
    /** Zakres prędkości maksymalnej w m/s dla Szybkości 1 i 20 (GDD: balans szybkości). */
    val minTopSpeed: Double = 7.0,
    val maxTopSpeed: Double = 9.0,
    /**
     * Normalizacja poziomu: atrybuty obu drużyn przesuwane są tak, by średnia meczu równała się średniej
     * jedenastek Ekstraklasy. O przewadze decyduje różnica umiejętności, a nie poziom ligi, więc w IV lidze
     * pada podobnie dużo goli co w Ekstraklasie (jak w prawdziwej piłce). 1.0 = pełna, 0.0 = wyłączona.
     */
    val levelNormalization: Double = 1.0,
)

/** Średnie atrybutów 22 zawodników w meczu Ekstraklasy (kolejność jak [Attr]); punkt odniesienia normalizacji. */
internal val REFERENCE_ATTRS = doubleArrayOf(
    10.54, 9.72, 7.98, 8.37, 9.31, 7.52, 6.20, 9.08, 11.29, 10.02, 9.85, 10.27, 8.62, 11.24, 10.49, 10.44, 10.64, 3.45, 3.39, 3.43,
)

/**
 * Silnik meczowy z ciągłym ruchem (GDD: Taktyka i silnik meczowy).
 * Krok symulacji 0,1 s, 54 000 kroków na mecz. Pozycje w metrach na boisku 105 × 68.
 * Gospodarze atakują w stronę x = 105, goście w stronę x = 0.
 */
class MatchEngine(private val config: EngineConfig = EngineConfig()) {
    fun play(
        home: TeamSheet,
        away: TeamSheet,
        seed: Long,
        mode: SimMode = SimMode.FULL,
        observer: MatchObserver? = null,
    ): MatchResult = Sim(config, home, away, Random(seed), mode, observer).run()
}

private class Sim(
    private val cfg: EngineConfig,
    home: TeamSheet,
    away: TeamSheet,
    private val rng: Random,
    private val mode: SimMode,
    private val observer: MatchObserver?,
) {
    private val sheets = arrayOf(home, away)
    private val people = home.players + away.players
    private val n = 22

    // Atrybuty jako Double z premią gospodarzy.
    private val a = Array(Attr.entries.size) { DoubleArray(n) }
    private val topSpeed = DoubleArray(n)
    private val accel = DoubleArray(n)
    private val condition = DoubleArray(n)

    private val x = DoubleArray(n)
    private val y = DoubleArray(n)
    private val vx = DoubleArray(n)
    private val vy = DoubleArray(n)
    private val tx = DoubleArray(n)
    private val ty = DoubleArray(n)
    private val runOffset = DoubleArray(n)
    private val runTimer = DoubleArray(n)
    private val tackleCooldown = DoubleArray(n)

    // Piłka
    private enum class BallState { OWNED, PASS, LOOSE, CROSS, SHOT }
    private var state = BallState.OWNED
    private var owner = -1
    private var lastTouch = -1
    private var passer = -1
    private var receiver = -1
    private var lastPasser = -1
    private var lastPassTime = -100.0
    private var bx = L / 2
    private var by = W / 2
    private var bz = 0.0
    private var bvx = 0.0
    private var bvy = 0.0
    private var bvz = 0.0
    private var flightEnd = 0.0
    private var crossX = 0.0
    private var crossY = 0.0
    private var decisionTimer = 0.0
    private var dribbleX = 0.0
    private var dribbleY = 0.0
    private var shotOutcome = EventType.MISS
    private var shooter = -1
    private var time = 0.0
    /** Sekundy, przez które piłka jest poza grą (czas efektywny ok. 55–60 min, jak w prawdziwych meczach). */
    private var deadTime = 0.0
    /** Rzut od bramki: bramkarz zagrywa krótko tylko do wolnego obrońcy, inaczej długo. */
    private var goalKickPending = false

    private val stats = arrayOf(TeamStats(), TeamStats())
    private val events = mutableListOf<MatchEvent>()
    private val ratingAcc = DoubleArray(n)
    private val goals = IntArray(n)
    private val assists = IntArray(n)
    private val tmp = DoubleArray(2)

    init {
        val shift = DoubleArray(Attr.entries.size) { k ->
            cfg.levelNormalization * (REFERENCE_ATTRS[k] - people.sumOf { it.attrs[k] }.toDouble() / n)
        }
        for (i in 0 until n) {
            val p = people[i]
            val boost = if (team(i) == 0) 1.0 + cfg.homeAdvantage else 1.0
            for (attr in Attr.entries) a[attr.ordinal][i] = (p[attr] + shift[attr.ordinal]).coerceIn(1.0, 25.0) * boost
            val formFactor = 0.85 + 0.023 * p.form // forma 1..10 -> 0,87..1,08
            for (attr in Attr.entries) a[attr.ordinal][i] *= formFactor
            topSpeed[i] = cfg.minTopSpeed + (cfg.maxTopSpeed - cfg.minTopSpeed) * (p[Attr.PACE] - 1) / 19.0
            accel[i] = 4.0 + 0.06 * p[Attr.AGILITY]
            condition[i] = p.condition
        }
    }

    fun run(): MatchResult {
        kickoff(0)
        val dt = DT
        var tick = 0
        while (time < 90 * 60.0) {
            if (time >= 45 * 60.0 && time - dt < 45 * 60.0) halfTime()
            if (tick % mode.targetEveryTicks == 0) computeTargets()
            if (deadTime > 0) {
                // Piłka poza grą (aut, rzut od bramki, rożny, gol): zegar biegnie, zawodnicy wracają na pozycje.
                deadTime -= dt
                if (tick % mode.targetEveryTicks == 0) movePlayers(dt * mode.targetEveryTicks)
                observer?.onFrame(time, x, y, bx, by, bz)
                time += dt
                tick++
                continue
            }
            movePlayers(dt)
            updateBall(dt)
            val possTeam = if (owner >= 0) team(owner) else if (lastTouch >= 0) team(lastTouch) else -1
            if (possTeam >= 0) stats[possTeam].possessionSeconds += dt
            observer?.onFrame(time, x, y, bx, by, bz)
            time += dt
            tick++
        }
        emit(EventType.FULL_TIME, -1, null, "Koniec meczu. ${sheets[0].name} ${stats[0].goals}:${stats[1].goals} ${sheets[1].name}")
        return MatchResult(sheets[0].name, sheets[1].name, stats[0], stats[1], events, ratings())
    }

    // ---------- Pomocnicze ----------

    private fun team(i: Int) = i / 11
    private fun slot(i: Int) = i % 11
    private fun attr(at: Attr, i: Int) = a[at.ordinal][i]
    private fun dir(t: Int) = if (t == 0) 1.0 else -1.0
    private fun goalX(t: Int) = if (t == 0) L else 0.0 // bramka, którą atakuje drużyna t
    private fun relX(t: Int, ax: Double) = if (t == 0) ax / L else 1.0 - ax / L
    private fun relY(t: Int, ay: Double) = if (t == 0) ay / W else 1.0 - ay / W
    private fun absX(t: Int, rx: Double) = if (t == 0) rx * L else (1.0 - rx) * L
    private fun absY(t: Int, ry: Double) = if (t == 0) ry * W else (1.0 - ry) * W
    private fun sig(v: Double) = 1.0 / (1.0 + exp(-v))
    /** Szybsza od kotlin.math.hypot (która w JVM liczy z pełną dokładnością StrictMath). */
    private fun hypot(dx: Double, dy: Double) = sqrt(dx * dx + dy * dy)
    private fun gk(t: Int) = t * 11

    private fun nearestOpponentDist(i: Int): Double {
        val o = 1 - team(i)
        var best = Double.MAX_VALUE
        for (j in o * 11 until o * 11 + 11) best = min(best, hypot(x[j] - x[i], y[j] - y[i]))
        return best
    }

    private fun distToSegment(px: Double, py: Double, ax: Double, ay: Double, cx: Double, cy: Double): Double {
        val dx = cx - ax
        val dy = cy - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }

    private fun emit(type: EventType, t: Int, player: String?, text: String) {
        val e = MatchEvent(time, type, t, player, text)
        events += e
        observer?.onEvent(e)
    }

    // ---------- Restarty ----------

    private fun kickoff(kickingTeam: Int) {
        for (i in 0 until n) {
            val t = team(i)
            val s = sheets[t].formation.slots[slot(i)]
            val rx = min(s.x * 0.6, 0.47)
            x[i] = absX(t, rx)
            y[i] = absY(t, s.y)
            vx[i] = 0.0
            vy[i] = 0.0
        }
        // Wykonawca: najbardziej wysunięty zawodnik drużyny rozpoczynającej.
        val taker = (kickingTeam * 11 until kickingTeam * 11 + 11).maxBy { relX(kickingTeam, x[it]) }
        x[taker] = L / 2 - dir(kickingTeam) * 0.5
        y[taker] = W / 2
        giveBall(taker)
        decisionTimer = 0.5
        emit(EventType.KICKOFF, kickingTeam, null, "Rozpoczęcie gry: ${sheets[kickingTeam].name}.")
    }

    private fun halfTime() {
        emit(EventType.HALF_TIME, -1, null, "Przerwa. ${stats[0].goals}:${stats[1].goals}")
        for (i in 0 until n) condition[i] = min(1.0, condition[i] + 0.05)
        kickoff(1)
    }

    private fun giveBall(i: Int) {
        owner = i
        lastTouch = i
        state = BallState.OWNED
        bx = x[i]; by = y[i]; bz = 0.0
        bvx = 0.0; bvy = 0.0; bvz = 0.0
        // Pod presją decyzja szybciej, z wolną przestrzenią zawodnik dłużej utrzymuje piłkę.
        decisionTimer = if (nearestOpponentDist(i) < 4.0) 0.5 + rng.nextDouble() * 0.5 else 0.9 + rng.nextDouble() * 0.8
        dribbleX = x[i]; dribbleY = y[i]
    }

    private fun nearestOf(t: Int, px: Double, py: Double, includeGk: Boolean): Int {
        var best = -1
        var bd = Double.MAX_VALUE
        for (j in t * 11 until t * 11 + 11) {
            if (!includeGk && j == gk(t)) continue
            val d = hypot(x[j] - px, y[j] - py)
            if (d < bd) { bd = d; best = j }
        }
        return best
    }

    private fun outOfPlay() {
        val lastTeam = if (lastTouch >= 0) team(lastTouch) else 0
        val other = 1 - lastTeam
        if (by < 0 || by > W) {
            // Aut dla rywali drużyny, która dotknęła piłki ostatnia.
            val py = by.coerceIn(0.0, W)
            val px = bx.coerceIn(1.0, L - 1.0)
            val taker = nearestOf(other, px, py, includeGk = false)
            x[taker] = px; y[taker] = py.coerceIn(0.5, W - 0.5)
            giveBall(taker)
            deadTime = 7.0 + rng.nextDouble(6.0)
            return
        }
        // Linia końcowa
        val endTeamAttacking = if (bx > L) 0 else 1 // drużyna, która atakuje tę bramkę
        if (lastTeam == endTeamAttacking) {
            goalKick(1 - endTeamAttacking)
        } else {
            corner(endTeamAttacking, if (by < W / 2) 0.5 else W - 0.5)
        }
    }

    private fun goalKick(t: Int) {
        val g = gk(t)
        x[g] = if (t == 0) 5.5 else L - 5.5
        y[g] = W / 2
        giveBall(g)
        decisionTimer = 1.0
        deadTime = 14.0 + rng.nextDouble(10.0)
        goalKickPending = true
    }

    private fun corner(t: Int, cy: Double) {
        stats[t].corners++
        emit(EventType.CORNER, t, null, "Rzut rożny dla ${sheets[t].name}.")
        val cx = if (t == 0) L - 0.5 else 0.5
        val taker = (t * 11 until t * 11 + 11).filter { it != gk(t) }.maxBy { attr(Attr.SET_PIECES, it) + attr(Attr.CROSSING, it) * 0.5 }
        x[taker] = cx; y[taker] = cy
        giveBall(taker)
        deadTime = 20.0 + rng.nextDouble(12.0)
        launchCross(taker, isSetPiece = true)
    }

    // ---------- Cele ruchu ----------

    private fun computeTargets() {
        val possTeam = if (owner >= 0) team(owner) else if (lastTouch >= 0) team(lastTouch) else 0
        for (t in 0..1) {
            val sheet = sheets[t]
            val brx = relX(t, bx).coerceIn(0.0, 1.0)
            val bry = relY(t, by).coerceIn(0.0, 1.0)
            val attacking = t == possTeam
            val mentalityShift = (sheet.instructions.mentality - 3) * 0.02
            for (s in 0 until 11) {
                val i = t * 11 + s
                sheet.map.target(brx, bry, s, tmp)
                var rx = tmp[0] + mentalityShift
                var ry = tmp[1]
                if (s != 0) {
                    if (attacking) {
                        rx += 0.04 + runOffset[i]
                        ry = 0.5 + (ry - 0.5) * 1.12
                    } else {
                        rx -= 0.03
                    }
                }
                tx[i] = absX(t, rx.coerceIn(0.01, 0.99))
                ty[i] = absY(t, ry.coerceIn(0.02, 0.98))
            }
            // Bramkarz: na linii między piłką a środkiem bramki.
            val g = gk(t)
            val ownGoalX = goalX(1 - t)
            val dist = hypot(bx - ownGoalX, by - W / 2)
            val out = (dist / 40.0).coerceIn(0.0, 1.0)
            tx[g] = ownGoalX + dir(t) * (1.5 + 6.0 * (1 - out) * 0.3 + out * 3.0)
            ty[g] = W / 2 + (by - W / 2) * 0.12
        }

        val defTeam = 1 - possTeam
        if (state == BallState.OWNED || state == BallState.PASS) {
            // Pressing: 1–2 najbliżsi obrońcy idą do piłki.
            val pressers = if (sheets[defTeam].instructions.pressing > 0.6) 2 else 1
            val cand = (defTeam * 11 + 1 until defTeam * 11 + 11).sortedBy { hypot(x[it] - bx, y[it] - by) }
            val pressZone = relX(defTeam, bx) // jak daleko od własnej bramki jest piłka
            for (k in 0 until pressers) {
                val j = cand[k]
                if (k == 1 && pressZone < 0.4 - sheets[defTeam].instructions.pressing * 0.3) continue
                // Stań między piłką a własną bramką.
                val gx = goalX(possTeam)
                val ang = atan2(W / 2 - by, gx - bx)
                tx[j] = bx + cos(ang) * 1.0
                ty[j] = by + sin(ang) * 1.0
            }
            // Krycie: pozostali przesuwają się w stronę najbliższego rywala.
            for (j in defTeam * 11 + 1 until defTeam * 11 + 11) {
                if (j in cand.subList(0, pressers)) continue
                var best = -1
                var bd = 10.0
                for (k in possTeam * 11 + 1 until possTeam * 11 + 11) {
                    val d = hypot(x[k] - tx[j], y[k] - ty[j])
                    if (d < bd) { bd = d; best = k }
                }
                if (best >= 0) {
                    val w = 0.2 + 0.25 * attr(Attr.POSITIONING, j) / 20.0
                    val markX = x[best] - dir(possTeam) * 1.5 // od strony własnej bramki
                    tx[j] += (markX - tx[j]) * w
                    ty[j] += (y[best] - ty[j]) * w
                }
            }
        }
        if (state == BallState.LOOSE || state == BallState.CROSS) {
            // Do wolnej piłki biegnie najbliższy zawodnik każdej drużyny.
            val px = if (state == BallState.CROSS) crossX else bx + bvx * 0.5
            val py = if (state == BallState.CROSS) crossY else by + bvy * 0.5
            for (t in 0..1) {
                val j = nearestOf(t, px, py, includeGk = state == BallState.CROSS)
                tx[j] = px; ty[j] = py
            }
            if (state == BallState.CROSS) pullIntoBox(possTeam, px, py)
        }
        if (state == BallState.PASS && receiver >= 0) {
            // Odbiorca biegnie do najbliższego punktu na torze piłki, a nie do punktu zaplanowanego.
            val v2 = bvx * bvx + bvy * bvy
            if (v2 > 1.0) {
                val tt = (((x[receiver] - bx) * bvx + (y[receiver] - by) * bvy) / v2).coerceAtLeast(0.0)
                tx[receiver] = bx + bvx * tt; ty[receiver] = by + bvy * tt
            } else { tx[receiver] = bx; ty[receiver] = by }
        }
    }

    /** Przy dośrodkowaniu napastnicy wbiegają w pole karne, obrońcy kryją. */
    private fun pullIntoBox(att: Int, px: Double, py: Double) {
        for (i in att * 11 + 1 until att * 11 + 11) {
            val p = people[i].mainPosition
            if (p == Position.ST || p == Position.AMC || (p == Position.CB && sheets[att].instructions.mentality >= 3)) {
                tx[i] = px - dir(att) * rng.nextDouble(0.0, 6.0); ty[i] = py + rng.nextDouble(-6.0, 6.0)
            }
        }
    }

    private fun movePlayers(dt: Double) {
        for (i in 0 until n) {
            if (tackleCooldown[i] > 0) tackleCooldown[i] -= dt
            runTimer[i] -= dt
            if (runTimer[i] <= 0) {
                val p = people[i].mainPosition
                val runner = p == Position.ST || p == Position.RW || p == Position.LW || p == Position.AMC
                runOffset[i] = if (runner) rng.nextDouble(-0.02, 0.09) * (0.5 + attr(Attr.WORK_RATE, i) / 20.0) else rng.nextDouble(-0.02, 0.04)
                runTimer[i] = 3.0 + rng.nextDouble() * 5.0
            }
            val goalX: Double
            val goalY: Double
            var speedFactor = 1.0
            if (i == owner) {
                goalX = dribbleX; goalY = dribbleY; speedFactor = 0.82
            } else {
                goalX = tx[i]; goalY = ty[i]
            }
            val dx = goalX - x[i]
            val dy = goalY - y[i]
            val d = hypot(dx, dy)
            val fatigue = 0.80 + 0.20 * condition[i]
            val maxV = topSpeed[i] * fatigue * speedFactor
            val desired = when {
                d < 0.25 -> 0.0
                d < 4.0 -> maxV * (d / 4.0) * 0.8
                else -> maxV
            }
            val dvx = (if (d > 0) dx / d * desired else 0.0) - vx[i]
            val dvy = (if (d > 0) dy / d * desired else 0.0) - vy[i]
            val dv = hypot(dvx, dvy)
            val maxDv = accel[i] * dt
            val k = if (dv > maxDv) maxDv / dv else 1.0
            vx[i] += dvx * k
            vy[i] += dvy * k
            x[i] = (x[i] + vx[i] * dt).coerceIn(-1.0, L + 1.0)
            y[i] = (y[i] + vy[i] * dt).coerceIn(-1.0, W + 1.0)

            val speed = hypot(vx[i], vy[i])
            val staminaFactor = 1.45 - attr(Attr.STAMINA, i) * 0.035
            val drain = dt * (0.000035 + 0.00030 * (speed / 9.0) * (speed / 9.0)) * staminaFactor
            condition[i] = max(0.3, condition[i] - drain)
        }
    }

    // ---------- Piłka ----------

    private fun updateBall(dt: Double) {
        when (state) {
            BallState.OWNED -> updateOwned(dt)
            BallState.SHOT -> updateShot(dt)
            else -> updateFlight(dt)
        }
    }

    private fun updateOwned(dt: Double) {
        val o = owner
        val t = team(o)
        bx = x[o] + dir(t) * 0.4
        by = y[o]
        bz = 0.0
        // Próby odbioru
        val opp = 1 - t
        // Bramkarza z piłką we własnym polu karnym nie da się zaatakować (trzyma ją w rękach albo wznawia grę).
        val keeperSafe = o == gk(t) && relX(t, x[o]) < 0.16
        for (j in opp * 11 until opp * 11 + 11) {
            if (keeperSafe) break
            if (tackleCooldown[j] > 0) continue
            val d = hypot(x[j] - x[o], y[j] - y[o])
            if (d > 1.6) continue
            val attemptP = 0.10 * (0.6 + attr(Attr.WORK_RATE, j) / 25.0)
            if (rng.nextDouble() > attemptP) continue
            val def = attr(Attr.TACKLING, j) + 0.4 * attr(Attr.STRENGTH, j) + 0.3 * attr(Attr.POSITIONING, j)
            val att = attr(Attr.TECHNIQUE, o) + 0.2 * attr(Attr.AGILITY, o) + 0.3 * attr(Attr.STRENGTH, o)
            val p = sig((def - att) * 0.12 - 0.3)
            if (rng.nextDouble() < p) {
                stats[opp].tacklesWon++
                ratingAcc[j] += 0.15
                ratingAcc[o] -= 0.05
                if (rng.nextDouble() < 0.6) giveBall(j) else looseBall(x[j], y[j], rng.nextDouble(2.0, 6.0))
                return
            } else {
                tackleCooldown[j] = 1.8
                if (rng.nextDouble() < 0.10) { foul(o); return }
            }
        }
        decisionTimer -= dt
        val pressured = nearestOpponentDist(o) < 2.5
        if (decisionTimer <= 0 || (pressured && rng.nextDouble() < 0.06)) decide(o)
    }

    private fun foul(fouled: Int) {
        val t = team(fouled)
        val dist = hypot(goalX(t) - x[fouled], W / 2 - y[fouled])
        giveBall(fouled)
        deadTime = 8.0 + rng.nextDouble(12.0)
        if (dist < 30 && rng.nextDouble() < 0.4) {
            val taker = (t * 11 + 1 until t * 11 + 11).maxBy { attr(Attr.SET_PIECES, it) }
            x[taker] = x[fouled]; y[taker] = y[fouled]
            giveBall(taker)
            val xg = xgModel(taker) * 0.55 * (0.7 + attr(Attr.SET_PIECES, taker) / 30.0)
            shoot(taker, xg, freeKick = true)
        } else {
            decisionTimer = 0.8
        }
    }

    private fun looseBall(px: Double, py: Double, speed: Double) {
        owner = -1
        state = BallState.LOOSE
        val ang = rng.nextDouble(0.0, 2 * Math.PI)
        bx = px; by = py; bz = 0.0
        bvx = cos(ang) * speed; bvy = sin(ang) * speed; bvz = 0.0
    }

    private fun updateFlight(dt: Double) {
        bx += bvx * dt
        by += bvy * dt
        if (bz > 0 || bvz > 0) {
            bz += bvz * dt
            bvz -= 9.81 * dt
            if (bz <= 0) { bz = 0.0; bvz = if (abs(bvz) > 3) -bvz * 0.35 else 0.0 }
        }
        if (bz == 0.0) {
            val friction = if (state == BallState.LOOSE) 1.1 else 0.30
            bvx *= (1 - friction * dt); bvy *= (1 - friction * dt)
        }
        if (bx < 0 || bx > L || by < 0 || by > W) { outOfPlay(); return }

        if (state == BallState.CROSS) {
            if (time >= flightEnd) resolveCross()
            return
        }
        if (bz > 2.3) return
        val ballSpeed = hypot(bvx, bvy)
        // Kto może dosięgnąć piłki?
        var bestTake = -1
        var bestScore = 0.0
        for (i in 0 until n) {
            val reach = (if (state == BallState.PASS && i == receiver) 1.5 else 1.0) + attr(Attr.AGILITY, i) * 0.006 + 0.14
            val d = hypot(x[i] - bx, y[i] - by)
            if (d > reach) continue
            val pTake: Double = when {
                state == BallState.PASS && i == receiver -> {
                    val pressure = if (nearestOpponentDist(i) < 1.5) 0.12 else 0.0
                    0.86 + attr(Attr.TECHNIQUE, i) * 0.006 - pressure
                }
                state == BallState.PASS && team(i) == team(passer) -> if (ballSpeed < 8) 0.8 else 0.0
                state == BallState.PASS -> {
                    if (i == passer) 0.0
                    else 0.16 * (0.5 + (attr(Attr.TACKLING, i) + attr(Attr.POSITIONING, i)) / 40.0) * (if (bz < 1.0) 1.0 else 0.5) * (1.0 - min(ballSpeed, 30.0) / 40.0)
                }
                else -> 0.7 + attr(Attr.TECHNIQUE, i) * 0.01
            }
            val roll = rng.nextDouble()
            if (roll < pTake) {
                val score = pTake - roll
                if (score > bestScore) { bestScore = score; bestTake = i }
            } else if (state == BallState.PASS && i == receiver) {
                ratingAcc[i] -= 0.05
                looseBall(bx, by, ballSpeed * 0.3)
                return
            }
        }
        if (bestTake >= 0) {
            val fromPass = state == BallState.PASS
            val completed = fromPass && team(bestTake) == team(passer)
            if (fromPass) {
                if (completed) {
                    stats[team(passer)].passesCompleted++
                    ratingAcc[passer] += 0.008
                    lastPasser = passer; lastPassTime = time
                } else {
                    ratingAcc[passer] -= 0.03
                    ratingAcc[bestTake] += 0.1
                }
            }
            giveBall(bestTake)
            return
        }
        if (state == BallState.PASS && ballSpeed < 1.5) state = BallState.LOOSE
    }

    // ---------- Decyzje zawodnika z piłką ----------

    private fun decide(o: Int) {
        val t = team(o)
        val rx = relX(t, x[o])
        val ry = relY(t, y[o])
        val dec = attr(Attr.DECISIONS, o)
        val noise = 1.3 - dec / 20.0
        val pressure = nearestOpponentDist(o)

        // Bramkarz rozgrywa zawsze podaniem.
        val isGk = o == gk(t)

        // 1. Strzał
        val distGoal = hypot(goalX(t) - x[o], W / 2 - y[o])
        var shotScore = -9.0
        var xg = 0.0
        if (!isGk && distGoal < 35) {
            xg = xgModel(o)
            shotScore = xg * 12.0 + (if (distGoal < 12) 0.4 else 0.0) + rng.nextDouble(-0.4, 0.4) * noise + 0.15
        }

        // 2. Podania
        var bestPass = -1
        var bestPassScore = -9.0
        var bestLx = 0.0
        var bestLy = 0.0
        for (k in t * 11 until t * 11 + 11) {
            if (k == o) continue
            if (k == gk(t) && rx > 0.3) continue
            val lx = x[k] + vx[k] * 0.7
            val ly = y[k] + vy[k] * 0.7
            if (lx < 0 || lx > L || ly < 0 || ly > W) continue
            val d = hypot(lx - x[o], ly - y[o])
            if (d < 4 || d > 50) continue
            val lofted = d > 28
            val progress = (relX(t, lx) - rx) * L
            var open = Double.MAX_VALUE
            var space = Double.MAX_VALUE
            val opp = 1 - t
            for (j in opp * 11 until opp * 11 + 11) {
                if (!lofted) open = min(open, distToSegment(x[j], y[j], x[o], y[o], lx, ly))
                space = min(space, hypot(x[j] - lx, y[j] - ly))
            }
            if (lofted) open = space * 0.8
            // Przy rzucie od bramki rywale ustawiają pressing; krótko tylko do zawodnika z dużą ilością miejsca.
            if (isGk && (goalKickPending || pressure < 8.0) && !lofted && space < 9.0) continue
            var score = 0.05 * progress + 0.30 * min(open, 5.0) + 0.14 * min(space, 8.0) - 0.012 * d
            if (open < 1.5) score -= 1.6
            if (lofted) score -= 0.4 - attr(Attr.PASSING, o) * 0.01
            val inBox = relX(t, lx) > 0.84 && abs(relY(t, ly) - 0.5) < 0.3
            if (inBox) score += 0.35 + attr(Attr.VISION, o) * 0.015
            score += rng.nextDouble(-0.5, 0.5) * noise
            if (score > bestPassScore) { bestPassScore = score; bestPass = k; bestLx = lx; bestLy = ly }
        }

        // 3. Prowadzenie piłki
        var spaceAhead = 12.0
        val opp = 1 - t
        for (j in opp * 11 until opp * 11 + 11) {
            val ahead = (x[j] - x[o]) * dir(t)
            if (ahead > 0 && ahead < 12 && abs(y[j] - y[o]) < 6) spaceAhead = min(spaceAhead, hypot(x[j] - x[o], y[j] - y[o]))
        }
        var dribbleScore = if (isGk) -9.0 else
            0.11 * spaceAhead + 0.035 * attr(Attr.TECHNIQUE, o) + 0.012 * attr(Attr.AGILITY, o) - 0.9 + rng.nextDouble(-0.4, 0.4) * noise
        if (pressure < 1.5) dribbleScore -= 0.5
        // Bez presji zawodnik częściej prowadzi piłkę, zamiast od razu podawać (mniej podań na mecz).
        if (pressure > 6.0 && rx < 0.8) dribbleScore += 0.5

        // 4. Dośrodkowanie
        var crossScore = -9.0
        if (!isGk && rx > 0.76 && (ry < 0.22 || ry > 0.78)) {
            crossScore = 0.9 + attr(Attr.CROSSING, o) * 0.04 + rng.nextDouble(-0.4, 0.4) * noise
        }

        // 5. Wybicie pod presją we własnym polu karnym
        var clearScore = -9.0
        if (rx < 0.2 && pressure < 2.0) clearScore = 1.2 + rng.nextDouble(-0.3, 0.3)

        if (isGk) goalKickPending = false
        val best = maxOf(shotScore, bestPassScore, dribbleScore, crossScore, clearScore)
        when (best) {
            shotScore -> shoot(o, xg, freeKick = false)
            crossScore -> launchCross(o, isSetPiece = false)
            clearScore -> clearance(o)
            dribbleScore -> {
                val sideStep = if (ry < 0.5) 1.0 else -1.0
                dribbleX = x[o] + dir(t) * 6.0
                dribbleY = (y[o] + sideStep * dir(t) * rng.nextDouble(-2.0, 3.0)).coerceIn(1.0, W - 1.0)
                decisionTimer = 0.7 + rng.nextDouble() * 0.8
            }
            else -> if (bestPass >= 0) pass(o, bestPass, bestLx, bestLy) else {
                dribbleX = x[o] + dir(t) * 3.0; dribbleY = y[o]; decisionTimer = 0.5
            }
        }
    }

    private fun pass(o: Int, k: Int, lx: Double, ly: Double) {
        val t = team(o)
        stats[t].passes++
        val d = hypot(lx - x[o], ly - y[o])
        val lofted = d > 28
        val pressure = if (nearestOpponentDist(o) < 2.0) 1.0 else 0.0
        val skill = attr(Attr.PASSING, o)
        val angSd = (0.07 - skill * 0.003).coerceAtLeast(0.01) * (1 + 0.6 * pressure) + (if (lofted) 0.02 else 0.0)
        val ang = atan2(ly - y[o], lx - x[o]) + gaussian() * angSd
        val dist = d * (1 + gaussian() * (0.08 - skill * 0.003).coerceAtLeast(0.02))
        owner = -1
        passer = o
        receiver = k
        lastTouch = o
        state = BallState.PASS
        crossX = x[o] + cos(ang) * dist
        crossY = y[o] + sin(ang) * dist
        bx = x[o]; by = y[o]; bz = 0.0
        if (lofted) {
            val hs = 17.0 + d * 0.08
            val ft = dist / hs
            bvx = cos(ang) * hs; bvy = sin(ang) * hs; bvz = 9.81 * ft / 2
        } else {
            val speed = min(9.0 + dist * 0.45, 24.0)
            bvx = cos(ang) * speed; bvy = sin(ang) * speed; bvz = 0.0
        }
    }

    private fun clearance(o: Int) {
        val t = team(o)
        lastTouch = o
        owner = -1
        state = BallState.LOOSE
        val ang = atan2(rng.nextDouble(-15.0, 15.0), dir(t) * 30.0)
        bx = x[o]; by = y[o]; bz = 0.0
        bvx = cos(ang) * 22.0; bvy = sin(ang) * 22.0; bvz = 7.0
    }

    private fun launchCross(o: Int, isSetPiece: Boolean) {
        val t = team(o)
        stats[t].passes++
        passer = o
        lastTouch = o
        owner = -1
        state = BallState.CROSS
        val skill = if (isSetPiece) (attr(Attr.SET_PIECES, o) + attr(Attr.CROSSING, o)) / 2 else attr(Attr.CROSSING, o)
        val err = (2.8 - skill * 0.1).coerceAtLeast(0.8)
        crossX = goalX(t) - dir(t) * (7.0 + rng.nextDouble(0.0, 6.0)) + gaussian() * err
        crossY = W / 2 + rng.nextDouble(-7.0, 7.0) + gaussian() * err
        bx = x[o]; by = y[o]; bz = 0.0
        val d = hypot(crossX - bx, crossY - by)
        val hs = 18.0
        val ft = d / hs
        bvx = (crossX - bx) / ft; bvy = (crossY - by) / ft; bvz = 9.81 * ft / 2 + 0.6
        flightEnd = time + deadTime + ft
    }

    private fun resolveCross() {
        val att = team(passer)
        val def = 1 - att
        var bestA = -1; var scoreA = -1.0
        var bestD = -1; var scoreD = -1.0
        for (i in 0 until n) {
            val d = hypot(x[i] - crossX, y[i] - crossY)
            if (d > 3.5) continue
            val reachPenalty = d * 1.5
            val isKeeper = i == gk(def)
            val s = if (isKeeper) attr(Attr.AERIAL, i) * 1.25 - reachPenalty + 2.0
            else attr(Attr.HEADING, i) + 0.5 * attr(Attr.STRENGTH, i) + 0.3 * attr(Attr.POSITIONING, i) - reachPenalty
            if (team(i) == att && s > scoreA) { scoreA = s; bestA = i }
            if (team(i) == def && s > scoreD) { scoreD = s; bestD = i }
        }
        bx = crossX; by = crossY; bz = 0.0; bvz = 0.0
        if (bestA < 0 && bestD < 0) { looseBall(bx, by, 2.0); return }
        val attWins = bestD < 0 || (bestA >= 0 && rng.nextDouble() < sig((scoreA - scoreD) * 0.22 - 0.5))
        if (attWins && bestA >= 0) {
            x[bestA] = crossX; y[bestA] = crossY
            owner = bestA
            lastTouch = bestA
            lastPasser = passer; lastPassTime = time
            stats[att].passesCompleted++
            val xg = xgModel(bestA) * 0.55
            shoot(bestA, xg, freeKick = false, header = true)
        } else if (bestD >= 0) {
            ratingAcc[bestD] += 0.1
            if (bestD == gk(def)) giveBall(bestD) else {
                lastTouch = bestD
                clearance(bestD)
            }
        }
    }

    // ---------- Strzały ----------

    /** Model xG: odległość i kąt widzenia bramki, kara za presję. */
    private fun xgModel(o: Int): Double {
        val t = team(o)
        val gx = goalX(t)
        val d = hypot(gx - x[o], W / 2 - y[o]).coerceAtLeast(1.0)
        val a1 = atan2(GOAL_TOP - y[o], abs(gx - x[o]).coerceAtLeast(0.1))
        val a2 = atan2(GOAL_BOTTOM - y[o], abs(gx - x[o]).coerceAtLeast(0.1))
        val angle = abs(a1 - a2)
        var xg = sig(-0.45 - 0.15 * d + 1.0 * angle)
        if (nearestOpponentDist(o) < 2.0) xg *= 0.7
        return xg.coerceIn(0.005, 0.95)
    }

    private fun shoot(o: Int, xg: Double, freeKick: Boolean, header: Boolean = false) {
        val t = team(o)
        val st = stats[t]
        st.shots++
        st.xg += xg
        shooter = o
        lastTouch = o
        val opp = 1 - t
        // Blok przez obrońcę na linii strzału
        if (!freeKick && !header) {
            val gx = goalX(t)
            var blockers = 0
            for (j in opp * 11 + 1 until opp * 11 + 11) {
                if (distToSegment(x[j], y[j], x[o], y[o], gx, W / 2) < 1.0 && (x[j] - x[o]) * dir(t) > 0) blockers++
            }
            if (blockers > 0 && rng.nextDouble() < 0.18 * blockers) {
                emit(EventType.BLOCK, t, people[o].shortName, "Strzał ${people[o].shortName} zablokowany.")
                looseBall(x[o] + dir(t) * 2, y[o], 6.0)
                return
            }
        }
        val fin = if (header) attr(Attr.HEADING, o) else attr(Attr.FINISHING, o)
        val keeper = gk(opp)
        val pGoal = (xg * (1 + (fin - 10) * 0.035 + (attr(Attr.COMPOSURE, o) - 10) * 0.01 - (attr(Attr.REFLEXES, keeper) - 10) * 0.035))
            .coerceIn(0.003, 0.92)
        val pOnTarget = max(pGoal + 0.08, 0.30 + fin * 0.012 + xg * 0.4).coerceAtMost(0.9)
        val r = rng.nextDouble()
        shotOutcome = when {
            r < pGoal -> EventType.GOAL
            r < pOnTarget -> EventType.SAVE
            else -> EventType.MISS
        }
        if (shotOutcome != EventType.MISS) st.shotsOnTarget++
        // Lot piłki do bramki (dla widoku 2D)
        val targetY = when (shotOutcome) {
            EventType.MISS -> if (rng.nextBoolean()) GOAL_TOP + rng.nextDouble(0.5, 4.0) else GOAL_BOTTOM - rng.nextDouble(0.5, 4.0)
            else -> rng.nextDouble(GOAL_BOTTOM + 0.3, GOAL_TOP - 0.3)
        }
        val gx = goalX(t)
        val d = hypot(gx - x[o], targetY - y[o])
        val speed = 24.0
        owner = -1
        state = BallState.SHOT
        bx = x[o]; by = y[o]; bz = 0.3
        bvx = (gx - x[o]) / d * speed; bvy = (targetY - y[o]) / d * speed; bvz = 1.0
        flightEnd = time + deadTime + d / speed
    }

    private fun updateShot(dt: Double) {
        bx += bvx * dt; by += bvy * dt
        bz = max(0.0, bz + bvz * dt); bvz -= 9.81 * dt * 0.3
        if (time < flightEnd) return
        val t = team(shooter)
        val opp = 1 - t
        val name = people[shooter].shortName
        when (shotOutcome) {
            EventType.GOAL -> {
                stats[t].goals++
                goals[shooter]++
                ratingAcc[shooter] += 1.1
                ratingAcc[gk(opp)] -= 0.35
                val assist = if (lastPasser >= 0 && team(lastPasser) == t && lastPasser != shooter && time - lastPassTime < 10) lastPasser else -1
                if (assist >= 0) { assists[assist]++; ratingAcc[assist] += 0.6 }
                val assistText = if (assist >= 0) " Asysta: ${people[assist].shortName}." else ""
                emit(EventType.GOAL, t, name, "GOL! $name (${sheets[t].name}).$assistText ${stats[0].goals}:${stats[1].goals}")
                lastPasser = -1
                kickoff(opp)
                deadTime = 35.0 + rng.nextDouble(25.0)
            }
            EventType.SAVE -> {
                ratingAcc[gk(opp)] += 0.15
                ratingAcc[shooter] += 0.1
                emit(EventType.SAVE, t, name, "$name strzela, broni ${people[gk(opp)].shortName}.")
                if (rng.nextDouble() < 0.3) corner(t, if (by < W / 2) 0.5 else W - 0.5) else goalKick(opp)
            }
            else -> {
                ratingAcc[shooter] -= 0.1
                emit(EventType.MISS, t, name, "$name strzela obok bramki.")
                goalKick(opp)
            }
        }
    }

    private fun gaussian(): Double {
        val u1 = rng.nextDouble().coerceAtLeast(1e-12)
        val u2 = rng.nextDouble()
        return sqrt(-2.0 * kotlin.math.ln(u1)) * cos(2 * Math.PI * u2)
    }

    private fun ratings(): List<PlayerRating> = (0 until n).map { i ->
        val p = people[i]
        PlayerRating(p.id, p.shortName, team(i), (6.0 + 4.0 * kotlin.math.tanh((ratingAcc[i] - 0.8) / 4.0)).coerceIn(3.0, 10.0), goals[i], assists[i])
    }

    companion object {
        const val L = 105.0
        const val W = 68.0
        const val DT = 0.1
        const val GOAL_BOTTOM = 30.34
        const val GOAL_TOP = 37.66
    }
}
