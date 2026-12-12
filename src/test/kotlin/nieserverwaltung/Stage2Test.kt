package nieserverwaltung

import nieserverwaltung.db.Awards
import nieserverwaltung.db.Exclusions
import nieserverwaltung.db.Gazettes
import nieserverwaltung.db.RuleVersions
import nieserverwaltung.db.Signatures
import nieserverwaltung.db.Sneezes
import nieserverwaltung.domain.Decision
import nieserverwaltung.domain.RequestKind
import nieserverwaltung.domain.Tally
import nieserverwaltung.domain.Voting
import nieserverwaltung.domain.WitnessKind
import nieserverwaltung.service.ETERNAL_RULES_REFUSAL
import nieserverwaltung.service.QUORUM_REFUSAL
import nieserverwaltung.service.ReportOutcome
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class VotingTest {
    private fun d(kind: RequestKind, eligible: Int, yes: Int, no: Int, end: Boolean = false) = Voting.decide(kind, Tally(eligible, yes, no), end)

    @Test fun `Mehrheit mit mindestens zwei Stimmen`() {
        assertEquals(Decision.ACCEPTED, d(RequestKind.TISSUE, 3, 2, 0))
        assertEquals(Decision.OPEN, d(RequestKind.TISSUE, 3, 1, 0))
        assertEquals(Decision.REJECTED, d(RequestKind.TISSUE, 3, 1, 0, end = true)) // nur eine Stimme (§13.2)
        assertEquals(Decision.REJECTED, d(RequestKind.SABOTAGE, 2, 1, 1)) // Gleichstand
    }

    @Test fun `Einspruch bei Gleichstand abgelehnt, der Nieser zaehlt §13_3`() {
        assertEquals(Decision.REJECTED, d(RequestKind.OBJECTION, 4, 2, 2))
        assertEquals(Decision.ACCEPTED, d(RequestKind.OBJECTION, 4, 3, 1))
    }

    @Test fun `Ergebnis steht frueh fest`() {
        assertEquals(Decision.REJECTED, d(RequestKind.OBJECTION, 5, 0, 3)) // 2 fehlende Ja reichen nicht
        assertEquals(Decision.ACCEPTED, d(RequestKind.OBJECTION, 5, 3, 0))
        assertEquals(Decision.OPEN, d(RequestKind.OBJECTION, 5, 2, 0))
    }

    @Test fun `Einstimmig heisst alle Stimmberechtigten §13_4`() {
        assertEquals(Decision.OPEN, d(RequestKind.FRAUD, 3, 2, 0))
        assertEquals(Decision.ACCEPTED, d(RequestKind.FRAUD, 3, 3, 0))
        assertEquals(Decision.REJECTED, d(RequestKind.FRAUD, 3, 1, 1))
        assertEquals(Decision.REJECTED, d(RequestKind.RULE, 3, 2, 0, end = true))
        assertEquals(Decision.REJECTED, d(RequestKind.RULE, 1, 1, 0, end = true)) // Quorum
    }

    @Test fun `knappes Urteil`() {
        assertTrue(Voting.isClose(Tally(4, 2, 1)))
        assertFalse(Voting.isClose(Tally(4, 3, 1)))
    }

    @Test fun `Paragraph 1 und 9 bleiben unantastbar`() {
        assertTrue(Voting.touchesEternalRules("§9 wird gestrichen"))
        assertTrue(Voting.touchesEternalRules("Wir ändern §1 Grundregel"))
        assertFalse(Voting.touchesEternalRules("Gemäß §1 gilt Fairness auch in der Kaffeeküche"))
        assertFalse(Voting.touchesEternalRules("§10 und §13.4 bleiben, wir ändern nichts an §11"))
    }
}

class RequestServiceTest {
    private val f = Fixture()
    private val app = f.app

    @AfterTest fun cleanup() { f.close() }

