package edu.rit.campus.backend.updater

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.jsoup.Jsoup
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Instant

val packageJson = edu.rit.campus.core.offlineJson
fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
fun stableId(value: String) = sha256(value.toByteArray()).take(20)
fun interface SourceClient { fun get(url: String): String }
@Serializable data class FetchEvidence(val url: String, val fetchedAt: String, val sha256: String, val file: String)

/** Only known public campus hosts; redirects are checked one hop at a time. No credentials. */
class PublicSourceClient(private val archive: Path) : SourceClient {
    private val cache = mutableMapOf<String, String>()
    private val evidence = mutableListOf<FetchEvidence>()
    init { Files.createDirectories(archive) }
    override fun get(url: String): String = cache.getOrPut(url) {
        var current = url
        var response: org.jsoup.Connection.Response? = null
        for (hop in 0..4) {
            validateSourceUrl(current)
            Thread.sleep(150) // Low-volume collection, never fan out hundreds of simultaneous requests.
            val r = Jsoup.connect(current).userAgent("RIT-MSD-CampusData/1.0 (educational offline campus information)")
                .timeout(20_000).maxBodySize(4_194_305).ignoreContentType(true).ignoreHttpErrors(true)
                .followRedirects(false).execute()
            if (r.statusCode() in 300..399) {
                current = URI(current).resolve(r.header("Location") ?: error("Redirect without location")).toString()
            } else { response = r; break }
        }
        val result = response ?: error("Too many redirects")
        check(result.statusCode() == 200) { "HTTP ${result.statusCode()} for $url" }
        val bytes = result.bodyAsBytes()
        check(bytes.isNotEmpty() && bytes.size <= 4_194_304) { "Empty or oversized source: $url" }
        val file = stableId(url) + ".source"
        Files.write(archive.resolve(file), bytes)
        evidence += FetchEvidence(url, Instant.now().toString(), sha256(bytes), file)
        Files.writeString(archive.resolve("manifest.json"), packageJson.encodeToString(evidence))
        result.body()
    }
}

fun validateSourceUrl(url: String) = edu.rit.campus.core.validateCampusSourceUrl(url)

/** Deterministic replay of a captured run, including an integrity check. No network fallback. */
class ReplaySourceClient(private val archive: Path) : SourceClient {
    private val entries = packageJson.decodeFromString<List<FetchEvidence>>(Files.readString(archive.resolve("manifest.json"))).associateBy { it.url }
    override fun get(url: String): String {
        val e = entries[url] ?: error("Source not in recording: $url")
        require(e.file == stableId(url) + ".source")
        val bytes = Files.readAllBytes(archive.resolve(e.file))
        check(sha256(bytes) == e.sha256) { "Recorded source checksum mismatch" }
        return bytes.toString(Charsets.UTF_8)
    }
}
