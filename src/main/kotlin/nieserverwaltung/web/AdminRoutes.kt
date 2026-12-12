package nieserverwaltung.web

import io.ktor.http.Parameters
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.html.ButtonType
import kotlinx.html.FlowContent
import kotlinx.html.FormMethod
import kotlinx.html.InputType
import kotlinx.html.a
import kotlinx.html.button
import kotlinx.html.dataList
import kotlinx.html.details
import kotlinx.html.div
import kotlinx.html.form
import kotlinx.html.h1
import kotlinx.html.h2
import kotlinx.html.h3
import kotlinx.html.id
import kotlinx.html.input
import kotlinx.html.li
import kotlinx.html.option
import kotlinx.html.p
import kotlinx.html.section
import kotlinx.html.select
import kotlinx.html.span
import kotlinx.html.strong
import kotlinx.html.summary
import kotlinx.html.ul
import nieserverwaltung.App
import nieserverwaltung.User
import nieserverwaltung.UserError
import nieserverwaltung.UserStatus
import nieserverwaltung.service.PlaceList
import nieserverwaltung.service.SessionInfo
import java.time.ZoneId

/** Verwaltung, nur Amtsleitung (SPEC 3.3). */
fun Route.adminRoutes(app: App) {
    get("/verwaltung") {
        val s = require(app, Stage.PLAYER, admin = true) ?: return@get
        call.html { page(app, "Verwaltung", s, Tab.HEUTE) { adminPage(app, s) } }
    }

    route("/verwaltung") {
        /** Gemeinsamer Rahmen: Rechte, CSRF, Fehler als Hinweis, zurück zur Seite. */
        suspend fun RoutingContext.act(anchor: String, block: (SessionInfo, Parameters) -> String?) {
            val s = require(app, Stage.PLAYER, admin = true) ?: return
            val p = form(s) ?: return
            try {
                block(s, p)?.let { Flash.add(s, it) }
            } catch (e: UserError) {
                Flash.add(s, e.message ?: "Fehler", error = true)
            }
            call.go("/verwaltung#$anchor")
        }

        fun Parameters.id(name: String = "id") = this[name]?.toIntOrNull() ?: throw UserError("Ungültige Auswahl.")

        post("/gruppe") {
            act("gruppe") { _, p ->
                val name = p["name"].orEmpty().trim()
                if (name.length !in 2..60) throw UserError("Der Gruppenname braucht 2 bis 60 Zeichen.")
                val zone = runCatching { ZoneId.of(p["zeitzone"].orEmpty().trim()) }.getOrNull() ?: throw UserError("Unbekannte Zeitzone.")
                app.updateGroup(name, zone)
                "Gruppeneinstellungen gespeichert."
            }
        }
        post("/standort") { act("orte") { _, p -> app.places.addSite(p["name"].orEmpty()); "Standort angelegt." } }
        post("/standort/umbenennen") { act("orte") { _, p -> app.places.renameSite(p.id(), p["name"].orEmpty()); "Standort umbenannt." } }
        post("/standort/loeschen") { act("orte") { _, p -> app.places.deleteSite(p.id()); "Standort gelöscht." } }
        post("/buero") { act("orte") { _, p -> app.places.addOffice(p.id("standort"), p["name"].orEmpty()); "Büro angelegt." } }
        post("/buero/umbenennen") { act("orte") { _, p -> app.places.renameOffice(p.id(), p["name"].orEmpty()); "Büro umbenannt." } }
        post("/buero/loeschen") { act("orte") { _, p -> app.places.deleteOffice(p.id()); "Büro gelöscht." } }

        post("/konto") {
            val s = require(app, Stage.PLAYER, admin = true) ?: return@post
            val p = form(s) ?: return@post
            try {
                val name = p["benutzername"].orEmpty().trim()
                val pw = app.accounts.create(name, p["passwort"])
                Flash.add(s, "Account „$name“ angelegt. Startpasswort (nur jetzt sichtbar, beim ersten Login zu ändern):", secret = pw)
            } catch (e: UserError) {
                Flash.add(s, e.message ?: "Fehler", error = true)
            }
            call.go("/verwaltung#konten")
        }
        post("/konto/sperren") { act("konten") { s, p -> selfGuard(s, p.id()); app.accounts.setLocked(p.id(), true); "Account gesperrt, alle Sitzungen beendet." } }
        post("/konto/entsperren") { act("konten") { _, p -> app.accounts.setLocked(p.id(), false); "Account entsperrt." } }
        post("/konto/loeschen") { act("konten") { s, p -> selfGuard(s, p.id()); app.accounts.delete(p.id()); "Account gelöscht (anonymisiert)." } }
        post("/konto/vermerk") { act("konten") { _, p -> app.accounts.clearCareless(p.id()); "Vermerk gelöscht." } }
        post("/konto/admin") {
            act("konten") { s, p ->
                val give = p["admin"] == "1"
                if (!give) selfGuard(s, p.id())
                app.accounts.setAdmin(p.id(), give)
                if (give) "Admin-Rolle vergeben." else "Admin-Rolle entzogen."
            }
        }
        post("/konto/geburtstag") {
            act("konten") { _, p ->
                val day = p["tag"]?.toIntOrNull()
                val month = p["monat"]?.toIntOrNull()
                app.accounts.setBirthday(p.id(), month, day)
                if (day == null) "Geburtstag entfernt." else "Geburtstag gespeichert."
            }
        }
        post("/konto/passwort") {
            val s = require(app, Stage.PLAYER, admin = true) ?: return@post
            val p = form(s) ?: return@post
            try {
                val id = p["id"]?.toIntOrNull() ?: throw UserError("Ungültige Auswahl.")
                val pw = app.accounts.resetPassword(id)
                if (id == s.user.id) {
                    call.clearSessionCookie()
                    return@post call.go("/anmelden")
                }
                Flash.add(s, "Neues Startpasswort für „${app.accounts.byId(id)?.username}“ (nur jetzt sichtbar):", secret = pw)
            } catch (e: UserError) {
                Flash.add(s, e.message ?: "Fehler", error = true)
            }
            call.go("/verwaltung#konten")
        }
    }
}

