package nieserverwaltung.web

import io.ktor.htmx.html.hx
import io.ktor.server.response.header
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.html.ButtonType
import kotlinx.html.FlowContent
import kotlinx.html.button
import kotlinx.html.details
import kotlinx.html.div
import kotlinx.html.h1
import kotlinx.html.h2
import kotlinx.html.id
import kotlinx.html.img
import kotlinx.html.li
import kotlinx.html.p
import kotlinx.html.section
import kotlinx.html.span
import kotlinx.html.strong
import kotlinx.html.summary
import kotlinx.html.table
import kotlinx.html.tbody
import kotlinx.html.td
import kotlinx.html.th
import kotlinx.html.thead
import kotlinx.html.tr
import kotlinx.html.ul
import nieserverwaltung.App
import nieserverwaltung.UserError
import nieserverwaltung.domain.SneezeStatus
import nieserverwaltung.domain.WitnessKind
import nieserverwaltung.service.ConfirmOutcome
import nieserverwaltung.service.ReportOutcome
import nieserverwaltung.service.SessionInfo
import nieserverwaltung.service.Tile
import nieserverwaltung.service.TodayView
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DAY_DE = DateTimeFormatter.ofPattern("EEEE, d. MMMM yyyy", Locale.GERMAN)
private val TIME = DateTimeFormatter.ofPattern("HH:mm")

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
private suspend fun RoutingContext.action(refresh: Boolean, dialog: (FlowContent.() -> Unit)? = null, toast: (FlowContent.() -> Unit)? = null) {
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

private fun FlowContent.toastBox(error: Boolean = false, autohide: Int = 6000, block: FlowContent.() -> Unit) {
    div(if (error) "toast fehler" else "toast") {
        attributes["role"] = "status"
        attributes["data-autohide"] = autohide.toString()
        block()
    }
}

private suspend fun RoutingContext.errorToast(msg: String?) = action(false) { toastBox(error = true) { +(msg ?: "Fehler") } }

fun Route.todayRoutes(app: App) {
    get("/heute") {
        val s = require(app, Stage.PLAYER) ?: return@get
        val view = app.sneezes.today(s.user)
        call.html {
            page(app, "Heute", s, Tab.HEUTE, sse = true) {
                section("heute") {
                    h1("datum") { +DAY_DE.format(view.day) }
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
                    toastBox(autohide = 10_000) {
                        stamp("VERBUCHT")
                        p {
                            strong { +r.sneezer.name }
                            +(if (r.weight == 2) ": Doppelnieser. " else ": Nieser. ")
                            +SAYINGS.random().replace("{nr}", r.caseNo)
                        }
                        if (r.jokerDowngraded) p("klein") { +"Der Doppelnieser-Joker ist heute schon verbraucht; verbucht als einfacher Nieser (§3.4.1)." }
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

private fun buildJson(m: Map<String, String>): String =
    m.entries.joinToString(",", "{", "}") { (k, v) -> "\"${k.jsonEsc()}\":\"${v.jsonEsc()}\"" }

private fun String.jsonEsc() = replace("\\", "\\\\").replace("\"", "\\\"")

fun FlowContent.todayContent(app: App, s: SessionInfo, view: TodayView) {
    val zone = app.zone()
    if (view.friday13) {
        div("banner katze") { +"🐈‍⬛ Freitag, der 13.: Jeder gültige Nieser zählt heute dreifach. "; para("6.4") }
    }
    if (view.birthdayNames.isNotEmpty()) {
        div("banner torte") { +"🎂 Geburtstag: ${view.birthdayNames.joinToString()}. Jeder gültige Nieser zählt doppelt. "; para("6.4") }
    }
    if (!s.user.workHomeOffice && s.user.workOfficeId == null) {
        div("hinweis fehler") { +"Bitte wählen Sie oben Ihren Arbeitsort." }
    }

    // Unbestätigte Nieser (Fall B, SPEC 5.3)
    val others = view.pending.filter { it.sneezer.id != s.user.id }
    val mine = view.pending.filter { it.sneezer.id == s.user.id }
    if (others.isNotEmpty() || mine.isNotEmpty()) {
        section("offen") {
            h2 { +"Wartet auf Zeugen "; para("3.3") }
            ul("liste") {
                others.forEach { pend ->
                    li("offen-eintrag") {
                        avatar(pend.sneezer, 40)
                        span("text") {
                            strong { +pend.sneezer.name }
                            +(" hat um ${TIME.format(pend.createdAt.atZone(zone))} geniest" + if (pend.weight == 2) " (doppelt)." else ".")
                        }
                        button(type = ButtonType.button, classes = "knopf gesundheit") {
                            attributes.hx {
                                post = "/nieser/${pend.id}/gesundheit"
                                target = "#dialog"
                            }
                            +"Gesundheit!"
                        }
                    }
                }
                mine.forEach { pend ->
                    li("offen-eintrag eigen") {
                        span("text") { +"Ihr Nieser ${pend.caseNo} von ${TIME.format(pend.createdAt.atZone(zone))} wartet auf einen Zeugen." }
                    }
                }
            }
        }
    }

    // Kacheln
    div("kacheln") {
        view.tiles.forEach { tile(it, s) }
    }
    p("bedienhinweis") { +"Tippen = Nieser melden · Lange drücken = Doppelnieser" }

    // Legende mit §-Verweisen
    details("legende") {
        summary { +"Zeichenerklärung" }
        ul {
            li { img(src = "/schild/tag.svg", alt = "", classes = "krone-mini") { width = "36" }; +" Nieser des Tages (letzter abgeschlossener Tag) "; para("8.1") }
            li { span("joker") { +"2×" }; +" Doppelnieser-Joker verfügbar, grau = verbraucht "; para("3.4.1") }
            li { +"🎂 Geburtstag, Nieser zählen doppelt "; para("6.4") }
            li { +"🐈‍⬛ Freitag, der 13., Nieser zählen dreifach "; para("6.4") }
            li { +"⏳ Nieser ohne Zeugen, zählt noch nicht "; para("3.3") }
            li { +"Punkte = gültige Nieser × Faktor, vorläufig bis zum Tagesabschluss "; para("6") ; +" "; para("7") }
        }
    }

    // Protokoll des Tages
    details("protokoll") {
        summary { +"Protokoll heute (${view.protocol.size})" }
        if (view.protocol.isEmpty()) {
            p { +"Ruhe im Amt. Noch keine Vorkommnisse." }
        } else {
            table {
                thead { tr { th { +"Az." }; th { +"Zeit" }; th { +"Wer" }; th { +"Gemeldet" }; th { +"Zeuge" }; th { +"Status" } } }
                tbody {
                    view.protocol.forEach { e ->
                        tr {
                            td { +e.caseNo }
                            td { +TIME.format(e.time.atZone(zone)) }
                            td { +e.sneezer; if (e.weight == 2) +" (2×)" }
                            td { +e.reporter }
                            td { +(e.witness ?: "–"); e.witnessKind?.let { if (it != WitnessKind.SAME_OFFICE) { +" · "; +it.text } } }
                            td {
                                +when {
                                    e.status == SneezeStatus.ACTIVE && e.witness == null -> "unbestätigt"
                                    e.status == SneezeStatus.ACTIVE -> "gültig"
                                    e.status == SneezeStatus.EXPIRED -> "verfallen, ohne Zeugen"
                                    e.status == SneezeStatus.STRUCK -> "gestrichen"
                                    else -> "storniert"
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun FlowContent.tile(t: Tile, s: SessionInfo) {
    val u = t.user
    button(type = ButtonType.button, classes = "kachel" + (if (u.id == s.user.id) " ich" else "") + (if (t.excluded) " gesperrt" else "")) {
        attributes["data-melden"] = "/nieser/${u.id}"
        attributes["data-joker"] = if (t.jokerLeft) "1" else "0"
        attributes["aria-label"] = "Nieser von ${u.name} melden"
        if (t.excluded) attributes["disabled"] = ""
        if (t.crown) img(src = "/schild/tag.svg", alt = "Nieser des Tages", classes = "krone") { width = "56" }
        avatar(u, 64)
        span("name") { +u.name }
        span("ort") { +t.place }
        span("punkte") {
            +t.score.points.toString()
            if (t.score.factor > 1) span("faktor") { +" ×${t.score.factor}" }
        }
        span("symbole") {
            span(if (t.jokerLeft) "joker" else "joker verbraucht") { +"2×" }
            if (t.birthday) span { +"🎂" }
            if (t.score.factor % 3 == 0) span { +"🐈‍⬛" }
            if (t.pending > 0) span { +"⏳" }
            if (t.excluded) span("ausgeschlossen") { +"AUSGESCHLOSSEN" }
        }
    }
}
