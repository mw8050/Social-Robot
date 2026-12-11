package edu.rit.campus.core

import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.time.Instant

const val MAX_PACKAGE_BYTES = 20_000_000

fun readPackageBytes(input: InputStream): ByteArray = readBoundedBytes(input, MAX_PACKAGE_BYTES)

fun readBoundedBytes(input: InputStream, limit: Int): ByteArray {
    require(limit > 0)
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    var count = 0
    while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        count += n
        require(count <= limit) { "Campus data file is too large" }
        output.write(buffer, 0, n)
    }
    return output.toByteArray()
}

fun parseOfflinePackage(bytes: ByteArray): OfflinePackage {
    require(bytes.isNotEmpty() && bytes.size <= MAX_PACKAGE_BYTES) { "Empty or oversized campus package" }
    return offlineJson.decodeFromString<OfflinePackage>(bytes.toString(Charsets.UTF_8)).also(::validatePackage)
}

data class SavedCampusData(val bundle: OfflinePackage, val origin: String, val notice: String? = null)

/** A single-process store. The active JSON is the transaction boundary; never clear it before import. */
class OfflineStorage(private val directory: Path, private val seed: () -> InputStream) {
    private val current = directory.resolve("campus-data.json")
    private val backup = directory.resolve("campus-data.previous.json")
    init { Files.createDirectories(directory) }

    private fun read(path: Path): OfflinePackage = Files.newInputStream(path).use { parseOfflinePackage(readPackageBytes(it)) }

    @Synchronized fun load(): SavedCampusData {
        if (Files.exists(current)) {
            runCatching { read(current) }.getOrNull()?.let { return SavedCampusData(it, "Saved on this tablet") }
        }
        if (Files.exists(backup)) {
            runCatching { read(backup) }.getOrNull()?.let {
                return SavedCampusData(it, "Previous saved copy", "The newest saved file could not be read. Showing the previous usable copy.")
            }
        }
        val bundled = seed().use { parseOfflinePackage(readPackageBytes(it)) }
        val notice = if (Files.exists(current) || Files.exists(backup)) "Saved data could not be read. Showing the included campus snapshot." else null
        return SavedCampusData(bundled, "Included campus snapshot", notice)
    }

    @Synchronized fun install(bytes: ByteArray): SavedCampusData {
        val next = parseOfflinePackage(bytes)
        val old = load().bundle
        // An old download or an empty failed section must not erase a newer usable section.
        old.datasets.filter { it.records.isNotEmpty() }.forEach { section ->
            val replacement = next.datasets.single { it.id == section.id }
            require(replacement.records.isNotEmpty() || section.id in setOf("events", "shuttle_notices")) { "The file would clear saved ${section.id} data" }
            require(replacement.status != "unavailable") { "The file would remove saved ${section.id} data" }
            require(replacement.lastSuccessAt != null && Instant.parse(replacement.lastSuccessAt) >= Instant.parse(section.lastSuccessAt)) {
                "The file contains older ${section.id} data"
            }
        }
        val pending = directory.resolve("campus-data.pending")
        Files.write(pending, bytes)
        read(pending)
        // Do not replace a valid backup with a corrupt active file during recovery.
        if (Files.exists(current) && runCatching { read(current) }.isSuccess) Files.copy(current, backup, REPLACE_EXISTING)
        Files.move(pending, current, ATOMIC_MOVE, REPLACE_EXISTING)
        return SavedCampusData(next, "Saved on this tablet")
    }
}

fun OfflinePackage.dataset(id: String): OfflineDataset = datasets.single { it.id == id }

/** Preserve the PDF and visit-list UI while replacing its tiny demo directory with public records. */
fun OfflinePackage.asDirectoryCatalog(resources: List<CampusResource>): CampusCatalog = CampusCatalog(
    isDemo = false, snapshotDate = generatedAt.take(10),
    places = offlineRecords<CampusPlaceRecord>(dataset("places")).map { p ->
        Place(p.id, p.name, p.abbreviation.ifBlank { p.buildingNumber.ifBlank { "RIT" } },
            if ("Buildings" in p.categories) "Buildings" else "Dining",
            listOfNotNull(p.buildingNumber.takeIf(String::isNotBlank)?.let { "Building $it" },
                p.abbreviation.takeIf(String::isNotBlank)).joinToString(" · ").ifBlank { "Published on RIT’s campus map" },
            listOf(p.buildingNumber) + p.categories)
    }, dining = emptyList(), shuttles = emptyList(), resources = resources,
)

fun OfflineDataset.needsRefresh(now: Instant): Boolean = status in setOf("retained", "unavailable") ||
    (status == "partial" && id != "menus") || (refreshAfter?.let { !Instant.parse(it).isAfter(now) } ?: true)
