package nieserverwaltung.service

import nieserverwaltung.App
import nieserverwaltung.Role
import nieserverwaltung.User
import nieserverwaltung.UserError
import nieserverwaltung.UserStatus
import nieserverwaltung.db.GroupSettings
import nieserverwaltung.db.Offices
import nieserverwaltung.db.Sessions
import nieserverwaltung.db.Signatures
import nieserverwaltung.db.Sites
import nieserverwaltung.db.Users
import nieserverwaltung.domain.Calendar
import nieserverwaltung.nextCounter
import nieserverwaltung.security.Passwords
import nieserverwaltung.security.Tokens
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import org.slf4j.LoggerFactory
import java.nio.file.Files
import java.time.Duration
import java.time.ZoneId

data class SessionInfo(val sessionId: Int, val user: User, val csrf: String)

sealed interface LoginResult {
    data class Ok(val token: String) : LoginResult
    data object Blocked : LoginResult
    data object Wrong : LoginResult
}

/** Neues Profil aus der Vereidigung (SPEC 4). */
data class OathData(
    val displayName: String,
    val avatarKind: String,
    val avatarJpeg: ByteArray?,
    val noseNo: Int?,
    val officeId: Int?,
    val homeOffice: Boolean,
    val birthMonth: Int?,
    val birthDay: Int?,
    val signaturePng: ByteArray,
    /** Mindestens eine falsche Antwort bei den Kontrollfragen (SPEC 4). */
    val careless: Boolean = false,
)

class Accounts(private val app: App) {
    private val log = LoggerFactory.getLogger(Accounts::class.java)
    private val db get() = app.db
    private val clock get() = app.clock

    companion object {
        val SESSION_LIFETIME: Duration = Duration.ofDays(180)
        const val MIN_PASSWORD = 8
        val USERNAME = Regex("^[A-Za-z0-9._-]{3,30}$")
    }

    fun ensureAdmin(): String? = db.write {
        if (!Users.selectAll().empty()) return@write null
        val pw = Tokens.random(16)
        Users.insert {
            it[username] = "admin"
            it[passwordHash] = Passwords.hash(pw)
            it[mustChangePassword] = true
            it[role] = Role.ADMIN.name
            it[status] = UserStatus.ACTIVE.name
            it[workHomeOffice] = false
            it[createdAt] = clock.millis()
        }
        pw
    }

    fun byId(id: Int): User? = db.read { Users.selectAll().where { Users.id eq id }.singleOrNull()?.let(User::from) }

    fun all(): List<User> = db.read { Users.selectAll().orderBy(Users.id).map(User::from) }

    /** Aktive, vereidigte Mitstreiter. */
    fun players(): List<User> = all().filter { it.isActive && it.isSworn }

    // ---------- Login und Sessions ----------

    fun login(username: String, password: String, ip: String): LoginResult {
        val name = username.trim()
        if (app.throttle.isBlocked(name, ip)) return LoginResult.Blocked
        val user = db.read { Users.selectAll().where { Users.username eq name }.singleOrNull()?.let(User::from) }
        val ok = if (user == null || user.status != UserStatus.ACTIVE) {
            Passwords.verify(password, Passwords.DUMMY_HASH) && false
        } else {
            Passwords.verify(password, user.passwordHash)
        }
        if (!ok || user == null) {
            app.throttle.recordFailure(name, ip)
            log.info("Fehlgeschlagener Login")
            return LoginResult.Wrong
        }
        app.throttle.recordSuccess(name)
        if (Passwords.needsRehash(user.passwordHash)) {
            db.write { Users.update({ Users.id eq user.id }) { it[passwordHash] = Passwords.hash(password) } }
        }
        return LoginResult.Ok(newSession(user.id))
    }

    private fun newSession(userId: Int): String {
        val token = Tokens.session()
        val now = clock.millis()
        db.write {
            Sessions.insert {
                it[Sessions.userId] = userId
                it[tokenHash] = Tokens.sha256(token)
                it[csrfToken] = Tokens.session()
                it[createdAt] = now
                it[expiresAt] = now + SESSION_LIFETIME.toMillis()
                it[lastSeenAt] = now
            }
        }
        return token
    }

    fun session(token: String?): SessionInfo? {
        if (token.isNullOrBlank() || token.length > 100) return null
        val now = clock.millis()
        val row = db.read {
            Sessions.selectAll().where { Sessions.tokenHash eq Tokens.sha256(token) }.singleOrNull()
        } ?: return null
        if (row[Sessions.expiresAt] < now) {
            db.write { Sessions.deleteWhere { Sessions.id eq row[Sessions.id] } }
            return null
        }
        val user = byId(row[Sessions.userId]) ?: return null
        if (!user.isActive) return null
        if (now - row[Sessions.lastSeenAt] > Duration.ofHours(12).toMillis()) {
            db.write {
                Sessions.update({ Sessions.id eq row[Sessions.id] }) {
                    it[lastSeenAt] = now
                    it[expiresAt] = now + SESSION_LIFETIME.toMillis()
                }
            }
        }
        return SessionInfo(row[Sessions.id], user, row[Sessions.csrfToken])
    }

