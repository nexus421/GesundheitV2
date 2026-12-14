package nieserverwaltung.web

import io.ktor.htmx.html.hx
import io.ktor.server.response.header
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.html.ButtonType
import kotlinx.html.FlowContent
import kotlinx.html.a
import kotlinx.html.aside
import kotlinx.html.button
import kotlinx.html.div
import kotlinx.html.h2
import kotlinx.html.id
import kotlinx.html.img
import kotlinx.html.li
import kotlinx.html.p
import kotlinx.html.section
import kotlinx.html.span
import kotlinx.html.strong
import kotlinx.html.ul
import nieserverwaltung.App
import nieserverwaltung.UserError
import nieserverwaltung.domain.SneezeStatus
import nieserverwaltung.domain.WitnessKind
import nieserverwaltung.service.ConfirmOutcome
import nieserverwaltung.service.ReportOutcome
import nieserverwaltung.service.SessionInfo
import nieserverwaltung.service.SneezeService
import nieserverwaltung.service.Tile
import nieserverwaltung.service.TodayView
import java.time.format.DateTimeFormatter
import java.util.Locale

val DAY_DE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN)
val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
val DATETIME_DE: DateTimeFormatter = DateTimeFormatter.ofPattern("d. MMMM, HH:mm", Locale.GERMAN)

val SAYINGS = listOf(
    "Ihr Nieser wurde unter Aktenzeichen {nr} ordnungsgemäß erfasst.",
    "Gesundheit! Der Vorgang {nr} wird bearbeitet.",
    "Nieser eingegangen ({nr}). Bitte ziehen Sie keine Wartenummer.",
    "Formular N-13 (Niesmeldung) wurde automatisch ausgefüllt: {nr}.",
    "Der Amtsschimmel wiehert anerkennend. Aktenzeichen {nr}.",
    "Vorgang {nr} liegt zur Wiedervorlage bei der Nase.",
    "Ihr Nieser {nr} wurde in dreifacher Ausfertigung abgeheftet.",
)

/** Antwort einer Aktion: Inhalt für #dialog plus optionale Meldung (Toast) per OOB. */
suspend fun RoutingContext.action(refresh: Boolean, dialog: (FlowContent.() -> Unit)? = null, toast: (FlowContent.() -> Unit)? = null) {
    if (refresh) call.response.header("HX-Trigger", "heute-geaendert")
    call.fragment {
        dialog?.invoke(this)
        if (toast != null) {
            div {
                id = "meldung"
                attributes["hx-swap-oob"] = "innerHTML"
                toast()
            }
        }
    }
}

fun FlowContent.toastBox(error: Boolean = false, autohide: Int = 6000, block: FlowContent.() -> Unit) {
    div(if (error) "toast fehler" else "toast") {
        attributes["role"] = if (error) "alert" else "status"
        attributes["data-autohide"] = autohide.toString()
        block()
    }
}

suspend fun RoutingContext.errorToast(msg: String?) = action(false) { toastBox(error = true) { +(msg ?: "Fehler") } }

