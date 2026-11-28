package nieserverwaltung.domain

/** Arbeitsort einer Person: ein Büro (an einem Standort) oder Home-Office. */
sealed interface Workplace {
    data class Office(val officeId: Int, val siteId: Int) : Workplace
    data object HomeOffice : Workplace
}

enum class WitnessKind(val text: String, val short: String) {
    SAME_OFFICE("Im selben Büro dabei", "Büro"),
    NEIGHBOR("Aus dem Nachbarbüro gehört", "Nachbarbüro"),
    VIDEO("Im Call dabei oder Beweisvideo gesehen", "Video"),
}

/** Zeugen-Tabelle, SPEC 5.3. */
object Witnessing {
    fun options(sneezer: Workplace, witness: Workplace): List<WitnessKind> = when {
        sneezer is Workplace.Office && witness is Workplace.Office && sneezer.officeId == witness.officeId ->
            listOf(WitnessKind.SAME_OFFICE)
        sneezer is Workplace.Office && witness is Workplace.Office && sneezer.siteId == witness.siteId ->
            listOf(WitnessKind.NEIGHBOR, WitnessKind.VIDEO)
        else -> listOf(WitnessKind.VIDEO)
    }

    /** Ohne Rückfrage verbuchen? Nur im selben Büro. */
    fun needsDialog(options: List<WitnessKind>): Boolean = options != listOf(WitnessKind.SAME_OFFICE)
}
