package edu.rit.campus.backend

import edu.rit.campus.backend.updater.*
import edu.rit.campus.core.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDate
import kotlin.test.*

class UpdaterTest {
    private val date = LocalDate.of(2026, 10, 27)
    private val now = Instant.parse("2026-10-27T16:00:00Z")
    private fun fixture(name: String) = javaClass.getResource("/updater/$name")!!.readText()
    private fun collectors() = CampusCollectors(SourceClient { url -> when(url) {
        HOURS_PAGE -> fixture("hours.html")
        MAP_PAGE -> fixture("maps.html")
        SHUTTLES_PAGE -> fixture("shuttles.html")
        else -> error("Unexpected request: $url")
    } }, date)
    private fun hours() = parseDiningHours(fixture("hours-api.json"), collectors().diningLinks().associateBy { it.legacyId }, LocalDate.parse("2026-10-25"), "https://clic.rit.edu/api/v4/locations/hours/week?date=2026-10-25")

    @Test fun realMapContainsBuildingsAndSourcePositions() {
        val places = packageJson.decodeFromString<List<CampusPlaceRecord>>(collectors().places().records.toString())
        assertTrue(places.count { "Buildings" in it.categories } >= 90)
        val library = places.single { it.name == "Wallace Library" }
        assertEquals("WAL", library.abbreviation)
        assertEquals("bounding-box-center", library.positionKind)
        assertTrue(library.longitude in -77.68..-77.67)
        assertTrue(places.any { it.mapObjectId == "2894" }) // Loaded Latke is categorized as Restaurants.
        assertTrue(places.any { it.mapObjectId == "2907" }) // Petals at RIT Inn.
    }
    @Test fun changedMapFormatIsRejected() {
        assertFails { mapFeatures("<html>Temporarily unavailable</html>") }
        assertFails { mapFeatures("streamController.enqueue(\"[{\\\"_1\\\":0},\\\"loop\\\"]\");") }
    }
    @Test fun diningHoursAreJoinedByLegacyIdNotSimilarNames() {
        val values = hours()
        assertEquals(19 * 7, values.size)
        assertTrue(values.any { it.locationId == "dining-37" }) // public page Java's, service Java Wally's
        assertTrue(values.any { it.visitingChefs.isNotEmpty() })
    }
    private fun assertCollectionInterrupted(action:()->Unit) {
        try {
            assertFailsWith<InterruptedException> { action() }
            assertTrue(Thread.currentThread().isInterrupted)
        } finally { Thread.interrupted() } // Do not leak the test's interrupt into the test runner.
    }
    @Test fun diningDetailInterruptionStopsBeforeTheNextLocation() {
        var details=0
        val collector=CampusCollectors(SourceClient { url ->
            if(url==HOURS_PAGE)fixture("hours.html") else { details++;throw InterruptedException("Stopped") }
        },date)
        assertCollectionInterrupted { collector.diningLocations() }
        assertEquals(1,details)
    }
    @Test fun menuDetailInterruptionIsNotConvertedIntoMissingCoverage() {
        var details=0
        val collector=CampusCollectors(SourceClient { url ->
            if(url==HOURS_PAGE)fixture("hours.html") else { details++;throw InterruptedException("Stopped") }
        },date)
        assertCollectionInterrupted { collector.menus() }
        assertEquals(1,details)
    }
    @Test fun secondWeekInterruptionIsNotConvertedIntoPartialHours() {
        val collector=CampusCollectors(SourceClient { url -> when {
            url==HOURS_PAGE -> fixture("hours.html")
            url.endsWith("2026-10-25") -> fixture("hours-api.json")
            else -> throw InterruptedException("Stopped")
        } },date)
        assertCollectionInterrupted { collector.diningHours() }
    }
    @Test fun eventDetailInterruptionStopsBeforeTheNextEvent() {
        var details=0
        val collector=CampusCollectors(SourceClient { url ->
            if(url==EVENTS_PAGE) "<div class='views-field-title'><a href='/events/first'>First</a><a href='/events/second'>Second</a></div>"
            else { details++;throw InterruptedException("Stopped") }
        },date)
        assertCollectionInterrupted { collector.events() }
        assertEquals(1,details)
    }
    @Test fun overnightHoursAnd24HourLocationsArePreserved() {
        val values = hours()
        val corner = values.single { it.locationId == "dining-27" && it.date == "2026-10-26" }.periods.single()
        assertEquals("00:00", corner.close)
        assertEquals(1, corner.closeDayOffset)
        val bytes = values.single { it.locationId == "dining-481" && it.date == "2026-10-27" }.periods.single()
        assertEquals(bytes.open, bytes.close)
        assertEquals(1, bytes.closeDayOffset)
    }
    @Test fun wrongWeekAndMissingLocationsCannotOverwriteHours() {
        val expected = collectors().diningLinks().associateBy { it.legacyId }
        assertFails { parseDiningHours(fixture("hours-api.json"), expected, LocalDate.parse("2026-11-01"), HOURS_PAGE) }
        val root = packageJson.parseToJsonElement(fixture("hours-api.json")).jsonObject
        val incomplete = JsonObject(root + ("locations" to JsonArray(root.array("locations").drop(1))))
        assertFails { parseDiningHours(incomplete.toString(), expected, LocalDate.parse("2026-10-25"), HOURS_PAGE) }
    }
    @Test fun missingActiveScheduleMeansUnknownNotClosed() {
        val root = packageJson.parseToJsonElement(fixture("hours-api.json")).jsonObject
        val locations = root.array("locations").map { JsonObject(it.jsonObject + ("active_schedule" to JsonNull)) }
        val values = parseDiningHours(JsonObject(root + ("locations" to JsonArray(locations))).toString(), collectors().diningLinks().associateBy { it.legacyId }, LocalDate.parse("2026-10-25"), HOURS_PAGE)
        assertTrue(values.all { it.availability == "unknown" })
    }
    @Test fun realWeekendTimetableKeepsStopOrderAndTrips() {
        val route = parseShuttle(fixture("retail.html"), "https://www.rit.edu/parking/12-retail-shuttle", "Fall 2026 Shuttle Schedule", "weekend")
        assertEquals(11, route.stops.size)
        assertEquals("South Town Plaza", route.stops.first())
        assertEquals(17, route.trips.size)
        assertEquals(StopTime("23:50",0),route.trips.last().last())
        assertEquals("weekend", route.serviceGroup)
    }
    private fun table(a: String, b: String) = "<h1>Test route</h1><table><thead><tr><th>A</th><th>B</th></tr></thead><tbody><tr><td>$a</td><td>$b</td></tr></tbody></table>"
    @Test fun shuttleMidnightDoesNotChangeTheServiceDay() {
        val route = parseShuttle(table("11:55 pm", "12:10 am"), "https://www.rit.edu/parking/1-test", "Fall 2026", "weekday")
        assertEquals(StopTime("00:10",1), route.trips.single().last())
    }
    @Test fun shuttleMalformedTimesAndColumnsFailClosed() {
        assertFails { parseShuttle(table("8:00 am", "7:50 am"), SHUTTLES_PAGE, "Fall 2026", "weekday") }
        assertFails { parseShuttle(table("8:00 am", "8:65 am"), SHUTTLES_PAGE, "Fall 2026", "weekday") }
        assertFails { parseShuttle(table("8:00 am", "8:10 am").replace("<th>B</th>", ""), SHUTTLES_PAGE, "Fall 2026", "weekday") }
        val terminal = parseShuttle(table("8:00 am", "8:10 am").replace("<td>8:10 am</td>", ""), SHUTTLES_PAGE, "Fall 2026", "weekday")
        assertNull(terminal.trips.single().last())
    }
    @Test fun routeIndexIncludesWeekdayWeekendAndBreakGroups() {
        val links = collectors().shuttleLinks()
        assertEquals(15, links.size)
        assertEquals(setOf("weekday", "weekend", "break"), links.map { it.third }.toSet())
    }
    @Test fun calendarHandlesYearRolloverAndNonconsecutiveExamDays() {
        assertEquals(listOf("2026-12-31", "2027-01-01", "2027-01-02"), calendarDates("Dec. 31 - Jan. 2", 2026).map { it.toString() })
        assertEquals(6, calendarDates("Dec. 9,10,11,14,15,16", 2026).size)
        assertFails { calendarDates("Someday soon", 2026) }
    }
    @Test fun realAcademicCalendarKeepsDateRangesAndTerms() {
        val dates = parseAcademic(fixture("calendar.html"))
        val thanksgiving = dates.single { it.description.startsWith("Thanksgiving Holiday") }
        assertEquals(listOf("2026-11-26", "2026-11-27"), thanksgiving.dates)
        assertTrue(dates.any { "2027-01-10" in it.dates })
    }
    @Test fun recurringEventsAreSeparateOccurrencesWithAudience() {
        val events = parseEvents(fixture("event-detail.html"), "https://www.rit.edu/events/cet-donuts-student-senator-fall2026")
        assertEquals(8, events.size)
        assertEquals(events.size, events.map { it.id }.distinct().size)
        assertEquals("Open to the Public", events.first().audience)
        assertTrue(events.all { "Engineering Technology Hall" in it.location })
        assertEquals("2026-10-27", events[2].startDate)
    }
    @Test fun eventsWithoutDatesAreNotAssignedToday() {
        assertFails { parseEvents("<h1>Undated event</h1>", EVENTS_PAGE) }
    }
    private fun previous(): OfflinePackage = OfflinePackage(generatedAt=now.minusSeconds(86400).toString(), datasets=datasetIds.map { id ->
        if (id=="places") OfflineDataset(id,"ok",now.minusSeconds(86400).toString(),now.minusSeconds(86400).toString(),
            sources=listOf(MAP_PAGE),records=collectors().places().records)
        else OfflineDataset(id,"unavailable",now.minusSeconds(86400).toString(),sources=emptyList())
    })
    @Test fun failedRefreshPreservesPreviousDataAndOriginalFreshness() {
        val old = previous()
        val next = updatePackage(SourceClient { error("offline") }, old, now)
        val place = next.datasets.first()
        assertEquals("retained",place.status)
        assertEquals(old.datasets.first().records,place.records)
        assertEquals(old.datasets.first().lastSuccessAt,place.lastSuccessAt)
        assertEquals(now.toString(),place.attemptedAt)
        assertEquals("unavailable",next.datasets[1].status)
    }
    @Test fun incompleteRefreshKeepsOriginalFreshnessAndCoverage() {
        val old = previous().datasets.first().copy(coverageStart="2026-10-01", coverageEnd="2026-10-31")
        val next = refreshDataset("places", old, now) {
            Collected(old.records, old.sources, listOf("One source was missing"), complete=false)
        }
        assertEquals("retained", next.status)
        assertEquals(old.lastSuccessAt, next.lastSuccessAt)
        assertEquals(old.coverageEnd, next.coverageEnd)
        assertEquals(old.records, next.records)
    }
    @Test fun malformedNewSectionDoesNotInvalidateOtherDatasets() {
        val old = previous().datasets.first()
        val next = refreshDataset("places", old, now) {
            Collected(JsonArray(old.records + old.records.first()), old.sources)
        }
        assertEquals("retained", next.status)
        assertEquals(old.records, next.records)
    }
    @Test fun targetedRefreshLeavesUnselectedSectionsUntouched() {
        val old = previous()
        val requested = mutableListOf<String>()
        val next = updatePackage(SourceClient { requested += it; fixture("shuttles.html") }, old, now, setOf("shuttle_notices"))
        assertEquals(listOf(SHUTTLES_PAGE), requested)
        assertEquals(old.datasets.filter { it.id != "shuttle_notices" }, next.datasets.filter { it.id != "shuttle_notices" })
        assertEquals("ok", next.datasets.single { it.id == "shuttle_notices" }.status)
        assertFails { updatePackage(SourceClient { error("Must not fetch") }, old, now, setOf("typo")) }
        assertFails { updatePackage(SourceClient { error("Must not fetch") }, null, now, setOf("shuttles")) }
    }
    @Test fun scheduledSelectionRespectsFreshnessAndRetriesFailedSections() {
        val p=previous().copy(datasets=previous().datasets.map {
            it.copy(status=if(it.id=="menus") "partial" else "ok",lastSuccessAt=now.toString(),refreshAfter=now.plusSeconds(86400).toString())
        })
        assertTrue(dueDatasetIds(p,now).isEmpty())
        assertEquals(datasetIds.toSet(),dueDatasetIds(p,now.plusSeconds(86400)))
        val failed=p.copy(datasets=p.datasets.map { if(it.id=="places") it.copy(status="retained") else it })
        assertEquals(setOf("places"),dueDatasetIds(failed,now))
        assertEquals(datasetIds.toSet(),dueDatasetIds(null,now))
    }
    @Test fun commandOptionsRejectAmbiguousOrMissingValues() {
        assertEquals("true",updaterOptions(arrayOf("--output","saved","--due"))["--due"])
        assertFails { updaterOptions(arrayOf("--output")) }
        assertFails { updaterOptions(arrayOf("--output","a","--output","b")) }
        assertFails { updaterOptions(arrayOf("--due","--only","places")) }
        assertFails { updaterOptions(arrayOf("--at",now.toString())) }
        assertFails { updaterOptions(arrayOf("--unexpected")) }
    }
    @Test fun packageRoundTripAndInvalidPublicationLeaveExistingFileIntact() {
        val dir = Files.createTempDirectory("rit-updater-test")
        try {
            val store = PackageStore(dir); val bundle = previous(); store.publish(bundle)
            assertEquals(bundle,store.load())
            val before = Files.readString(dir.resolve("campus-data.json"))
            assertFails { store.publish(bundle.copy(schemaVersion=99)) }
            assertEquals(before,Files.readString(dir.resolve("campus-data.json")))
            store.publish(bundle.copy(generatedAt=now.toString()))
            assertEquals(before,Files.readString(dir.resolve("campus-data.previous.json")))
        } finally { dir.toFile().deleteRecursively() }
    }
    @Test fun duplicateRecordsAndUnexpectedHostsAreRejected() {
        val old = previous(); val section = old.datasets.first()
        assertFails { validatePackage(old.copy(datasets=listOf(section.copy(records=JsonArray(section.records+section.records.first())))+old.datasets.drop(1))) }
        listOf("http://www.rit.edu/events", "https://evil.test/", "https://www.rit.edu@evil.test/", "https://www.rit.edu:8000/").forEach { assertFails { validateSourceUrl(it) } }
    }
    @Test fun replayDetectsChangedSourceAndDoesNotFetchMissingUrls() {
        val dir=Files.createTempDirectory("rit-recording-test")
        try {
            val file=stableId(MAP_PAGE)+".source"; val bytes="sample".toByteArray()
            Files.write(dir.resolve(file),bytes)
            Files.writeString(dir.resolve("manifest.json"),packageJson.encodeToString(listOf(FetchEvidence(MAP_PAGE,now.toString(),sha256(bytes),file))))
            val replay=ReplaySourceClient(dir)
            assertEquals("sample",replay.get(MAP_PAGE))
            assertFails { replay.get(HOURS_PAGE) }
            Files.writeString(dir.resolve(file),"changed")
            assertFails { replay.get(MAP_PAGE) }
        } finally { dir.toFile().deleteRecursively() }
    }
}
