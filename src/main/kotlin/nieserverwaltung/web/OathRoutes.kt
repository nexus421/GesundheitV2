package nieserverwaltung.web

import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.header
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.utils.io.readBuffer
import kotlinx.html.ButtonType
import kotlinx.html.FlowContent
import kotlinx.html.InputType
import kotlinx.html.a
import kotlinx.html.button
import kotlinx.html.canvas
import kotlinx.html.div
import kotlinx.html.fieldSet
import kotlinx.html.form
import kotlinx.html.h1
import kotlinx.html.h2
import kotlinx.html.h3
import kotlinx.html.hiddenInput
import kotlinx.html.id
import kotlinx.html.img
import kotlinx.html.input
import kotlinx.html.label
import kotlinx.html.legend
import kotlinx.html.li
import kotlinx.html.ol
import kotlinx.html.option
import kotlinx.html.p
import kotlinx.html.section
import kotlinx.html.select
import kotlinx.html.small
import kotlinx.html.span
import kotlinx.html.strong
import io.ktor.htmx.html.hx
import kotlinx.io.readByteArray
import nieserverwaltung.App
import nieserverwaltung.User
import nieserverwaltung.UserError
import nieserverwaltung.domain.Quiz
import nieserverwaltung.service.Images
import nieserverwaltung.service.OathData
import nieserverwaltung.service.RuleBlock
import nieserverwaltung.service.RuleItem
import nieserverwaltung.service.RuleParagraph
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

val DATE_DE: DateTimeFormatter = DateTimeFormatter.ofPattern("d. MMMM yyyy", Locale.GERMAN)
val MONTHS_DE = listOf("Januar", "Februar", "März", "April", "Mai", "Juni", "Juli", "August", "September", "Oktober", "November", "Dezember")

const val FINE_PRINT = "Mit Absenden dieses Antrags bestätigt die antragstellende Person, dass sie über eine funktionsfähige Nase verfügt, " +
    "diese ausschließlich zu Nieszwecken im Sinne von §2 einsetzt und sich der Tragweite eines amtlich erfassten Niesers bewusst ist. " +
    "Gesundheitswünsche Dritter werden nicht erstattet. Taschentücher sind selbst mitzubringen und gelten nicht als Arbeitsmittel. " +
    "Ein Anspruch auf Niesreiz besteht nicht. Pollenflug, Hausstaub und Sonnenlicht handeln auf eigene Rechnung. " +
    "Die Nieserverwaltung haftet nicht für verpasste Nieser, verschluckte Nieser oder Nieser, die sich als Schluckauf herausstellen. " +
    "Für Rückfragen steht Ihnen das zuständige Referat zu den üblichen Sprechzeiten (keine) zur Verfügung."

fun Route.oathRoutes(app: App) {
    get("/vereidigung") {
        val s = require(app, Stage.OATH) ?: return@get
        call.html { page(app, "Vereidigung", s) { oathForm(app, s) } }
    }

    post("/vereidigung") {
        val s = require(app, Stage.OATH) ?: return@post
        if (!csrfHeader(s)) return@post
        val fields = mutableMapOf<String, String>()
        var photo: ByteArray? = null
        call.receiveMultipart(formFieldLimit = 6L * 1024 * 1024).forEachPart { part ->
            when (part) {
                is PartData.FormItem -> if (fields.size < 20) fields[part.name ?: ""] = part.value.take(400_000)
                is PartData.FileItem -> if (part.name == "foto") {
                    val bytes = part.provider().readBuffer(Images.AVATAR_MAX_BYTES + 1L).readByteArray()
                    if (bytes.isNotEmpty()) photo = bytes
                }
                else -> {}
            }
            part.release()
        }
        try {
            val kind = fields["avatar-art"]
            val workplace = parseWorkplace(fields["arbeitsort"]) ?: throw UserError("Bitte einen Arbeitsort wählen.")
            val month = fields["geb-monat"]?.toIntOrNull()
            val day = fields["geb-tag"]?.toIntOrNull()
            val data = OathData(
                displayName = fields["anzeigename"].orEmpty(),
                avatarKind = kind.orEmpty(),
                avatarJpeg = if (kind == "PHOTO") Images.avatar(photo ?: throw UserError("Bitte ein Foto hochladen.")) else null,
                noseNo = fields["nase"]?.toIntOrNull(),
                officeId = workplace.first,
                homeOffice = workplace.second,
                birthMonth = month,
                birthDay = day,
                signaturePng = Images.signature(fields["unterschrift"].orEmpty()),
                careless = fields["ungenau"] == "1",
            )
            val u = app.accounts.swear(s.user, data)
            call.response.header("HX-Retarget", "#amtsstube")
            call.response.header("HX-Reswap", "outerHTML")
            call.fragment { badgeCard(app, u, fresh = true) }
        } catch (e: UserError) {
            call.response.header("HX-Retarget", "#eid-fehler")
            call.response.header("HX-Reswap", "innerHTML")
            call.fragment {
                div("hinweis fehler") {
                    attributes["data-schritt"] = "1"
                    +(e.message ?: "Fehler")
                }
            }
        }
    }
}

