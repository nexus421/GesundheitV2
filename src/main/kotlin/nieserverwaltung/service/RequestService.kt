package nieserverwaltung.service

import nieserverwaltung.App
import nieserverwaltung.User
import nieserverwaltung.UserError
import nieserverwaltung.UserStatus
import nieserverwaltung.db.Exclusions
import nieserverwaltung.db.RequestVoters
import nieserverwaltung.db.Requests
import nieserverwaltung.db.Signatures
import nieserverwaltung.db.Sneezes
import nieserverwaltung.db.Users
import nieserverwaltung.db.Votes
import nieserverwaltung.domain.Calendar
import nieserverwaltung.domain.Decision
import nieserverwaltung.domain.Regelwerk20
import nieserverwaltung.domain.RequestKind
import nieserverwaltung.domain.SneezeStatus
import nieserverwaltung.domain.Tally
import nieserverwaltung.domain.Voting
import nieserverwaltung.nextCounter
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/** Ablehnungsbescheid für Anträge auf §1 oder §9 (Anhang B). */
const val ETERNAL_RULES_REFUSAL =
    "Ihr Antrag ist unzulässig. §1 und §9 sind für alle Ewigkeit in Stein gemeißelt (vgl. §9 Satz 4). " +
        "Mit freundlichen Grüßen, Ihre Nieserverwaltung."

/** Antrag mit zu wenigen Stimmberechtigten (§13.2, Anhang B). */
const val QUORUM_REFUSAL = "Für diesen Antrag fehlt das Quorum (§13.2). Bitte vermehren Sie zunächst die Belegschaft."

data class SneezeRef(val id: Int, val caseNo: String, val sneezer: String, val time: Instant, val weight: Int)

/** Ein Antrag mit allem, was Akten und Amtsblatt anzeigen. */
data class RequestView(
    val id: Int,
    val caseNo: String,
    val kind: RequestKind,
    val createdBy: User,
    val createdAt: Instant,
    val day: LocalDate?,
    val deadline: Instant,
    val target: User?,
    val sneeze: SneezeRef?,
    val exclusionDays: Int?,
    val ruleTitle: String?,
    val ruleText: String?,
    val reason: String,
    val status: Decision,
    val closedAt: Instant?,
    /** Stimmberechtigte, die (noch) abstimmen dürfen. */
    val voters: List<User>,
    /** Stimmen der Stimmberechtigten: Nutzer-ID -> Ja. */
    val votes: Map<Int, Boolean>,
) {
    val tally get() = Tally(voters.size, votes.values.count { it }, votes.values.count { !it })
    val pending get() = voters.filter { it.id !in votes }
    fun canVote(u: User) = status == Decision.OPEN && voters.any { it.id == u.id } && u.id !in votes
    val isClose get() = status != Decision.OPEN && Voting.isClose(tally)
}

/** Anträge und Abstimmungen (SPEC 6). */
class RequestService(private val app: App) {
    private val db get() = app.db

    // ---------- Stellen ----------

