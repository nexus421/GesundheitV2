package nieserverwaltung.service

import nieserverwaltung.App
import nieserverwaltung.User
import nieserverwaltung.UserError
import nieserverwaltung.db.Awards
import nieserverwaltung.db.DayClosures
import nieserverwaltung.db.Exclusions
import nieserverwaltung.db.Requests
import nieserverwaltung.db.Sneezes
import nieserverwaltung.db.StampRedemptions
import nieserverwaltung.db.Users
import nieserverwaltung.domain.Calendar
import nieserverwaltung.domain.DayInput
import nieserverwaltung.domain.DayScore
import nieserverwaltung.domain.Ranks
import nieserverwaltung.domain.StampCard
import nieserverwaltung.domain.Scoring
import nieserverwaltung.domain.SneezeFact
import nieserverwaltung.domain.SneezeStatus
import nieserverwaltung.domain.WitnessKind
import nieserverwaltung.domain.Witnessing
import nieserverwaltung.domain.Workplace
import nieserverwaltung.nextCounter
import nieserverwaltung.officeSiteMap
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

fun caseNo(year: Int, seq: Int) = "%d/%04d".format(year, seq)

sealed interface ReportOutcome {
    data class NeedsChoice(val sneezer: User, val weight: Int, val options: List<WitnessKind>) : ReportOutcome
    data class Booked(
        val sneezeId: Int,
        val caseNo: String,
        val sneezer: User,
        val weight: Int,
        val unconfirmed: Boolean,
    ) : ReportOutcome
}

sealed interface ConfirmOutcome {
    data class NeedsChoice(val sneezeId: Int, val sneezer: User, val options: List<WitnessKind>) : ConfirmOutcome
    data class Done(val sneezer: User, val caseNo: String) : ConfirmOutcome
}

data class Tile(
    val user: User,
    val score: DayScore,
    val place: String,
    val card: StampCard,
    val redeemedToday: Int,
    val birthday: Boolean,
    val crown: Boolean,
    val excluded: Boolean,
    val pending: Int,
    /** Dienstgrad nach allen gültigen Niesern (SPEC 5.11). */
    val rank: String = "",
)

/** Unbestätigter Nieser. [place] ist der Arbeitsort beim Melden, nach ihm richtet sich die Zeugenfrage (SPEC 5.3). */
data class PendingSneeze(val id: Int, val caseNo: String, val sneezer: User, val createdAt: Instant, val weight: Int, val place: String)

data class ProtocolEntry(
    val id: Int,
    val caseNo: String,
    val time: Instant,
    val sneezer: String,
    /** Die niesende Person, für den Link auf ihre Akte. */
    val sneezerUser: User?,
    val reporter: String,
    val witness: String?,
    val witnessKind: WitnessKind?,
    val weight: Int,
    val status: SneezeStatus,
)

data class TodayView(
    val day: LocalDate,
    val friday13: Boolean,
    val birthdayNames: List<String>,
    val tiles: List<Tile>,
    val pending: List<PendingSneeze>,
    val protocol: List<ProtocolEntry>,
    val crownDay: LocalDate?,
)

/** Nieser melden, rückgängig machen, bezeugen; Heute-Ansicht (SPEC 5.2, 5.3, 5.6). */
class SneezeService(private val app: App) {
    companion object {
        /** Rückgängig-Frist laut SPEC 5.2, so lange steht auch der Knopf im Toast. */
        val UNDO_SHOWN: Duration = Duration.ofSeconds(30)

        /** Die Frist plus etwas Luft für langsame Netze. */
        val UNDO_WINDOW: Duration = UNDO_SHOWN.plusSeconds(2)
    }

    private val db get() = app.db

