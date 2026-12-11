package edu.rit.campus.core

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable data class VisitorSession(val sessionId:String)
@Serializable data class TypedQuestion(val sessionId:String,val requestId:String,val text:String)
@Serializable data class ConversationTurn(val requestId:String,val question:String,val answer:String="",val state:String="queued")
@Serializable data class ConversationSnapshot(
    val sessionId:String, val adapterConnected:Boolean=false,val testMode:Boolean=false,
    val robotStatus:String="disconnected",val caption:String="",val turns:List<ConversationTurn> = emptyList(),val revision:Long=0,
)
@Serializable data class AdapterHeartbeat(val testMode:Boolean=false)
@Serializable data class AdapterWork(val sessionId:String?=null,val question:TypedQuestion?=null,val lastSequence:Long=0)
@Serializable data class AdapterEvent(val sessionId:String,val sequence:Long,val kind:String,val text:String,val requestId:String?=null)
@Serializable data class BridgeAck(val accepted:Boolean=true)
fun validProtocolId(id:String):Boolean=runCatching { UUID.fromString(id).toString()==id }.getOrDefault(false)
fun validRobotText(text:String,limit:Int):Boolean=text.isNotBlank() && text.length<=limit && text.none { it.isISOControl() && it !in "\n\t" }

fun validateConversation(value:ConversationSnapshot) {
    require(validProtocolId(value.sessionId) && value.revision>=0)
    require(value.robotStatus in setOf("disconnected","idle","listening","thinking","speaking"))
    require(value.caption.isEmpty() || validRobotText(value.caption,4000))
    require(value.turns.size<=20 && value.turns.map { it.requestId }.distinct().size==value.turns.size)
    value.turns.forEach {
        require(validProtocolId(it.requestId) && validRobotText(it.question,500))
        require(it.state in setOf("queued","thinking","complete","error"))
        require(it.answer.isEmpty() || validRobotText(it.answer,4000))
        if(it.state in setOf("complete","error"))require(it.answer.isNotBlank())
    }
}
