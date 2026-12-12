package nieserverwaltung.service

import nieserverwaltung.App
import nieserverwaltung.db.RuleVersions
import nieserverwaltung.db.Signatures
import nieserverwaltung.db.Users
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll

data class RuleVersion(
    val id: Int,
    val version: String,
    val text: String,
    val validFrom: Long,
    val major: Int = 2,
    val minor: Int = 0,
    val requestId: Int? = null,
) {
    val paragraphs: List<RuleParagraph> by lazy { RuleText.parse(text) }
}

data class RuleParagraph(val no: Int?, val title: String, val blocks: List<RuleBlock>) {
    val anchor get() = no?.let { "p$it" } ?: "p-" + title.lowercase().filter { it.isLetterOrDigit() }
}

sealed interface RuleBlock {
    data class Text(val text: String) : RuleBlock
    data class Items(val items: List<RuleItem>) : RuleBlock
}

data class RuleItem(val text: String, val children: List<RuleItem>)

data class SignatureEntry(val userId: Int, val name: String, val signedAt: Long, val version: String, val hasImage: Boolean)

/** Regelwerk-Fassungen (SPEC 6.3) und Unterschriftenliste (SPEC 4). */
class RuleBook(private val app: App) {
    /**
     * Legt beim Start die Fassung 3.0 an (SPEC 6.3): in einer leeren Datenbank direkt, sonst als neue Hauptfassung,
     * wenn noch keine 3.x existiert. Ehrenregeln ab §14 werden übernommen, alle unterschreiben neu.
     */
    fun seed() = app.db.write {
        val latest = RuleVersions.selectAll().orderBy(RuleVersions.major to SortOrder.DESC, RuleVersions.minor to SortOrder.DESC)
            .limit(1).singleOrNull()
        if (latest != null && latest[RuleVersions.major] >= 3) return@write
        val base = RuleBook::class.java.getResourceAsStream("/regelwerk/3.0.md")!!.use { it.readBytes().decodeToString() }
        val honor = latest?.get(RuleVersions.textMarkdown)?.let { old ->
            val i = old.indexOf("## §14 ")
            if (i < 0) "" else "\n" + old.substring(i).trimEnd() + "\n"
        } ?: ""
        RuleVersions.insert {
            it[version] = "3.0"
            it[major] = 3
            it[minor] = 0
            it[textMarkdown] = base.trimEnd() + "\n" + honor
            it[validFrom] = app.clock.millis()
        }
    }

    /** Setzt die eingestellte Kartengröße in den Text ein (§3.4.1, `--stempelkarte`). */
    private fun withValues(text: String) = text.replace("{stempelkarte}", app.stampCard.toString())

    private fun toVersion(it: org.jetbrains.exposed.v1.core.ResultRow) = RuleVersion(
        it[RuleVersions.id], it[RuleVersions.version], withValues(it[RuleVersions.textMarkdown]), it[RuleVersions.validFrom],
        it[RuleVersions.major], it[RuleVersions.minor], it[RuleVersions.createdByRequestId],
    )

    /** Aktuelle Fassung. Nur innerhalb einer Transaktion: [currentInTx]. */
    fun current(): RuleVersion = app.db.read { currentInTx() }

    internal fun currentInTx(): RuleVersion =
        RuleVersions.selectAll().orderBy(RuleVersions.major to SortOrder.DESC, RuleVersions.minor to SortOrder.DESC)
            .limit(1).single().let(::toVersion)

    /** Alle Fassungen, neueste zuerst. */
    fun versions(): List<RuleVersion> = app.db.read {
        RuleVersions.selectAll().orderBy(RuleVersions.major to SortOrder.DESC, RuleVersions.minor to SortOrder.DESC).map(::toVersion)
    }

    fun version(v: String): RuleVersion? = app.db.read {
        RuleVersions.selectAll().where { RuleVersions.version eq v }.singleOrNull()?.let(::toVersion)
    }

