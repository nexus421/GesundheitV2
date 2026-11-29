package nieserverwaltung.web

import io.ktor.htmx.html.hx
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.html.ButtonType
import kotlinx.html.FlowContent
import kotlinx.html.FormMethod
import kotlinx.html.InputType
import kotlinx.html.a
import kotlinx.html.button
import kotlinx.html.details
import kotlinx.html.div
import kotlinx.html.form
import kotlinx.html.h2
import kotlinx.html.h3
import kotlinx.html.hiddenInput
import kotlinx.html.id
import kotlinx.html.input
import kotlinx.html.label
import kotlinx.html.li
import kotlinx.html.option
import kotlinx.html.p
import kotlinx.html.section
import kotlinx.html.select
import kotlinx.html.small
import kotlinx.html.span
import kotlinx.html.strong
import kotlinx.html.summary
import kotlinx.html.textArea
import kotlinx.html.ul
import nieserverwaltung.App
import nieserverwaltung.User
import nieserverwaltung.UserError
import nieserverwaltung.domain.Decision
import nieserverwaltung.domain.RequestKind
import nieserverwaltung.domain.SneezeStatus
import nieserverwaltung.service.RequestView
import nieserverwaltung.service.SessionInfo

/** Akten: Anträge stellen, abstimmen, Urteile, Protokoll (SPEC 6, 8). */
fun Route.aktenRoutes(app: App) {
    get("/akten") {
        val s = require(app, Stage.PLAYER) ?: return@get
        val prefillRule = call.request.queryParameters["regel"]?.take(80)
        call.html {
            page(app, "Akten", s, Tab.AKTEN, sse = true) {
                pageTitle("Akten", "Anträge, Abstimmungen, Urteile")
                div("spalten") {
                    div("hauptspalte") {
                        div {
                            id = "akten-offen"
                            attributes.hx {
                                get = "/akten/offen"
                                trigger = "akten-geaendert from:body"
                                swap = "innerHTML"
                            }
                            openSection(app, s)
                        }
                        newRequestSection(app, s, prefillRule)
                        protocolSection(app, s)
                    }
                    div("seitenspalte") {
                        div {
                            id = "akten-urteile"
                            attributes.hx {
                                get = "/akten/urteile"
                                trigger = "akten-geaendert from:body"
                                swap = "innerHTML"
                            }
                            verdictSection(app)
                        }
                    }
                }
            }
        }
    }

    get("/akten/offen") {
        val s = require(app, Stage.PLAYER) ?: return@get
        call.fragment { openSection(app, s) }
    }

    get("/akten/urteile") {
        require(app, Stage.PLAYER) ?: return@get
        call.fragment { verdictSection(app) }
    }

    post("/akten/antrag") {
        val s = require(app, Stage.PLAYER) ?: return@post
        val p = form(s) ?: return@post
        val kind = RequestKind.entries.firstOrNull { it.name == p["art"] }
        var anchor = "neu"
        try {
            if (kind == null) throw UserError("Unbekannte Antragsart.")
            val r = app.requests.create(
                user = s.user,
                kind = kind,
                targetUserId = p["person"]?.toIntOrNull(),
                sneezeId = p["nieser"]?.toIntOrNull(),
                reason = p["begruendung"].orEmpty(),
                exclusionDays = p["tage"]?.toIntOrNull(),
                ruleTitle = p["titel"],
                ruleText = p["text"],
            )
            anchor = "a${r.id}"
            Flash.add(s, "Antrag ${r.caseNo} eingereicht. Die Abstimmung läuft.")
        } catch (e: UserError) {
            Flash.add(s, e.message ?: "Fehler", error = true)
        }
        call.go("/akten#$anchor")
    }

    post("/akten/{id}/stimme") {
        val s = require(app, Stage.PLAYER) ?: return@post
        val p = form(s) ?: return@post
        val id = call.parameters["id"]?.toIntOrNull() ?: return@post call.go("/akten")
        try {
            val r = app.requests.vote(s.user, id, p["ja"] == "1")
            Flash.add(
                s,
                when (r.status) {
                    Decision.ACCEPTED -> "Stimme verbucht. Urteil: STATTGEGEBEN."
                    Decision.REJECTED -> "Stimme verbucht. Urteil: ABGELEHNT."
                    Decision.OPEN -> "Stimme verbucht."
                },
            )
        } catch (e: UserError) {
            Flash.add(s, e.message ?: "Fehler", error = true)
        }
        call.go("/akten#a$id")
    }
}

