package nieserverwaltung.domain

/** Antragsarten (SPEC 6.1). */
enum class RequestKind(val title: String, val unanimous: Boolean, val paragraph: String) {
    OBJECTION("Einspruch gegen einen Nieser", false, "4.3"),
    TISSUE("Taschentuch-Status", false, "4.4"),
    SABOTAGE("Anzeige Nies-Sabotage", false, "5.1"),
    FRAUD("Anzeige Betrug", true, "5.2"),
    RULE("Regelantrag", true, "9"),
}

enum class Decision { OPEN, ACCEPTED, REJECTED }

/**
 * Stand einer Abstimmung. [eligible] = Stimmberechtigte, die jetzt noch abstimmen dürfen (Snapshot ohne Gesperrte
 * und Gelöschte), [yes]/[no] = deren abgegebene Stimmen.
 */
data class Tally(val eligible: Int, val yes: Int, val no: Int) {
    val cast get() = yes + no
    val missing get() = (eligible - cast).coerceAtLeast(0)
}

/** Auswertung nach §13 und SPEC 6.2. Reine Funktion. */
object Voting {
    /**
     * Entscheidung. Vor Fristende nur, wenn sie rechnerisch feststeht; nach Fristende ([deadlinePassed]) endgültig.
     *
     * Mehrheit (Einspruch, Taschentuch, Sabotage): angenommen bei mehr Ja als Nein und mindestens
     * [Regelwerk20.MIN_STIMMEN] abgegebenen Stimmen. Gleichstand = abgelehnt, beim Einspruch heißt das: der Nieser
     * zählt (§13.3).
     *
     * Einstimmig (Betrug, Regelantrag): alle Stimmberechtigten Ja (§13.4). Ein Nein lehnt sofort ab, eine fehlende
     * Stimme bei Fristende auch.
     */
    fun decide(kind: RequestKind, t: Tally, deadlinePassed: Boolean): Decision {
        val min = Regelwerk20.MIN_STIMMEN
        if (kind.unanimous) {
            if (t.no > 0) return Decision.REJECTED
            if (t.eligible >= min && t.yes >= t.eligible) return Decision.ACCEPTED
            return if (deadlinePassed) Decision.REJECTED else Decision.OPEN
        }
        val finalAccept = t.yes > t.no && t.cast >= min
        if (deadlinePassed || t.missing == 0) return if (finalAccept) Decision.ACCEPTED else Decision.REJECTED
        // Steht es schon fest, egal wie die übrigen stimmen?
        if (t.yes > t.no + t.missing && t.cast >= min) return Decision.ACCEPTED
        if (t.yes + t.missing <= t.no) return Decision.REJECTED
        if (t.eligible < min) return Decision.REJECTED
        return Decision.OPEN
    }

    /** Knappes Urteil (Differenz höchstens eine Stimme): Anlass für eine neue Regel (§4.3). */
    fun isClose(t: Tally): Boolean = t.cast > 0 && kotlin.math.abs(t.yes - t.no) <= 1

    private val forbiddenChange = Regex(
        """(§\s*[19](?![0-9.]))[^.]{0,60}?(änder|streich|strich|aufheb|aufgehob|abschaff|lösch|ersetz|kipp)|(änder|streich|strich|aufheb|aufgehob|abschaff|lösch|ersetz|kipp)[^.]{0,60}?(§\s*[19](?![0-9.]))""",
        RegexOption.IGNORE_CASE,
    )

    /** Will ein Regelantrag §1 oder §9 ändern? Dann gibt es den Ablehnungsbescheid (SPEC 6.3, Anhang B). */
    fun touchesEternalRules(text: String): Boolean = forbiddenChange.containsMatchIn(text)
}
