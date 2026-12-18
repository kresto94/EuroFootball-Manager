package efm.model

/** Obszary treningu (GDD: Trzy warstwy treningu) z wagami rozwijanych atrybutów. */
enum class TrainingArea(val label: String, val weights: Map<Attr, Double>) {
    ATTACK("Atak", mapOf(Attr.FINISHING to 1.0, Attr.COMPOSURE to 0.6, Attr.HEADING to 0.3)),
    PLAYMAKING("Rozegranie", mapOf(Attr.VISION to 1.0, Attr.DECISIONS to 0.7, Attr.PASSING to 0.4)),
    PASSING("Podania i technika", mapOf(Attr.PASSING to 1.0, Attr.TECHNIQUE to 1.0, Attr.CROSSING to 0.5)),
    DEFENCE("Obrona", mapOf(Attr.TACKLING to 1.0, Attr.POSITIONING to 0.8, Attr.HEADING to 0.3)),
    AERIAL("Gra w powietrzu", mapOf(Attr.HEADING to 1.0, Attr.STRENGTH to 0.4, Attr.SET_PIECES to 0.3)),
    PACE("Szybkość", mapOf(Attr.PACE to 1.0, Attr.AGILITY to 0.8)),
    FITNESS("Wytrzymałość i siła", mapOf(Attr.STAMINA to 1.0, Attr.STRENGTH to 0.8)),
    MENTAL("Mentalność", mapOf(Attr.DECISIONS to 0.6, Attr.COMPOSURE to 0.6, Attr.WORK_RATE to 0.6, Attr.LEADERSHIP to 0.4, Attr.POSITIONING to 0.3)),
    GOALKEEPING("Bramkarz", mapOf(Attr.REFLEXES to 1.0, Attr.AERIAL to 0.8, Attr.DISTRIBUTION to 0.6, Attr.POSITIONING to 0.3)),
}

/** Intensywność: wysoka daje +15% przyrostu i więcej kontuzji (GDD: Obciążenie i ryzyko). */
enum class Intensity(val label: String, val gain: Double, val injuryRisk: Double) {
    LOW("niska", 0.85, 0.5),
    NORMAL("normalna", 1.0, 1.0),
    HIGH("wysoka", 1.15, 1.8),
}

/**
 * Plan treningu klubu: grupa specjalna (do 10 zawodników, 100% efektu), trening formacji (40%)
 * i intensywność. Gdy [assistant] = true, plan układa asystent co tydzień.
 */
class TrainingPlan {
    val specialGroup: MutableMap<Int, TrainingArea> = linkedMapOf()
    val lineFocus: MutableMap<Line, TrainingArea> = mutableMapOf(
        Line.GK to TrainingArea.GOALKEEPING,
        Line.DEF to TrainingArea.DEFENCE,
        Line.MID to TrainingArea.PASSING,
        Line.ATT to TrainingArea.ATTACK,
    )
    var intensity: Intensity = Intensity.NORMAL
    var assistant: Boolean = true

    companion object {
        const val SPECIAL_GROUP_SIZE = 10
    }
}
