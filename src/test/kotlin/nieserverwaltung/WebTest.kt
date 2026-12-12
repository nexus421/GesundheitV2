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
