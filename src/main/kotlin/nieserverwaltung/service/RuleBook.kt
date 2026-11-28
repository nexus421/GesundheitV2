package nieserverwaltung.service

import nieserverwaltung.App
import nieserverwaltung.db.RuleVersions
import nieserverwaltung.db.Signatures
import nieserverwaltung.db.Users
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll

data class RuleVersion(val id: Int, val version: String, val text: String, val validFrom: Long) {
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
    fun seed() = app.db.write {
        if (RuleVersions.selectAll().empty()) {
            val text = RuleBook::class.java.getResourceAsStream("/regelwerk/2.0.md")!!.use { it.readBytes().decodeToString() }
            RuleVersions.insert {
                it[version] = "2.0"
                it[major] = 2
                it[minor] = 0
                it[textMarkdown] = text
                it[validFrom] = app.clock.millis()
            }
        }
    }

    fun current(): RuleVersion = app.db.read {
        RuleVersions.selectAll().orderBy(RuleVersions.major to SortOrder.DESC, RuleVersions.minor to SortOrder.DESC)
            .limit(1).single().let {
                RuleVersion(it[RuleVersions.id], it[RuleVersions.version], it[RuleVersions.textMarkdown], it[RuleVersions.validFrom])
            }
    }

    fun signatures(): List<SignatureEntry> = app.db.read {
        val versions = RuleVersions.selectAll().associate { it[RuleVersions.id] to it[RuleVersions.version] }
        val names = Users.selectAll().associate { it[Users.id] to (it[Users.displayName] ?: it[Users.username]) }
        Signatures.selectAll().where { Signatures.kind eq "SWORN" }.orderBy(Signatures.signedAt).map {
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
