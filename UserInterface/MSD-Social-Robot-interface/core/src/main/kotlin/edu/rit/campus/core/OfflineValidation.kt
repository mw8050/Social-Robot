package edu.rit.campus.core

import kotlinx.serialization.json.*
import java.net.URI
import java.time.Instant
import java.time.LocalDate

val offlineJson = Json { prettyPrint = true; encodeDefaults = true; ignoreUnknownKeys = true }

fun validateCampusSourceUrl(url: String) {
    val uri = URI(url)
    require(uri.scheme == "https" && uri.userInfo == null && uri.port in listOf(-1, 443) &&
        uri.host in setOf("www.rit.edu", "maps.rit.edu", "clic.rit.edu")) { "Unapproved source URL" }
}

/** Package times are normalized to 00:00–23:59; midnight belongs in the explicit day offset. */
fun offlineClockMinutes(text: String): Int {
    require(Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]").matches(text)) { "Invalid normalized time" }
    return text.take(2).toInt() * 60 + text.takeLast(2).toInt()
}

val datasetIds = listOf("places", "dining_locations", "dining_hours", "menus", "shuttles", "shuttle_notices", "events", "academic_calendar")

/** Deliberately strict package boundary; future import and tablet sync should reuse these checks. */
fun validatePackage(bundle: OfflinePackage) {
    require(bundle.schemaVersion == 2 && bundle.timezone == "America/New_York") { "Unsupported offline package" }
    Instant.parse(bundle.generatedAt)
    require(bundle.datasets.map { it.id }.toSet() == datasetIds.toSet() && bundle.datasets.size == datasetIds.size)
    bundle.datasets.forEach(::validateDataset)
}

fun validateDataset(section: OfflineDataset) {
        require(section.id in datasetIds)
        require(section.status in setOf("ok", "partial", "retained", "unavailable"))
        Instant.parse(section.attemptedAt)
        section.lastSuccessAt?.let(Instant::parse); section.refreshAfter?.let(Instant::parse)
        section.coverageStart?.let(LocalDate::parse); section.coverageEnd?.let(LocalDate::parse)
        val coverageStart = section.coverageStart; val coverageEnd = section.coverageEnd
        if (coverageStart != null && coverageEnd != null) require(coverageStart <= coverageEnd)
        require(section.records.size <= 20_000)
        val ids = section.records.map { it.jsonObject["id"]?.jsonPrimitive?.content.orEmpty() }
        require(ids.all { it.isNotBlank() } && ids.distinct().size == ids.size) { "Duplicate/empty IDs in ${section.id}" }
        if (section.status == "unavailable") require(section.records.isEmpty())
        if (section.records.isNotEmpty()) require(section.lastSuccessAt != null)
        section.sources.forEach(::validateCampusSourceUrl)
        when (section.id) {
            "places" -> offlineRecords<CampusPlaceRecord>(section).forEach {
                require(it.latitude in 42.5..43.5 && it.longitude in -78.0..-77.0)
                require(it.name.isNotBlank()); validateCampusSourceUrl(it.sourceUrl)
            }
            "dining_locations" -> offlineRecords<PublishedDiningLocation>(section).forEach { require(it.name.isNotBlank()); validateCampusSourceUrl(it.sourceUrl) }
            "dining_hours" -> offlineRecords<PublishedHours>(section).forEach {
                LocalDate.parse(it.date); require(it.availability in setOf("published", "closed", "unknown"))
                if (it.availability == "closed") require(it.periods.isEmpty())
                if (it.availability == "published") require(it.periods.isNotEmpty())
                it.periods.forEach { p ->
                    require(p.closeDayOffset in 0..1)
                    val duration = offlineClockMinutes(p.close) + 1440 * p.closeDayOffset - offlineClockMinutes(p.open)
                    require(duration in 1..1440) { "Invalid dining interval" }
                }
                it.visitingChefs.forEach { c -> require(c.name.isNotBlank()); offlineClockMinutes(c.start); offlineClockMinutes(c.end) }
                validateCampusSourceUrl(it.sourceUrl)
            }
            "menus" -> offlineRecords<MenuCoverage>(section).forEach { require(it.availability == "unavailable"); validateCampusSourceUrl(it.sourceUrl) }
            "shuttles" -> offlineRecords<PublishedShuttle>(section).forEach {
                require(it.serviceGroup in setOf("weekday", "weekend", "break") && it.stops.isNotEmpty() && it.trips.isNotEmpty() && it.stops.all(String::isNotBlank) && it.name.isNotBlank())
                it.trips.forEach { trip ->
                    require(trip.size == it.stops.size)
                    val minutes = trip.filterNotNull().map { t -> require(t.dayOffset in 0..1); offlineClockMinutes(t.time) + 1440 * t.dayOffset }
                    require(minutes.isNotEmpty() && minutes.zipWithNext().all { (a,b) -> a <= b })
                }
                validateCampusSourceUrl(it.sourceUrl)
            }
            "events" -> offlineRecords<CampusEvent>(section).forEach { require(it.title.isNotBlank()); require(!LocalDate.parse(it.endDate).isBefore(LocalDate.parse(it.startDate))); validateCampusSourceUrl(it.sourceUrl) }
            "academic_calendar" -> offlineRecords<AcademicDate>(section).forEach { require(it.dates.isNotEmpty()); it.dates.forEach(LocalDate::parse); require(it.dates.zipWithNext().all { (a,b) -> a <= b }); validateCampusSourceUrl(it.sourceUrl) }
            "shuttle_notices" -> offlineRecords<ShuttleNotice>(section).forEach { it.dates.forEach(LocalDate::parse); validateCampusSourceUrl(it.sourceUrl) }
        }
}
inline fun <reified T> offlineRecords(section: OfflineDataset): List<T> = offlineJson.decodeFromString(section.records.toString())

