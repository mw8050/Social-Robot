package edu.rit.campus.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import edu.rit.campus.app.*
import edu.rit.campus.core.*

@Composable
fun OfflineCampusApp(model: OfflineCampusViewModel,onOpenUrl:(String)->Unit,onImport:()->Unit,onPair:()->Unit) {
    val state by model.state.collectAsStateWithLifecycle()
    val density=LocalDensity.current
    val keyboard=LocalSoftwareKeyboardController.current
    val focus=LocalFocusManager.current
    val typing=WindowInsets.ime.getBottom(density)>0
    var reset by remember { mutableStateOf(false) }
    LaunchedEffect(state.section,state.subtitleMode,state.session) { focus.clearFocus();keyboard?.hide();reset=false }
    BackHandler(state.section!=Section.HOME || state.subtitleMode) { model.navigate(Section.HOME) }
    CompositionLocalProvider(LocalDensity provides Density(density.density,density.fontScale*if(state.largeText) 1.18f else 1f)) {
        CampusTheme {
            Surface(Modifier.fillMaxSize(),color=CanvasColor) {
                Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    if(!typing) Surface(color=Color.White) {
                        Row(Modifier.fillMaxWidth().padding(horizontal=20.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                            TextButton(onClick={model.navigate(Section.HOME)}) { Text("RIT",fontSize=30.sp,fontWeight=FontWeight.Black,color=BrightOrange) }
                            Column(Modifier.weight(1f)) { Text("Campus Assistant",style=MaterialTheme.typography.titleMedium);Text("RIT social robot",style=MaterialTheme.typography.labelMedium,color=Muted) }
                            OutlinedButton(onClick={model.showVisit(true)}) { Text("My Visit (${state.visit.stops.size})") }
                            // Subtitles are retained in RobotConversationScreens for the next team.
                            // Submission UI intentionally has no subtitle entry point.
                            IconToggleButton(state.largeText,{model.toggleLargeText()}) { Icon(Icons.Outlined.TextFields,if(state.largeText) "Use standard text size" else "Use larger text") }
                            IconButton(onClick={reset=true}) { Icon(Icons.Outlined.RestartAlt,"Start a new visitor session") }
                            IconButton(onClick={model.showAdmin(true)}) { Icon(Icons.Outlined.Settings,"Admin") }
                        }
                    }
                    HorizontalDivider(color=Line)
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        when {
                            state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                            state.saved==null || state.catalog==null -> EmptyResult("Campus information could not load",state.error ?: "Please try again.","Retry",model::reload)
                            else -> key(state.session) {
                                val bundle=state.saved!!.bundle
                                val catalog=state.catalog!!
                                when(state.section) {
                                    Section.HOME -> HomeScreen({model.navigate(it)},{model.navigate(Section.ASSISTANT)})
                                    Section.MAP -> MapScreen(catalog,state.visit,model::savePlace,state.selectedPlaceId,model::selectPlace,RobotStatus(connection=Connection.DISCONNECTED),{},{},onOpenUrl)
                                    Section.DIRECTORY -> DirectoryScreen(catalog,state.visit,model::savePlace) { model.navigate(Section.MAP,it) }
                                    Section.DINING -> PublishedDiningScreen(bundle,onOpenUrl) { model.navigate(Section.MAP,it) }
                                    Section.SHUTTLES -> PublishedShuttlesScreen(bundle,onOpenUrl)
                                    Section.CALENDAR -> PublishedCalendarScreen(bundle,onOpenUrl)
                                    Section.CAMPUS_LIFE -> CampusLifeScreen(catalog,onOpenUrl)
                                    Section.ASSISTANT -> RobotAssistantScreen(state,model::questionDraft,model::sendQuestion)
                                }
                            }
                        }
                    }
                    if(!typing && !state.subtitleMode) Surface(color=Color.White) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=12.dp,vertical=5.dp),horizontalArrangement=Arrangement.SpaceEvenly) {
                            listOf(Section.HOME,Section.MAP,Section.DINING,Section.SHUTTLES,Section.DIRECTORY,Section.CAMPUS_LIFE,Section.CALENDAR,Section.ASSISTANT).forEach { s ->
                                Surface(onClick={model.navigate(s)},modifier=Modifier.semantics { selected=state.section==s;role=Role.Tab },shape=RoundedCornerShape(12.dp),color=if(state.section==s) Orange.copy(alpha=.08f) else Color.White) {
                                    Column(Modifier.widthIn(min=94.dp).padding(horizontal=12.dp,vertical=8.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                        Icon(s.icon,null,tint=if(state.section==s) Orange else Muted)
                                        Text(s.shortTitle,style=MaterialTheme.typography.labelMedium,color=if(state.section==s) Orange else Muted)
                                    }
                                }
                            }
                        }
                    }
                    state.saved?.notice?.let { Text(it,Modifier.fillMaxWidth().padding(8.dp),color=Orange,style=MaterialTheme.typography.labelMedium) }
                }
            }
            if(state.visitVisible && state.catalog!=null) VisitDialog(state.catalog!!,state.visit,{model.showVisit(false)},model::starterVisit,
                {model.showVisit(false);model.navigate(Section.MAP,it)},model::removeStop,model::toggleVisited,model::moveStop)
            if(reset) AlertDialog(onDismissRequest={reset=false},title={Text("Start fresh?")},text={Text("Clear this visitor’s visit list and typed question. Saved campus information will stay on the tablet.")},
                confirmButton={TextButton(onClick={reset=false;model.reset()}){Text("Start fresh")}},dismissButton={TextButton(onClick={reset=false}){Text("Keep exploring")}})
            if(state.adminVisible) AdminDialog(state,model::unlock,{model.showAdmin(false)},onImport,onPair,model::syncCampus,model::cancelSync,model::forgetRobot,model::presentation)
        }
    }
}

