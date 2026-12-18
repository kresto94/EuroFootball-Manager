package efm.season

class TableRow(val clubId: Int) {
    var played = 0
    var won = 0
    var drawn = 0
    var lost = 0
    var goalsFor = 0
    var goalsAgainst = 0
    /** Punkty ujemne (kryzys finansowy, GDD: Kryzys finansowy). */
    var deducted = 0
    /** Punkty z ostatnich meczów (najnowszy na końcu, maks. 5) – forma do frekwencji. */
    val recent = ArrayDeque<Int>()
    val points: Int get() = won * 3 + drawn - deducted
    /** Forma 0..1: średnia punktów z ostatnich 5 meczów / 3; bez meczów 0,5. */
    val form: Double get() = if (recent.isEmpty()) 0.5 else recent.sum() / (3.0 * recent.size)
    val goalDifference: Int get() = goalsFor - goalsAgainst
}

/** Tabela ligowa. Kolejność: punkty, bilans bramek, bramki zdobyte, zwycięstwa, numer klubu. */
class LeagueTable(clubIds: List<Int>) {
    private val rows = clubIds.associateWith { TableRow(it) }

    fun record(home: Int, away: Int, hg: Int, ag: Int) {
        val h = rows.getValue(home)
        val a = rows.getValue(away)
        h.played++; a.played++
        h.goalsFor += hg; h.goalsAgainst += ag
        a.goalsFor += ag; a.goalsAgainst += hg
        when {
            hg > ag -> { h.won++; a.lost++ }
            hg < ag -> { a.won++; h.lost++ }
            else -> { h.drawn++; a.drawn++ }
        }
        push(h, if (hg > ag) 3 else if (hg == ag) 1 else 0)
        push(a, if (ag > hg) 3 else if (hg == ag) 1 else 0)
    }

    private fun push(r: TableRow, pts: Int) {
        r.recent.addLast(pts)
        if (r.recent.size > 5) r.recent.removeFirst()
    }

    fun row(clubId: Int): TableRow = rows.getValue(clubId)

    fun deduct(clubId: Int, points: Int) {
        rows.getValue(clubId).deducted += points
    }

    fun standings(): List<TableRow> = rows.values.sortedWith(
        compareByDescending<TableRow> { it.points }
            .thenByDescending { it.goalDifference }
            .thenByDescending { it.goalsFor }
            .thenByDescending { it.won }
            .thenBy { it.clubId }
    )
}
