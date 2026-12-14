package nieserverwaltung.domain

/**
 * Zustand eines Niesers. [WITHDRAWN]: eine Selbstmeldung, die vor der Bestätigung zurückgezogen wurde (SPEC 5.3).
 * [UNDONE] stammt aus frühen Fassungen und kommt in neuen Daten nicht mehr vor (Rückgängig löscht).
 */
enum class SneezeStatus {
    ACTIVE, UNDONE, STRUCK, EXPIRED, WITHDRAWN;

    /** Beschriftung im Protokoll für nicht mehr aktive Nieser. */
    val label: String get() = when (this) {
        ACTIVE -> "gültig"
        STRUCK -> "gestrichen"
        EXPIRED -> "verfallen"
        WITHDRAWN -> "zurückgezogen"
        UNDONE -> "storniert"
    }
}

/** [double]: als Doppelnieser markiert. Zählt einfach und gibt einen Stempel (§3.4.1). */
data class SneezeFact(val double: Boolean, val status: SneezeStatus, val witnessed: Boolean)

/** Alles, was die Punkte einer Person an einem Tag bestimmt (SPEC 5.6). */
data class DayInput(
    val sneezes: List<SneezeFact>,
    val tissue: Boolean = false,
    val excluded: Boolean = false,
    val friday13: Boolean = false,
    val birthday: Boolean = false,
    val sabotageGained: Int = 0,
    val sabotageLost: Int = 0,
    /** Heute eingelöste Stempelkarten (§3.4.2). */
    val redeemed: Int = 0,
)

data class DayScore(val raw: Int, val counted: Int, val factor: Int, val sabotage: Int, val points: Int, val bonus: Int = 0)

/** Punkteberechnung, SPEC 5.6. Reine Funktion. */
object Scoring {
    fun isValid(s: SneezeFact, excluded: Boolean): Boolean =
        s.status == SneezeStatus.ACTIVE && s.witnessed && !excluded

    fun score(input: DayInput): DayScore {
        val raw = input.sneezes.count { isValid(it, input.excluded) }
        val counted = if (input.tissue) raw / Regelwerk30.TASCHENTUCH_TEILER else raw
        val factor = (if (input.friday13) Regelwerk30.FREITAG13_FAKTOR else 1) *
            (if (input.birthday) Regelwerk30.GEBURTSTAG_FAKTOR else 1)
        val sabotage = input.sabotageGained - input.sabotageLost
        // §3.4.2: eingelöste Karten nur mit eigenem gültigem Nieser, ohne Faktor und ohne Taschentuch.
        val bonus = if (raw > 0) input.redeemed else 0
        return DayScore(raw, counted, factor, sabotage, counted * factor + bonus + sabotage, bonus)
    }

    /** §8.1: alle mit der höchsten Punktzahl, sofern diese > 0 ist. */
    fun <K> winners(points: Map<K, Int>): Set<K> {
        val max = points.values.maxOrNull() ?: return emptySet()
        if (max <= 0) return emptySet()
        return points.filterValues { it == max }.keys
    }
}

/**
 * Stempelkarte einer Person in einem Jahr (§3.4.1, §3.4.2). [stamps] sind die gültigen Doppelnieser des Jahres,
 * [size] die Stempel pro Karte, [redeemed] die eingelösten Karten. Ein gestrichener Stempel einer schon eingelösten
 * Karte muss nachgeholt werden, [available] wird dabei nie negativ.
 */
data class StampCard(val stamps: Int, val size: Int, val redeemed: Int) {
    val full: Int get() = stamps / size
    val progress: Int get() = stamps % size
    val available: Int get() = maxOf(0, full - redeemed)
}
