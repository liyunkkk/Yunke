package io.github.mangi.eta.data.mind

import io.github.mangi.eta.data.db.ConversationMessageEntity
import io.github.mangi.eta.data.db.MindPulseWatermarkEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MindPulseCollectorTest {
    private fun message(
        id: String,
        sortIndex: Int,
        type: String = "user",
        content: String = "消息$id",
    ) = ConversationMessageEntity(
        id = id,
        conversationId = "conv-1",
        sortIndex = sortIndex,
        type = type,
        content = content,
    )

    private fun watermark(lastMessageId: String, lastSortIndex: Int) =
        MindPulseWatermarkEntity(
            assistantId = "default",
            conversationId = "conv-1",
            lastMessageId = lastMessageId,
            lastSortIndex = lastSortIndex,
            updatedAt = 0L,
        )

    @Test
    fun firstCollectTakesOnlyTailWindow() {
        val messages = (0 until 40).map { message("m$it", it) }
        val (signals, last) = MindPulseCollector.sliceNewMessages(messages, null)
        assertEquals(MindPulseCollector.MAX_MESSAGES_PER_CONVERSATION, signals.size)
        assertEquals("m39", last?.id)
        assertEquals("消息m12", signals.first().text)
    }

    @Test
    fun sliceAfterWatermarkSkipsProcessedAndNonText() {
        val messages = listOf(
            message("m0", 0),
            message("m1", 1, type = "assistant"),
            message("m2", 2, type = "tool"),
            message("m3", 3, type = "thinking"),
            message("m4", 4),
        )
        val (signals, last) = MindPulseCollector.sliceNewMessages(
            messages,
            watermark("m1", 1),
        )
        assertEquals(listOf("消息m4"), signals.map { it.text })
        assertEquals("m4", last?.id)
    }

    @Test
    fun noNewMessagesReturnsNullWatermark() {
        val messages = listOf(message("m0", 0), message("m1", 1))
        val (signals, last) = MindPulseCollector.sliceNewMessages(
            messages,
            watermark("m1", 1),
        )
        assertTrue(signals.isEmpty())
        assertNull(last)
    }

    @Test
    fun missingWatermarkMessageFallsBackToSortIndex() {
        val messages = listOf(message("m0", 0), message("m5", 5), message("m6", 6))
        val (signals, last) = MindPulseCollector.sliceNewMessages(
            messages,
            watermark("deleted", 4),
        )
        assertEquals(listOf("消息m5", "消息m6"), signals.map { it.text })
        assertEquals("m6", last?.id)
    }

    @Test
    fun longMessageIsTruncated() {
        val messages = listOf(message("m0", 0, content = "x".repeat(2_000)))
        val (signals, _) = MindPulseCollector.sliceNewMessages(messages, null)
        assertEquals(MindPulseCollector.MAX_MESSAGE_CHARS, signals.single().text.length)
    }

    @Test
    fun belongsToAssistantHandlesLegacyBlankId() {
        assertTrue(MindPulseCollector.belongsToAssistant("default", "default"))
        assertTrue(MindPulseCollector.belongsToAssistant("", "default"))
        assertFalse(MindPulseCollector.belongsToAssistant("", "other"))
        assertFalse(MindPulseCollector.belongsToAssistant("other", "default"))
    }

    @Test
    fun clampDropsOldestConversationsFirst() {
        fun conv(id: String, chars: Int) = MindPulseCollector.SignalConversation(
            conversationId = id,
            title = id,
            messages = listOf(
                MindPulseCollector.SignalMessage("user", "x".repeat(chars)),
            ),
        )
        val clamped = MindPulseCollector.clampSignalChars(
            listOf(conv("a", 600), conv("b", 600), conv("c", 600)),
            maxChars = 1_000,
        )
        assertEquals(listOf("c"), clamped.map { it.conversationId })
    }
}
