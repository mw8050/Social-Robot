package edu.rit.campus.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import edu.rit.campus.app.ui.*
import edu.rit.campus.core.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Deterministic rendering checks: no paired robot, network, or saved visitor state is required. */
class ScreenAccessibilityTest {
    @get:Rule val rule=createComposeRule()

    @Composable
    private fun TestViewport(fontScale:Float=1f,content:@Composable ()->Unit) {
        val density=LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density,fontScale)) {
            CampusTheme { Box(Modifier.sizeIn(maxWidth=700.dp,maxHeight=520.dp).fillMaxSize()) { content() } }
        }
    }

    private fun connected(turns:List<ConversationTurn> = emptyList(),caption:String="")=OfflineAppState(
        robotName="Test robot",conversationOnline=true,
        conversation=ConversationSnapshot("test-session",adapterConnected=true,testMode=true,robotStatus="idle",turns=turns,caption=caption),
    )

    @Test fun publishedResultsAndFiltersRemainReachableAtDoubleTextSize() {
        val bundle=InstrumentationRegistry.getInstrumentation().targetContext.assets.open("campus-data.json").use { parseOfflinePackage(readPackageBytes(it)) }
        var section by mutableStateOf(Section.DINING)
        rule.setContent { TestViewport(2f) {
            when(section) {
                Section.DINING -> PublishedDiningScreen(bundle,{},{})
                Section.SHUTTLES -> PublishedShuttlesScreen(bundle,{})
                else -> PublishedCalendarScreen(bundle,{})
            }
        } }
        rule.onNodeWithTag("dining-content").performScrollToNode(hasText("Artesano Bakery & Café"))
        rule.onNodeWithText("Artesano Bakery & Café").assertIsDisplayed()
        rule.onNodeWithTag("dining-content").performScrollToNode(hasText("Find a dining location"))
        rule.onNodeWithText("Find a dining location").performTextInput("Bytes")
        rule.onNodeWithText("Find a dining location").performImeAction()
        rule.onNodeWithTag("dining-content").performScrollToNode(hasText("Bytes"))
        rule.onAllNodesWithText("Bytes").onLast().assertIsDisplayed()

        rule.runOnIdle { section=Section.SHUTTLES }
        rule.onNodeWithTag("shuttle-content").performScrollToNode(hasText("Official timetable and service details · online"))
        rule.onNodeWithText("Official timetable and service details · online").assertIsDisplayed()

        rule.runOnIdle { section=Section.CALENDAR }
        rule.onNodeWithTag("calendar-content").performScrollToNode(hasText("Search calendar"))
        rule.onNodeWithText("Search calendar").performTextInput("no matching test event 93475")
        rule.onNodeWithText("Search calendar").performImeAction()
        rule.onNodeWithTag("calendar-content").performScrollToNode(hasText("No matching upcoming events"))
        rule.onNodeWithText("No matching upcoming events").assertIsDisplayed()
    }

    @Test fun keyboardSendUsesTheSameConnectionAndPendingQuestionGuardsAsTheButton() {
        var state by mutableStateOf(connected())
        var sends=0
        rule.setContent { TestViewport(1.8f) {
            RobotAssistantScreen(state,{state=state.copy(questionDraft=it)},{sends++;state=state.copy(questionDraft="",sendingQuestion=true)})
        } }
        rule.onNodeWithText("Type your question").performTextInput("Where is the library?")
        rule.onNodeWithText("Send to robot").assertIsDisplayed().assertIsEnabled()
        rule.onNodeWithText("Type your question").performImeAction()
        rule.runOnIdle {
            assertEquals(1,sends)
            state=state.copy(questionDraft="Another question",sendingQuestion=false,
                conversation=state.conversation!!.copy(turns=listOf(ConversationTurn("pending","Where is the library?",state="thinking"))))
        }
        rule.onNodeWithText("Send to robot").assertIsNotEnabled()
        rule.onNodeWithText("Type your question").performImeAction()
        rule.runOnIdle { assertEquals(1,sends);state=state.copy(conversationOnline=false) }
        rule.onNodeWithText("Send to robot · not connected").assertIsNotEnabled()
        rule.onNodeWithText("Type your question").performImeAction()
        rule.runOnIdle { assertEquals(1,sends) }
    }

    @Test fun incomingReplyPreservesHistoryPositionAndLatestResponseIsReachable() {
        val turns=(1..12).map { ConversationTurn("turn-$it","Question $it","Answer $it","complete") }
        var state by mutableStateOf(connected(turns))
        rule.setContent { TestViewport { RobotAssistantScreen(state,{},{}) } }
        rule.onNodeWithTag("robot-conversation").performScrollToNode(hasText("Question 1"))
        rule.onNodeWithText("Question 1").assertIsDisplayed()
        rule.runOnIdle { state=state.copy(conversation=state.conversation!!.copy(turns=turns.dropLast(1)+turns.last().copy(answer="Updated latest answer"))) }
        rule.onNodeWithText("Question 1").assertIsDisplayed()
        rule.onNodeWithText("Latest response").performClick()
        rule.onNodeWithText("Updated latest answer").assertIsDisplayed()
    }

    @Test fun replacementCaptionStartsAtTopAndDisconnectHidesThePreviousWords() {
        val first="First caption. "+"These are test caption words. ".repeat(100)
        val second="Second caption. "+"These are replacement words. ".repeat(100)
        var state by mutableStateOf(connected(caption=first))
        rule.setContent { TestViewport { RobotSubtitleScreen(state,{}) } }
        rule.onNodeWithTag("robot-caption-scroll").performTouchInput { swipeUp() }
        val before=rule.onNodeWithTag("robot-caption-scroll").fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue(before.value()>0f)
        rule.runOnIdle {
            state=state.copy(conversation=state.conversation!!.copy(caption=second))
        }
        rule.waitForIdle()
        val range=rule.onNodeWithTag("robot-caption-scroll").fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertEquals(0f,range.value(),0f)
        rule.runOnIdle { state=state.copy(conversationOnline=false) }
        rule.onNodeWithText(second).assertDoesNotExist()
        rule.onNodeWithText("The connection is unavailable. Live subtitles are paused.").assertIsDisplayed()
    }
}
