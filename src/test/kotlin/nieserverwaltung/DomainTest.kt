package nieserverwaltung

import nieserverwaltung.domain.Calendar
import nieserverwaltung.domain.DayInput
import nieserverwaltung.domain.Scoring
import nieserverwaltung.domain.SneezeFact
import nieserverwaltung.domain.SneezeStatus
import nieserverwaltung.domain.WitnessKind
import nieserverwaltung.domain.Witnessing
import nieserverwaltung.domain.Workplace
import nieserverwaltung.security.Passwords
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScoringTest {
    private fun ok(weight: Int = 1) = SneezeFact(weight, SneezeStatus.ACTIVE, witnessed = true)

    @Test fun `ein gueltiger Nieser gibt einen Punkt (§6_1)`() {
        assertEquals(1, Scoring.score(DayInput(listOf(ok()))).points)
    }

    @Test fun `Doppelnieser zaehlt zwei (§3_4_1)`() {
        assertEquals(3, Scoring.score(DayInput(listOf(ok(2), ok()))).points)
    }

    @Test fun `ohne Zeugen, rueckgaengig, gestrichen oder verfallen zaehlt nicht`() {
        val s = listOf(
            SneezeFact(1, SneezeStatus.ACTIVE, witnessed = false),
            SneezeFact(1, SneezeStatus.UNDONE, witnessed = true),
            SneezeFact(1, SneezeStatus.STRUCK, witnessed = true),
            SneezeFact(1, SneezeStatus.EXPIRED, witnessed = false),
            ok(),
        )
        assertEquals(1, Scoring.score(DayInput(s)).raw)
    }

    @Test fun `Taschentuch zaehlt jeden zweiten, abgerundet (§4_4)`() {
        val seven = List(7) { ok() }
        val r = Scoring.score(DayInput(seven, tissue = true))
        assertEquals(7, r.raw)
        assertEquals(3, r.counted)
        assertEquals(3, r.points)
    }

    @Test fun `Freitag der 13 dreifach, Geburtstag doppelt, beides sechsfach §6_4`() {
        val two = List(2) { ok() }
        assertEquals(6, Scoring.score(DayInput(two, friday13 = true)).points)
        assertEquals(4, Scoring.score(DayInput(two, birthday = true)).points)
        val both = Scoring.score(DayInput(two, friday13 = true, birthday = true))
        assertEquals(6, both.factor)
        assertEquals(12, both.points)
    }

    @Test fun `Faktor wirkt nach dem Taschentuch (§6_4)`() {
        val five = List(5) { ok() }
        assertEquals(2 * 3, Scoring.score(DayInput(five, tissue = true, friday13 = true)).points)
    }

    @Test fun `Sabotage wird weder vervielfacht noch halbiert und kann negativ machen (§5_1)`() {
        val r = Scoring.score(DayInput(List(3) { ok() }, tissue = true, birthday = true, sabotageGained = 1, sabotageLost = 2))
        assertEquals(1 * 2 + 1 - 2, r.points)
        assertEquals(-1, Scoring.score(DayInput(emptyList(), sabotageLost = 1)).points)
    }

    @Test fun `Ausschluss streicht Nieser, Sabotagepunkte bleiben (§5_2)`() {
        val r = Scoring.score(DayInput(List(4) { ok() }, excluded = true, sabotageGained = 1))
        assertEquals(0, r.raw)
        assertEquals(1, r.points)
    }

    @Test fun `Nieser des Tages alle mit Hoechstpunktzahl nur ueber null §8_1`() {
        assertEquals(setOf("a", "b"), Scoring.winners(mapOf("a" to 3, "b" to 3, "c" to 1)))
        assertEquals(emptySet(), Scoring.winners(mapOf("a" to 0, "b" to -1)))
        assertEquals(emptySet(), Scoring.winners(emptyMap<String, Int>()))
    }
}

class CalendarTest {
    @Test fun freitag13() {
        assertTrue(Calendar.isFriday13(LocalDate.of(2026, 2, 13)))
        assertTrue(Calendar.isFriday13(LocalDate.of(2026, 3, 13)))
        assertFalse(Calendar.isFriday13(LocalDate.of(2026, 1, 13)))
        assertFalse(Calendar.isFriday13(LocalDate.of(2026, 2, 6)))
    }

