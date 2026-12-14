package nieserverwaltung

import nieserverwaltung.db.Awards
import nieserverwaltung.db.DayResults
import nieserverwaltung.db.Migrator
import nieserverwaltung.db.Sneezes
import nieserverwaltung.db.Users
import nieserverwaltung.domain.WitnessKind
import nieserverwaltung.service.LoginResult
import nieserverwaltung.service.OathData
import nieserverwaltung.service.ReportOutcome
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Verstellbare Uhr für Tests. */
class TestClock(var now: Instant) : Clock() {
    override fun getZone(): ZoneId = ZoneId.of("UTC")
    override fun withZone(zone: ZoneId?): Clock = this
    override fun instant(): Instant = now
    fun advance(d: Duration) { now = now.plus(d) }
}

val BERLIN: ZoneId = ZoneId.of("Europe/Berlin")

/** Fertig eingerichtete Instanz: Admin "admin" und "kim" in Büro 1, "lou" in Büro 2 (selber Standort). */
class Fixture(start: ZonedDateTime = ZonedDateTime.of(2026, 11, 27, 9, 0, 0, 0, BERLIN), stampCard: Int = 5) {
    val dir: Path = Files.createTempDirectory("nv-test")
    val clock = TestClock(start.toInstant())
    val app = App(dir, clock, stampCard)
    val adminPw: String = app.bootstrap()!!
    val sig = javax.imageio.ImageIO.read(javaClass.getResourceAsStream("/test-unterschrift.png")).let { img ->
        java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(img, "png", it) }.toByteArray()
    }

    lateinit var admin: User
    lateinit var kim: User
    lateinit var lou: User

    init {
        app.accounts.setup(app.accounts.byId(1)!!, "Test GmbH", "Europe/Berlin", "admin", "Hauptsitz", "Büro 1")
        app.places.addOffice(app.places.list().sites.single().id, "Büro 2")
        val offices = app.places.list().offices.associateBy { it.name }
        admin = swear(1, "Admin", offices.getValue("Büro 1").id)
        app.accounts.create("kim", "startpasswort")
        app.accounts.create("lou", "startpasswort")
        kim = swear(app.accounts.all().first { it.username == "kim" }.id, "Kim", offices.getValue("Büro 1").id)
        lou = swear(app.accounts.all().first { it.username == "lou" }.id, "Lou", offices.getValue("Büro 2").id)
        // Startpasswort gilt in den Tests als bereits geändert.
        app.db.write { Users.update({ Users.id neq 0 }) { it[mustChangePassword] = false } }
        admin = reload(admin); kim = reload(kim); lou = reload(lou)
    }

    fun swear(id: Int, name: String, office: Int, birth: Pair<Int, Int>? = null, careless: Boolean = false): User =
        app.accounts.swear(
            app.accounts.byId(id)!!,
            OathData(name, "NOSE", null, 1, office, false, birth?.first, birth?.second, sig, careless),
        )

    fun reload(u: User) = app.accounts.byId(u.id)!!

    fun close() = dir.toFile().deleteRecursively()
}

class ServiceTest {
    private val f = Fixture()
    private val app = f.app

    @AfterTest fun cleanup() { f.close() }

    @Test fun `Initialpasswort und Erstlogin`() {
        val r = app.accounts.login("admin", f.adminPw, "1.2.3.4")
        assertIs<LoginResult.Ok>(r)
        assertNotNull(app.accounts.session(r.token))
        assertIs<LoginResult.Wrong>(app.accounts.login("admin", "falsch", "1.2.3.4"))
        assertIs<LoginResult.Wrong>(app.accounts.login("niemand", "falsch", "1.2.3.4"))
    }

    @Test fun `Login-Bremse nach 5 Fehlversuchen, 15 Minuten`() {
        repeat(5) { app.accounts.login("kim", "falsch", "9.9.9.9") }
        assertIs<LoginResult.Blocked>(app.accounts.login("kim", "startpasswort", "8.8.8.8"))
        f.clock.advance(Duration.ofMinutes(16))
        assertIs<LoginResult.Ok>(app.accounts.login("kim", "startpasswort", "8.8.8.8"))
    }