    fun create(
        user: User,
        kind: RequestKind,
        targetUserId: Int? = null,
        sneezeId: Int? = null,
        reason: String,
        exclusionDays: Int? = null,
        ruleTitle: String? = null,
        ruleText: String? = null,
    ): RequestView {
        val why = reason.trim().replace(Regex("\\s+"), " ")
        if (why.length !in 3..280) throw UserError("Die Begründung braucht 3 bis 280 Zeichen.")
        val today = app.today()
        val zone = app.zone()
        val now = app.clock.millis()
        val id = db.write {
            var target: User? = null
            var day: LocalDate? = today
            var deadline = Calendar.dayRequestDeadline(today, zone).toInstant().toEpochMilli()
            var title: String? = null
            var text: String? = null
            var days: Int? = null
            when (kind) {
                RequestKind.OBJECTION -> {
                    val s = Sneezes.selectAll().where { Sneezes.id eq (sneezeId ?: -1) }.singleOrNull()
                        ?: throw UserError("Unbekannter Nieser.")
                    if (s[Sneezes.day] != today.toString()) throw UserError("Einspruch geht nur gegen Nieser von heute (§13.5).")
                    if (s[Sneezes.status] != SneezeStatus.ACTIVE.name) throw UserError("Dieser Nieser ist nicht mehr aktiv.")
                    val open = Requests.selectAll().where {
                        (Requests.kind eq kind.name) and (Requests.targetSneezeId eq s[Sneezes.id]) and (Requests.status eq "OPEN")
                    }
                    if (!open.empty()) throw UserError("Gegen diesen Nieser läuft schon ein Einspruch.")
                    target = userRow(s[Sneezes.userId])
                }
                RequestKind.TISSUE -> {
                    target = activePlayer(targetUserId)
                    val same = Requests.selectAll().where {
                        (Requests.kind eq kind.name) and (Requests.targetUserId eq target.id) and (Requests.day eq today.toString())
                    }.map { it[Requests.status] }
                    if ("OPEN" in same) throw UserError("Für ${target.name} läuft heute schon ein Antrag auf Taschentuch-Status.")
                    if ("ACCEPTED" in same) throw UserError("${target.name} hat heute schon Taschentuch-Status.")
                }
                RequestKind.SABOTAGE, RequestKind.FRAUD -> {
                    target = activePlayer(targetUserId)
                    if (target.id == user.id) throw UserError("Sich selbst anzeigen ist nicht vorgesehen.")
                    if (kind == RequestKind.FRAUD) {
                        days = exclusionDays?.takeIf { it in 1..30 } ?: throw UserError("Ausschluss: 1 bis 30 Tage.")
                    }
                }
                RequestKind.RULE -> {
                    day = null
                    deadline = now + Duration.ofDays(Regelwerk20.REGELANTRAG_FRIST_TAGE.toLong()).toMillis()
                    title = ruleTitle?.trim()?.replace(Regex("\\s+"), " ").orEmpty()
                    text = ruleText?.trim()?.replace("\r\n", "\n").orEmpty()
                    if (title.length !in 3..80) throw UserError("Die Überschrift braucht 3 bis 80 Zeichen.")
                    if (text.length !in 10..2000) throw UserError("Der Regeltext braucht 10 bis 2000 Zeichen.")
                    if (Voting.touchesEternalRules("$title $text $why")) throw UserError(ETERNAL_RULES_REFUSAL)
                }
            }
            val voters = Users.selectAll().map(User::from)
                .filter { it.isActive && it.isSworn && it.id != target?.id }
            if (voters.size < Regelwerk20.MIN_STIMMEN) throw UserError(QUORUM_REFUSAL)
            val seq = nextCounter("antrag:${today.year}").toInt()
            val newId = Requests.insert {
                it[caseYear] = today.year
                it[caseSeq] = seq
                it[Requests.kind] = kind.name
                it[createdBy] = user.id
                it[createdAt] = now
                it[Requests.day] = day?.toString()
                it[Requests.deadline] = deadline
                it[Requests.targetUserId] = target?.id
                it[Requests.targetSneezeId] = if (kind == RequestKind.OBJECTION) sneezeId else null
                it[Requests.exclusionDays] = days
                it[Requests.ruleTitle] = title
                it[Requests.ruleText] = text
                it[Requests.reason] = why
                it[status] = "OPEN"
            }[Requests.id]
            voters.forEach { v ->
                RequestVoters.insert {
                    it[requestId] = newId
                    it[userId] = v.id
                }
            }
            newId
        }
        changed()
        return byId(id)!!
    }

    private fun userRow(id: Int): User = Users.selectAll().where { Users.id eq id }.single().let(User::from)

    private fun activePlayer(id: Int?): User {
        val u = id?.let { Users.selectAll().where { Users.id eq it }.singleOrNull()?.let(User::from) }
        if (u == null || !u.isActive || !u.isSworn) throw UserError("Bitte eine aktive, vereidigte Person wählen.")
        return u
    }

    // ---------- Abstimmen ----------