private fun FlowContent.oathForm(app: App, s: nieserverwaltung.service.SessionInfo) {
    val places = app.places.list()
    val rules = app.rules.current()
    section("karte amtsstube") {
        id = "amtsstube"
        h1 { +"Amtsstube: Vereidigung" }
        p("unterzeile") { +"Regelwerk Fassung ${rules.version} · Bitte vollständig durchlaufen. Abbruch = Neubeginn." }
        div { id = "eid-fehler" }
        form(classes = "eid") {
            id = "eid"
            attributes.hx {
                post = "/vereidigung"
                encoding = "multipart/form-data"
                target = "#eid-fehler"
            }
            // Schritt 1: Antrag
            fieldSet("schritt") {
                attributes["data-schritt"] = "1"
                legend { +"1 · Antrag auf Zulassung zum Niesbetrieb" }
                field("Anzeigename", "anzeigename", hint = "2 bis 30 Zeichen, so sehen Sie die anderen.") {
                    required = true; minLength = "2"; maxLength = "30"
                }
                div("feld") {
                    span { +"Avatar" }
                    div("wahl") {
                        label { input(InputType.radio, name = "avatar-art") { value = "NOSE"; checked = true }; +" Gezeichnete Nase" }
                        label { input(InputType.radio, name = "avatar-art") { value = "PHOTO" }; +" Eigenes Foto" }
                    }
                    div("nasen") {
                        (1..Images.NOSES).forEach { n ->
                            label("nase") {
                                input(InputType.radio, name = "nase") { value = n.toString(); checked = n == 1 }
                                img(src = "/nase/$n.svg", alt = "Nase $n") { width = "56"; height = "56" }
                            }
                        }
                    }
                    label("feld foto") {
                        +"Foto (JPEG oder PNG, höchstens 5 MB)"
                        input(InputType.file, name = "foto") { accept = "image/jpeg,image/png" }
                    }
                }
                label("feld") {
                    +"Arbeitsort"
                    select {
                        name = "arbeitsort"
                        required = true
                        workplaceOptions(places, null)
                    }
                }
                div("feld") {
                    span { +"Geburtstag (freiwillig, ohne Jahr)" }
                    div("zeile") {
                        select {
                            name = "geb-tag"
                            attributes["aria-label"] = "Tag"
                            option { value = ""; +"Tag" }
                            (1..31).forEach { option { value = it.toString(); +"$it." } }
                        }
                        select {
                            name = "geb-monat"
                            attributes["aria-label"] = "Monat"
                            option { value = ""; +"Monat" }
                            MONTHS_DE.forEachIndexed { i, m -> option { value = (i + 1).toString(); +m } }
                        }
                    }
                    small { +"Für den Geburtstagsbonus (§6.4). Keine Angabe = kein Bonus. Ändern kann es später nur die Amtsleitung." }
                }
                p("kleingedruckt") { +FINE_PRINT }
                div("aktionen") { button(type = ButtonType.button, classes = "knopf haupt") { attributes["data-weiter"] = ""; +"Antrag einreichen" } }
            }
            // Schritt 2: Regelwerk
            fieldSet("schritt") {
                attributes["data-schritt"] = "2"
                attributes["hidden"] = ""
                legend { +"2 · Das Regelwerk" }
                val paragraphs = rules.paragraphs
                paragraphs.forEachIndexed { i, para ->
                    div("regelkarte") {
                        attributes["data-karte"] = i.toString()
                        if (i > 0) attributes["hidden"] = ""
                        span("zaehler") { +"Karte ${i + 1} von ${paragraphs.size}" }
                        ruleParagraph(para, headingTag = 3)
                        div("aktionen") {
                            button(type = ButtonType.button, classes = "knopf haupt") {
                                attributes["data-karte-weiter"] = ""
                                if (para.no == 1) attributes["data-sperre"] = "2000"
                                +(if (i == paragraphs.lastIndex) "Gelesen und verstanden" else "Weiter")
                            }
                        }
                    }
                }
                div("gelesen") { attributes["hidden"] = ""; stamp("GELESEN?! NA GUT.") }
            }
            // Schritt 3: Kontrollfrage
            fieldSet("schritt") {
                attributes["data-schritt"] = "3"
                attributes["hidden"] = ""
                legend { +"3 · Die Kontrollfragen" }
                p { +"Wer falsch antwortet, darf es nochmal versuchen. Der Vermerk auf dem Dienstausweis bleibt." }
                hiddenInput(name = "ungenau") { id = "ungenau"; value = "0" }
                Quiz.draw().forEach { q ->
                    div("quizfrage") {
                        p("frage") { +q.text }
                        div("auswahl") {
                            (q.wrong.map { it to false } + (q.correct to true)).shuffled().forEach { (text, right) ->
                                button(type = ButtonType.button, classes = "knopf") {
                                    attributes["data-antwort"] = if (right) "richtig" else "falsch"
                                    +text
                                }
                            }
                        }
                        p("antwort richtig") { attributes["hidden"] = ""; +"Korrekt." }
                        p("antwort falsch") { attributes["hidden"] = ""; +"Falsch. Lesen Sie "; para(q.paragraph); +" nochmal." }
                    }
                }
                div("aktionen") { button(type = ButtonType.button, classes = "knopf haupt") { attributes["data-weiter"] = ""; attributes["hidden"] = ""; +"Weiter" } }
            }
            // Schritt 4: Unterschrift und Schwur
            fieldSet("schritt") {
                attributes["data-schritt"] = "4"
                attributes["hidden"] = ""
                legend { +"4 · Die Unterschrift" }
                p { +"Unterschreiben Sie mit Finger oder Maus im Feld:" }
                canvas("unterschrift") {
                    id = "unterschrift-feld"
                    width = "600"
                    height = "220"
                }
                div("aktionen") { button(type = ButtonType.button, classes = "knopf leise") { attributes["data-unterschrift-leeren"] = ""; +"Feld leeren" } }
                hiddenInput(name = "unterschrift") { id = "unterschrift-daten" }
                p("hinweis-schwur") { +"Halten Sie den Knopf 3 Sekunden gedrückt:" }
                button(type = ButtonType.button, classes = "knopf schwur") {
                    attributes["data-schwur"] = ""
                    span("ring") {}
                    span("text") { +"Ich schwöre beim Spirit of the Game" }
                }
                p("schwur-meldung") { attributes["aria-live"] = "polite" }
            }
        }
    }
}

