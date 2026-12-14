package nieserverwaltung.service

import nieserverwaltung.App
import nieserverwaltung.User
import nieserverwaltung.db.Awards
import nieserverwaltung.db.DayClosures
import nieserverwaltung.db.DayResults
import nieserverwaltung.db.Gazettes
import nieserverwaltung.db.Requests
import nieserverwaltung.db.RuleVersions
import nieserverwaltung.db.Sneezes
import nieserverwaltung.db.Users
import nieserverwaltung.domain.SneezeStatus
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.like
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.time.Instant
import java.time.LocalDate

data class RankRow(val user: User, val wins: Int, val points: Int, val weeks: Int, val months: Int, val yearTitle: Boolean)

data class Curiosity(val label: String, val value: String, val paragraph: String? = null)

data class YearStatus(
    val year: Int,
    /** Sieger, sobald feststehend (vorzeitig garantiert oder nach dem 31.12.). */
    val winners: List<User>,
    val awardedAt: Instant?,
)

data class GazetteEntry(
    val day: LocalDate,
    val headline: String,
    val winners: List<Pair<User, Int>>,
    val total: Int,
    val top: List<Pair<User, Int>>,
    val verdicts: List<RequestView>,
    val badges: List<Pair<User, String>>,
    val newcomers: List<User>,
    val newVersions: List<String>,
    /** Dienstjubiläen des Tages mit vollen Dienstjahren (SPEC 5.10). */
    val jubilees: List<Pair<User, Int>> = emptyList(),
    /** Beförderungen des Tages: Person und neuer Dienstgrad (SPEC 5.11). */
    val promotions: List<Pair<User, String>> = emptyList(),
) {
    val quiet get() = total == 0 && verdicts.isEmpty() && newcomers.isEmpty() && newVersions.isEmpty() && jubilees.isEmpty() && promotions.isEmpty()
}

/** Ruhmeshalle (SPEC 8), Nieser des Jahres (5.9) und Amtsblatt (5.10). */
class HallService(private val app: App) {
    private val db get() = app.db

    fun years(): List<Int> = db.read {
        val ys = DayResults.selectAll().map { it[DayResults.day].substring(0, 4).toInt() }.toMutableSet()
        ys += app.today().year
        ys.sortedDescending()
    }

    /** Jahresrangliste nach Tagessiegen, dann Punkten (SPEC 8). */
    fun ranking(year: Int): List<RankRow> = db.read {
        val users = Users.selectAll().map(User::from).associateBy { it.id }
        val results = DayResults.selectAll().where { DayResults.day like "$year-%" }.toList()
        val awards = Awards.selectAll().where { Awards.year eq year }.toList()
        val ids = (results.map { it[DayResults.userId] } + awards.map { it[Awards.userId] }).toSet()
        ids.mapNotNull { id ->
            val u = users[id] ?: return@mapNotNull null
            val mine = results.filter { it[DayResults.userId] == id }
            val aw = awards.filter { it[Awards.userId] == id }.map { it[Awards.kind] }
            RankRow(
                user = u,
                wins = mine.count { it[DayResults.isWinner] },
                points = mine.sumOf { it[DayResults.points] },
                weeks = aw.count { it == "WEEK" },
                months = aw.count { it == "MONTH" },
                yearTitle = "YEAR" in aw,
            )
        }.filter { it.wins > 0 || it.points != 0 || it.user.isActive }
            .sortedWith(compareByDescending<RankRow> { it.wins }.thenByDescending { it.points }.thenBy { it.user.name.lowercase() })
    }

    fun yearStatus(year: Int): YearStatus = db.read {
        val users = Users.selectAll().map(User::from).associateBy { it.id }
        val aw = Awards.selectAll().where { (Awards.year eq year) and (Awards.kind eq "YEAR") }.toList()
        YearStatus(year, aw.mapNotNull { users[it[Awards.userId]] }, aw.minOfOrNull { it[Awards.createdAt] }?.let(Instant::ofEpochMilli))
    }

