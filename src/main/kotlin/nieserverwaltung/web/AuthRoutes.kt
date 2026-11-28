package nieserverwaltung.web

import io.ktor.server.plugins.origin
import io.ktor.server.request.receiveParameters
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.html.ButtonType
import kotlinx.html.FlowContent
import kotlinx.html.FormMethod
import kotlinx.html.InputType
import kotlinx.html.a
import kotlinx.html.button
import kotlinx.html.dataList
import kotlinx.html.div
import kotlinx.html.form
import kotlinx.html.h1
import kotlinx.html.h2
import kotlinx.html.id
import kotlinx.html.img
import kotlinx.html.input
import kotlinx.html.label
import kotlinx.html.option
import kotlinx.html.p
import kotlinx.html.section
import kotlinx.html.small
import nieserverwaltung.App
import nieserverwaltung.UserError
import nieserverwaltung.service.LoginResult
import java.time.ZoneId

fun FlowContent.signHeader(subtitle: String) {
    div("schildkopf") {
        img(src = "/schild/amt.svg", alt = "Gesundheit – Nieserverwaltung", classes = "schildbild") { width = "220" }
        h1 { +subtitle }
    }
}

fun FlowContent.field(labelText: String, name: String, type: InputType = InputType.text, value: String? = null, hint: String? = null, block: kotlinx.html.INPUT.() -> Unit = {}) {
    label("feld") {
        +labelText
        input(type = type, name = name) {
            if (value != null) this.value = value
            block()
        }
        if (hint != null) small { +hint }
    }
}

fun Route.authRoutes(app: App) {
    get("/anmelden") {
        val s = call.session(app)
        if (s != null) return@get call.go(stageOf(app, s.user).path)
        call.html { loginPage(app, null) }
    }

    post("/anmelden") {
        val p = runCatching { call.receiveParameters() }.getOrElse { io.ktor.http.Parameters.Empty }
        val user = p["benutzername"].orEmpty().take(60)
        val pw = p["passwort"].orEmpty().take(200)
        when (val r = app.accounts.login(user, pw, call.request.origin.remoteAddress)) {
            is LoginResult.Ok -> {
                call.setSessionCookie(r.token)
                val s = app.accounts.session(r.token)!!
                call.go(stageOf(app, s.user).path)
            }
            LoginResult.Blocked -> call.html { loginPage(app, "Zu viele Fehlversuche. Bitte warten Sie 15 Minuten.") }
            LoginResult.Wrong -> call.html { loginPage(app, "Benutzername oder Passwort stimmt nicht.") }
        }
    }

    post("/abmelden") {
        val s = call.session(app)
        if (s != null) {
            form(s) ?: return@post
            app.accounts.logout(s.sessionId)
        }
        call.clearSessionCookie()
        call.go("/anmelden")
    }

    get("/passwort-aendern") {
        val s = require(app, Stage.PASSWORD) ?: return@get
        call.html { passwordPage(app, s, null) }
    }

    post("/passwort-aendern") {
        val s = require(app, Stage.PASSWORD) ?: return@post
        val p = form(s) ?: return@post
        try {
            app.accounts.changePassword(s, p["alt"].orEmpty(), p["neu"].orEmpty(), p["neu2"].orEmpty())
            val u = app.accounts.byId(s.user.id)!!
            call.go(stageOf(app, u).path)
        } catch (e: UserError) {
            call.html { passwordPage(app, s, e.message) }
        }
    }
}

private fun kotlinx.html.HTML.loginPage(app: App, error: String?) = page(app, "Anmelden", null) {
    section("karte schmal") {
        signHeader("Anmeldung")
        p("unterzeile") { +"Offizielle Nieserverwaltung · ${app.group().name}" }
        if (error != null) div("hinweis fehler") { +error }
        form(action = "/anmelden", method = FormMethod.post) {
            field("Benutzername", "benutzername") { attributes["autocomplete"] = "username"; required = true; autoFocus = true }
            field("Passwort", "passwort", InputType.password) { attributes["autocomplete"] = "current-password"; required = true }
            button(type = ButtonType.submit, classes = "knopf haupt") { +"Dienst antreten" }
        }
    }
}

private fun kotlinx.html.HTML.passwordPage(app: App, s: nieserverwaltung.service.SessionInfo, error: String?) =
    page(app, "Passwort ändern", s) {
        section("karte schmal") {
            signHeader("Passwort ändern")
            p { +"Formular P-1: Bevor Sie Ihren Dienst antreten, legen Sie bitte ein eigenes Passwort fest (mindestens 8 Zeichen)." }
            if (error != null) div("hinweis fehler") { +error }
            form(action = "/passwort-aendern", method = FormMethod.post) {
                csrf(s)
                field("Bisheriges Passwort (Startpasswort)", "alt", InputType.password) { attributes["autocomplete"] = "current-password"; required = true }
                field("Neues Passwort", "neu", InputType.password) { attributes["autocomplete"] = "new-password"; required = true; minLength = "8" }
                field("Neues Passwort wiederholen", "neu2", InputType.password) { attributes["autocomplete"] = "new-password"; required = true; minLength = "8" }
                button(type = ButtonType.submit, classes = "knopf haupt") { +"Passwort festlegen" }
            }
            logoutForm(s)
        }
    }