    fun logout(sessionId: Int) = db.write { Sessions.deleteWhere { Sessions.id eq sessionId } }

    /** Alle Sessions der Person beenden, optional bis auf eine. */
    fun logoutAll(userId: Int, exceptSessionId: Int? = null) = db.write {
        if (exceptSessionId == null) {
            Sessions.deleteWhere { Sessions.userId eq userId }
        } else {
            Sessions.deleteWhere { (Sessions.userId eq userId) and (Sessions.id neq exceptSessionId) }
        }
    }

    // ---------- Passwort ----------

    fun changePassword(s: SessionInfo, old: String, new: String, repeat: String) {
        if (!Passwords.verify(old, s.user.passwordHash)) throw UserError("Das bisherige Passwort stimmt nicht.")
        checkNewPassword(new, repeat)
        if (new == old) throw UserError("Das neue Passwort muss sich vom alten unterscheiden.")
        db.write {
            Users.update({ Users.id eq s.user.id }) {
                it[passwordHash] = Passwords.hash(new)
                it[mustChangePassword] = false
            }
        }
        logoutAll(s.user.id, exceptSessionId = s.sessionId)
    }

    private fun checkNewPassword(new: String, repeat: String) {
        if (new.length < MIN_PASSWORD) throw UserError("Das Passwort braucht mindestens $MIN_PASSWORD Zeichen.")
        if (new.length > 200) throw UserError("Das Passwort ist zu lang (höchstens 200 Zeichen).")
        if (new != repeat) throw UserError("Die beiden Eingaben stimmen nicht überein.")
    }

    // ---------- Einrichtung (SPEC 3.1) ----------

    fun setup(admin: User, groupName: String, zoneId: String, newUsername: String, siteName: String, officeName: String) {
        val gName = groupName.trim()
        if (gName.length !in 2..60) throw UserError("Der Gruppenname braucht 2 bis 60 Zeichen.")
        val zone = runCatching { ZoneId.of(zoneId.trim()) }.getOrNull() ?: throw UserError("Unbekannte Zeitzone.")
        val uname = newUsername.trim()
        if (!USERNAME.matches(uname)) throw UserError("Benutzername: 3 bis 30 Zeichen, nur Buchstaben, Ziffern, Punkt, Strich, Unterstrich.")
        val site = Places.checkName(siteName, "Standort")
        val office = Places.checkName(officeName, "Büro")
        db.write {
            val g = GroupSettings.selectAll().single()
            if (g[GroupSettings.setupDone]) throw UserError("Die Einrichtung ist bereits abgeschlossen.")
            if (Users.selectAll().where { (Users.username eq uname) and (Users.id neq admin.id) }.count() > 0) {
                throw UserError("Dieser Benutzername ist vergeben.")
            }
            Users.update({ Users.id eq admin.id }) { it[username] = uname }
            val newSiteId = Sites.insert {
                it[name] = site
                it[createdAt] = clock.millis()
            }[Sites.id]
            Offices.insert {
                it[siteId] = newSiteId
                it[name] = office
                it[createdAt] = clock.millis()
            }
            GroupSettings.update({ GroupSettings.id eq 1 }) {
                it[name] = gName
                it[timezone] = zone.id
                it[setupDone] = true
            }
        }
    }

    // ---------- Vereidigung (SPEC 4) ----------

    fun checkDisplayName(raw: String, exceptUserId: Int?): String {
        val n = raw.trim().replace(Regex("\\s+"), " ")
        if (n.length !in 2..30) throw UserError("Der Anzeigename braucht 2 bis 30 Zeichen.")
        if (n.any { it.isISOControl() }) throw UserError("Der Anzeigename enthält ungültige Zeichen.")
        val taken = db.read {
            Users.selectAll().where { Users.displayName eq n }.any { it[Users.id] != exceptUserId }
        }
        if (taken) throw UserError("Diesen Anzeigenamen trägt schon jemand.")
        return n
    }