    @Test fun `Einspruch angenommen streicht den Nieser und seinen Stempel`() {
        val s = app.sneezes.report(f.admin, f.kim.id, 2, null) as ReportOutcome.Booked
        val r = app.requests.create(f.lou, RequestKind.OBJECTION, sneezeId = s.sneezeId, reason = "Das war ein Husten.")
        assertEquals(f.kim.id, r.target?.id)
        assertFalse(r.voters.any { it.id == f.kim.id }, "die niesende Person stimmt nicht mit")
        assertFailsWith<UserError> { app.requests.vote(f.kim, r.id, false) }
        app.requests.vote(f.lou, r.id, true)
        val done = app.requests.vote(f.admin, r.id, true)
        assertEquals(Decision.ACCEPTED, done.status)
        app.db.read { assertEquals("STRUCK", Sneezes.selectAll().where { Sneezes.id eq s.sneezeId }.single()[Sneezes.status]) }
        assertEquals(0, app.sneezes.today(f.kim).tiles.first { it.user.id == f.kim.id }.card.stamps)
        assertFailsWith<UserError> { app.requests.vote(f.lou, r.id, true) }
    }

    @Test fun `Einspruch nur einmal je Nieser`() {
        val s = app.sneezes.report(f.admin, f.kim.id, 1, null) as ReportOutcome.Booked
        app.requests.create(f.lou, RequestKind.OBJECTION, sneezeId = s.sneezeId, reason = "Zu leise.")
        assertFailsWith<UserError> { app.requests.create(f.admin, RequestKind.OBJECTION, sneezeId = s.sneezeId, reason = "Noch einer.") }
    }

    @Test fun `Taschentuch halbiert, Sabotage nur durch die geschaedigte Person`() {
        repeat(3) { app.sneezes.report(f.admin, f.kim.id, 1, null) }
        val t = app.requests.create(f.admin, RequestKind.TISSUE, targetUserId = f.kim.id, reason = "Heuschnupfen.")
        app.requests.vote(f.admin, t.id, true)
        app.requests.vote(f.lou, t.id, true)
        assertEquals(1, app.sneezes.today(f.kim).tiles.first { it.user.id == f.kim.id }.score.points)
        assertFailsWith<UserError> { app.requests.create(f.lou, RequestKind.TISSUE, targetUserId = f.kim.id, reason = "Nochmal.") }

        val sab = app.requests.create(f.lou, RequestKind.SABOTAGE, targetUserId = f.kim.id, reason = "Hat mir die Nase zugehalten.")
        assertEquals(f.lou.id, sab.createdBy.id)
        app.requests.vote(f.admin, sab.id, true)
        app.requests.vote(f.lou, sab.id, true)
        val tiles = app.sneezes.today(f.kim).tiles.associateBy { it.user.id }
        assertEquals(1, tiles.getValue(f.lou.id).score.points)
        assertEquals(1 - 1, tiles.getValue(f.kim.id).score.points)
        assertFailsWith<UserError> { app.requests.create(f.lou, RequestKind.SABOTAGE, targetUserId = f.lou.id, reason = "Ich mich selbst.") }
    }

    @Test fun `Betrug braucht alle Stimmen und schliesst Tage aus`() {
        val r = app.requests.create(f.admin, RequestKind.FRAUD, targetUserId = f.kim.id, reason = "Pfeffer geschnupft.", exclusionDays = 2)
        app.requests.vote(f.admin, r.id, true)
        assertEquals(Decision.OPEN, app.requests.byId(r.id)!!.status)
        assertEquals(Decision.ACCEPTED, app.requests.vote(f.lou, r.id, true).status)
        app.db.read { assertEquals(2, Exclusions.selectAll().where { Exclusions.userId eq f.kim.id }.count()) }
        assertFailsWith<UserError> { app.sneezes.report(f.admin, f.kim.id, 1, null) }
        assertFailsWith<UserError> { app.requests.create(f.admin, RequestKind.FRAUD, targetUserId = f.lou.id, reason = "x", exclusionDays = 1) }
    }

    @Test fun `ohne Quorum kein Antrag`() {
        app.accounts.setLocked(f.lou.id, true)
        val e = assertFailsWith<UserError> { app.requests.create(f.admin, RequestKind.TISSUE, targetUserId = f.kim.id, reason = "Schnupfen.") }
        assertEquals(QUORUM_REFUSAL, e.message)
    }

