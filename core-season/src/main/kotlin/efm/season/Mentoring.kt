package efm.season

import efm.model.Attr
import efm.model.Habit
import efm.model.Hidden
import efm.model.Player
import efm.model.Position
import kotlin.random.Random

/** Grupa mentorska: doświadczony zawodnik i 1–4 młodszych z tego samego klubu. */
class MentorGroup(val mentorId: Int, val menteeIds: ArrayList<Int>) {
    var weeks: Int = 0
}

/**
 * Mentoring i nauka nawyków (GDD: Mentoring i nauka cech).
 *
 * Mentor (co najmniej 24 lata) przez kolejne tygodnie przenosi na młodszych (do 23 lat, co najmniej 4 lata młodszych)
 * swoje ukryte cechy: Profesjonalizm, Ambicję, Regularność i Odporność na presję. Siła wpływu rośnie z Przywództwem
 * i Profesjonalizmem mentora; słaby mentor (cechy niższe niż u podopiecznego) obniża je, tylko rzadziej. Raz na jakiś
 * czas podopieczny przejmuje też nawyk mentora.
 *
 * Nauka nawyku trwa 8–16 tygodni (dłużej u starszych i mniej profesjonalnych); na koniec trener ocenia, czy nawyk się
 * utrwalił. Oduczenie nawyku jest natychmiastowe.
 */
class MentoringSystem(private val game: Game) {
    val groups = ArrayList<MentorGroup>()

    fun groupsOf(clubId: Int): List<MentorGroup> = groups.filter { game.world.playerOrNull(it.mentorId)?.clubId == clubId }
    fun groupOf(playerId: Int): MentorGroup? = groups.firstOrNull { it.mentorId == playerId || playerId in it.menteeIds }

    fun canMentor(p: Player): Boolean = p.age >= MENTOR_AGE && !p.retired
    fun canBeMentored(p: Player, mentor: Player): Boolean =
        p.id != mentor.id && p.age <= MENTEE_AGE && mentor.age - p.age >= 4 && p.clubId == mentor.clubId && !p.retired

    /** Kandydaci na podopiecznych w klubie mentora (bez zawodników z innych grup). */
    fun candidates(mentor: Player): List<Player> {
        val club = game.world.clubs.getOrNull(mentor.clubId) ?: return emptyList()
        return game.world.squad(club).filter { canBeMentored(it, mentor) && groupOf(it.id) == null }
    }

    /** Tworzy grupę; zwraca powód odmowy albo null. */
    fun create(mentor: Player, mentees: List<Player>): String? {
        if (!canMentor(mentor)) return "Mentor musi mieć co najmniej $MENTOR_AGE lata."
        if (groupOf(mentor.id) != null) return "${mentor.shortName} jest już w grupie mentorskiej."
        if (mentees.isEmpty() || mentees.size > MAX_MENTEES) return "Grupa to mentor i od 1 do $MAX_MENTEES podopiecznych."
        mentees.firstOrNull { !canBeMentored(it, mentor) }?.let {
            return "${it.shortName}: podopieczny może mieć najwyżej $MENTEE_AGE lata, być co najmniej 4 lata młodszy od mentora i grać w tym samym klubie."
        }
        mentees.firstOrNull { groupOf(it.id) != null }?.let { return "${it.shortName} jest już w innej grupie." }
        groups += MentorGroup(mentor.id, ArrayList(mentees.map { it.id }))
        return null
    }

    fun dissolve(group: MentorGroup) { groups.remove(group) }

    fun removeMentee(group: MentorGroup, playerId: Int) {
        group.menteeIds.remove(playerId)
        if (group.menteeIds.isEmpty()) groups.remove(group)
    }

    /** Siła wpływu mentora 0,1–1,0 (Przywództwo i Profesjonalizm). */
    fun influence(mentor: Player): Double =
        ((mentor[Attr.LEADERSHIP] + mentor[Hidden.PROFESSIONALISM]) / 40.0).coerceIn(0.1, 1.0)

    // ---------- Nawyki ----------

    /** Tygodnie nauki nawyku dla zawodnika (8–16). */
    fun habitWeeks(p: Player): Int =
        (8 + (p.age - 20).coerceIn(0, 6) + (20 - p[Hidden.PROFESSIONALISM]) / 4).coerceIn(8, 16)

    /** Szansa, że nawyk się utrwali (0,3–0,95). */
    fun habitChance(p: Player): Double =
        (0.5 + p[Hidden.PROFESSIONALISM] * 0.02 - (if (p.age >= 30) 0.15 else 0.0) + (if (p.age <= 21) 0.1 else 0.0)).coerceIn(0.3, 0.95)