/** Sich selbst sperren, löschen oder herabstufen ist hier nicht vorgesehen. */
private fun selfGuard(s: SessionInfo, target: Int) {
    if (s.user.id == target) throw UserError("Das geht nicht mit dem eigenen Account. Bitte eine andere Person der Amtsleitung fragen.")
}

private fun FlowContent.adminPage(app: App, s: SessionInfo) {
    val group = app.group()
    val places = app.places.list()
    val users = app.accounts.all()
    h1 { +"Verwaltung" }
    p("unterzeile") { +"Nur für die Amtsleitung. Beim Spielen hat die Amtsleitung keine Sonderrechte (§1)." }

    section("karte") {
        id = "konten"
        h2 { +"Accounts" }
        form(action = "/verwaltung/konto", method = FormMethod.post, classes = "zeile-formular") {
            csrf(s)
            field("Neuer Benutzername", "benutzername") { required = true; maxLength = "30"; attributes["autocomplete"] = "off" }
            field("Startpasswort (leer = wird erzeugt)", "passwort", InputType.text) { attributes["autocomplete"] = "off"; maxLength = "200" }
            button(type = ButtonType.submit, classes = "knopf haupt") { +"Account anlegen" }
        }
        ul("konten") {
            users.filter { it.status != UserStatus.DELETED }.forEach { u -> li { accountRow(s, u, places) } }
        }
        val deleted = users.count { it.status == UserStatus.DELETED }
        if (deleted > 0) p("klein") { +"$deleted gelöschte (anonymisierte) Accounts werden nicht angezeigt." }
    }

    section("karte") {
        id = "orte"
        h2 { +"Standorte und Büros" }
        p("klein") { +"Löschen geht nur, wenn niemand dort arbeitet und keine Nieser darauf verweisen; sonst nur umbenennen." }
        places.sites.forEach { site ->
            div("standort") {
                h3 { +site.name }
                renameDelete(s, "/verwaltung/standort", site.id, site.name)
                ul {
                    places.offices.filter { it.siteId == site.id }.forEach { o ->
                        li { span("buero-name") { +o.name }; renameDelete(s, "/verwaltung/buero", o.id, o.name) }
                    }
                }
                form(action = "/verwaltung/buero", method = FormMethod.post, classes = "zeile-formular") {
                    csrf(s)
                    input(InputType.hidden, name = "standort") { value = site.id.toString() }
                    field("Neues Büro an „${site.name}“", "name") { required = true; maxLength = "40" }
                    button(type = ButtonType.submit, classes = "knopf") { +"Büro anlegen" }
                }
            }
        }
        form(action = "/verwaltung/standort", method = FormMethod.post, classes = "zeile-formular") {
            csrf(s)
            field("Neuer Standort", "name") { required = true; maxLength = "40" }
            button(type = ButtonType.submit, classes = "knopf") { +"Standort anlegen" }
        }
    }

    section("karte") {
        id = "gruppe"
        h2 { +"Gruppe" }
        form(action = "/verwaltung/gruppe", method = FormMethod.post) {
            csrf(s)
            field("Name der Gruppe", "name", value = group.name) { required = true; maxLength = "60" }
            field("Zeitzone", "zeitzone", value = group.zone.id, hint = "Gilt für neue Nieser; gespeicherte Tage bleiben, wie sie sind.") {
                required = true; list = "zeitzonen"
            }
            dataList { id = "zeitzonen"; ZoneId.getAvailableZoneIds().filter { it.startsWith("Europe/") }.sorted().forEach { option { value = it } } }
            button(type = ButtonType.submit, classes = "knopf") { +"Speichern" }
        }
    }
    a("/ausweis", classes = "knopf leise") { +"Zurück zum Dienstausweis" }
}