    fun report(reporter: User, sneezerId: Int, requestedWeight: Int, kind: WitnessKind?): ReportOutcome {
        val today = app.today()
        val outcome = db.write {
            val sneezer = Users.selectAll().where { Users.id eq sneezerId }.singleOrNull()?.let(User::from)
            if (sneezer == null || !sneezer.isActive || !sneezer.isSworn) throw UserError("Für diese Person kann kein Nieser gemeldet werden.")
            if (isExcluded(sneezer.id, today)) throw UserError("${sneezer.name} ist heute ausgeschlossen (§5.2).")
            val sites = officeSiteMap()
            val sneezerWp = sneezer.workplace(sites) ?: throw UserError("${sneezer.name} hat keinen gültigen Arbeitsort.")
            val reporterWp = reporter.workplace(sites) ?: throw UserError("Bitte zuerst Ihren Arbeitsort wählen.")
            val self = sneezer.id == reporter.id
            val chosen: WitnessKind? = if (self) {
                null
            } else {
                val options = Witnessing.options(sneezerWp, reporterWp)
                when {
                    kind == null && Witnessing.needsDialog(options) -> return@write ReportOutcome.NeedsChoice(sneezer, requestedWeight, options)
                    kind == null -> options.single()
                    kind !in options -> throw UserError("Diese Aussage passt nicht zu den Arbeitsorten.")
                    else -> kind
                }
            }
            val weight = if (requestedWeight == 2) 2 else 1
            val now = app.clock.millis()
            val seq = nextCounter("sneeze:${today.year}").toInt()
            val id = Sneezes.insert {
                it[caseYear] = today.year
                it[caseSeq] = seq
                it[day] = today.toString()
                it[userId] = sneezer.id
                it[reporterId] = reporter.id
                it[Sneezes.weight] = weight
                it[createdAt] = now
                it[sneezerOfficeId] = (sneezerWp as? Workplace.Office)?.officeId
                it[sneezerHome] = sneezerWp is Workplace.HomeOffice
                it[reporterOfficeId] = (reporterWp as? Workplace.Office)?.officeId
                it[reporterHome] = reporterWp is Workplace.HomeOffice
                if (chosen != null) {
                    it[witnessId] = reporter.id
                    it[witnessOfficeId] = (reporterWp as? Workplace.Office)?.officeId
                    it[witnessHome] = reporterWp is Workplace.HomeOffice
                    it[witnessKind] = chosen.name
                    it[witnessedAt] = now
                }
                it[status] = SneezeStatus.ACTIVE.name
            }[Sneezes.id]
            ReportOutcome.Booked(id, caseNo(today.year, seq), sneezer, weight, chosen == null)
        }
        if (outcome is ReportOutcome.Booked) app.events.todayChanged()
        return outcome
    }

    /** Nur die meldende Person, nur kurz nach dem Melden; der Nieser wird endgültig gelöscht. */
    fun undo(user: User, sneezeId: Int) {
        db.write {
            val row = Sneezes.selectAll().where { Sneezes.id eq sneezeId }.singleOrNull() ?: throw UserError("Unbekannter Vorgang.")
            if (row[Sneezes.reporterId] != user.id) throw UserError("Rückgängig machen kann nur, wer gemeldet hat.")
            if (row[Sneezes.status] != SneezeStatus.ACTIVE.name) throw UserError("Dieser Nieser ist nicht mehr aktiv.")
            if (app.clock.millis() - row[Sneezes.createdAt] > UNDO_WINDOW.toMillis()) {
                throw UserError("Die Frist ist abgelaufen. Eine Korrektur geht jetzt nur noch per Einspruch.")
            }
            Sneezes.deleteWhere { Sneezes.id eq sneezeId }
        }
        app.events.todayChanged()
    }