    fun swear(user: User, d: OathData): User {
        if (user.isSworn) throw UserError("Sie sind bereits vereidigt.")
        val name = checkDisplayName(d.displayName, user.id)
        if (d.birthMonth != null || d.birthDay != null) {
            if (d.birthMonth == null || d.birthDay == null || !Calendar.isValidMonthDay(d.birthMonth, d.birthDay)) {
                throw UserError("Ungültiger Geburtstag.")
            }
        }
        val avatarRef = when (d.avatarKind) {
            "PHOTO" -> saveAvatar(user.id, d.avatarJpeg ?: throw UserError("Bitte ein Foto hochladen."))
            "NOSE" -> (d.noseNo ?: throw UserError("Bitte eine Nase wählen.")).also {
                if (it !in 1..Images.NOSES) throw UserError("Unbekannte Nase.")
            }.toString()
            else -> throw UserError("Bitte einen Avatar wählen.")
        }
        val ruleVersionId = app.rules.current().id
        db.write {
            checkOffice(d.officeId, d.homeOffice)
            val badge = nextCounter("badge").toInt()
            val now = clock.millis()
            Users.update({ Users.id eq user.id }) {
                it[displayName] = name
                it[avatarKind] = d.avatarKind
                it[Users.avatarRef] = avatarRef
                it[birthMonth] = d.birthMonth
                it[birthDay] = d.birthDay
                it[workOfficeId] = if (d.homeOffice) null else d.officeId
                it[workHomeOffice] = d.homeOffice
                it[badgeNo] = badge
                it[swornAt] = now
                it[careless] = d.careless
            }
            Signatures.insert {
                it[userId] = user.id
                it[Signatures.ruleVersionId] = ruleVersionId
                it[imagePng] = d.signaturePng
                it[signedAt] = now
                it[kind] = "SWORN"
            }
        }
        app.events.todayChanged()
        return byId(user.id)!!
    }

    private fun checkOffice(officeId: Int?, home: Boolean) {
        if (home) return
        if (officeId == null || Offices.selectAll().where { Offices.id eq officeId }.empty()) {
            throw UserError("Bitte einen gültigen Arbeitsort wählen.")
        }
    }

    private fun saveAvatar(userId: Int, jpeg: ByteArray): String {
        val ref = "u$userId-${Tokens.random(10)}.jpg"
        Files.write(app.avatarDir.resolve(ref), jpeg)
        return ref
    }

    private fun deleteAvatarFile(ref: String?) {
        if (ref == null || !ref.matches(Regex("^u\\d+-[A-Za-z0-9]+\\.jpg$"))) return
        runCatching { Files.deleteIfExists(app.avatarDir.resolve(ref)) }
    }

    // ---------- Profil ----------

    fun setWorkplace(user: User, officeId: Int?, home: Boolean) {
        db.write {
            checkOffice(officeId, home)
            Users.update({ Users.id eq user.id }) {
                it[workOfficeId] = if (home) null else officeId
                it[workHomeOffice] = home
            }
        }
        app.events.todayChanged()
    }

    fun updateDisplayName(user: User, raw: String) {
        val n = checkDisplayName(raw, user.id)
        db.write { Users.update({ Users.id eq user.id }) { it[displayName] = n } }
        app.events.todayChanged()
    }

    fun updateAvatar(user: User, kind: String, jpeg: ByteArray?, nose: Int?) {
        val ref = when (kind) {
            "PHOTO" -> saveAvatar(user.id, jpeg ?: throw UserError("Bitte ein Foto hochladen."))
            "NOSE" -> (nose?.takeIf { it in 1..Images.NOSES } ?: throw UserError("Bitte eine Nase wählen.")).toString()
            else -> throw UserError("Unbekannte Avatar-Art.")
        }
        db.write {
            Users.update({ Users.id eq user.id }) {
                it[avatarKind] = kind
                it[avatarRef] = ref
            }
        }
        if (user.avatarKind == "PHOTO") deleteAvatarFile(user.avatarRef)
        app.events.todayChanged()
    }

    // ---------- Verwaltung (SPEC 3.3) ----------

    /** Legt einen Account an. Ohne Startpasswort wird eines erzeugt. Liefert das Startpasswort. */
    fun create(username: String, startPassword: String?): String {
        val uname = username.trim()
        if (!USERNAME.matches(uname)) throw UserError("Benutzername: 3 bis 30 Zeichen, nur Buchstaben, Ziffern, Punkt, Strich, Unterstrich.")
        val pw = startPassword?.takeIf { it.isNotBlank() } ?: Tokens.random(12)
        if (pw.length < MIN_PASSWORD) throw UserError("Das Startpasswort braucht mindestens $MIN_PASSWORD Zeichen.")
        db.write {
            if (!Users.selectAll().where { Users.username eq uname }.empty()) throw UserError("Diesen Benutzernamen gibt es schon.")
            Users.insert {
                it[Users.username] = uname
                it[passwordHash] = Passwords.hash(pw)
                it[mustChangePassword] = true
                it[role] = Role.PLAYER.name
                it[status] = UserStatus.ACTIVE.name
                it[workHomeOffice] = false
                it[createdAt] = clock.millis()
            }
        }
        return pw
    }

