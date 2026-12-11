package edu.rit.campus.core

import java.util.UUID
import kotlin.test.*

class ConversationProtocolTest {
    private fun id()=UUID.randomUUID().toString()
    @Test fun oversizedAndMalformedRobotRepliesAreRejected() {
        val turn=ConversationTurn(id(),"Hello","Reply","complete")
        val snapshot=ConversationSnapshot(id(),true,true,"idle","Caption",listOf(turn),1)
        validateConversation(snapshot)
        assertFails { validateConversation(snapshot.copy(turns=List(21) { turn.copy(requestId=id()) })) }
        assertFails { validateConversation(snapshot.copy(turns=listOf(turn,turn))) }
        assertFails { validateConversation(snapshot.copy(turns=listOf(turn.copy(answer="x".repeat(4001))))) }
        assertFails { validateConversation(snapshot.copy(turns=listOf(turn.copy(answer="")))) }
        assertFails { validateConversation(snapshot.copy(robotStatus="moving")) }
        assertFails { validateConversation(snapshot.copy(caption="Hidden\u0000control")) }
        assertFails { validateConversation(snapshot.copy(sessionId="not-a-session")) }
    }
}
