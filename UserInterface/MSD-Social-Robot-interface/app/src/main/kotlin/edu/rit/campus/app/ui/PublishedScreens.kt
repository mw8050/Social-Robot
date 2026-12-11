package edu.rit.campus.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import edu.rit.campus.core.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

private val campusZone = ZoneId.of("America/New_York")
private val shortDate = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
private val longDate = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)
fun displayDate(value: String): String = LocalDate.parse(value).format(longDate)
fun displayTime(value: String): String = LocalTime.parse(value).format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))
fun collectedDate(section: OfflineDataset): String = section.lastSuccessAt?.let {
    Instant.parse(it).atZone(campusZone).format(DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.US))
} ?: "Not collected"

@Composable
fun DataFreshness(section: OfflineDataset) {
    val overdue = section.needsRefresh(Instant.now())
    val status = when {
        section.status == "unavailable" -> "Information unavailable"
        section.status == "retained" -> "Showing a previous copy · last update did not complete"
        section.status == "partial" -> "Some information is unavailable"
        overdue -> "Update due · showing saved information"
        else -> "Saved for offline use"
    }
    Text("$status · Collected ${collectedDate(section)} · Eastern time", style=MaterialTheme.typography.labelMedium,
        color=if(overdue || section.status != "ok") Orange else Muted)
}

@Composable
fun PublishedDiningScreen(bundle: OfflinePackage, onOpenUrl: (String)->Unit, onMap: (String)->Unit) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val locations = remember(bundle) { offlineRecords<PublishedDiningLocation>(bundle.dataset("dining_locations")) }
    val hours = remember(bundle) { offlineRecords<PublishedHours>(bundle.dataset("dining_hours")) }
    val today = LocalDate.now(campusZone).toString()
    val dates = remember(bundle,today) { (hours.map { it.date } + today).distinct().sorted() }
    var day by remember { mutableStateOf(today) }
    var query by remember { mutableStateOf("") }
    val dayHours = remember(bundle,day) { hours.filter { it.date==day }.associateBy { it.locationId } }
    val matches = remember(locations,query) { locations.filter { it.name.contains(query.trim(),true) } }
    LazyVerticalGrid(GridCells.Adaptive(320.dp),Modifier.fillMaxSize().imePadding().testTag("dining-content"),
        contentPadding=PaddingValues(24.dp),horizontalArrangement=Arrangement.spacedBy(14.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        item(key="heading",span={GridItemSpan(maxLineSpan)},contentType="heading") {
            ScreenHeading(Section.DINING,"Published hours, locations and visiting chefs.",Modifier.semantics { heading() })
        }
        item(key="freshness",span={GridItemSpan(maxLineSpan)},contentType="freshness") { DataFreshness(bundle.dataset("dining_hours")) }
        item(key="dates",span={GridItemSpan(maxLineSpan)},contentType="filters") { Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            dates.forEach { date -> FilterChip(day==date,{day=date},label={Text(if(date==today) "Today" else LocalDate.parse(date).format(shortDate))}) }
        } }
        item(key="selected-date",span={GridItemSpan(maxLineSpan)},contentType="date") { Text(displayDate(day),style=MaterialTheme.typography.titleMedium) }
        item(key="search",span={GridItemSpan(maxLineSpan)},contentType="search") {
            OutlinedTextField(query,{query=it},label={Text("Find a dining location")},singleLine=true,keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),keyboardActions=KeyboardActions(onSearch={focus.clearFocus();keyboard?.hide()}),modifier=Modifier.fillMaxWidth())
        }
        item(key="menu-notice",span={GridItemSpan(maxLineSpan)},contentType="notice") { Notice("Full menus are not saved yet. Hours and visiting-chef information come from RIT’s published schedule.") }
        if(matches.isEmpty()) item(key="empty",span={GridItemSpan(maxLineSpan)},contentType="empty") { EmptyResult("No dining locations found","Try another name.") }
        items(matches,key={it.id},contentType={"dining-location"}) { place ->
                val schedule=dayHours[place.id]
                SurfaceCard {
                    Text(place.name,style=MaterialTheme.typography.titleLarge,modifier=Modifier.semantics { heading() })
                    Text(when(schedule?.availability) {
                        "closed" -> "Closed on the published schedule"
                        "published" -> schedule.periods.joinToString("\n") { p ->
                            "${displayTime(p.open)} – ${displayTime(p.close)}${if(p.closeDayOffset==1) " (next day)" else ""}${p.label?.let { " · $it" } ?: ""}"
                        }
                        else -> "Hours unavailable for this date"
                    },style=MaterialTheme.typography.titleMedium)
                    if(schedule?.sourceStatus=="exception") Badge("Adjusted hours",Orange)
                    if(place.locationDescription.isNotBlank()) {
                        ExpandableDetails(place.locationDescription.removePrefix("Visit Us "),"Show location details")
                    }
                    schedule?.visitingChefs?.takeIf { it.isNotEmpty() }?.let { chefs ->
                        Text("Visiting chefs",style=MaterialTheme.typography.labelLarge)
                        chefs.forEach { Text("${it.name} · ${displayTime(it.start)}–${displayTime(it.end)}",color=Muted) }
                    }
                    place.mapObjectId?.let { id -> OutlinedButton(onClick={onMap("map-$id")}) { Text("View map and details") } }
                    TextButton(onClick={onOpenUrl(place.sourceUrl)}) { Text("Official dining page · online") }
                }
        }
    }
}

