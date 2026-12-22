package efm.season

import efm.model.Attr
import efm.model.Club
import efm.model.Hidden
import efm.model.Intensity
import efm.model.Line
import efm.model.Player
import efm.model.Position
import efm.model.PositionRating
import efm.model.TrainingArea
import efm.model.TrainingPlan
import efm.sim.Injuries
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

/**
 * Tygodniowy rozwój i regres zawodników (GDD: Trening i rozwój).
 *
 * Każdy atrybut ma ułamkowy pasek postępu, jak w Sokkerze. Przyrost z tygodnia to:
 * BASE × udział treningu × intensywność × wiek × minuty × trener × ośrodek × osobowość × luka do PA × koszt punktu.
 * Pasek ≥ 1 daje „skok” +1, pasek ≤ −1 daje −1; po skoku przeliczane jest CA.
 */
object Development {
    /** Skalibrowane w harness: talent 17 l. z PA o 60 wyżej dochodzi do ok. 90% luki w wieku 25–27 lat. */
    var BASE = 0.026

    private const val GENERAL_SHARE = 0.30
    private const val LINE_SHARE = 0.40
    private const val SPECIAL_SHARE = 1.00

    /** Mnożnik wieku dla atrybutów technicznych i fizycznych (mentalne: krzywa przesunięta o 4 lata). */
    fun ageFactor(age: Double): Double = when {
        age <= 16 -> 1.7
        age <= 17 -> 1.6
        age <= 20 -> 1.6 - (age - 17) * 0.1
        age <= 23 -> 1.3 - (age - 20) * 0.1
        age <= 26 -> 1.0 - (age - 23) * 0.1
        age <= 30 -> 0.7 - (age - 26) * 0.1
        age <= 33 -> 0.3 - (age - 30) * 0.05
        else -> 0.1
    }

    fun isMental(a: Attr) = a == Attr.VISION || a == Attr.POSITIONING || a == Attr.DECISIONS ||
        a == Attr.WORK_RATE || a == Attr.COMPOSURE || a == Attr.LEADERSHIP

    private fun isPhysical(a: Attr) = a == Attr.PACE || a == Attr.STAMINA || a == Attr.STRENGTH || a == Attr.AGILITY

    private fun isGoalkeeping(a: Attr) = a == Attr.REFLEXES || a == Attr.AERIAL || a == Attr.DISTRIBUTION

    /** Obszar treningu, który asystent przydziela formacji, gdy gracz nie ustawił planu. */
    fun defaultArea(line: Line): TrainingArea = when (line) {
        Line.GK -> TrainingArea.GOALKEEPING
        Line.DEF -> TrainingArea.DEFENCE
        Line.MID -> TrainingArea.PASSING
        Line.ATT -> TrainingArea.ATTACK
    }

    /**
     * Asystent układa grupę specjalną: 10 zawodników z największą luką do potencjału, ćwiczących
     * obszar najsłabszego ważnego dla pozycji atrybutu (GDD: domyślny plan AI).
     */
    fun assistantPlan(plan: TrainingPlan, squad: List<Player>) {
        plan.specialGroup.clear()
        val picks = squad.filter { !it.retired && it.age <= 27 }
            .sortedByDescending { (it.pa - it.ca) * ageFactor(it.age.toDouble()) }
            .take(TrainingPlan.SPECIAL_GROUP_SIZE)
        for (p in picks) plan.specialGroup[p.id] = weakestArea(p)
    }

    fun weakestArea(p: Player): TrainingArea {
        val weights = PositionRating.weightsFor(p.mainPosition)
        val weakest = weights.entries.minBy { (a, w) -> p[a] - w * 2 }.key
        return TrainingArea.entries.filter { it != TrainingArea.GOALKEEPING || p.mainPosition == Position.GK }
            .maxBy { it.weights[weakest] ?: 0.0 }
    }

