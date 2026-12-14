package nieserverwaltung

import nieserverwaltung.db.Sneezes
import nieserverwaltung.domain.Rank
import nieserverwaltung.domain.Ranks
import nieserverwaltung.domain.SneezeStatus
import nieserverwaltung.domain.WitnessKind
import nieserverwaltung.service.ReportOutcome
import nieserverwaltung.web.IdCard
import nieserverwaltung.web.IdCardData
import nieserverwaltung.web.Mrz
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import java.time.Duration
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Dienstgrade und Dienstjahre (SPEC 5.11), reine Funktionen. */
class RanksTest {
    @Test fun `Laufbahn nach gueltigen Niesern`() {
        assertEquals("Niesanwärter", Ranks.of(0).title)
        assertEquals("Nieser auf Probe", Ranks.of(1).title)
        assertEquals("Nieser auf Probe", Ranks.of(9).title)
        assertEquals("Niesassistent", Ranks.of(10).title)
        assertEquals("Oberniesrat", Ranks.of(399).title)
        assertEquals("Ministerialniesdirigent", Ranks.of(10_000).title)
    }

    @Test fun `naechster Dienstgrad und Spitze der Laufbahn`() {
        assertEquals(Rank(10, "Niesassistent"), Ranks.next(3))
        assertEquals(Rank(1, "Nieser auf Probe"), Ranks.next(0))
        assertNull(Ranks.next(750))
    }

    @Test fun `Befoerderungen zwischen zwei Staenden, auch mehrere auf einmal`() {
        assertEquals(listOf("Nieser auf Probe"), Ranks.promotions(0, 1).map { it.title })
        assertEquals(emptyList(), Ranks.promotions(1, 9))
        assertEquals(listOf("Niesassistent", "Niessekretär"), Ranks.promotions(9, 25).map { it.title })
        assertEquals(emptyList(), Ranks.promotions(5, 5))
    }

    @Test fun `Dienstjahre und Jubilaeum, auch am 29_ Februar`() {
        val sworn = LocalDate.of(2026, 11, 27)
        assertEquals(0, Ranks.serviceYears(sworn, LocalDate.of(2027, 11, 26)))
        assertEquals(1, Ranks.serviceYears(sworn, LocalDate.of(2027, 11, 27)))
        assertFalse(Ranks.isJubilee(sworn, sworn))
        assertTrue(Ranks.isJubilee(sworn, LocalDate.of(2027, 11, 27)))
        assertTrue(Ranks.isJubilee(sworn, LocalDate.of(2030, 11, 27)))
        assertFalse(Ranks.isJubilee(sworn, LocalDate.of(2027, 11, 28)))
        val leap = LocalDate.of(2028, 2, 29)
        assertTrue(Ranks.isJubilee(leap, LocalDate.of(2029, 2, 28)))
        assertEquals(1, Ranks.serviceYears(leap, LocalDate.of(2029, 2, 28)))
        assertTrue(Ranks.isJubilee(leap, LocalDate.of(2032, 2, 29)))
        assertFalse(Ranks.isJubilee(leap, LocalDate.of(2032, 2, 28)))
    }
}

/** Maschinenlesbare Zone und Ausweis-SVG (SPEC 7.1). */
class IdCardTest {
    private fun data(name: String = "Kim") = IdCardData(
        name = name, badge = "NV-0007", rank = "Niesassistent", honorific = null, swornDay = LocalDate.of(2026, 12, 3),
        version = "3.0", expired = false, locked = false, noseNo = 4, photo = false, avatarDataUrl = "data:image/svg+xml;base64,AA==",
        signatureDataUrl = null, place = "Büro 1", marks = listOf("ein Doppelnieser"), weeks = 3, months = 1, yearTitles = listOf(2026),
        notes = listOf("NIMMT ES NICHT SO GENAU"), groupName = "Test GmbH",
    )

    @Test fun `Pruefziffer wie im echten Ausweis (ICAO 9303)`() {
        assertEquals(6, Mrz.checkDigit("L898902C3"))
        assertEquals(2, Mrz.checkDigit("740812"))
        assertEquals(9, Mrz.checkDigit("120415"))
    }

