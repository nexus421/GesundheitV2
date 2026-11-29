package nieserverwaltung.web

import io.ktor.http.Cookie
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.server.application.ApplicationCall
import io.ktor.server.html.respondHtml
import io.ktor.server.plugins.origin
import io.ktor.server.request.receiveParameters
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondRedirect
import io.ktor.server.routing.RoutingContext
import kotlinx.html.FlowContent
import kotlinx.html.HTML
import nieserverwaltung.App
import nieserverwaltung.User
import nieserverwaltung.service.Accounts
import nieserverwaltung.service.SessionInfo
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

const val COOKIE = "nv_sitzung"

/** Wo eine Person im Ablauf steht (SPEC 3, 4). */
enum class Stage(val path: String) {
    PASSWORD("/passwort-aendern"),
    SETUP("/einrichtung"),
    OATH("/vereidigung"),
    RESIGN("/neue-fassung"),
    PLAYER("/heute"),
}

fun stageOf(app: App, u: User): Stage = when {
    u.mustChangePassword -> Stage.PASSWORD
    u.isAdmin && !app.group().setupDone -> Stage.SETUP
    !u.isSworn -> Stage.OATH
    app.rules.needsResign(u) -> Stage.RESIGN
    else -> Stage.PLAYER
}

fun ApplicationCall.isHtmx() = request.headers["HX-Request"] == "true"

/** Weiterleitung, die auch bei htmx-Anfragen funktioniert. */
suspend fun ApplicationCall.go(path: String) {
    if (isHtmx()) {
        response.header("HX-Redirect", path)
        respond(HttpStatusCode.OK, "")
    } else {
        respondRedirect(path, permanent = false)
    }
}

fun ApplicationCall.isHttps() = request.origin.scheme == "https"

fun ApplicationCall.setSessionCookie(token: String) {
    response.cookies.append(
        Cookie(
            name = COOKIE, value = token, maxAge = Accounts.SESSION_LIFETIME.seconds.toInt(), path = "/",
            secure = isHttps(), httpOnly = true, extensions = mapOf("SameSite" to "Lax"),
        ),
    )
}

fun ApplicationCall.clearSessionCookie() {
    response.cookies.append(
        Cookie(name = COOKIE, value = "", maxAge = 0, path = "/", secure = isHttps(), httpOnly = true, extensions = mapOf("SameSite" to "Lax")),
    )
}

fun ApplicationCall.session(app: App): SessionInfo? = app.accounts.session(request.cookies[COOKIE])

/**
 * Seite oder Aktion, die einen bestimmten Ablaufschritt verlangt. Leitet sonst passend weiter
 * und liefert null.
 */
suspend fun RoutingContext.require(app: App, stage: Stage, admin: Boolean = false): SessionInfo? {
    val s = call.session(app)
    if (s == null) {
        call.go("/anmelden")
        return null
    }
    val current = stageOf(app, s.user)
    if (current != stage) {
        call.go(current.path)
        return null
    }
    if (admin && !s.user.isAdmin) {
        call.respond(HttpStatusCode.Forbidden, "Nur für die Amtsleitung.")
        return null
    }
    return s
}

/** CSRF-Prüfung (SPEC 10.5): Header `X-CSRF-Token` oder Formularfeld `_csrf`. */
fun csrfOk(s: SessionInfo, headerValue: String?, formValue: String?): Boolean {
    val given = headerValue ?: formValue ?: return false
    return MessageDigest.isEqual(given.toByteArray(), s.csrf.toByteArray())
}

/** Formular lesen und CSRF prüfen. Bei Fehler: 403 und null. */
suspend fun RoutingContext.form(s: SessionInfo): Parameters? {
    val p = runCatching { call.receiveParameters() }.getOrElse { Parameters.Empty }
    if (!csrfOk(s, call.request.headers["X-CSRF-Token"], p["_csrf"])) {
        call.respond(HttpStatusCode.Forbidden, "Sicherheitsprüfung fehlgeschlagen. Bitte Seite neu laden.")
        return null
    }
    return p
}

/** Nur CSRF-Header (htmx-Aktionen ohne Formular-Body, Multipart). */
suspend fun RoutingContext.csrfHeader(s: SessionInfo): Boolean {
    if (csrfOk(s, call.request.headers["X-CSRF-Token"], null)) return true
    call.respond(HttpStatusCode.Forbidden, "Sicherheitsprüfung fehlgeschlagen. Bitte Seite neu laden.")
    return false
}

/** Einmal-Hinweise nach einer Weiterleitung, pro Session, nur im Speicher. */
object Flash {
    data class Msg(val text: String, val error: Boolean, val secret: String? = null)

    private val store = ConcurrentHashMap<Int, MutableList<Msg>>()

    fun add(s: SessionInfo, text: String, error: Boolean = false, secret: String? = null) {
        store.compute(s.sessionId) { _, l -> (l ?: mutableListOf()).also { it.add(Msg(text, error, secret)) } }
    }

    fun take(s: SessionInfo?): List<Msg> = s?.let { store.remove(it.sessionId) } ?: emptyList()
}

suspend fun ApplicationCall.html(block: HTML.() -> Unit) = respondHtml(HttpStatusCode.OK, block)

/** Hilfsfunktion: Fragment (ohne <html>) als Antwort. */
suspend fun ApplicationCall.fragment(block: FlowContent.() -> Unit) {
    val text = buildFragment(block)
    response.header(HttpHeaders.CacheControl, "no-store")
    respondTextHtml(text)
}
