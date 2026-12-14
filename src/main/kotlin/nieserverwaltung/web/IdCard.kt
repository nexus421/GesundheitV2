package nieserverwaltung.web

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Base64

/** Alles, was auf dem Gesundheits-Ausweis steht (SPEC 7.1). */
data class IdCardData(
    val name: String,
    val badge: String,
    val rank: String,
    val honorific: String?,
    val swornDay: LocalDate?,
    val version: String,
    val expired: Boolean,
    val locked: Boolean,
    /** Nummer der gezeichneten Nase, null bei Foto oder ohne Avatar. */
    val noseNo: Int?,
    val photo: Boolean,
    /** Füllfarbe hinter dem Lichtbild (Hintergrund der Nase), sonst weiß. */
    val photoBackground: String = "#FFFFFF",
    val avatarDataUrl: String,
    val signatureDataUrl: String?,
    val place: String,
    val marks: List<String>,
    val weeks: Int,
    val months: Int,
    val yearTitles: List<Int>,
    val notes: List<String>,
    val groupName: String,
)

/**
 * Der Gesundheits-Ausweis als eigenständiges SVG im Scheckkartenformat ID-1 (85,6 × 54 mm), Vorder- und Rückseite
 * (SPEC 7.1). Schriften, Bilder und Siegel sind eingebettet, damit die Datei als `<img>`, beim Drucken und als
 * PNG-Vorlage überall gleich aussieht. Bewusst als Spaß erkennbar: Ortsschild-Gelb, eigenes Siegel, kein Hoheitszeichen.
 */
object IdCard {
    const val WIDTH = 856
    const val HEIGHT = 540

    private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    private fun font(file: String) =
        Base64.getEncoder().encodeToString(IdCard::class.java.getResourceAsStream("/static/vendor/fonts/$file")!!.readBytes())

    private val baseFonts by lazy {
        "@font-face{font-family:'BC';font-weight:700;src:url(data:font/woff2;base64,${font("BarlowCondensed-Bold.woff2")}) format('woff2')}" +
            "@font-face{font-family:'B';font-weight:600;src:url(data:font/woff2;base64,${font("Barlow-SemiBold.woff2")}) format('woff2')}"
    }
    private val comicFont by lazy {
        "@font-face{font-family:'CN';font-weight:700;src:url(data:font/woff2;base64,${font("ComicNeue-Bold.woff2")}) format('woff2')}"
    }
    private val sealDataUrl by lazy { svgDataUrl(Signs.seal) }

    fun svgDataUrl(svg: String) = "data:image/svg+xml;base64," + Base64.getEncoder().encodeToString(svg.toByteArray())

    fun dataUrl(mime: String, bytes: ByteArray) = "data:$mime;base64," + Base64.getEncoder().encodeToString(bytes)

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")

    /** Gemeinsamer Rahmen: abgerundete Karte, Grundfarbe und Sicherheitsmuster (Guilloche). */
    private fun frame(fonts: String, title: String, body: String): String = buildString {
        append("""<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 $WIDTH $HEIGHT" width="$WIDTH" height="$HEIGHT">""")
        append("<title>${esc(title)}</title>")
        append("<defs><style>$fonts")
        append(".l{font:600 10.5px 'B',Arial,sans-serif;fill:#6b5d2c;letter-spacing:.3px}")
        append(".l tspan{font-style:italic;font-weight:600}")
        append(".w{font:700 25px 'BC','Arial Narrow',sans-serif;fill:#1b1b1b}")
        append(".n{font:600 18px 'B',Arial,sans-serif;fill:#1b1b1b}")
        append(".st{font:700 17px 'BC','Arial Narrow',sans-serif;letter-spacing:.8px}")
        append("</style>")
        append("""<clipPath id="karte"><rect width="$WIDTH" height="$HEIGHT" rx="34"/></clipPath>""")
        append("""<clipPath id="foto"><rect x="30" y="118" width="230" height="290" rx="10"/></clipPath>""")
        append("""<linearGradient id="holo" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#ffd1f0"/><stop offset=".25" stop-color="#c3f0ff"/>""")
        append("""<stop offset=".5" stop-color="#d8ffc8"/><stop offset=".75" stop-color="#fff1a8"/><stop offset="1" stop-color="#ffc9c9"/></linearGradient>""")
        append("</defs>")
        append("""<g clip-path="url(#karte)"><rect width="$WIDTH" height="$HEIGHT" fill="#FFF4CC"/>""")
        append("""<g fill="none" stroke="#E8C96A" stroke-width=".8" opacity=".55">""")
        for (i in 0 until 36) {
            append("""<ellipse cx="560" cy="300" rx="${260 + (i % 2) * 20}" ry="${90 + (i % 3) * 14}" transform="rotate(${i * 5} 560 300)"/>""")
        }
        append("</g>")
        append("""<g fill="none" stroke="#F0D98A" stroke-width=".6" opacity=".5">""")
        for (i in 0 until 24) append("""<circle cx="${120 + i * 4}" cy="300" r="${150 + i * 6}"/>""")
        append("</g>")
        append(body)
        append("</g>")
        append("""<rect x="1" y="1" width="${WIDTH - 2}" height="${HEIGHT - 2}" rx="33" fill="none" stroke="#c9b675" stroke-width="2"/>""")
        append("</svg>")
    }

