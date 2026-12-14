package nieserverwaltung

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import nieserverwaltung.db.Counters
import nieserverwaltung.db.Db
import nieserverwaltung.db.GroupSettings
import nieserverwaltung.db.Offices
import nieserverwaltung.db.Users
import nieserverwaltung.domain.Regelwerk30
import nieserverwaltung.domain.Workplace
import nieserverwaltung.security.LoginThrottle
import nieserverwaltung.service.Accounts
import nieserverwaltung.service.DayClosing
import nieserverwaltung.service.Places
import nieserverwaltung.service.RuleBook
import nieserverwaltung.service.SneezeService
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Verdrahtung aller Teile. Uhr injizierbar (Tests). [stampCard]: Stempel pro Karte (§3.4.1, `--stempelkarte`). */
class App(val dataDir: Path, val clock: Clock, val stampCard: Int = Regelwerk30.STEMPELKARTE_STANDARD) {
    init {
        Files.createDirectories(dataDir)
    }

    val db = Db(dataDir.resolve("nieserverwaltung.db"))
    val avatarDir: Path = dataDir.resolve("avatare").also { Files.createDirectories(it) }
    val events = Events()
    val throttle = LoginThrottle(clock)
    val accounts = Accounts(this)
    val places = Places(this)
    val sneezes = SneezeService(this)
    val closing = DayClosing(this)
    val rules = RuleBook(this)
    val requests = nieserverwaltung.service.RequestService(this)
    val hall = nieserverwaltung.service.HallService(this)
    val personnel = nieserverwaltung.service.Personnel(this)

    /** Erster Start: Gruppe, Regelwerk, Admin. Liefert das Initialpasswort, falls der Admin neu angelegt wurde. */
    fun bootstrap(): String? {
        db.write {
            if (GroupSettings.selectAll().empty()) {
                GroupSettings.insert {
                    it[id] = 1
                    it[name] = "Nieserverwaltung"
                    it[timezone] = "Europe/Berlin"
                    it[setupDone] = false
                    it[createdAt] = clock.millis()
                }
            }
        }
        rules.seed()
        return accounts.ensureAdmin()
    }

    fun group(): Group = db.read { GroupSettings.selectAll().single().let(::toGroup) }

    fun zone(): ZoneId = group().zone

    fun today(): LocalDate = LocalDate.ofInstant(clock.instant(), zone())

    fun dayOf(instant: Instant): LocalDate = LocalDate.ofInstant(instant, zone())

    fun updateGroup(name: String, zone: ZoneId) = db.write {
        GroupSettings.update({ GroupSettings.id eq 1 }) {
            it[GroupSettings.name] = name
            it[timezone] = zone.id
        }
    }

    private fun toGroup(r: ResultRow) = Group(
        name = r[GroupSettings.name],
        zone = ZoneId.of(r[GroupSettings.timezone]),
        setupDone = r[GroupSettings.setupDone],
        createdAt = Instant.ofEpochMilli(r[GroupSettings.createdAt]),
    )
}

data class Group(val name: String, val zone: ZoneId, val setupDone: Boolean, val createdAt: Instant)

enum class Role { ADMIN, PLAYER }
enum class UserStatus { ACTIVE, LOCKED, DELETED }

data class User(
    val id: Int,
    val username: String,
    val passwordHash: String,
    val mustChangePassword: Boolean,
    val role: Role,
    val status: UserStatus,
    val displayName: String?,
    val avatarKind: String?,
    val avatarRef: String?,
    val birthMonth: Int?,
    val birthDay: Int?,
    val workOfficeId: Int?,
    val workHomeOffice: Boolean,
    val badgeNo: Int?,
    val swornAt: Long?,
    val createdAt: Long,
    /** Vermerk „Nimmt es nicht so genau“ (SPEC 4). */
    val careless: Boolean = false,
) {
    val isAdmin get() = role == Role.ADMIN
    val isActive get() = status == UserStatus.ACTIVE
    val isSworn get() = swornAt != null
    val name get() = displayName ?: username
    val badge get() = badgeNo?.let { "NV-%04d".format(it) }

    fun workplace(officeSite: Map<Int, Int>): Workplace? = when {
        workHomeOffice -> Workplace.HomeOffice
        workOfficeId != null -> officeSite[workOfficeId]?.let { Workplace.Office(workOfficeId, it) }
        else -> null
    }

    companion object {
        fun from(r: ResultRow) = User(
            id = r[Users.id],
            username = r[Users.username],
            passwordHash = r[Users.passwordHash],
            mustChangePassword = r[Users.mustChangePassword],
            role = Role.valueOf(r[Users.role]),
            status = UserStatus.valueOf(r[Users.status]),
            displayName = r[Users.displayName],
            avatarKind = r[Users.avatarKind],
            avatarRef = r[Users.avatarRef],
            birthMonth = r[Users.birthMonth],
            birthDay = r[Users.birthDay],
            workOfficeId = r[Users.workOfficeId],
            workHomeOffice = r[Users.workHomeOffice],
            badgeNo = r[Users.badgeNo],
            swornAt = r[Users.swornAt],
            createdAt = r[Users.createdAt],
            careless = r[Users.careless],
        )
    }
}

/** Office-ID -> Standort-ID, für die Zeugen-Tabelle. Nur innerhalb einer Transaktion aufrufen. */
fun officeSiteMap(): Map<Int, Int> = Offices.selectAll().associate { it[Offices.id] to it[Offices.siteId] }

/** Fortlaufender Zähler. Nur innerhalb einer Schreib-Transaktion aufrufen. */
fun nextCounter(name: String): Long {
    val current = Counters.selectAll().where { Counters.name eq name }.singleOrNull()?.get(Counters.value)
    return if (current == null) {
        Counters.insert {
            it[Counters.name] = name
            it[value] = 1
        }
        1
    } else {
        Counters.update({ Counters.name eq name }) { it[value] = current + 1 }
        current + 1
    }
}

/** Live-Ereignisse für SSE (SPEC 8). */
class Events {
    private val flow = MutableSharedFlow<String>(extraBufferCapacity = 64)
    val stream: SharedFlow<String> get() = flow

    fun todayChanged() {
        flow.tryEmit("heute")
    }

    /** Akten (Anträge, Stimmen, Urteile) haben sich geändert. */
    fun filesChanged() {
        flow.tryEmit("akten")
    }
}

class UserError(message: String) : RuntimeException(message)