    /**
     * Zieht eine eigene Selbstmeldung zurück, solange sie niemand bezeugt hat (SPEC 5.3). Der Nieser bleibt als
     * „zurückgezogen“ im Protokoll und zählt nicht. Die Prüfung läuft in derselben Transaktion wie die Änderung,
     * ein gleichzeitiges „Gesundheit!“ gewinnt also entweder ganz oder gar nicht.
     */
    fun withdraw(user: User, sneezeId: Int): String {
        val today = app.today()
        val nr = db.write {
            val row = Sneezes.selectAll().where { Sneezes.id eq sneezeId }.singleOrNull() ?: throw UserError("Unbekannter Vorgang.")
            if (row[Sneezes.userId] != user.id || row[Sneezes.reporterId] != user.id) {
                throw UserError("Zurückziehen kann nur, wer sich selbst gemeldet hat.")
            }
            if (row[Sneezes.status] != SneezeStatus.ACTIVE.name) throw UserError("Dieser Nieser ist nicht mehr aktiv.")
            if (row[Sneezes.witnessId] != null) throw UserError("Dieser Nieser ist schon bezeugt. Eine Korrektur geht nur noch per Einspruch.")
            if (row[Sneezes.day] != today.toString()) throw UserError("Zurückziehen geht nur am selben Tag.")
            val changed = Sneezes.update({ (Sneezes.id eq sneezeId) and (Sneezes.status eq SneezeStatus.ACTIVE.name) and Sneezes.witnessId.isNull() }) {
                it[status] = SneezeStatus.WITHDRAWN.name
            }
            if (changed != 1) throw UserError("Dieser Nieser ist schon bezeugt. Eine Korrektur geht nur noch per Einspruch.")
            caseNo(row[Sneezes.caseYear], row[Sneezes.caseSeq])
        }
        app.events.todayChanged()
        return nr
    }

    fun confirm(user: User, sneezeId: Int, kind: WitnessKind?): ConfirmOutcome {
        val today = app.today()
        val outcome = db.write {
            val row = Sneezes.selectAll().where { Sneezes.id eq sneezeId }.singleOrNull() ?: throw UserError("Unbekannter Vorgang.")
            if (row[Sneezes.day] != today.toString()) throw UserError("Bestätigen geht nur am selben Tag.")
            if (row[Sneezes.status] != SneezeStatus.ACTIVE.name) throw UserError("Dieser Nieser ist nicht mehr aktiv.")
            if (row[Sneezes.witnessId] != null) throw UserError("Dieser Nieser ist schon bezeugt.")
            if (row[Sneezes.userId] == user.id) throw UserError("Wer selbst niest, kann sich nicht selbst bezeugen.")
            val sneezer = Users.selectAll().where { Users.id eq row[Sneezes.userId] }.single().let(User::from)
            val sites = officeSiteMap()
            val sneezerWp = snapshotWorkplace(row, sites) ?: throw UserError("Der Arbeitsort des Niesers ist unbekannt.")
            val witnessWp = user.workplace(sites) ?: throw UserError("Bitte zuerst Ihren Arbeitsort wählen.")
            val options = Witnessing.options(sneezerWp, witnessWp)
            val chosen = when {
                kind == null && Witnessing.needsDialog(options) -> return@write ConfirmOutcome.NeedsChoice(sneezeId, sneezer, options)
                kind == null -> options.single()
                kind !in options -> throw UserError("Diese Aussage passt nicht zu den Arbeitsorten.")
                else -> kind
            }
            val changed = Sneezes.update({ (Sneezes.id eq sneezeId) and (Sneezes.status eq SneezeStatus.ACTIVE.name) and Sneezes.witnessId.isNull() }) {
                it[witnessId] = user.id
                it[witnessOfficeId] = (witnessWp as? Workplace.Office)?.officeId
                it[witnessHome] = witnessWp is Workplace.HomeOffice
                it[witnessKind] = chosen.name
                it[witnessedAt] = app.clock.millis()
            }
            if (changed != 1) throw UserError("Dieser Nieser ist nicht mehr offen.")
            ConfirmOutcome.Done(sneezer, caseNo(row[Sneezes.caseYear], row[Sneezes.caseSeq]))
        }
        if (outcome is ConfirmOutcome.Done) app.events.todayChanged()
        return outcome
    }

    private fun snapshotWorkplace(row: ResultRow, sites: Map<Int, Int>): Workplace? = when {
        row[Sneezes.sneezerHome] -> Workplace.HomeOffice
        else -> row[Sneezes.sneezerOfficeId]?.let { o -> sites[o]?.let { Workplace.Office(o, it) } }
    }