fun Route.todayRoutes(app: App) {
    get("/heute") {
        val s = require(app, Stage.PLAYER) ?: return@get
        val view = app.sneezes.today(s.user)
        call.html {
            page(app, "Heute", s, Tab.HEUTE, sse = true) {
                div {
                    id = "heute"
                    attributes.hx {
                        get = "/heute/inhalt"
                        trigger = "heute-geaendert from:body"
                        swap = "innerHTML"
                    }
                    todayContent(app, s, view)
                }
            }
        }
    }

    get("/heute/inhalt") {
        val s = require(app, Stage.PLAYER) ?: return@get
        call.fragment { todayContent(app, s, app.sneezes.today(s.user)) }
    }

    post("/nieser/{id}") {
        val s = require(app, Stage.PLAYER) ?: return@post
        val p = form(s) ?: return@post
        val sneezerId = call.parameters["id"]?.toIntOrNull() ?: return@post errorToast("Unbekannte Person.")
        val weight = if (p["gewicht"] == "2") 2 else 1
        val kind = p["art"]?.let { a -> WitnessKind.entries.firstOrNull { it.name == a } }
        try {
            when (val r = app.sneezes.report(s.user, sneezerId, weight, kind)) {
                is ReportOutcome.NeedsChoice -> action(false, dialog = {
                    witnessDialog(
                        title = "Nieser von ${r.sneezer.name}" + if (r.weight == 2) " (Doppelnieser)" else "",
                        question = "Wie haben Sie den Nieser bezeugt?",
                        url = "/nieser/${r.sneezer.id}",
                        extra = mapOf("gewicht" to r.weight.toString()),
                        options = r.options,
                    )
                })
                is ReportOutcome.Booked -> action(true, toast = {
                    toastBox(autohide = SneezeService.UNDO_SHOWN.toMillis().toInt()) {
                        stamp("VERBUCHT")
                        p("toast-name") {
                            +(if (r.weight == 2) "Doppelnieser von " else "Nieser von ")
                            strong { +r.sneezer.name }
                        }
                        p { +SAYINGS.random().replace("{nr}", r.caseNo) }
                        if (r.weight == 2) p("klein") { +"Zählt als ein Nieser und gibt einen Stempel, sobald er bezeugt ist (§3.4.1)." }
                        if (r.unconfirmed) p("klein") { +"Wartet auf einen Zeugen (§3.3). Ohne Zeugen verfällt er um Mitternacht." }
                        button(type = ButtonType.button, classes = "knopf leise") {
                            attributes.hx {
                                post = "/nieser/${r.sneezeId}/rueckgaengig"
                                target = "#dialog"
                            }
                            +"Rückgängig"
                        }
                    }
                })
            }
        } catch (e: UserError) {
            errorToast(e.message)
        }
    }

    post("/nieser/{id}/rueckgaengig") {
        val s = require(app, Stage.PLAYER) ?: return@post
        form(s) ?: return@post
        val id = call.parameters["id"]?.toIntOrNull() ?: return@post errorToast("Unbekannter Vorgang.")
        try {
            app.sneezes.undo(s.user, id)
            action(true, toast = { toastBox { stamp("STORNIERT"); p { +"Der Vorgang wurde ersatzlos gestrichen." } } })
        } catch (e: UserError) {
            errorToast(e.message)
        }
    }

    post("/nieser/{id}/zurueckziehen") {
        val s = require(app, Stage.PLAYER) ?: return@post
        form(s) ?: return@post
        val id = call.parameters["id"]?.toIntOrNull() ?: return@post errorToast("Unbekannter Vorgang.")
        try {
            val nr = app.sneezes.withdraw(s.user, id)
            action(true, toast = { toastBox { stamp("ZURÜCKGEZOGEN"); p { +"Vorgang $nr wurde zurückgezogen und zählt nicht. Er bleibt im Protokoll vermerkt." } } })
        } catch (e: UserError) {
            errorToast(e.message)
        }
    }

    post("/nieser/{id}/gesundheit") {
        val s = require(app, Stage.PLAYER) ?: return@post
        val p = form(s) ?: return@post
        val id = call.parameters["id"]?.toIntOrNull() ?: return@post errorToast("Unbekannter Vorgang.")
        val kind = p["art"]?.let { a -> WitnessKind.entries.firstOrNull { it.name == a } }
        try {
            when (val r = app.sneezes.confirm(s.user, id, kind)) {
                is ConfirmOutcome.NeedsChoice -> action(false, dialog = {
                    witnessDialog("Gesundheit, ${r.sneezer.name}!", "Wie haben Sie den Nieser bezeugt?", "/nieser/${r.sneezeId}/gesundheit", emptyMap(), r.options)
                })
                is ConfirmOutcome.Done -> action(true, toast = {
                    toastBox { stamp("BEZEUGT"); p { +"Gesundheit, ${r.sneezer.name}! Vorgang ${r.caseNo} ist bestätigt." } }
                })
            }
        } catch (e: UserError) {
            errorToast(e.message)
        }
    }

    post("/stempelkarte/einloesen") {
        val s = require(app, Stage.PLAYER) ?: return@post
        form(s) ?: return@post
        try {
            app.sneezes.redeem(s.user)
            action(true, toast = { toastBox { stamp("EINGELÖST"); p { +"Stempelkarte eingelöst. Ein zusätzlicher Nieser für heute (§3.4.2)." } } })
        } catch (e: UserError) {
            errorToast(e.message)
        }
    }

    post("/arbeitsort") {
        val s = require(app, Stage.PLAYER) ?: return@post
        val p = form(s) ?: return@post
        val wp = parseWorkplace(p["arbeitsort"]) ?: return@post errorToast("Bitte einen Arbeitsort wählen.")
        try {
            app.accounts.setWorkplace(s.user, wp.first, wp.second)
            val label = app.places.list().workplaceLabel(wp.first, wp.second)
            action(true, toast = { toastBox { +"Arbeitsort: $label" } })
        } catch (e: UserError) {
            errorToast(e.message)
        }
    }
}