    @Test fun `Geburtstag am 29_02 in Nicht-Schaltjahren am 28_02`() {
        assertTrue(Calendar.isBirthday(2, 29, LocalDate.of(2027, 2, 28)))
        assertFalse(Calendar.isBirthday(2, 29, LocalDate.of(2027, 3, 1)))
        assertTrue(Calendar.isBirthday(2, 29, LocalDate.of(2028, 2, 29)))
        assertFalse(Calendar.isBirthday(2, 29, LocalDate.of(2028, 2, 28)))
        assertTrue(Calendar.isBirthday(11, 28, LocalDate.of(2026, 11, 28)))
        assertFalse(Calendar.isBirthday(null, null, LocalDate.of(2026, 11, 28)))
    }

    @Test fun `Abstimmungsfrist 12 Uhr am Folgetag (§13_5)`() {
        val d = Calendar.dayRequestDeadline(LocalDate.of(2026, 11, 28), ZoneId.of("Europe/Berlin"))
        assertEquals("2026-11-29T12:00+01:00[Europe/Berlin]", d.toString())
    }

    @Test fun gueltigeTage() {
        assertTrue(Calendar.isValidMonthDay(2, 29))
        assertFalse(Calendar.isValidMonthDay(2, 30))
        assertFalse(Calendar.isValidMonthDay(4, 31))
        assertFalse(Calendar.isValidMonthDay(13, 1))
    }
}

class WitnessTest {
    private val b1 = Workplace.Office(1, siteId = 10)
    private val b2 = Workplace.Office(2, siteId = 10)
    private val fremd = Workplace.Office(3, siteId = 20)
    private val home = Workplace.HomeOffice

    @Test fun `Zeugen-Tabelle (SPEC 5_3)`() {
        assertEquals(listOf(WitnessKind.SAME_OFFICE), Witnessing.options(b1, b1))
        assertEquals(listOf(WitnessKind.NEIGHBOR, WitnessKind.VIDEO), Witnessing.options(b1, b2))
        assertEquals(listOf(WitnessKind.VIDEO), Witnessing.options(b1, fremd))
        assertEquals(listOf(WitnessKind.VIDEO), Witnessing.options(home, b1))
        assertEquals(listOf(WitnessKind.VIDEO), Witnessing.options(b1, home))
        assertEquals(listOf(WitnessKind.VIDEO), Witnessing.options(home, home))
    }

    @Test fun `nur im selben Buero ohne Rueckfrage`() {
        assertFalse(Witnessing.needsDialog(listOf(WitnessKind.SAME_OFFICE)))
        assertTrue(Witnessing.needsDialog(listOf(WitnessKind.VIDEO)))
    }
}

class PasswordsTest {
    @Test fun `Argon2id im PHC-Format, pruefbar`() {
        val h = Passwords.hash("geheim123")
        assertTrue(h.startsWith("\$argon2id\$v=19\$m=19456,t=2,p=1\$"))
        assertTrue(Passwords.verify("geheim123", h))
        assertFalse(Passwords.verify("geheim124", h))
        assertFalse(Passwords.needsRehash(h))
    }

    @Test fun `gleiches Passwort, anderer Salt`() {
        val a = Passwords.hash("abcdefgh")
        val b = Passwords.hash("abcdefgh")
        assertTrue(a != b)
    }

    @Test fun `kaputte oder schwache Hashes`() {
        assertFalse(Passwords.verify("x", "kein-hash"))
        assertFalse(Passwords.verify("x", "!"))
        assertTrue(Passwords.needsRehash("\$argon2id\$v=19\$m=4096,t=1,p=1\$AAAA\$AAAA"))
    }
}

class ConfigTest {
    @Test fun standardwerte() {
        val c = Config.parse(emptyArray())
        assertEquals(8080, c.port)
        assertEquals("0.0.0.0", c.host)
        assertEquals("data", c.dataDir.toString())
    }

    @Test fun argumente() {
        val c = Config.parse(arrayOf("--port", "9000", "--data-dir=/srv/niesen", "--host", "127.0.0.1"))
        assertEquals(9000, c.port)
        assertEquals("/srv/niesen", c.dataDir.toString())
        assertEquals("127.0.0.1", c.host)
    }

    @Test fun fehler() {
        assertFailsWith<IllegalArgumentException> { Config.parse(arrayOf("--port", "0")) }
        assertFailsWith<IllegalArgumentException> { Config.parse(arrayOf("--port")) }
        assertFailsWith<IllegalArgumentException> { Config.parse(arrayOf("--unsinn")) }
    }
}