    private fun activeAdminsExcept(id: Int): Long =
        Users.selectAll().where {
            (Users.role eq Role.ADMIN.name) and (Users.status eq UserStatus.ACTIVE.name) and (Users.id neq id)
        }.count()

    fun setLocked(target: Int, locked: Boolean) {
        db.write {
            val u = Users.selectAll().where { Users.id eq target }.singleOrNull()?.let(User::from) ?: throw UserError("Unbekannter Account.")
            if (u.status == UserStatus.DELETED) throw UserError("Gelöschte Accounts lassen sich nicht ändern.")
            if (locked && u.isAdmin && activeAdminsExcept(u.id) == 0L) throw UserError("Der letzte aktive Admin kann nicht gesperrt werden.")
            Users.update({ Users.id eq target }) { it[status] = (if (locked) UserStatus.LOCKED else UserStatus.ACTIVE).name }
        }
        if (locked) logoutAll(target)
        app.events.todayChanged()
    }

    /** Löschen = anonymisieren (SPEC 3.3). */
    fun delete(target: Int) {
        var avatar: String? = null
        db.write {
            val u = Users.selectAll().where { Users.id eq target }.singleOrNull()?.let(User::from) ?: throw UserError("Unbekannter Account.")
            if (u.status == UserStatus.DELETED) throw UserError("Der Account ist bereits gelöscht.")
            if (u.isAdmin && activeAdminsExcept(u.id) == 0L) throw UserError("Der letzte aktive Admin kann nicht gelöscht werden.")
            if (u.avatarKind == "PHOTO") avatar = u.avatarRef
            val n = nextCounter("deleted").toInt()
            Users.update({ Users.id eq target }) {
                it[username] = "geloescht-${u.id}"
                it[passwordHash] = "!"
                it[mustChangePassword] = false
                it[role] = Role.PLAYER.name
                it[status] = UserStatus.DELETED.name
                it[displayName] = if (u.isSworn) "Ehemalige(r) Mitstreiter(in) #$n" else null
                it[avatarKind] = null
                it[avatarRef] = null
                it[birthMonth] = null
                it[birthDay] = null
                it[workOfficeId] = null
                it[workHomeOffice] = false
            }
            Signatures.update({ Signatures.userId eq target }) { it[imagePng] = null }
        }
        deleteAvatarFile(avatar)
        logoutAll(target)
        app.events.todayChanged()
    }

    fun resetPassword(target: Int): String {
        val pw = Tokens.random(12)
        db.write {
            val u = Users.selectAll().where { Users.id eq target }.singleOrNull()?.let(User::from) ?: throw UserError("Unbekannter Account.")
            if (u.status == UserStatus.DELETED) throw UserError("Gelöschte Accounts lassen sich nicht ändern.")
            Users.update({ Users.id eq target }) {
                it[passwordHash] = Passwords.hash(pw)
                it[mustChangePassword] = true
            }
        }
        logoutAll(target)
        return pw
    }

    fun setBirthday(target: Int, month: Int?, day: Int?) {
        if ((month == null) != (day == null)) throw UserError("Bitte Tag und Monat angeben oder beides leer lassen.")
        if (month != null && day != null && !Calendar.isValidMonthDay(month, day)) throw UserError("Diesen Tag gibt es nicht.")
        db.write {
            Users.update({ (Users.id eq target) and (Users.status neq UserStatus.DELETED.name) }) {
                it[birthMonth] = month
                it[birthDay] = day
            }
        }
        app.events.todayChanged()
    }

    /** Löscht den Vermerk „Nimmt es nicht so genau“. Nur die Amtsleitung (SPEC 4). */
    fun clearCareless(target: Int) = db.write {
        Users.update({ Users.id eq target }) { it[careless] = false }
    }

    fun setAdmin(target: Int, admin: Boolean) = db.write {
        val u = Users.selectAll().where { Users.id eq target }.singleOrNull()?.let(User::from) ?: throw UserError("Unbekannter Account.")
        if (u.status == UserStatus.DELETED) throw UserError("Gelöschte Accounts lassen sich nicht ändern.")
        if (!admin && u.isAdmin && activeAdminsExcept(u.id) == 0L) throw UserError("Es muss mindestens ein aktiver Admin bleiben.")
        Users.update({ Users.id eq target }) { it[role] = (if (admin) Role.ADMIN else Role.PLAYER).name }
    }
}
