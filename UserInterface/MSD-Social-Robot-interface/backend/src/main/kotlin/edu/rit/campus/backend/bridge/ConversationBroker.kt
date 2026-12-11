package edu.rit.campus.backend.bridge

import edu.rit.campus.core.*

class ProtocolFailure(val status:Int,val code:String):RuntimeException(code)

/** One robot/tablet visitor at a time. Text is memory-only; reset/expiry removes it, never logs it. */
class ConversationBroker(private val now:()->Long={System.nanoTime()/1_000_000}) {
    private var session:String?=null
    private var visitorSeen=0L
    private var adapterSeen:Long?=null
    private var testMode=false
    private var status="idle"
    private var caption=""
    private var sequence=0L
    private var revision=0L
    private var pendingSince=0L
    private val turns=mutableListOf<ConversationTurn>()
    // Only UUIDs are retained, never visitor text. Bound both retry protection and memory use.
    private val retiredSessions=linkedMapOf<String,Long>()
    @Synchronized fun connected():Boolean=adapterSeen?.let { now()-it<10_000 } ?: false
    @Synchronized fun expire() {
        val time=now()
        retiredSessions.entries.removeIf { time-it.value>=180_000 }
        if(session!=null && time-visitorSeen>=180_000) clear()
        val adapterConnected=connected()
        // A finished turn can still have a caption. Erase it before a heartbeat reconnects,
        // rather than only hiding it in disconnected snapshots and showing it again later.
        if(!adapterConnected) { caption="";status="idle" }
        if(turns.lastOrNull()?.state in setOf("queued","thinking") && (!adapterConnected || time-pendingSince>=90_000)) {
            turns[turns.lastIndex]=turns.last().copy(state="error",answer="The robot did not finish this response. Please try again.")
            status="idle";caption=""
        }
    }
    private fun retire(id:String) {
        retiredSessions.remove(id)
        retiredSessions[id]=now()
        while(retiredSessions.size>256)retiredSessions.remove(retiredSessions.keys.first())
    }
    private fun clear() { session?.let(::retire);session=null;turns.clear();caption="";status="idle";sequence=0;revision=0 }
    @Synchronized fun agxConnected():Boolean=connected() && !testMode
    private fun requireSession(id:String) {
        requireId(id);expire()
        if(session!=id)throw ProtocolFailure(409,"session_expired")
        visitorSeen=now()
    }
    private fun requireId(id:String) { if(!validProtocolId(id))throw ProtocolFailure(400,"invalid_id") }
    private fun snapshot()=ConversationSnapshot(session!!,connected(),testMode,
        if(connected())status else "disconnected",if(connected())caption else "",turns.toList(),++revision)
    @Synchronized fun open(value:VisitorSession):ConversationSnapshot {
        requireId(value.sessionId);expire()
        if(value.sessionId in retiredSessions)throw ProtocolFailure(409,"session_expired")
        if(session!=value.sessionId) { clear();session=value.sessionId }
        visitorSeen=now();return snapshot()
    }
    @Synchronized fun poll(value:VisitorSession):ConversationSnapshot { requireSession(value.sessionId);return snapshot() }
    @Synchronized fun reset(value:VisitorSession):BridgeAck {
        requireId(value.sessionId);expire()
        if(session==value.sessionId)clear() // Delayed cleanup must never erase a newer visitor.
        else retire(value.sessionId) // A reset can arrive before an earlier open request.
        return BridgeAck()
    }
    @Synchronized fun ask(value:TypedQuestion):ConversationSnapshot {
        requireSession(value.sessionId);requireId(value.requestId)
        if(!validRobotText(value.text,500))throw ProtocolFailure(400,"invalid_question")
        turns.firstOrNull { it.requestId==value.requestId }?.let {
            if(it.question!=value.text)throw ProtocolFailure(409,"request_id_reused")
            return snapshot()
        }
        if(!connected())throw ProtocolFailure(503,"adapter_disconnected")
        if(turns.any { it.state in setOf("queued","thinking") })throw ProtocolFailure(409,"question_pending")
        if(turns.size>=20)throw ProtocolFailure(409,"session_full")
        turns.add(ConversationTurn(value.requestId,value.text));pendingSince=now();status="thinking";caption=""
        return snapshot()
    }
    @Synchronized fun work(value:AdapterHeartbeat):AdapterWork {
        expire()
        if(adapterSeen!=null && testMode!=value.testMode && session!=null)clear()
        adapterSeen=now();testMode=value.testMode
        val id=session ?: return AdapterWork()
        val pending=turns.lastOrNull()?.takeIf { it.state in setOf("queued","thinking") }
        if(pending!=null && pending.state=="queued")turns[turns.lastIndex]=pending.copy(state="thinking")
        // Redeliver until complete. Adapter MUST deduplicate requestId; do not run the model twice.
        return AdapterWork(id,pending?.let { TypedQuestion(id,it.requestId,it.question) },lastSequence=sequence)
    }
    @Synchronized fun event(value:AdapterEvent):BridgeAck {
        expire();requireId(value.sessionId)
        if(value.sessionId!=session)throw ProtocolFailure(409,"session_expired")
        if(!connected())throw ProtocolFailure(409,"adapter_disconnected")
        if(value.sequence<=0 || value.kind !in setOf("status","caption","answer","error") || !validRobotText(value.text,if(value.kind=="status")32 else 4000))throw ProtocolFailure(400,"invalid_event")
        if(value.kind=="status" && value.text !in setOf("idle","listening","thinking","speaking"))throw ProtocolFailure(400,"invalid_status")
        if(value.sequence<=sequence)return BridgeAck(false)
        if(value.requestId!=null) {
            if(!validProtocolId(value.requestId!!))throw ProtocolFailure(400,"invalid_id")
            if(turns.lastOrNull()?.let { it.requestId==value.requestId && it.state in setOf("queued","thinking") }!=true)throw ProtocolFailure(409,"request_finished")
        }
        if(value.kind in setOf("answer","error")) {
            if(value.requestId==null)throw ProtocolFailure(400,"missing_request")
            turns[turns.lastIndex]=turns.last().copy(answer=value.text,state=if(value.kind=="answer")"complete" else "error")
            status="idle"
            if(value.kind=="error")caption=""
        } else if(value.kind=="status")status=value.text else caption=value.text
        sequence=value.sequence
        return BridgeAck()
    }
}
