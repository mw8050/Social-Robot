package edu.rit.campus.backend.bridge

import edu.rit.campus.core.*
import kotlinx.coroutines.*
import java.nio.file.Files
import java.nio.file.Path

/** Explicit simulator. Does not run an LLM or claim to be the AGX software. */
fun main(args:Array<String>)=runBlocking {
    require(args.size==2 && args[0]=="--directory") { "Use --directory PRIVATE_IDENTITY_DIRECTORY" }
    val dir=Path.of(args[1])
    val settings=offlineJson.decodeFromString<BridgeSettings>(Files.readString(dir.resolve("server.json")))
    val tablet=offlineJson.decodeFromString<RobotPairing>(Files.readString(dir.resolve("tablet-connection.json")))
    println("TEST ADAPTER: scripted connection check only; no AGX model or microphone.")
    RobotConnection(tablet.copy(accessToken=settings.adapterToken)).use { robot ->
        val adapter=ScriptedTestAdapter({ robot.adapterWork(AdapterHeartbeat(testMode=true)) },robot::adapterEvent)
        while(isActive) {
            try {
                adapter.tick()
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) { /* Never print visitor text, tokens, or exception request bodies. Retry heartbeat. */ }
            delay(750)
        }
    }
}

/** One scripted iteration, injectable so restart/retry behavior can be checked without a network. */
internal class ScriptedTestAdapter(
    private val work:suspend ()->AdapterWork,
    private val event:suspend (AdapterEvent)->BridgeAck,
    private val pause:suspend ()->Unit={ delay(800) },
) {
    private var session:String?=null
    private var sequence=0L
    private var lastRequest:String?=null
    suspend fun tick() {
        val next=work()
        val changed=session!=next.sessionId
        if(changed) { session=next.sessionId;sequence=next.lastSequence;lastRequest=null }
        else sequence=maxOf(sequence,next.lastSequence)
        if(changed)session?.let { send(it,"caption","Test connection is working. The real robot’s words will appear here.") }
        val q=next.question
        if(q!=null && q.requestId!=lastRequest) {
            send(q.sessionId,"status","thinking",q.requestId)
            pause()
            send(q.sessionId,"caption","Test response: your typed question reached the robot connection.",q.requestId)
            send(q.sessionId,"answer","Test response: your question arrived successfully. This is a connection test, not an answer from the AGX assistant.",q.requestId)
            lastRequest=q.requestId
        }
    }
    private suspend fun send(id:String,kind:String,text:String,requestId:String?=null) {
        check(sequence<Long.MAX_VALUE) { "Adapter sequence exhausted; start a new visitor session." }
        check(event(AdapterEvent(id,++sequence,kind,text,requestId)).accepted) { "Adapter event was not accepted; retry after the next heartbeat." }
    }
}