    @Test fun `Namen werden fuer die Zone umgeschrieben`() {
        assertEquals("JUERGEN<MUESSIG<OELE", Mrz.name("Jürgen Müßig-Ölé"))
        assertEquals("HATSCHI<HANNES", Mrz.name("  Hatschi-Hannes!! "))
    }

    @Test fun `drei Zeilen zu je 30 Zeichen`() {
        val lines = Mrz.lines(data("Ein sehr sehr langer Anzeigename X"))
        assertEquals(3, lines.size)
        lines.forEach { assertEquals(30, it.length, it) }
        assertTrue(lines[0].startsWith("IDNV<NV0007"))
        assertTrue(lines[1].startsWith("261203"))
    }

    @Test fun `Texte im SVG werden escaped, kein Skript`() {
        val front = IdCard.front(data("Kim & <b>Co</b>"))
        assertTrue(front.contains("KIM &amp; &lt;B&gt;CO&lt;/B&gt;"))
        assertFalse(front.contains("<b>"))
        assertFalse(front.contains("<script", ignoreCase = true))
        assertTrue(front.contains("GESUNDHEITS-AUSWEIS"))
        assertTrue(front.contains("KEIN AMTLICHES DOKUMENT"))
        val back = IdCard.back(data())
        assertTrue(back.contains("NIMMT ES NICHT SO GENAU"))
        assertTrue(back.contains("TASCHENTUCH"))
        assertFalse(back.contains("<script", ignoreCase = true))
    }

    @Test fun `abgelaufener und gesperrter Ausweis bekommen Stempel, Amtsleitung den Ehrentitel`() {
        val front = IdCard.front(data().copy(expired = true, locked = true, honorific = "Schnupfkanzler"))
        assertTrue(front.contains(">ABGELAUFEN<"))
        assertTrue(front.contains(">RUHEND<"))
        assertTrue(front.contains("SCHNUPFKANZLER"))
        assertTrue(front.contains("Abgelaufen"))
    }
}

class PersonnelTest {
    private val f = Fixture()
    private val app = f.app

    @AfterTest fun cleanup() { f.close() }

    private fun status(id: Int) = app.db.read { Sneezes.selectAll().where { Sneezes.id eq id }.single()[Sneezes.status] }
    private fun kimPoints() = app.sneezes.today(f.kim).tiles.first { it.user.id == f.kim.id }.score.points

    @Test fun `eigene Selbstmeldung zurueckziehen, solange niemand bezeugt hat`() {
        val a = app.sneezes.report(f.kim, f.kim.id, 2, null) as ReportOutcome.Booked
        // Andere können eine fremde Selbstmeldung nicht zurückziehen.
        assertFailsWith<UserError> { app.sneezes.withdraw(f.lou, a.sneezeId) }
        assertEquals("${a.caseNo}", app.sneezes.withdraw(f.kim, a.sneezeId))
        assertEquals(SneezeStatus.WITHDRAWN.name, status(a.sneezeId))
        // Bleibt im Protokoll, zählt nicht, gibt keinen Stempel und lässt sich nicht mehr bezeugen.
        val view = app.sneezes.today(f.kim)
        assertEquals(SneezeStatus.WITHDRAWN, view.protocol.single { it.id == a.sneezeId }.status)
        assertTrue(view.pending.isEmpty())
        assertEquals(0, kimPoints())
        assertEquals(0, app.sneezes.today(f.kim).tiles.first { it.user.id == f.kim.id }.card.stamps)
        assertFailsWith<UserError> { app.sneezes.confirm(f.admin, a.sneezeId, null) }
        assertFailsWith<UserError> { app.sneezes.withdraw(f.kim, a.sneezeId) }
    }

    @Test fun `bezeugte Nieser und Fremdmeldungen lassen sich nicht zurueckziehen`() {
        val self = app.sneezes.report(f.kim, f.kim.id, 1, null) as ReportOutcome.Booked
        app.sneezes.confirm(f.admin, self.sneezeId, null)
        assertFailsWith<UserError> { app.sneezes.withdraw(f.kim, self.sneezeId) }
        val other = app.sneezes.report(f.admin, f.kim.id, 1, null) as ReportOutcome.Booked
        assertFailsWith<UserError> { app.sneezes.withdraw(f.kim, other.sneezeId) }
        assertFailsWith<UserError> { app.sneezes.withdraw(f.admin, other.sneezeId) }
        assertEquals(2, kimPoints())
    }

