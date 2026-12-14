package nieserverwaltung.web

import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.get
import kotlinx.html.ButtonType
import kotlinx.html.FlowContent
import kotlinx.html.a
import kotlinx.html.button
import kotlinx.html.dd
import kotlinx.html.div
import kotlinx.html.dl
import kotlinx.html.dt
import kotlinx.html.h2
import kotlinx.html.img
import kotlinx.html.li
import kotlinx.html.p
import kotlinx.html.progress
import kotlinx.html.section
import kotlinx.html.span
import kotlinx.html.strong
import kotlinx.html.ul
import nieserverwaltung.App
import nieserverwaltung.UserStatus
import nieserverwaltung.service.Images
import nieserverwaltung.service.PersonnelRecord
import java.nio.file.Files
import java.security.MessageDigest

/** Personalverzeichnis, Personalakte und Gesundheits-Ausweis (SPEC 7.1, 8). */
fun Route.personnelRoutes(app: App) {
    get("/personal") {
        val s = require(app, Stage.PLAYER) ?: return@get
        val entries = app.personnel.directory()
        call.html {
            page(app, "Personalverzeichnis", s, Tab.RUHM) {
                pageTitle("Personal", "Verzeichnis · ${entries.size} Mitstreiter im Niesdienst")
                section("tafel") {
                    ul("verzeichnis") {
                        entries.forEach { e ->
                            li {
                                a("/akte/${e.user.id}", classes = "verzeichnis-eintrag") {
                                    avatar(e.user, 48)
                                    span("verzeichnis-text") {
                                        strong { +e.user.name }
                                        span("klein") {
                                            +(e.user.badge ?: "")
                                            +" · ${e.rank.title}"
                                            if (e.user.isAdmin) +" · ${nieserverwaltung.domain.Ranks.ADMIN_TITLE}"
                                        }
                                    }
                                    span("verzeichnis-zahl") {
                                        attributes["title"] = "Gültige Nieser seit der Vereidigung"
                                        +e.valid.toString()
                                    }
                                    if (e.expired) stamp("ABGELAUFEN", "klein")
                                    if (e.user.status == UserStatus.LOCKED) stamp("RUHEND", "klein")
                                }
                            }
                        }
                    }
                    p("klein") { +"Sortiert nach gültigen Niesern seit der Vereidigung. Daraus ergibt sich der Dienstgrad. "; a("#laufbahn") { +"Zur Laufbahn" } }
                }
                section("tafel") {
                    attributes["id"] = "laufbahn"
                    h2 { +"Laufbahnordnung" }
                    ul("laufbahn") {
                        nieserverwaltung.domain.Ranks.LADDER.forEach { r ->
                            li { span("zahl") { +"ab ${r.min}" }; span { +r.title } }
                        }
                    }
                    p("klein") { +"Die Amtsleitung führt zusätzlich den Ehrentitel ${nieserverwaltung.domain.Ranks.ADMIN_TITLE}." }
                }
            }
        }
    }

    get("/akte/{id}") {
        val s = require(app, Stage.PLAYER) ?: return@get
        val r = call.parameters["id"]?.toIntOrNull()?.let { app.personnel.record(it) } ?: return@get call.respond(HttpStatusCode.NotFound)
        val own = r.user.id == s.user.id
        call.html {
            page(app, "Akte ${r.user.name}", s, Tab.RUHM) {
                pageTitle("Personalakte", "${r.user.badge} · ${r.user.name}")
                div("spalten") {
                    div("hauptspalte") {
                        idCardSection(r, own)
                    }
                    div("seitenspalte") {
                        recordFacts(r)
                        div("aktionen") {
                            a("/personal", classes = "knopf leise") { +"Zum Personalverzeichnis" }
                            if (own) a("/ausweis", classes = "knopf leise") { +"Profil bearbeiten" }
                        }
                    }
                }
            }
        }
    }

    get("/akte/{id}/druck") {
        val s = require(app, Stage.PLAYER) ?: return@get
        val r = call.parameters["id"]?.toIntOrNull()?.let { app.personnel.record(it) } ?: return@get call.respond(HttpStatusCode.NotFound)
        call.html {
            page(app, "Ausweis drucken", s, Tab.RUHM) {
                div("aktionen nicht-drucken") {
                    button(type = ButtonType.button, classes = "knopf haupt") { attributes["data-drucken"] = ""; icon("drucker"); +" Drucken" }
                    a("/akte/${r.user.id}", classes = "knopf leise") { +"Zurück zur Akte" }
                }
                p("nicht-drucken klein") {
                    +"Druckt beide Seiten in Originalgröße (85,6 × 54 mm) auf A4 quer. Im Druckdialog „Tatsächliche Größe“ bzw. 100 % wählen. "
                    +"Entlang der gestrichelten Linie ausschneiden und in der Mitte falten."
                }
                div("ausweis-druck") {
                    img(src = "/akte/${r.user.id}/ausweis-vorne.svg", alt = "Vorderseite", classes = "ausweis-druckbild")
                    img(src = "/akte/${r.user.id}/ausweis-rueck.svg", alt = "Rückseite", classes = "ausweis-druckbild")
                }
            }
        }
    }

    get("/akte/{id}/ausweis-{seite}.svg") {
        // Bilder: nur Sitzung und Vereidigung prüfen, keine Weiterleitung (wie /unterschrift).
        val s = call.session(app)?.takeIf { it.user.isSworn } ?: return@get call.respond(HttpStatusCode.Forbidden)
        val side = call.parameters["seite"]?.takeIf { it == "vorne" || it == "rueck" } ?: return@get call.respond(HttpStatusCode.NotFound)
        val r = call.parameters["id"]?.toIntOrNull()?.let { app.personnel.record(it) } ?: return@get call.respond(HttpStatusCode.NotFound)
        val data = idCardData(app, r)
        val svg = if (side == "vorne") IdCard.front(data) else IdCard.back(data)
        call.response.header("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; font-src data:; img-src data:")
        if (call.request.queryParameters["download"] == "1") {
            val file = "gesundheits-ausweis-${r.user.badge?.lowercase()}-${if (side == "vorne") "vorderseite" else "rueckseite"}.svg"
            call.response.header(HttpHeaders.ContentDisposition, ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, file).toString())
        }
        respondWithEtag(svg, s.user.id)
    }
}