    @Test
    fun `eine Person sperrt nicht das ganze Buero hinter derselben IP`() {
        repeat(6) { app.accounts.login("kim", "falsch", "10.0.0.1") }
        assertIs<LoginResult.Blocked>(app.accounts.login("kim", "startpasswort", "10.0.0.1"))
        assertIs<LoginResult.Ok>(app.accounts.login("lou", "startpasswort", "10.0.0.1"))
        repeat(30) { app.accounts.login("u$it", "falsch", "10.0.0.2") }
        assertIs<LoginResult.Blocked>(app.accounts.login("lou", "startpasswort", "10.0.0.2"))
    }

    @Test fun `Sessions laufen ab und enden bei Sperre`() {
        val t = (app.accounts.login("kim", "startpasswort", "1.1.1.1") as LoginResult.Ok).token
        assertNotNull(app.accounts.session(t))
        app.accounts.setLocked(f.kim.id, true)
        assertNull(app.accounts.session(t))
        app.accounts.setLocked(f.kim.id, false)
        assertIs<LoginResult.Ok>(app.accounts.login("kim", "startpasswort", "1.1.1.1"))
        val t2 = (app.accounts.login("kim", "startpasswort", "1.1.1.1") as LoginResult.Ok).token
        f.clock.advance(Duration.ofDays(181))
        assertNull(app.accounts.session(t2))
    }

    @Test fun `Kollege im selben Buero meldet ohne Rueckfrage`() {
        val r = app.sneezes.report(f.kim, f.admin.id, 1, null)
        assertIs<ReportOutcome.Booked>(r)
        assertEquals("2026/0001", r.caseNo)
        assertEquals(false, r.unconfirmed)
    }

    @Test fun `Nachbarbuero braucht Aussage`() {
        val r = app.sneezes.report(f.lou, f.kim.id, 1, null)
        assertIs<ReportOutcome.NeedsChoice>(r)
        assertEquals(listOf(WitnessKind.NEIGHBOR, WitnessKind.VIDEO), r.options)
        assertIs<ReportOutcome.Booked>(app.sneezes.report(f.lou, f.kim.id, 1, WitnessKind.NEIGHBOR))
        assertFailsWith<UserError> { app.sneezes.report(f.lou, f.kim.id, 1, WitnessKind.SAME_OFFICE) }
    }

    @Test fun `Home-Office nur per Video`() {
        app.accounts.setWorkplace(f.kim, null, true)
        val r = app.sneezes.report(f.admin, f.kim.id, 1, null)
        assertIs<ReportOutcome.NeedsChoice>(r)
        assertEquals(listOf(WitnessKind.VIDEO), r.options)
    }

    private fun double(n: Int) = repeat(n) { app.sneezes.report(f.admin, f.kim.id, 2, null) }
    private fun kimTile() = app.sneezes.today(f.kim).tiles.first { it.user.id == f.kim.id }

    @Test fun `Doppelnieser zaehlt einfach und gibt einen Stempel, ohne Tageslimit (§3_4_1)`() {
        double(3)
        assertEquals(3, kimTile().score.points)
        assertEquals(3, kimTile().card.stamps)
        assertEquals(0, kimTile().card.available)
    }

    @Test fun `volle Karte einloesen gibt einen Nieser, danach ist sie verbraucht (§3_4_2)`() {
        double(5)
        assertEquals(1, kimTile().card.available)
        app.sneezes.redeem(f.kim)
        assertEquals(6, kimTile().score.points)
        assertEquals(1, kimTile().redeemedToday)
        assertEquals(0, kimTile().card.available)
        assertFailsWith<UserError> { app.sneezes.redeem(f.kim) }
    }

    @Test fun `zwei volle Karten an einem Tag einloesen`() {
        double(10)
        app.sneezes.redeem(f.kim)
        app.sneezes.redeem(f.kim)
        assertEquals(12, kimTile().score.points)
    }

    @Test fun `Einloesen nur mit eigenem gueltigem Nieser am selben Tag (§3_4_2)`() {
        double(5)
        f.clock.advance(Duration.ofDays(1))
        assertFailsWith<UserError> { app.sneezes.redeem(f.kim) }
        val own = app.sneezes.report(f.kim, f.kim.id, 1, null) as ReportOutcome.Booked
        assertFailsWith<UserError> { app.sneezes.redeem(f.kim) }
        app.sneezes.confirm(f.admin, own.sneezeId, null)
        app.sneezes.redeem(f.kim)
        assertEquals(2, kimTile().score.points)
    }