@Composable
fun PublishedShuttlesScreen(bundle: OfflinePackage,onOpenUrl:(String)->Unit) {
    val routes=remember(bundle) { offlineRecords<PublishedShuttle>(bundle.dataset("shuttles")) }
    val notices=remember(bundle) { offlineRecords<ShuttleNotice>(bundle.dataset("shuttle_notices")) }
    var group by remember { mutableStateOf("weekday") }
    var chosen by remember(group) { mutableStateOf<String?>(null) }
    val choices=routes.filter { it.serviceGroup==group }
    val route=choices.find { it.id==chosen } ?: choices.firstOrNull()
    var stop by remember(route?.id) { mutableIntStateOf(0) }
    LazyVerticalGrid(GridCells.Adaptive(130.dp),Modifier.fillMaxSize().testTag("shuttle-content"),contentPadding=PaddingValues(24.dp),
        horizontalArrangement=Arrangement.spacedBy(10.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        item(key="heading",span={GridItemSpan(maxLineSpan)},contentType="heading") { ScreenHeading(Section.SHUTTLES,"Choose a route and boarding stop to see its saved timetable.",Modifier.semantics { heading() }) }
        item(key="freshness",span={GridItemSpan(maxLineSpan)},contentType="freshness") { DataFreshness(bundle.dataset("shuttles")) }
        item(key="service-groups",span={GridItemSpan(maxLineSpan)},contentType="filters") { Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            listOf("weekday" to "Weekdays","weekend" to "Weekends","break" to "Break service").forEach { (id,title) -> FilterChip(group==id,{group=id},label={Text(title)}) }
        } }
        item(key="routes",span={GridItemSpan(maxLineSpan)},contentType="filters") { Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            choices.forEach { value -> FilterChip(route?.id==value.id,{chosen=value.id},label={Text(value.name)}) }
        } }
        if(route==null) item(key="empty",span={GridItemSpan(maxLineSpan)},contentType="empty") { EmptyResult("No saved routes","Import an updated campus package in Admin.") }
        else {
            item(key="route-details",span={GridItemSpan(maxLineSpan)},contentType="route-details") { Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Text(route.name,style=MaterialTheme.typography.titleLarge,modifier=Modifier.semantics { heading() })
                Text(route.publishedTerm,color=Muted)
                Notice("Scheduled times, not live arrivals. Check the published service dates and exceptions before traveling. Break service is not automatically selected on holidays.")
                Text("Boarding stop",style=MaterialTheme.typography.labelLarge)
            } }
            item(key="stops",span={GridItemSpan(maxLineSpan)},contentType="filters") { Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                route.stops.forEachIndexed { i,name -> FilterChip(stop==i,{stop=i},label={Text("${i+1}. $name")}) }
            } }
            val times=route.trips.mapNotNull { it[stop] }
            item(key="selected-stop",span={GridItemSpan(maxLineSpan)},contentType="stop") { Text(route.stops[stop],style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics { heading() }) }
                if(times.isEmpty()) item(key="no-departures",span={GridItemSpan(maxLineSpan)},contentType="empty") { Text("No departures listed at this stop.") }
                items(times.size,contentType={"departure"}) { i -> SurfaceCard {
                    Text(displayTime(times[i].time),style=MaterialTheme.typography.titleMedium)
                    if(times[i].dayOffset>0) Text("Next day",color=Muted,style=MaterialTheme.typography.labelMedium)
                } }
                item(key="source",span={GridItemSpan(maxLineSpan)},contentType="source") { TextButton(onClick={onOpenUrl(route.sourceUrl)}) { Text("Official timetable and service details · online") } }
                item(key="notices",span={GridItemSpan(maxLineSpan)},contentType="notices") {
                    if(notices.isNotEmpty()) Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        Text("Published notices",style=MaterialTheme.typography.titleMedium,modifier=Modifier.semantics { heading() })
                        notices.forEach { n -> Notice("${when(n.state){"date-unconfirmed"->"Date needs confirmation";"expired"->"Past notice";else->"Dated notice"}}: ${n.text}") }
                    }
                }
        }
    }
}

