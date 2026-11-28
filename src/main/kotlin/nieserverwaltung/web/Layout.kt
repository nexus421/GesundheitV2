package nieserverwaltung.web

import io.ktor.htmx.html.hx
import io.ktor.http.ContentType
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respondText
import kotlinx.html.FlowContent
import kotlinx.html.HTML
import kotlinx.html.a
import kotlinx.html.body
import kotlinx.html.button
import kotlinx.html.div
import kotlinx.html.footer
import kotlinx.html.form
import kotlinx.html.head
import kotlinx.html.header
import kotlinx.html.hiddenInput
import kotlinx.html.id
import kotlinx.html.img
import kotlinx.html.lang
import kotlinx.html.link
import kotlinx.html.main
import kotlinx.html.meta
import kotlinx.html.nav
import kotlinx.html.option
import kotlinx.html.optGroup
import kotlinx.html.p
import kotlinx.html.script
import kotlinx.html.select
import kotlinx.html.span
import kotlinx.html.stream.createHTML
import kotlinx.html.strong
import kotlinx.html.title
import nieserverwaltung.App
import nieserverwaltung.User
import nieserverwaltung.service.PlaceList
import nieserverwaltung.service.SessionInfo

enum class Tab(val path: String, val label: String, val icon: String) {
    HEUTE("/heute", "Heute", "🤧"),
    AKTEN("/akten", "Akten", "🗂️"),
    RUHM("/ruhmeshalle", "Ruhmeshalle", "🏆"),
    BLATT("/amtsblatt", "Amtsblatt", "📰"),
    REGELN("/regelwerk", "Regelwerk", "§"),
}

/** Versionskennung der eigenen Assets: ändert sich mit dem Inhalt, damit Browser nach Updates neu laden. */
object AssetVersion {
    val value: String by lazy {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        listOf("/static/app.js", "/static/app.css").forEach { p ->
            AssetVersion::class.java.getResourceAsStream(p)?.use { md.update(it.readBytes()) }
        }
        md.digest().take(5).joinToString("") { "%02x".format(it) }
    }
}

fun buildFragment(block: FlowContent.() -> Unit): String = createHTML(prettyPrint = false).div("fragment") { block() }

suspend fun ApplicationCall.respondTextHtml(text: String) = respondText(text, ContentType.Text.Html)

/**
 * Seitengerüst. [s] = eingeloggte Person (oder null), [tab] = aktiver Reiter, falls Spiel-Seite.
 */
fun HTML.page(app: App, title: String, s: SessionInfo?, tab: Tab? = null, sse: Boolean = false, body: FlowContent.() -> Unit) {
    lang = "de"
    head {
        meta(charset = "utf-8")
        meta(name = "viewport", content = "width=device-width, initial-scale=1, viewport-fit=cover")
        meta(name = "theme-color", content = "#FFCF39")
        meta(name = "htmx-config", content = """{"includeIndicatorStyles":false,"allowEval":false,"allowScriptTags":false}""")
        if (s != null) meta(name = "csrf-token", content = s.csrf)
        title("$title · Nieserverwaltung")
        link(rel = "stylesheet", href = "/static/app.css?v=${AssetVersion.value}")
        link(rel = "icon", href = "/static/favicon.svg", type = "image/svg+xml")
        link(rel = "manifest", href = "/static/manifest.webmanifest")
        script(src = "/static/vendor/htmx.min.js") { defer = true }
        script(src = "/static/app.js?v=${AssetVersion.value}") { defer = true }
    }
    body {
        if (sse) attributes["data-sse"] = "/ereignisse"
        if (s != null && tab != null) topBar(app, s)
        main("inhalt") {
            Flash.take(s).forEach { m ->
                div(if (m.error) "hinweis fehler" else "hinweis") {
                    +m.text
                    m.secret?.let { secret -> p { strong("geheim") { +secret } } }
                }
            }
            body()
        }
        div { id = "dialog" }
        div("meldungen") { id = "meldung" }
        if (s != null && tab != null) tabBar(tab)
    }
}

private fun FlowContent.topBar(app: App, s: SessionInfo) {
    val places = app.places.list()
    header("kopf") {
        a("/heute", classes = "marke") {
            img(src = "/static/favicon.svg", alt = "") { width = "28"; height = "28" }
            span { +app.group().name }
        }
        form(classes = "arbeitsort") {
            attributes.hx {
                post = "/arbeitsort"
                trigger = "change"
                target = "#dialog"
            }
            select {
                name = "arbeitsort"
                attributes["aria-label"] = "Arbeitsort"
                workplaceOptions(places, s.user)
            }
        }
        a("/ausweis", classes = "profil") {
            attributes["aria-label"] = "Dienstausweis"
            avatar(s.user, 36)
        }
    }
}

fun kotlinx.html.SELECT.workplaceOptions(places: PlaceList, u: User?) {
    val current = when {
        u == null -> null
        u.workHomeOffice -> "home"
        u.workOfficeId != null -> "office:${u.workOfficeId}"
        else -> null
    }
    if (current == null) option { value = ""; selected = true; disabled = true; +"Bitte wählen" }
    option { value = "home"; selected = current == "home"; +"Home-Office" }
    if (places.multiSite) {
        places.sites.forEach { site ->
            optGroup(site.name) {
                places.offices.filter { it.siteId == site.id }.forEach { o ->
                    option { value = "office:${o.id}"; selected = current == "office:${o.id}"; +o.name }
                }
            }
        }
    } else {
        places.offices.forEach { o -> option { value = "office:${o.id}"; selected = current == "office:${o.id}"; +o.name } }
    }
}

/** "office:3" / "home" -> (officeId, home) */
fun parseWorkplace(v: String?): Pair<Int?, Boolean>? = when {
    v == "home" -> null to true
    v != null && v.startsWith("office:") -> v.removePrefix("office:").toIntOrNull()?.let { it to false }
    else -> null
}

private fun FlowContent.tabBar(active: Tab) {
    nav("reiter") {
        Tab.entries.forEach { t ->
            a(t.path, classes = if (t == active) "aktiv" else null) {
                span("symbol") { +t.icon }
                span("text") { +t.label }
            }
        }
    }
}

fun FlowContent.avatar(u: User, size: Int) {
    val src = when (u.avatarKind) {
        "PHOTO" -> "/avatar/${u.id}?v=${u.avatarRef?.substringAfter('-')?.substringBefore('.')}"
        "NOSE" -> "/nase/${u.avatarRef}.svg"
        else -> "/static/avatar-leer.svg"
    }
    img(src = src, alt = "", classes = "avatar") {
        width = size.toString()
        height = size.toString()
    }
}

fun FlowContent.csrf(s: SessionInfo) = hiddenInput(name = "_csrf") { value = s.csrf }

fun FlowContent.para(n: String) {
    a("/regelwerk#p${n.substringBefore('.')}", classes = "para") {
        attributes["title"] = "Regelwerk §$n"
        +"§$n"
    }
}

fun FlowContent.footerNote() {
    footer("fuss") { +"Offizielle Nieserverwaltung · Es gilt das Regelwerk in der jeweils aktuellen Fassung (§1: Spirit of the Game)." }
}

fun FlowContent.stamp(text: String, extra: String = "") = span("stempel $extra") { +text }

fun FlowContent.closeButton(label: String = "Schließen") = button(classes = "knopf leise") {
    type = kotlinx.html.ButtonType.button
    attributes["data-schliessen"] = ""
    +label
}
