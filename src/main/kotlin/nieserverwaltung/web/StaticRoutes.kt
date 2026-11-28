package nieserverwaltung.web

import io.ktor.http.CacheControl
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.http.content.staticResources
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.sse.ServerSentEvent
import io.ktor.server.sse.sse
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import nieserverwaltung.App
import nieserverwaltung.service.Images
import java.nio.file.Files
import java.util.Base64

/** CSP für SVG-Bilder: eingebettete Styles und Schrift erlaubt, sonst nichts. */
private const val CSP_SVG = "default-src 'none'; style-src 'unsafe-inline'; font-src data:"

object Signs {
    private val template by lazy { res("/svg/schild-vorlage.svg") }
    private val fontCss by lazy {
        fun b64(f: String) = Base64.getEncoder().encodeToString(Signs::class.java.getResourceAsStream("/static/vendor/fonts/$f")!!.readBytes())
        "<style>@font-face{font-family:'Comic Neue';font-weight:400;font-style:normal;src:url(data:font/woff2;base64,${b64("ComicNeue-Regular.woff2")}) format('woff2')}" +
            "@font-face{font-family:'Comic Neue';font-weight:700;font-style:italic;src:url(data:font/woff2;base64,${b64("ComicNeue-BoldItalic.woff2")}) format('woff2')}</style>"
    }
    val seal by lazy { res("/svg/dienstsiegel.svg") }

    private fun res(p: String) = Signs::class.java.getResourceAsStream(p)!!.readBytes().decodeToString()

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")

    /** Schild als eigenständiges SVG mit eingebetteter Schrift (für <img> und Download). */
    fun render(kind: String, name: String = "", footer: String = ""): String? {
        val (prefix, word) = when (kind) {
            "tag" -> "Nieser des" to "Tages"
            "woche" -> "Nieser der" to "Woche"
            "monat" -> "Nieser des" to "Monats"
            "jahr" -> "Nieser des" to "Jahres"
            "amt" -> "" to "Nieserverwaltung"
            else -> return null
        }
        val year = kind == "jahr"
        return template
            .replace("{{SCHRIFT_STYLE}}", fontCss)
            .replace("{{TITEL_PRAEFIX}}", esc(prefix))
            .replace("{{TITEL_WORT}}", esc(word))
            .replace("{{TITEL_WORT_GEWICHT}}", if (year) "bold" else "normal")
            .replace("{{TITEL_WORT_STIL}}", if (year) "italic" else "normal")
            .replace("{{NAME_ZEILE}}", esc(name))
            .replace("{{FUSSZEILE}}", esc(footer))
    }
}

fun Route.staticRoutes(app: App) {
    staticResources("/static", "static") {
        cacheControl { listOf(CacheControl.MaxAge(maxAgeSeconds = 3600)) }
    }

    get("/") { call.go("/heute") }

    get("/nase/{n}.svg") {
        val n = call.parameters["n"]?.toIntOrNull()?.takeIf { it in 1..Images.NOSES } ?: return@get call.respond(HttpStatusCode.NotFound)
        call.response.header("Content-Security-Policy", CSP_SVG)
        call.response.header(HttpHeaders.CacheControl, "public, max-age=86400")
        call.respondText(Images.noseSvg(n), ContentType.Image.SVG)
    }

    get("/schild/{art}.svg") {
        val svg = Signs.render(call.parameters["art"] ?: "") ?: return@get call.respond(HttpStatusCode.NotFound)
        call.response.header("Content-Security-Policy", CSP_SVG)
        call.response.header(HttpHeaders.CacheControl, "public, max-age=86400")
        call.respondText(svg, ContentType.Image.SVG)
    }

    get("/dienstsiegel.svg") {
        call.response.header("Content-Security-Policy", CSP_SVG)
        call.response.header(HttpHeaders.CacheControl, "public, max-age=86400")
        call.respondText(Signs.seal, ContentType.Image.SVG)
    }

    // Avatar-Fotos nur für Eingeloggte.
    get("/avatar/{id}") {
        call.session(app) ?: return@get call.respond(HttpStatusCode.Forbidden)
        val u = call.parameters["id"]?.toIntOrNull()?.let { app.accounts.byId(it) } ?: return@get call.respond(HttpStatusCode.NotFound)
        val ref = u.avatarRef?.takeIf { u.avatarKind == "PHOTO" && it.matches(Regex("^u\\d+-[A-Za-z0-9]+\\.jpg$")) }
            ?: return@get call.respond(HttpStatusCode.NotFound)
        val file = app.avatarDir.resolve(ref)
        if (!Files.isRegularFile(file)) return@get call.respond(HttpStatusCode.NotFound)
        call.response.header(HttpHeaders.CacheControl, "private, max-age=86400")
        call.respondBytes(Files.readAllBytes(file), ContentType.Image.JPEG)
    }

    get("/unterschrift/{id}") {
        call.session(app)?.takeIf { it.user.isSworn } ?: return@get call.respond(HttpStatusCode.Forbidden)
        val id = call.parameters["id"]?.toIntOrNull() ?: return@get call.respond(HttpStatusCode.NotFound)
        val png = app.rules.signatureImage(id) ?: return@get call.respond(HttpStatusCode.NotFound)
        call.response.header(HttpHeaders.CacheControl, "private, max-age=3600")
        call.respondBytes(png, ContentType.Image.PNG)
    }

    // Live-Ereignisse (SPEC 8): nur kurze Signale, die Seite lädt selbst nach.
    sse("/ereignisse") {
        val s = call.session(app)
        if (s == null || !s.user.isSworn) return@sse
        coroutineScope {
            launch {
                while (true) {
                    delay(25_000)
                    send(ServerSentEvent(comments = "ping"))
                }
            }
            app.events.stream.collect { send(ServerSentEvent(data = it, event = it)) }
        }
    }
}
