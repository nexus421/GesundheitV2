package nieserverwaltung.service

import nieserverwaltung.App
import nieserverwaltung.User
import nieserverwaltung.UserStatus
import nieserverwaltung.db.Awards
import nieserverwaltung.db.Exclusions
import nieserverwaltung.db.Requests
import nieserverwaltung.db.Sneezes
import nieserverwaltung.db.Users
import nieserverwaltung.domain.Rank
import nieserverwaltung.domain.Ranks
import nieserverwaltung.domain.SneezeStatus
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.time.Instant
import java.time.LocalDate

/** Eintrag im Personalverzeichnis (SPEC 8). */
data class DirectoryEntry(val user: User, val valid: Int, val rank: Rank, val expired: Boolean)

/** Personalakte einer Person: Ausweisdaten, Laufbahn und Statistik (SPEC 8, Akte). */
data class PersonnelRecord(
    val user: User,
    val valid: Int,
    val rank: Rank,
    val next: Rank?,
    val swornDay: LocalDate?,
    val serviceYears: Int,
    /** Noch keine Unterschrift unter die aktuelle Hauptfassung: Ausweis abgelaufen (SPEC 4). */
    val expired: Boolean,
    val signedVersion: String?,
    val hasSignature: Boolean,
    val place: String,
    val dayWins: Int,
    val weeks: Int,
    val months: Int,
    val yearTitles: List<Int>,
    val doubles: Int,
    val witnessed: Int,
    val favouriteHour: Int?,
    val objectionsFiled: Int,
    val objectionsLost: Int,
    val withdrawn: Int,
) {
    val honorific: String? get() = if (user.isAdmin) Ranks.ADMIN_TITLE else null
}

/** Personalverzeichnis, Akten und Dienstgrade (SPEC 5.11, 8). */
class Personnel(private val app: App) {
    private val db get() = app.db

    /** Sichtbar sind vereidigte, nicht gelöschte Accounts. Gesperrte bleiben sichtbar, ihr Ausweis ruht. */
    private fun visible(u: User) = u.isSworn && u.status != UserStatus.DELETED

    /** Gültige Nieser je Person bis einschließlich [until] (ohne Ausschlusstage, §5.2). Nur in Transaktionen. */
    internal fun validCounts(until: LocalDate? = null): Map<Int, Int> {
        val excluded = Exclusions.selectAll().map { it[Exclusions.userId] to it[Exclusions.day] }.toSet()
        return Sneezes.selectAll()
            .filter { isValid(it) && (until == null || it[Sneezes.day] <= until.toString()) }
            .filter { (it[Sneezes.userId] to it[Sneezes.day]) !in excluded }
            .groupingBy { it[Sneezes.userId] }.eachCount()
    }

    private fun isValid(r: ResultRow) = r[Sneezes.status] == SneezeStatus.ACTIVE.name && r[Sneezes.witnessId] != null

    /** Dienstgrad je Person (alle Accounts), für Kacheln und Listen. */
    fun ranks(): Map<Int, Rank> = db.read { validCounts().mapValues { Ranks.of(it.value) } }

    fun directory(): List<DirectoryEntry> {
        val all = app.accounts.all().filter(::visible)
        val counts = db.read { validCounts() }
        return all.map { u ->
            val n = counts[u.id] ?: 0
            DirectoryEntry(u, n, Ranks.of(n), app.rules.needsResign(u))
        }.sortedWith(compareByDescending<DirectoryEntry> { it.valid }.thenBy { it.user.name.lowercase() })
    }

    /** Akte oder null, wenn es die Person nicht gibt oder sie nicht sichtbar ist. */
    fun record(userId: Int): PersonnelRecord? {
        val u = app.accounts.byId(userId)?.takeIf(::visible) ?: return null
        val zone = app.zone()
        val today = app.today()
        val places = app.places.list()
        val signatures = app.rules.signatures().filter { it.userId == u.id }
        val expired = app.rules.needsResign(u)
        return db.read {
            val n = validCounts()[u.id] ?: 0
            val mine = Sneezes.selectAll().where { Sneezes.userId eq u.id }.toList()
            val excludedDays = Exclusions.selectAll().where { Exclusions.userId eq u.id }.map { it[Exclusions.day] }.toSet()
            val valid = mine.filter { isValid(it) && it[Sneezes.day] !in excludedDays }
            val awards = Awards.selectAll().where { Awards.userId eq u.id }.toList()
            val objections = Requests.selectAll().where { (Requests.createdBy eq u.id) }.filter { it[Requests.kind] == "OBJECTION" }
            val swornDay = u.swornAt?.let { LocalDate.ofInstant(Instant.ofEpochMilli(it), zone) }
            PersonnelRecord(
                user = u,
                valid = n,
                rank = Ranks.of(n),
                next = Ranks.next(n),
                swornDay = swornDay,
                serviceYears = swornDay?.let { Ranks.serviceYears(it, today) } ?: 0,
                expired = expired,
                signedVersion = signatures.lastOrNull()?.version,
                hasSignature = signatures.any { it.hasImage },
                place = if (u.workHomeOffice || u.workOfficeId != null) places.workplaceLabel(u.workOfficeId, u.workHomeOffice) else "nicht gemeldet",
                dayWins = awards.count { it[Awards.kind] == "DAY" },
                weeks = awards.count { it[Awards.kind] == "WEEK" },
                months = awards.count { it[Awards.kind] == "MONTH" },
                yearTitles = awards.filter { it[Awards.kind] == "YEAR" }.map { it[Awards.year] }.sorted(),
                doubles = valid.count { it[Sneezes.weight] == 2 },
                witnessed = Sneezes.selectAll().where { Sneezes.witnessId eq u.id }.count { isValid(it) && it[Sneezes.userId] != u.id },
                favouriteHour = valid.groupingBy { Instant.ofEpochMilli(it[Sneezes.createdAt]).atZone(zone).hour }.eachCount()
                    .maxWithOrNull(compareBy<Map.Entry<Int, Int>> { it.value }.thenByDescending { it.key })?.key,
                objectionsFiled = objections.size,
                objectionsLost = objections.count { it[Requests.status] == "REJECTED" },
                withdrawn = mine.count { it[Sneezes.status] == SneezeStatus.WITHDRAWN.name },
            )
        }
    }

    /** Beförderungen durch den Nieser-Tag [d]: Person und neu erreichter Dienstgrad (für das Amtsblatt). */
    internal fun promotionsOn(d: LocalDate): List<Pair<Int, Rank>> {
        val before = validCounts(d.minusDays(1))
        val after = validCounts(d)
        return after.flatMap { (id, n) -> Ranks.promotions(before[id] ?: 0, n).map { id to it } }
    }

    /** Alle sichtbaren Personen mit Dienstjubiläum am Tag [d] und ihren Dienstjahren. Nur in Transaktionen. */
    internal fun jubileesOn(d: LocalDate): List<Pair<User, Int>> {
        val zone = app.zone()
        return Users.selectAll().map(User::from).filter(::visible).mapNotNull { u ->
            val sworn = LocalDate.ofInstant(Instant.ofEpochMilli(u.swornAt!!), zone)
            if (Ranks.isJubilee(sworn, d)) u to Ranks.serviceYears(sworn, d) else null
        }.sortedBy { it.first.name.lowercase() }
    }
}
