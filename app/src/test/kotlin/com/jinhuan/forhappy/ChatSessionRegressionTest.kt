package com.jinhuan.forhappy

import com.jinhuan.forhappy.core.chat.ChatSessionController
import com.jinhuan.forhappy.core.model.ChatMessage
import com.jinhuan.forhappy.core.model.ChatMessagesResponse
import com.jinhuan.forhappy.core.network.scheduler.BackgroundGate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSessionRegressionTest {
    @Test
    fun renderedReadCursorDoesNotJumpToANewerUnrenderedMessage() = runBlocking {
        val priorForeground = BackgroundGate.isForeground.value
        var readTo = 0L
        val controller = ChatSessionController(
            fetchGroupsFn = { emptyList() },
            fetchMessagesFn = { _, _, _, _ -> null },
            sendMessageFn = { _, _, _, _ -> Result.success(null) },
            markReadFn = { _, id -> readTo = id; true },
            toggleReactionFn = { _, _ -> true },
            editMessageFn = { _, _ -> true },
            deleteMessageFn = { true },
        )
        try {
            BackgroundGate.setForeground(true)
            controller.seedCachedWindow(1, listOf(ChatMessage(id = 100), ChatMessage(id = 101)))
            controller.acknowledgeGroupRead(1, explicitUpToId = 100)
            assertEquals(100L, readTo)
        } finally {
            controller.close()
            BackgroundGate.setForeground(priorForeground)
        }
    }

    @Test
    fun backgroundPollingMustNotAcknowledgeUnreadMessages() = runBlocking {
        val readIds = mutableListOf<Long>()
        val controller = ChatSessionController(
            fetchGroupsFn = { emptyList() },
            fetchMessagesFn = { _, _, _, _ ->
                ChatMessagesResponse(
                    items = listOf(ChatMessage(id = 101L, groupId = 1L, body = "new unread", createdAt = 101L))
                )
            },
            sendMessageFn = { _, _, _, _ -> Result.success(null) },
            markReadFn = { _, upTo -> readIds += upTo; true },
            toggleReactionFn = { _, _ -> true },
            editMessageFn = { _, _ -> true },
            deleteMessageFn = { _ -> true },
        )
        // ChatScreen leaves this flag true when MainActivity.onStop backgrounds the app.
        controller.isChatForegroundAtBottom = true
        BackgroundGate.setForeground(false)
        try {
            controller.pollOnce(1L)
            assertTrue("Background polling sent read markers: $readIds", readIds.isEmpty())
        } finally {
            BackgroundGate.setForeground(true)
        }
    }

    @Test
    fun sendAcknowledgementAfterPollingMustKeepConfirmedMessage() = runBlocking {
        withTimeout(5000L) {
            val sendStarted = CompletableDeferred<Unit>()
            val releaseSendResponse = CompletableDeferred<Unit>()
            val confirmed = ChatMessage(
                id = 101L, groupId = 1L, body = "race-message",
                mine = true, createdAt = 101L,
            )
            val controller = ChatSessionController(
                fetchGroupsFn = { emptyList() },
                fetchMessagesFn = { _, after, _, _ ->
                    when {
                        after == 0L -> ChatMessagesResponse(
                            items = listOf(ChatMessage(id = 100L, groupId = 1L, body = "previous", createdAt = 100L))
                        )
                        after == 100L && sendStarted.isCompleted ->
                            ChatMessagesResponse(items = listOf(confirmed))
                        else -> ChatMessagesResponse()
                    }
                },
                sendMessageFn = { _, _, _, _ ->
                    sendStarted.complete(Unit)
                    releaseSendResponse.await()
                    Result.success(confirmed)
                },
                markReadFn = { _, _ -> true },
                toggleReactionFn = { _, _ -> true },
                editMessageFn = { _, _ -> true },
                deleteMessageFn = { _ -> true },
            )
            controller.pollOnce(1L)
            val sending = launch { controller.sendOrEditMessage("race-message") }
            sendStarted.await()
            controller.pollOnce(1L)
            assertEquals(1, controller.uiState.value.messages.count { it.id == 101L })
            releaseSendResponse.complete(Unit)
            sending.join()
            assertEquals(
                "Confirmed message disappeared after POST response; IDs=" +
                    controller.uiState.value.messages.map { it.id },
                1,
                controller.uiState.value.messages.count { it.id == 101L },
            )
        }
    }
}