@Composable
fun PublishedCalendarScreen(bundle: OfflinePackage,onOpenUrl:(String)->Unit) {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var academic by remember { mutableStateOf(false) }
    var publicOnly by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    val today=LocalDate.now(campusZone).toString()
    val section=bundle.dataset(if(academic) "academic_calendar" else "events")
    val allEvents=remember(bundle) { offlineRecords<CampusEvent>(bundle.dataset("events")) }
    val allDates=remember(bundle) { offlineRecords<AcademicDate>(bundle.dataset("academic_calendar")) }
    val events=remember(allEvents,today,publicOnly,query) { allEvents.filter {
        it.endDate>=today && (!publicOnly || it.audience=="Open to the Public") && it.title.contains(query.trim(),true)
    }.sortedBy { it.startDate } }
    val dates=remember(allDates,today,query) { allDates.filter { it.dates.last()>=today && it.description.contains(query.trim(),true) }.sortedBy { it.dates.first() } }
    LazyColumn(Modifier.fillMaxSize().imePadding().testTag("calendar-content"),contentPadding=PaddingValues(24.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        item(key="heading",contentType="heading") { ScreenHeading(Section.CALENDAR,"Explore campus events and important university dates.",Modifier.semantics { heading() }) }
        item(key="filters",contentType="filters") { Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            FilterChip(!academic,{academic=false},label={Text("Campus events")})
            FilterChip(academic,{academic=true},label={Text("Academic dates")})
            if(!academic) FilterChip(publicOnly,{publicOnly=!publicOnly},label={Text(if(publicOnly) "Public events only" else "All listed audiences")})
        } }
        item(key="freshness",contentType="freshness") { DataFreshness(section) }
        if(!academic) item(key="coverage",contentType="coverage") { Text("Saved event coverage: ${section.coverageStart?.let(::displayDate) ?: "Unknown"} – ${section.coverageEnd?.let(::displayDate) ?: "Unknown"}. Check the event page for admission and changes.",color=Muted) }
        item(key="search",contentType="search") { OutlinedTextField(query,{query=it},label={Text("Search calendar")},singleLine=true,keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),keyboardActions=KeyboardActions(onSearch={focus.clearFocus();keyboard?.hide()}),modifier=Modifier.fillMaxWidth()) }
            if(academic) {
                item(key="academic-notice",contentType="notice") { Notice("Academic holidays do not determine dining or shuttle service. Check those schedules separately.") }
                if(dates.isEmpty()) item(key="empty-dates",contentType="empty") { EmptyResult("No matching upcoming dates","Try another search or import a newer campus package.") }
                items(dates,key={it.id},contentType={"academic-date"}) { d -> SurfaceCard(Modifier.fillMaxWidth()) {
                    Text(d.description,style=MaterialTheme.typography.titleLarge,modifier=Modifier.semantics { heading() })
                    Text("${d.sourceDateText} · ${d.term}",color=Muted)
                    TextButton(onClick={onOpenUrl(d.sourceUrl)}) { Text("Official academic calendar · online") }
                } }
            } else {
                if(events.isEmpty()) item(key="empty-events",contentType="empty") { EmptyResult("No matching upcoming events","Try another search or audience filter. A newer package may have more events.") }
                items(events,key={it.id},contentType={"event"}) { e -> SurfaceCard(Modifier.fillMaxWidth()) {
                    Text(e.title,style=MaterialTheme.typography.titleLarge,modifier=Modifier.semantics { heading() })
                    Text("${displayDate(e.startDate)}${if(e.endDate!=e.startDate) " – ${displayDate(e.endDate)}" else ""} · ${e.timeDescription}",color=Navy)
                    if(e.location.isNotBlank()) Text(e.location,color=Muted)
                    Badge(e.audience,if(e.audience=="Open to the Public") Teal else Orange)
                    if(e.summary.isNotBlank()) ExpandableDetails(e.summary,"Show full event description")
                    TextButton(onClick={onOpenUrl(e.sourceUrl)}) { Text("Event details · online") }
                } }
            }
    }
}

@Composable
private fun ExpandableDetails(text:String,expandLabel:String) {
    var expanded by remember(text) { mutableStateOf(false) }
    var clipped by remember(text) { mutableStateOf(false) }
    Text(text,color=Muted,maxLines=if(expanded) Int.MAX_VALUE else 3,overflow=TextOverflow.Ellipsis,
        onTextLayout={ if(!expanded) clipped=it.hasVisualOverflow })
    if(expanded || clipped) TextButton(onClick={expanded=!expanded}) { Text(if(expanded) "Show less" else expandLabel) }
}
