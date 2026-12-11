package edu.rit.campus.core

import java.util.UUID
import kotlin.test.*

class ConversationInboxTest {
    private val id=UUID.randomUUID().toString()
    @Test fun unchangedPollingReusesVisibleContentButStillRejectsOldReplies() {
        val inbox=ConversationInbox(id)
        val first=ConversationSnapshot(id,true,false,"idle",revision=1)
        val visible=inbox.accept(first)
        repeat(100) { assertSame(visible,inbox.accept(first.copy(revision=it+2L))) }
        assertNull(inbox.accept(first.copy(revision=99,caption="Late old caption")))
        val changed=inbox.accept(first.copy(revision=102,caption="New caption"))
        assertNotSame(visible,changed)
        assertEquals("New caption",changed!!.caption)
    }
    @Test fun newVisitorAndDisconnectAreNotMistakenForUnchangedPolls() {
        val inbox=ConversationInbox(id)
        val first=ConversationSnapshot(id,true,true,"speaking","Hello",revision=1)
        inbox.accept(first)
        assertNull(inbox.accept(first.copy(sessionId=UUID.randomUUID().toString(),revision=2)))
        val offline=inbox.accept(first.copy(adapterConnected=false,caption="",robotStatus="disconnected",revision=2))!!
        assertFalse(offline.adapterConnected);assertEquals("",offline.caption)
        assertTrue(inbox.accept(first.copy(revision=3))!!.adapterConnected)
    }
}
