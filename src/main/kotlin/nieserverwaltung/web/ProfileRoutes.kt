package nieserverwaltung.web

import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.utils.io.readBuffer
import kotlinx.html.ButtonType
import kotlinx.html.FormEncType
import kotlinx.html.FormMethod
import kotlinx.html.InputType
import kotlinx.html.a
import kotlinx.html.button
import kotlinx.html.div
import kotlinx.html.form
import kotlinx.html.h1
import kotlinx.html.h2
import kotlinx.html.img
import kotlinx.html.input
import kotlinx.html.label
import kotlinx.html.p
import kotlinx.html.section
import kotlinx.html.table
import kotlinx.html.tbody
import kotlinx.html.td
import kotlinx.html.th
import kotlinx.html.thead
import kotlinx.html.tr
import kotlinx.io.readByteArray
import nieserverwaltung.App
import nieserverwaltung.UserError
import nieserverwaltung.service.Images
import java.time.Instant

fun Route.rulesRoutes(app: App) {
    get("/regelwerk") {
        val s = require(app, Stage.PLAYER) ?: return@get
        val rules = app.rules.current()
        val signatures = app.rules.signatures()
        call.html {
            page(app, "Regelwerk", s, Tab.REGELN) {
                section("karte regelwerk") {
                    div("schildkopf") {
                        img(src = "/static/regelwerk-schild.svg", alt = "Gesundheit – Das Regelwerk", classes = "schildbild") { width = "220" }
                    }
                    h1 { +"Regelwerk Gesundheit ${rules.version}" }
                    p("unterzeile") { +"Gültig seit ${DATE_DE.format(Instant.ofEpochMilli(rules.validFrom).atZone(app.zone()))} · © Marvin Kickner" }
                    rules.paragraphs.forEach { ruleParagraph(it) }
                }
                section("karte") {
                    h2 { +"Unterschriftenliste" }
                    p { +"Mit der Vereidigung hat jede Person das Regelwerk in der jeweils aktuellen Fassung unterschrieben (§10)." }
                    table("unterschriften") {
                        thead { tr { th { +"Name" }; th { +"Datum" }; th { +"Fassung" }; th { +"Unterschrift" } } }
                        tbody {
                            signatures.forEach { e ->
                                tr {
                                    td { +e.name }
                                    td { +DATE_DE.format(Instant.ofEpochMilli(e.signedAt).atZone(app.zone())) }
                                    td { +e.version }
                                    td {
                                        if (e.hasImage) img(src = "/unterschrift/${e.userId}", alt = "Unterschrift ${e.name}", classes = "unterschrift-bild") { height = "40" }
                                        else +"–"
                                    }
                                }
                            }
                        }
                    }
                }
                section("karte") {
                    h2 { +"Neue Regel beantragen" }
                    p { +"Neue Regeln werden als eigene Paragraphen ab §14 angehängt (§9, §11.5). Das Antragswesen eröffnet mit Ausbaustufe 3." }
                    button(type = ButtonType.button, classes = "knopf") { attributes["disabled"] = ""; +"Regel beantragen" }
                }
            }
        }
    }
}