    @Test fun `Frist laeuft ab, fehlende Stimmen zaehlen nicht`() {
        val r = app.requests.create(f.admin, RequestKind.TISSUE, targetUserId = f.kim.id, reason = "Schnupfen.")
        app.requests.vote(f.admin, r.id, true)
        f.clock.advance(Duration.ofDays(2))
        app.requests.finalizeDue()
        assertEquals(Decision.REJECTED, app.requests.byId(r.id)!!.status)
    }

    @Test fun `Regelantrag wird Paragraph 14 in Fassung 3_1`() {
        val e = assertFailsWith<UserError> {
            app.requests.create(f.kim, RequestKind.RULE, reason = "Ewigkeit war gestern.", ruleTitle = "Neu", ruleText = "§9 wird gestrichen, ab sofort Mehrheit.")
        }
        assertEquals(ETERNAL_RULES_REFUSAL, e.message)
        val r = app.requests.create(f.kim, RequestKind.RULE, reason = "Fairness.", ruleTitle = "Kaffeeküche", ruleText = "Nieser in der Kaffeeküche zählen doppelt so laut.")
        assertEquals(3, r.voters.size)
        app.requests.vote(f.kim, r.id, true)
        app.requests.vote(f.lou, r.id, true)
        assertEquals(Decision.ACCEPTED, app.requests.vote(f.admin, r.id, true).status)
        val v = app.rules.current()
        assertEquals("3.1", v.version)
        val p14 = v.paragraphs.single { it.no == 14 }
        assertEquals("Kaffeeküche", p14.title)
        app.db.read { assertEquals(3, Signatures.selectAll().where { (Signatures.kind eq "RULE_VOTE") and (Signatures.ruleVersionId eq v.id) }.count()) }
        assertFalse(app.rules.needsResign(f.kim), "eine Unterfassung braucht keine neue Unterschrift")
    }

    @Test fun `neue Datenbank startet mit Fassung 3_0 und setzt die Kartengroesse ein`() {
        val v = app.rules.current()
        assertEquals("3.0", v.version)
        assertEquals(1, app.rules.versions().size)
        assertTrue("{stempelkarte}" !in v.text)
        assertTrue("mit 5 Stempeln" in v.text)
    }

    @Test fun `Fassung 2_x wird beim Start zu 3_0, Ehrenregeln bleiben`() {
        app.db.write {
            RuleVersions.update({ RuleVersions.version eq "3.0" }) {
                it[version] = "2.0"
                it[major] = 2
            }
            RuleVersions.insert {
                it[version] = "2.1"
                it[major] = 2
                it[minor] = 1
                it[textMarkdown] = "## §1 Grundregel\n\nAlt.\n\n## §14 Kaffeeküche\n\nZählt doppelt so laut.\n"
                it[validFrom] = f.clock.millis()
            }
        }
        app.rules.seed()
        app.rules.seed()
        val v = app.rules.current()
        assertEquals("3.0", v.version)
        assertEquals(3, app.rules.versions().size)
        assertEquals("Kaffeeküche", v.paragraphs.single { it.no == 14 }.title)
        assertTrue("Stempelkarte" in v.text)
        assertTrue(app.rules.needsResign(f.kim))
    }

    @Test fun `neue Hauptfassung verlangt Unterschrift`() {
        app.db.write {
            RuleVersions.insert {
                it[version] = "4.0"
                it[major] = 4
                it[minor] = 0
                it[textMarkdown] = "## §1 Grundregel\n\nSpirit of the Game."
                it[validFrom] = f.clock.millis()
            }
        }
        assertTrue(app.rules.needsResign(f.kim))
        app.rules.signNewMajor(f.kim, f.sig)
        assertFalse(app.rules.needsResign(f.kim))
    }
}

class ClosingTest {
    // Montag, 22.12.2025, 09:00: kurz vor Jahresende für den Jahressieger
    private val f = Fixture(ZonedDateTime.of(2025, 12, 22, 9, 0, 0, 0, BERLIN))
    private val app = f.app

    @AfterTest fun cleanup() { f.close() }

    private fun nextDay(hour: Int = 9) {
        val z = f.clock.now.atZone(BERLIN)
        f.clock.now = z.toLocalDate().plusDays(1).atTime(hour, 0).atZone(BERLIN).toInstant()
    }

