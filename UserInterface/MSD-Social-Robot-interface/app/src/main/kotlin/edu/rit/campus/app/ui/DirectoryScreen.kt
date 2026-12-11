package edu.rit.campus.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Check
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import edu.rit.campus.core.*

@Composable
fun DirectoryScreen(catalog: CampusCatalog, visit: VisitPlan, onSave: (String) -> Unit, onMap: (String) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("All") }
    val results = searchPlaces(catalog.places, query, category)
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        if (!typing) ScreenHeading(Section.DIRECTORY, if (catalog.isDemo) "Search a starter collection of campus destinations." else "Search ${catalog.places.size} published buildings and dining locations.")
        else Text("Find a place", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 10.dp))
        OutlinedTextField(query, { query = it }, singleLine = true, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); keyboard?.hide() }),
            trailingIcon = { if(typing) IconButton(onClick = { focus.clearFocus(); keyboard?.hide() }) { Icon(Icons.Outlined.Check, "Show search results") } }, label = { Text("Name, abbreviation or keyword") },
            leadingIcon = { Icon(Icons.Outlined.Search, null) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp))
        if (!typing) Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            (listOf("All") + catalog.places.map { it.category }.distinct()).forEach { value ->
                FilterChip(category == value, { category = value }, label = { Text(value) }, modifier = Modifier.heightIn(min = 48.dp))
            }
        }
        Text("${results.size} ${if (results.size == 1) "place" else "places"}", color = Muted, modifier = Modifier.padding(bottom = 12.dp))
        if(results.isEmpty()) EmptyResult("No places found", "Try another name or clear your filters.", "Clear filters", { query = ""; category = "All" })
        LazyVerticalGrid(GridCells.Adaptive(300.dp), modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
            items(results, key = { it.id }) { place ->
                SurfaceCard {
                    Badge(place.code, Navy)
                    Text(place.name, style = MaterialTheme.typography.titleLarge)
                    Text(place.summary, color = Muted)
                    Text(place.category, style = MaterialTheme.typography.labelMedium, color = Navy)
                    TextButton(onClick = { onSave(place.id) }, enabled = !visit.contains(place.id)) {
                        Text(if (visit.contains(place.id)) "Saved to My Visit" else "Save to My Visit")
                    }
                    OutlinedButton(onClick = { focus.clearFocus(); keyboard?.hide(); onMap(place.id) }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(12.dp)) { Text(if (catalog.isDemo) "Find on campus map" else "View map and details") }
                }
            }
        }
    }
}