    fun vote(user: User, requestId: Int, yes: Boolean): RequestView {
        db.write {
            val r = Requests.selectAll().where { Requests.id eq requestId }.singleOrNull() ?: throw UserError("Unbekannter Antrag.")
            if (r[Requests.status] != "OPEN") throw UserError("Über diesen Antrag ist bereits entschieden.")
            if (app.clock.millis() >= r[Requests.deadline]) throw UserError("Die Frist ist abgelaufen.")
            val eligible = !RequestVoters.selectAll().where {
                (RequestVoters.requestId eq requestId) and (RequestVoters.userId eq user.id)
            }.empty()
            if (!eligible || !user.isActive) throw UserError("Sie sind bei diesem Antrag nicht stimmberechtigt (§13.1).")
            val already = !Votes.selectAll().where { (Votes.requestId eq requestId) and (Votes.userId eq user.id) }.empty()
            if (already) throw UserError("Sie haben schon abgestimmt. Stimmen lassen sich nicht ändern.")
            Votes.insert {
                it[Votes.requestId] = requestId
                it[userId] = user.id
                it[Votes.yes] = yes
                it[votedAt] = app.clock.millis()
            }
            evaluate(r, deadlinePassed = false)
        }
        changed()
        return byId(requestId)!!
    }

    /** Schließt alle offenen Anträge, deren Frist abgelaufen ist. Liefert ihre Anzahl. */
    fun finalizeDue(): Int {
        val now = app.clock.millis()
        val n = db.write {
            val due = Requests.selectAll().where { (Requests.status eq "OPEN") and (Requests.deadline lessEq now) }.toList()
            due.forEach { evaluate(it, deadlinePassed = true) }
            due.size
        }
        if (n > 0) changed()
        return n
    }

    /** Schließt alle offenen Anträge zu Tag [d] endgültig (vor dessen Abschluss). */
    fun finalizeDay(d: LocalDate) {
        val n = db.write {
            val open = Requests.selectAll().where { (Requests.status eq "OPEN") and (Requests.day eq d.toString()) }.toList()
            open.forEach { evaluate(it, deadlinePassed = true) }
            open.size
        }
        if (n > 0) changed()
    }

    /** Wertet aus und wendet bei Entscheidung die Folgen an. Nur in einer Schreib-Transaktion. */
    private fun evaluate(r: ResultRow, deadlinePassed: Boolean) {
        val id = r[Requests.id]
        val kind = RequestKind.valueOf(r[Requests.kind])
        val voterIds = activeVoterIds(id)
        val votes = Votes.selectAll().where { Votes.requestId eq id }.filter { it[Votes.userId] in voterIds }
        val tally = Tally(voterIds.size, votes.count { it[Votes.yes] }, votes.count { !it[Votes.yes] })
        val decision = Voting.decide(kind, tally, deadlinePassed)
        if (decision == Decision.OPEN) return
        val now = app.clock.millis()
        Requests.update({ Requests.id eq id }) {
            it[status] = decision.name
            it[closedAt] = now
        }
        if (decision != Decision.ACCEPTED) return
        when (kind) {
            RequestKind.OBJECTION -> r[Requests.targetSneezeId]?.let { sid ->
                Sneezes.update({ Sneezes.id eq sid }) { it[status] = SneezeStatus.STRUCK.name }
            }
            RequestKind.FRAUD -> {
                val start = LocalDate.parse(r[Requests.day]!!)
                val target = r[Requests.targetUserId]!!
                repeat(r[Requests.exclusionDays] ?: 1) { i ->
                    Exclusions.insertIgnore {
                        it[userId] = target
                        it[day] = start.plusDays(i.toLong()).toString()
                        it[requestId] = id
                    }
                }
            }
            RequestKind.RULE -> {
                val versionId = app.rules.appendHonorRule(r[Requests.ruleTitle]!!, r[Requests.ruleText]!!, id)
                votes.filter { it[Votes.yes] }.forEach { v ->
                    Signatures.insert {
                        it[userId] = v[Votes.userId]
                        it[ruleVersionId] = versionId
                        it[imagePng] = null
                        it[signedAt] = now
                        it[Signatures.kind] = "RULE_VOTE"
                    }
                }
            }
            RequestKind.TISSUE, RequestKind.SABOTAGE -> {} // wirken über die Punkteberechnung
        }
    }

    /** Stimmberechtigte laut Snapshot, ohne inzwischen gesperrte oder gelöschte Personen. */
    private fun activeVoterIds(requestId: Int): Set<Int> {
        val ids = RequestVoters.selectAll().where { RequestVoters.requestId eq requestId }.map { it[RequestVoters.userId] }
        if (ids.isEmpty()) return emptySet()
        return Users.selectAll().where { Users.id inList ids }
            .filter { it[Users.status] == UserStatus.ACTIVE.name }.map { it[Users.id] }.toSet()
    }

