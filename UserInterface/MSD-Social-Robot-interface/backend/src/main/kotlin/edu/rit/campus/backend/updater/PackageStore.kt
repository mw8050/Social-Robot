package edu.rit.campus.backend.updater

import edu.rit.campus.core.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.*
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption.*
import java.time.Instant
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId

class PackageStore(val directory: Path) {
    init { Files.createDirectories(directory) }
    fun load(): OfflinePackage? {
        val file = directory.resolve("campus-data.json")
        if (!Files.exists(file)) return null
        val bytes = Files.readAllBytes(file); require(bytes.size <= 20_000_000)
        return packageJson.decodeFromString<OfflinePackage>(bytes.toString(Charsets.UTF_8)).also(::validatePackage)
    }
    fun <T> locked(action: () -> T): T = FileChannel.open(directory.resolve("update.lock"), CREATE, WRITE).use { channel ->
        val lock = channel.tryLock() ?: error("Another campus update is running")
        lock.use { action() }
    }
    fun publish(bundle: OfflinePackage) {
        validatePackage(bundle)
        val bytes = packageJson.encodeToString(bundle).toByteArray()
        require(bytes.size <= 20_000_000)
        // Read-back validation before replacing the authoritative single package file.
        val staging = directory.resolve("campus-data.pending")
        Files.write(staging, bytes)
        validatePackage(packageJson.decodeFromString(Files.readString(staging)))
        val target = directory.resolve("campus-data.json")
        if (Files.exists(target)) Files.copy(target, directory.resolve("campus-data.previous.json"), REPLACE_EXISTING)
        Files.move(staging, target, ATOMIC_MOVE, REPLACE_EXISTING)
        Files.writeString(directory.resolve("campus-data.sha256"), sha256(bytes) + "  campus-data.json\n")
        Files.writeString(directory.resolve("update-report.md"), report(bundle))
    }
}

/** A partial refresh retains the whole last usable section, including its original freshness. */
fun refreshDataset(id: String, old: OfflineDataset?, now: Instant, collect: () -> Collected): OfflineDataset = try {
    val result = collect()
    if (id !in setOf("events", "shuttle_notices", "dining_hours") && old != null && old.records.size >= 10)
        check(result.records.size >= old.records.size * 0.75) { "Unexpected drop in source coverage; keeping previous data for review" }
    if (!result.complete && id != "menus" && old != null && old.records.isNotEmpty())
        error("Incomplete refresh: " + result.warnings.joinToString("; ").take(250))
    OfflineDataset(id, if (result.complete) "ok" else "partial", now.toString(), now.toString(),
        now.plus(Duration.ofDays(if (id in setOf("places", "academic_calendar")) 7 else 1)).toString(),
        result.from, result.through, result.sources.distinct(), result.warnings, result.records).also(::validateDataset)
} catch (e: Exception) {
    if(e is InterruptedException || Thread.currentThread().isInterrupted) { Thread.currentThread().interrupt(); throw e }
    val warning = "Update failed: ${e.message?.take(300) ?: e.javaClass.simpleName}"
    if (old != null && old.records.isNotEmpty()) old.copy(status = "retained", attemptedAt = now.toString(), warnings = (old.warnings + warning).distinct().takeLast(30))
    else OfflineDataset(id, "unavailable", now.toString(), sources = emptyList(), warnings = listOf(warning))
}

fun updatePackage(client: SourceClient, previous: OfflinePackage?, now: Instant,
                  selected: Set<String> = datasetIds.toSet(), progress: (String) -> Unit = {}): OfflinePackage {
    require(selected.isNotEmpty() && datasetIds.containsAll(selected)) { "Unknown or empty dataset selection" }
    require(previous != null || selected == datasetIds.toSet()) { "Run a full collection before selecting individual datasets" }
    previous?.let(::validatePackage)
    val c = CampusCollectors(client, now.atZone(ZoneId.of("America/New_York")).toLocalDate())
    val jobs = linkedMapOf<String, () -> Collected>(
        "places" to c::places, "dining_locations" to c::diningLocations, "dining_hours" to c::diningHours,
        "menus" to c::menus, "shuttles" to c::shuttles, "shuttle_notices" to c::notices,
        "events" to c::events, "academic_calendar" to c::academicCalendar,
    )
    val sections = jobs.map { (id, collect) ->
        val old = previous?.datasets?.find { it.id == id }
        if (id !in selected) return@map old!!
        progress("Collecting $id…")
        val section = refreshDataset(id, old, now, collect)
        progress("${section.id}: ${section.status}, ${section.records.size} records")
        section
    }
    return OfflinePackage(generatedAt = now.toString(), datasets = sections).also(::validatePackage)
}

fun report(bundle: OfflinePackage): String = buildString {
    appendLine("# Campus data update")
    appendLine("Generated: ${bundle.generatedAt}. Display timezone: ${bundle.timezone}.")
    appendLine("\nThis is source-derived campus information, not live arrivals, inventory, navigation, or an AI service.\n")
    appendLine("| Dataset | Result | Records | Last successful collection | Dates covered |")
    appendLine("|---|---|---:|---|---|")
    bundle.datasets.forEach { s ->
        appendLine("| ${s.id} | ${s.status} | ${s.records.size} | ${s.lastSuccessAt ?: "Never"} | ${s.coverageStart ?: "Source-defined"} – ${s.coverageEnd ?: "see records"} |")
    }
    bundle.datasets.forEach { s -> if (s.warnings.isNotEmpty()) {
        appendLine("\n## ${s.id}\n")
        s.warnings.forEach { appendLine("- ${it.replace('\n', ' ')}") }
    } }
}
