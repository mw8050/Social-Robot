package edu.rit.campus.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import edu.rit.campus.core.*

@Composable
fun VisitDialog(catalog: CampusCatalog, plan: VisitPlan, onClose: () -> Unit, onStarter: () -> Unit,
                onMap: (String) -> Unit, onRemove: (String) -> Unit, onVisited: (String) -> Unit,
                onMove: (String, Int) -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(24.dp).widthIn(max = 860.dp).fillMaxWidth().fillMaxHeight(.92f), shape = RoundedCornerShape(24.dp), color = CanvasColor) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Eyebrow("YOUR CAMPUS, YOUR PACE", Orange)
                        Text("My Visit", style = MaterialTheme.typography.headlineLarge)
                    }
                    TextButton(onClick = onClose) { Text("Close visit") }
                }
                Text("Save places as you explore, choose their order, and check them off as you go.", color = Muted)
                if (plan.stops.isEmpty()) {
                    SurfaceCard(Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.Bookmarks, null, Modifier.size(36.dp), tint = Navy)
                        Text("Where will you go first?", style = MaterialTheme.typography.headlineMedium)
                        Text("Save a place from Directory or Map, or start with three campus highlights.", color = Muted)
                        PrimaryButton("Add a starter visit", onStarter)
                        Text("Student Alumni Union → The SHED → Wallace Library", color = Muted, style = MaterialTheme.typography.labelMedium)
                    }
                    Spacer(Modifier.weight(1f))
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Badge("${plan.completedCount} of ${plan.stops.size} visited", Teal)
                        plan.nextPlaceId?.let { next -> PrimaryButton("See next stop on map", { onMap(next) }) }
                        if (plan.nextPlaceId == null) Badge("Visit complete", Teal)
                    }
                    LinearProgressIndicator(progress = { plan.completedCount.toFloat() / plan.stops.size }, modifier = Modifier.fillMaxWidth(), color = Teal)
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(plan.stops, key = { _, stop -> stop.placeId }) { index, stop ->
                            val place = catalog.places.firstOrNull { it.id == stop.placeId }
                            if (place != null) SurfaceCard(Modifier.fillMaxWidth()) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Badge("${index + 1}", if(stop.visited) Teal else Navy)
                                    Column(Modifier.weight(1f)) {
                                        Text(place.name, style = MaterialTheme.typography.titleLarge)
                                        Text("${place.code} · ${place.category}", color = Muted)
                                    }
                                    Checkbox(stop.visited, { onVisited(stop.placeId) }, modifier = Modifier.semantics { contentDescription = "Mark ${place.name} visited" })
                                }
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedButton(onClick = { onMap(place.id) }) { Text("Show on map") }
                                    Spacer(Modifier.weight(1f))
                                    IconButton(onClick = { onMove(place.id, -1) }, enabled = index > 0) { Icon(Icons.Outlined.ArrowUpward, "Move ${place.name} earlier") }
                                    IconButton(onClick = { onMove(place.id, 1) }, enabled = index < plan.stops.lastIndex) { Icon(Icons.Outlined.ArrowDownward, "Move ${place.name} later") }
                                    IconButton(onClick = { onRemove(place.id) }) { Icon(Icons.Outlined.DeleteOutline, "Remove ${place.name} from visit") }
                                }
                            }
                        }
                    }
                }
                Text("Your chosen order, not a calculated walking route. Saved only for this visitor session.", color = Muted, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
