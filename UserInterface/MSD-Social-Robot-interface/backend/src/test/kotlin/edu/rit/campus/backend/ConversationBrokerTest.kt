package edu.rit.campus.backend

import edu.rit.campus.backend.bridge.*
import edu.rit.campus.core.*
import kotlinx.coroutines.runBlocking
import java.util.UUID
import kotlin.test.*

class ConversationBrokerTest {
    private var clock=100_000L
    private val broker=ConversationBroker { clock }
    private fun id()=UUID.randomUUID().toString()
    private fun session():VisitorSession=VisitorSession(id()).also { broker.open(it);broker.work(AdapterHeartbeat(true)) }
    @Test fun questionDeliveryIsIdempotentAndRepliesAreCorrelated() {
        val s=session();val q=TypedQuestion(s.sessionId,id(),"Where is the library?")
        broker.ask(q);broker.ask(q)
        assertEquals(q,broker.work(AdapterHeartbeat(true)).question)
        assertEquals(q,broker.work(AdapterHeartbeat(true)).question)
        broker.event(AdapterEvent(s.sessionId,1,"answer","Test answer",q.requestId))
        val result=broker.poll(s)
        assertEquals(1,result.turns.size);assertEquals("complete",result.turns.single().state)
        assertEquals("Test answer",result.turns.single().answer);assertTrue(result.testMode)
        assertTrue(broker.poll(s).revision>result.revision)
        validateConversation(result)
        assertFalse(broker.agxConnected())
        assertNull(broker.work(AdapterHeartbeat(true)).question)
        assertEquals(result.turns,broker.ask(q).turns) // A lost answer response must not enqueue duplicate work.
        assertFailsWith<ProtocolFailure> { broker.ask(q.copy(text="Different question")) }
    }
    @Test fun newVisitorCannotReceiveOldRepliesOrDelayedReset() {
        val old=session();val question=TypedQuestion(old.sessionId,id(),"Private question")
        broker.ask(question)
        val fresh=VisitorSession(id());broker.open(fresh)
        assertFailsWith<ProtocolFailure> { broker.event(AdapterEvent(old.sessionId,1,"answer","Old answer",question.requestId)) }
        broker.reset(old)
        assertEquals(409,assertFailsWith<ProtocolFailure> { broker.open(old) }.status)
        assertTrue(broker.poll(fresh).turns.isEmpty());assertEquals("",broker.poll(fresh).caption)
    }
    @Test fun resetBeforeDelayedOpenCannotDisplaceTheCurrentVisitor() {
        val old=VisitorSession(id());val fresh=session()
        broker.reset(old)
        assertEquals("session_expired",assertFailsWith<ProtocolFailure> { broker.open(old) }.code)
        assertEquals(fresh.sessionId,broker.poll(fresh).sessionId)
    }
    @Test fun expiredSessionCannotBeReopenedDuringTheRetryWindow() {
        val old=session()
        clock+=180_000
        assertEquals("session_expired",assertFailsWith<ProtocolFailure> { broker.open(old) }.code)
        val fresh=VisitorSession(id())
        assertEquals(fresh.sessionId,broker.open(fresh).sessionId)
    }
    @Test fun retiredSessionProtectionIsBoundedInTimeAndCount() {
        val oldest=VisitorSession(id());broker.reset(oldest)
        repeat(256) { broker.reset(VisitorSession(id())) }
        assertEquals(oldest.sessionId,broker.open(oldest).sessionId) // Oldest UUID is evicted at the fixed capacity.
        broker.reset(oldest)
        assertFailsWith<ProtocolFailure> { broker.open(oldest) }
        clock+=180_000
        assertEquals(oldest.sessionId,broker.open(oldest).sessionId)
    }
    @Test fun disconnectClearsCaptionAndFailsPendingQuestion() {
        val s=session();broker.ask(TypedQuestion(s.sessionId,id(),"Question"))
        broker.event(AdapterEvent(s.sessionId,1,"caption","Robot speaking"))
        clock+=10_001
        val value=broker.poll(s)
        assertFalse(value.adapterConnected);assertEquals("",value.caption)
        assertEquals("error",value.turns.single().state)
        assertFailsWith<ProtocolFailure> { broker.ask(TypedQuestion(s.sessionId,id(),"Another question")) }
    }
    @Test fun staleEventsAreIgnoredAndFinishedRequestsCannotChange() {
        val s=session();val q=TypedQuestion(s.sessionId,id(),"Hello");broker.ask(q)
        broker.event(AdapterEvent(s.sessionId,3,"caption","Newest caption"))
        assertFalse(broker.event(AdapterEvent(s.sessionId,2,"caption","Old caption")).accepted)
        assertEquals("Newest caption",broker.poll(s).caption)
        broker.event(AdapterEvent(s.sessionId,4,"answer","Done",q.requestId))
        assertFailsWith<ProtocolFailure> { broker.event(AdapterEvent(s.sessionId,5,"answer","Late duplicate",q.requestId)) }
        assertEquals("Done",broker.poll(s).turns.single().answer)
    }
    @Test fun completedCaptionDoesNotReappearAfterAdapterReconnect() {
        val s=session();val q=TypedQuestion(s.sessionId,id(),"Hello");broker.ask(q)
        broker.event(AdapterEvent(s.sessionId,1,"caption","Old spoken response",q.requestId))
        broker.event(AdapterEvent(s.sessionId,2,"answer","Complete",q.requestId))
        clock+=10_000
        broker.work(AdapterHeartbeat(true)) // Reconnect without an intervening tablet poll.
        val result=broker.poll(s)
        assertTrue(result.adapterConnected)
        assertEquals("",result.caption);assertEquals("idle",result.robotStatus)
        assertEquals("Complete",result.turns.single().answer)
    }
    @Test fun newQuestionAndFailedResponseClearUnrelatedCaptions() {
        val s=session()
        broker.event(AdapterEvent(s.sessionId,1,"caption","Previous speech"))
        val q=TypedQuestion(s.sessionId,id(),"Question")
        assertEquals("",broker.ask(q).caption)
        broker.event(AdapterEvent(s.sessionId,2,"caption","Partial response",q.requestId))
        broker.event(AdapterEvent(s.sessionId,3,"error","Could not respond",q.requestId))
        assertEquals("",broker.poll(s).caption)
    }
    @Test fun restartedSimulatorResumesAcceptedSequenceForActiveSession()=runBlocking {
        val s=session()
        broker.event(AdapterEvent(s.sessionId,40,"caption","Earlier simulator output"))
        val q=TypedQuestion(s.sessionId,id(),"New question");broker.ask(q)
        assertEquals(40L,broker.work(AdapterHeartbeat(true)).lastSequence)
        val adapter=ScriptedTestAdapter({ broker.work(AdapterHeartbeat(true)) },{ broker.event(it) },{})
        adapter.tick()
        val result=broker.poll(s)
        assertEquals("complete",result.turns.single().state)
        assertTrue(result.turns.single().answer.startsWith("Test response:"))
        assertTrue(broker.work(AdapterHeartbeat(true)).lastSequence>40)
    }
    @Test fun simulatorDoesNotTreatIgnoredAnswerAsCompletion()=runBlocking {
        val s=session();broker.ask(TypedQuestion(s.sessionId,id(),"Question"))
        var ignored=false
        val adapter=ScriptedTestAdapter({ broker.work(AdapterHeartbeat(true)) },{
            if(it.kind=="answer" && !ignored) { ignored=true;BridgeAck(false) } else broker.event(it)
        },{})
        assertFailsWith<IllegalStateException> { adapter.tick() }
        assertEquals("thinking",broker.poll(s).turns.single().state)
        adapter.tick()
        assertEquals("complete",broker.poll(s).turns.single().state)
    }
    @Test fun expiryInputAndPendingBoundariesAreEnforced() {
        val s=session()
        assertFailsWith<ProtocolFailure> { broker.ask(TypedQuestion(s.sessionId,id(),"x".repeat(501))) }
        assertFailsWith<ProtocolFailure> { broker.event(AdapterEvent(s.sessionId,1,"status","moving")) }
        broker.ask(TypedQuestion(s.sessionId,id(),"First"))
        assertFailsWith<ProtocolFailure> { broker.ask(TypedQuestion(s.sessionId,id(),"Second")) }
        clock+=180_000
        assertFailsWith<ProtocolFailure> { broker.poll(s) }
        assertNull(broker.work(AdapterHeartbeat(true)).sessionId)
    }
    @Test fun longModelResponseTimesOutEvenWithHeartbeat() {
        val s=session();val q=TypedQuestion(s.sessionId,id(),"Hello");broker.ask(q)
        repeat(19) { clock+=5000;broker.work(AdapterHeartbeat(true)) }
        assertEquals("error",broker.poll(s).turns.single().state)
        assertFailsWith<ProtocolFailure> { broker.event(AdapterEvent(s.sessionId,1,"answer","Late",q.requestId)) }
    }
}
