package nieserverwaltung.web

import io.ktor.htmx.html.hx
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.header
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.html.ButtonType
import kotlinx.html.a
import kotlinx.html.button
import kotlinx.html.canvas
import kotlinx.html.div
import kotlinx.html.form
import kotlinx.html.h2
import kotlinx.html.hiddenInput
import kotlinx.html.id
import kotlinx.html.img
import kotlinx.html.li
import kotlinx.html.p
import kotlinx.html.section
import kotlinx.html.span
import kotlinx.html.table
import kotlinx.html.tbody
import kotlinx.html.td
import kotlinx.html.th
import kotlinx.html.thead
import kotlinx.html.tr
import kotlinx.html.ul
import nieserverwaltung.App
import nieserverwaltung.UserError
import nieserverwaltung.service.Images
import java.time.Instant

/** Regelwerk mit Fassungen und Unterschriftenliste (SPEC 8), Unterschrift unter eine neue Hauptfassung (SPEC 4). */
fun Route.rulesRoutes(app: App) {
    get("/regelwerk") {
        val s = require(app, Stage.PLAYER) ?: return@get
        val versions = app.rules.versions()
        val shown = call.request.queryParameters["fassung"]?.let { v -> versions.firstOrNull { it.version == v } } ?: versions.first()
        val isCurrent = shown.id == versions.first().id
        val signatures = app.rules.signatures()
        val people = app.accounts.all().associateBy { it.id }
        call.html {
            page(app, "Regelwerk", s, Tab.REGELN) {
                pageTitle("Regelwerk ${shown.version}", if (isCurrent) "Aktuelle Fassung" else "Frühere Fassung")
                div("spalten") {
                    div("hauptspalte") {
                        section("tafel regelwerk") {
                            div("schildkopf") {
                                img(src = "/static/regelwerk-schild.svg", alt = "Gesundheit: Das Regelwerk", classes = "schildbild") { width = "260" }
                            }
                            p("klein") { +"Gültig seit ${DATE_DE.format(Instant.ofEpochMilli(shown.validFrom).atZone(app.zone()))} · © Marvin Kickner" }
                            if (!isCurrent) p("hinweis") { +"Sie sehen eine frühere Fassung. "; a("/regelwerk") { +"Zur aktuellen Fassung" } }
                            shown.paragraphs.forEach { ruleParagraph(it) }
                        }
                    }
                    div("seitenspalte") {
                        section("tafel") {
                            h2 { +"Neue Regel" }
                            p("klein") { +"Neue Regeln werden als eigene Paragraphen ab §14 angehängt (§9, §11.5). Einstimmig, 14 Tage." }
                            a("/akten?neu=regel#neu-regel", classes = "knopf haupt") { +"Regel beantragen" }
                        }
                        section("tafel") {
                            h2 { +"Fassungen" }
                            ul("fassungen") {
                                versions.forEach { v ->
                                    li {
                                        a("/regelwerk?fassung=${v.version}", classes = if (v.id == shown.id) "aktiv" else null) { +"Fassung ${v.version}" }
                                        +" · ${DATE_DE.format(Instant.ofEpochMilli(v.validFrom).atZone(app.zone()))}"
                                    }
                                }
                            }
                        }
                        section("tafel") {
                            h2 { +"Unterschriftenliste" }
                            p("klein") { +"Vereidigung und Ja-Stimmen zu neuen Regeln gelten als Unterschrift (§9, §10)." }
                            table("unterschriften") {
                                thead { tr { th { +"Name" }; th { +"Fassung" }; th { +"Unterschrift" } } }
                                tbody {
                                    signatures.forEach { e ->
                                        tr {
                                            td { people[e.userId]?.let { personLink(it) } ?: +e.name; span("klein block") { +DATE_DE.format(Instant.ofEpochMilli(e.signedAt).atZone(app.zone())) } }
                                            td { +e.version }
                                            td {
                                                if (e.hasImage) img(src = "/unterschrift/${e.userId}", alt = "Unterschrift ${e.name}", classes = "unterschrift-bild") { height = "36" }
                                                else span("klein") { +"per Ja-Stimme" }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    get("/neue-fassung") {
        val s = require(app, Stage.RESIGN) ?: return@get
        val cur = app.rules.current()
        call.html {
            page(app, "Neue Fassung", s) {
                pageTitle("Neue Fassung ${cur.version}", "Bitte lesen und unterschreiben (§9)")
                section("tafel amtsstube") {
                    id = "amtsstube"
                    p { +"Das Regelwerk hat eine neue Hauptfassung. Bevor Sie weiterspielen, unterschreiben Sie sie bitte." }
                    div("regelwerk") { cur.paragraphs.forEach { ruleParagraph(it) } }
                    div { id = "eid-fehler" }
                    form(classes = "eid") {
                        id = "neu-unterschrift"
                        attributes.hx {
                            post = "/neue-fassung"
                            encoding = "multipart/form-data"
                            target = "#eid-fehler"
                        }
                        p { +"Unterschreiben Sie im Feld:" }
                        canvas("unterschrift") {
                            width = "600"
                            height = "220"
                            attributes["data-unterschrift"] = ""
                        }
                        div("aktionen") { button(type = ButtonType.button, classes = "knopf leise") { attributes["data-unterschrift-leeren"] = ""; +"Feld leeren" } }
                        hiddenInput(name = "unterschrift") { attributes["data-unterschrift-daten"] = "" }
                        button(type = ButtonType.button, classes = "knopf haupt schwur") {
                            attributes["data-schwur"] = ""
                            span("ring") {}
                            span("text") { +"Ich schwöre beim Spirit of the Game (halten)" }
                        }
                        p("schwur-meldung") { attributes["aria-live"] = "polite" }
                    }
                }
            }
        }
    }

    post("/neue-fassung") {
        val s = require(app, Stage.RESIGN) ?: return@post
        if (!csrfHeader(s)) return@post
        var data = ""
        call.receiveMultipart(formFieldLimit = 1L * 1024 * 1024).forEachPart { part ->
            if (part is PartData.FormItem && part.name == "unterschrift") data = part.value.take(500_000)
            part.release()
        }
        try {
            app.rules.signNewMajor(s.user, Images.signature(data))
            call.go("/heute")
        } catch (e: UserError) {
            call.response.header("HX-Retarget", "#eid-fehler")
            call.response.header("HX-Reswap", "innerHTML")
            call.fragment { div("hinweis fehler") { +(e.message ?: "Fehler") } }
        }
    }
}