@Composable
private fun AdminDialog(state:OfflineAppState,onUnlock:(String,String)->Unit,onClose:()->Unit,onImport:()->Unit,onPair:()->Unit,onSync:(Boolean)->Unit,onCancel:()->Unit,onForget:()->Unit,onPresentation:(Boolean)->Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    LaunchedEffect(state.adminUnlocked) { if(state.adminUnlocked) { focus.clearFocus();keyboard?.hide() } }
    var pin by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    Dialog(onDismissRequest=onClose,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.padding(24.dp).widthIn(max=900.dp).fillMaxWidth().fillMaxHeight(.92f),shape=RoundedCornerShape(24.dp),color=CanvasColor) {
            Column(Modifier.padding(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Text("Admin",style=MaterialTheme.typography.headlineMedium,modifier=Modifier.weight(1f))
                    TextButton(onClick=onClose){Text("Close admin")}
                }
                if(!state.adminUnlocked) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Text(if(state.adminConfigured) "Enter the tablet’s admin PIN." else "First setup: choose an admin PIN before the tablet is used by visitors.")
                    OutlinedTextField(pin,{pin=it.filter(Char::isDigit).take(12)},label={Text(if(state.adminConfigured) "Admin PIN" else "New PIN (5–12 digits)")},singleLine=true,
                        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth())
                    if(!state.adminConfigured) OutlinedTextField(confirmation,{confirmation=it.filter(Char::isDigit).take(12)},label={Text("Confirm PIN")},singleLine=true,
                        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),visualTransformation=PasswordVisualTransformation(),modifier=Modifier.fillMaxWidth())
                    PrimaryButton(if(state.adminConfigured) "Unlock" else "Save PIN",{onUnlock(pin,confirmation);pin="";confirmation=""},enabled=!state.adminBusy)
                    Text("This locks the app’s settings. It does not lock Android or pair the robot.",color=Muted)

                    }                } else {
                    val busy=state.adminBusy || state.syncBusy
                    LazyColumn(Modifier.weight(1f).testTag("admin-content"),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        item { Text("Version ${BuildConfig.VERSION_NAME} · ${state.saved?.origin ?: "No saved information"}",color=Muted) }
                        item { SurfaceCard(Modifier.fillMaxWidth()) {
                            Text("Robot connection",style=MaterialTheme.typography.titleMedium)
                            Text(state.robotName ?: "No robot paired",color=Navy)
                            state.robotAddress?.let { Text(it,color=Muted) }
                            Text("Connect the tablet to the robot’s Wi-Fi. USB-C alone does not establish this connection.",color=Muted)
                            Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                                OutlinedButton(onClick=onPair,enabled=!busy) { Text(if(state.robotName==null) "Connect robot" else "Replace connection") }
                                if(state.robotName!=null) TextButton(onClick=onForget,enabled=!busy) { Text("Forget robot") }
                            }
                        } }
                        item { SurfaceCard(Modifier.fillMaxWidth()) {
                            Text("Campus updates",style=MaterialTheme.typography.titleMedium)
                            Text("Ask the robot to check public campus sources, then save the update here. This can take several minutes.",color=Muted)
                            PrimaryButton("Update campus information",{onSync(true)},enabled=!busy && state.robotName!=null)
                            OutlinedButton(onClick={onSync(false)},enabled=!busy && state.robotName!=null) { Text("Download saved copy") }
                            Text("Download uses the robot’s existing copy without checking websites again. Saved information works offline.",style=MaterialTheme.typography.labelMedium,color=Muted)
                        } }
                        item { SurfaceCard(Modifier.fillMaxWidth()) {
                            Text("Update from a file",style=MaterialTheme.typography.titleMedium)
                            Text("Choose campus-data.json from the updater. The file is checked before replacing this tablet’s saved copy.",color=Muted)
                            PrimaryButton("Import campus update",onImport,enabled=!busy)
                        } }
                        item {
                            Row(verticalAlignment=Alignment.CenterVertically) { Text("Presentation mode",Modifier.weight(1f));Switch(state.presentationMode,onPresentation) }
                            Text("Keeps the visitor session open. Admin still locks after two minutes without interaction.",style=MaterialTheme.typography.labelMedium,color=Muted)
                        }
                        items(state.saved?.bundle?.datasets.orEmpty(),key={it.id}) { section -> SurfaceCard(Modifier.fillMaxWidth()) {
                            Text(section.id.replace('_',' '),style=MaterialTheme.typography.titleMedium)
                            Text("${section.records.size} records · ${section.status}",color=Muted)
                            DataFreshness(section)
                            if(section.coverageStart!=null) Text("Coverage: ${section.coverageStart} – ${section.coverageEnd}",color=Muted)
                            section.warnings.forEach { Text(it,style=MaterialTheme.typography.labelMedium,color=Muted) }
                        } }
                    }
                    if(state.syncBusy) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        TextButton(onClick=onCancel) { Text("Stop tablet sync") }
                    }
                    state.syncMessage?.let { Text(it,color=Navy) }
                }
                if(state.adminBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                state.adminMessage?.let { Text(it,color=Navy) }
            }
        }
    }
}