    /** Kuriositäten des Jahres (SPEC 8). */
    fun curiosities(year: Int): List<Curiosity> = db.read {
        val zone = app.zone()
        val users = Users.selectAll().map(User::from).associateBy { it.id }
        fun name(id: Int) = users[id]?.name ?: "?"
        val valid = Sneezes.selectAll().where { Sneezes.day like "$year-%" }
            .filter { it[Sneezes.status] == SneezeStatus.ACTIVE.name && it[Sneezes.witnessId] != null }
        val out = mutableListOf<Curiosity>()
        valid.groupingBy { Instant.ofEpochMilli(it[Sneezes.createdAt]).atZone(zone).hour }.eachCount().maxByOrNull { it.value }?.let {
            out += Curiosity("Häufigste Nies-Stunde", "%02d bis %02d Uhr (%d Nieser)".format(it.key, (it.key + 1) % 24, it.value))
        }
        val wins = Awards.selectAll().where { (Awards.year eq year) and (Awards.kind eq "DAY") }.toList()
        wins.groupBy { it[Awards.userId] }.mapValues { (_, rows) ->
            val days = rows.mapNotNull { it[Awards.day]?.let(LocalDate::parse) }.sorted()
            var best = 0
            var run = 0
            var prev: LocalDate? = null
            for (d in days) {
                run = if (prev != null && prev.plusDays(1) == d) run + 1 else 1
                best = maxOf(best, run)
                prev = d
            }
            best
        }.maxByOrNull { it.value }?.let { out += Curiosity("Längste Serie an Tagessiegen", "${name(it.key)}: ${it.value} Tage am Stück", "8.1") }
        valid.mapNotNull { it[Sneezes.witnessId] }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.let {
            out += Curiosity("Zeuge des Jahres", "${name(it.key)}: ${it.value} Bestätigungen", "3.3")
        }
        valid.filter { it[Sneezes.weight] == 2 }.groupingBy { it[Sneezes.userId] }.eachCount().maxByOrNull { it.value }?.let {
            out += Curiosity("Meiste Doppelnieser", "${name(it.key)}: ${it.value}", "3.4.1")
        }
        Requests.selectAll().where { (Requests.kind eq "OBJECTION") and (Requests.caseYear eq year) }
            .groupingBy { it[Requests.createdBy] }.eachCount().maxByOrNull { it.value }?.let {
                out += Curiosity("Meiste Einsprüche", "${name(it.key)}: ${it.value}", "4.3")
            }
        out
    }

    /** Vorjahre mit ihren Siegern. */
    fun pastYears(): List<YearStatus> = years().filter { it < app.today().year }.map { yearStatus(it) }

    // ---------- Amtsblatt ----------

    fun gazettes(limit: Int = 30): List<GazetteEntry> {
        val heads = db.read {
            Gazettes.selectAll().orderBy(Gazettes.day to SortOrder.DESC).limit(limit).map { LocalDate.parse(it[Gazettes.day]) to it[Gazettes.headline] }
        }
        return heads.map { (d, h) -> gazette(d, h) }
    }

    fun gazette(d: LocalDate, headline: String): GazetteEntry {
        val verdicts = app.requests.decidedFor(d)
        return db.read {
            val zone = app.zone()
            val users = Users.selectAll().map(User::from).associateBy { it.id }
            val results = DayResults.selectAll().where { DayResults.day eq d.toString() }.toList()
            val start = d.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            GazetteEntry(
                day = d,
                headline = headline,
                winners = results.filter { it[DayResults.isWinner] }.mapNotNull { r -> users[r[DayResults.userId]]?.let { it to r[DayResults.points] } },
                total = Sneezes.selectAll().where { Sneezes.day eq d.toString() }
                    .count { it[Sneezes.status] == SneezeStatus.ACTIVE.name && it[Sneezes.witnessId] != null },
                top = results.sortedByDescending { it[DayResults.points] }.filter { it[DayResults.points] > 0 }.take(3)
                    .mapNotNull { r -> users[r[DayResults.userId]]?.let { it to r[DayResults.points] } },
                verdicts = verdicts,
                badges = Awards.selectAll().where { (Awards.day eq d.toString()) and (Awards.kind neq "DAY") }
                    .mapNotNull { r -> users[r[Awards.userId]]?.let { it to badgeName(r[Awards.kind]) } },
                newcomers = users.values.filter { u -> u.swornAt != null && u.swornAt in start until end }.sortedBy { it.swornAt },
                newVersions = RuleVersions.selectAll().filter { it[RuleVersions.validFrom] in start until end && it[RuleVersions.minor] + it[RuleVersions.major] > 2 }
                    .map { it[RuleVersions.version] },
                jubilees = app.personnel.jubileesOn(d),
                promotions = app.personnel.promotionsOn(d).mapNotNull { (id, rank) -> users[id]?.let { it to rank.title } }
                    .sortedBy { it.first.name.lowercase() },
            )
        }
    }

    fun lastClosedDay(): LocalDate? = db.read {
        DayClosures.selectAll().orderBy(DayClosures.day to SortOrder.DESC).limit(1).singleOrNull()?.let { LocalDate.parse(it[DayClosures.day]) }
    }

    companion object {
        fun badgeName(kind: String) = when (kind) {
            "DAY" -> "Nieser des Tages"
            "WEEK" -> "Nieser der Woche"
            "MONTH" -> "Nieser des Monats"
            "YEAR" -> "Nieser des Jahres"
            else -> kind
        }
    }
}
