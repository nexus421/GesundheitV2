package nieserverwaltung

import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.parameters
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import nieserverwaltung.service.Images
import nieserverwaltung.web.module
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.update
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WebTest {
    private val f = Fixture()

    @AfterTest fun cleanup() { f.close() }

    private fun ApplicationTestBuilder.setup() {
        application { module(f.app) }
    }

    private suspend fun ApplicationTestBuilder.loginKim(): Pair<String, String> {
        val client = createClient { followRedirects = false }
        val r = client.submitForm("/anmelden", parameters { append("benutzername", "kim"); append("passwort", "startpasswort") }) {
            header(HttpHeaders.Origin, "http://localhost")
        }
        val cookie = r.headers.getAll(HttpHeaders.SetCookie)!!.first { it.startsWith("nv_sitzung=") }.substringBefore(';')
        val token = cookie.substringAfter('=')
        val csrf = f.app.accounts.session(token)!!.csrf
        return cookie to csrf
    }

    @Test fun `Sicherheits-Header auf jeder Seite`() = testApplication {
        setup()
        val r = createClient { followRedirects = false }.get("/anmelden")
        assertEquals(HttpStatusCode.OK, r.status)
        assertTrue(r.headers["Content-Security-Policy"]!!.contains("script-src 'self'"))
        assertEquals("nosniff", r.headers["X-Content-Type-Options"])
        assertEquals("DENY", r.headers["X-Frame-Options"])
    }

    @Test
    fun `healthz ohne Anmeldung`() = testApplication {
        setup()
        val r = createClient { }.get("/healthz")
        assertEquals(HttpStatusCode.OK, r.status)
        assertEquals("ok", r.bodyAsText())
    }

    @Test fun `ohne Anmeldung zur Anmeldung`() = testApplication {
        setup()
        val r = createClient { followRedirects = false }.get("/heute")
        assertEquals(HttpStatusCode.Found, r.status)
        assertEquals("/anmelden", r.headers[HttpHeaders.Location])
    }

    @Test fun `fremder Ursprung wird abgewiesen`() = testApplication {
        setup()
        val client = createClient { followRedirects = false }
        val evil = client.submitForm("/anmelden", parameters { append("benutzername", "kim"); append("passwort", "startpasswort") }) {
            header(HttpHeaders.Origin, "https://boese.example")
        }
        assertEquals(HttpStatusCode.Forbidden, evil.status)
        val none = client.submitForm("/anmelden", parameters { append("benutzername", "kim"); append("passwort", "startpasswort") })
        assertEquals(HttpStatusCode.Forbidden, none.status)
    }

    @Test fun `Session-Cookie HttpOnly und SameSite`() = testApplication {
        setup()
        val r = createClient { followRedirects = false }.submitForm("/anmelden", parameters { append("benutzername", "kim"); append("passwort", "startpasswort") }) {
            header(HttpHeaders.Origin, "http://localhost")
        }
        val c = r.headers.getAll(HttpHeaders.SetCookie)!!.first { it.startsWith("nv_sitzung=") }
        assertTrue(c.contains("HttpOnly"))
        assertTrue(c.contains("SameSite=Lax"))
    }

    @Test fun `Aktion ohne CSRF-Token wird abgewiesen, mit Token verbucht`() = testApplication {
        setup()
        val (cookie, csrf) = loginKim()
        val client = createClient { followRedirects = false }
        val ohne = client.post("/nieser/${f.admin.id}") {
            header(HttpHeaders.Cookie, cookie)
            header(HttpHeaders.Origin, "http://localhost")
        }
        assertEquals(HttpStatusCode.Forbidden, ohne.status)
        val mit = client.submitForm("/nieser/${f.admin.id}", parameters { append("gewicht", "1") }) {
            header(HttpHeaders.Cookie, cookie)
            header(HttpHeaders.Origin, "http://localhost")
            header("X-CSRF-Token", csrf)
            header("HX-Request", "true")
        }
        assertEquals(HttpStatusCode.OK, mit.status)
        assertTrue(mit.bodyAsText().contains("VERBUCHT"))
        assertEquals("heute-geaendert", mit.headers["HX-Trigger"])
    }

    @Test fun `Stempelkarte auf Heute und Einloesen nur mit CSRF`() = testApplication {
        setup()
        val (cookie, csrf) = loginKim()
        repeat(5) { f.app.sneezes.report(f.admin, f.kim.id, 2, null) }
        val client = createClient { followRedirects = false }
        val heute = client.get("/heute") { header(HttpHeaders.Cookie, cookie) }.bodyAsText()
        assertTrue(heute.contains("Ihre Stempelkarte: 0 von 5"))
        assertTrue(heute.contains("Karte einlösen"))
        val ohne = client.post("/stempelkarte/einloesen") {
            header(HttpHeaders.Cookie, cookie)
            header(HttpHeaders.Origin, "http://localhost")
        }
        assertEquals(HttpStatusCode.Forbidden, ohne.status)
        val mit = client.post("/stempelkarte/einloesen") {
            header(HttpHeaders.Cookie, cookie)
            header(HttpHeaders.Origin, "http://localhost")
            header("X-CSRF-Token", csrf)
            header("HX-Request", "true")
        }
        assertTrue(mit.bodyAsText().contains("EINGELÖST"))
        assertEquals(6, f.app.sneezes.today(f.kim).tiles.first { it.user.id == f.kim.id }.score.points)
    }

    @Test fun `Vermerk steht auf dem Ausweis`() = testApplication {
        setup()
        val (cookie, _) = loginKim()
        val client = createClient { followRedirects = false }
        assertFalse(client.get("/ausweis") { header(HttpHeaders.Cookie, cookie) }.bodyAsText().contains("NIMMT ES NICHT SO GENAU"))
        f.app.db.write { nieserverwaltung.db.Users.update({ nieserverwaltung.db.Users.id eq f.kim.id }) { it[nieserverwaltung.db.Users.careless] = true } }
        assertTrue(client.get("/ausweis") { header(HttpHeaders.Cookie, cookie) }.bodyAsText().contains("NIMMT ES NICHT SO GENAU"))
    }

    @Test fun `neue Seiten erreichbar, Urkunde erst mit Jahressieger`() = testApplication {
        setup()
        val (cookie, csrf) = loginKim()
        val client = createClient { followRedirects = false }
        for (path in listOf("/heute", "/akten", "/ruhmeshalle", "/amtsblatt", "/regelwerk", "/ausweis")) {
            val r = client.get(path) { header(HttpHeaders.Cookie, cookie) }
            assertEquals(HttpStatusCode.OK, r.status, path)
            assertTrue(r.bodyAsText().contains("Hauptnavigation"), path)
        }
        assertEquals(HttpStatusCode.NotFound, client.get("/urkunde/2026") { header(HttpHeaders.Cookie, cookie) }.status)
        val antrag = client.submitForm(
            "/akten/antrag",
            parameters {
                append("_csrf", csrf); append("art", "TISSUE"); append("person", f.lou.id.toString()); append("begruendung", "Heuschnupfen.")
            },
        ) { header(HttpHeaders.Cookie, cookie); header(HttpHeaders.Origin, "http://localhost") }
        assertEquals(HttpStatusCode.Found, antrag.status)
        assertEquals(1, f.app.requests.open().size)
        val ohne = client.submitForm("/akten/1/stimme", parameters { append("ja", "1") }) {
            header(HttpHeaders.Cookie, cookie); header(HttpHeaders.Origin, "http://localhost")
        }
        assertEquals(HttpStatusCode.Forbidden, ohne.status)
    }

    @Test fun `Regelformular oeffnet per Link, Fehler bleibt am Formular mit Eingaben`() = testApplication {
        setup()
        val (cookie, csrf) = loginKim()
        val client = createClient { followRedirects = false }
        val page = client.get("/akten?neu=regel") { header(HttpHeaders.Cookie, cookie) }.bodyAsText()
        assertTrue(Regex("""<details class="antrag" id="neu-regel" open""").containsMatchIn(page), "Regelformular aufgeklappt")
        val r = client.submitForm(
            "/akten/antrag",
            parameters {
                append("_csrf", csrf); append("art", "RULE"); append("titel", "Ewig")
                append("text", "Paragraph §9 wird gestrichen."); append("begruendung", "Weil.")
            },
        ) { header(HttpHeaders.Cookie, cookie); header(HttpHeaders.Origin, "http://localhost") }
        assertEquals(HttpStatusCode.OK, r.status)
        val body = r.bodyAsText()
        assertTrue(body.contains("für alle Ewigkeit in Stein gemeißelt"))
        assertTrue(body.contains("Paragraph §9 wird gestrichen."), "Regeltext bleibt erhalten")
        assertTrue(Regex("""id="neu-regel" open""").containsMatchIn(body))
        assertEquals(0, f.app.requests.open().size)
    }

    @Test fun `Verwaltung nur fuer die Amtsleitung`() = testApplication {
        setup()
        val (cookie, _) = loginKim()
        val r = createClient { followRedirects = false }.get("/verwaltung") { header(HttpHeaders.Cookie, cookie) }
        assertEquals(HttpStatusCode.Forbidden, r.status)
    }

    @Test fun `Schild-SVG mit eingebetteter Schrift und eigener CSP`() = testApplication {
        setup()
        val r = createClient { }.get("/schild/jahr.svg")
        assertEquals(HttpStatusCode.OK, r.status)
        val body = r.bodyAsText()
        assertTrue(body.contains("font/woff2;base64,"))
        assertTrue(body.contains("font-style=\"italic\""))
        assertTrue(!body.contains("{{"))
        assertTrue(r.headers["Content-Security-Policy"]!!.startsWith("default-src 'none'"))
    }

    // ---------- Personalverzeichnis, Akte, Ausweis, Bescheid, Zurückziehen ----------

    private suspend fun ApplicationTestBuilder.getAs(cookie: String?, path: String, etag: String? = null) =
        createClient { followRedirects = false }.get(path) {
            cookie?.let { header(HttpHeaders.Cookie, it) }
            etag?.let { header(HttpHeaders.IfNoneMatch, it) }
        }

    @Test fun `Personalverzeichnis und Akte, geloeschte Accounts haben keine Akte`() = testApplication {
        setup()
        val (cookie, _) = loginKim()
        val dir = getAs(cookie, "/personal").bodyAsText()
        assertTrue(dir.contains("/akte/${f.kim.id}") && dir.contains("/akte/${f.lou.id}"))
        assertTrue(dir.contains("Schnupfkanzler"))
        assertTrue(dir.contains("Laufbahnordnung"))
        val akte = getAs(cookie, "/akte/${f.lou.id}")
        assertEquals(HttpStatusCode.OK, akte.status)
        val html = akte.bodyAsText()
        assertTrue(html.contains("Personalakte") && html.contains("Niesanwärter") && html.contains("NV-0003"))
        assertTrue(html.contains("/akte/${f.lou.id}/ausweis-vorne.svg") && html.contains("/akte/${f.lou.id}/druck"))
        assertEquals(HttpStatusCode.NotFound, getAs(cookie, "/akte/999").status)
        f.app.accounts.delete(f.lou.id)
        assertEquals(HttpStatusCode.NotFound, getAs(cookie, "/akte/${f.lou.id}").status)
        assertEquals(HttpStatusCode.NotFound, getAs(cookie, "/akte/${f.lou.id}/ausweis-vorne.svg").status)
        assertFalse(getAs(cookie, "/personal").bodyAsText().contains("/akte/${f.lou.id}"))
        assertEquals(HttpStatusCode.Found, getAs(null, "/akte/${f.kim.id}").status)
    }

    @Test fun `Ausweis als SVG mit eigener CSP, ETag und gueltigem XML`() = testApplication {
        setup()
        val (cookie, _) = loginKim()
        val r = getAs(cookie, "/akte/${f.admin.id}/ausweis-vorne.svg")
        assertEquals(HttpStatusCode.OK, r.status)
        assertTrue(r.headers[HttpHeaders.ContentType]!!.startsWith("image/svg+xml"))
        assertEquals("default-src 'none'; style-src 'unsafe-inline'; font-src data:; img-src data:", r.headers["Content-Security-Policy"])
        val svg = r.bodyAsText()
        assertTrue(svg.contains("SCHNUPFKANZLER") && svg.contains("NV-0001") && svg.contains("data:image/png;base64,"))
        javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(svg.byteInputStream())
        val etag = r.headers[HttpHeaders.ETag]!!
        assertEquals(HttpStatusCode.NotModified, getAs(cookie, "/akte/${f.admin.id}/ausweis-vorne.svg", etag).status)
        val back = getAs(cookie, "/akte/${f.admin.id}/ausweis-rueck.svg").bodyAsText()
        assertTrue(back.contains("TASCHENTUCH") && back.contains("AMTSLEITUNG"))
        javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(back.byteInputStream())
        val dl = getAs(cookie, "/akte/${f.admin.id}/ausweis-rueck.svg?download=1")
        assertTrue(dl.headers[HttpHeaders.ContentDisposition]!!.contains("gesundheits-ausweis-nv-0001-rueckseite.svg"))
        assertEquals(HttpStatusCode.NotFound, getAs(cookie, "/akte/${f.admin.id}/ausweis-innen.svg").status)
        assertEquals(HttpStatusCode.Forbidden, getAs(null, "/akte/${f.admin.id}/ausweis-vorne.svg").status)
        val print = getAs(cookie, "/akte/${f.admin.id}/druck").bodyAsText()
        assertTrue(print.contains("ausweis-druckbild") && print.contains("data-drucken"))
    }

    @Test fun `eigener Ausweis mit Druck und PNG, Kachel mit Dienstgrad`() = testApplication {
        setup()
        val (cookie, _) = loginKim()
        val html = getAs(cookie, "/ausweis").bodyAsText()
        assertTrue(html.contains("Vorderseite als PNG") && html.contains("/akte/${f.kim.id}/druck") && html.contains("Meine Akte"))
        assertTrue(html.contains("data-breite=\"1712\""))
        assertTrue(html.contains("Anzeigename"))
        assertTrue(getAs(cookie, "/heute").bodyAsText().contains("class=\"dienstgrad\">Niesanwärter"))
        assertTrue(getAs(cookie, "/ruhmeshalle").bodyAsText().contains("href=\"/personal\""))
    }

    @Test fun `Selbstmeldung per Knopf zurueckziehen, nur mit CSRF`() = testApplication {
        setup()
        val (cookie, csrf) = loginKim()
        val own = f.app.sneezes.report(f.kim, f.kim.id, 1, null) as nieserverwaltung.service.ReportOutcome.Booked
        assertTrue(getAs(cookie, "/heute").bodyAsText().contains("/nieser/${own.sneezeId}/zurueckziehen"))
        val client = createClient { followRedirects = false }
        val ohne = client.post("/nieser/${own.sneezeId}/zurueckziehen") {
            header(HttpHeaders.Cookie, cookie)
            header(HttpHeaders.Origin, "http://localhost")
        }
        assertEquals(HttpStatusCode.Forbidden, ohne.status)
        val mit = client.post("/nieser/${own.sneezeId}/zurueckziehen") {
            header(HttpHeaders.Cookie, cookie)
            header(HttpHeaders.Origin, "http://localhost")
            header("X-CSRF-Token", csrf)
            header("HX-Request", "true")
        }
        assertTrue(mit.bodyAsText().contains("ZURÜCKGEZOGEN"))
        assertEquals("heute-geaendert", mit.headers["HX-Trigger"])
        val heute = getAs(cookie, "/heute").bodyAsText()
        assertTrue(heute.contains("zurückgezogen"))
        assertFalse(heute.contains("/nieser/${own.sneezeId}/zurueckziehen"))
        val again = client.post("/nieser/${own.sneezeId}/zurueckziehen") {
            header(HttpHeaders.Cookie, cookie)
            header(HttpHeaders.Origin, "http://localhost")
            header("X-CSRF-Token", csrf)
            header("HX-Request", "true")
        }
        assertTrue(again.bodyAsText().contains("nicht mehr aktiv"))
    }

    @Test fun `Bescheid nur zu entschiedenen Antraegen`() = testApplication {
        setup()
        val (cookie, _) = loginKim()
        val s = f.app.sneezes.report(f.admin, f.kim.id, 1, null) as nieserverwaltung.service.ReportOutcome.Booked
        val r = f.app.requests.create(f.lou, nieserverwaltung.domain.RequestKind.OBJECTION, sneezeId = s.sneezeId, reason = "Das war ein Husten.")
        assertEquals(HttpStatusCode.NotFound, getAs(cookie, "/bescheid/${r.id}").status)
        f.app.requests.vote(f.lou, r.id, true)
        f.app.requests.vote(f.admin, r.id, true)
        val html = getAs(cookie, "/bescheid/${r.id}").bodyAsText()
        assertTrue(html.contains("Bescheid") && html.contains("STATTGEGEBEN") && html.contains("wird gestrichen"))
        assertTrue(html.contains("Rechtsbehelfsbelehrung") && html.contains("Das war ein Husten."))
        assertTrue(getAs(cookie, "/akten").bodyAsText().contains("/bescheid/${r.id}"))
        assertEquals(HttpStatusCode.NotFound, getAs(cookie, "/bescheid/4711").status)
    }
}

