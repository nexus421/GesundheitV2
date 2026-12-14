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
import kotlinx.html.article
import kotlinx.html.button
import kotlinx.html.details
import kotlinx.html.div
import kotlinx.html.form
import kotlinx.html.h1
import kotlinx.html.h2
import kotlinx.html.img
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
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond

/** Akten: Anträge stellen, abstimmen, Urteile, Protokoll (SPEC 6, 8). */
fun Route.aktenRoutes(app: App) {
    get("/akten") {
        val s = require(app, Stage.PLAYER) ?: return@get
        val q = call.request.queryParameters
        val prefillRule = q["regel"]?.take(80)
        // Welches Antragsformular aufgeklappt ankommt (Links von Heute, Regelwerk und Urteilen).
        val open = q["neu"]?.takeIf { it in FORM_IDS.values } ?: prefillRule?.let { "regel" }
        val values = prefillRule?.let { io.ktor.http.parametersOf("titel", it) }
        call.html { aktenPage(app, s, FormState(open, null, values)) }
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
            Flash.add(s, "Antrag ${r.caseNo} eingereicht. Die Abstimmung läuft.")
            call.go("/akten#a${r.id}")
        } catch (e: UserError) {
            // Fehler direkt am Formular zeigen, Eingaben behalten (bis zu 2000 Zeichen Regeltext).
            val open = if (kind == RequestKind.OBJECTION) "einspruch-${p["nieser"]}" else FORM_IDS[kind]
            call.html { aktenPage(app, s, FormState(open, e.message ?: "Fehler", p)) }
        }
    }

    get("/bescheid/{id}") {
        val s = require(app, Stage.PLAYER) ?: return@get
        val r = call.parameters["id"]?.toIntOrNull()?.let { app.requests.byId(it) }
            ?.takeIf { it.status != Decision.OPEN } ?: return@get call.respond(HttpStatusCode.NotFound)
        call.html { noticePage(app, s, r) }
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

/** Kennung des aufgeklappten Formulars je Antragsart (Anker `#neu-…`). */
private val FORM_IDS = mapOf(
    RequestKind.TISSUE to "taschentuch",
    RequestKind.SABOTAGE to "sabotage",
    RequestKind.FRAUD to "betrug",
    RequestKind.RULE to "regel",
)

/** Zustand der Antragsformulare: welches offen ist, Fehlermeldung, bisherige Eingaben. */
private data class FormState(val open: String?, val error: String?, val values: io.ktor.http.Parameters?) {
    fun value(name: String): String? = values?.get(name)
}

private fun kotlinx.html.HTML.aktenPage(app: App, s: SessionInfo, state: FormState) =
    page(app, "Akten", s, Tab.AKTEN, sse = true) {
        div("titel-zeile") {
            pageTitle("Akten")
            a("#neu", classes = "knopf haupt") { icon("plus"); +" Antrag stellen" }
        }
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
                newRequestSection(app, s, state)
                protocolSection(app, s, state)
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

private fun FlowContent.formError(state: FormState, formId: String) {
    if (state.open == formId && state.error != null) {
        div("hinweis fehler") {
            attributes["role"] = "alert"
            +state.error
        }
    }
}

/** Kurzer Titel eines Antrags, z. B. „Einspruch: Nieser von Kim“ oder „Neue Regel: Kaffeeküche“. */
fun shortTitle(r: RequestView): String = when (r.kind) {
    RequestKind.OBJECTION -> "Einspruch: Nieser von ${r.target?.name ?: "?"}"
    RequestKind.TISSUE -> "Taschentuch: ${r.target?.name ?: "?"}"
    RequestKind.SABOTAGE -> "Sabotage-Anzeige: ${r.target?.name ?: "?"}"
    RequestKind.FRAUD -> "Betrugs-Anzeige: ${r.target?.name ?: "?"}"
    RequestKind.RULE -> "Neue Regel: ${r.ruleTitle ?: "?"}"
}

/** Restzeit als kurzes Etikett: „noch 40 Min“, „bis heute 17:00“, „bis morgen 12:00“, „noch 14 Tage“. */
fun remaining(app: App, deadline: java.time.Instant): String {
    val now = app.clock.instant()
    val zone = app.zone()
    val minutes = java.time.Duration.between(now, deadline).toMinutes()
    if (minutes < 0) return "Frist abgelaufen"
    if (minutes < 60) return "noch $minutes Min"
    val today = java.time.LocalDate.ofInstant(now, zone)
    val day = java.time.LocalDate.ofInstant(deadline, zone)
    val time = TIME.format(deadline.atZone(zone))
    return when (day) {
        today -> "bis heute $time"
        today.plusDays(1) -> "bis morgen $time"
        else -> "noch ${java.time.temporal.ChronoUnit.DAYS.between(today, day)} Tage"
    }
}

private fun FlowContent.requestMeta(r: RequestView) {
    span("akte-meta") {
        +"${r.caseNo} · "
        para(r.kind.paragraph)
        +(if (r.kind.unanimous) " · einstimmig" else " · Mehrheit")
        +" · von ${r.createdBy.name}"
    }
}

/** Inhalt des Antrags (Nieser, Regeltext, Ausschluss) und die Begründung. */
private fun FlowContent.requestContent(app: App, r: RequestView) {
    val zone = app.zone()
    r.sneeze?.let { sn ->
        p("akte-inhalt") { +("Nieser ${sn.caseNo} von ${sn.sneezer} um ${TIME.format(sn.time.atZone(zone))}" + if (sn.weight == 2) " (Doppelnieser)" else "") }
    }
    r.exclusionDays?.let { p("akte-inhalt") { +"Beantragter Ausschluss: $it ${if (it == 1) "Tag" else "Tage"} ab ${r.day}" } }
    r.ruleText?.let { t -> p("akte-inhalt regeltext") { +t } }
    p("begruendung") { +"„${r.reason}“" }
}

/** Fortschritt der Abstimmung: Mini-Avatare und „x von n abgestimmt“, wer fehlt, steht dabei (§13.5). */
private fun FlowContent.voteProgress(r: RequestView, s: SessionInfo) {
    div("fortschritt") {
        div("avatar-stapel") {
            attributes["aria-hidden"] = "true"
            r.voters.sortedBy { if (it.id in r.votes) 0 else 1 }.forEach { v ->
                span(if (v.id in r.votes) "stapel-person abgestimmt" else "stapel-person") {
                    attributes["title"] = v.name + if (v.id in r.votes) ": hat abgestimmt" else ": ausstehend"
                    avatar(v, 28)
                }
            }
        }
        span {
            strong { +"${r.tally.cast} von ${r.voters.size}" }
            +" abgestimmt"
            val missing = r.pending.map { if (it.id == s.user.id) "Sie" else it.name }
            if (r.status == Decision.OPEN && missing.isNotEmpty()) span("klein") { +" · fehlt noch: ${missing.joinToString()}" }
        }
    }
}

private fun myStatus(r: RequestView, s: SessionInfo) = when {
    r.target?.id == s.user.id -> "Sie sind betroffen und stimmen nicht mit (§13.1)"
    r.voters.none { it.id == s.user.id } -> "Sie waren beim Stellen noch nicht stimmberechtigt"
    else -> "Ihre Stimme ist verbucht"
}

/**
 * Offene Anträge, getrennt nach Handlungsbedarf: oben als volle Karte, wo die eigene Stimme fehlt,
 * darunter als aufklappbare Zeile alles, was ohne einen selbst weiterläuft.
 */
private fun FlowContent.openSection(app: App, s: SessionInfo) {
    val open = app.requests.open()
    val mine = open.filter { it.canVote(s.user) }
    val rest = open.filterNot { it.canVote(s.user) }
    section("akten-gruppe") {
        h2("gruppe-titel") {
            +"Wartet auf Ihre Stimme"
            if (mine.isNotEmpty()) span("zaehler-pille") { +mine.size.toString() }
        }
        if (mine.isEmpty()) p("klein") { +(if (open.isEmpty()) "Keine offenen Anträge. Die Kanzlei ruht." else "Nichts zu tun. Ihre Stimmen sind abgegeben.") }
        mine.forEach { r ->
            article("akte-karte") {
                id = "a${r.id}"
                div("akte-kopf") {
                    div {
                        h3 { +shortTitle(r) }
                        requestMeta(r)
                    }
                    span("frist-pille") { +remaining(app, r.deadline) }
                }
                requestContent(app, r)
                voteProgress(r, s)
                voteForms(s, r)
            }
        }
    }
    if (rest.isNotEmpty()) {
        section("akten-gruppe") {
            h2("gruppe-titel leise") { +"Läuft noch" }
            rest.forEach { r ->
                details("akte-zeile") {
                    id = "a${r.id}"
                    summary {
                        span("zeile-text") {
                            strong { +shortTitle(r) }
                            span("klein") { +"${r.tally.cast} von ${r.voters.size} abgestimmt · ${myStatus(r, s)}" }
                        }
                        span("frist-text") { +remaining(app, r.deadline) }
                    }
                    div("zeile-inhalt") {
                        requestMeta(r)
                        requestContent(app, r)
                        voteProgress(r, s)
                    }
                }
            }
        }
    }
}

private fun FlowContent.voteForms(s: SessionInfo, r: RequestView) {
    div("aktionen abstimmen") {
        form(action = "/akten/${r.id}/stimme", method = FormMethod.post) {
            csrf(s)
            hiddenInput(name = "ja") { value = "1" }
            if (r.kind == RequestKind.RULE) {
                // Die Ja-Stimme gilt als Unterschrift unter die neue Fassung (§9): 3 Sekunden halten.
                button(type = ButtonType.button, classes = "knopf haupt schwur") {
                    attributes["data-schwur"] = ""
                    span("ring") {}
                    span("text") { +"Ja, unterschreiben (halten)" }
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

/** Urteile, neueste zuerst, als kompakte Zeilen. Aufgeklappt mit allen Stimmen (SPEC 6.2). */
private fun FlowContent.verdictSection(app: App) {
    val closed = app.requests.closed(30)
    section("tafel urteile") {
        h2 { +"Urteile" }
        if (closed.isEmpty()) {
            p("klein") { +"Noch keine Urteile." }
            return@section
        }
        closed.forEach { r ->
            details("urteil-zeile") {
                id = "a${r.id}"
                val t = r.tally
                summary {
                    span("zeile-text") {
                        strong { +shortTitle(r) }
                        span("klein") { +"Ja ${t.yes} · Nein ${t.no}" }
                    }
                    if (r.status == Decision.ACCEPTED) stamp("STATTGEGEBEN", "klein") else stamp("ABGELEHNT", "klein abgelehnt")
                }
                div("zeile-inhalt") {
                    requestMeta(r)
                    requestContent(app, r)
                    p("klein") {
                        val stimmen = r.voters.filter { it.id in r.votes }.joinToString { v -> "${v.name} (${if (r.votes[v.id] == true) "Ja" else "Nein"})" }
                        +(if (stimmen.isNotEmpty()) stimmen else "Keine Stimmen")
                        if (r.kind == RequestKind.OBJECTION && r.status == Decision.REJECTED) +" · Der Nieser zählt (§13.3)."
                    }
                    a("/bescheid/${r.id}", classes = "mehr") { icon("akten"); +" Bescheid ansehen" }
                    if (r.isClose && r.kind != RequestKind.RULE) {
                        a("/akten?neu=regel&regel=Klarstellung+zu+${r.caseNo}#neu-regel", classes = "mehr") { +"Knappes Urteil. Daraus eine Regel machen?" }
                    }
                }
            }
        }
    }
}

private fun FlowContent.reasonField(value: String? = null) {
    label("feld") {
        +"Begründung"
        textArea(classes = "kurz") {
            name = "begruendung"
            required = true
            attributes["minlength"] = "3"
            attributes["maxlength"] = "280"
            attributes["rows"] = "2"
            value?.let { +it }
        }
        small { +"Höchstens 280 Zeichen." }
    }
}

private fun FlowContent.personSelect(app: App, s: SessionInfo, label: String, includeSelf: Boolean, selectedId: String? = null) {
    label("feld") {
        +label
        select {
            name = "person"
            required = true
            option { value = ""; +"Bitte wählen" }
            app.accounts.players().filter { includeSelf || it.id != s.user.id }.sortedBy { it.name.lowercase() }.forEach { u: User ->
                option { value = u.id.toString(); selected = u.id.toString() == selectedId; +u.name }
            }
        }
    }
}

/** Neue Anträge (SPEC 6.1). Einspruch steht beim Protokoll. */
private fun FlowContent.newRequestSection(app: App, s: SessionInfo, state: FormState) {
    details("tafel antraege") {
        id = "neu"
        if (state.open != null && !state.open.startsWith("einspruch-")) open = true
        summary { h2 { +"Antrag stellen" } }
        p("klein") { +"Anträge zu heute laufen bis 12 Uhr morgen (§13.5). Einspruch gegen einen Nieser: im Protokoll darunter." }
        details("antrag") {
            id = "neu-taschentuch"
            if (state.open == "taschentuch") open = true
            summary { +"Taschentuch-Status " ; para("4.4") }
            form(action = "/akten/antrag", method = FormMethod.post) {
                csrf(s)
                hiddenInput(name = "art") { value = RequestKind.TISSUE.name }
                formError(state, "taschentuch")
                val mine = state.open == "taschentuch"
                personSelect(app, s, "Für wen (auch für sich selbst)", includeSelf = true, selectedId = if (mine) state.value("person") else null)
                reasonField(if (mine) state.value("begruendung") else null)
                button(type = ButtonType.submit, classes = "knopf haupt") { +"Beantragen" }
            }
        }
        details("antrag") {
            id = "neu-sabotage"
            if (state.open == "sabotage") open = true
            summary { +"Anzeige Nies-Sabotage " ; para("5.1") }
            form(action = "/akten/antrag", method = FormMethod.post) {
                csrf(s)
                hiddenInput(name = "art") { value = RequestKind.SABOTAGE.name }
                p("klein") { +"Anzeige erstatten darf nur die geschädigte Person, also Sie. Bei Annahme: Sie +1, die beschuldigte Person −1." }
                formError(state, "sabotage")
                val mine = state.open == "sabotage"
                personSelect(app, s, "Wer hat Sie am Niesen gehindert?", includeSelf = false, selectedId = if (mine) state.value("person") else null)
                reasonField(if (mine) state.value("begruendung") else null)
                button(type = ButtonType.submit, classes = "knopf haupt") { +"Anzeige erstatten" }
            }
        }
        details("antrag") {
            id = "neu-betrug"
            if (state.open == "betrug") open = true
            summary { +"Anzeige Betrug " ; para("5.2") }
            form(action = "/akten/antrag", method = FormMethod.post) {
                csrf(s)
                hiddenInput(name = "art") { value = RequestKind.FRAUD.name }
                p("klein") { +"Braucht die Zustimmung aller Stimmberechtigten (§13.4)." }
                formError(state, "betrug")
                val mine = state.open == "betrug"
                personSelect(app, s, "Beschuldigte Person", includeSelf = false, selectedId = if (mine) state.value("person") else null)
                label("feld") {
                    +"Ausschluss (Tage, ab heute)"
                    input(InputType.number, name = "tage") {
                        min = "1"; max = "30"; required = true
                        value = (if (mine) state.value("tage") else null) ?: "1"
                    }
                }
                reasonField(if (mine) state.value("begruendung") else null)
                button(type = ButtonType.submit, classes = "knopf haupt") { +"Anzeige erstatten" }
            }
        }
        details("antrag") {
            id = "neu-regel"
            if (state.open == "regel") open = true
            summary { +"Neue Regel " ; para("9") ; +" " ; para("11.5") }
            form(action = "/akten/antrag", method = FormMethod.post) {
                csrf(s)
                hiddenInput(name = "art") { value = RequestKind.RULE.name }
                p("klein") {
                    +"Neue Regeln werden als eigener Paragraph ab §14 angehängt und von der App nicht geprüft. "
                    +"Bestehende Paragraphen ändert nur eine neue Hauptfassung. Abstimmung 14 Tage, einstimmig, die Ja-Stimme ist die Unterschrift."
                }
                formError(state, "regel")
                val mine = state.open == "regel"
                label("feld") {
                    +"Überschrift"
                    input(InputType.text, name = "titel") {
                        required = true; minLength = "3"; maxLength = "80"
                        if (mine) state.value("titel")?.let { value = it }
                    }
                }
                label("feld") {
                    +"Regeltext"
                    textArea {
                        name = "text"; required = true
                        attributes["minlength"] = "10"; attributes["maxlength"] = "2000"; attributes["rows"] = "5"
                        if (mine) state.value("text")?.let { +it }
                    }
                    small { +"10 bis 2000 Zeichen. §1 und §9 bleiben unantastbar." }
                }
                reasonField(if (mine) state.value("begruendung") else null)
                button(type = ButtonType.submit, classes = "knopf haupt") { +"Regel beantragen" }
            }
        }
    }
}

/** Protokoll der Nieser von heute, mit Einspruch (§4.3). */
private fun FlowContent.protocolSection(app: App, s: SessionInfo, state: FormState) {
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
                        personLink(e.sneezerUser, strong = true)
                        if (e.weight == 2) +" (2×)"
                        +" · ${e.caseNo} · gemeldet von ${e.reporter}"
                        e.witness?.let { w -> +(" · Zeuge $w" + (e.witnessKind?.let { k -> " (${k.short})" } ?: "")) }
                    }
                    when {
                        e.status != SneezeStatus.ACTIVE -> span("status aus") { +e.status.label }
                        e.id in openObjections -> span("status offen") { +"Einspruch läuft" }
                        else -> details("einspruch") {
                            val formId = "einspruch-${e.id}"
                            id = formId
                            if (state.open == formId) open = true
                            summary { +"Einspruch" }
                            form(action = "/akten/antrag", method = FormMethod.post) {
                                csrf(s)
                                hiddenInput(name = "art") { value = RequestKind.OBJECTION.name }
                                hiddenInput(name = "nieser") { value = e.id.toString() }
                                formError(state, formId)
                                reasonField(if (state.open == formId) state.value("begruendung") else null)
                                button(type = ButtonType.submit, classes = "knopf haupt") { +"Einspruch einlegen" }
                            }
                        }
                    }
                }
            }
        }
    }
}

private val NOTICE_DATE: java.time.format.DateTimeFormatter = java.time.format.DateTimeFormatter.ofPattern("d. MMMM yyyy", java.util.Locale.GERMAN)

/** Rechtsfolge eines entschiedenen Antrags in einem Satz (Bescheid, SPEC 6.2). */
fun noticeConsequence(r: RequestView): String {
    val target = r.target?.name ?: "?"
    val accepted = r.status == Decision.ACCEPTED
    return when (r.kind) {
        RequestKind.OBJECTION -> r.sneeze.let { sn ->
            val what = if (sn != null) "Der Nieser ${sn.caseNo} von ${sn.sneezer}" else "Der Nieser"
            if (accepted) "$what wird gestrichen und zählt nicht (§4.3)." else "$what bleibt bestehen und zählt (§13.3)."
        }
        RequestKind.TISSUE -> if (accepted) "$target erhält für den ${r.day?.let(NOTICE_DATE::format) ?: "Tag"} den Taschentuch-Status. Die Nieser des Tages zählen zur Hälfte, abgerundet (§4.4)."
            else "$target erhält keinen Taschentuch-Status."
        RequestKind.SABOTAGE -> if (accepted) "${r.createdBy.name} erhält einen Punkt gutgeschrieben, $target wird ein Punkt abgezogen (§5.1)."
            else "Die Anzeige bleibt folgenlos."
        RequestKind.FRAUD -> if (accepted) "$target wird für ${r.exclusionDays ?: 1} ${if ((r.exclusionDays ?: 1) == 1) "Tag" else "Tage"} vom Niesbetrieb ausgeschlossen (§5.2)."
            else "Die Anzeige bleibt folgenlos."
        RequestKind.RULE -> if (accepted) "Die Regel „${r.ruleTitle ?: "?"}“ wird als neuer Paragraph in das Regelwerk aufgenommen (§9, §11.5)."
            else "Das Regelwerk bleibt unverändert."
    }
}

/** Bescheid zu einem entschiedenen Antrag, druckbar wie die Urkunde (SPEC 6.2, 8). */
private fun kotlinx.html.HTML.noticePage(app: App, s: SessionInfo, r: RequestView) =
    page(app, "Bescheid ${r.caseNo}", s, Tab.AKTEN) {
        val zone = app.zone()
        val t = r.tally
        div("aktionen nicht-drucken") {
            button(type = ButtonType.button, classes = "knopf haupt") { attributes["data-drucken"] = ""; icon("drucker"); +" Drucken" }
            a("/akten#a${r.id}", classes = "knopf leise") { +"Zurück zu den Akten" }
        }
        article("urkunde bescheid") {
            div("bescheid-kopf") {
                div {
                    p("urkunde-kopf") { +"Offizielle Nieserverwaltung · ${app.group().name}" }
                    p("klein") { +"Kanzlei für Niesangelegenheiten" }
                }
                div("bescheid-az") {
                    p { +"Aktenzeichen ${r.caseNo}" }
                    r.closedAt?.let { p { +"Datum: ${NOTICE_DATE.format(it.atZone(zone))}" } }
                }
            }
            p("bescheid-an") {
                +"An: "; strong { personLink(r.createdBy) }
                r.target?.takeIf { it.id != r.createdBy.id }?.let { +" · Betroffen: "; strong { personLink(it) } }
            }
            h1("bescheid-titel") { +"Bescheid" }
            p("bescheid-betreff") { +"Betreff: ${r.kind.title}"; r.target?.let { +" (${it.name})" }; +", gestellt am ${NOTICE_DATE.format(r.createdAt.atZone(zone))}" }
            p("bescheid-tenor") {
                if (r.status == Decision.ACCEPTED) stamp("STATTGEGEBEN") else stamp("ABGELEHNT", "abgelehnt")
                +" "
                +(if (r.status == Decision.ACCEPTED) "Dem Antrag wird stattgegeben." else "Der Antrag wird abgelehnt.")
            }
            p { +noticeConsequence(r) }
            h2("bescheid-abschnitt") { +"Gründe" }
            p {
                +"Abgestimmt haben ${t.cast} von ${r.voters.size} Stimmberechtigten: ${t.yes} Ja, ${t.no} Nein. "
                +(if (r.kind.unanimous) "Erforderlich war die Zustimmung aller Stimmberechtigten (§13.4)."
                    else "Erforderlich war eine Mehrheit bei mindestens ${nieserverwaltung.domain.Regelwerk30.MIN_STIMMEN} Stimmen (§13.3).")
            }
            r.ruleText?.let { p("akte-inhalt regeltext") { +it } }
            p { +"Der Antrag wurde wie folgt begründet: „${r.reason}“" }
            h2("bescheid-abschnitt") { +"Rechtsbehelfsbelehrung" }
            p { +"Gegen diesen Bescheid ist kein Rechtsmittel gegeben. Wer die Regeln ändern möchte, stelle einen Regelantrag (§9). Gesundheit." }
            div("urkunde-fuss") {
                p("klein") { +"Dieser Bescheid wurde maschinell erstellt und ist ohne Unterschrift gültig." }
                img(src = "/dienstsiegel.svg", alt = "Dienstsiegel", classes = "siegel") { width = "110"; height = "110" }
            }
        }
    }