    @Test fun `offene Antraege halten den Abschluss bis 12 Uhr auf`() {
        app.sneezes.report(f.admin, f.kim.id, 1, null)
        val r = app.requests.create(f.admin, RequestKind.TISSUE, targetUserId = f.kim.id, reason = "Schnupfen.")
        nextDay(hour = 1)
        assertTrue(app.closing.closeDue().isEmpty())
        app.requests.vote(f.admin, r.id, true)
        app.requests.vote(f.lou, r.id, true)
        assertEquals(listOf(LocalDate.of(2025, 12, 22)), app.closing.closeDue())
        app.db.read { assertNotNull(Gazettes.selectAll().where { Gazettes.day eq "2025-12-22" }.singleOrNull()) }
    }

    @Test fun `Frist 12 Uhr schliesst auch mit offenem Antrag`() {
        app.sneezes.report(f.admin, f.kim.id, 1, null)
        val r = app.requests.create(f.admin, RequestKind.TISSUE, targetUserId = f.kim.id, reason = "Schnupfen.")
        nextDay(hour = 12)
        assertEquals(1, app.closing.closeDue().size)
        assertEquals(Decision.REJECTED, app.requests.byId(r.id)!!.status)
    }

    @Test fun `fuenf Tagessiege ergeben Nieser der Woche, Jahressieger steht vorzeitig fest`() {
        // 22. bis 26.12.: Kim gewinnt jeden Tag
        repeat(5) {
            app.sneezes.report(f.admin, f.kim.id, 1, null)
            nextDay()
            app.closing.closeDue()
        }
        app.db.read {
            assertEquals(5, Awards.selectAll().where { (Awards.userId eq f.kim.id) and (Awards.kind eq "DAY") }.count())
            assertEquals(1, Awards.selectAll().where { (Awards.userId eq f.kim.id) and (Awards.kind eq "WEEK") }.count())
            // Nach dem 26.12. sind noch 5 Tage offen, Vorsprung 5: noch nicht garantiert.
            assertEquals(0, Awards.selectAll().where { Awards.kind eq "YEAR" }.count())
        }
        app.sneezes.report(f.admin, f.kim.id, 1, null)
        nextDay()
        app.closing.closeDue() // 27.12.: Vorsprung 6 > 4 offene Tage
        app.db.read { assertEquals(f.kim.id, Awards.selectAll().where { Awards.kind eq "YEAR" }.single()[Awards.userId]) }
        assertEquals(listOf(f.kim.id), app.hall.yearStatus(2025).winners.map { it.id })
        assertEquals(f.kim.id, app.hall.ranking(2025).first().user.id)
        assertTrue(app.hall.curiosities(2025).isNotEmpty())
        val g = app.hall.gazettes().first()
        assertTrue(g.headline.contains("Nieser des Jahres"), g.headline)
    }

    @Test fun `zwanzig Tagessiege ergeben Nieser des Monats`() {
        app.db.write {
            repeat(19) { i ->
                Awards.insert {
                    it[userId] = f.kim.id
                    it[kind] = "DAY"
                    it[year] = 2025
                    it[day] = "2025-01-%02d".format(i + 1)
                    it[createdAt] = 0
                }
                if ((i + 1) % 5 == 0) Awards.insert {
                    it[userId] = f.kim.id
                    it[kind] = "WEEK"
                    it[year] = 2025
                    it[day] = "2025-01-%02d".format(i + 1)
                    it[createdAt] = 0
                }
            }
        }
        app.sneezes.report(f.admin, f.kim.id, 1, null)
        nextDay()
        app.closing.closeDue()
        app.db.read { assertEquals(1, Awards.selectAll().where { (Awards.userId eq f.kim.id) and (Awards.kind eq "MONTH") }.count()) }
    }

    @Test fun `Gleichstand am 31_12 ehrt alle`() {
        f.clock.now = ZonedDateTime.of(2025, 12, 31, 9, 0, 0, 0, BERLIN).toInstant()
        app.sneezes.report(f.admin, f.kim.id, 1, null)
        app.sneezes.report(f.kim, f.lou.id, 1, WitnessKind.NEIGHBOR)
        nextDay()
        app.closing.closeDue()
        assertEquals(setOf(f.kim.id, f.lou.id), app.hall.yearStatus(2025).winners.map { it.id }.toSet())
    }
}