fun Route.profileRoutes(app: App) {
    get("/ausweis") {
        val s = require(app, Stage.PLAYER) ?: return@get
        val u = s.user
        call.html {
            page(app, "Dienstausweis", s, Tab.HEUTE) {
                badgeCard(app, u, fresh = false)
                section("karte") {
                    h2 { +"Profil bearbeiten" }
                    form(action = "/ausweis/name", method = FormMethod.post) {
                        csrf(s)
                        field("Anzeigename", "anzeigename", value = u.displayName) { required = true; minLength = "2"; maxLength = "30" }
                        button(type = ButtonType.submit, classes = "knopf") { +"Namen ändern" }
                    }
                    form(action = "/ausweis/avatar", method = FormMethod.post, encType = FormEncType.multipartFormData) {
                        csrf(s)
                        div("feld") {
                            +"Avatar"
                            div("wahl") {
                                label { input(InputType.radio, name = "avatar-art") { value = "NOSE"; checked = u.avatarKind != "PHOTO" }; +" Gezeichnete Nase" }
                                label { input(InputType.radio, name = "avatar-art") { value = "PHOTO"; checked = u.avatarKind == "PHOTO" }; +" Eigenes Foto" }
                            }
                            div("nasen") {
                                (1..Images.NOSES).forEach { n ->
                                    label("nase") {
                                        input(InputType.radio, name = "nase") {
                                            value = n.toString()
                                            checked = (u.avatarKind == "NOSE" && u.avatarRef == n.toString()) || (u.avatarKind != "NOSE" && n == 1)
                                        }
                                        img(src = "/nase/$n.svg", alt = "Nase $n") { width = "48"; height = "48" }
                                    }
                                }
                            }
                            label("feld foto") {
                                +"Foto (JPEG oder PNG, höchstens 5 MB)"
                                input(InputType.file, name = "foto") { accept = "image/jpeg,image/png" }
                            }
                        }
                        button(type = ButtonType.submit, classes = "knopf") { +"Avatar speichern" }
                    }
                    p("klein") { +"Den Geburtstag ändert nur die Amtsleitung." }
                }
                section("karte") {
                    h2 { +"Passwort ändern" }
                    form(action = "/ausweis/passwort", method = FormMethod.post) {
                        csrf(s)
                        field("Bisheriges Passwort", "alt", InputType.password) { attributes["autocomplete"] = "current-password"; required = true }
                        field("Neues Passwort", "neu", InputType.password) { attributes["autocomplete"] = "new-password"; required = true; minLength = "8" }
                        field("Neues Passwort wiederholen", "neu2", InputType.password) { attributes["autocomplete"] = "new-password"; required = true; minLength = "8" }
                        button(type = ButtonType.submit, classes = "knopf") { +"Passwort ändern" }
                    }
                }
                section("karte") {
                    h2 { +"Sitzungen" }
                    div("aktionen") {
                        form(action = "/ausweis/ueberall-abmelden", method = FormMethod.post) {
                            csrf(s)
                            button(type = ButtonType.submit, classes = "knopf") { +"Überall abmelden" }
                        }
                        logoutForm(s)
                    }
                    if (u.isAdmin) a("/verwaltung", classes = "knopf haupt") { +"Zur Verwaltung (Amtsleitung)" }
                }
            }
        }
    }

    post("/ausweis/name") {
        val s = require(app, Stage.PLAYER) ?: return@post
        val p = form(s) ?: return@post
        try {
            app.accounts.updateDisplayName(s.user, p["anzeigename"].orEmpty())
            Flash.add(s, "Anzeigename geändert.")
        } catch (e: UserError) {
            Flash.add(s, e.message ?: "Fehler", error = true)
        }
        call.go("/ausweis")
    }

    post("/ausweis/avatar") {
        val s = require(app, Stage.PLAYER) ?: return@post
        val fields = mutableMapOf<String, String>()
        var photo: ByteArray? = null
        call.receiveMultipart(formFieldLimit = 6L * 1024 * 1024).forEachPart { part ->
            when (part) {
                is PartData.FormItem -> if (fields.size < 10) fields[part.name ?: ""] = part.value.take(1000)
                is PartData.FileItem -> if (part.name == "foto") {
                    val bytes = part.provider().readBuffer(Images.AVATAR_MAX_BYTES + 1L).readByteArray()
                    if (bytes.isNotEmpty()) photo = bytes
                }
                else -> {}
            }
            part.release()
        }
        if (!csrfOk(s, call.request.headers["X-CSRF-Token"], fields["_csrf"])) {
            return@post call.respondForbidden()
        }
        try {
            val kind = fields["avatar-art"].orEmpty()
            val jpeg = if (kind == "PHOTO") Images.avatar(photo ?: throw UserError("Bitte ein Foto auswählen.")) else null
            app.accounts.updateAvatar(s.user, kind, jpeg, fields["nase"]?.toIntOrNull())
            Flash.add(s, "Avatar gespeichert.")
        } catch (e: UserError) {
            Flash.add(s, e.message ?: "Fehler", error = true)
        }
        call.go("/ausweis")
    }

    post("/ausweis/passwort") {
        val s = require(app, Stage.PLAYER) ?: return@post
        val p = form(s) ?: return@post
        try {
            app.accounts.changePassword(s, p["alt"].orEmpty(), p["neu"].orEmpty(), p["neu2"].orEmpty())
            Flash.add(s, "Passwort geändert. Alle anderen Sitzungen wurden beendet.")
        } catch (e: UserError) {
            Flash.add(s, e.message ?: "Fehler", error = true)
        }
        call.go("/ausweis")
    }

    post("/ausweis/ueberall-abmelden") {
        val s = require(app, Stage.PLAYER) ?: return@post
        form(s) ?: return@post
        app.accounts.logoutAll(s.user.id)
        call.clearSessionCookie()
        call.go("/anmelden")
    }
}

suspend fun io.ktor.server.application.ApplicationCall.respondForbidden() =
    respondText("Sicherheitsprüfung fehlgeschlagen. Bitte Seite neu laden.", status = io.ktor.http.HttpStatusCode.Forbidden)
