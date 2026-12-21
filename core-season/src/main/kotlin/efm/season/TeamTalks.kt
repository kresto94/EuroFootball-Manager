package efm.season

import kotlin.random.Random

/** Odprawa menedżera (GDD: Wpływ menedżera na mecz). */
enum class TeamTalk(val label: String, val prematch: Boolean, val halftime: Boolean) {
    CALM("Spokojnie, róbcie swoje", true, true),
    MOTIVATE("Zmotywuj do walki", true, true),
    NO_PRESSURE("Bez presji, nic nie musicie", true, false),
    DEMAND("Wymagam zwycięstwa", true, true),
    PRAISE("Pochwal grę", false, true),
    CRITICIZE("Skrytykuj grę", false, true),
}

/** Sytuacja, w której pada odprawa. */
enum class TalkSituation(val label: String) {
    FAVOURITE("jesteście faworytem"),
    EVEN("mecz wyrównany"),
    UNDERDOG("jesteście słabsi"),
    LEADING("prowadzicie"),
    DRAWING("remis"),
    LOSING("przegrywacie"),
}

class TalkOutcome(val factor: Double, val reaction: String)

/**
 * Odprawy: każda sytuacja ma odprawy trafione (+2), dobre (+1), obojętne (0) i chybione (−1, −2).
 * Siła efektu zależy od Motywacji menedżera (×0,6 przy 1, ×1,4 przy 20) i znajomości języka (×0,8 bez niej);
 * co siódma odprawa wypada gorzej niż zwykle. Efekt: mnożnik atrybutów drużyny ±0,8% na punkt (do ok. ±2,2%).
 */
object TeamTalks {
    private val FIT: Map<TalkSituation, Map<TeamTalk, Int>> = mapOf(
        TalkSituation.FAVOURITE to mapOf(TeamTalk.CALM to 2, TeamTalk.MOTIVATE to 1, TeamTalk.NO_PRESSURE to -1, TeamTalk.DEMAND to 1),
        TalkSituation.EVEN to mapOf(TeamTalk.CALM to 1, TeamTalk.MOTIVATE to 2, TeamTalk.NO_PRESSURE to 0, TeamTalk.DEMAND to 0),
        TalkSituation.UNDERDOG to mapOf(TeamTalk.CALM to 0, TeamTalk.MOTIVATE to 2, TeamTalk.NO_PRESSURE to 2, TeamTalk.DEMAND to -2),
        TalkSituation.LEADING to mapOf(TeamTalk.CALM to 1, TeamTalk.MOTIVATE to 1, TeamTalk.DEMAND to -1, TeamTalk.PRAISE to 2, TeamTalk.CRITICIZE to -2),
        TalkSituation.DRAWING to mapOf(TeamTalk.CALM to 0, TeamTalk.MOTIVATE to 2, TeamTalk.DEMAND to 1, TeamTalk.PRAISE to 1, TeamTalk.CRITICIZE to 0),
        TalkSituation.LOSING to mapOf(TeamTalk.CALM to 0, TeamTalk.MOTIVATE to 2, TeamTalk.DEMAND to 1, TeamTalk.PRAISE to -2, TeamTalk.CRITICIZE to 2),
    )

    fun prematchSituation(ownStrength: Double, opponentStrength: Double, home: Boolean): TalkSituation {
        val d = ownStrength - opponentStrength + if (home) 2.0 else -2.0
        return when {
            d > 5 -> TalkSituation.FAVOURITE
            d < -5 -> TalkSituation.UNDERDOG
            else -> TalkSituation.EVEN
        }
    }

    fun halftimeSituation(goalsFor: Int, goalsAgainst: Int): TalkSituation = when {
        goalsFor > goalsAgainst -> TalkSituation.LEADING
        goalsFor < goalsAgainst -> TalkSituation.LOSING
        else -> TalkSituation.DRAWING
    }

    /** Odprawa najlepiej pasująca do sytuacji (z podanych). */
    fun bestFor(situation: TalkSituation, options: List<TeamTalk>): TeamTalk =
        options.maxBy { FIT.getValue(situation)[it] ?: 0 }

    fun evaluate(talk: TeamTalk, situation: TalkSituation, motivation: Int, effectiveness: Double, rng: Random): TalkOutcome {
        var v = FIT.getValue(situation)[talk] ?: 0
        if (rng.nextDouble() < 0.15) v -= 1
        v = v.coerceIn(-2, 2)
        val quality = (0.6 + (motivation.coerceIn(1, 20) - 1) / 19.0 * 0.8) * effectiveness
        val factor = 1.0 + v * 0.008 * quality
        val reaction = when (v) {
            2 -> "Zawodnicy są wyraźnie zmotywowani."
            1 -> "Drużyna dobrze przyjęła odprawę."
            0 -> "Odprawa nie zrobiła większego wrażenia."
            -1 -> "Zawodnicy są spięci."
            else -> "Odprawa przyniosła odwrotny skutek: drużyna jest zdenerwowana."
        } + if (effectiveness < 1.0) " Bez znajomości języka część przekazu ginie w tłumaczeniu." else ""
        return TalkOutcome(factor, reaction)
    }
}
