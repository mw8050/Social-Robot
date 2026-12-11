package edu.rit.campus.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import edu.rit.campus.core.*

@Composable
fun DiningScreen(catalog: CampusCatalog, onOpenUrl: (String) -> Unit, onMap: (String) -> Unit) {
    var filter by remember { mutableStateOf("All") }
    var selected by remember { mutableStateOf<DiningLocation?>(null) }
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        ScreenHeading(Section.DINING, "A coffee break, a quick bite, a new favorite.")
        Notice("Demo snapshot · Hours and availability below are examples, not today's dining information.", color = Orange)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("All", "Coffee", "Meals", "Snacks", "Open in sample").forEach { name ->
                FilterChip(filter == name, { filter = name }, label = { Text(name) }, modifier = Modifier.heightIn(min = 48.dp))
            }
        }
        val results = catalog.dining.filter { filter == "All" || filter in it.tags || (filter == "Open in sample" && it.sampleOpen) }
        LazyVerticalGrid(GridCells.Adaptive(290.dp), horizontalArrangement = Arrangement.spacedBy(17.dp), verticalArrangement = Arrangement.spacedBy(17.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            items(results, key = { it.id }) { location ->
                Surface(onClick = { selected = location }, shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, Line)) {
                    Column(Modifier.padding(23.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if("Coffee" in location.tags) Icons.Outlined.LocalCafe else Icons.Outlined.Restaurant, null, tint = Orange, modifier = Modifier.size(32.dp))
                            Spacer(Modifier.weight(1f))
                            Badge(if(location.sampleOpen) "Sample: open" else "Sample: closed", if(location.sampleOpen) Teal else Muted)
                        }
                        Text(location.name, style = MaterialTheme.typography.titleLarge)
                        Text(location.type, color = Orange)
                        Text(location.location, color = Muted)
                        HorizontalDivider(color = Line)
                        Text(location.sampleHours, style = MaterialTheme.typography.titleMedium)
                        Text("Example hours · Tap for details", style = MaterialTheme.typography.labelMedium, color = Muted)
                    }
                }
            }
        }
    }
    selected?.let { item ->
        DiningDetails(item, { selected = null }, onOpenUrl) { selected = null; onMap(it) }
    }
}

@Composable
fun ShuttlesScreen(catalog: CampusCatalog, onOpenUrl: (String) -> Unit) {
    var selectedId by remember { mutableStateOf(catalog.shuttles.first().id) }
    val route = catalog.shuttles.first { it.id == selectedId }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp), verticalArrangement = Arrangement.spacedBy(17.dp)) {
        item { ScreenHeading(Section.SHUTTLES, "See how route and stop information will work.") }
        item { Notice("Illustrative routes and times · Not a live schedule or arrival prediction.", color = Orange) }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                catalog.shuttles.forEach { r -> FilterChip(r.id == selectedId, { selectedId = r.id }, label = { Text(r.name) }, modifier = Modifier.heightIn(min = 54.dp)) }
            }
        }
        item {
            SurfaceCard(Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.DirectionsBus, null, Modifier.size(34.dp), tint = Teal)
                    Column { Text(route.name, style = MaterialTheme.typography.headlineMedium); Text(route.description, color = Muted) }
                }
                HorizontalDivider(color = Line)
                route.stops.forEachIndexed { index, stop ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Badge("${index+1}", Teal); Text(stop, style = MaterialTheme.typography.titleMedium)
                    }
                    if(index < route.stops.lastIndex) Box(Modifier.padding(start = 18.dp).width(2.dp).height(18.dp).background(Line))
                }
                Text("Sample departures", style = MaterialTheme.typography.titleMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) { route.sampleDepartures.forEach { Badge(it, Navy) } }
                Text("Live arrival times will appear here once a verified feed is connected.", color = Muted)
            }
        }
        item { PrimaryButton("Open official RIT shuttle information", { onOpenUrl("https://www.rit.edu/parking/campus-shuttles") }) }
    }
}

@Composable
fun CampusLifeScreen(catalog: CampusCatalog, onOpenUrl: (String) -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        ScreenHeading(Section.CAMPUS_LIFE, "Make the most of your time here.")
        LazyVerticalGrid(GridCells.Adaptive(340.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(18.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
            items(catalog.resources, key = { it.id }) { resource ->
                SurfaceCard {
                    Eyebrow(resource.category, Plum)
                    Text(resource.title, style = MaterialTheme.typography.headlineMedium)
                    Text(resource.summary, color = Muted)
                    OutlinedButton(onClick = { onOpenUrl(resource.url) }, modifier = Modifier.heightIn(min = 52.dp)) { Text("Open official resource") }
                    Text("Opens your browser · Internet required", style = MaterialTheme.typography.labelMedium, color = Muted)
                }
            }
        }
    }
}

@Composable
private fun DiningDetails(item: DiningLocation, onClose: () -> Unit, onOpenUrl: (String) -> Unit, onMap: (String) -> Unit) {
    var category by remember(item.id) { mutableStateOf("All") }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(24.dp).widthIn(max = 880.dp).fillMaxWidth().fillMaxHeight(.92f), shape = RoundedCornerShape(24.dp), color = CanvasColor) {
            Column(Modifier.padding(26.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Eyebrow(item.type, Orange)
                        Text(item.name, style = MaterialTheme.typography.headlineMedium)
                    }
                    TextButton(onClick = onClose) { Text("Close") }
                }
                Notice("Sample menu · These dishes and hours are invented for this demo, not current offerings.", color = Orange)
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    item {
                        Text(item.description, color = Muted)
                        Text("${item.location} · Example hours: ${item.sampleHours}", style = MaterialTheme.typography.labelMedium, color = Muted, modifier = Modifier.padding(top = 8.dp))
                    }
                    item {
                        Text("A taste of what's possible", style = MaterialTheme.typography.titleLarge)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            (listOf("All") + item.sampleMenu.map { it.category }.distinct()).forEach { choice ->
                                FilterChip(category == choice, { category = choice }, label = { Text(choice) }, modifier = Modifier.heightIn(min = 48.dp))
                            }
                        }
                    }
                    items(item.sampleMenu.filter { category == "All" || category == it.category }, key = { it.name }) { dish ->
                        SurfaceCard(Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                Icon(when(dish.category) { "Coffee" -> Icons.Outlined.LocalCafe; "Sweet" -> Icons.Outlined.BakeryDining; else -> Icons.Outlined.Restaurant }, null, Modifier.size(30.dp), tint = Orange)
                                Column(Modifier.weight(1f)) {
                                    Text(dish.name, style = MaterialTheme.typography.titleMedium)
                                    Text(dish.description, color = Muted)
                                }
                                Badge(dish.category, Orange)
                            }
                        }
                    }
                    item { Text("For actual menus, ingredients and dietary information, check the official dining source.", color = Muted, style = MaterialTheme.typography.labelMedium) }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PrimaryButton("Official dining info", { onOpenUrl(item.sourceUrl) })
                    if (item.id == "artesano") OutlinedButton(onClick = { onMap("monroe") }, modifier = Modifier.heightIn(min = 52.dp)) { Text("Find Monroe Hall") }
                }
            }
        }
    }
}
