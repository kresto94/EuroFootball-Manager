package efm.model

/**
 * Nawyki zawodników (GDD: Mentoring i nauka cech). Nawyk zmienia decyzje zawodnika w silniku meczowym, a nie jego CA.
 * Zawodnik ma najwyżej [MAX] nawyków; [Player.habits] to maska bitowa po [ordinal]. Nowe pozycje tylko na końcu.
 */
enum class Habit(val label: String, val description: String) {
    SHOOTS_FROM_DISTANCE("Strzela z dystansu", "Częściej uderza zza pola karnego."),
    RUNS_WITH_BALL("Często prowadzi piłkę", "Chętniej rusza z piłką, zamiast od razu podawać."),
    CUTS_INSIDE("Schodzi do środka", "Ze skrzydła wchodzi z piłką do środka zamiast dośrodkowywać."),
    CROSSES_EARLY("Dośrodkowuje z głębi", "Dośrodkowuje już sprzed pola karnego."),
    KILLER_BALLS("Szuka prostopadłych podań", "Ryzykuje podania do przodu, w pole karne."),
    PLAYS_SIMPLE("Gra prosto", "Wybiera bezpieczne podania, rzadko drybluje."),
    ;

    val bit: Int get() = 1 shl ordinal

    companion object {
        const val MAX = 3

        /** Nawyki typowe dla pozycji (losowanie przy tworzeniu zawodnika). */
        fun typicalFor(p: Position): List<Habit> = when (p) {
            Position.GK -> emptyList()
            Position.CB -> listOf(PLAYS_SIMPLE)
            Position.RB, Position.LB -> listOf(CROSSES_EARLY, RUNS_WITH_BALL, PLAYS_SIMPLE)
            Position.DM -> listOf(PLAYS_SIMPLE, SHOOTS_FROM_DISTANCE)
            Position.CM -> listOf(KILLER_BALLS, SHOOTS_FROM_DISTANCE, PLAYS_SIMPLE, RUNS_WITH_BALL)
            Position.AMC -> listOf(KILLER_BALLS, SHOOTS_FROM_DISTANCE, RUNS_WITH_BALL)
            Position.RW, Position.LW -> listOf(CUTS_INSIDE, RUNS_WITH_BALL, CROSSES_EARLY)
            Position.ST -> listOf(SHOOTS_FROM_DISTANCE, RUNS_WITH_BALL)
        }
    }
}
