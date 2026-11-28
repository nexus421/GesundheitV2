package nieserverwaltung.security

import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Clock
import java.time.Duration
import java.util.*
import java.util.concurrent.ConcurrentHashMap

/**
 * Argon2id (Bouncy Castle) im PHC-Format, SPEC 10.4.
 */
object Passwords {
    const val MEMORY_KIB = 19_456
    const val ITERATIONS = 2
    const val PARALLELISM = 1
    private const val SALT_BYTES = 16
    private const val HASH_BYTES = 32
    private val b64e = Base64.getEncoder().withoutPadding()
    private val b64d = Base64.getDecoder()

    /** Für unbekannte Benutzernamen: gleich viel Rechenzeit wie bei einem echten Vergleich. */
    val DUMMY_HASH: String by lazy { hash("kein-echtes-passwort-${Tokens.random(8)}") }

    fun hash(password: String): String {
        val salt = ByteArray(SALT_BYTES).also { Tokens.rng.nextBytes(it) }
        val out = derive(password, salt, MEMORY_KIB, ITERATIONS, PARALLELISM, HASH_BYTES)
        return "\$argon2id\$v=19\$m=$MEMORY_KIB,t=$ITERATIONS,p=$PARALLELISM\$${b64e.encodeToString(salt)}\$${b64e.encodeToString(out)}"
    }

    fun verify(password: String, stored: String): Boolean {
        val p = parse(stored) ?: return false
        val out = derive(password, p.salt, p.m, p.t, p.p, p.hash.size)
        return MessageDigest.isEqual(out, p.hash)
    }

    fun needsRehash(stored: String): Boolean {
        val p = parse(stored) ?: return true
        return p.m < MEMORY_KIB || p.t < ITERATIONS || p.p != PARALLELISM
    }

    private class Parsed(val m: Int, val t: Int, val p: Int, val salt: ByteArray, val hash: ByteArray)

    private fun parse(s: String): Parsed? {
        val parts = s.split('$')
        // ["", "argon2id", "v=19", "m=..,t=..,p=..", salt, hash]
        if (parts.size != 6 || parts[1] != "argon2id" || parts[2] != "v=19") return null
        val params = parts[3].split(',').associate { kv -> kv.substringBefore('=') to kv.substringAfter('=').toIntOrNull() }
        val m = params["m"] ?: return null
        val t = params["t"] ?: return null
        val p = params["p"] ?: return null
        return runCatching { Parsed(m, t, p, b64d.decode(parts[4]), b64d.decode(parts[5])) }.getOrNull()
    }

    private fun derive(password: String, salt: ByteArray, m: Int, t: Int, p: Int, len: Int): ByteArray {
        val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withMemoryAsKB(m)
            .withIterations(t)
            .withParallelism(p)
            .withSalt(salt)
            .build()
        val gen = Argon2BytesGenerator()
        gen.init(params)
        val out = ByteArray(len)
        gen.generateBytes(password.toCharArray(), out)
        return out
    }
}

object Tokens {
    val rng = SecureRandom()
    private const val ALNUM = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"

    /** 256 Bit, URL-sicher. */
    fun session(): String = ByteArray(32).also { rng.nextBytes(it) }
        .let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }

    fun sha256(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    /** Lesbares Passwort ohne verwechselbare Zeichen (0/O, 1/l/I). */
    fun random(length: Int): String = buildString { repeat(length) { append(ALNUM[rng.nextInt(ALNUM.length)]) } }
}

/**
 * Login-Bremse, SPEC 10.5: 5 Fehlversuche je Benutzername in 15 Minuten -> 15 Minuten Sperre.
 * Je IP gilt eine höhere Grenze (30), damit ein Büro hinter einer gemeinsamen IP nicht durch
 * eine einzelne Person ausgesperrt wird. Nur im Speicher; ein Neustart setzt zurück.
 */
class LoginThrottle(
    private val clock: Clock,
    private val maxFailures: Int = 5,
    private val maxFailuresPerIp: Int = 30,
    private val window: Duration = Duration.ofMinutes(15),
) {
    private val failures = ConcurrentHashMap<String, MutableList<Long>>()

    fun isBlocked(username: String, ip: String): Boolean =
        recent(userKey(username)).size >= maxFailures || recent(ipKey(ip)).size >= maxFailuresPerIp

    fun recordFailure(username: String, ip: String) {
        val now = clock.millis()
        for (key in listOf(userKey(username), ipKey(ip))) {
            failures.compute(key) { _, list -> (list ?: mutableListOf()).also { it.add(now) } }
        }
    }

    fun recordSuccess(username: String) {
        failures.remove(userKey(username))
    }

    private fun recent(key: String): List<Long> {
        val cutoff = clock.millis() - window.toMillis()
        val list = failures.computeIfPresent(key) { _, l -> l.apply { removeIf { it < cutoff } }.takeIf { it.isNotEmpty() } }
        return list ?: emptyList()
    }

    private fun userKey(u: String) = "u:" + u.trim().lowercase()
    private fun ipKey(ip: String) = "ip:$ip"
}
