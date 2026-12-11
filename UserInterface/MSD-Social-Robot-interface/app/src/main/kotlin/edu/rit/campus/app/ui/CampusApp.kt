package edu.rit.campus.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import edu.rit.campus.app.CampusViewModel
import edu.rit.campus.app.BuildConfig
import edu.rit.campus.core.*

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CampusApp(model: CampusViewModel, onOpenUrl: (String) -> Unit, onVoice: () -> Unit, onSpeak: (String) -> Unit, onStopSpeech: () -> Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val robot by model.robot.status.collectAsStateWithLifecycle()
    var voiceDisclosure by remember { mutableStateOf(false) }
    var resetConfirmation by remember { mutableStateOf(false) }
    val baseDensity = LocalDensity.current
    val keyboardVisible = WindowInsets.ime.getBottom(baseDensity) > 0
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    LaunchedEffect(state.session) { onStopSpeech(); voiceDisclosure = false; resetConfirmation = false }
    LaunchedEffect(state.section) { onStopSpeech(); focus.clearFocus(); keyboard?.hide() }
    BackHandler(enabled = state.section != Section.HOME) { onStopSpeech(); model.navigate(Section.HOME) }
    CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, baseDensity.fontScale * if(state.largeText) 1.18f else 1f)) {
        CampusTheme {
            Surface(Modifier.fillMaxSize(), color = CanvasColor) {
                Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    if (!keyboardVisible) Surface(color = Color.White) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text("RIT", color = BrightOrange, fontSize = 31.sp, fontWeight = FontWeight.Black,
                                modifier = Modifier.combinedClickable(onClick = { model.navigate(Section.HOME) }, onLongClick = { model.showControls(true) }, onLongClickLabel = "Open demo controls"))
                            Box(Modifier.width(1.dp).height(32.dp).background(Line))
                            Column(Modifier.weight(1f)) {
                                Text("Campus Assistant", style = MaterialTheme.typography.titleMedium)
                                Text("Multidisciplinary Senior Design", style = MaterialTheme.typography.labelMedium, color = Muted)
                            }
                            OutlinedButton(onClick = { onStopSpeech(); model.showVisit(true) }) {
                                Icon(Icons.Outlined.Bookmarks, null, Modifier.size(19.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("My Visit (${state.visit.stops.size})")
                            }
                            Badge("OFFLINE DEMO", Navy)
                            IconToggleButton(checked = state.largeText, onCheckedChange = { model.toggleLargeText() }) {
                                Icon(Icons.Outlined.TextFields, if(state.largeText) "Use standard text size" else "Use larger text", tint = if(state.largeText) Orange else Ink)
                            }
                            IconButton(onClick = { onStopSpeech(); resetConfirmation = true }) { Icon(Icons.Outlined.RestartAlt, "Start a new visitor session") }
                        }
                    }
                    HorizontalDivider(color = Line)
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        when {
                            state.loading -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
                                CircularProgressIndicator(); Text("Getting campus ready…", color = Muted)
                            }
                            state.catalog == null -> EmptyResult("Let's try that again", state.error ?: "Campus information is unavailable.", "Retry", model::reload)
                            else -> key(state.session) {
                                val catalog = state.catalog!!
                                AnimatedContent(state.section, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "section") { section ->
                                    when(section) {
                                        Section.CALENDAR -> EmptyResult("Calendar", "Saved events are available in the new offline app.")
                                        Section.HOME -> HomeScreen({ model.navigate(it) }, model::ask)
                                        Section.MAP -> MapScreen(catalog, state.visit, model::savePlace, state.selectedPlaceId, model::selectPlace, robot, model.robot::previewJourney, model.robot::cancelJourney, onOpenUrl)
                                        Section.DIRECTORY -> DirectoryScreen(catalog, state.visit, model::savePlace) { model.navigate(Section.MAP, it) }
                                        Section.DINING -> DiningScreen(catalog, onOpenUrl) { model.navigate(Section.MAP, it) }
                                        Section.SHUTTLES -> ShuttlesScreen(catalog, onOpenUrl)
                                        Section.CAMPUS_LIFE -> CampusLifeScreen(catalog, onOpenUrl)
                                        Section.ASSISTANT -> AssistantScreen(state, model::ask, { target, place -> model.navigate(target, place) }, model::cancelAnswer,
                                            { onStopSpeech(); model.clearChat() }, { voiceDisclosure = true }, onSpeak, model::touch)
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = Line)
                    if (!keyboardVisible) Surface(color = Color.White) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                            Section.entries.forEach { section ->
                                val selected = state.section == section
                                Surface(onClick = { onStopSpeech(); model.navigate(section) }, color = if(selected) Orange.copy(alpha=.08f) else Color.White, shape = RoundedCornerShape(14.dp)) {
                                    Column(Modifier.widthIn(min = 100.dp).padding(horizontal = 12.dp, vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Icon(section.icon, null, Modifier.size(24.dp), tint = if(selected) Orange else Muted)
                                        Text(section.shortTitle, style = MaterialTheme.typography.labelMedium, color = if(selected) Orange else Muted)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if(state.visitVisible && state.catalog != null) VisitDialog(state.catalog!!, state.visit,
                { model.showVisit(false) }, model::addStarterVisit,
                { model.showVisit(false); model.navigate(Section.MAP, it) }, model::removeStop, model::toggleVisited, model::moveStop)
            if(voiceDisclosure) AlertDialog(onDismissRequest = { voiceDisclosure = false }, title = { Text("Use voice input?") },
                text = { Text("Android will open this tablet's speech service. It may need internet and process audio through its provider. The transcript will be sent only to the scripted demo assistant.") },
                confirmButton = { TextButton(onClick = { voiceDisclosure = false; onVoice() }) { Text("Continue") } },
                dismissButton = { TextButton(onClick = { voiceDisclosure = false }) { Text("Type instead") } })
            if(resetConfirmation) AlertDialog(onDismissRequest = { resetConfirmation = false }, title = { Text("Start fresh?") },
                text = { Text("Clear this conversation and saved visit, then return to the welcome screen for the next visitor.") },
                confirmButton = { TextButton(onClick = { resetConfirmation = false; model.reset() }) { Text("Start fresh") } },
                dismissButton = { TextButton(onClick = { resetConfirmation = false }) { Text("Keep exploring") } })
            if(state.demoControls) AlertDialog(onDismissRequest = { model.showControls(false) }, title = { Text("Demo controls") },
                text = { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Version ${BuildConfig.VERSION_NAME}\nOffline catalog · Scripted assistant\nNo Jetson or live robot connected")
                    Text("Simulated battery: ${robot.batteryPercent}%")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Simulated connection", Modifier.weight(1f))
                        Switch(robot.connection == Connection.CONNECTED, { model.robot.setConnected(it) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Presentation mode")
                            Text("Keep this session until you reset it", style = MaterialTheme.typography.labelMedium, color = Muted)
                        }
                        Switch(state.presentationMode, model::setPresentationMode)
                    }
                    Text("Long-press RIT to reopen. These controls affect simulation only.", color = Muted)
                } }, confirmButton = { TextButton(onClick = { model.showControls(false) }) { Text("Done") } })
        }
    }
}