fun FlowContent.logoutForm(s: nieserverwaltung.service.SessionInfo) {
    form(action = "/abmelden", method = FormMethod.post, classes = "abmelden") {
        csrf(s)
        button(type = ButtonType.submit, classes = "knopf leise") { +"Abmelden" }
    }
}

// ---------- Einrichtungsassistent (SPEC 3.1) ----------

fun Route.setupRoutes(app: App) {
    get("/einrichtung") {
        val s = require(app, Stage.SETUP) ?: return@get
        call.html { setupPage(app, s, null, null) }
    }
    post("/einrichtung") {
        val s = require(app, Stage.SETUP) ?: return@post
        val p = form(s) ?: return@post
        try {
            app.accounts.setup(s.user, p["gruppe"].orEmpty(), p["zeitzone"].orEmpty(), p["benutzername"].orEmpty(), p["standort"].orEmpty(), p["buero"].orEmpty())
            call.go(Stage.OATH.path)
        } catch (e: UserError) {
            call.html { setupPage(app, s, e.message, p) }
        }
    }
}

private fun kotlinx.html.HTML.setupPage(app: App, s: nieserverwaltung.service.SessionInfo, error: String?, p: io.ktor.http.Parameters?) =
    page(app, "Einrichtung", s) {
        section("karte schmal") {
            signHeader("Einrichtung")
            p { +"Willkommen, Amtsleitung. Bitte richten Sie die Behörde ein. Alles lässt sich später in der Verwaltung ändern." }
            if (error != null) div("hinweis fehler") { +error }
            form(action = "/einrichtung", method = FormMethod.post) {
                csrf(s)
                h2 { +"Gruppe" }
                field("Name der Gruppe", "gruppe", value = p?.get("gruppe") ?: "") { required = true; maxLength = "60"; placeholder = "z. B. Firma Muster GmbH" }
                field("Zeitzone", "zeitzone", value = p?.get("zeitzone") ?: "Europe/Berlin", hint = "Bestimmt, wann ein Nieser-Tag endet.") {
                    required = true
                    list = "zeitzonen"
                }
                dataList { id = "zeitzonen"; ZoneId.getAvailableZoneIds().filter { it.startsWith("Europe/") }.sorted().forEach { option { value = it } } }
                h2 { +"Erster Arbeitsort" }
                field("Standort (Ort oder Gebäude)", "standort", value = p?.get("standort") ?: "", hint = "Nur sichtbar, wenn es mehrere Standorte gibt.") {
                    required = true; maxLength = "40"; placeholder = "z. B. Hauptsitz"
                }
                field("Büro (Raum)", "buero", value = p?.get("buero") ?: "") { required = true; maxLength = "40"; placeholder = "z. B. Großraumbüro" }
                h2 { +"Ihr Konto" }
                field("Benutzername", "benutzername", value = p?.get("benutzername") ?: s.user.username, hint = "Darf jetzt noch geändert werden.") {
                    required = true; maxLength = "30"
                }
                button(type = ButtonType.submit, classes = "knopf haupt") { +"Behörde eröffnen" }
            }
        }
    }

// ---------- Noch nicht besetzte Referate (Stufe 2/3) ----------

fun Route.placeholderRoutes(app: App) {
    suspend fun RoutingContext.placeholder(tab: Tab, title: String, stufe: Int) {
        val s = require(app, Stage.PLAYER) ?: return
        call.html {
            page(app, title, s, tab) {
                section("karte") {
                    h1 { +title }
                    img(src = "/dienstsiegel.svg", alt = "", classes = "siegel klein") { width = "120" }
                    p { +"Dieses Referat ist noch nicht besetzt. Die Stelle ist für Ausbaustufe $stufe ausgeschrieben." }
                    p { +"Bis dahin gilt: Bitte wenden Sie sich vertrauensvoll an §1." }
                    a("/heute", classes = "knopf") { +"Zurück zu Heute" }
                }
            }
        }
    }
    get("/akten") { placeholder(Tab.AKTEN, "Akten", 2) }
    get("/amtsblatt") { placeholder(Tab.BLATT, "Amtsblatt", 2) }
    get("/ruhmeshalle") { placeholder(Tab.RUHM, "Ruhmeshalle", 3) }
}