    fun startHabit(p: Player, h: Habit): String? {
        if (p.has(h)) return "${p.shortName} ma już ten nawyk."
        if (p.habitInTraining != null) return "${p.shortName} uczy się już nawyku: ${p.habitInTraining!!.label}."
        if (p.habitList.size >= Habit.MAX) return "Zawodnik może mieć najwyżej ${Habit.MAX} nawyki: najpierw oducz jednego."
        p.learningHabit = h.ordinal + 1
        p.habitWeeks = habitWeeks(p)
        return null
    }

    fun stopHabit(p: Player) { p.learningHabit = 0; p.habitWeeks = 0 }

    fun forgetHabit(p: Player, h: Habit) { p.habits = p.habits and h.bit.inv() }

    // ---------- Przekwalifikowanie (GDD: 3–9 miesięcy) ----------

    /** Tygodnie od obcej (0) do naturalnej (20) znajomości pozycji: 3–9 miesięcy. */
    fun retrainWeeks(p: Player, to: Position): Int {
        val sameLine = to.line == p.mainPosition.line
        var w = if (sameLine) 18.0 else 30.0
        if (p.age <= 21) w *= 0.75 else if (p.age >= 30) w *= 1.3
        w *= 1.15 - p[Hidden.PROFESSIONALISM] * 0.015
        return w.toInt().coerceIn(13, 39)
    }

    /** Ile tygodni zostało do naturalnej znajomości pozycji (szacunek). */
    fun retrainLeft(p: Player): Int = p.retrainPosition?.let { retrainLeft(p, it) } ?: 0

    /** Ile tygodni zajmie przekwalifikowanie na [to] od obecnej znajomości pozycji (część już znanej skraca czas). */
    fun retrainLeft(p: Player, to: Position): Int =
        ((20 - p.familiarity(to)) * retrainWeeks(p, to) / 20.0).toInt().coerceAtLeast(1)

    fun startRetrain(p: Player, to: Position): String? {
        if (to == Position.GK || p.mainPosition == Position.GK) return "Bramkarza nie da się przekwalifikować na gracza z pola (i odwrotnie)."
        if (p.familiarity(to) >= 20) return "${p.shortName} zna już tę pozycję."
        p.retrainTo = to.ordinal + 1
        return null
    }

    fun stopRetrain(p: Player) { p.retrainTo = 0 }

    /** Klub AI: na początku sezonu ustawia grupy mentorskie (najbardziej wpływowy weteran + najzdolniejsza młodzież). */
    fun aiSeason(rng: Random) {
        val user = game.userClubId
        groups.removeAll { g -> game.world.playerOrNull(g.mentorId)?.clubId != user }
        for (club in game.world.clubs) {
            if (club.id == user) continue
            val squad = game.world.squad(club).filter { !it.retired && it.loan == null }
            val mentors = squad.filter { canMentor(it) && it.age >= 27 && influence(it) >= 0.6 }.sortedByDescending { influence(it) }.take(2)
            val taken = HashSet<Int>()
            for (m in mentors) {
                val mentees = squad.filter { it.id !in taken && it.id != m.id && canBeMentored(it, m) }
                    .sortedByDescending { it.pa }.take(3)
                if (mentees.isEmpty()) continue
                groups += MentorGroup(m.id, ArrayList(mentees.map { it.id }))
                mentees.forEach { taken += it.id }; taken += m.id
            }
            // Jeden młody zawodnik zaczyna czasem naukę nawyku typowego dla pozycji.
            if (rng.nextDouble() < 0.3) {
                val young = squad.filter { it.age <= 23 && it.habitInTraining == null && it.habitList.size < Habit.MAX }.maxByOrNull { it.pa }
                val h = young?.let { y -> Habit.typicalFor(y.mainPosition).filter { !y.has(it) }.randomOrNull(rng) }
                if (young != null && h != null) startHabit(young, h)
            }
            aiRetrain(squad)
        }
        aiFormed = true
    }

    /**
     * Klub AI z brakiem na pozycji (mniej seniorów niż w szablonie kadry) przekwalifikowuje jednego zawodnika
     * z pozycji, na której ma nadmiar: do 28 lat, najlepiej oceniany na brakującej pozycji. Jeden na sezon.
     */
    internal fun aiRetrain(squad: List<Player>) {
        val seniors = squad.filter { !it.isYouth }
        if (seniors.any { it.retrainPosition != null }) return
        val count = seniors.groupingBy { it.mainPosition }.eachCount()
        val short = Lifecycle.TEMPLATE.entries.filter { (pos, n) -> pos != Position.GK && (count[pos] ?: 0) < n }.map { it.key }
        if (short.isEmpty()) return
        val surplus = seniors.filter { p ->
            p.mainPosition != Position.GK && p.age <= 28 && (count[p.mainPosition] ?: 0) > (Lifecycle.TEMPLATE[p.mainPosition] ?: 0)
        }
        val best = short.flatMap { to -> surplus.filter { it.familiarity(to) < 20 }.map { it to to } }
            .maxByOrNull { (p, to) -> efm.model.PositionRating.rating(p, to) } ?: return
        startRetrain(best.first, best.second)
    }

