package edu.rit.campus.app.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import edu.rit.campus.app.AppState
import edu.rit.campus.core.*

@Composable
fun AssistantScreen(state: AppState, onAsk: (String) -> Unit, onNavigate: (Section, String?) -> Unit,
                    onCancel: () -> Unit, onClear: () -> Unit, onVoice: () -> Unit,
                    onSpeak: (String) -> Unit, onTouch: () -> Unit) {
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var draft by remember { mutableStateOf("") }
    val scroll = rememberLazyListState()
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(state.messages.size, state.thinking) {
        if(scroll.layoutInfo.totalItemsCount > 0) scroll.animateScrollToItem(scroll.layoutInfo.totalItemsCount - 1)
    }
    Column(Modifier.fillMaxSize().padding(24.dp).imePadding()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) { if(!typing) ScreenHeading(Section.ASSISTANT, "A little help finding your way.") else Text("Ask the Assistant", style = MaterialTheme.typography.titleLarge) }
            TextButton(onClick = onClear, enabled = state.messages.isNotEmpty()) { Text("Clear conversation") }
        }
        if (!typing) Notice("Scripted demo · Answers stay on this tablet. Voice input uses the tablet's speech service.")
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = scroll, contentPadding = PaddingValues(vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if(state.messages.isEmpty()) item {
                SurfaceCard(Modifier.fillMaxWidth()) {
                    Eyebrow("HELLO THERE")
                    Text("What would you like to know?", style = MaterialTheme.typography.headlineMedium)
                    Text("Try a question below, type your own, or use voice input if it's available on this tablet.", color = Muted)
                    listOf("Where is the library?", "Where can I get coffee?", "How do I find a shuttle?").forEach { prompt ->
                        OutlinedButton(onClick = { onAsk(prompt) }, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp), shape = RoundedCornerShape(12.dp)) { Text(prompt) }
                    }
                }
            }
            items(state.messages, key = { it.id }) { message ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if(message.user) Arrangement.End else Arrangement.Start) {
                    Surface(Modifier.widthIn(max = 760.dp).fillMaxWidth(if(message.user) .75f else .95f),
                        color = if(message.user) Ink else Color.White, shape = RoundedCornerShape(18.dp), border = if(message.user) null else BorderStroke(1.dp, Line)) {
                        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(if(message.user) "YOU" else "CAMPUS ASSISTANT", color = if(message.user) Color(0xFFCAD4DE) else Orange, style = MaterialTheme.typography.labelMedium)
                            Text(message.text, color = if(message.user) Color.White else Ink, style = MaterialTheme.typography.bodyLarge)
                            message.reply?.section?.let { section -> PrimaryButton("Open ${section.shortTitle}", { onNavigate(section, message.reply?.placeId) }) }
                            if(!message.user) TextButton(onClick = { onSpeak(message.text) }) { Icon(Icons.AutoMirrored.Outlined.VolumeUp, null); Spacer(Modifier.width(8.dp)); Text("Read aloud") }
                        }
                    }
                }
            }
            if(state.thinking) item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    Text("Preparing a demo answer…", color = Muted)
                    TextButton(onClick = onCancel) { Text("Cancel") }
                }
            }
            if(state.error != null) item { Notice(state.error, color = Orange) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(draft, { draft = it.take(500); onTouch() }, label = { Text("Ask about campus") },
                modifier = Modifier.weight(1f), maxLines = 3, shape = RoundedCornerShape(14.dp), supportingText = { Text("${draft.length}/500") })
            FilledTonalIconButton(onClick = onVoice, enabled = !state.thinking, modifier = Modifier.size(54.dp)) { Icon(Icons.Outlined.Mic, "Use voice input") }
            PrimaryButton("Send", { onAsk(draft); draft = ""; keyboard?.hide() }, enabled = draft.isNotBlank() && !state.thinking)
        }
    }
}