private fun FlowContent.requestHeadline(r: RequestView) {
    span("klein") { +r.caseNo; +" · "; para(r.kind.paragraph) }
    h3 {
        +r.kind.title
        r.target?.let { +": ${it.name}" }
        r.ruleTitle?.let { +": $it" }
    }
}

private fun FlowContent.requestDetails(app: App, r: RequestView) {
    val zone = app.zone()
    r.sneeze?.let { sn ->
        p("klein") { +("Nieser ${sn.caseNo} von ${sn.sneezer} um ${TIME.format(sn.time.atZone(zone))}" + if (sn.weight == 2) " (Doppelnieser)" else "") }
    }
    r.exclusionDays?.let { p("klein") { +"Beantragter Ausschluss: $it ${if (it == 1) "Tag" else "Tage"} ab ${r.day}" } }
    r.ruleText?.let { t -> p("regeltext") { +t } }
    p { +"„${r.reason}“ " ; span("klein") { +"(${r.createdBy.name})" } }
}

/** Offene Anträge mit Stimmabgabe. Wer noch nicht abgestimmt hat, ist sichtbar (§13.5). */
private fun FlowContent.openSection(app: App, s: SessionInfo) {
    val open = app.requests.open()
    val zone = app.zone()
    section("tafel") {
        h2 { +"Offene Anträge" }
        if (open.isEmpty()) {
            p("klein") { +"Keine offenen Anträge. Die Kanzlei ruht." }
            return@section
        }
        open.forEach { r ->
            div("akte") {
                id = "a${r.id}"
                requestHeadline(r)
                requestDetails(app, r)
                p("klein") {
                    +"Frist: ${DATETIME_DE.format(r.deadline.atZone(zone))} · "
                    +(if (r.kind.unanimous) "einstimmig, alle Stimmberechtigten" else "einfache Mehrheit, mindestens 2 Stimmen")
                }
                ul("stimmen") {
                    r.voters.forEach { v ->
                        li(if (v.id in r.votes) "abgegeben" else "ausstehend") {
                            avatar(v, 24)
                            +" ${v.name} "
                            span("klein") { +(if (v.id in r.votes) "hat abgestimmt" else "ausstehend") }
                        }
                    }
                }
                when {
                    r.canVote(s.user) -> voteForms(s, r)
                    r.target?.id == s.user.id -> p("klein") { +"Sie sind betroffen und stimmen nicht mit (§13.1)." }
                    r.voters.none { it.id == s.user.id } -> p("klein") { +"Sie waren beim Stellen des Antrags noch nicht stimmberechtigt (§13)." }
                    else -> p("klein") { +"Ihre Stimme ist verbucht." }
                }
            }
        }
    }
}

private fun FlowContent.voteForms(s: SessionInfo, r: RequestView) {
    div("aktionen") {
        form(action = "/akten/${r.id}/stimme", method = FormMethod.post) {
            csrf(s)
            hiddenInput(name = "ja") { value = "1" }
            if (r.kind == RequestKind.RULE) {
                // Die Ja-Stimme gilt als Unterschrift unter die neue Fassung (§9): 3 Sekunden halten.
                button(type = ButtonType.button, classes = "knopf haupt schwur") {
                    attributes["data-schwur"] = ""
                    span("ring") {}
                    span("text") { +"Ja, ich unterschreibe (halten)" }
                }
                p("schwur-meldung klein") { attributes["aria-live"] = "polite" }
            } else {
                button(type = ButtonType.submit, classes = "knopf haupt") { icon("ok"); +" Ja" }
            }
        }
        form(action = "/akten/${r.id}/stimme", method = FormMethod.post) {
            csrf(s)
            hiddenInput(name = "ja") { value = "0" }
            button(type = ButtonType.submit, classes = "knopf") { icon("nein"); +" Nein" }
        }
    }
}