    @Test fun `Zurueckziehen geht nur am selben Tag, der Tagesabschluss laesst den Vermerk stehen`() {
        val a = app.sneezes.report(f.kim, f.kim.id, 1, null) as ReportOutcome.Booked
        val b = app.sneezes.report(f.kim, f.kim.id, 1, null) as ReportOutcome.Booked
        app.sneezes.withdraw(f.kim, a.sneezeId)
        f.clock.advance(Duration.ofHours(16))
        app.closing.closeDue()
        assertEquals(SneezeStatus.WITHDRAWN.name, status(a.sneezeId))
        assertEquals(SneezeStatus.EXPIRED.name, status(b.sneezeId))
        assertFailsWith<UserError> { app.sneezes.withdraw(f.kim, b.sneezeId) }
    }

    @Test fun `Akte zaehlt gueltige Nieser, Dienstgrad und Statistik`() {
        repeat(9) { app.sneezes.report(f.admin, f.kim.id, 1, null) }
        app.sneezes.report(f.lou, f.kim.id, 2, WitnessKind.NEIGHBOR)
        app.sneezes.report(f.kim, f.kim.id, 1, null) // unbestätigt, zählt nicht
        val w = app.sneezes.report(f.kim, f.kim.id, 1, null) as ReportOutcome.Booked
        app.sneezes.withdraw(f.kim, w.sneezeId)
        app.sneezes.report(f.kim, f.lou.id, 1, WitnessKind.VIDEO)
        val r = app.personnel.record(f.kim.id)!!
        assertEquals(10, r.valid)
        assertEquals("Niesassistent", r.rank.title)
        assertEquals("Niessekretär", r.next?.title)
        assertEquals(1, r.doubles)
        assertEquals(1, r.witnessed)
        assertEquals(1, r.withdrawn)
        assertEquals(9, r.favouriteHour) // Testuhr startet um 9 Uhr Berliner Zeit
        assertEquals(LocalDate.of(2026, 11, 27), r.swornDay)
        assertEquals(0, r.serviceYears)
        assertFalse(r.expired)
        assertTrue(r.hasSignature)
        assertNull(r.honorific)
        assertEquals("Schnupfkanzler", app.personnel.record(f.admin.id)!!.honorific)
        assertEquals("Niesassistent", app.sneezes.today(f.kim).tiles.first { it.user.id == f.kim.id }.rank)
    }

    @Test fun `Verzeichnis ohne geloeschte Accounts, gesperrte bleiben sichtbar`() {
        app.accounts.delete(f.lou.id)
        assertNull(app.personnel.record(f.lou.id))
        assertEquals(setOf("Admin", "Kim"), app.personnel.directory().map { it.user.name }.toSet())
        app.accounts.setLocked(f.kim.id, true)
        assertTrue(app.personnel.directory().any { it.user.id == f.kim.id })
    }

    @Test fun `Amtsblatt meldet Befoerderungen und Dienstjubilaeen`() {
        app.sneezes.report(f.admin, f.kim.id, 1, null)
        f.clock.advance(Duration.ofHours(16))
        app.closing.closeDue()
        val g = app.hall.gazettes().first()
        assertEquals(listOf("Kim" to "Nieser auf Probe"), g.promotions.map { it.first.name to it.second })
        assertTrue(g.jubilees.isEmpty())
        val inAYear = app.db.read { app.personnel.jubileesOn(LocalDate.of(2027, 11, 27)) }
        assertEquals(listOf("Admin", "Kim", "Lou"), inAYear.map { it.first.name })
        assertTrue(inAYear.all { it.second == 1 })
        assertTrue(app.db.read { app.personnel.jubileesOn(LocalDate.of(2027, 11, 28)) }.isEmpty())
    }
}