    /** Beschriftung mit deutschem Teil in Großbuchstaben und kursiver Übersetzung. */
    private fun label(x: Int, y: Int, de: String, en: String) = """<text class="l" x="$x" y="$y">${esc(de.uppercase())} / <tspan>${esc(en)}</tspan></text>"""

    /** Wert in Schmalschrift, bei Überlänge auf [max] Pixel gestaucht. */
    private fun value(x: Int, y: Int, text: String, max: Int, size: Int = 25, perChar: Double = 0.5, css: String = "w"): String {
        val fit = if (text.length * size * perChar > max) """ textLength="$max" lengthAdjust="spacingAndGlyphs"""" else ""
        val sz = if (size != 25) """ font-size="$size"""" else ""
        return """<text class="$css" x="$x" y="$y"$sz$fit>${esc(text)}</text>"""
    }

    private fun stamp(x: Int, y: Int, text: String, color: String, angle: Int, size: Int = 17): String {
        val w = (text.length * size * 0.52 + 18).toInt()
        val h = size + 14
        return """<g transform="rotate($angle ${x + w / 2} ${y + h / 2})" opacity=".85">""" +
            """<rect x="$x" y="$y" width="$w" height="$h" rx="6" fill="none" stroke="$color" stroke-width="3"/>""" +
            """<text class="st" x="${x + w / 2}" y="${y + h / 2 + size * 0.36}" text-anchor="middle" font-size="$size" fill="$color">${esc(text)}</text></g>"""
    }