/** Urteile, neueste zuerst, mit allen Stimmen (SPEC 6.2). */
private fun FlowContent.verdictSection(app: App) {
    val closed = app.requests.closed(30)
    section("tafel") {
        h2 { +"Urteile" }
        if (closed.isEmpty()) {
            p("klein") { +"Noch keine Urteile." }
            return@section
        }
        closed.forEach { r ->
            div("akte urteil") {
                id = "a${r.id}"
                if (r.status == Decision.ACCEPTED) stamp("STATTGEGEBEN") else stamp("ABGELEHNT", "abgelehnt")
                requestHeadline(r)
                requestDetails(app, r)
                val t = r.tally
                p("klein") {
                    +"Ja ${t.yes} · Nein ${t.no}"
                    val stimmen = r.voters.filter { it.id in r.votes }.joinToString { v -> "${v.name} (${if (r.votes[v.id] == true) "Ja" else "Nein"})" }
                    if (stimmen.isNotEmpty()) +" · $stimmen"
                    if (r.kind == RequestKind.OBJECTION && r.status == Decision.REJECTED) +" · Der Nieser zählt (§13.3)."
                }
                if (r.isClose && r.kind != RequestKind.RULE) {
                    a("/akten?regel=Klarstellung+zu+${r.caseNo}#neu-regel", classes = "mehr") { +"Knappes Urteil. Daraus eine Regel machen?" }
                }
            }
        }
    }
}

private fun FlowContent.reasonField() {
    label("feld") {
        +"Begründung"
        textArea(classes = "kurz") {
            name = "begruendung"
            required = true
            attributes["minlength"] = "3"
            attributes["maxlength"] = "280"
            attributes["rows"] = "2"
        }
        small { +"Höchstens 280 Zeichen." }
    }
}

private fun FlowContent.personSelect(app: App, s: SessionInfo, label: String, includeSelf: Boolean) {
    label("feld") {
        +label
        select {
            name = "person"
            required = true
            option { value = ""; +"Bitte wählen" }
            app.accounts.players().filter { includeSelf || it.id != s.user.id }.sortedBy { it.name.lowercase() }.forEach { u: User ->
                option { value = u.id.toString(); +u.name }
            }
        }
    }
}

