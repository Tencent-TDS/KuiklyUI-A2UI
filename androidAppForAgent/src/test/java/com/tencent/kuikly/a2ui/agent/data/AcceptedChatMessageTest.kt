package com.tencent.kuikly.a2ui.agent.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AcceptedChatMessageTest {
    private val accepted = AcceptedChatMessage("session", "run", "给个折线图示例")
    private fun message(runId: String = "run", role: String = "user") =
        ChatMessage("message-$runId-$role", 1, role, "completed", runId,
            listOf(MessagePart(text = accepted.text)), "")

    @Test fun httpBeforeEventKeepsPlaceholderUntilUserMessageArrives() {
        assertEquals(accepted.text, accepted.pendingText("session", emptyList()))
        assertEquals(accepted.text, accepted.pendingText("session", listOf(message(role = "assistant"))))
        assertNull(accepted.pendingText("session", listOf(message())))
    }

    @Test fun eventBeforeHttpDoesNotDisplayDuplicatePlaceholder() {
        assertNull(accepted.pendingText("session", listOf(message())))
    }

    @Test fun sameTextFromAnotherRunCannotReplacePlaceholder() {
        assertEquals(accepted.text, accepted.pendingText("session", listOf(message(runId = "older-run"))))
    }

    @Test fun anotherSessionCannotDisplayAcceptedPlaceholder() {
        assertNull(accepted.pendingText("other-session", emptyList()))
    }

    @Test fun updatedOrRestoredMessageStillReplacesPlaceholder() {
        assertNull(accepted.pendingText("session", listOf(message().copy(
            parts = listOf(MessagePart(text = "服务端规范化后的文本"))))))
        assertNull(accepted.pendingText("session", listOf(message(), message())))
    }
}
