package edu.rit.campus.backend.updater

import kotlinx.serialization.json.*
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.time.LocalDate
import java.time.Month
import java.time.format.DateTimeFormatter
import java.util.Locale

fun html(body: String, url: String): Document = Jsoup.parse(body, url)
fun JsonObject.text(key: String): String = this[key]?.jsonPrimitive?.contentOrNull ?: error("Missing $key")
fun JsonObject.optional(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
fun JsonObject.array(key: String): JsonArray = this[key]?.jsonArray ?: error("Missing array $key")
fun clean(s: String) = s.replace('\u00a0', ' ').replace(Regex("\\s+"), " ").trim()

fun clockMinutes(text: String): Int {
    val s = clean(text).lowercase().replace(".", "")
    val m = Regex("^(\\d{1,2}):(\\d{2})(?:\\s*(am|pm))?$").matchEntire(s) ?: error("Unrecognized time: $text")
    var h = m.groupValues[1].toInt(); val minute = m.groupValues[2].toInt(); val meridiem = m.groupValues[3]
    require(minute in 0..59)
    if (meridiem.isNotEmpty()) { require(h in 1..12); h = h % 12 + if (meridiem == "pm") 12 else 0 }
    require(h in 0..24 && (h != 24 || minute == 0))
    return h * 60 + minute
}
fun hhmm(minutes: Int) = "%02d:%02d".format(Locale.US, (minutes % 1440) / 60, minutes % 60)

/** Explicit dates/ranges only. Carries month/year across comma lists and December–January ranges. */
fun calendarDates(raw: String, year: Int): List<LocalDate> {
    var text = clean(raw).replace(Regex("\\([^)]*\\)"), "")
        .replace(Regex("(?i)\\b(?:Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday),?\\s*"), "")
        .replace(Regex(",?\\s*20\\d{2}"), "").replace('.', ' ').trim()
    val monthPattern = "(?i)(January|February|March|April|May|June|July|August|September|October|November|December|Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)"
    fun endpoint(s: String, inherited: Month?): Pair<Month, Int> {
        val m = Regex("^$monthPattern\\s+(\\d{1,2})$").matchEntire(clean(s))
        if (m != null) {
            val mon = Month.entries.first { it.name.startsWith(m.groupValues[1].take(3).uppercase()) }
            return mon to m.groupValues[2].toInt()
        }
        require(Regex("\\d{1,2}").matches(s.trim()) && inherited != null) { "Unrecognized date: $raw" }
        return inherited to s.trim().toInt()
    }
    var month: Month? = null
    val dates = mutableListOf<LocalDate>()
    for (part in text.split(',')) {
        val range = part.trim().split(Regex("\\s*[-–—]\\s*"))
        require(range.size in 1..2)
        val start = endpoint(range[0], month); month = start.first
        val from = LocalDate.of(year, start.first, start.second)
        val to = if (range.size == 2) {
            val end = endpoint(range[1], month)
            LocalDate.of(year + if (end.first.value < start.first.value) 1 else 0, end.first, end.second)
        } else from
        require(!to.isBefore(from) && java.time.temporal.ChronoUnit.DAYS.between(from, to) <= 370)
        var d = from; while (!d.isAfter(to)) { dates += d; d = d.plusDays(1) }
    }
    return dates.distinct().sorted()
}

/** Decode the data embedded in RIT's public map HTML; never evaluate website JavaScript. */
fun mapFeatures(body: String): JsonArray {
    val marker = "streamController.enqueue("
    val start = body.indexOf(marker).takeIf { it >= 0 }?.plus(marker.length)
        ?: error("Map data format changed: no embedded stream")
    require(body[start] == '"')
    var end = start + 1
    // Iterative scan avoids a regex stack overflow on a large public-map payload.
    while (end < body.length) {
        if (body[end] == '\\') end += 2
        else if (body[end] == '"') break
        else end++
    }
    require(end < body.length) { "Unterminated map payload" }
    val encoded = body.substring(start, end + 1)
    val table = packageJson.parseToJsonElement(packageJson.decodeFromString<String>(encoded)).jsonArray
    fun expand(index: Int, depth: Int = 0): JsonElement {
        require(depth < 40 && index < table.size) { "Invalid map reference" }
        if (index == -5) return JsonNull
        require(index >= 0) { "Unsupported map encoding" }
        return when (val item = table[index]) {
            is JsonObject -> JsonObject(item.map { (key, value) ->
                val name = table[key.removePrefix("_").toInt()].jsonPrimitive.content
                name to expand(value.jsonPrimitive.int, depth + 1)
            }.toMap())
            is JsonArray -> JsonArray(item.map { expand(it.jsonPrimitive.int, depth + 1) })
            else -> item
        }
    }
    // Decode only map features, not unrelated framework metadata/sentinel values.
    fun field(index: Int, key: String): Int = table[index].jsonObject.entries
        .single { table[it.key.removePrefix("_").toInt()].jsonPrimitive.content == key }.value.jsonPrimitive.int
    return expand(field(field(field(0, "loaderData"), "routes/home"), "features")).jsonArray
}