    // ---------- Gemeinsame Abfragen (nur in Transaktionen) ----------

    private fun isValidRow(r: ResultRow) = r[Sneezes.status] == SneezeStatus.ACTIVE.name && r[Sneezes.witnessId] != null

    /** Stempelkarte im Jahr [year]: gültige Doppelnieser und eingelöste Karten dieses Jahres (§3.4.1 bis §3.4.3). */
    internal fun stampCard(userId: Int, year: Int): StampCard {
        val range = { col: org.jetbrains.exposed.v1.core.Column<String> -> (col greaterEq "$year-01-01") and (col lessEq "$year-12-31") }
        val excluded = Exclusions.selectAll().where { (Exclusions.userId eq userId) and range(Exclusions.day) }.map { it[Exclusions.day] }.toSet()
        val stamps = Sneezes.selectAll().where { (Sneezes.userId eq userId) and (Sneezes.weight eq 2) and range(Sneezes.day) }
            .count { isValidRow(it) && it[Sneezes.day] !in excluded }
        val redeemed = StampRedemptions.selectAll().where { (StampRedemptions.userId eq userId) and range(StampRedemptions.day) }.count().toInt()
        return StampCard(stamps, app.stampCard, redeemed)
    }

    /**
     * Löst eine volle Stempelkarte für heute ein (§3.4.2): nur mit Arbeitsort, nicht ausgeschlossen und mit mindestens
     * einem eigenen gültigen Nieser heute.
     */
    fun redeem(user: User) {
        val today = app.today()
        db.write {
            val u = Users.selectAll().where { Users.id eq user.id }.single().let(User::from)
            if (u.workplace(officeSiteMap()) == null) throw UserError("Bitte zuerst Ihren Arbeitsort wählen.")
            if (isExcluded(u.id, today)) throw UserError("Sie sind heute ausgeschlossen (§5.2).")
            val hasValid = Sneezes.selectAll().where { (Sneezes.userId eq u.id) and (Sneezes.day eq today.toString()) }.any(::isValidRow)
            if (!hasValid) throw UserError("Einlösen geht erst nach einem eigenen gültigen Nieser am selben Tag (§3.4.2).")
            if (stampCard(u.id, today.year).available < 1) throw UserError("Keine volle Stempelkarte vorhanden.")
            StampRedemptions.insert {
                it[userId] = u.id
                it[day] = today.toString()
                it[createdAt] = app.clock.millis()
            }
        }
        app.events.todayChanged()
    }

    internal fun isExcluded(userId: Int, day: LocalDate): Boolean =
        !Exclusions.selectAll().where { (Exclusions.userId eq userId) and (Exclusions.day eq day.toString()) }.empty()

    /** Eingaben der Punkteberechnung für alle Personen eines Tages. */
    internal fun dayInputs(day: LocalDate, users: List<User>): Map<Int, DayInput> {
        val d = day.toString()
        val sneezes = Sneezes.selectAll().where { Sneezes.day eq d }.toList()
        val accepted = Requests.selectAll().where { (Requests.day eq d) and (Requests.status eq "ACCEPTED") }.toList()
        val excluded = Exclusions.selectAll().where { Exclusions.day eq d }.map { it[Exclusions.userId] }.toSet()
        val redemptions = StampRedemptions.selectAll().where { StampRedemptions.day eq d }.map { it[StampRedemptions.userId] }
        val friday13 = Calendar.isFriday13(day)
        return users.associate { u ->
            u.id to DayInput(
                sneezes = sneezes.filter { it[Sneezes.userId] == u.id }.map {
                    SneezeFact(it[Sneezes.weight] == 2, SneezeStatus.valueOf(it[Sneezes.status]), it[Sneezes.witnessId] != null)
                },
                tissue = accepted.any { it[Requests.kind] == "TISSUE" && it[Requests.targetUserId] == u.id },
                excluded = u.id in excluded,
                friday13 = friday13,
                birthday = Calendar.isBirthday(u.birthMonth, u.birthDay, day),
                sabotageGained = accepted.count { it[Requests.kind] == "SABOTAGE" && it[Requests.createdBy] == u.id },
                sabotageLost = accepted.count { it[Requests.kind] == "SABOTAGE" && it[Requests.targetUserId] == u.id },
                redeemed = redemptions.count { it == u.id },
            )
        }
    }