    @Test fun `Stempel und Karten verfallen am Jahresende (§3_4_3)`() {
        f.clock.now = ZonedDateTime.of(2026, 12, 31, 10, 0, 0, 0, BERLIN).toInstant()
        double(5)
        f.clock.now = ZonedDateTime.of(2027, 1, 4, 10, 0, 0, 0, BERLIN).toInstant()
        app.sneezes.report(f.admin, f.kim.id, 1, null)
        assertEquals(0, kimTile().card.stamps)
        assertFailsWith<UserError> { app.sneezes.redeem(f.kim) }
    }

    @Test fun `Kartengroesse kommt aus dem Startparameter`() {
        val small = Fixture(stampCard = 2)
        try {
            repeat(4) { small.app.sneezes.report(small.admin, small.kim.id, 2, null) }
            assertEquals(2, small.app.sneezes.today(small.kim).tiles.first { it.user.id == small.kim.id }.card.available)
        } finally {
            small.close()
        }
    }

    @Test fun `Amtsblatt meldet den Tagessieg mit eingeloester Stempelkarte`() {
        double(5)
        repeat(5) { app.sneezes.report(f.kim, f.lou.id, 1, WitnessKind.VIDEO) }
        app.sneezes.redeem(f.kim)
        f.clock.advance(Duration.ofHours(16))
        app.closing.closeDue()
        val head = app.db.read { nieserverwaltung.db.Gazettes.selectAll().single()[nieserverwaltung.db.Gazettes.headline] }
        assertEquals("Stempelkarte eingelöst: Kim sichert sich den Tagessieg", head)
    }

    @Test fun `falsche Kontrollantwort gibt einen dauerhaften Vermerk, nur die Amtsleitung loescht ihn`() {
        assertFalse(f.kim.careless)
        val offices = app.places.list().offices.associateBy { it.name }
        app.accounts.create("rita", "startpasswort1")
        val id = app.accounts.all().first { it.username == "rita" }.id
        val rita = f.swear(id, "Rita", offices.getValue("Büro 1").id, careless = true)
        assertTrue(rita.careless)
        app.accounts.clearCareless(rita.id)
        assertFalse(f.reload(rita).careless)
    }

    @Test fun `Rueckgaengig nur Melder, nur kurz`() {
        val a = app.sneezes.report(f.admin, f.kim.id, 2, null) as ReportOutcome.Booked
        assertFailsWith<UserError> { app.sneezes.undo(f.kim, a.sneezeId) }
        app.sneezes.undo(f.admin, a.sneezeId)
        assertEquals(0, kimTile().card.stamps)
        // 30 Sekunden Frist (SPEC 5.2), plus Luft für langsame Netze.
        val b = app.sneezes.report(f.admin, f.kim.id, 1, null) as ReportOutcome.Booked
        f.clock.advance(Duration.ofSeconds(29))
        app.sneezes.undo(f.admin, b.sneezeId)
        val c = app.sneezes.report(f.admin, f.kim.id, 1, null) as ReportOutcome.Booked
        f.clock.advance(Duration.ofSeconds(33))
        assertFailsWith<UserError> { app.sneezes.undo(f.admin, c.sneezeId) }
    }

    @Test fun `Selbstmeldung wartet auf Zeugen, selbst bezeugen geht nicht`() {
        val a = app.sneezes.report(f.kim, f.kim.id, 1, null) as ReportOutcome.Booked
        assertTrue(a.unconfirmed)
        assertEquals(0, app.sneezes.today(f.kim).tiles.first { it.user.id == f.kim.id }.score.points)
        assertFailsWith<UserError> { app.sneezes.confirm(f.kim, a.sneezeId, null) }
        app.sneezes.confirm(f.admin, a.sneezeId, null)
        assertEquals(1, app.sneezes.today(f.kim).tiles.first { it.user.id == f.kim.id }.score.points)
        assertFailsWith<UserError> { app.sneezes.confirm(f.lou, a.sneezeId, WitnessKind.VIDEO) }
    }

