package nieserverwaltung.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.Year
import java.time.ZoneId
import java.time.ZonedDateTime

/** Feste Werte der Regelwerks-Fassung 3.0 (SPEC 6.4). Nicht per Antrag änderbar. */
object Regelwerk30 {
    /** Stempel pro Karte (§3.4.1), wenn `--stempelkarte` nichts anderes sagt. */
    const val STEMPELKARTE_STANDARD = 5
    const val TASCHENTUCH_TEILER = 2
    const val FREITAG13_FAKTOR = 3
    const val GEBURTSTAG_FAKTOR = 2
    const val WOCHE_SCHWELLE = 5
    const val MONAT_SCHWELLE = 4
    const val MIN_STIMMEN = 2
    val TAGESANTRAG_FRIST: LocalTime = LocalTime.NOON
    const val REGELANTRAG_FRIST_TAGE = 14
}

object Calendar {
    fun isFriday13(d: LocalDate): Boolean = d.dayOfMonth == 13 && d.dayOfWeek == DayOfWeek.FRIDAY

    /** §6.4: Geburtstag am 29.02. wird in Nicht-Schaltjahren am 28.02. gefeiert. */
    fun isBirthday(month: Int?, day: Int?, d: LocalDate): Boolean {
        if (month == null || day == null) return false
        if (month == 2 && day == 29 && !Year.isLeap(d.year.toLong())) return d.monthValue == 2 && d.dayOfMonth == 28
        return d.monthValue == month && d.dayOfMonth == day
    }

    /** Ende der Abstimmungsfrist für Anträge zu Tag [d] (§13.5): 12:00 am Folgetag. */
    fun dayRequestDeadline(d: LocalDate, zone: ZoneId): ZonedDateTime =
        d.plusDays(1).atTime(Regelwerk30.TAGESANTRAG_FRIST).atZone(zone)

    /** Gültiges Tagesdatum? Für die Geburtstags-Eingabe ohne Jahr (29.02. erlaubt). */
    fun isValidMonthDay(month: Int, day: Int): Boolean =
        month in 1..12 && day in 1..java.time.Month.of(month).maxLength()
}
