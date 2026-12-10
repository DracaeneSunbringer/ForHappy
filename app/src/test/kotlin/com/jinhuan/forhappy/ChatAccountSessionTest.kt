package com.jinhuan.forhappy

import com.jinhuan.forhappy.core.chat.ChatSessionController
import com.jinhuan.forhappy.core.db.ForHappyDatabase
import com.jinhuan.forhappy.core.model.ChatMessage
import com.jinhuan.forhappy.core.model.ChatMessagesResponse
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class ChatAccountSessionTest {
    @Test fun accountDatabasesNeverShareGuestOrLegacyCache() {
        assertNotEquals(ForHappyDatabase.chatDatabaseName(1), ForHappyDatabase.chatDatabaseName(2))
        assertNotEquals(ForHappyDatabase.chatDatabaseName(1), ForHappyDatabase.chatDatabaseName(null))
        assertNotEquals("forhappy.db", ForHappyDatabase.chatDatabaseName(null))
    }

    @Test fun leavingAccountCancelsExternalPollingAndClearsVisibleState() = runBlocking {
        withTimeout(5000) {
            val started = CompletableDeferred<Unit>()
            val response = CompletableDeferred<ChatMessagesResponse>()
            val c = ChatSessionController(
                fetchGroupsFn = { emptyList() },
                fetchMessagesFn = { _, _, _, _ -> started.complete(Unit); response.await() },
                sendMessageFn = { _, _, _, _ -> Result.success(null) },
                markReadFn = { _, _ -> true }, toggleReactionFn = { _, _ -> true },
                editMessageFn = { _, _ -> true }, deleteMessageFn = { true },
            )
            c.seedCachedWindow(1, listOf(ChatMessage(id = 10, body = "account A")))
            val polling = launch { c.pollOnce(1) }
            started.await()
            c.close()
            response.complete(ChatMessagesResponse(items = listOf(ChatMessage(id = 11, body = "late A"))))
            polling.join()
            assertTrue(polling.isCancelled)
            assertTrue(c.uiState.value.messages.isEmpty())
            assertTrue(c.uiState.value.draftsByGroup.isEmpty())
        }
    }
}
