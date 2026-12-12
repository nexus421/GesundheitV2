package nieserverwaltung

import nieserverwaltung.domain.*
import nieserverwaltung.security.Passwords
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.*

class ScoringTest {
    private fun ok(double: Boolean = false) = SneezeFact(double, SneezeStatus.ACTIVE, witnessed = true)

    @Test fun `ein gueltiger Nieser gibt einen Punkt (§6_1)`() {
        assertEquals(1, Scoring.score(DayInput(listOf(ok()))).points)
    }

    @Test fun `Doppelnieser zaehlt einfach (§3_4_1)`() {
        assertEquals(2, Scoring.score(DayInput(listOf(ok(double = true), ok()))).points)
    }

    @Test fun `eingeloeste Karte zaehlt eins, ohne Faktor und ohne Taschentuch (§3_4_2)`() {
        val r = Scoring.score(DayInput(List(3) { ok() }, tissue = true, friday13 = true, birthday = true, redeemed = 2))
        assertEquals(2, r.bonus)
        assertEquals(1 * 6 + 2, r.points)
    }

    @Test fun `eingeloeste Karte zaehlt nur mit eigenem gueltigem Nieser (§3_4_2)`() {
        val unbezeugt = SneezeFact(false, SneezeStatus.ACTIVE, witnessed = false)
        assertEquals(0, Scoring.score(DayInput(listOf(unbezeugt), redeemed = 1)).points)
        assertEquals(0, Scoring.score(DayInput(List(2) { ok() }, excluded = true, redeemed = 1)).points)
        assertEquals(2, Scoring.score(DayInput(listOf(ok()), redeemed = 1)).points)
    }

    @Test fun `ohne Zeugen, rueckgaengig, gestrichen oder verfallen zaehlt nicht`() {
        val s = listOf(
            SneezeFact(false, SneezeStatus.ACTIVE, witnessed = false),
            SneezeFact(false, SneezeStatus.UNDONE, witnessed = true),
            SneezeFact(false, SneezeStatus.STRUCK, witnessed = true),
            SneezeFact(false, SneezeStatus.EXPIRED, witnessed = false),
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

class StampCardTest {
    @Test fun `fuenf Stempel ergeben eine volle Karte, danach beginnt eine neue (§3_4_1)`() {
        val c = StampCard(stamps = 7, size = 5, redeemed = 0)
        assertEquals(1, c.full)
        assertEquals(2, c.progress)
        assertEquals(1, c.available)
    }

    @Test fun `eingeloeste Karten sind nicht mehr verfuegbar`() {
        assertEquals(1, StampCard(stamps = 10, size = 5, redeemed = 1).available)
        assertEquals(0, StampCard(stamps = 10, size = 5, redeemed = 2).available)
    }

    @Test fun `gestrichener Stempel nach Einloesung macht nichts negativ`() {
        val c = StampCard(stamps = 4, size = 5, redeemed = 1)
        assertEquals(0, c.available)
        assertEquals(4, c.progress)
    }

    @Test fun `kleinere Karte gilt sofort`() {
        assertEquals(2, StampCard(stamps = 7, size = 3, redeemed = 0).available)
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
        assertEquals(5, c.stampCard)
    }

    @Test fun stempelkarte() {
        assertEquals(4, Config.parse(arrayOf("--stempelkarte", "4")).stampCard)
        assertEquals(7, Config.parse(arrayOf("--stempelkarte=7")).stampCard)
        assertFailsWith<IllegalArgumentException> { Config.parse(arrayOf("--stempelkarte", "0")) }
        assertFailsWith<IllegalArgumentException> { Config.parse(arrayOf("--stempelkarte", "100")) }
        assertFailsWith<IllegalArgumentException> { Config.parse(arrayOf("--stempelkarte", "fünf")) }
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
        assertTrue(Config.parse(arrayOf("--version")).version)
    }
}

class QuizTest {
    @Test fun `vier Fragen mit je einer richtigen und zwei falschen Antworten (SPEC 4)`() {
        assertEquals(4, Quiz.POOL.size)
        Quiz.POOL.forEach { q ->
            assertEquals(2, q.wrong.size, q.text)
            assertTrue(q.correct !in q.wrong, q.text)
            assertTrue(q.paragraph.isNotBlank(), q.text)
        }
    }

    @Test fun `gezogen werden zwei verschiedene Fragen`() {
        repeat(20) { seed ->
            val d = Quiz.draw(kotlin.random.Random(seed))
            assertEquals(2, d.size)
            assertEquals(2, d.map { it.text }.toSet().size)
        }
    }
}