private fun FlowContent.renameDelete(s: SessionInfo, base: String, id: Int, name: String) {
    details("inline") {
        summary { +"ändern" }
        form(action = "$base/umbenennen", method = FormMethod.post, classes = "zeile-formular") {
            csrf(s)
            input(InputType.hidden, name = "id") { value = id.toString() }
            field("Neuer Name", "name", value = name) { required = true; maxLength = "40" }
            button(type = ButtonType.submit, classes = "knopf") { +"Umbenennen" }
        }
        form(action = "$base/loeschen", method = FormMethod.post) {
            csrf(s)
            input(InputType.hidden, name = "id") { value = id.toString() }
            button(type = ButtonType.submit, classes = "knopf gefahr") { attributes["data-bestaetigen"] = "„$name“ wirklich löschen?"; +"Löschen" }
        }
    }
}

private fun FlowContent.accountRow(s: SessionInfo, u: User, places: PlaceList) {
    div("konto-kopf") {
        if (u.isSworn) avatar(u, 40)
        div {
            strong { +(u.displayName ?: "(noch nicht vereidigt)") }
            span("klein") { +" · ${u.username}" }
            div("klein") {
                +listOfNotNull(
                    if (u.isAdmin) "Amtsleitung" else "Mitstreiter",
                    if (u.status == UserStatus.LOCKED) "GESPERRT" else null,
                    u.badge,
                    if (u.isSworn) places.workplaceLabel(u.workOfficeId, u.workHomeOffice) else null,
                    u.birthDay?.let { "Geburtstag ${u.birthDay}. ${MONTHS_DE[(u.birthMonth ?: 1) - 1]}" },
                    if (u.mustChangePassword) "Startpasswort noch nicht geändert" else null,
                ).joinToString(" · ")
            }
        }
    }
    details("inline") {
        summary { +"Aktionen" }
        div("aktionen-liste") {
            fun simple(path: String, label: String, confirm: String? = null, extra: Map<String, String> = emptyMap(), danger: Boolean = false) {
                form(action = "/verwaltung/konto/$path", method = FormMethod.post) {
                    csrf(s)
                    input(InputType.hidden, name = "id") { value = u.id.toString() }
                    extra.forEach { (k, v) -> input(InputType.hidden, name = k) { value = v } }
                    button(type = ButtonType.submit, classes = if (danger) "knopf gefahr" else "knopf") {
                        if (confirm != null) attributes["data-bestaetigen"] = confirm
                        +label
                    }
                }
            }
            simple("passwort", "Passwort zurücksetzen", "Neues Startpasswort für ${u.username} erzeugen? Alle Sitzungen enden.")
            if (u.status == UserStatus.LOCKED) simple("entsperren", "Entsperren")
            else if (u.id != s.user.id) simple("sperren", "Sperren", "${u.username} sperren?")
            if (u.isAdmin && u.id != s.user.id) simple("admin", "Admin-Rolle entziehen", extra = mapOf("admin" to "0"))
            if (!u.isAdmin) simple("admin", "Zur Amtsleitung machen", "${u.username} Admin-Rechte geben?", mapOf("admin" to "1"))
            if (u.careless) simple("vermerk", "Vermerk „Nimmt es nicht so genau“ löschen", "Vermerk für ${u.username} löschen?")
            if (u.id != s.user.id) simple("loeschen", "Löschen", "${u.username} wirklich löschen? Der Account wird anonymisiert; das lässt sich nicht rückgängig machen.", danger = true)
            form(action = "/verwaltung/konto/geburtstag", method = FormMethod.post, classes = "zeile-formular") {
                csrf(s)
                input(InputType.hidden, name = "id") { value = u.id.toString() }
                select {
                    name = "tag"; attributes["aria-label"] = "Tag"
                    option { value = ""; +"Tag" }
                    (1..31).forEach { d -> option { value = d.toString(); selected = u.birthDay == d; +"$d." } }
                }
                select {
                    name = "monat"; attributes["aria-label"] = "Monat"
                    option { value = ""; +"Monat" }
                    MONTHS_DE.forEachIndexed { i, m -> option { value = (i + 1).toString(); selected = u.birthMonth == i + 1; +m } }
                }
                button(type = ButtonType.submit, classes = "knopf") { +"Geburtstag setzen" }
            }
        }
    }
}
