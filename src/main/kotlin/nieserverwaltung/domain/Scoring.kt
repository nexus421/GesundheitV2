package nieserverwaltung.domain

enum class SneezeStatus { ACTIVE, UNDONE, STRUCK, EXPIRED }

data class SneezeFact(val weight: Int, val status: SneezeStatus, val witnessed: Boolean)

/** Alles, was die Punkte einer Person an einem Tag bestimmt (SPEC 5.6). */
data class DayInput(
    val sneezes: List<SneezeFact>,
    val tissue: Boolean = false,
    val excluded: Boolean = false,
    val friday13: Boolean = false,
    val birthday: Boolean = false,
    val sabotageGained: Int = 0,
    val sabotageLost: Int = 0,
)

data class DayScore(val raw: Int, val counted: Int, val factor: Int, val sabotage: Int, val points: Int)

/** Punkteberechnung, SPEC 5.6. Reine Funktion. */
object Scoring {
    fun isValid(s: SneezeFact, excluded: Boolean): Boolean =
        s.status == SneezeStatus.ACTIVE && s.witnessed && !excluded

    fun score(input: DayInput): DayScore {
        val raw = input.sneezes.filter { isValid(it, input.excluded) }.sumOf { it.weight }
        val counted = if (input.tissue) raw / Regelwerk20.TASCHENTUCH_TEILER else raw
        val factor = (if (input.friday13) Regelwerk20.FREITAG13_FAKTOR else 1) *
            (if (input.birthday) Regelwerk20.GEBURTSTAG_FAKTOR else 1)
        val sabotage = input.sabotageGained - input.sabotageLost
        return DayScore(raw, counted, factor, sabotage, counted * factor + sabotage)
    }

    /** §8.1: alle mit der höchsten Punktzahl, sofern diese > 0 ist. */
    fun <K> winners(points: Map<K, Int>): Set<K> {
        val max = points.values.maxOrNull() ?: return emptySet()
        if (max <= 0) return emptySet()
        return points.filterValues { it == max }.keys
    }
}
