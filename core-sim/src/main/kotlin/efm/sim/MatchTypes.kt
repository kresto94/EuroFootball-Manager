package efm.sim

/**
 * FULL: cele ruchu liczone 10 razy na sekundę (mecz oglądany w 2D).
 * COARSE: cele ruchu i krycie liczone 2 razy na sekundę (mecze w tle), ruch i piłka nadal co 0,1 s.
 */
enum class SimMode(val targetEveryTicks: Int) { FULL(1), COARSE(5) }

enum class EventType { KICKOFF, GOAL, SAVE, MISS, BLOCK, CORNER, HALF_TIME, FULL_TIME }

data class MatchEvent(
    val second: Double,
    val type: EventType,
    /** 0 = gospodarze, 1 = goście, -1 = brak. */
    val team: Int,
    val player: String?,
    val text: String,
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
    var possessionSeconds: Double = 0.0,
)

data class PlayerRating(val playerId: Int, val name: String, val team: Int, val rating: Double, val goals: Int, val assists: Int)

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
