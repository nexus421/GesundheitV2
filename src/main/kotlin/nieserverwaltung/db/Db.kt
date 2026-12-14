package nieserverwaltung.db

import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.nio.file.Path
import java.security.MessageDigest
import java.sql.Connection
import java.sql.DriverManager
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * SQLite-Zugriff. Lesen parallel, Schreiben nacheinander (SPEC 10.4).
 */
class Db(file: Path) {
    private val url = "jdbc:sqlite:${file.toAbsolutePath()}"
    private val writeLock = ReentrantLock()

    init {
        DriverManager.getConnection(url).use { c ->
            c.createStatement().use { it.execute("PRAGMA journal_mode=WAL") }
            Migrator.migrate(c)
        }
    }

    val database: Database = Database.connect(
        url = url,
        driver = "org.sqlite.JDBC",
        setupConnection = { c ->
            c.createStatement().use { st ->
                st.execute("PRAGMA foreign_keys=ON")
                st.execute("PRAGMA busy_timeout=5000")
            }
        },
    )

    fun <T> read(block: JdbcTransaction.() -> T): T = transaction(database) { block() }

    fun <T> write(block: JdbcTransaction.() -> T): T = writeLock.withLock { transaction(database) { block() } }
}

/**
 * Kleiner Migrator: nummerierte SQL-Dateien aus `db/migration`, je in einer Transaktion,
 * Prüfsumme in `schema_version`. Bereits eingespielte Dateien dürfen sich nie ändern.
 */
object Migrator {
    /** Reihenfolge ist verbindlich. Neue Dateien nur hinten anhängen. */
    val FILES = listOf("V001__start.sql", "V002__stempelkarte.sql", "V003__vermerk.sql", "V004__zurueckgezogen.sql")

    fun migrate(c: Connection, files: List<Pair<String, String>> = FILES.map { it to load(it) }) {
        c.createStatement().use {
            it.execute(
                "CREATE TABLE IF NOT EXISTS schema_version (version INTEGER PRIMARY KEY, file TEXT NOT NULL, " +
                    "checksum TEXT NOT NULL, applied_at INTEGER NOT NULL)",
            )
        }
        val applied = mutableMapOf<Int, String>()
        c.createStatement().use { st ->
            st.executeQuery("SELECT version, checksum FROM schema_version").use { rs ->
                while (rs.next()) applied[rs.getInt(1)] = rs.getString(2)
            }
        }
        val autoCommit = c.autoCommit
        c.autoCommit = false
        try {
            for ((name, sql) in files) {
                val version = versionOf(name)
                val sum = sha256(sql)
                val known = applied[version]
                if (known != null) {
                    check(known == sum) { "Migration $name wurde nach dem Einspielen verändert (Prüfsumme weicht ab)." }
                    continue
                }
                try {
                    c.createStatement().use { st -> statements(sql).forEach { st.execute(it) } }
                    c.prepareStatement("INSERT INTO schema_version VALUES (?, ?, ?, ?)").use { ps ->
                        ps.setInt(1, version)
                        ps.setString(2, name)
                        ps.setString(3, sum)
                        ps.setLong(4, System.currentTimeMillis())
                        ps.executeUpdate()
                    }
                    c.commit()
                } catch (e: Exception) {
                    c.rollback()
                    throw IllegalStateException("Migration $name fehlgeschlagen: ${e.message}", e)
                }
            }
        } finally {
            c.autoCommit = autoCommit
        }
    }

    internal fun versionOf(name: String): Int =
        Regex("""^V(\d+)__.+\.sql$""").find(name)?.groupValues?.get(1)?.toInt()
            ?: error("Ungültiger Migrationsname: $name")

    internal fun statements(sql: String): List<String> =
        sql.lines()
            .map { line -> line.substringBefore("--") }
            .joinToString("\n")
            .split(';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    private fun load(name: String): String =
        Migrator::class.java.getResourceAsStream("/db/migration/$name")?.use { it.readBytes().decodeToString() }
            ?: error("Migration $name fehlt im JAR")

    private fun sha256(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
