package nieserverwaltung.service

import nieserverwaltung.App
import nieserverwaltung.User
import nieserverwaltung.UserStatus
import nieserverwaltung.db.Awards
import nieserverwaltung.db.DayClosures
import nieserverwaltung.db.DayResults
import nieserverwaltung.db.Gazettes
import nieserverwaltung.db.Offices
import nieserverwaltung.db.Requests
import nieserverwaltung.db.RuleVersions
import nieserverwaltung.db.Sneezes
import nieserverwaltung.db.StampRedemptions
import nieserverwaltung.db.Users
import nieserverwaltung.domain.Calendar
import nieserverwaltung.domain.Regelwerk30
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
import java.time.temporal.ChronoUnit

/**
 * Tagesabschluss, SPEC 5.7: sobald nach Mitternacht kein Antrag zu Tag D mehr offen ist, spätestens um 12:00 von
 * D+1. Wertet die Anträge aus, berechnet die Punkte, vergibt Nieser des Tages, Abzeichen und gegebenenfalls den
 * Nieser des Jahres und schreibt die Schlagzeile des Amtsblatts. Idempotent über `day_closure`.
 */
class DayClosing(private val app: App) {
    private val log = LoggerFactory.getLogger(DayClosing::class.java)

    /** Schließt alle fälligen Anträge und Tage. Liefert die geschlossenen Tage. */
    fun closeDue(): List<LocalDate> {
        app.requests.finalizeDue()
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
            app.events.filesChanged()
        }
        return done
    }

    private fun hasOpenRequests(d: LocalDate): Boolean = app.db.read {
        !Requests.selectAll().where { (Requests.day eq d.toString()) and (Requests.status eq "OPEN") }.empty()
    }

    /** Schließt Tag [d]. Liefert false, wenn er schon geschlossen war. */
    fun close(d: LocalDate): Boolean {
        val ds = d.toString()
        if (app.db.read { !DayClosures.selectAll().where { DayClosures.day eq ds }.empty() }) return false
        // Noch offene Anträge zu D endgültig auswerten (SPEC 5.7, Schritt 1).
        app.requests.finalizeDay(d)
        return app.db.write {
            if (!DayClosures.selectAll().where { DayClosures.day eq ds }.empty()) return@write false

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
            val badges = mutableListOf<Pair<Int, String>>()
            for (w in winners) {
                award(w, "DAY", d, now)
                badges += awardBadges(w, d, now)
            }
            val yearWinners = checkYear(d, now)

            Gazettes.insert {
                it[day] = ds
                it[headline] = headline(d, users.associateBy { u -> u.id }, winners, yearWinners)
                it[bodyJson] = "{}"
                it[createdAt] = now
            }
            DayClosures.insert {
                it[day] = ds
                it[closedAt] = now
            }
            true
        }
    }

    private fun award(userId: Int, kind: String, d: LocalDate, now: Long) {
        Awards.insert {
            it[Awards.userId] = userId
            it[Awards.kind] = kind
            it[year] = d.year
            it[day] = d.toString()
            it[createdAt] = now
        }
    }

    private fun count(userId: Int, kind: String, year: Int): Int =
        Awards.selectAll().where { (Awards.userId eq userId) and (Awards.kind eq kind) and (Awards.year eq year) }.count().toInt()

    /** Abzeichen (SPEC 5.8): jeder 5. Tagessieg eine Woche, jede 4. Woche ein Monat. Tagessiege bleiben. */
    private fun awardBadges(userId: Int, d: LocalDate, now: Long): List<Pair<Int, String>> {
        val out = mutableListOf<Pair<Int, String>>()
        if (count(userId, "DAY", d.year) % Regelwerk30.WOCHE_SCHWELLE == 0) {
            award(userId, "WEEK", d, now)
            out += userId to "WEEK"
            if (count(userId, "WEEK", d.year) % Regelwerk30.MONAT_SCHWELLE == 0) {
                award(userId, "MONTH", d, now)
                out += userId to "MONTH"
            }
        }
        return out
    }

    /**
     * Nieser des Jahres (SPEC 5.9): am 31.12. alle mit den meisten Tagessiegen, vorher nur, sobald der Erste nicht
     * mehr einzuholen ist (Vorsprung größer als die noch offenen Tage). Liefert die neu gekürten Sieger.
     */
    private fun checkYear(d: LocalDate, now: Long): List<Int> {
        val year = d.year
        if (!Awards.selectAll().where { (Awards.year eq year) and (Awards.kind eq "YEAR") }.empty()) return emptyList()
        val wins = Awards.selectAll().where { (Awards.year eq year) and (Awards.kind eq "DAY") }
            .groupingBy { it[Awards.userId] }.eachCount()
        if (wins.isEmpty()) return emptyList()
        val sorted = wins.entries.sortedByDescending { it.value }
        val first = sorted[0].value
        val second = sorted.getOrNull(1)?.value ?: 0
        val lastDay = LocalDate.of(year, 12, 31)
        val remaining = ChronoUnit.DAYS.between(d, lastDay)
        val chosen = when {
            remaining <= 0 -> sorted.filter { it.value == first }.map { it.key }
            first - second > remaining -> listOf(sorted[0].key)
            else -> emptyList()
        }
        chosen.forEach { award(it, "YEAR", d, now) }
        return chosen
    }

    /** Schlagzeile aus den Vorlagen (Anhang B). Gleicher Tag, gleiche Schlagzeile. */
    private fun headline(
        d: LocalDate,
        users: Map<Int, User>,
        winners: Set<Int>,
        yearWinners: List<Int>,
    ): String {
        val ds = d.toString()
        val name = { id: Int -> users[id]?.name ?: "?" }
        val valid = Sneezes.selectAll().where { Sneezes.day eq ds }
            .filter { it[Sneezes.status] == SneezeStatus.ACTIVE.name && it[Sneezes.witnessId] != null }
        val total = valid.size
        val redeemers = StampRedemptions.selectAll().where { StampRedemptions.day eq ds }.map { it[StampRedemptions.userId] }.toSet()
        val struck = Requests.selectAll().where { (Requests.day eq ds) and (Requests.kind eq "OBJECTION") and (Requests.status eq "ACCEPTED") }.toList()
        val start = d.atStartOfDay(app.zone()).toInstant().toEpochMilli()
        val end = d.plusDays(1).atStartOfDay(app.zone()).toInstant().toEpochMilli()
        val newVersion = RuleVersions.selectAll().firstOrNull { it[RuleVersions.validFrom] in start until end && it[RuleVersions.createdByRequestId] != null }
        val newcomers = users.values.filter { it.swornAt != null && it.swornAt in start until end }
        val w = winners.toList()
        return when {
            yearWinners.isNotEmpty() -> "Es ist amtlich: ${yearWinners.joinToString(" und ") { name(it) }} ist Nieser des Jahres ${d.year}"
            newVersion != null -> "Neue Fassung ${newVersion[RuleVersions.version]}: Das Regelwerk wächst"
            struck.isNotEmpty() -> {
                val sneezeId = struck.first()[Requests.targetUserId]
                "Einspruch stattgegeben: Nieser von ${sneezeId?.let(name) ?: "?"} amtlich gestrichen"
            }
            total == 0 && newcomers.isNotEmpty() -> "Neuzugang vereidigt: ${newcomers.joinToString { it.name }}"
            total == 0 -> "Ruhe im Amt. Keine besonderen Vorkommnisse."
            Calendar.isFriday13(d) -> "Freitag, der 13.: Die Katze niest mit"
            w.size > 1 -> "Gleichstand im Amt: ${w.joinToString(" und ") { name(it) }} teilen sich den Tagessieg"
            w.size == 1 && w[0] in redeemers -> "Stempelkarte eingelöst: ${name(w[0])} sichert sich den Tagessieg"
            total >= 10 -> {
                val officeId = valid.mapNotNull { it[Sneezes.sneezerOfficeId] }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
                val office = officeId?.let { id -> Offices.selectAll().where { Offices.id eq id }.singleOrNull()?.get(Offices.name) } ?: "Home-Office"
                "Pollenalarm in $office: $total Nieser an einem Tag"
            }
            w.size == 1 -> {
                val n = Awards.selectAll().where { (Awards.userId eq w[0]) and (Awards.kind eq "DAY") and (Awards.year eq d.year) }.count()
                "${name(w[0])} niest sich zum $n. Tagessieg"
            }
            else -> "Viel Nase, wenig Wertung: Heute kein Nieser des Tages"
        }
    }
}
