package nieserverwaltung.web

import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.html.ButtonType
import kotlinx.html.FlowContent
import kotlinx.html.a
import kotlinx.html.article
import kotlinx.html.button
import kotlinx.html.div
import kotlinx.html.h2
import kotlinx.html.h3
import kotlinx.html.img
import kotlinx.html.li
import kotlinx.html.nav
import kotlinx.html.ol
import kotlinx.html.p
import kotlinx.html.section
import kotlinx.html.span
import kotlinx.html.strong
import kotlinx.html.table
import kotlinx.html.tbody
import kotlinx.html.td
import kotlinx.html.th
import kotlinx.html.thead
import kotlinx.html.tr
import kotlinx.html.ul
import nieserverwaltung.App
import nieserverwaltung.domain.Decision
import nieserverwaltung.service.GazetteEntry
import java.time.format.DateTimeFormatter
import java.util.Locale

private val LONG_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d. MMMM yyyy", Locale.GERMAN)

fun Route.hallRoutes(app: App) {
    get("/ruhmeshalle") {
        val s = require(app, Stage.PLAYER) ?: return@get
        val years = app.hall.years()
        val year = call.request.queryParameters["jahr"]?.toIntOrNull()?.takeIf { it in years } ?: app.today().year
        val ranking = app.hall.ranking(year)
        val status = app.hall.yearStatus(year)
        val curiosities = app.hall.curiosities(year)
        val past = app.hall.pastYears()
        val ranks = app.personnel.ranks()
        call.html {
            page(app, "Ruhmeshalle", s, Tab.RUHM) {
                div("titel-zeile") {
                    pageTitle("Ruhmeshalle", "Jahreswertung $year")
                    a("/personal", classes = "knopf") { icon("ausweis"); +" Personalverzeichnis" }
                }
                if (years.size > 1) {
                    nav("jahre") {
                        attributes["aria-label"] = "Jahr wählen"
                        years.forEach { y -> a("/ruhmeshalle?jahr=$y", classes = if (y == year) "aktiv" else null) { +y.toString() } }
                    }
                }
                div("spalten") {
                    div("hauptspalte") {
                        section("tafel jahressieger") {
                            if (status.winners.isNotEmpty()) {
                                img(src = "/urkunde/$year.svg", alt = "Gesundheit: Nieser des Jahres $year", classes = "schild-gross")
                                p {
                                    strong("gross") { personLinks(status.winners, " und ") }
                                    +" ist Nieser des Jahres $year. "
                                    para("8.3")
                                }
                                a("/urkunde/$year", classes = "knopf haupt") { +"Urkunde ansehen" }
                            } else {
                                h2 { +"Nieser des Jahres $year" }
                                val lead = ranking.firstOrNull()
                                p {
                                    if (lead == null || lead.wins == 0) +"Noch kein Tagessieg in diesem Jahr."
                                    else {
                                        +"Steht noch nicht fest. Vorne: "
                                        personLink(lead.user)
                                        +" mit ${lead.wins} ${if (lead.wins == 1) "Tagessieg" else "Tagessiegen"}. Die Verleihung ist möglich, sobald der Sieger garantiert feststeht. "
                                    }
                                    para("8.3")
                                }
                            }
                        }
                        section("tafel") {
                            h2 { +"Rangliste" }
                            if (ranking.isEmpty()) {
                                p("klein") { +"Noch keine Wertung." }
                            } else {
                                table("rangliste") {
                                    thead { tr { th { +"Platz" }; th { +"Name" }; th { +"Tagessiege" }; th { +"Punkte" }; th { +"Abzeichen" } } }
                                    tbody {
                                        ranking.forEachIndexed { i, r ->
                                            tr {
                                                td("platz") { +"${i + 1}." }
                                                td {
                                                    div("person") {
                                                        avatar(r.user, 32)
                                                        span {
                                                            personLink(r.user)
                                                            ranks[r.user.id]?.let { span("klein block") { +it.title } }
                                                        }
                                                    }
                                                }
                                                td("zahl") { +r.wins.toString() }
                                                td("zahl") { +r.points.toString() }
                                                td {
                                                    div("abzeichen") {
                                                        if (r.yearTitle) badge("jahr", "Nieser des Jahres", 1)
                                                        if (r.months > 0) badge("monat", "Nieser des Monats", r.months)
                                                        if (r.weeks > 0) badge("woche", "Nieser der Woche", r.weeks)
                                                        if (r.months + r.weeks == 0 && !r.yearTitle) span("klein") { +"–" }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                p("klein") { +"Sortiert nach Tagessiegen, dann Punkten. 5 Tagessiege = Nieser der Woche, 4 Wochen = Nieser des Monats. "; para("8.2") }
                            }
                        }
                    }
                    div("seitenspalte") {
                        section("tafel") {
                            h2 { +"Kuriositäten $year" }
                            if (curiosities.isEmpty()) p("klein") { +"Noch nichts Kurioses." }
                            else ul("kuriositaeten") {
                                curiosities.forEach { c ->
                                    li { span("klein") { +c.label; c.paragraph?.let { +" "; para(it) } }; strong { +c.value } }
                                }
                            }
                        }
                        section("tafel") {
                            h2 { +"Vorjahre" }
                            if (past.isEmpty()) p("klein") { +"Noch keine Vorjahre." }
                            else ul("vorjahre") {
                                past.forEach { y ->
                                    li {
                                        a("/ruhmeshalle?jahr=${y.year}") { +y.year.toString() }
                                        +": "
                                        if (y.winners.isEmpty()) +"kein Sieger" else {
                                            strong { personLinks(y.winners, " und ") }
                                            +" · "
                                            a("/urkunde/${y.year}") { +"Urkunde" }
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

    get("/amtsblatt") {
        val s = require(app, Stage.PLAYER) ?: return@get
        val issues = app.hall.gazettes(30)
        call.html {
            page(app, "Amtsblatt", s, Tab.BLATT) {
                pageTitle("Amtsblatt", "Erscheint mit jedem Tagesabschluss")
                if (issues.isEmpty()) {
                    section("tafel") { p { +"Die erste Ausgabe erscheint nach dem ersten Tagesabschluss (§7)." } }
                }
                issues.forEach { gazetteArticle(it) }
            }
        }
    }

    get("/urkunde/{jahr}") {
        val s = require(app, Stage.PLAYER) ?: return@get
        val year = call.parameters["jahr"]?.toIntOrNull() ?: return@get call.respond(HttpStatusCode.NotFound)
        val status = app.hall.yearStatus(year)
        if (status.winners.isEmpty()) return@get call.respond(HttpStatusCode.NotFound)
        val issued = status.awardedAt?.atZone(app.zone())
        call.html {
            page(app, "Urkunde $year", s, Tab.RUHM) {
                div("aktionen nicht-drucken") {
                    button(type = ButtonType.button, classes = "knopf haupt") { attributes["data-drucken"] = ""; icon("drucker"); +" Drucken" }
                    a("/urkunde/$year.svg?download=1", classes = "knopf") { icon("laden"); +" SVG herunterladen" }
                    button(type = ButtonType.button, classes = "knopf") {
                        attributes["data-png"] = "/urkunde/$year.svg"
                        attributes["data-dateiname"] = "nieser-des-jahres-$year.png"
                        icon("laden"); +" PNG herunterladen"
                    }
                    a("/ruhmeshalle?jahr=$year", classes = "knopf leise") { +"Zurück" }
                }
                article("urkunde") {
                    p("urkunde-kopf") { +"Offizielle Nieserverwaltung · ${app.group().name}" }
                    img(src = "/urkunde/$year.svg", alt = "Gesundheit: Nieser des Jahres $year", classes = "urkunde-schild")
                    p("urkunde-text") {
                        +"Hiermit wird "
                        strong { +status.winners.joinToString(" und ") { it.name } }
                        +" für das Jahr $year der Titel "
                        strong { +"Nieser des Jahres" }
                        +" verliehen (§8.3)."
                    }
                    div("urkunde-fuss") {
                        div {
                            p { +"Aktenzeichen NJ-$year" }
                            issued?.let { p { +"Ausgestellt am ${LONG_DATE.format(it)}" } }
                            p("klein") { +"Diese Urkunde wurde maschinell erstellt und ist ohne Unterschrift gültig." }
                        }
                        img(src = "/dienstsiegel.svg", alt = "Dienstsiegel", classes = "siegel") { width = "120"; height = "120" }
                    }
                }
            }
        }
    }

    // Das Jahresschild als eigenständiges SVG (eingebettete Schrift), auch zum Herunterladen (SPEC 7).
    get("/urkunde/{datei}.svg") {
        require(app, Stage.PLAYER) ?: return@get
        val year = call.parameters["datei"]?.toIntOrNull() ?: return@get call.respond(HttpStatusCode.NotFound)
        val status = app.hall.yearStatus(year)
        if (status.winners.isEmpty()) return@get call.respond(HttpStatusCode.NotFound)
        val svg = Signs.render("jahr", status.winners.joinToString(" und ") { it.name }, year.toString())!!
        call.response.header("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; font-src data:")
        call.response.header(HttpHeaders.CacheControl, "private, no-cache")
        if (call.request.queryParameters["download"] == "1") {
            call.response.header(
                HttpHeaders.ContentDisposition,
                ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, "nieser-des-jahres-$year.svg").toString(),
            )
        }
        call.respondText(svg, ContentType.Image.SVG)
    }
}

private fun FlowContent.badge(kind: String, title: String, count: Int) {
    span("abzeichen-eintrag") {
        img(src = "/schild/$kind.svg", alt = title) { width = "44"; attributes["title"] = title }
        if (count > 1) span("anzahl") { +"×$count" }
    }
}

private fun FlowContent.gazetteArticle(g: GazetteEntry) {
    article("tafel ausgabe") {
        p("klein") { +"Ausgabe vom ${LONG_DATE.format(g.day)}" }
        h2("schlagzeile") { +g.headline }
        if (g.quiet) {
            p { +"Ruhe im Amt. Keine besonderen Vorkommnisse." }
            return@article
        }
        div("ausgabe-spalten") {
            div {
                h3 { +"Nieser des Tages" }
                if (g.winners.isEmpty()) p("klein") { +"Keiner (niemand über null Punkte)." }
                else p { g.winners.forEachIndexed { i, (u, pts) -> if (i > 0) +", "; personLink(u, strong = true); +" ($pts Punkte)" } }
                p("klein") { +"Gültige Nieser insgesamt: ${g.total}" }
            }
            if (g.top.size > 1) {
                div {
                    h3 { +"Top 3" }
                    ol { g.top.forEach { (u, pts) -> li { personLink(u); +": $pts" } } }
                }
            }
        }
        if (g.verdicts.isNotEmpty()) {
            h3 { +"Urteile" }
            ul {
                g.verdicts.forEach { r ->
                    li {
                        +"${r.caseNo} ${r.kind.title}"
                        r.target?.let { +" ("; personLink(it); +")" }
                        +": "
                        strong { +(if (r.status == Decision.ACCEPTED) "stattgegeben" else "abgelehnt") }
                        +" · "
                        a("/bescheid/${r.id}") { +"Bescheid" }
                    }
                }
            }
        }
        if (g.badges.isNotEmpty()) {
            h3 { +"Neue Abzeichen" }
            ul { g.badges.forEach { (u, b) -> li { personLink(u); +": $b" } } }
        }
        if (g.promotions.isNotEmpty()) {
            h3 { +"Beförderungen" }
            ul { g.promotions.forEach { (u, rank) -> li { personLink(u); +" trägt jetzt den Dienstgrad $rank." } } }
        }
        if (g.jubilees.isNotEmpty()) {
            h3 { +"Dienstjubiläum" }
            ul {
                g.jubilees.forEach { (u, years) ->
                    li { personLink(u); +" ist seit $years ${if (years == 1) "Jahr" else "Jahren"} im Niesdienst. Das Amt gratuliert." }
                }
            }
        }
        if (g.newcomers.isNotEmpty()) p { +"Neuzugang vereidigt: "; personLinks(g.newcomers) }
        if (g.newVersions.isNotEmpty()) p { +"Neue Fassung des Regelwerks: ${g.newVersions.joinToString()}" }
    }
}