    /** Czy kluby AI mają już grupy (zapisy sprzed tej zmiany mają false). */
    var aiFormed: Boolean = false

    // ---------- Tydzień ----------

    fun week(rng: Random) {
        val user = game.userClubId
        if (!aiFormed) aiSeason(rng)
        // Przekwalifikowanie: znajomość pozycji rośnie tydzień po tygodniu.
        for (p in game.world.players) {
            val to = p.retrainPosition ?: continue
            if (p.clubId < 0 || p.retired) { p.retrainTo = 0; continue }
            val perWeek = 20.0 / retrainWeeks(p, to)
            var gain = perWeek.toInt() + if (rng.nextDouble() < perWeek - perWeek.toInt()) 1 else 0
            if (p.injuryDays > 7) gain = 0
            val fam = (p.familiarity(to) + gain).coerceAtMost(20)
            p.positionFamiliarity[to.ordinal] = fam
            if (fam >= 20) {
                p.retrainTo = 0
                if (p.clubId == user) game.inbox.post(game.date, MessageType.TRAINING, "${p.shortName} zna już pozycję: ${to.label}",
                    "Przekwalifikowanie zakończone: ${to.label} jest dla niego naturalną pozycją.")
            }
        }
        // Nauka nawyków (rozpoczyna ją gracz; zawodnik, który zmienił klub, kontynuuje).
        for (p in game.world.players) {
            val h = p.habitInTraining ?: continue
            if (--p.habitWeeks > 0) continue
            val ok = rng.nextDouble() < habitChance(p)
            if (ok && p.habitList.size < Habit.MAX) p.habits = p.habits or h.bit
            p.learningHabit = 0
            if (p.clubId == user) game.inbox.post(game.date, MessageType.TRAINING,
                if (ok) "${p.shortName} opanował nawyk: ${h.label}" else "${p.shortName} nie przyswoił nawyku: ${h.label}",
                if (ok) h.description else "Trenerzy proponują spróbować ponownie albo wybrać inny nawyk.")
        }
        // Mentoring: grupy tracą zawodników, którzy odeszli z klubu albo zakończyli karierę.
        val it = groups.iterator()
        while (it.hasNext()) {
            val g = it.next()
            val mentor = game.world.playerOrNull(g.mentorId)
            if (mentor == null || mentor.retired) {
                if (mentor != null && mentor.clubId == user) game.inbox.post(game.date, MessageType.TRAINING, "Grupa mentorska rozwiązana")
                it.remove(); continue
            }
            g.menteeIds.removeAll { id -> val p = game.world.playerOrNull(id); p == null || p.retired || p.clubId != mentor.clubId }
            if (g.menteeIds.isEmpty()) { it.remove(); continue }
            g.weeks++
            val power = influence(mentor)
            for (id in g.menteeIds) {
                val p = game.world.player(id)
                for (h in TRANSFERRED) {
                    val diff = mentor[h] - p[h]
                    if (diff > 0 && rng.nextDouble() < 0.03 * power * (1 + diff / 8.0)) p.hidden[h.ordinal]++
                    else if (diff < -2 && rng.nextDouble() < 0.02 * (1.1 - power)) p.hidden[h.ordinal]--
                }
                if (p.habitList.size < Habit.MAX && p.habitInTraining == null) {
                    val passed = mentor.habitList.filter { !p.has(it) }
                    if (passed.isNotEmpty() && rng.nextDouble() < 0.012 * power) {
                        val h = passed.random(rng)
                        p.habits = p.habits or h.bit
                        if (p.clubId == user) game.inbox.post(game.date, MessageType.TRAINING,
                            "${p.shortName} przejął od mentora nawyk: ${h.label}", "Mentor: ${mentor.shortName}.")
                    }
                }
            }
        }
    }

    companion object {
        const val MENTOR_AGE = 24
        const val MENTEE_AGE = 23
        const val MAX_MENTEES = 4
        val TRANSFERRED = listOf(Hidden.PROFESSIONALISM, Hidden.AMBITION, Hidden.CONSISTENCY, Hidden.PRESSURE)
    }
}
