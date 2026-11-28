package nieserverwaltung

import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import nieserverwaltung.web.module
import org.slf4j.LoggerFactory
import java.nio.file.Path
import java.time.Clock
import kotlin.system.exitProcess

data class Config(
    val port: Int = 8080,
    val host: String = "0.0.0.0",
    val dataDir: Path = Path.of("data"),
    val help: Boolean = false,
    val version: Boolean = false,
) {
    companion object {
        val HELP = """
            Offizielle Nieserverwaltung

            Aufruf: java -jar nieserverwaltung.jar [Optionen]

              --port <zahl>        Port (Standard 8080)
              --host <adresse>     Adresse, an die der Server bindet (Standard 0.0.0.0;
                                   hinter einem Reverse-Proxy: 127.0.0.1)
              --data-dir <pfad>    Datenverzeichnis (Standard ./data, wird angelegt)
              --version            Version anzeigen
              --help               Diese Hilfe
        """.trimIndent()

        fun parse(args: Array<String>): Config {
            var c = Config()
            var i = 0
            fun value(name: String, inline: String?): String =
                inline ?: args.getOrNull(++i) ?: throw IllegalArgumentException("Für $name fehlt ein Wert.")
            while (i < args.size) {
                val a = args[i]
                val name = a.substringBefore('=')
                val inline = if ('=' in a) a.substringAfter('=') else null
                c = when (name) {
                    "--port" -> {
                        val p = value(name, inline).toIntOrNull()
                        if (p == null || p !in 1..65535) throw IllegalArgumentException("Ungültiger Port (erlaubt: 1 bis 65535).")
                        c.copy(port = p)
                    }
                    "--host" -> c.copy(host = value(name, inline).ifBlank { throw IllegalArgumentException("Leerer Host.") })
                    "--data-dir" -> c.copy(dataDir = Path.of(value(name, inline).ifBlank { throw IllegalArgumentException("Leeres Datenverzeichnis.") }))
                    "--help", "-h" -> c.copy(help = true)
                    "--version" -> c.copy(version = true)
                    else -> throw IllegalArgumentException("Unbekanntes Argument: $a")
                }
                i++
            }
            return c
        }
    }
}

fun main(args: Array<String>) {
    val config = try {
        Config.parse(args)
    } catch (e: IllegalArgumentException) {
        System.err.println(e.message)
        System.err.println()
        System.err.println(Config.HELP)
        exitProcess(2)
    }
    if (config.help) {
        println(Config.HELP)
        return
    }
    if (config.version) {
        println("Nieserverwaltung ${BuildConfig.VERSION}")
        return
    }
    val log = LoggerFactory.getLogger("nieserverwaltung")
    log.info("Offizielle Nieserverwaltung {} startet", BuildConfig.VERSION)
    val app = App(config.dataDir, Clock.systemUTC())
    app.bootstrap()?.let { pw ->
        log.warn("=== NIESERVERWALTUNG: Initialpasswort für 'admin': {} (bitte sofort ändern) ===", pw)
    }
    log.info("Datenverzeichnis: {}", config.dataDir.toAbsolutePath())
    embeddedServer(CIO, port = config.port, host = config.host) { module(app) }.start(wait = true)
}
