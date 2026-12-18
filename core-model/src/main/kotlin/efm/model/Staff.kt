package efm.model

/** Role sztabu (GDD: Sztab). [limit] to docelowa liczba w klubie zależna od reputacji. */
enum class StaffRole(val label: String) {
    MANAGER("Menedżer"),
    ASSISTANT("Asystent trenera"),
    COACH("Trener"),
    GK_COACH("Trener bramkarzy"),
    FITNESS_COACH("Trener przygotowania fizycznego"),
    PHYSIO("Fizjoterapeuta"),
    SCOUT("Skaut"),
    YOUTH_HEAD("Szef akademii"),
    YOUTH_COACH("Trener juniorów");

    /** Docelowa obsada w klubie o danej reputacji. */
    fun target(reputation: Int): Int = when (this) {
        MANAGER, ASSISTANT, YOUTH_HEAD -> 1
        COACH -> 1 + reputation / 25
        GK_COACH, FITNESS_COACH, YOUTH_COACH -> if (reputation >= 70) 2 else 1
        PHYSIO -> 1 + reputation / 35
        SCOUT -> 1 + reputation / 20
    }
}

/** Atrybuty sztabu 1–20 (GDD: Profil menedżera i Sztab). */
enum class StaffAttr(val label: String) {
    TACTICS("Taktyka"),
    MOTIVATION("Motywacja"),
    JUDGING_ABILITY("Ocena umiejętności"),
    JUDGING_POTENTIAL("Ocena potencjału"),
    YOUTH("Praca z młodzieżą"),
    NEGOTIATION("Negocjacje"),
    DISCIPLINE("Dyscyplina"),
    FITNESS("Przygotowanie fizyczne"),
    MEDICINE("Medycyna sportowa"),
    GOALKEEPING("Bramkarze"),
}

/**
 * Członek sztabu albo menedżer, także menedżer gracza. Trenerzy mają osobne umiejętności dla 9 obszarów
 * treningu, jak w Sokkerze ([areas], indeksowane przez [TrainingArea.ordinal]).
 */
class Staff(
    val id: Int,
    var firstName: String,
    var lastName: String,
    val nationality: String,
    var age: Int,
    var role: StaffRole,
    val attrs: IntArray,
    val areas: IntArray,
    /** Doświadczenie 1–20: rośnie z latami pracy, nie maleje z wiekiem. */
    var experience: Int,
    var licence: Licence,
    /** Reputacja 0–100. */
    var reputation: Int,
    var clubId: Int = -1,
    var contract: Contract? = null,
    /** Były zawodnik (emerytowany piłkarz z tego świata). */
    val formerPlayerId: Int = -1,
    var agentId: Int = -1,
) {
    var weeksUnemployed: Int = 0
    /** Menedżer prowadzony przez gracza: AI go nie zwalnia ani nie wysyła na emeryturę. */
    var isUser: Boolean = false
    /** Reprezentacja prowadzona przez tego menedżera (kod kraju); null = żadna. */
    var nationalTeam: String? = null
    /** Data i miejsce urodzenia (menedżer gracza z kreatora; u AI puste). */
    var birthDate: java.time.LocalDate? = null
    var birthCity: String? = null
    var birthRegion: String? = null

    val name: String get() = "$firstName $lastName"
    operator fun get(a: StaffAttr): Int = attrs[a.ordinal]
    fun area(a: TrainingArea): Int = areas[a.ordinal]

    /** Ogólna ocena w roli 1–20 (do wyboru kandydatów i pensji). */
    fun rating(): Double = when (role) {
        StaffRole.MANAGER -> (this[StaffAttr.TACTICS] * 2 + this[StaffAttr.MOTIVATION] + this[StaffAttr.JUDGING_ABILITY] +
            this[StaffAttr.DISCIPLINE] + experience) / 6.0
        StaffRole.ASSISTANT -> (this[StaffAttr.TACTICS] + this[StaffAttr.JUDGING_ABILITY] + this[StaffAttr.MOTIVATION]) / 3.0
        StaffRole.COACH -> areas.average()
        StaffRole.GK_COACH -> this[StaffAttr.GOALKEEPING].toDouble()
        StaffRole.FITNESS_COACH -> (this[StaffAttr.FITNESS] * 2 + this[StaffAttr.MEDICINE]) / 3.0
        StaffRole.PHYSIO -> this[StaffAttr.MEDICINE].toDouble()
        StaffRole.SCOUT -> (this[StaffAttr.JUDGING_ABILITY] + this[StaffAttr.JUDGING_POTENTIAL]) / 2.0
        StaffRole.YOUTH_HEAD, StaffRole.YOUTH_COACH -> (this[StaffAttr.YOUTH] * 2 + this[StaffAttr.JUDGING_POTENTIAL]) / 3.0
    }

    override fun toString(): String = "$name (${role.label}, $age, ${licence.label})"
}