    /**
     * Hängt eine angenommene Ehrenregel als nächsten Paragraphen (ab §14) an und legt eine neue Unterfassung an
     * (2.0, 2.1, … 2.9, 2.10; SPEC 6.3). Nur innerhalb einer Schreib-Transaktion. Liefert die ID der neuen Fassung.
     */
    internal fun appendHonorRule(title: String, text: String, requestId: Int): Int {
        val cur = currentInTx()
        // Rohtext mit Platzhaltern, damit die Kartengröße einstellbar bleibt.
        val raw = RuleVersions.selectAll().where { RuleVersions.id eq cur.id }.single()[RuleVersions.textMarkdown]
        val nextNo = maxOf(14, (cur.paragraphs.mapNotNull { it.no }.maxOrNull() ?: 13) + 1)
        // Zeilen, die wie Überschriften oder Listen aussehen, bleiben Text.
        val body = text.lines().joinToString("\n") { line ->
            line.trimEnd().replace(Regex("^#+\\s*"), "").replace(Regex("^(\\s*)(\\d+)\\."), "$1$2)")
        }.replace(Regex("\n{3,}"), "\n\n")
        val newText = raw.trimEnd() + "\n\n## §$nextNo ${title.trim()}\n\n" + body.trim() + "\n"
        val minor = cur.minor + 1
        return RuleVersions.insert {
            it[version] = "${cur.major}.$minor"
            it[major] = cur.major
            it[RuleVersions.minor] = minor
            it[textMarkdown] = newText
            it[validFrom] = app.clock.millis()
            it[createdByRequestId] = requestId
        }[RuleVersions.id]
    }

    /**
     * Muss die Person eine neue Hauptfassung unterschreiben? Ja, wenn sie vereidigt ist, aber noch keine Fassung der
     * aktuellen Hauptversion unterschrieben hat (SPEC 4, Neue Hauptfassung).
     */
    fun needsResign(u: nieserverwaltung.User): Boolean {
        if (!u.isSworn) return false
        return app.db.read {
            val cur = currentInTx()
            val majors = RuleVersions.selectAll().associate { it[RuleVersions.id] to it[RuleVersions.major] }
            Signatures.selectAll().where { Signatures.userId eq u.id }.none { majors[it[Signatures.ruleVersionId]] == cur.major }
        }
    }

    /** Unterschrift unter eine neue Hauptfassung. */
    fun signNewMajor(u: nieserverwaltung.User, png: ByteArray) {
        app.db.write {
            val cur = currentInTx()
            Signatures.insert {
                it[userId] = u.id
                it[ruleVersionId] = cur.id
                it[imagePng] = png
                it[signedAt] = app.clock.millis()
                it[kind] = "NEW_MAJOR"
            }
        }
    }

    fun signatures(): List<SignatureEntry> = app.db.read {
        val versions = RuleVersions.selectAll().associate { it[RuleVersions.id] to it[RuleVersions.version] }
        val names = Users.selectAll().associate { it[Users.id] to (it[Users.displayName] ?: it[Users.username]) }
        Signatures.selectAll().orderBy(Signatures.signedAt).map {
            SignatureEntry(
                it[Signatures.userId], names[it[Signatures.userId]] ?: "?", it[Signatures.signedAt],
                versions[it[Signatures.ruleVersionId]] ?: "?", it[Signatures.imagePng] != null,
            )
        }
    }

    fun signatureImage(userId: Int): ByteArray? = app.db.read {
        Signatures.selectAll().where { Signatures.userId eq userId }.orderBy(Signatures.signedAt, SortOrder.DESC)
            .firstNotNullOfOrNull { it[Signatures.imagePng] }
    }
}

/** Minimaler Parser für das Regelwerk-Markdown: `## §n Titel`, Absätze, nummerierte Listen (2 Ebenen). */
object RuleText {
    private val heading = Regex("""^##\s+(?:§(\d+)\s+)?(.+)$""")
    private val item = Regex("""^( *)\d+\.\s+(.+)$""")

    fun parse(md: String): List<RuleParagraph> {
        val result = mutableListOf<RuleParagraph>()
        var no: Int? = null
        var title: String? = null
        var blocks = mutableListOf<RuleBlock>()
        var items: MutableList<Pair<String, MutableList<RuleItem>>>? = null

        fun flushItems() {
            items?.let { list -> blocks.add(RuleBlock.Items(list.map { RuleItem(it.first, it.second) })) }
            items = null
        }

        fun flushParagraph() {
            flushItems()
            title?.let { result.add(RuleParagraph(no, it, blocks)) }
            blocks = mutableListOf()
        }

        for (line in md.lines()) {
            val h = heading.find(line)
            val i = item.find(line)
            when {
                h != null -> {
                    flushParagraph()
                    no = h.groupValues[1].toIntOrNull()
                    title = h.groupValues[2].trim()
                }
                i != null -> {
                    val indent = i.groupValues[1].length
                    val text = i.groupValues[2].trim()
                    val list = items ?: mutableListOf<Pair<String, MutableList<RuleItem>>>().also { items = it }
                    if (indent >= 2 && list.isNotEmpty()) list.last().second.add(RuleItem(text, emptyList()))
                    else list.add(text to mutableListOf())
                }
                line.isBlank() -> {}
                else -> {
                    flushItems()
                    blocks.add(RuleBlock.Text(line.trim()))
                }
            }
        }
        flushParagraph()
        return result
    }
}
