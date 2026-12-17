package efm.season

class TableRow(val clubId: Int) {
    var played = 0
    var won = 0
    var drawn = 0
    var lost = 0
    var goalsFor = 0
    var goalsAgainst = 0
    val points: Int get() = won * 3 + drawn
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
    }

    fun standings(): List<TableRow> = rows.values.sortedWith(
        compareByDescending<TableRow> { it.points }
            .thenByDescending { it.goalDifference }
            .thenByDescending { it.goalsFor }
            .thenByDescending { it.won }
            .thenBy { it.clubId }
    )
}
