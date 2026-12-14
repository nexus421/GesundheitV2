package nieserverwaltung.web

import io.ktor.http.content.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.utils.io.*
import kotlinx.html.*
import kotlinx.io.readByteArray
import nieserverwaltung.App
import nieserverwaltung.UserError
import nieserverwaltung.service.Images
import java.time.Instant

fun Route.profileRoutes(app: App) {
    get("/ausweis") {
        val s = require(app, Stage.PLAYER) ?: return@get
        val u = s.user
        call.html {
            page(app, "Dienstausweis", s, Tab.HEUTE) {
                pageTitle("Dienstausweis", "${u.badge} · ${u.name}")
                val record = app.personnel.record(u.id)!!
                div("spalten") {
                    div("hauptspalte") { idCardSection(record, own = true) }
                    div("seitenspalte") {
                        recordFacts(record)
                        div("aktionen") {
                            a("/akte/${u.id}", classes = "knopf leise") { icon("ausweis"); +" Meine Akte" }
                            a("/personal", classes = "knopf leise") { +"Personalverzeichnis" }
                        }
                    }
                }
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
                p("fuss") { +"Offizielle Nieserverwaltung ${nieserverwaltung.BuildConfig.VERSION} · Quellcode für alle Mitspieler einsehbar (§11.1.1)" }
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
