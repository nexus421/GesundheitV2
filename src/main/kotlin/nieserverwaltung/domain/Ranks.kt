package nieserverwaltung.domain

import java.time.LocalDate
import java.time.Year

/** Ein Dienstgrad der Laufbahn: ab [min] gültigen Niesern seit der Vereidigung. */
data class Rank(val min: Int, val title: String)

/**
 * Dienstgrade und Dienstjahre (SPEC 5.11). Reine Funktionen. Gezählt werden alle gültigen Nieser seit der
 * Vereidigung, ohne Neustart zum Jahreswechsel: eine Beförderung wird nie zurückgenommen, außer ein Einspruch
 * streicht nachträglich Nieser.
 */
object Ranks {
    val LADDER: List<Rank> = listOf(
        Rank(0, "Niesanwärter"),
        Rank(1, "Nieser auf Probe"),
        Rank(10, "Niesassistent"),
        Rank(25, "Niessekretär"),
        Rank(50, "Oberniessekretär"),
        Rank(100, "Niesinspektor"),
        Rank(200, "Oberniesrat"),
        Rank(400, "Regierungsniesdirektor"),
        Rank(750, "Ministerialniesdirigent"),
    )

    /** Ehrentitel der Amtsleitung, zusätzlich zum Dienstgrad (SPEC 5.11). */
    const val ADMIN_TITLE = "Schnupfkanzler"

    fun of(valid: Int): Rank = LADDER.last { valid >= it.min }

    /** Der nächste Dienstgrad oder null an der Spitze der Laufbahn. */
    fun next(valid: Int): Rank? = LADDER.firstOrNull { it.min > valid }

    /** Dienstgrade, die zwischen [before] und [after] gültigen Niesern neu erreicht wurden (ohne den Anwärter). */
    fun promotions(before: Int, after: Int): List<Rank> = LADDER.filter { it.min in (before + 1)..after && it.min > 0 }

    /** Volle Dienstjahre am Tag [day] bei Vereidigung am Tag [sworn]. */
    fun serviceYears(sworn: LocalDate, day: LocalDate): Int {
        if (day < sworn) return 0
        var years = day.year - sworn.year
        if (anniversary(sworn, day.year) > day) years--
        return years
    }

    /** Ist [day] ein Dienstjubiläum (mindestens ein volles Jahr)? Der 29.02. wird sonst am 28.02. gefeiert. */
    fun isJubilee(sworn: LocalDate, day: LocalDate): Boolean = day.year > sworn.year && anniversary(sworn, day.year) == day

    private fun anniversary(sworn: LocalDate, year: Int): LocalDate =
        if (sworn.monthValue == 2 && sworn.dayOfMonth == 29 && !Year.isLeap(year.toLong())) LocalDate.of(year, 2, 28)
        else sworn.withYear(year)
}
