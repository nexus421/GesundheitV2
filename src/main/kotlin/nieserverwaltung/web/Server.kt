package nieserverwaltung.web

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationStopping
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.install
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.bodylimit.RequestBodyLimit
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.forwardedheaders.XForwardedHeaders
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.response.respondText
import io.ktor.server.routing.routing
import io.ktor.server.sse.SSE
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import nieserverwaltung.App
import nieserverwaltung.UserError
import org.slf4j.LoggerFactory
import org.slf4j.event.Level
import java.net.URI

private val log = LoggerFactory.getLogger("nieserverwaltung.web")

const val CSP_DEFAULT = "default-src 'self'; img-src 'self' data: blob:; style-src 'self'; script-src 'self'; " +
    "font-src 'self' data:; connect-src 'self'; frame-ancestors 'none'; form-action 'self'; base-uri 'none'; object-src 'none'"

/** Sicherheits-Header (SPEC 10.5). Eine Route darf eine eigene CSP setzen (z. B. für SVG-Bilder). */
private val SecurityHeaders = createApplicationPlugin("SecurityHeaders") {
    onCallRespond { call ->
        val h = call.response.headers
        if (!h.contains("Content-Security-Policy")) h.append("Content-Security-Policy", CSP_DEFAULT)
        if (!h.contains("X-Content-Type-Options")) h.append("X-Content-Type-Options", "nosniff")
        if (!h.contains("Referrer-Policy")) h.append("Referrer-Policy", "same-origin")
        if (!h.contains("X-Frame-Options")) h.append("X-Frame-Options", "DENY")
    }
}

/** Jede ändernde Anfrage muss vom eigenen Ursprung kommen (Origin, sonst Referer). */
private val OriginCheck = createApplicationPlugin("OriginCheck") {
    onCall { call ->
        if (call.request.httpMethod == HttpMethod.Get || call.request.httpMethod == HttpMethod.Head) return@onCall
        if (!sameOrigin(call)) {
            log.warn("Abgewiesen: fremder Ursprung bei {} {}", call.request.httpMethod.value, call.request.path())
            call.respondText("Anfrage abgewiesen (fremder Ursprung).", status = HttpStatusCode.Forbidden)
        }
    }
}

internal fun sameOrigin(call: ApplicationCall): Boolean {
    val claimed = call.request.headers[HttpHeaders.Origin]?.takeIf { it != "null" }
        ?: call.request.headers[HttpHeaders.Referrer]
        ?: return false
    val uri = runCatching { URI(claimed) }.getOrNull() ?: return false
    val o = call.request.origin
    fun norm(scheme: String?, host: String?, port: Int): String {
        val s = scheme?.lowercase() ?: ""
        val p = if (port == -1) (if (s == "https") 443 else 80) else port
        return "$s://${host?.lowercase()}:$p"
    }
    return norm(uri.scheme, uri.host, uri.port) == norm(o.scheme, o.serverHost, o.serverPort)
}

fun Application.module(app: App) {
    install(XForwardedHeaders)
    install(SecurityHeaders)
    install(OriginCheck)
    install(RequestBodyLimit) { bodyLimit { 6L * 1024 * 1024 } }
    install(SSE)
    install(CallLogging) {
        level = Level.INFO
        filter { call -> !call.request.path().startsWith("/static") && call.request.path() != "/ereignisse" }
        format { call -> "${call.request.httpMethod.value} ${call.request.path()} -> ${call.response.status()?.value}" }
    }
    install(StatusPages) {
        exception<UserError> { call, e -> call.respondText(e.message ?: "Fehler", status = HttpStatusCode.BadRequest) }
        exception<BadRequestException> { call, _ -> call.respondText("Ungültige Anfrage.", status = HttpStatusCode.BadRequest) }
        exception<Throwable> { call, e ->
            log.error("Unerwarteter Fehler", e)
            call.respondText("Im Amt ist ein Fehler aufgetreten. Bitte versuchen Sie es erneut.", ContentType.Text.Plain, HttpStatusCode.InternalServerError)
        }
        status(HttpStatusCode.NotFound) { call, _ ->
            call.respondText("Diese Akte existiert nicht (404).", status = HttpStatusCode.NotFound)
        }
    }

    // Tagesabschluss: jede Minute prüfen, Verpasstes beim Start nachholen (SPEC 5.7).
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    scope.launch {
        while (isActive) {
            runCatching { app.closing.closeDue() }.onFailure { log.error("Tagesabschluss fehlgeschlagen", it) }
            delay(60_000)
        }
    }
    monitor.subscribe(ApplicationStopping) { scope.cancel() }

    routing {
        staticRoutes(app)
        authRoutes(app)
        setupRoutes(app)
        oathRoutes(app)
        todayRoutes(app)
        rulesRoutes(app)
        profileRoutes(app)
        adminRoutes(app)
        aktenRoutes(app)
        hallRoutes(app)
        personnelRoutes(app)
    }
}