    // ---------- Heute-Ansicht ----------

    fun today(viewer: User): TodayView {
        val day = app.today()
        val places = app.places.list()
        return db.read {
            val users = Users.selectAll().map(User::from)
            val byId = users.associateBy { it.id }
            val players = users.filter { it.isActive && it.isSworn }
            val inputs = dayInputs(day, players)
            val crownDay = DayClosures.selectAll().orderBy(DayClosures.day, SortOrder.DESC).limit(1).singleOrNull()
                ?.let { LocalDate.parse(it[DayClosures.day]) }
            val crowned = crownDay?.let { cd ->
                Awards.selectAll().where { (Awards.kind eq "DAY") and (Awards.day eq cd.toString()) }.map { it[Awards.userId] }.toSet()
            } ?: emptySet()
            val rows = Sneezes.selectAll().where { Sneezes.day eq day.toString() }.orderBy(Sneezes.createdAt, SortOrder.DESC).toList()
            val counts = app.personnel.validCounts()
            val tiles = players.map { u ->
                val input = inputs.getValue(u.id)
                Tile(
                    user = u,
                    score = Scoring.score(input),
                    place = places.short(u.workOfficeId, u.workHomeOffice),
                    card = stampCard(u.id, day.year),
                    redeemedToday = input.redeemed,
                    birthday = input.birthday,
                    crown = u.id in crowned,
                    excluded = input.excluded,
                    pending = rows.count { it[Sneezes.userId] == u.id && it[Sneezes.witnessId] == null && it[Sneezes.status] == "ACTIVE" },
                    rank = Ranks.of(counts[u.id] ?: 0).title,
                )
            }.sortedWith(compareByDescending<Tile> { it.score.points }.thenBy { it.user.name.lowercase() })
            val pending = rows.filter { it[Sneezes.witnessId] == null && it[Sneezes.status] == SneezeStatus.ACTIVE.name }
                .map {
                    PendingSneeze(
                        it[Sneezes.id], caseNo(it[Sneezes.caseYear], it[Sneezes.caseSeq]), byId.getValue(it[Sneezes.userId]),
                        Instant.ofEpochMilli(it[Sneezes.createdAt]), it[Sneezes.weight],
                        places.short(it[Sneezes.sneezerOfficeId], it[Sneezes.sneezerHome]),
                    )
                }
            val protocol = rows.map {
                ProtocolEntry(
                    id = it[Sneezes.id],
                    caseNo = caseNo(it[Sneezes.caseYear], it[Sneezes.caseSeq]),
                    time = Instant.ofEpochMilli(it[Sneezes.createdAt]),
                    sneezer = byId[it[Sneezes.userId]]?.name ?: "?",
                    sneezerUser = byId[it[Sneezes.userId]],
                    reporter = byId[it[Sneezes.reporterId]]?.name ?: "?",
                    witness = it[Sneezes.witnessId]?.let { w -> byId[w]?.name },
                    witnessKind = it[Sneezes.witnessKind]?.let(WitnessKind::valueOf),
                    weight = it[Sneezes.weight],
                    status = SneezeStatus.valueOf(it[Sneezes.status]),
                )
            }
            TodayView(
                day = day,
                friday13 = Calendar.isFriday13(day),
                birthdayNames = players.filter { inputs.getValue(it.id).birthday }.map { it.name },
                tiles = tiles,
                pending = pending,
                protocol = protocol,
                crownDay = crownDay,
            )
        }
    }
}