class ImagesTest {
    @Test fun `Avatar wird zugeschnitten und als JPEG neu kodiert`() {
        val img = java.awt.image.BufferedImage(400, 300, java.awt.image.BufferedImage.TYPE_INT_RGB)
        val png = java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(img, "png", it) }.toByteArray()
        val out = Images.avatar(png)
        val back = javax.imageio.ImageIO.read(out.inputStream())
        assertNotNull(back)
        assertEquals(256, back.width)
        assertEquals(256, back.height)
        assertEquals(0xFF.toByte(), out[0])
    }

    @Test fun `falsche Formate und Riesenbilder werden abgelehnt`() {
        assertFailsWith<UserError> { Images.avatar("GIF89a".toByteArray()) }
        val big = java.awt.image.BufferedImage(4100, 10, java.awt.image.BufferedImage.TYPE_INT_RGB)
        val png = java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(big, "png", it) }.toByteArray()
        assertFailsWith<UserError> { Images.avatar(png) }
    }

    @Test fun `leere Unterschrift wird abgelehnt`() {
        val blank = java.awt.image.BufferedImage(600, 220, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        val png = java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(blank, "png", it) }.toByteArray()
        val url = "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(png)
        assertFailsWith<UserError> { Images.signature(url) }
        assertFailsWith<UserError> { Images.signature("data:text/html;base64,AAAA") }
    }

    @Test fun `Nasen sind gueltiges SVG`() {
        (1..Images.NOSES).forEach { n ->
            val svg = Images.noseSvg(n)
            javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(svg.byteInputStream())
        }
    }
}