/** SVG mit ETag ausliefern: unverändert kommt nur 304 zurück, der Ausweis ist mit Schriften gut 200 KB groß. */
private suspend fun RoutingContext.respondWithEtag(svg: String, viewer: Int) {
    val digest = MessageDigest.getInstance("SHA-256").digest(svg.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
    val etag = "\"$digest-$viewer\""
    call.response.header(HttpHeaders.CacheControl, "private, no-cache")
    call.response.header(HttpHeaders.ETag, etag)
    if (call.request.headers[HttpHeaders.IfNoneMatch] == etag) {
        call.respond(HttpStatusCode.NotModified)
        return
    }
    call.respondText(svg, ContentType.Image.SVG)
}

/** Ausweisdaten aus der Akte: Avatar und Unterschrift werden als `data:`-URL eingebettet. */
fun idCardData(app: App, r: PersonnelRecord): IdCardData {
    val u = r.user
    val avatar = when (u.avatarKind) {
        "PHOTO" -> u.avatarRef?.takeIf { it.matches(Regex("^u\\d+-[A-Za-z0-9]+\\.jpg$")) }
            ?.let { app.avatarDir.resolve(it) }?.takeIf { Files.isRegularFile(it) }
            ?.let { IdCard.dataUrl("image/jpeg", Files.readAllBytes(it)) }
        "NOSE" -> u.avatarRef?.toIntOrNull()?.takeIf { it in 1..Images.NOSES }?.let { IdCard.svgDataUrl(Images.noseSvg(it)) }
        else -> null
    } ?: IdCard.svgDataUrl(IdCard::class.java.getResourceAsStream("/static/avatar-leer.svg")!!.readBytes().decodeToString())
    val signature = if (r.hasSignature) app.rules.signatureImage(u.id)?.let { IdCard.dataUrl("image/png", it) } else null
    return IdCardData(
        name = u.name,
        badge = u.badge ?: "NV-0000",
        rank = r.rank.title,
        honorific = r.honorific,
        swornDay = r.swornDay,
        version = r.signedVersion ?: app.rules.current().version,
        expired = r.expired,
        locked = u.status == UserStatus.LOCKED,
        noseNo = if (u.avatarKind == "NOSE") u.avatarRef?.toIntOrNull() else null,
        photo = u.avatarKind == "PHOTO",
        photoBackground = if (u.avatarKind == "NOSE") u.avatarRef?.toIntOrNull()?.takeIf { it in 1..Images.NOSES }?.let(Images::noseBackground) ?: "#FFFFFF" else "#FFFFFF",
        avatarDataUrl = avatar,
        signatureDataUrl = signature,
        place = r.place,
        marks = marks(r),
        weeks = r.weeks,
        months = r.months,
        yearTitles = r.yearTitles,
        notes = notes(r),
        groupName = app.group().name,
    )
}

/** Besondere Kennzeichen, aus der Statistik abgeleitet (höchstens zwei). */
fun marks(r: PersonnelRecord): List<String> = buildList {
    r.favouriteHour?.let { add("niest bevorzugt %02d bis %02d Uhr".format(it, (it + 1) % 24)) }
    if (r.doubles > 0) add(if (r.doubles == 1) "ein Doppelnieser" else "${r.doubles} Doppelnieser")
    if (r.witnessed > 0) add("Zeuge in ${r.witnessed} ${if (r.witnessed == 1) "Fall" else "Fällen"}")
}.take(2)

/** Vermerke als Stempel auf der Rückseite. */
fun notes(r: PersonnelRecord): List<String> = buildList {
    if (r.user.isAdmin) add("AMTSLEITUNG")
    if (r.serviceYears > 0) add("${r.serviceYears} ${if (r.serviceYears == 1) "JAHR" else "JAHRE"} IM DIENST")
    if (r.user.careless) add("NIMMT ES NICHT SO GENAU")
    if (r.withdrawn >= 3) add("ZIEHT GERN ZURÜCK")
}

/** Vorder- und Rückseite mit Knöpfen für Druck und PNG (Akte und eigener Ausweis). */
fun FlowContent.idCardSection(r: PersonnelRecord, own: Boolean) {
    val id = r.user.id
    val file = "gesundheits-ausweis-${r.user.badge?.lowercase()}"
    section("tafel ausweis-tafel") {
        h2 { +(if (own) "Ihr Gesundheits-Ausweis" else "Gesundheits-Ausweis") }
        div("ausweis-bilder") {
            img(src = "/akte/$id/ausweis-vorne.svg", alt = cardAlt(r), classes = "ausweis-bild") {
                width = IdCard.WIDTH.toString(); height = IdCard.HEIGHT.toString()
            }
            img(src = "/akte/$id/ausweis-rueck.svg", alt = "Rückseite des Ausweises mit Arbeitsort, Auszeichnungen und Vermerken", classes = "ausweis-bild") {
                width = IdCard.WIDTH.toString(); height = IdCard.HEIGHT.toString()
            }
        }
        div("aktionen") {
            a("/akte/$id/druck", classes = "knopf haupt") { icon("drucker"); +" Drucken" }
            button(type = ButtonType.button, classes = "knopf") {
                attributes["data-png"] = "/akte/$id/ausweis-vorne.svg"
                attributes["data-dateiname"] = "$file-vorderseite.png"
                attributes["data-breite"] = (IdCard.WIDTH * 2).toString()
                attributes["data-hoehe"] = (IdCard.HEIGHT * 2).toString()
                icon("laden"); +" Vorderseite als PNG"
            }
            button(type = ButtonType.button, classes = "knopf") {
                attributes["data-png"] = "/akte/$id/ausweis-rueck.svg"
                attributes["data-dateiname"] = "$file-rueckseite.png"
                attributes["data-breite"] = (IdCard.WIDTH * 2).toString()
                attributes["data-hoehe"] = (IdCard.HEIGHT * 2).toString()
                icon("laden"); +" Rückseite als PNG"
            }
        }
        p("klein") { +"Kein amtliches Dokument. Gültig nur in Verbindung mit einem Taschentuch." }
    }
}

private fun cardAlt(r: PersonnelRecord) = buildString {
    append("Gesundheits-Ausweis ${r.user.badge}: ${r.user.name}, ${r.rank.title}")
    r.honorific?.let { append(", Ehrentitel $it") }
    if (r.expired) append(", abgelaufen")
}

/** Personalien, Laufbahn und Statistik als Text (auch die zugängliche Fassung des Ausweises). */
fun FlowContent.recordFacts(r: PersonnelRecord) {
    section("tafel") {
        h2 { +"Laufbahn" }
        dl("akte-daten") {
            dt { +"Dienstgrad" }; dd { strong { +r.rank.title } }
            r.honorific?.let { dt { +"Ehrentitel" }; dd { strong { +it } } }
            dt { +"Gültige Nieser" }; dd { +r.valid.toString() }
        }
        val next = r.next
        if (next != null) {
            progress("laufbahn-balken") {
                attributes["max"] = (next.min - r.rank.min).toString()
                attributes["value"] = (r.valid - r.rank.min).toString()
                attributes["aria-label"] = "Fortschritt bis ${next.title}"
            }
            p("klein") { +"Nächster Dienstgrad: ${next.title} ab ${next.min} (noch ${next.min - r.valid})." }
        } else {
            p("klein") { +"Höchster Dienstgrad der Laufbahn erreicht." }
        }
        a("/personal#laufbahn", classes = "mehr") { +"Laufbahnordnung" }
    }
    section("tafel") {
        h2 { +"Personalien" }
        dl("akte-daten") {
            dt { +"Ausweisnummer" }; dd { +(r.user.badge ?: "–") }
            dt { +"Vereidigt am" }; dd { +(r.swornDay?.let { DATE_DE_SHORT.format(it) } ?: "–") }
            dt { +"Dienstjahre" }; dd { +r.serviceYears.toString() }
            dt { +"Fassung" }; dd { +(r.signedVersion ?: "–") }
            dt { +"Gültig bis" }; dd { if (r.expired) stamp("ABGELAUFEN", "klein") else +"Nächste Hauptfassung" }
            dt { +"Arbeitsort" }; dd { +r.place }
            if (r.user.status == UserStatus.LOCKED) { dt { +"Status" }; dd { stamp("RUHEND", "klein") } }
        }
        val notes = notes(r)
        if (notes.isNotEmpty()) div("vermerk") { notes.forEach { stamp(it) ; +" " } }
    }
    section("tafel") {
        h2 { +"Statistik" }
        dl("akte-daten") {
            dt { +"Tagessiege" }; dd { +r.dayWins.toString() }
            dt { +"Abzeichen" }; dd {
                val parts = buildList {
                    if (r.yearTitles.isNotEmpty()) add("Nieser des Jahres ${r.yearTitles.joinToString()}")
                    if (r.months > 0) add("${r.months}× Monat")
                    if (r.weeks > 0) add("${r.weeks}× Woche")
                }
                +(parts.joinToString().ifEmpty { "noch keine" })
            }
            dt { +"Doppelnieser" }; dd { +r.doubles.toString() }
            dt { +"Als Zeuge" }; dd { +r.witnessed.toString() }
            dt { +"Lieblingsstunde" }; dd { +(r.favouriteHour?.let { "%02d bis %02d Uhr".format(it, (it + 1) % 24) } ?: "–") }
            dt { +"Einsprüche" }; dd { +"${r.objectionsFiled} gestellt, ${r.objectionsLost} verloren" }
            dt { +"Zurückgezogen" }; dd { +r.withdrawn.toString() }
        }
        val marks = marks(r)
        if (marks.isNotEmpty()) p("klein") { +"Besondere Kennzeichen: ${marks.joinToString()}" }
    }
}

private val DATE_DE_SHORT: java.time.format.DateTimeFormatter = java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy")