    fun front(d: IdCardData): String {
        val b = StringBuilder()
        // Kopfband
        b.append("""<rect width="$WIDTH" height="92" fill="#FFCF39"/><rect y="92" width="$WIDTH" height="5" fill="#111"/>""")
        b.append("""<rect x="30" y="14" width="64" height="64" rx="12" fill="#FFCF39" stroke="#111" stroke-width="4"/>""")
        b.append("""<text x="62" y="64" text-anchor="middle" font-family="BC,Arial" font-weight="700" font-size="50" fill="#111">G</text>""")
        b.append("""<text x="116" y="52" font-family="BC,Arial" font-weight="700" font-size="36" letter-spacing=".7" fill="#111">GESUNDHEITS-AUSWEIS</text>""")
        b.append("""<text x="116" y="74" font-family="B,Arial" font-weight="600" font-size="13" fill="#333">${esc("Offizielle Nieserverwaltung · ")}""")
        b.append("""<tspan font-style="italic">Sneezing Identity Card · Carte d’éternuement</tspan></text>""")
        b.append("""<circle cx="795" cy="46" r="31" fill="#1F4E9C"/>""")
        b.append("""<text x="795" y="57" text-anchor="middle" font-family="BC,Arial" font-weight="700" font-size="30" fill="#FFCF39">NV</text>""")
        b.append("""<text x="826" y="134" text-anchor="end" font-family="BC,Arial" font-weight="700" font-size="26" letter-spacing="2" fill="#B3261E">${esc(d.badge)}</text>""")
        // Lichtbild, Siegel, Hologramm
        val bg = d.photoBackground.takeIf { it.matches(Regex("^#[0-9A-Fa-f]{6}$")) } ?: "#FFFFFF"
        b.append("""<rect x="30" y="118" width="230" height="290" rx="10" fill="$bg"/>""")
        b.append("""<image href="${d.avatarDataUrl}" x="30" y="118" width="230" height="290" preserveAspectRatio="xMidYMid slice" clip-path="url(#foto)"/>""")
        b.append("""<rect x="30" y="118" width="230" height="290" rx="10" fill="none" stroke="#8a7a50" stroke-width="2"/>""")
        b.append("""<image href="$sealDataUrl" x="196" y="344" width="110" height="110" opacity=".55" transform="rotate(-14 251 399)"/>""")
        b.append("""<circle cx="73" cy="467" r="43" fill="url(#holo)" opacity=".9" stroke="#000" stroke-opacity=".15"/>""")
        b.append("""<text x="73" y="481" text-anchor="middle" font-family="BC,Arial" font-weight="700" font-size="40" fill="#000" fill-opacity=".22">G</text>""")
        // Daten
        var y = 124
        b.append(label(290, y, "Anzeigename", "Name / Nom"))
        b.append(value(290, y + 36, d.name.uppercase(), 530, size = 36))
        y += 58
        if (d.honorific != null) {
            b.append(label(290, y, "Ehrentitel", "Honorific"))
            b.append(value(290, y + 26, d.honorific.uppercase(), 530))
            y += 46
        }
        b.append(label(290, y, "Dienstgrad", "Rank / Grade"))
        b.append(value(290, y + 26, d.rank.uppercase(), 530))
        y += 46
        b.append(label(290, y, "Vereidigt am", "Sworn in"))
        b.append(value(290, y + 26, d.swornDay?.let { DATE.format(it) } ?: "–", 140))
        b.append(label(450, y, "Gültig bis", "Expiry"))
        b.append(value(450, y + 24, if (d.expired) "Abgelaufen" else "Nächste Hauptfassung", 340, size = 18, perChar = 0.55, css = "n"))
        y += 46
        val nose = when {
            d.noseNo != null -> "amtlich erfasst (Nr. ${d.noseNo})"
            d.photo -> "laut Lichtbild"
            else -> "nicht erfasst"
        }
        b.append(label(290, y, "Nasenform", "Nose"))
        b.append(value(290, y + 24, nose, 200, size = 18, perChar = 0.55, css = "n"))
        b.append(label(510, y, "Augenfarbe", "Eyes"))
        b.append(value(510, y + 24, "tränend", 110, size = 18, perChar = 0.55, css = "n"))
        b.append(label(640, y, "Fassung", "Version"))
        b.append(value(640, y + 24, d.version, 90, size = 18, perChar = 0.55, css = "n"))
        // Unterschrift
        if (d.signatureDataUrl != null) {
            b.append("""<image href="${d.signatureDataUrl}" x="290" y="432" width="270" height="66" preserveAspectRatio="xMinYMid meet"/>""")
        } else {
            b.append("""<text x="290" y="486" font-family="B,Arial" font-weight="600" font-style="italic" font-size="14" fill="#6b5d2c">per Ja-Stimme beurkundet</text>""")
        }
        b.append("""<rect x="290" y="502" width="300" height="1" fill="#6b5d2c"/>""")
        b.append(label(290, 516, "Unterschrift", "Signature"))
        // Randvermerk
        b.append("""<text transform="translate(840 512) rotate(-90)" font-family="B,Arial" font-weight="600" font-size="10" letter-spacing="1.6" fill="#9b8a52">""")
        b.append("""KEIN AMTLICHES DOKUMENT · GESUNDHEIT!</text>""")
        if (d.expired) b.append(stamp(54, 238, "ABGELAUFEN", "#B3261E", -12, size = 30))
        if (d.locked) b.append(stamp(70, 300, "RUHEND", "#1F4E9C", 8, size = 30))
        return frame(baseFonts, "Gesundheits-Ausweis ${d.badge}, Vorderseite: ${d.name}", b.toString())
    }