    @Test fun `Tagesabschluss verfallen Sieger idempotent`() {
        // Tag 1 (27.11.): Kim 2, Lou 2 (Gleichstand), Admin 1 unbestaetigt
        repeat(2) { app.sneezes.report(f.admin, f.kim.id, 1, null) }
        app.sneezes.report(f.lou, f.lou.id, 1, null).let { app.sneezes.confirm(f.kim, (it as ReportOutcome.Booked).sneezeId, WitnessKind.NEIGHBOR) }
        app.sneezes.report(f.kim, f.lou.id, 1, WitnessKind.VIDEO)
        val pending = app.sneezes.report(f.admin, f.admin.id, 1, null) as ReportOutcome.Booked
        assertTrue(app.closing.closeDue().isEmpty()) // Tag laeuft noch

        f.clock.advance(Duration.ofHours(16)) // 28.11. 01:00 -> keine offenen Antraege -> sofort abschliessen
        val closed = app.closing.closeDue()
        assertEquals(listOf(java.time.LocalDate.of(2026, 11, 27)), closed)
        assertTrue(app.closing.closeDue().isEmpty())

        app.db.read {
            val status = Sneezes.selectAll().where { Sneezes.id eq pending.sneezeId }.single()[Sneezes.status]
            assertEquals("EXPIRED", status)
            val winners = Awards.selectAll().where { Awards.day eq "2026-11-27" }.map { it[Awards.userId] }.toSet()
            assertEquals(setOf(f.kim.id, f.lou.id), winners)
            val adminRes = DayResults.selectAll().where { DayResults.userId eq f.admin.id }.single()
            assertEquals(0, adminRes[DayResults.points])
        }
        assertFailsWith<UserError> { app.sneezes.confirm(f.kim, pending.sneezeId, null) }
        assertTrue(app.sneezes.today(f.kim).tiles.first { it.user.id == f.kim.id }.crown)
    }

    @Test fun `Tag ohne Punkte hat keinen Sieger`() {
        f.clock.advance(Duration.ofDays(1))
        app.closing.closeDue()
        app.db.read { assertTrue(Awards.selectAll().empty()) }
    }

    @Test fun `Geburtstag verdoppelt in der Heute-Ansicht`() {
        app.accounts.setBirthday(f.kim.id, 11, 27)
        app.sneezes.report(f.admin, f.kim.id, 1, null)
        val tile = app.sneezes.today(f.admin).tiles.first { it.user.id == f.kim.id }
        assertEquals(2, tile.score.points)
        assertTrue(tile.birthday)
    }

    @Test fun `mindestens ein aktiver Admin bleibt`() {
        assertFailsWith<UserError> { app.accounts.setAdmin(f.admin.id, false) }
        assertFailsWith<UserError> { app.accounts.setLocked(f.admin.id, true) }
        assertFailsWith<UserError> { app.accounts.delete(f.admin.id) }
        app.accounts.setAdmin(f.kim.id, true)
        app.accounts.setAdmin(f.admin.id, false)
    }

    @Test fun `Loeschen anonymisiert und behaelt Nieser`() {
        app.sneezes.report(f.admin, f.kim.id, 1, null)
        app.accounts.delete(f.kim.id)
        val k = app.accounts.byId(f.kim.id)!!
        assertEquals(UserStatus.DELETED, k.status)
        assertTrue(k.displayName!!.startsWith("Ehemalige(r) Mitstreiter(in) #"))
        assertNull(k.birthMonth)
        app.db.read { assertEquals(1, Sneezes.selectAll().where { Sneezes.userId eq f.kim.id }.count()) }
        assertIs<LoginResult.Wrong>(app.accounts.login("kim", "startpasswort", "1.1.1.1"))
    }

    @Test fun `Anzeigename eindeutig`() {
        assertFailsWith<UserError> { app.accounts.updateDisplayName(f.lou, "kim") }
    }

    @Test fun `Buero mit Personen oder Niesern nicht loeschbar`() {
        val b1 = app.places.list().offices.first { it.name == "Büro 1" }.id
        assertFailsWith<UserError> { app.places.deleteOffice(b1) }
    }
}

class MigratorTest {
    @Test fun `einspielen, wiederholen, Pruefsumme`() {
        val f = Files.createTempFile("nv-mig", ".db")
        DriverManager.getConnection("jdbc:sqlite:$f").use { c ->
            val files = listOf("V001__a.sql" to "CREATE TABLE a (x INTEGER); -- Kommentar; mit Semikolon\nINSERT INTO a VALUES (1);")
            Migrator.migrate(c, files)
            Migrator.migrate(c, files)
            c.createStatement().executeQuery("SELECT count(*) FROM a").use { rs -> rs.next(); assertEquals(1, rs.getInt(1)) }
            assertFailsWith<IllegalStateException> {
                Migrator.migrate(c, listOf("V001__a.sql" to "CREATE TABLE a (y INTEGER);"))
            }
        }
        Files.deleteIfExists(f)
    }

