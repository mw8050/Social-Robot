package edu.rit.campus.app.ui

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import edu.rit.campus.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.min

// Approximate highlights on the published PDF, not geographic coordinates or navigation goals.
private val mapPoints = mapOf("sau" to Offset(.424f,.614f), "wallace" to Offset(.368f,.616f),
    "shed" to Offset(.385f,.617f), "golisano" to Offset(.265f,.574f), "gordon" to Offset(.489f,.542f), "monroe" to Offset(.405f,.614f))

@Composable
fun MapScreen(catalog: CampusCatalog, visit: VisitPlan, onSave: (String) -> Unit, selectedId: String?, onSelect: (String) -> Unit, robot: RobotStatus,
              onPreview: (String) -> Unit, onCancel: () -> Unit, onOpenUrl: (String) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val selected = catalog.places.find { it.id == selectedId }
    var query by remember { mutableStateOf(selected?.name ?: "") }
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        ScreenHeading(Section.MAP, if (catalog.isDemo) "Explore RIT's saved campus map. Select a place to highlight it." else "Search building details alongside RIT’s saved campus map.")
        BoxWithConstraints(Modifier.weight(1f)) {
            val wide = maxWidth > 780.dp
            val placePanel: @Composable (Modifier) -> Unit = { modifier ->
                LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        OutlinedTextField(query, { query = it }, label = { Text("Find a building") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); keyboard?.hide() }),
                            leadingIcon = { Icon(Icons.Outlined.Search, null) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
                    }
                    val matches = searchPlaces(catalog.places, query)
                    if (matches.isEmpty()) item { EmptyResult("No matches", "Try SAU, library or Golisano.") }
                    items(matches, key = { it.id }) { place ->
                        Surface(onClick = { focus.clearFocus(); keyboard?.hide(); onSelect(place.id); query = place.name }, shape = RoundedCornerShape(13.dp),
                            color = if(selectedId == place.id) Navy.copy(alpha=.09f) else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, if(selectedId == place.id) Navy else Line)) {
                            Row(Modifier.padding(15.dp), horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.CenterVertically) {
                                Badge(place.code, Navy)
                                Column { Text(place.name, style = MaterialTheme.typography.titleMedium); Text(place.category, color = Muted, style = MaterialTheme.typography.labelMedium) }
                            }
                        }
                    }
                    if(selected != null) item {
                        SurfaceCard {
                            Text(selected.name, style = MaterialTheme.typography.titleLarge)
                            Text(selected.summary, color = Muted)
                            Text(if (catalog.isDemo) "Approximate building highlight. This is not a walking route or your current location." else "Use the building name and number on the saved map. A pin on this PDF has not been verified.", style = MaterialTheme.typography.labelMedium, color = Muted)
                            OutlinedButton(onClick = { onSave(selected.id) }, enabled = !visit.contains(selected.id), modifier = Modifier.fillMaxWidth()) {
                                Text(if (visit.contains(selected.id)) "Saved to My Visit" else "Save to My Visit")
                            }
                            if (catalog.isDemo) PrimaryButton("Preview robot trip", { onPreview(selected.id) }, Modifier.fillMaxWidth(), robot.connection == Connection.CONNECTED)
                            if (catalog.isDemo) Text("Simulation only · No robot movement", style = MaterialTheme.typography.labelMedium, color = Orange)
                        }
                    }
                }
            }
            val mapPanel: @Composable (Modifier) -> Unit = { modifier ->
                Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CampusMap(selectedId, Modifier.weight(1f).fillMaxWidth())
                    if (catalog.isDemo && (robot.stage != JourneyStage.IDLE || robot.connection == Connection.DISCONNECTED)) {
                        SurfaceCard {
                            val destination = catalog.places.find { it.id == robot.destinationId }?.name ?: "destination"
                            Text(when {
                                robot.connection == Connection.DISCONNECTED -> "Demo robot disconnected"
                                robot.stage == JourneyStage.PLANNING -> "Simulation: planning a trip"
                                robot.stage == JourneyStage.MOVING -> "Simulation: traveling to $destination"
                                else -> "Simulation: arrived at $destination"
                            }, style = MaterialTheme.typography.titleMedium)
                            if(robot.stage != JourneyStage.IDLE) OutlinedButton(onClick = onCancel) { Text(if(robot.stage == JourneyStage.ARRIVED) "Dismiss preview" else "Cancel preview") }
                        }
                    }
                    TextButton(onClick = { onOpenUrl(selectedId?.takeIf { it.startsWith("map-") }?.let { "https://maps.rit.edu/details/${it.removePrefix("map-")}" } ?: "https://maps.rit.edu/explore") }) { Text("Open official interactive map · internet required") }
                }
            }
            if(wide) Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                placePanel(Modifier.width(320.dp).fillMaxHeight()); mapPanel(Modifier.weight(1f).fillMaxHeight())
            } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                mapPanel(Modifier.weight(1.1f).fillMaxWidth()); placePanel(Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun CampusMap(selectedId: String?, modifier: Modifier) {
    val context = LocalContext.current
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(retry) {
        failed = false
        try {
            bitmap = withContext(Dispatchers.IO) {
                val file = File(context.cacheDir, "campus-map.pdf")
                if(!file.exists()) context.assets.open("campus-map.pdf").use { input -> file.outputStream().use(input::copyTo) }
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                    PdfRenderer(descriptor).use { renderer -> renderer.openPage(0).use { page ->
                        Bitmap.createBitmap(3200, (3200f * page.height/page.width).toInt(), Bitmap.Config.ARGB_8888).also {
                            it.eraseColor(android.graphics.Color.WHITE)
                            page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    } }
                }
            }
        } catch(e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { android.util.Log.w("CampusMap", "Bundled map rendering failed", e); failed = true }
    }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    fun adjustZoom(value: Float) {
        zoom = value.coerceIn(1f, 5f)
        pan = Offset(pan.x.coerceIn(-bounds.width*(zoom-1)/2, bounds.width*(zoom-1)/2), pan.y.coerceIn(-bounds.height*(zoom-1)/2, bounds.height*(zoom-1)/2))
    }
    Surface(modifier, shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, Line), color = androidx.compose.ui.graphics.Color.White) {
        Column {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text("RIT campus", style = MaterialTheme.typography.titleMedium); Text("Published August 2026 · Saved offline", style = MaterialTheme.typography.labelMedium, color = Muted) }
                IconButton(onClick = { adjustZoom(zoom - .5f) }) { Icon(Icons.Outlined.Remove, "Zoom out") }
                IconButton(onClick = { adjustZoom(zoom + .5f) }) { Icon(Icons.Outlined.Add, "Zoom in") }
                IconButton(onClick = { zoom = 1f; pan = Offset.Zero }) { Icon(Icons.Outlined.CenterFocusStrong, "Reset map view") }
            }
            HorizontalDivider(color = Line)
            Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().onSizeChanged { bounds = it }
                .pointerInput(Unit) { detectTransformGestures { _, movement, scale, _ ->
                    adjustZoom(zoom * scale)
                    pan = Offset((pan.x + movement.x).coerceIn(-bounds.width*(zoom-1)/2, bounds.width*(zoom-1)/2), (pan.y + movement.y).coerceIn(-bounds.height*(zoom-1)/2, bounds.height*(zoom-1)/2))
                } }, contentAlignment = Alignment.Center) {
                val map = bitmap
                when {
                    failed -> EmptyResult("Map couldn't load", "The other campus sections are still available.", "Retry", { retry++ })
                    map == null -> CircularProgressIndicator()
                    else -> Box(Modifier.fillMaxSize().graphicsLayer { scaleX = zoom; scaleY = zoom; translationX = pan.x; translationY = pan.y }) {
                        Image(map.asImageBitmap(), "Official RIT parking and campus map with labeled buildings. Search the adjacent list for accessible building details.", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        val point = mapPoints[selectedId]
                        if(point != null) Canvas(Modifier.fillMaxSize()) {
                            val width = min(size.width, size.height * map.width / map.height)
                            val height = width * map.height / map.width
                            val center = Offset((size.width-width)/2 + point.x*width, (size.height-height)/2 + point.y*height)
                            drawCircle(BrightOrange.copy(alpha = .28f), 20.dp.toPx()/zoom, center)
                            drawCircle(Orange, 7.dp.toPx()/zoom, center)
                            drawCircle(androidx.compose.ui.graphics.Color.White, 3.dp.toPx()/zoom, center)
                        }
                    }
                }
            }
            Text("Pinch to zoom · Drag to explore · © RIT", Modifier.padding(12.dp), style = MaterialTheme.typography.labelMedium, color = Muted)
        }
    }
}
