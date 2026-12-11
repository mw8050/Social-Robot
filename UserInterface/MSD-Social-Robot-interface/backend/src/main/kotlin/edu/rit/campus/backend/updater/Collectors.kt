package edu.rit.campus.backend.updater

import edu.rit.campus.core.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.jsoup.nodes.Document
import java.time.LocalDate
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters

data class Collected(val records: JsonArray, val sources: List<String>, val warnings: List<String> = emptyList(), val from: String? = null, val through: String? = null, val complete: Boolean = true)
inline fun <reified T> records(values: List<T>) = packageJson.parseToJsonElement(packageJson.encodeToString(values)).jsonArray
const val HOURS_PAGE = "https://www.rit.edu/dining/hours"
const val MAP_PAGE = "https://maps.rit.edu/"
const val SHUTTLES_PAGE = "https://www.rit.edu/parking/campus-shuttles"
const val EVENTS_PAGE = "https://www.rit.edu/events/"
const val CALENDAR_PAGE = "https://www.rit.edu/calendar"

private fun rethrowCollectionInterruption(failure:Exception) {
    if(failure is InterruptedException || Thread.currentThread().isInterrupted) {
        Thread.currentThread().interrupt()
        throw failure
    }
}

class CampusCollectors(private val client: SourceClient, private val today: LocalDate) {
    fun places(): Collected {
        val features = mapFeatures(client.get(MAP_PAGE))
        val places = features.mapNotNull { feature ->
            val f = feature.jsonObject; val p = f["properties"]!!.jsonObject
            val categories = p["menus"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()
            if (categories.none { it in setOf("Buildings", "Dining", "Restaurants") }) return@mapNotNull null
            val geometry = f["geometry"]!!.jsonObject
            val points = mutableListOf<Pair<Double, Double>>()
            fun coords(e: JsonElement) {
                val a = e.jsonArray
                if (a.size >= 2 && a[0] is JsonPrimitive) points += a[0].jsonPrimitive.double to a[1].jsonPrimitive.double
                else a.forEach(::coords)
            }
            coords(geometry["coordinates"]!!)
            require(points.isNotEmpty())
            val lon = (points.minOf { it.first } + points.maxOf { it.first }) / 2
            val lat = (points.minOf { it.second } + points.maxOf { it.second }) / 2
            require(lon in -78.0..-77.0 && lat in 42.5..43.5) { "Map point outside Rochester area" }
            val mapId = p.text("mdo_id")
            CampusPlaceRecord("map-$mapId", p.text("name"), p.optional("abbreviation") ?: "", p.optional("buildingNumber") ?: "",
                categories, lon, lat, if (geometry.text("type") == "Point") "source-point" else "bounding-box-center",
                "https://maps.rit.edu/details/$mapId", mapId)
        }.distinctBy { it.id }
        check(places.count { "Buildings" in it.categories } >= 30) { "Map building coverage unexpectedly small" }
        return Collected(records(places), listOf(MAP_PAGE), listOf("Positions identify buildings/places, not verified entrances or navigation destinations."))
    }

    fun diningLinks(): List<PublishedDiningLocation> {
        val doc = html(client.get(HOURS_PAGE), HOURS_PAGE)
        val list = doc.select(".location[data-location-id]").mapNotNull { e ->
            val a = e.selectFirst("a[href*=/dining/location/]") ?: return@mapNotNull null
            val id = e.attr("data-location-id")
            PublishedDiningLocation("dining-$id", a.text(), a.absUrl("href"), id)
        }.distinctBy { it.id }
        check(list.size >= 10) { "Dining location list missing or incomplete" }
        return list
    }
    fun diningLocations(): Collected {
        val warnings = mutableListOf<String>()
        val list = diningLinks().map { place ->
            try {
                val doc = html(client.get(place.sourceUrl), place.sourceUrl)
                check(doc.selectFirst("h1")?.text()?.isNotBlank() == true)
                val block = doc.selectFirst(".field--name-field-location-map")
                val description = clean(block?.selectFirst(".map-container")?.previousElementSibling()?.text() ?: "")
                    .replace("See all Locations", "").trim()
                val mapUrl = block?.selectFirst("embed[src]")?.attr("src")
                val mapId = mapUrl?.let { Regex("mdo_id=(\\d+)").find(it)?.groupValues?.get(1) }
                val menu = doc.select("a[href]").firstOrNull { it.text().contains("See Full Menu", true) }?.absUrl("href")
                place.copy(locationDescription = description, mapObjectId = mapId, menuUrl = menu)
            } catch (e: Exception) {
                rethrowCollectionInterruption(e)
                warnings += "${place.name}: detail unavailable (${e.message?.take(160)})"; place
            }
        }
        return Collected(records(list), listOf(HOURS_PAGE) + list.map { it.sourceUrl }, warnings, complete = warnings.isEmpty())
    }

    fun diningHours(): Collected {
        val expected = diningLinks().associateBy { it.legacyId }
        // Only use the public endpoint while the authoritative webpage still identifies this service.
        check(client.get(HOURS_PAGE).contains("clic.rit.edu")) { "Dining page no longer identifies the expected public data service" }
        val start = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
        val values = mutableListOf<PublishedHours>(); val sources = mutableListOf(HOURS_PAGE); val warnings = mutableListOf<String>()
        for (offset in 0..1) {
            val week = start.plusWeeks(offset.toLong())
            val url = "https://clic.rit.edu/api/v4/locations/hours/week?date=$week"
            sources += url
            try {
                val parsed = parseDiningHours(client.get(url), expected, week, url)
                values += parsed
            } catch (e: Exception) {
                rethrowCollectionInterruption(e)
                if (offset == 0) throw e
                warnings += "Next week's hours unavailable: ${e.message?.take(180)}"
            }
        }
        return Collected(records(values), sources, warnings, values.minOf { it.date }, values.maxOf { it.date }, complete = warnings.isEmpty())
    }

    fun menus(): Collected {
        val list = diningLinks().map { place ->
            val doc = try { html(client.get(place.sourceUrl), place.sourceUrl) } catch(e:Exception) {
                rethrowCollectionInterruption(e)
                null
            }
            val url = doc?.select("a[href]")?.firstOrNull { it.text().contains("See Full Menu", true) }?.absUrl("href")
            MenuCoverage(place.id, place.id, place.sourceUrl, url, "unavailable",
                "Full dated menu items are not collected yet. Website links and visiting-chef hours are not a substitute for a menu.")
        }
        return Collected(records(list), list.map { it.sourceUrl }, listOf("Menu coverage only: no menu items published. FD MealPlanner terms review or an approved Dining export is needed."), complete = false)
    }

    fun shuttleLinks(): List<Triple<String,String,String>> {
        val doc = html(client.get(SHUTTLES_PAGE), SHUTTLES_PAGE)
        var term = ""; var group = ""
        val result = mutableListOf<Triple<String,String,String>>()
        for (e in doc.select("h3,h4,a[href]")) {
            if (e.tagName() == "h3") {
                if (e.text().contains(Regex("(?i)(fall|spring|summer) \\d{4} Shuttle Schedule"))) { term = e.text(); group = "" }
                else if (e.text().contains("Break Schedule")) group = "break"
            }
            if (e.tagName() == "h4") group = when { e.text().contains("Weekday") -> "weekday"; e.text().contains("Weekend") -> "weekend"; else -> "" }
            if (term.isNotBlank() && group.isNotBlank() && Regex("/parking/\\d+-[a-z0-9-]+$").matches(e.attr("href")))
                result += Triple(e.absUrl("href"), term, group)
        }
        check(result.size >= 5) { "Shuttle index format changed" }
        return result.distinctBy { it.first }
    }
    fun shuttles(): Collected {
        val links = shuttleLinks()
        // Whole section fails if any listed route fails: never silently remove a route on a bad fetch.
        val routes = links.map { (url, term, group) -> parseShuttle(client.get(url), url, term, group) }
        return Collected(records(routes), listOf(SHUTTLES_PAGE) + links.map { it.first },
            listOf("Published weekday/weekend/break groups retained. Exact term operating dates and break exceptions must be confirmed before computing a 'next bus'."))
    }
    fun notices(): Collected {
        val doc = html(client.get(SHUTTLES_PAGE), SHUTTLES_PAGE)
        val blocks = doc.select(".alert, .content-brackets")
        val notices = blocks.mapNotNull { e ->
            val text = clean(e.text()); if (!text.contains("service", true) && !text.contains("shuttle", true)) return@mapNotNull null
            // A notice without an explicit year is retained for review, never assigned today's year.
            val dates = Regex("(?i)(January|February|March|April|May|June|July|August|September|October|November|December) \\d{1,2},? 20\\d{2}")
                .findAll(text).mapNotNull { m -> runCatching { calendarDates(m.value, Regex("20\\d{2}").find(m.value)!!.value.toInt()).single() }.getOrNull() }.toList()
            val state = if (dates.isEmpty()) "date-unconfirmed" else if (dates.all { it.isBefore(today) }) "expired" else "dated-notice"
            ShuttleNotice(stableId(text), text, dates.map { it.toString() }, state, SHUTTLES_PAGE)
        }
        return Collected(records(notices), listOf(SHUTTLES_PAGE), if (notices.any { it.state == "date-unconfirmed" }) listOf("Some source notices omit their year; do not present them as current alerts.") else emptyList())
    }

    fun events(): Collected {
        val through = today.plusDays(30)
        val links = linkedSetOf<String>(); val sources = mutableListOf<String>(); val warnings = mutableListOf<String>()
        var next: String? = EVENTS_PAGE
        var pages = 0
        // Bounded crawl. Report its boundary instead of claiming the list covers every campus event.
        while (next != null && pages < 15) {
            val url = next; val doc = html(client.get(url), url); sources += url; pages++
            val items = doc.select(".views-field-title a[href*=/events/]")
            check(items.isNotEmpty()) { "Event listing format changed" }
            links += items.map { it.absUrl("href") }
            next = doc.selectFirst(".pager__item--next a[href]")?.absUrl("href")
            if (links.size >= 300) break
        }
        if (next != null) warnings += "Listing crawl reached its page/item limit; event coverage is incomplete."
        val events = mutableListOf<CampusEvent>()
        for (url in links.take(300)) {
            sources += url
            try { events += parseEvents(client.get(url), url).filter { it.endDate >= today.toString() && it.startDate <= through.toString() } }
            catch (e: Exception) {
                rethrowCollectionInterruption(e)
                warnings += "Event unavailable: $url (${e.message?.take(120)})"
            }
        }
        check(events.isNotEmpty()) { "No dated upcoming events could be extracted" }
        return Collected(records(events.distinctBy { it.id }.sortedBy { it.startDate }), sources, warnings, today.toString(), through.toString(), complete = warnings.isEmpty())
    }

    fun academicCalendar(): Collected {
        val values = parseAcademic(client.get(CALENDAR_PAGE))
        return Collected(records(values), listOf(CALENDAR_PAGE), listOf("Academic dates describe the university calendar; they do not establish dining or shuttle service."),
            values.flatMap { it.dates }.min(), values.flatMap { it.dates }.max())
    }
}

fun parseDiningHours(body: String, expected: Map<String, PublishedDiningLocation>, week: LocalDate, source: String): List<PublishedHours> {
    val root = packageJson.parseToJsonElement(body).jsonObject
    require(root.text("week_start") == week.toString() && root.text("week_end") == week.plusDays(6).toString()) { "Hours response covers the wrong week" }
    val result = mutableListOf<PublishedHours>()
    val seen = mutableSetOf<String>()
    for (entry in root.array("locations")) {
        val location = entry.jsonObject
        val place = expected[location.optional("legacy_id")] ?: continue
        require(seen.add(place.legacyId)) { "Duplicate dining location" }
        val days = location.array("days")
        require(days.size == 7) { "Incomplete dining week for ${place.name}" }
        val schedule = location.optional("active_schedule")
        for ((i, item) in days.withIndex()) {
            val day = item.jsonObject; val date = day.text("date")
            require(date == week.plusDays(i.toLong()).toString()) { "Dining days out of order" }
            val periods = day.array("periods").map { p ->
                val obj = p.jsonObject; val open = clockMinutes(obj.text("open")); val close = clockMinutes(obj.text("close"))
                require(open < 1440) { "Opening time cannot be 24:00" }
                OpeningPeriod(hhmm(open), hhmm(close), if (close <= open || close == 1440) 1 else 0, obj.optional("label"))
            }
            val chefs = day["visiting_chefs"]?.jsonArray.orEmpty().map { c ->
                val obj = c.jsonObject
                VisitingChef(obj.text("name"), obj.optional("description") ?: "", hhmm(clockMinutes(obj.text("start_time"))), hhmm(clockMinutes(obj.text("end_time"))))
            }
            result += PublishedHours("${place.id}-$date", place.id, date, schedule,
                if (schedule.isNullOrBlank()) "unknown" else if (periods.isEmpty()) "closed" else "published", periods, chefs, source, day.text("status"))
        }
    }
    require(seen == expected.keys) { "Dining source omitted ${expected.keys - seen}" }
    return result
}

fun parseShuttle(body: String, url: String, term: String, group: String): PublishedShuttle {
    val doc = html(body, url)
    val table = doc.select("table").firstOrNull { it.select("thead th").size >= 2 } ?: error("Missing shuttle timetable")
    val stops = table.select("thead th").map { clean(it.text()) }
    require(stops.all(String::isNotBlank))
    val trips = table.select("tbody tr").map { row ->
        val cells = row.select("td")
        require(cells.size <= stops.size && cells.isNotEmpty()) { "Timetable column count changed" }
        require(cells.all { !it.hasAttr("colspan") || it.attr("colspan") == "1" }) { "Merged timetable cells require review" }
        var last = -1; var day = 0
        val times = cells.map { cell ->
            val raw = clean(cell.text())
            if (raw in listOf("", "-", "—", "–", "N/A")) null else {
                val time = clockMinutes(raw)
                if (last >= 0 && time < last) { require(last - time > 720) { "Non-monotonic shuttle times" }; day++ }
                require(day <= 1) { "Unexpected multiple midnight crossings" }
                last = time
                StopTime(hhmm(time), day + time / 1440)
            }
        }.also { require(it.any { time -> time != null }) }
        // RIT omits the final departure cell on terminal trips. HTML aligns missing cells at the right.
        times + List(stops.size - times.size) { null }
    }
    require(trips.isNotEmpty())
    return PublishedShuttle(url.substringAfterLast('/'), doc.selectFirst("h1")!!.text(), url, term, group,
        doc.select("em").joinToString(" ") { it.text() }, stops, trips)
}

fun parseEvents(body: String, url: String): List<CampusEvent> {
    val doc = html(body, url)
    val title = doc.selectFirst("h1")?.text()?.takeIf(String::isNotBlank) ?: error("Event title missing")
    val audience = doc.select("#event-snapshot h6").firstOrNull { it.text() == "Who" }?.nextElementSibling()?.text() ?: "Not specified"
    val summary = doc.selectFirst("meta[property=og:description]")?.attr("content") ?: ""
    val cal = doc.select("a[href]").firstOrNull { it.attr("href").endsWith("calendar.ics") }?.absUrl("href")
    val schedules = doc.select(".paragraph--type--event-schedule")
    check(schedules.isNotEmpty()) { "Event dates missing" }
    return schedules.map { schedule ->
        val fields = schedule.children().map { clean(it.text()) }.filter(String::isNotBlank)
        val raw = fields.first(); val year = Regex("20\\d{2}").find(raw)?.value?.toInt() ?: error("Event year missing")
        val dates = calendarDates(raw, year)
        val time = fields.getOrNull(1)?.takeIf { Regex("(?i)(am|pm|all day)").containsMatchIn(it) } ?: "Time not specified"
        val location = fields.drop(if (time == "Time not specified") 1 else 2).joinToString(" — ")
        CampusEvent(stableId("$url|$raw|$time|$location"), title, dates.first().toString(), dates.last().toString(), time, location, audience, summary, url, cal)
    }
}

fun parseAcademic(body: String): List<AcademicDate> {
    val doc = html(body, CALENDAR_PAGE)
    val result = mutableListOf<AcademicDate>()
    for (table in doc.select("table")) {
        val term = table.select("thead th").text()
        val year = Regex("20\\d{2}").find(term)?.value?.toInt() ?: continue
        for (row in table.select("tbody tr")) {
            val cells = row.select("td"); if (cells.size != 2) continue
            val raw = clean(cells[0].text()); val description = clean(cells[1].text())
            val dates = calendarDates(raw, year)
            result += AcademicDate(stableId("$term|$raw|$description"), term, dates.map { it.toString() }, description, raw, CALENDAR_PAGE)
        }
    }
    require(result.size >= 10) { "Academic calendar missing or incomplete" }
    return result
}