/** Neue Anträge (SPEC 6.1). Einspruch steht beim Protokoll. */
private fun FlowContent.newRequestSection(app: App, s: SessionInfo, prefillRule: String?) {
    section("tafel") {
        id = "neu"
        h2 { +"Antrag stellen" }
        p("klein") { +"Anträge zu heute laufen bis 12 Uhr morgen (§13.5). Einspruch gegen einen Nieser: im Protokoll darunter." }
        details("antrag") {
            summary { +"Taschentuch-Status " ; para("4.4") }
            form(action = "/akten/antrag", method = FormMethod.post) {
                csrf(s)
                hiddenInput(name = "art") { value = RequestKind.TISSUE.name }
                personSelect(app, s, "Für wen (auch für sich selbst)", includeSelf = true)
                reasonField()
                button(type = ButtonType.submit, classes = "knopf haupt") { +"Beantragen" }
            }
        }
        details("antrag") {
            summary { +"Anzeige Nies-Sabotage " ; para("5.1") }
            form(action = "/akten/antrag", method = FormMethod.post) {
                csrf(s)
                hiddenInput(name = "art") { value = RequestKind.SABOTAGE.name }
                p("klein") { +"Anzeige erstatten darf nur die geschädigte Person, also Sie. Bei Annahme: Sie +1, die beschuldigte Person −1." }
                personSelect(app, s, "Wer hat Sie am Niesen gehindert?", includeSelf = false)
                reasonField()
                button(type = ButtonType.submit, classes = "knopf haupt") { +"Anzeige erstatten" }
            }
        }
        details("antrag") {
            summary { +"Anzeige Betrug " ; para("5.2") }
            form(action = "/akten/antrag", method = FormMethod.post) {
                csrf(s)
                hiddenInput(name = "art") { value = RequestKind.FRAUD.name }
                p("klein") { +"Braucht die Zustimmung aller Stimmberechtigten (§13.4)." }
                personSelect(app, s, "Beschuldigte Person", includeSelf = false)
                label("feld") {
                    +"Ausschluss (Tage, ab heute)"
                    input(InputType.number, name = "tage") { min = "1"; max = "30"; value = "1"; required = true }
                }
                reasonField()
                button(type = ButtonType.submit, classes = "knopf haupt") { +"Anzeige erstatten" }
            }
        }
        details("antrag") {
            id = "neu-regel"
            if (prefillRule != null) open = true
            summary { +"Neue Regel " ; para("9") ; +" " ; para("11.5") }
            form(action = "/akten/antrag", method = FormMethod.post) {
                csrf(s)
                hiddenInput(name = "art") { value = RequestKind.RULE.name }
                p("klein") {
                    +"Neue Regeln werden als eigener Paragraph ab §14 angehängt und von der App nicht geprüft. "
                    +"Bestehende Paragraphen ändert nur eine neue Hauptfassung. Abstimmung 14 Tage, einstimmig, die Ja-Stimme ist die Unterschrift."
                }
                label("feld") {
                    +"Überschrift"
                    input(InputType.text, name = "titel") { required = true; maxLength = "80"; prefillRule?.let { value = it } }
                }
                label("feld") {
                    +"Regeltext"
                    textArea { name = "text"; required = true; attributes["maxlength"] = "2000"; attributes["rows"] = "5" }
                }
                reasonField()
                button(type = ButtonType.submit, classes = "knopf haupt") { +"Regel beantragen" }
            }
        }
    }
}

/** Protokoll der Nieser von heute, mit Einspruch (§4.3). */
private fun FlowContent.protocolSection(app: App, s: SessionInfo) {
    val view = app.sneezes.today(s.user)
    val zone = app.zone()
    val openObjections = app.requests.open().filter { it.kind == RequestKind.OBJECTION }.mapNotNull { it.sneeze?.id }.toSet()
    section("tafel") {
        id = "protokoll"
        h2 { +"Protokoll heute" }
        if (view.protocol.isEmpty()) {
            p("klein") { +"Ruhe im Amt. Noch keine Vorkommnisse." }
            return@section
        }
        ul("protokoll") {
            view.protocol.forEach { e ->
                li {
                    span("zeit") { +TIME.format(e.time.atZone(zone)) }
                    span("was") {
                        strong { +e.sneezer }
                        if (e.weight == 2) +" (2×)"
                        +" · ${e.caseNo} · gemeldet von ${e.reporter}"
                        e.witness?.let { w -> +(" · Zeuge $w" + (e.witnessKind?.let { k -> " (${k.short})" } ?: "")) }
                    }
                    when {
                        e.status != SneezeStatus.ACTIVE -> span("status aus") { +(if (e.status == SneezeStatus.STRUCK) "gestrichen" else if (e.status == SneezeStatus.EXPIRED) "verfallen" else "storniert") }
                        e.id in openObjections -> span("status offen") { +"Einspruch läuft" }
                        else -> details("einspruch") {
                            summary { +"Einspruch" }
                            form(action = "/akten/antrag", method = FormMethod.post) {
                                csrf(s)
                                hiddenInput(name = "art") { value = RequestKind.OBJECTION.name }
                                hiddenInput(name = "nieser") { value = e.id.toString() }
                                reasonField()
                                button(type = ButtonType.submit, classes = "knopf haupt") { +"Einspruch einlegen" }
                            }
                        }
                    }
                }
            }
        }
    }
}
