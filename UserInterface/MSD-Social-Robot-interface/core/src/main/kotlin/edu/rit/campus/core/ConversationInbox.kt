package edu.rit.campus.core

/** Keep transport ordering separate from visible content. Unchanged polls reuse the same UI object. */
class ConversationInbox(private val sessionId:String) {
    private var highestRevision=-1L
    private var visible:ConversationSnapshot?=null

    fun accept(snapshot:ConversationSnapshot):ConversationSnapshot? {
        if(snapshot.sessionId!=sessionId || snapshot.revision<highestRevision)return null
        highestRevision=snapshot.revision
        val content=snapshot.copy(revision=0)
        if(content!=visible)visible=content
        return visible
    }
}