    /**
     * Jeden tydzień treningu zawodnika. [minutes] to minuty w meczach tego tygodnia
     * (juniorzy U19 dostają umowne 70, bo grają w rozgrywkach młodzieżowych).
     * Zwraca dni kontuzji treningowej (0 = brak).
     */
    fun week(p: Player, club: Club?, minutes: Int, rng: Random, coachSkills: IntArray? = null, youthCoach: Int? = null, campFacility: Int? = null): Int {
        if (p.retired) return 0
        val plan = club?.trainingPlan
        val intensity = plan?.intensity ?: Intensity.NORMAL
        val injured = p.injuryDays > 0
        val special = plan?.specialGroup?.get(p.id)
        val lineArea = plan?.lineFocus?.get(p.mainPosition.line) ?: defaultArea(p.mainPosition.line)

        val minutesFactor = 0.4 + 0.6 * min(100, minutes) / 100.0
        // Trener obszaru, który zawodnik ćwiczy (GDD: wzór z Sokkera); juniorów U19 prowadzi trener juniorów.
        val trainedArea = special ?: lineArea
        val coachSkill = when {
            p.isYouth && youthCoach != null -> youthCoach
            coachSkills != null -> coachSkills[trainedArea.ordinal]
            else -> club?.coaching ?: 6
        }
        val coach = 0.8 + 0.02 * coachSkill
        val facility = 0.85 + 0.3 * (maxOf(club?.trainingFacilities ?: 2, campFacility ?: 0) - 1) / 9.0
        val personality = 0.8 + 0.4 * ((p[Hidden.PROFESSIONALISM] + p[Hidden.AMBITION]) / 2.0 - 1) / 19.0
        val gap = (p.pa - p.ca).coerceAtLeast(0)
        val gapFactor = (gap / 30.0).pow(0.6)
        // Kontuzjowany trenuje tylko indywidualnie: 30% efektu.
        val common = BASE * intensity.gain * minutesFactor * coach * facility * personality * gapFactor *
            (if (injured) 0.3 else 1.0) * (0.75 + 0.5 * rng.nextDouble())

        val weights = PositionRating.weightsFor(p.mainPosition)
        val maxW = weights.values.max()
        val isGk = p.mainPosition == Position.GK
        val age = p.age.toDouble()
        val pro = p[Hidden.PROFESSIONALISM]
        val delay = when { pro >= 17 -> 1.5; pro >= 13 -> 0.5; else -> 0.0 }
        // Bramkarze starzeją się wolniej (GDD): efektywny wiek niższy o 3 lata.
        val effAge = age - delay - (if (isGk) 3.0 else 0.0)

        var changed = false
        for (a in Attr.entries) {
            val i = a.ordinal
            if (!isGk && isGoalkeeping(a)) continue
            // Udział treningu: ogólny tylko dla atrybutów ważnych na pozycji, plus obszar formacji lub grupy specjalnej.
            var share = GENERAL_SHARE * ((weights[a] ?: 0.0) / maxW)
            val area = special ?: lineArea
            share += (area.weights[a] ?: 0.0) * (if (special != null) SPECIAL_SHARE else LINE_SHARE)

            val ageF = ageFactor(if (isMental(a)) age - 4 else age)
            val cost = 1.075.pow(-(p.attrs[i] - 10).toDouble())
            var delta = if (gap > 0 && p.attrs[i] < 20) common * share * ageF * cost else 0.0

            // Regres z wiekiem: najpierw szybkość, potem pozostałe cechy fizyczne, na końcu technika.
            delta -= when {
                a == Attr.PACE && effAge > 28 -> min(0.06, 0.014 * (effAge - 28))
                isPhysical(a) && effAge > 30 -> min(0.06, 0.012 * (effAge - 30))
                isGoalkeeping(a) && effAge > 31 -> min(0.05, 0.008 * (effAge - 31))
                !isMental(a) && effAge > 32 -> min(0.04, 0.006 * (effAge - 31))
                isMental(a) && effAge > 35 -> 0.004 * (effAge - 35)
                else -> 0.0
            }
            if (delta == 0.0) continue
            p.progress[i] += delta
            if (p.progress[i] >= 1.0) {
                if (p.attrs[i] < 20) { p.attrs[i]++; changed = true }
                p.progress[i] -= 1.0
            } else if (p.progress[i] <= -1.0) {
                if (p.attrs[i] > 1) { p.attrs[i]--; changed = true }
                p.progress[i] += 1.0
            }
        }
        if (changed) {
            p.ca = PositionRating.currentAbility(p.attrs, p.mainPosition)
            p.pa = max(p.pa, p.ca)
            p.peakCa = max(p.peakCa, p.ca)
        }

        // Uraz na treningu: bazowo ok. 1 na 300 tygodni, rośnie z intensywnością i zmęczeniem.
        if (!injured) {
            val risk = 0.0033 * intensity.injuryRisk * (0.5 + p[Hidden.INJURY_PRONENESS] / 20.0) *
                (if (p.condition < 0.7) 1.5 else 1.0)
            if (rng.nextDouble() < risk) return Injuries.trainingDays(rng, p[Hidden.INJURY_PRONENESS])
        }
        return 0
    }

    /** Forma 1–10: zbliża się do ocen z ostatnich meczów; bez gry powoli spada w stronę 5. */
    fun updateForm(p: Player, rating: Double?, rng: Random) {
        val swing = (21 - p[Hidden.CONSISTENCY]) / 20.0
        val target = if (rating != null) (rating - 6.5) * 2.5 + 6.0 else 5.0
        val noisy = target + (rng.nextDouble() - 0.5) * 2.0 * swing
        p.form = (p.form * 0.6 + noisy * 0.4).let { kotlin.math.round(it).toInt() }.coerceIn(1, 10)
    }
}