    private fun changed() {
        app.events.todayChanged()
        app.events.filesChanged()
    }

    // ---------- Lesen ----------

    fun byId(id: Int): RequestView? = load { Requests.selectAll().where { Requests.id eq id }.toList() }.firstOrNull()

    fun open(): List<RequestView> =
        load { Requests.selectAll().where { Requests.status eq "OPEN" }.orderBy(Requests.deadline to SortOrder.ASC).toList() }

    fun closed(limit: Int = 50): List<RequestView> = load {
        Requests.selectAll().where { Requests.status inList listOf("ACCEPTED", "REJECTED") }
            .orderBy(Requests.closedAt to SortOrder.DESC).limit(limit).toList()
    }

    /** Anträge, die an Tag [d] entschieden wurden (für das Amtsblatt). */
    fun decidedFor(d: LocalDate): List<RequestView> = load {
        Requests.selectAll().where { (Requests.day eq d.toString()) and (Requests.status inList listOf("ACCEPTED", "REJECTED")) }
            .orderBy(Requests.id).toList()
    }

    private fun load(query: () -> List<ResultRow>): List<RequestView> = db.read {
        val rows = query()
        if (rows.isEmpty()) return@read emptyList()
        val users = Users.selectAll().map(User::from).associateBy { it.id }
        val ids = rows.map { it[Requests.id] }
        val voters = RequestVoters.selectAll().where { RequestVoters.requestId inList ids }.groupBy({ it[RequestVoters.requestId] }, { it[RequestVoters.userId] })
        val votes = Votes.selectAll().where { Votes.requestId inList ids }.groupBy { it[Votes.requestId] }
        val sneezeIds = rows.mapNotNull { it[Requests.targetSneezeId] }
        val sneezes = if (sneezeIds.isEmpty()) emptyMap() else Sneezes.selectAll().where { Sneezes.id inList sneezeIds }.associate { s ->
            s[Sneezes.id] to SneezeRef(
                s[Sneezes.id], caseNo(s[Sneezes.caseYear], s[Sneezes.caseSeq]), users[s[Sneezes.userId]]?.name ?: "?",
                Instant.ofEpochMilli(s[Sneezes.createdAt]), s[Sneezes.weight],
            )
        }
        rows.map { r ->
            val id = r[Requests.id]
            val status = Decision.valueOf(r[Requests.status].let { if (it == "OPEN") "OPEN" else it })
            val allVoters = voters[id].orEmpty().mapNotNull { users[it] }
            // Offene Anträge: nur aktive Stimmberechtigte; entschiedene: alle, die abgestimmt haben oder berechtigt waren.
            val shownVoters = if (status == Decision.OPEN) allVoters.filter { it.status == UserStatus.ACTIVE } else allVoters
            val shownIds = shownVoters.map { it.id }.toSet()
            RequestView(
                id = id,
                caseNo = "A-" + caseNo(r[Requests.caseYear], r[Requests.caseSeq]),
                kind = RequestKind.valueOf(r[Requests.kind]),
                createdBy = users.getValue(r[Requests.createdBy]),
                createdAt = Instant.ofEpochMilli(r[Requests.createdAt]),
                day = r[Requests.day]?.let(LocalDate::parse),
                deadline = Instant.ofEpochMilli(r[Requests.deadline]),
                target = r[Requests.targetUserId]?.let { users[it] },
                sneeze = r[Requests.targetSneezeId]?.let { sneezes[it] },
                exclusionDays = r[Requests.exclusionDays],
                ruleTitle = r[Requests.ruleTitle],
                ruleText = r[Requests.ruleText],
                reason = r[Requests.reason],
                status = status,
                closedAt = r[Requests.closedAt]?.let(Instant::ofEpochMilli),
                voters = shownVoters,
                votes = votes[id].orEmpty().filter { it[Votes.userId] in shownIds }.associate { it[Votes.userId] to it[Votes.yes] },
            )
        }
    }

    /** Stimmen, wie sie Mitstreiter sehen dürfen: bei offenen Anträgen nur, ob jemand abgestimmt hat (SPEC 6.2). */
    fun visibleVotes(r: RequestView): Map<Int, Boolean?> =
        r.voters.associate { v -> v.id to if (r.status == Decision.OPEN) null else r.votes[v.id] }
}
