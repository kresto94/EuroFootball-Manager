package efm.app.ui

import efm.model.Attr
import efm.model.Economy
import efm.model.Player
import efm.model.Position
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PL = Locale("pl", "PL")
private val dateFmt = DateTimeFormatter.ofPattern("EEE, d MMM yyyy", PL)
private val shortFmt = DateTimeFormatter.ofPattern("d.MM", PL)

fun LocalDate.pl(): String = format(dateFmt)
fun LocalDate.short(): String = format(shortFmt)
private val longFmt = DateTimeFormatter.ofPattern("d MMMM yyyy", PL)
fun LocalDate.plLong(): String = format(longFmt)
fun money(v: Long): String = if (v < 0) "−" + Economy.format(-v) else Economy.format(v)
fun weekly(v: Int): String = money(v.toLong()) + "/tydz."
fun percent(v: Double): String = "${(v * 100).toInt()}%"

/** Grupy atrybutów jak w Sokkerze/FM (GDD: Model zawodnika). */
val TECHNICAL = listOf(Attr.PASSING, Attr.TECHNIQUE, Attr.FINISHING, Attr.CROSSING, Attr.TACKLING, Attr.HEADING, Attr.SET_PIECES)
val MENTAL = listOf(Attr.VISION, Attr.POSITIONING, Attr.DECISIONS, Attr.WORK_RATE, Attr.COMPOSURE, Attr.LEADERSHIP)
val PHYSICAL = listOf(Attr.PACE, Attr.STAMINA, Attr.STRENGTH, Attr.AGILITY)
val GOALKEEPING = listOf(Attr.REFLEXES, Attr.AERIAL, Attr.DISTRIBUTION)

val MENTALITY = listOf("Bardzo defensywne", "Defensywne", "Zrównoważone", "Ofensywne", "Bardzo ofensywne")

fun Player.status(): String = buildString {
    if (injuryDays > 0) append("uraz ${injuryDays} d. ")
    if (suspendedMatches > 0) append("zawieszony w lidze (${suspendedMatches}) ")
    if (ban(efm.model.COMP_DOMESTIC_CUP) > 0) append("zawieszony w pucharze (${ban(efm.model.COMP_DOMESTIC_CUP)}) ")
    if (ban(efm.model.COMP_EUROPE) > 0) append("zawieszony w Europie (${ban(efm.model.COMP_EUROPE)}) ")
}.trim()

/** Kolejność na liście kadry: bramkarze, obrońcy, pomocnicy, napastnicy. */
fun Position.order(): Int = line.ordinal * 10 + ordinal