/** Ein Paragraph des Regelwerks als HTML. */
fun FlowContent.ruleParagraph(para: RuleParagraph, headingTag: Int = 2) {
    val title = if (para.no != null) "§${para.no} ${para.title}" else para.title
    if (headingTag == 2) h2 { id = para.anchor; +title } else h3 { +title }
    para.blocks.forEach { b ->
        when (b) {
            is RuleBlock.Text -> p { ruleText(b.text) }
            is RuleBlock.Items -> ruleItems(b.items)
        }
    }
}

private fun FlowContent.ruleItems(items: List<RuleItem>) {
    ol {
        items.forEach { item ->
            li {
                ruleText(item.text)
                if (item.children.isNotEmpty()) ruleItems(item.children)
            }
        }
    }
}

/** Text mit klickbaren §-Verweisen. */
fun kotlinx.html.FlowOrPhrasingContent.ruleText(text: String) {
    var last = 0
    Regex("""§(\d+)((?:\.\d+)*)""").findAll(text).forEach { m ->
        +text.substring(last, m.range.first)
        a("/regelwerk#p${m.groupValues[1]}", classes = "para") { +m.value }
        last = m.range.last + 1
    }
    +text.substring(last)
}

/** Dienstausweis (SPEC 4, Schritt 5). */
fun FlowContent.badgeCard(app: App, u: User, fresh: Boolean) {
    section("karte ausweis") {
        id = "amtsstube"
        if (fresh) div("stempel-gross") { stamp("VEREIDIGT", "animiert") }
        h1 { +"Dienstausweis" }
        div("ausweis-karte") {
            avatar(u, 112)
            div("ausweis-daten") {
                strong("name") { +u.name }
                p { +"Ausweisnummer: "; strong { +(u.badge ?: "–") } }
                u.swornAt?.let { p { +"Vereidigt am ${DATE_DE.format(Instant.ofEpochMilli(it).atZone(app.zone()))}" } }
                p { +"Regelwerk Fassung ${app.rules.current().version}" }
                if (u.careless) div("vermerk") { stamp("NIMMT ES NICHT SO GENAU") }
            }
            img(src = "/dienstsiegel.svg", alt = "Dienstsiegel", classes = "siegel") { width = "96"; height = "96" }
        }
        if (fresh) {
            p { +"Willkommen im Niesbetrieb. Gesundheit!" }
            a("/heute", classes = "knopf haupt") { +"Zum Dienst antreten" }
        }
    }
}
