package efm.gen

import efm.model.Attr
import efm.model.Habit
import efm.model.Hidden
import efm.model.Player
import efm.model.Position
import efm.model.PositionRating
import kotlin.math.roundToInt
import kotlin.random.Random

/** Tworzy losowych zawodników. Każda nowa gra ma innych (GDD: Losowy świat). */
class PlayerGenerator(private val rng: Random, private val names: NameData) {
    /** Numer kolejnego zawodnika; w trakcie gry ustawiany na wielkość listy zawodników świata. */
    var nextId = 0
    private val usedNames = HashSet<String>()

    fun gaussian(): Double {
        // Box–Muller
        val u1 = rng.nextDouble().coerceAtLeast(1e-12)
        val u2 = rng.nextDouble()
        return kotlin.math.sqrt(-2.0 * kotlin.math.ln(u1)) * kotlin.math.cos(2 * Math.PI * u2)
    }

    fun create(
        position: Position,
        targetCa: Double,
        age: Int,
        nationality: String,
        clubId: Int,
        isYouth: Boolean,
        /** Potencjał ustalony z góry (junior z akademii); null = losowy według wieku. */
        fixedPa: Int? = null,
    ): Player {
        val (first, last) = pickName(nationality)
        val attrs = generateAttributes(position, targetCa / 10.0)
        val ca = PositionRating.currentAbility(attrs, position)
        // Zapas potencjału rośnie z poziomem: utalentowany 19-latek z IV ligi zwykle już gra wyżej. Przy zapasie
        // niezależnym od poziomu w 7-letnim przebiegu niższe ligi polskie rosły o 6 pkt, a czołowe ligi traciły 5.
        val pa = (fixedPa ?: (ca + (headroom(age) * (ca / 100.0).coerceIn(0.5, 1.3)).roundToInt())).coerceIn(ca, 200)
        val hidden = IntArray(Hidden.entries.size) { (11 + gaussian() * 3.5).roundToInt().coerceIn(1, 20) }
        return Player(
            id = nextId++,
            firstName = first,
            lastName = last,
            nationality = nationality,
            age = age,
            attrs = attrs,
            hidden = hidden,
            mainPosition = position,
            positionFamiliarity = familiarity(position),
            ca = ca,
            pa = pa,
            clubId = clubId,
            isYouth = isYouth,
            form = (6 + gaussian() * 1.5).roundToInt().coerceIn(1, 10),
        ).also { it.habits = randomHabits(it) }
    }

    /**
     * Nawyki z osobnego ziarna (id zawodnika), żeby nie zmieniać reszty losowania: ok. 35% zawodników ma jeden
     * nawyk typowy dla pozycji, ok. 10% dwa; częściej starsi (nawyk to coś wyuczonego).
     */
    private fun randomHabits(p: Player): Int {
        val r = kotlin.random.Random(p.id * 2_654_435_761L + 17)
        val pool = Habit.typicalFor(p.mainPosition).shuffled(r)
        if (pool.isEmpty()) return 0
        val ageBonus = ((p.age - 18).coerceIn(0, 12)) * 0.02
        val count = when {
            r.nextDouble() < 0.10 + ageBonus * 0.5 -> 2
            r.nextDouble() < 0.28 + ageBonus -> 1
            else -> 0
        }
        return pool.take(count).fold(0) { m, h -> m or h.bit }
    }

    fun pickName(nationality: String): Pair<String, String> {
        val pool = names.poolFor(nationality)
        repeat(50) {
            val f = pool.first.random(rng)
            val l = pool.last.random(rng)
            val full = "$f $l"
            if (full !in names.blocked && usedNames.add(full)) return f to l
        }
        // Pula wyczerpana: dopuszczamy powtórki, ale nigdy zablokowanych kombinacji.
        while (true) {
            val f = pool.first.random(rng)
            val l = pool.last.random(rng)
            if ("$f $l" !in names.blocked) return f to l
        }
    }

    private fun generateAttributes(position: Position, rating: Double): IntArray {
        val weights = PositionRating.weightsFor(position)
        val isGk = position == Position.GK
        return IntArray(Attr.entries.size) { i ->
            val a = Attr.entries[i]
            val w = weights[a]
            val value = when {
                w != null -> rating + gaussian() * 2.0 + (w - 1.5) * 0.6
                a == Attr.REFLEXES || a == Attr.AERIAL || a == Attr.DISTRIBUTION ->
                    1.0 + rng.nextDouble() * 3.0
                isGk -> when (a) {
                    Attr.PASSING, Attr.TECHNIQUE, Attr.FINISHING, Attr.CROSSING,
                    Attr.TACKLING, Attr.HEADING, Attr.SET_PIECES -> rating * 0.35 + gaussian() * 1.5
                    else -> rating * 0.75 + gaussian() * 2.0
                }
                else -> rating * groupFactor(a) + gaussian() * 2.5
            }
            value.roundToInt().coerceIn(1, 20)
        }
    }

    private fun groupFactor(a: Attr): Double = when (a) {
        Attr.PASSING, Attr.TECHNIQUE -> 0.8
        Attr.FINISHING, Attr.CROSSING, Attr.TACKLING, Attr.HEADING, Attr.SET_PIECES -> 0.55
        Attr.VISION, Attr.POSITIONING, Attr.DECISIONS, Attr.WORK_RATE, Attr.COMPOSURE, Attr.LEADERSHIP -> 0.75
        else -> 0.85
    }

    private fun headroom(age: Int): Int = when {
        age <= 19 -> 15 + rng.nextInt(36)
        age <= 23 -> 3 + rng.nextInt(23)
        age <= 27 -> rng.nextInt(8)
        else -> rng.nextInt(4)
    }

    private fun familiarity(main: Position): IntArray {
        val f = IntArray(Position.entries.size) { 2 }
        if (main == Position.GK) {
            f.fill(0)
            f[Position.GK.ordinal] = 20
            return f
        }
        f[Position.GK.ordinal] = 0
        val related: Map<Position, Int> = when (main) {
            Position.CB -> mapOf(Position.DM to 12, Position.RB to 8, Position.LB to 8)
            Position.RB -> mapOf(Position.RW to 12, Position.LB to 10, Position.CB to 8)
            Position.LB -> mapOf(Position.LW to 12, Position.RB to 10, Position.CB to 8)
            Position.DM -> mapOf(Position.CM to 15, Position.CB to 12)
            Position.CM -> mapOf(Position.DM to 15, Position.AMC to 13)
            Position.AMC -> mapOf(Position.CM to 13, Position.ST to 10, Position.RW to 10, Position.LW to 10)
            Position.RW -> mapOf(Position.LW to 12, Position.AMC to 10, Position.RB to 8, Position.ST to 8)
            Position.LW -> mapOf(Position.RW to 12, Position.AMC to 10, Position.LB to 8, Position.ST to 8)
            Position.ST -> mapOf(Position.AMC to 10, Position.RW to 8, Position.LW to 8)
            Position.GK -> emptyMap()
        }
        for ((p, v) in related) f[p.ordinal] = (v + rng.nextInt(-2, 4)).coerceIn(2, 19)
        f[main.ordinal] = 20
        return f
    }
}