    @Test fun `V004 baut die Nieser-Tabelle um und behaelt alle Daten (Update von 0_2_0)`() {
        val f = Files.createTempFile("nv-v004", ".db")
        DriverManager.getConnection("jdbc:sqlite:$f").use { c ->
            fun files(n: Int) = Migrator.FILES.take(n).map { it to javaClass.getResourceAsStream("/db/migration/$it")!!.readBytes().decodeToString() }
            fun q(sql: String): List<List<String?>> = c.createStatement().use { st ->
                st.executeQuery(sql).use { rs -> buildList { while (rs.next()) add((1..rs.metaData.columnCount).map { rs.getString(it) }) } }
            }
            fun x(sql: String) = c.createStatement().use { it.executeUpdate(sql) }
            // Stand 0.2.0: V001 bis V003, mit Nieser, Einspruch und einem gelöschten Nieser (höhere ID).
            Migrator.migrate(c, files(3))
            c.autoCommit = true
            x("INSERT INTO site VALUES (1, 'Hamburg', 0)")
            x("INSERT INTO office VALUES (1, 1, 'Büro 1', 0)")
            x("INSERT INTO app_user (id, username, password_hash, must_change_password, role, status, created_at) VALUES (1, 'a', 'x', 0, 'ADMIN', 'ACTIVE', 0)")
            val cols = "case_year, case_seq, day, user_id, reporter_id, weight, created_at, sneezer_office_id, sneezer_home, reporter_office_id, reporter_home, witness_id, witness_kind, status"
            x("INSERT INTO sneeze (id, $cols) VALUES (1, 2026, 1, '2026-12-01', 1, 1, 2, 5, 1, 0, 1, 0, NULL, NULL, 'EXPIRED')")
            x("INSERT INTO sneeze (id, $cols) VALUES (2, 2026, 2, '2026-12-01', 1, 1, 1, 6, NULL, 1, NULL, 1, 1, 'VIDEO', 'STRUCK')")
            x("INSERT INTO sneeze (id, $cols) VALUES (3, 2026, 3, '2026-12-02', 1, 1, 1, 7, 1, 0, 1, 0, NULL, NULL, 'ACTIVE')")
            x("DELETE FROM sneeze WHERE id = 3")
            x("INSERT INTO request (id, case_year, case_seq, kind, created_by, created_at, deadline, target_sneeze_id, reason, status) VALUES (1, 2026, 1, 'OBJECTION', 1, 0, 0, 2, 'Husten', 'ACCEPTED')")
            val before = q("SELECT * FROM sneeze ORDER BY id")
            assertFailsWith<java.sql.SQLException> { x("UPDATE sneeze SET status = 'WITHDRAWN' WHERE id = 1") }

            Migrator.migrate(c, files(4))
            c.autoCommit = true
            assertEquals(before, q("SELECT * FROM sneeze ORDER BY id"))
            assertEquals(listOf(listOf("3")), q("SELECT seq FROM sqlite_sequence WHERE name = 'sneeze'"))
            assertTrue(q("SELECT name FROM sqlite_master WHERE name = 'sneeze_neu'").isEmpty())
            assertEquals(listOf(listOf("sneeze_day")), q("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'sneeze' AND name NOT LIKE 'sqlite_%'"))
            assertTrue(q("PRAGMA foreign_key_check").isEmpty())
            assertEquals(listOf(listOf("ok")), q("PRAGMA integrity_check"))
            x("UPDATE sneeze SET status = 'WITHDRAWN' WHERE id = 1")
            assertFailsWith<java.sql.SQLException> { x("UPDATE sneeze SET status = 'QUATSCH' WHERE id = 1") }
            x("PRAGMA foreign_keys = ON")
            assertFailsWith<java.sql.SQLException> { x("DELETE FROM sneeze WHERE id = 2") } // Einspruch verweist weiter darauf
            x("INSERT INTO sneeze ($cols) VALUES (2026, 4, '2026-12-03', 1, 1, 1, 8, 1, 0, 1, 0, NULL, NULL, 'ACTIVE')")
            assertEquals(listOf(listOf("4")), q("SELECT max(id) FROM sneeze"))
        }
        Files.deleteIfExists(f)
    }

    @Test fun `Versionsnummer aus dem Namen`() {
        assertEquals(12, Migrator.versionOf("V012__neu.sql"))
        assertFailsWith<IllegalStateException> { Migrator.versionOf("kaputt.sql") }
    }
}
