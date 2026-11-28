package nieserverwaltung.service

import nieserverwaltung.App
import nieserverwaltung.User
import nieserverwaltung.UserStatus
import nieserverwaltung.db.Awards
import nieserverwaltung.db.DayClosures
import nieserverwaltung.db.DayResults
import nieserverwaltung.db.Requests
import nieserverwaltung.db.Sneezes
import nieserverwaltung.db.Users
import nieserverwaltung.domain.Calendar
import nieserverwaltung.domain.Scoring
import nieserverwaltung.domain.SneezeStatus
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.slf4j.LoggerFactory
import java.time.LocalDate

/**
 * Tagesabschluss, SPEC 5.7: sobald nach Mitternacht kein Antrag zu Tag D mehr offen ist,
 * spätestens um 12:00 von D+1. Idempotent über `day_closure`.
 */
class DayClosing(private val app: App) {
    private val log = LoggerFactory.getLogger(DayClosing::class.java)

    /** Schließt alle fälligen Tage. Liefert die geschlossenen Tage. */
    fun closeDue(): List<LocalDate> {
        val group = app.group()
        val zone = group.zone
        val today = app.today()
        val first = app.dayOf(group.createdAt)
        val closed = app.db.read { DayClosures.selectAll().map { LocalDate.parse(it[DayClosures.day]) }.toSet() }
        val done = mutableListOf<LocalDate>()
        var d = first
        while (d.isBefore(today)) {
            if (d !in closed) {
                val deadlinePassed = !app.clock.instant().isBefore(Calendar.dayRequestDeadline(d, zone).toInstant())
                if (deadlinePassed || !hasOpenRequests(d)) {
                    if (close(d)) done += d
                } else {
                    break // Tage werden in Reihenfolge abgeschlossen.
                }
            }
            d = d.plusDays(1)
        }
        if (done.isNotEmpty()) {
            log.info("Tagesabschluss: {}", done.joinToString())
            app.events.todayChanged()
        }
        return done
    }

    private fun hasOpenRequests(d: LocalDate): Boolean = app.db.read {
        !Requests.selectAll().where { (Requests.day eq d.toString()) and (Requests.status eq "OPEN") }.empty()
    }

    /** Schließt Tag [d]. Liefert false, wenn er schon geschlossen war. */
    fun close(d: LocalDate): Boolean = app.db.write {
        val ds = d.toString()
        if (!DayClosures.selectAll().where { DayClosures.day eq ds }.empty()) return@write false
        // Stufe 2: offene Anträge zu D werden hier ausgewertet (Abschnitt 6).

        // Unbestätigte Nieser verfallen (SPEC 5.3).
        Sneezes.update({ (Sneezes.day eq ds) and (Sneezes.status eq SneezeStatus.ACTIVE.name) and Sneezes.witnessId.isNull() }) {
            it[status] = SneezeStatus.EXPIRED.name
        }

        val endOfDay = d.plusDays(1).atStartOfDay(app.zone()).toInstant().toEpochMilli()
        val sneezerIds = Sneezes.selectAll().where { Sneezes.day eq ds }.map { it[Sneezes.userId] }.toSet()
        val users = Users.selectAll().map(User::from).filter { u ->
            u.id in sneezerIds || (u.status != UserStatus.DELETED && u.swornAt != null && u.swornAt < endOfDay)
        }
        val inputs = app.sneezes.dayInputs(d, users)
        val scores = inputs.mapValues { Scoring.score(it.value) }
        val winners = Scoring.winners(scores.mapValues { it.value.points })
        val now = app.clock.millis()
        for ((userId, s) in scores) {
            DayResults.insert {
                it[day] = ds
                it[DayResults.userId] = userId
                it[raw] = s.raw
                it[counted] = s.counted
                it[factor] = s.factor
                it[sabotage] = s.sabotage
                it[points] = s.points
                it[isWinner] = userId in winners
            }
        }
        for (w in winners) {
            Awards.insert {
                it[userId] = w
                it[kind] = "DAY"
                it[year] = d.year
                it[day] = ds
                it[createdAt] = now
            }
        }
        // Stufe 2/3: Abzeichen (5.8), Jahressieger (5.9), Amtsblatt (5.10).
        DayClosures.insert {
            it[day] = ds
            it[closedAt] = now
        }
        true
    }
}
