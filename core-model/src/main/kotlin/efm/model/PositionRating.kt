package efm.model

/**
 * Wagi atrybutów dla pozycji. Służą do oceny zawodnika na pozycji i do liczenia CA:
 * ten sam atrybut "kosztuje" różnie zależnie od pozycji (GDD: CA, PA i mgła wojny).
 */
object PositionRating {
    private val weights: Map<Position, Map<Attr, Double>> = mapOf(
        Position.GK to mapOf(
            Attr.REFLEXES to 3.0, Attr.AERIAL to 2.0, Attr.POSITIONING to 1.5, Attr.DISTRIBUTION to 1.0,
            Attr.DECISIONS to 1.0, Attr.COMPOSURE to 1.0, Attr.AGILITY to 1.0,
        ),
        Position.CB to mapOf(
            Attr.TACKLING to 3.0, Attr.POSITIONING to 2.5, Attr.HEADING to 2.0, Attr.STRENGTH to 1.5,
            Attr.PACE to 1.0, Attr.DECISIONS to 1.0, Attr.COMPOSURE to 1.0, Attr.PASSING to 0.5,
        ),
        Position.RB to fullBack(),
        Position.LB to fullBack(),
        Position.DM to mapOf(
            Attr.TACKLING to 2.5, Attr.POSITIONING to 2.0, Attr.PASSING to 1.5, Attr.DECISIONS to 1.5,
            Attr.WORK_RATE to 1.5, Attr.STRENGTH to 1.0, Attr.STAMINA to 1.0, Attr.VISION to 0.5,
        ),
        Position.CM to mapOf(
            Attr.PASSING to 2.5, Attr.VISION to 2.0, Attr.DECISIONS to 1.5, Attr.TECHNIQUE to 1.5,
            Attr.STAMINA to 1.5, Attr.WORK_RATE to 1.0, Attr.TACKLING to 1.0, Attr.COMPOSURE to 1.0,
        ),
        Position.AMC to mapOf(
            Attr.VISION to 2.5, Attr.PASSING to 2.0, Attr.TECHNIQUE to 2.0, Attr.DECISIONS to 1.5,
            Attr.FINISHING to 1.5, Attr.COMPOSURE to 1.0, Attr.AGILITY to 1.0,
        ),
        Position.RW to winger(),
        Position.LW to winger(),
        Position.ST to mapOf(
            Attr.FINISHING to 3.0, Attr.COMPOSURE to 1.5, Attr.POSITIONING to 1.5, Attr.HEADING to 1.5,
            Attr.PACE to 1.5, Attr.TECHNIQUE to 1.0, Attr.STRENGTH to 1.0,
        ),
    )

    private fun fullBack() = mapOf(
        Attr.TACKLING to 2.0, Attr.PACE to 2.0, Attr.POSITIONING to 1.5, Attr.CROSSING to 1.5,
        Attr.STAMINA to 1.5, Attr.WORK_RATE to 1.0, Attr.PASSING to 1.0, Attr.AGILITY to 0.5,
    )

    private fun winger() = mapOf(
        Attr.PACE to 2.5, Attr.TECHNIQUE to 2.0, Attr.CROSSING to 2.0, Attr.AGILITY to 1.5,
        Attr.FINISHING to 1.0, Attr.PASSING to 1.0, Attr.STAMINA to 1.0,
    )

    fun weightsFor(p: Position): Map<Attr, Double> = weights.getValue(p)

    /** Ocena 1–20 na pozycji, bez uwzględnienia znajomości pozycji. */
    fun rawRating(attrs: IntArray, p: Position): Double {
        val w = weightsFor(p)
        var sum = 0.0
        var total = 0.0
        for ((a, wt) in w) {
            sum += attrs[a.ordinal] * wt
            total += wt
        }
        return sum / total
    }

    /** Ocena 1–20 na pozycji z karą za słabą znajomość pozycji. */
    fun rating(player: Player, p: Position): Double {
        val fam = player.familiarity(p)
        val penalty = 0.55 + 0.45 * (fam / 20.0)
        return rawRating(player.attrs, p) * penalty
    }

    /** CA w skali 1–200 liczone z atrybutów dla głównej pozycji. */
    fun currentAbility(attrs: IntArray, main: Position): Int =
        (rawRating(attrs, main) * 10.0).toInt().coerceIn(1, 200)
}
