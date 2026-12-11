package edu.rit.campus.backend.updater

import edu.rit.campus.core.*
import java.nio.file.Path
import java.time.Instant
import kotlin.system.exitProcess

fun updaterOptions(args: Array<String>): Map<String,String> {
    val result = linkedMapOf<String,String>()
    var index = 0
    while (index < args.size) {
        val key = args[index++]
        require(key in setOf("--output", "--replay", "--at", "--only", "--due")) { "Unknown option: $key" }
        require(key !in result) { "Duplicate option: $key" }
        result[key] = if (key == "--due") "true" else {
            require(index < args.size && !args[index].startsWith("--")) { "Missing value for $key" }
            args[index++]
        }
    }
    require(result["--at"] == null || result["--replay"] != null) { "--at is only for deterministic replay" }
    require(result["--only"] == null || result["--due"] == null) { "Choose --only or --due, not both" }
    return result
}

fun dueDatasetIds(previous: OfflinePackage?, now: Instant): Set<String> = previous?.datasets
    ?.filter { it.needsRefresh(now) }?.map { it.id }?.toSet() ?: datasetIds.toSet()

fun main(args: Array<String>) {
    try {
        val options = updaterOptions(args)
        val requested = options["--only"]?.split(',')?.map(String::trim)?.toSet() ?: datasetIds.toSet()
        require(requested.isNotEmpty() && datasetIds.containsAll(requested)) { "Unknown or empty dataset selection" }
        val now = options["--at"]?.let(Instant::parse) ?: Instant.now()
        val output = Path.of(options["--output"] ?: "data/generated").toAbsolutePath()
        val store = PackageStore(output)
        var published = false
        val result = store.locked {
            val previous = store.load() // A corrupt existing package must never be silently overwritten.
            val selected = if (options.containsKey("--due")) dueDatasetIds(previous, now) else requested
            if (selected.isEmpty()) { println("No campus datasets are due. Saved timestamps and files are unchanged."); return@locked previous!! }
            val client = options["--replay"]?.let { ReplaySourceClient(Path.of(it)) }
                ?: PublicSourceClient(output.resolve("recordings").resolve(now.toString().replace(':', '-')))
            val bundle = updatePackage(client, previous, now, selected, ::println)
            store.publish(bundle)
            published = true
            bundle
        }
        if (published) println("Saved $output/campus-data.json and update-report.md")
        // Menu unavailability is a known capability gap, separately reported; operational failures are nonzero.
        if (result.datasets.any { it.status in setOf("retained", "unavailable") || (it.id != "menus" && it.status == "partial") }) exitProcess(2)
    } catch (e: Exception) {
        System.err.println("Campus update not published: ${e.message}")
        exitProcess(1)
    }
}