private fun FlowContent.witnessDialog(title: String, question: String, url: String, extra: Map<String, String>, options: List<WitnessKind>) {
    div("dialog-hintergrund") {
        attributes["data-schliessen"] = ""
        div("dialog") {
            attributes["role"] = "dialog"
            attributes["aria-modal"] = "true"
            attributes["aria-label"] = title
            h2 { +title }
            p { +question; +" "; para("3.3"); +" "; para("12") }
            div("auswahl") {
                options.forEach { k ->
                    button(type = ButtonType.button, classes = "knopf haupt") {
                        attributes.hx {
                            post = url
                            target = "#dialog"
                            vals = buildJson(extra + ("art" to k.name))
                        }
                        +k.text
                    }
                }
            }
            closeButton("Abbrechen")
        }
    }
}

fun buildJson(m: Map<String, String>): String =
    m.entries.joinToString(",", "{", "}") { (k, v) -> "\"${k.jsonEsc()}\":\"${v.jsonEsc()}\"" }

private fun String.jsonEsc() = replace("\\", "\\\\").replace("\"", "\\\"")

fun FlowContent.todayContent(app: App, s: SessionInfo, view: TodayView) {
    val zone = app.zone()
    val yesterday = view.day.minusDays(1)
    val openRequests = app.requests.open().filter { it.day == null || it.day == view.day || it.day == yesterday }
    val max = view.tiles.maxOfOrNull { it.score.points } ?: 0

    div("heute-kopf") {
        pageTitle("Heute", "${DAY_DE.format(view.day)} · vorläufig")
        div("pillen") {
            if (view.friday13) span("pille") { span("faktor") { +"×3" }; +" Freitag, der 13. "; para("6.4") }
            if (view.birthdayNames.isNotEmpty()) span("pille") { span("faktor") { +"×2" }; +" Geburtstag: ${view.birthdayNames.joinToString()} "; para("6.4") }
        }
    }
    if (!s.user.workHomeOffice && s.user.workOfficeId == null) {
        div("hinweis fehler") { +"Bitte wählen Sie oben Ihren Arbeitsort." }
    }

    div("spalten") {
        section("hauptspalte") {
            attributes["aria-label"] = "Mitstreiter"
            // Unbestätigte Nieser (Fall B, SPEC 5.3)
            view.pending.filter { it.sneezer.id != s.user.id }.forEach { pend ->
                div("wartet") {
                    avatar(pend.sneezer, 48)
                    div("wartet-text") {
                        span("gross") { +("${pend.sneezer.name} hat geniest" + if (pend.weight == 2) " (doppelt)" else "") }
                        span("klein") { +"${TIME.format(pend.createdAt.atZone(zone))} · ${pend.caseNo} · ${pend.place} · wartet auf einen Zeugen " ; para("3.3") }
                    }
                    button(type = ButtonType.button, classes = "knopf haupt gross") {
                        attributes.hx {
                            post = "/nieser/${pend.id}/gesundheit"
                            target = "#dialog"
                        }
                        +"Gesundheit!"
                    }
                }
            }
            view.pending.filter { it.sneezer.id == s.user.id }.forEach { pend ->
                div("wartet eigen") {
                    icon("uhr")
                    span("wartet-text") { +"Ihr Nieser ${pend.caseNo} von ${TIME.format(pend.createdAt.atZone(zone))} (${pend.place}) wartet auf einen Zeugen." }
                    button(type = ButtonType.button, classes = "knopf leise") {
                        attributes["hx-confirm"] = "Nieser ${pend.caseNo} zurückziehen? Er zählt dann nicht und bleibt als zurückgezogen im Protokoll."
                        attributes.hx {
                            post = "/nieser/${pend.id}/zurueckziehen"
                            target = "#dialog"
                        }
                        +"Zurückziehen"
                    }
                }
            }
            // Offene Abstimmungen
            if (openRequests.isNotEmpty()) {
                div("abstimmungen") {
                    openRequests.forEach { r ->
                        a("/akten#a${r.id}", classes = if (r.canVote(s.user)) "abstimmung offen-fuer-mich" else "abstimmung") {
                            span("klein") { +r.caseNo }
                            span("gross") { +shortTitle(r) }
                            span("klein") {
                                +((if (r.canVote(s.user)) "Ihre Stimme fehlt · " else "") +
                                    "${r.tally.cast} von ${r.voters.size} abgestimmt · ${remaining(app, r.deadline)}")
                            }
                        }
                    }
                }
            }

            div("schilder") {
                view.tiles.forEach { tile(it, s, leader = max > 0 && it.score.points == max) }
            }
            p("bedienhinweis") { +"Tippen = Nieser · Halten = Doppelnieser" }
            view.tiles.firstOrNull { it.user.id == s.user.id }?.let { stampCardBox(app, it) }
            p("bedienhinweis klein") { a("/akten#neu") { +"Antrag stellen (Einspruch, Taschentuch, Anzeige)" } }
        }

        aside("seitenspalte") {
            attributes["aria-label"] = "Seitenleiste"
            val crowned = view.tiles.filter { it.crown }
            if (view.crownDay != null) {
                section("tafel") {
                    h2 { +(if (view.crownDay == yesterday) "Gestern" else "Zuletzt") }
                    if (crowned.isEmpty()) {
                        p("klein") { +"Kein Nieser des Tages. Ruhe im Amt." }
                    } else {
                        div("gestern") {
                            img(src = "/schild/tag.svg", alt = "Nieser des Tages", classes = "schild-klein") { width = "120" }
                            div {
                                crowned.forEach { strong("gross") { personLink(it.user) }; +" " }
                                p("klein") { +"Nieser des Tages ${if (view.crownDay == yesterday) "von gestern" else "vom " + view.crownDay}" ; +" "; para("8.1") }
                            }
                        }
                    }
                }
            }
            section("tafel") {
                h2 { +"Protokoll heute" }
                if (view.protocol.isEmpty()) {
                    p("klein") { +"Ruhe im Amt. Noch keine Vorkommnisse." }
                } else {
                    ul("protokoll") {
                        view.protocol.take(8).forEach { e ->
                            li {
                                span("zeit") { +TIME.format(e.time.atZone(zone)) }
                                span("was") {
                                    personLink(e.sneezerUser, strong = true)
                                    if (e.weight == 2) +" (2×)"
                                    +when {
                                        e.witness == null -> ", gemeldet von ${e.reporter}"
                                        e.witnessKind == WitnessKind.SAME_OFFICE -> ", Zeuge ${e.witness} im Büro"
                                        else -> ", Zeuge ${e.witness} (${e.witnessKind?.short})"
                                    }
                                }
                                val (label, css) = when {
                                    e.status == SneezeStatus.ACTIVE && e.witness == null -> "offen" to "status offen"
                                    e.status == SneezeStatus.ACTIVE -> "gültig" to "status gueltig"
                                    else -> e.status.label to "status aus"
                                }
                                span(css) { +label }
                            }
                        }
                    }
                    a("/akten#protokoll", classes = "mehr") { +"Alle Akten ansehen" }
                }
            }
        }
    }
}