    fun back(d: IdCardData): String {
        val b = StringBuilder()
        b.append("""<rect width="$WIDTH" height="40" fill="#111"/>""")
        b.append("""<text x="30" y="27" font-family="BC,Arial" font-weight="700" font-size="18" letter-spacing="1.8" fill="#FFCF39">NUR GÜLTIG IN VERBINDUNG MIT EINEM TASCHENTUCH</text>""")
        b.append(label(30, 70, "Arbeitsort", "Duty station"))
        b.append(value(30, 94, d.place, 380, size = 18, perChar = 0.55, css = "n"))
        b.append(label(30, 122, "Besondere Kennzeichen", "Distinguishing marks"))
        val marks = d.marks.ifEmpty { listOf("keine") }.take(2)
        marks.forEachIndexed { i, m -> b.append(value(30, 146 + i * 24, m, 380, size = 18, perChar = 0.55, css = "n")) }
        b.append(label(30, 206, "Auszeichnungen", "Awards"))
        val signs = buildList {
            d.yearTitles.forEach { add(Triple("des", "Jahres", it.toString())) }
            if (d.months > 0) add(Triple("des", "Monats", if (d.months > 1) "×${d.months}" else null))
            if (d.weeks > 0) add(Triple("der", "Woche", if (d.weeks > 1) "×${d.weeks}" else null))
        }.take(4)
        if (signs.isEmpty()) {
            b.append(value(30, 230, "noch keine", 380, size = 18, perChar = 0.55, css = "n"))
        }
        signs.forEachIndexed { i, (art, word, extra) ->
            val x = 30 + i * 102
            b.append("""<rect x="$x" y="218" width="92" height="60" rx="9" fill="#FFCF39" stroke="#111" stroke-width="3"/>""")
            b.append("""<rect x="$x" y="241" width="92" height="3" fill="#111"/>""")
            b.append("""<text x="${x + 46}" y="236" text-anchor="middle" font-family="Arial,sans-serif" font-weight="700" font-size="12" fill="#111">Gesundheit</text>""")
            b.append("""<text x="${x + 46}" y="265" text-anchor="middle" font-family="CN,'Comic Sans MS',sans-serif" font-weight="700" font-size="12" fill="#111">${esc("$art $word")}</text>""")
            if (extra != null) {
                b.append("""<rect x="${x + 62}" y="208" width="${12 + extra.length * 8}" height="22" rx="11" fill="#B3261E"/>""")
                b.append("""<text x="${x + 68 + extra.length * 4}" y="224" text-anchor="middle" font-family="B,Arial" font-weight="600" font-size="12" fill="#fff">${esc(extra)}</text>""")
            }
        }
        b.append(label(450, 70, "Vermerke", "Remarks"))
        if (d.notes.isEmpty()) b.append(value(450, 94, "keine", 300, size = 18, perChar = 0.55, css = "n"))
        d.notes.take(4).forEachIndexed { i, n ->
            val colors = listOf("#B3261E", "#1F4E9C")
            b.append(stamp(452 + (i % 2) * 8, 84 + i * 44, n, colors[i % 2], if (i % 2 == 0) -5 else 4))
        }
        b.append("""<image href="$sealDataUrl" x="676" y="214" width="150" height="150" opacity=".8" transform="rotate(8 751 289)"/>""")
        b.append("""<text x="30" y="396" font-family="B,Arial" font-weight="600" font-size="11" fill="#9b8a52">""")
        b.append("""${esc("Ausgestellt von der Offiziellen Nieserverwaltung · ${d.groupName}")}</text>""")
        // Maschinenlesbare Zone (Spaß)
        b.append("""<rect y="408" width="$WIDTH" height="132" fill="#FFFDF3"/><rect y="408" width="$WIDTH" height="1" fill="#cbbd8c"/>""")
        Mrz.lines(d).forEachIndexed { i, line ->
            b.append("""<text x="30" y="${448 + i * 38}" font-family="'DejaVu Sans Mono','Courier New',monospace" font-size="25" letter-spacing="3.4" fill="#222">${esc(line)}</text>""")
        }
        return frame(baseFonts + comicFont, "Gesundheits-Ausweis ${d.badge}, Rückseite: ${d.name}", b.toString())
    }
}

/**
 * Maschinenlesbare Zone nach Art eines Personalausweises, drei Zeilen à 30 Zeichen. Inhalt ist Spaß, die Prüfziffern
 * werden aber wie echt berechnet (Gewichte 7, 3, 1).
 */
object Mrz {
    const val LENGTH = 30

    fun name(s: String): String {
        val up = s.uppercase()
            .replace("Ä", "AE").replace("Ö", "OE").replace("Ü", "UE").replace("ẞ", "SS").replace("ß", "SS")
        val mapped = java.text.Normalizer.normalize(up, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
        return mapped.replace(Regex("[^A-Z0-9]+"), "<").trim('<')
    }

    fun checkDigit(s: String): Int {
        val weights = intArrayOf(7, 3, 1)
        return s.mapIndexed { i, c ->
            val v = when (c) {
                in '0'..'9' -> c - '0'
                in 'A'..'Z' -> c - 'A' + 10
                else -> 0
            }
            v * weights[i % 3]
        }.sum() % 10
    }

    private fun pad(s: String, n: Int = LENGTH) = s.take(n).padEnd(n, '<')

    fun lines(d: IdCardData): List<String> {
        val doc = d.badge.replace("-", "")
        val l1 = pad("IDNV<$doc${checkDigit(doc)}<<${name(d.name)}")
        val date = d.swornDay?.let { "%02d%02d%02d".format(it.year % 100, it.monthValue, it.dayOfMonth) } ?: "000000"
        val l2body = pad("$date${checkDigit(date)}NIES<<${d.version.replace('.', '<')}<<GESUNDHEIT", LENGTH - 1)
        val l2 = l2body + checkDigit(l2body)
        val l3 = pad("${name(d.name)}<<TASCHENTUCH")
        return listOf(l1, l2, l3)
    }
}
