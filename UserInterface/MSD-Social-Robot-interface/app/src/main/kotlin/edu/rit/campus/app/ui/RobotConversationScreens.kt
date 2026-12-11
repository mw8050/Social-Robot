package edu.rit.campus.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import edu.rit.campus.app.OfflineAppState
import edu.rit.campus.core.Section
import kotlinx.coroutines.launch

private fun OfflineAppState.robotAvailable()=conversationOnline && conversation?.adapterConnected==true
private fun OfflineAppState.connectionText():String=when {
    robotName==null -> "The robot connection is not set up yet. Campus information is still available offline."
    !conversationOnline -> "Connecting to the robot… Check that the tablet is on the robot’s Wi-Fi."
    conversation?.adapterConnected!=true -> "Tablet connected. The AGX assistant is not connected yet."
    conversation.testMode -> "TEST MODE · Scripted connection check. These are not answers from the AGX."
    else -> "Connected to the robot. Type a question or read along in Subtitles."
}
private fun OfflineAppState.statusText():String=if(!robotAvailable()) "Waiting for the robot" else when(conversation?.robotStatus) {
    "listening" -> "Listening"
    "thinking" -> "Thinking"
    "speaking" -> "Speaking"
    else -> "Ready"
}

@Composable
fun RobotAssistantScreen(state:OfflineAppState,onDraft:(String)->Unit,onSend:()->Unit) {
    val list=rememberLazyListState()
    val turns=state.conversation?.turns.orEmpty()
    val keyboard=LocalSoftwareKeyboardController.current
    val focus=LocalFocusManager.current
    val scope=rememberCoroutineScope()
    val latestIndex=turns.lastIndex+2 // Screen heading and connection notice precede the turns.
    val latestVisible by remember(list,latestIndex) { derivedStateOf { list.layoutInfo.visibleItemsInfo.any { it.index==latestIndex } } }
    val canSend=state.robotAvailable() && !state.sendingQuestion && state.questionDraft.isNotBlank() &&
        turns.none { it.state=="queued" || it.state=="thinking" } && turns.size<20
    val send={ if(canSend) { focus.clearFocus();keyboard?.hide();onSend() } }
    // Only a newly submitted question moves the list. A reply must not interrupt someone reading history.
    LaunchedEffect(turns.lastOrNull()?.requestId) { if(turns.isNotEmpty())list.animateScrollToItem(latestIndex) }
    BoxWithConstraints(Modifier.fillMaxSize().imePadding().padding(horizontal=28.dp,vertical=16.dp)) {
        val stackedComposer=maxWidth<600.dp || LocalDensity.current.fontScale>1.4f
        val maxQuestionLines=if(maxHeight<400.dp) 1 else 3
        Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("robot-conversation"),state=list,verticalArrangement=Arrangement.spacedBy(12.dp)) {
                item(key="heading",contentType="heading") { ScreenHeading(Section.ASSISTANT,"Type a question and read the robot’s response here.",Modifier.semantics { heading() }) }
                item(key="connection",contentType="connection") { Notice(state.connectionText(),Modifier.semantics { liveRegion=LiveRegionMode.Polite }) }
                if(turns.isEmpty())item(key="empty",contentType="empty") { Text("Ask about campus without speaking. Your conversation clears when you start a new visitor session.",color=Muted) }
                items(turns,key={it.requestId},contentType={"conversation-turn"}) { turn -> SurfaceCard(Modifier.fillMaxWidth()) {
                    Text("You",style=MaterialTheme.typography.labelLarge,color=Orange,modifier=Modifier.semantics { heading() })
                    Text(turn.question,style=MaterialTheme.typography.bodyLarge)
                    HorizontalDivider()
                    Text(if(state.conversation?.testMode==true) "Test robot · TEST MODE" else "Robot",style=MaterialTheme.typography.labelLarge,color=Navy,modifier=Modifier.semantics { heading() })
                    Text(when(turn.state) { "queued" -> "Question received…";"thinking" -> "Thinking…";else -> turn.answer },
                        style=MaterialTheme.typography.bodyLarge,modifier=Modifier.semantics { if(turn.requestId==turns.lastOrNull()?.requestId) liveRegion=LiveRegionMode.Polite })
                } }
                state.conversationNotice?.let { notice -> item(key="notice",contentType="notice") { Text(notice,color=Orange,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite }) } }
                if(turns.size>=20)item(key="limit",contentType="limit") { Text("Start a new visitor session to continue.",color=Muted) }
            }
            if(turns.isNotEmpty() && !latestVisible) TextButton(onClick={scope.launch { list.animateScrollToItem(latestIndex) }},modifier=Modifier.align(Alignment.End)) { Text("Latest response") }
            if(stackedComposer) Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                QuestionField(state.questionDraft,onDraft,send,maxQuestionLines,Modifier.fillMaxWidth())
                SendQuestionButton(state.robotAvailable(),canSend,send,Modifier.align(Alignment.End))
            } else Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                QuestionField(state.questionDraft,onDraft,send,maxQuestionLines,Modifier.weight(1f))
                SendQuestionButton(state.robotAvailable(),canSend,send)
            }
        }
    }
}

@Composable
private fun QuestionField(draft:String,onDraft:(String)->Unit,onSend:()->Unit,maxLines:Int,modifier:Modifier=Modifier) {
    OutlinedTextField(draft,onDraft,label={Text("Type your question")},modifier=modifier,minLines=1,maxLines=maxLines,
        keyboardOptions=KeyboardOptions(imeAction=ImeAction.Send),keyboardActions=KeyboardActions(onSend={onSend()}),
        supportingText={Text("${draft.length}/500",Modifier.semantics { contentDescription="${draft.length} of 500 characters" })})
}

@Composable
private fun SendQuestionButton(connected:Boolean,enabled:Boolean,onSend:()->Unit,modifier:Modifier=Modifier) {
    Button(onClick=onSend,enabled=enabled,modifier=modifier.heightIn(min=52.dp)) {
        Text(if(connected) "Send to robot" else "Send to robot · not connected")
    }
}

@Composable
fun RobotSubtitleScreen(state:OfflineAppState,onClose:()->Unit) {
    val caption=state.conversation?.caption.orEmpty()
    val scroll=rememberScrollState()
    // A replacement caption starts at its first words, even after the previous caption was scrolled.
    LaunchedEffect(caption,state.robotAvailable(),state.session) { scroll.scrollTo(0) }
    Column(Modifier.fillMaxSize().padding(32.dp),verticalArrangement=Arrangement.spacedBy(20.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text("Robot subtitles",style=MaterialTheme.typography.headlineLarge,modifier=Modifier.weight(1f).semantics { heading() })
            OutlinedButton(onClick=onClose) { Text("Back to campus") }
        }
        Notice(state.connectionText())
        Text(state.statusText(),style=MaterialTheme.typography.titleLarge,color=Orange,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
        Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).testTag("robot-caption-scroll"),contentAlignment=Alignment.CenterStart) {
            Text(when {
                state.robotAvailable() && caption.isNotBlank() -> caption
                state.robotName==null -> "Subtitle connection is not set up yet."
                !state.conversationOnline -> "The connection is unavailable. Live subtitles are paused."
                state.conversation?.adapterConnected!=true -> "Waiting for the AGX assistant to connect."
                else -> "The robot’s next words will appear here."
            },
                style=MaterialTheme.typography.headlineLarge,modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
        }
        Text("For typing, open Ask the Assistant. Audio and the microphone are handled by the robot.",color=Muted)
    }
}
