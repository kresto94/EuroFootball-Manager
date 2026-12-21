package efm.sim

/**
 * FULL: cele ruchu liczone 10 razy na sekundę (mecz oglądany w 2D).
 * COARSE: cele ruchu i krycie liczone 2 razy na sekundę (mecze w tle), ruch i piłka nadal co 0,1 s.
 */
enum class SimMode(val targetEveryTicks: Int) { FULL(1), COARSE(5) }

enum class EventType {
    KICKOFF, GOAL, SAVE, MISS, BLOCK, CORNER, HALF_TIME, FULL_TIME,
    FOUL, FREE_KICK, PENALTY, OFFSIDE, YELLOW_CARD, RED_CARD, INJURY, SUBSTITUTION, TACTICS,
}

data class MatchEvent(
    val second: Double,
    val type: EventType,
    /** 0 = gospodarze, 1 = goście, -1 = brak. */
    val team: Int,
    val player: String?,
    val text: String,
    /** Szansa na gola strzału (xG) dla zdarzeń strzałów; 0 dla pozostałych. */
    val xg: Double = 0.0,
) {
    val minute: Int get() = (second / 60).toInt() + 1
}

data class TeamStats(
    var goals: Int = 0,
    var shots: Int = 0,
    var shotsOnTarget: Int = 0,
    var xg: Double = 0.0,
    var passes: Int = 0,
    var passesCompleted: Int = 0,
    var tacklesWon: Int = 0,
    var corners: Int = 0,
    var fouls: Int = 0,
    var offsides: Int = 0,
    var yellowCards: Int = 0,
    var redCards: Int = 0,
    var penalties: Int = 0,
    var injuries: Int = 0,
    var substitutions: Int = 0,
    var possessionSeconds: Double = 0.0,
)

/** Występ zawodnika w meczu. */
data class PlayerRating(
    val playerId: Int,
    val name: String,
    val team: Int,
    val rating: Double,
    val goals: Int,
    val assists: Int,
    val minutes: Int = 90,
    val yellowCards: Int = 0,
    val redCard: Boolean = false,
    /** Dni przerwy po kontuzji z tego meczu; 0 = zdrowy. */
    val injuryDays: Int = 0,
    /** Kondycja na koniec meczu (albo w chwili zejścia), 0..1. */
    val endCondition: Double = 1.0,
)

class MatchResult(
    val homeName: String,
    val awayName: String,
    val home: TeamStats,
    val away: TeamStats,
    val events: List<MatchEvent>,
    val ratings: List<PlayerRating>,
) {
    val homeGoals get() = home.goals
    val awayGoals get() = away.goals
    val homePossession: Double get() = home.possessionSeconds / (home.possessionSeconds + away.possessionSeconds)
    override fun toString() = "$homeName ${home.goals}:${away.goals} $awayName"
}

/** Odbiorca przebiegu meczu, np. widok 2D albo komentarz. Pozycje w metrach, boisko 105 × 68. */
interface MatchObserver {
    fun onFrame(second: Double, xs: DoubleArray, ys: DoubleArray, ballX: Double, ballY: Double, ballZ: Double) {}
    fun onEvent(event: MatchEvent) {}
}

/** Stan wyniku z punktu widzenia drużyny wydającej polecenie. */
enum class ScoreState {
    ANY, WINNING, DRAWING, LOSING, NOT_WINNING, NOT_LOSING;

    fun matches(own: Int, other: Int): Boolean = when (this) {
        ANY -> true
        WINNING -> own > other
        DRAWING -> own == other
        LOSING -> own < other
        NOT_WINNING -> own <= other
        NOT_LOSING -> own >= other
    }
}

/**
 * Polecenia ustawiane przed meczem, jak w Sokkerze. Wykonują się przy najbliższej przerwie w grze,
 * gdy spełnione są wszystkie warunki; każde polecenie najwyżej raz.
 */
sealed class MatchOrder {
    abstract val fromMinute: Int
    abstract val toMinute: Int
    abstract val score: ScoreState
}

data class SubstitutionOrder(
    /** Schodzący zawodnik. */
    val outPlayerId: Int,
    /** Wchodzący zawodnik z ławki. */
    val inPlayerId: Int,
    override val fromMinute: Int = 60,
    override val toMinute: Int = 90,
    override val score: ScoreState = ScoreState.ANY,
    /** Tylko gdy kondycja schodzącego spadnie poniżej progu (0..1). */
    val conditionBelow: Double? = null,
    /** Tylko gdy schodzący ma żółtą kartkę. */
    val ifBooked: Boolean = false,
) : MatchOrder()

data class InstructionOrder(
    val instructions: TeamInstructions,
    override val fromMinute: Int = 0,
    override val toMinute: Int = 90,
    override val score: ScoreState = ScoreState.ANY,
) : MatchOrder()
