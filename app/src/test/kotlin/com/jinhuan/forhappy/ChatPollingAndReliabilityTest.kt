package com.jinhuan.forhappy

import com.jinhuan.forhappy.core.chat.ChatSessionController
import com.jinhuan.forhappy.core.model.ChatGroup
import com.jinhuan.forhappy.core.model.ChatMessage
import com.jinhuan.forhappy.core.model.ChatMessagesResponse
import com.jinhuan.forhappy.core.model.ChatReplyPreview
import com.jinhuan.forhappy.core.model.ForHappyJson
import com.jinhuan.forhappy.ui.chat.shouldRestoreFailedDraft
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class ChatPollingAndReliabilityTest {
    @Test
    fun emptyIncrementalPollShortCircuitsWithoutSavingOrReplacingMessageList() =
        runBlocking {
            val savedBatches = mutableListOf<List<ChatMessage>>()
            var pollCall = 0
            val controller =
                ChatSessionController(
                    fetchGroupsFn = { listOf(ChatGroup(id = 1L, name = "大厅", joined = true)) },
                    fetchMessagesFn = { _, afterId, _, _ ->
                        pollCall += 1
                        if (afterId == 0L) {
                            ChatMessagesResponse(
                                items =
                                    listOf(
                                        ChatMessage(id = 10L, groupId = 1L, body = "hello", createdAt = 1000L),
                                        ChatMessage(id = 11L, groupId = 1L, body = "world", createdAt = 1001L),
                                    ),
                                more = false,
                                now = 1005.0,
                            )
                        } else {
                            ChatMessagesResponse(items = emptyList(), changed = emptyList(), more = false, now = 1010.0)
                        }
                    },
                    sendMessageFn = { _, _, _, _ -> Result.success(null) },
                    markReadFn = { _, _ -> true },
                    toggleReactionFn = { _, _ -> false },
                    editMessageFn = { _, _ -> false },
                    deleteMessageFn = { _ -> false },
                    saveChatMessagesFn = { _, msgs -> savedBatches += msgs },
                )

            // Initial poll establishes after = 11L
            controller.pollOnce(1L)
            savedBatches.clear()
            val listBeforeIdle = controller.uiState.value.messages
            assertTrue(controller.uiState.value.isPollingActive)

            // Idle incremental poll (after > 0L, empty items & changed) must short-circuit
            controller.pollOnce(1L)
            assertTrue(savedBatches.isEmpty())
            assertSame(listBeforeIdle, controller.uiState.value.messages)

            // If lastError was set, idle poll clears it while still skipping DB writes and keeping list reference
            controller.recallMessage(10L)
            assertEquals("撤回失败", controller.uiState.value.lastError)
            controller.pollOnce(1L)
            assertNull(controller.uiState.value.lastError)
            assertTrue(controller.uiState.value.isPollingActive)
            assertTrue(savedBatches.isEmpty())
            assertSame(listBeforeIdle, controller.uiState.value.messages)
        }

    @Test
    fun mergeServerDeltaReturnsOriginalListReferenceOnEmptyDelta() {
        val controller =
            ChatSessionController(
                fetchGroupsFn = { emptyList() },
                fetchMessagesFn = { _, _, _, _ -> ChatMessagesResponse() },
                sendMessageFn = { _, _, _, _ -> Result.success(null) },
                markReadFn = { _, _ -> true },
                toggleReactionFn = { _, _ -> true },
                editMessageFn = { _, _ -> true },
                deleteMessageFn = { _ -> true },
            )
        val current =
            listOf(
                ChatMessage(id = 1L, groupId = 1L, body = "a", createdAt = 1L),
                ChatMessage(id = 2L, groupId = 1L, body = "b", createdAt = 2L),
            )
        val merged = controller.mergeServerDelta(current, emptyList(), emptyList(), isLiveIncremental = true)
        assertSame(current, merged)
    }

    @Test
    fun nonEmptyIncrementalPollSavesOnlyDirtyRowsAndMatchesReloadedCache() =
        runBlocking {
            // In-memory JSON store mirroring ForHappyDatabase chat_messages persistence
            val persistedJsonByKey = LinkedHashMap<String, String>()
            val savedBatches = mutableListOf<List<ChatMessage>>()

            val initial200 =
                (1L..200L).map { id ->
                    when (id) {
                        50L -> ChatMessage(id = 50L, groupId = 1L, body = "parent-50", replyCount = 0, createdAt = 50L)
                        80L -> ChatMessage(id = 80L, groupId = 1L, body = "target-80-original", createdAt = 80L)
                        120L ->
                            ChatMessage(
                                id = 120L,
                                groupId = 1L,
                                body = "reply-to-80",
                                replyTo = ChatReplyPreview(id = 80L, body = "target-80-original", text = "target-80-original"),
                                createdAt = 120L,
                            )
                        else -> ChatMessage(id = id, groupId = 1L, body = "msg-$id", createdAt = id)
                    }
                }
            for (m in initial200) {
                persistedJsonByKey["srv:${m.id}"] = ForHappyJson.encodeToString(m)
            }

            val newReply =
                ChatMessage(
                    id = 201L,
                    groupId = 1L,
                    body = "new-reply-to-50",
                    replyTo = ChatReplyPreview(id = 50L, body = "parent-50", text = "parent-50"),
                    createdAt = 201L,
                )
            val edited80 =
                ChatMessage(
                    id = 80L,
                    groupId = 1L,
                    body = "target-80-edited",
                    edited = true,
                    createdAt = 80L,
                )

            val controller =
                ChatSessionController(
                    fetchGroupsFn = { listOf(ChatGroup(id = 1L, name = "大厅", joined = true)) },
                    fetchMessagesFn = { _, afterId, _, _ ->
                        when (afterId) {
                            0L -> ChatMessagesResponse(items = initial200, more = false, now = 1000.0)
                            200L ->
                                ChatMessagesResponse(
                                    items = listOf(newReply),
                                    changed = listOf(edited80),
                                    more = false,
                                    now = 1005.0,
                                )
                            else -> ChatMessagesResponse(now = 1010.0)
                        }
                    },
                    sendMessageFn = { _, _, _, _ -> Result.success(null) },
                    markReadFn = { _, _ -> true },
                    toggleReactionFn = { _, _ -> true },
                    editMessageFn = { _, _ -> true },
                    deleteMessageFn = { _ -> true },
                    saveChatMessagesFn = { _, msgs ->
                        savedBatches += msgs
                        for (m in msgs) {
                            persistedJsonByKey["srv:${m.id}"] = ForHappyJson.encodeToString(m)
                        }
                    },
                    replaceGroupServerMessagesFn = { _, msgs ->
                        persistedJsonByKey.clear()
                        for (m in msgs) {
                            persistedJsonByKey["srv:${m.id}"] = ForHappyJson.encodeToString(m)
                        }
                    },
                )

            // Initial load
            controller.pollOnce(1L)
            savedBatches.clear()

            // Incremental poll with 1 new reply (to 50) and 1 edited message (80, referenced by 120)
            controller.pollOnce(1L)

            assertEquals(1, savedBatches.size)
            val dirtyIds = savedBatches.single().map { it.id }.toSet()
            assertEquals(setOf(201L, 50L, 80L, 120L), dirtyIds)

            // Reload from persisted JSON store and verify cache fidelity matches in-memory state
            val reloadedById =
                persistedJsonByKey.values
                    .map { ForHappyJson.decodeFromString<ChatMessage>(it) }
                    .associateBy { it.id }
            val inMemoryById =
                controller.uiState.value.messages
                    .associateBy { it.id }

            assertEquals(201, reloadedById.size)
            assertEquals(inMemoryById[201L], reloadedById[201L])
            assertEquals(1, reloadedById[50L]?.replyCount)
            assertEquals(inMemoryById[50L]?.replyCount, reloadedById[50L]?.replyCount)
            assertEquals("target-80-edited", reloadedById[80L]?.body)
            assertEquals("target-80-edited", reloadedById[120L]?.replyTo?.body)
        }

    @Test
    fun startPollingRunsRefreshGroupsOnSingleModulo6Schedule() =
        runBlocking {
            val refreshCount = AtomicInteger(0)
            val pollCount = AtomicInteger(0)
            val done = CompletableDeferred<Unit>()
            val testScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

            lateinit var controller: ChatSessionController
            controller =
                ChatSessionController(
                    fetchGroupsFn = {
                        refreshCount.incrementAndGet()
                        listOf(ChatGroup(id = 1L, name = "大厅", joined = true))
                    },
                    fetchMessagesFn = { _, afterId, _, _ ->
                        if (afterId == 0L) {
                            ChatMessagesResponse(
                                items = listOf(ChatMessage(id = 1L, groupId = 1L, body = "init", createdAt = 1L)),
                                now = 1000.0,
                            )
                        } else {
                            ChatMessagesResponse(now = 1003.0)
                        }
                    },
                    sendMessageFn = { _, _, _, _ -> Result.success(null) },
                    markReadFn = { _, _ -> true },
                    toggleReactionFn = { _, _ -> true },
                    editMessageFn = { _, _ -> true },
                    deleteMessageFn = { _ -> true },
                    pollDelayFn = {
                        if (pollCount.incrementAndGet() >= 30) {
                            done.complete(Unit)
                            controller.stopPolling()
                        }
                    },
                    scope = testScope,
                )

            controller.startPolling()
            withTimeout(3_000L) { done.await() }
            controller.stopPolling()
            testScope.cancel()

            // 1 initial refreshGroups() in startPolling + 5 periodic calls at cycles 6, 12, 18, 24, 30
            assertEquals(30, pollCount.get())
            assertEquals(6, refreshCount.get())
        }

    @Test
    fun fourHundredMessageWindowMeasuresZeroIdleWritesAndDeltaOnlySaves() =
        runBlocking {
            val saveCalls = AtomicInteger(0)
            val rowsSaved = AtomicInteger(0)
            var nextId = 400L
            val initial400 =
                (1L..400L).map { id ->
                    ChatMessage(id = id, groupId = 1L, body = "msg-$id", createdAt = id)
                }
            var emitNewMessage = false
            val controller =
                ChatSessionController(
                    fetchGroupsFn = { listOf(ChatGroup(id = 1L, name = "大厅", joined = true)) },
                    fetchMessagesFn = { _, afterId, _, _ ->
                        when {
                            afterId == 0L -> ChatMessagesResponse(items = initial400, more = false, now = 2000.0)
                            emitNewMessage -> {
                                nextId += 1L
                                ChatMessagesResponse(
                                    items = listOf(ChatMessage(id = nextId, groupId = 1L, body = "new-$nextId", createdAt = nextId)),
                                    more = false,
                                    now = 2000.0 + nextId,
                                )
                            }
                            else -> ChatMessagesResponse(items = emptyList(), changed = emptyList(), more = false, now = 2500.0)
                        }
                    },
                    sendMessageFn = { _, _, _, _ -> Result.success(null) },
                    markReadFn = { _, _ -> true },
                    toggleReactionFn = { _, _ -> true },
                    editMessageFn = { _, _ -> true },
                    deleteMessageFn = { _ -> true },
                    saveChatMessagesFn = { _, msgs ->
                        saveCalls.incrementAndGet()
                        rowsSaved.addAndGet(msgs.size)
                    },
                )

            controller.pollOnce(1L)
            saveCalls.set(0)
            rowsSaved.set(0)

            val startNs = System.nanoTime()
            emitNewMessage = false
            repeat(20) { controller.pollOnce(1L) }
            assertEquals(0, saveCalls.get())
            assertEquals(0, rowsSaved.get())

            emitNewMessage = true
            repeat(5) { controller.pollOnce(1L) }
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

            assertEquals(5, saveCalls.get())
            assertEquals(5, rowsSaved.get())
            assertTrue("Expected 25 polls over 400 messages to be fast, took ${elapsedMs}ms", elapsedMs < 3_000L)
        }

    @Test
    fun actionFailuresSurfaceLastErrorAndClearErrorResetsIt() =
        runBlocking {
            val controller =
                ChatSessionController(
                    fetchGroupsFn = { listOf(ChatGroup(id = 1L, name = "大厅", joined = true)) },
                    fetchMessagesFn = { _, _, _, _ -> ChatMessagesResponse() },
                    sendMessageFn = { _, _, _, _ -> Result.failure(IllegalStateException("网络超时")) },
                    markReadFn = { _, _ -> true },
                    toggleReactionFn = { _, _ -> false },
                    editMessageFn = { _, _ -> false },
                    deleteMessageFn = { _ -> false },
                    postBoostFn = { _, _ -> Result.failure(IllegalStateException("回应受限")) },
                )

            // Reaction failure
            controller.toggleReaction(10L, "👍")
            assertEquals("回应失败", controller.uiState.value.lastError)
            controller.clearError()
            assertNull(controller.uiState.value.lastError)

            // Recall failure
            controller.recallMessage(10L)
            assertEquals("撤回失败", controller.uiState.value.lastError)
            controller.clearError()
            assertNull(controller.uiState.value.lastError)

            // Boost failure
            val boostRes = controller.sendBoost(10L, "好活")
            assertTrue(boostRes.isFailure)
            assertEquals("回应受限", controller.uiState.value.lastError)
            controller.clearError()
            assertNull(controller.uiState.value.lastError)

            // Edit failure preserves editTarget and sets lastError
            val editMsg = ChatMessage(id = 20L, groupId = 1L, body = "before", createdAt = 100L)
            controller.setEditTarget(editMsg)
            controller.sendOrEditMessage("after")
            assertEquals("编辑失败", controller.uiState.value.lastError)
            assertEquals(
                20L,
                controller.uiState.value.editTarget
                    ?.id,
            )
            controller.clearError()
            controller.setEditTarget(null)

            // Send failure sets lastError
            controller.sendOrEditMessage("hello")
            assertEquals("网络超时", controller.uiState.value.lastError)
        }

    @Test
    fun concurrentSetActiveGroupIgnoresStaleSlowDbLoad() =
        runBlocking {
            val group1LoadStarted = CompletableDeferred<Unit>()
            val releaseGroup1Load = CompletableDeferred<Unit>()
            val group1Cached = listOf(ChatMessage(id = 10L, groupId = 1L, body = "g1-stale", createdAt = 10L))
            val group2Cached = listOf(ChatMessage(id = 200L, groupId = 2L, body = "g2-fresh", createdAt = 200L))

            val controller =
                ChatSessionController(
                    fetchGroupsFn = {
                        listOf(
                            ChatGroup(id = 1L, name = "g1", joined = true),
                            ChatGroup(id = 2L, name = "g2", joined = true),
                        )
                    },
                    fetchMessagesFn = { gid, afterId, _, _ ->
                        if (gid == 2L && afterId == 0L) {
                            ChatMessagesResponse(items = group2Cached, more = false)
                        } else {
                            ChatMessagesResponse()
                        }
                    },
                    sendMessageFn = { _, _, _, _ -> Result.success(null) },
                    markReadFn = { _, _ -> true },
                    toggleReactionFn = { _, _ -> true },
                    editMessageFn = { _, _ -> true },
                    deleteMessageFn = { _ -> true },
                    loadChatMessagesFn = { gid ->
                        if (gid == 1L) {
                            group1LoadStarted.complete(Unit)
                            // Simulate non-cancellable slow SQLite load finishing after a newer switch
                            try {
                                releaseGroup1Load.await()
                            } catch (_: Throwable) {
                                // Even if cancelled, simulate returning late result
                            }
                            group1Cached
                        } else {
                            group2Cached
                        }
                    },
                )

            // Pre-seed group 2 in memory so switching to group 2 is instant
            controller.seedCachedWindow(2L, group2Cached, hasMore = false)

            // Start switching to group 1 (slow DB load)
            controller.setActiveGroup(1L)
            withTimeout(1_500L) { group1LoadStarted.await() }

            // Rapidly switch to group 2 before group 1 finishes loading
            controller.setActiveGroup(2L)
            withTimeout(1_500L) {
                while (controller.uiState.value.activeGroupId != 2L) delay(10L)
            }

            // Release group 1's slow DB load and verify it never overwrites group 2
            releaseGroup1Load.complete(Unit)
            delay(100L)

            assertEquals(2L, controller.uiState.value.activeGroupId)
            assertEquals(
                listOf(200L),
                controller.uiState.value.messages
                    .map { it.id },
            )
        }

    @Test
    fun refreshGroupsFallbackSyncsMessagesAndHasMoreOlder() =
        runBlocking {
            var activeGroups =
                listOf(
                    ChatGroup(id = 1L, name = "g1", joined = true),
                    ChatGroup(id = 2L, name = "g2", joined = true),
                )
            val g1Msgs = listOf(ChatMessage(id = 11L, groupId = 1L, body = "g1-msg", createdAt = 11L))
            val g2Msgs = listOf(ChatMessage(id = 22L, groupId = 2L, body = "g2-msg", createdAt = 22L))

            val controller =
                ChatSessionController(
                    fetchGroupsFn = { activeGroups },
                    fetchMessagesFn = { gid, afterId, _, _ ->
                        if (gid == 1L && afterId == 0L) {
                            ChatMessagesResponse(items = g1Msgs, more = false)
                        } else if (gid == 2L && afterId == 0L) {
                            ChatMessagesResponse(items = g2Msgs, more = true)
                        } else {
                            ChatMessagesResponse()
                        }
                    },
                    sendMessageFn = { _, _, _, _ -> Result.success(null) },
                    markReadFn = { _, _ -> true },
                    toggleReactionFn = { _, _ -> true },
                    editMessageFn = { _, _ -> true },
                    deleteMessageFn = { _ -> true },
                )

            controller.refreshGroups()
            controller.pollOnce(1L)
            assertEquals(1L, controller.uiState.value.activeGroupId)
            assertEquals(
                listOf(11L),
                controller.uiState.value.messages
                    .map { it.id },
            )
            assertFalse(controller.uiState.value.hasMoreOlder)

            // Group 1 is no longer joined -> refreshGroups falls back to group 2 and syncs messages + hasMoreOlder
            activeGroups =
                listOf(
                    ChatGroup(id = 1L, name = "g1", joined = false),
                    ChatGroup(id = 2L, name = "g2", joined = true),
                )
            controller.refreshGroups()

            assertEquals(2L, controller.uiState.value.activeGroupId)
            assertEquals(
                listOf(22L),
                controller.uiState.value.messages
                    .map { it.id },
            )
            assertTrue(controller.uiState.value.hasMoreOlder)
        }

    @Test
    fun historicalJumpPreservesFailedInflightMessagesOnReturnToLiveBottom() =
        runBlocking {
            var pollStep = 0
            val controller =
                ChatSessionController(
                    fetchGroupsFn = { listOf(ChatGroup(id = 1L, name = "g1", joined = true)) },
                    fetchMessagesFn = { _, afterId, _, _ ->
                        pollStep += 1
                        when {
                            afterId == 0L ->
                                ChatMessagesResponse(
                                    items =
                                        listOf(
                                            ChatMessage(id = 100L, groupId = 1L, body = "live-100", createdAt = 100L),
                                            ChatMessage(id = 101L, groupId = 1L, body = "live-101", createdAt = 101L),
                                        ),
                                    more = true,
                                    now = 1000.0,
                                )
                            afterId == 101L ->
                                ChatMessagesResponse(
                                    items =
                                        listOf(
                                            ChatMessage(id = 102L, groupId = 1L, body = "peer-102", createdAt = 102L),
                                        ),
                                    more = false,
                                    now = 1005.0,
                                )
                            else -> ChatMessagesResponse(now = 1010.0)
                        }
                    },
                    sendMessageFn = { _, _, _, _ -> Result.failure(IllegalStateException("offline")) },
                    markReadFn = { _, _ -> true },
                    toggleReactionFn = { _, _ -> true },
                    editMessageFn = { _, _ -> true },
                    deleteMessageFn = { _ -> true },
                )

            controller.pollOnce(1L)
            assertEquals(
                listOf(100L, 101L),
                controller.uiState.value.messages
                    .map { it.id },
            )

            // Jump to historical window around message 10
            val jumped =
                controller.jumpToMessageAround(1L, 10L) { _, _ ->
                    ChatMessagesResponse(
                        items =
                            listOf(
                                ChatMessage(id = 9L, groupId = 1L, body = "hist-9", createdAt = 9L),
                                ChatMessage(id = 10L, groupId = 1L, body = "hist-10", createdAt = 10L),
                            ),
                        more = true,
                        now = 1002.0,
                    )
                }
            assertTrue(jumped)
            assertTrue(controller.uiState.value.aroundJumpActiveByGroup[1L] == true)

            // Send a message while viewing history -> fails and stays local (id == 0L, deliveryState == "failed")
            controller.sendOrEditMessage("unsent-during-jump")
            assertTrue(
                controller.uiState.value.messages
                    .any { it.id <= 0L && it.body == "unsent-during-jump" && it.deliveryState == "failed" },
            )

            // Background poll delivers peer message 102 into savedLiveTail
            controller.pollOnce(1L)
            assertEquals(1, controller.uiState.value.newMessagesSinceLeaveByGroup[1L])

            // Return to live bottom must keep both peer-102 and the failed local message
            controller.returnToLiveBottom(1L)
            val restored = controller.uiState.value.messages
            assertEquals(listOf(100L, 101L, 102L), restored.filter { it.id > 0L }.map { it.id })
            val localMsg = restored.firstOrNull { it.id <= 0L }
            assertEquals("unsent-during-jump", localMsg?.body)
            assertEquals("failed", localMsg?.deliveryState)
        }

    @Test
    fun shouldRestoreFailedDraftRespectsUserTypingAndContext() {
        assertTrue(shouldRestoreFailedDraft(currentDraft = "", sameContext = true))
        assertFalse(shouldRestoreFailedDraft(currentDraft = "user started typing", sameContext = true))
        assertFalse(shouldRestoreFailedDraft(currentDraft = "", sameContext = false))
    }
}