private fun FlowContent.tile(t: Tile, s: SessionInfo, leader: Boolean) {
    val u = t.user
    val css = buildString {
        append("schild")
        if (leader) append(" fuehrt")
        if (u.id == s.user.id) append(" ich")
        if (t.excluded) append(" gesperrt")
    }
    button(type = ButtonType.button, classes = css) {
        attributes["data-melden"] = "/nieser/${u.id}"
        attributes["aria-label"] = "Nieser von ${u.name} melden, ${t.rank}, ${t.score.points} Punkte"
        if (t.excluded) attributes["disabled"] = ""
        if (t.crown) img(src = "/schild/tag.svg", alt = "Nieser des Tages", classes = "krone") { width = "64" }
        span("schild-kopf") {
            avatar(u, if (leader) 56 else 44)
            span("name-block") {
                span("name") { +u.name }
                span("dienstgrad") { +t.rank }
            }
            if (leader) span("punkte") { +t.score.points.toString(); if (t.score.factor > 1) span("faktor") { +" ×${t.score.factor}" } }
        }
        span("balken") {}
        span("schild-fuss") {
            if (leader) {
                span("fuehrt-text") { +"führt heute" }
            } else {
                span("punkte") { +t.score.points.toString(); if (t.score.factor > 1) span("faktor") { +" ×${t.score.factor}" } }
            }
            span("meta") {
                +(if (u.id == s.user.id) "Sie · " else "")
                +t.place
                +" · "
                span("kartenstand") { +"Karte ${t.card.progress}/${t.card.size}" }
                if (t.redeemedToday > 0) span("kartenstand eingeloest") { +(" +${t.redeemedToday} " + if (t.redeemedToday == 1) "Karte" else "Karten") }
                if (t.birthday) { +" "; icon("torte") }
                if (t.score.factor % 3 == 0) { +" "; icon("katze") }
                if (t.pending > 0) { +" "; icon("uhr") }
            }
            if (t.excluded) span("ausgeschlossen") { +"AUSGESCHLOSSEN §5.2" }
        }
    }
}

/** Eigene Stempelkarte mit Knopf zum Einlösen (§3.4). */
private fun FlowContent.stampCardBox(app: App, t: Tile) {
    val c = t.card
    section("stempelkarte") {
        attributes["aria-label"] = "Ihre Stempelkarte"
        div("stempelfelder") {
            repeat(c.size) { i -> span(if (i < c.progress) "stempelfeld voll" else "stempelfeld") {} }
        }
        div("stempelkarte-text") {
            strong { +"Ihre Stempelkarte: ${c.progress} von ${c.size}" }
            span("klein") {
                +(when (c.available) { 0 -> "Keine volle Karte"; 1 -> "1 volle Karte"; else -> "${c.available} volle Karten" })
                +" · verfällt am Jahresende "
                para("3.4")
            }
        }
        if (c.available > 0) {
            button(type = ButtonType.button, classes = "knopf haupt") {
                attributes["hx-confirm"] = "Eine volle Stempelkarte für einen zusätzlichen Nieser heute einlösen?"
                attributes.hx {
                    post = "/stempelkarte/einloesen"
                    target = "#dialog"
                }
                +"Karte einlösen"
            }
        }
    }
}
