package efm.gen

import efm.model.Club
import efm.model.Prospect
import kotlin.math.roundToInt
import kotlin.random.Random

/** Napływ juniorów do szkółki (GDD: Akademia). */
object Academy {
    const val SCHOOL_LIMIT = 30

    /**
     * Nowy junior 12–14 lat. Potencjał zależy od obiektów akademii, reputacji klubu i siły piłki w kraju;
     * mała szansa na „złoty talent” (PA 160+) rośnie z obiektami akademii.
     */
    fun newProspect(club: Club, countryStrength: Int, rng: Random): Prospect {
        val mean = 55.0 + club.youthFacilities * 5.0 + club.reputation * 0.35 + (countryStrength - 55) * 0.3
        var pa = (mean + gaussian(rng) * 22.0).roundToInt()
        // Wielki talent (PA 160–195): częściej w dużych klubach i silnych krajach. Bez tego kraj z wieloma poziomami lig
        // (Polska: ok. 200 akademii) produkował kilka razy więcej gwiazd niż Niemcy czy Anglia.
        val starFactor = ((club.reputation / 60.0).let { it * it } * (countryStrength / 70.0)).coerceIn(0.02, 1.6)
        if (rng.nextDouble() < (0.003 + 0.0015 * club.youthFacilities) * starFactor) pa = rng.nextInt(160, 196)
        pa = pa.coerceIn(30, 200)
        val talentWeeks = (14.0 - (pa - 80) / 12.0).roundToInt().coerceIn(3, 16)
        return Prospect(age = rng.nextInt(12, 15), level = rng.nextInt(0, 3), talentWeeks = talentWeeks, pa = pa)
    }

    /** Tygodniowa szansa przyjścia juniora: ok. 3 (sieć lokalna) do 7 (międzynarodowa) na rok. */
    fun weeklyArrivalChance(club: Club): Double = 0.035 + 0.025 * club.youthRecruitment

    private fun gaussian(rng: Random): Double {
        val u1 = rng.nextDouble().coerceAtLeast(1e-12)
        val u2 = rng.nextDouble()
        return kotlin.math.sqrt(-2.0 * kotlin.math.ln(u1)) * kotlin.math.cos(2 * Math.PI * u2)
    }
}
