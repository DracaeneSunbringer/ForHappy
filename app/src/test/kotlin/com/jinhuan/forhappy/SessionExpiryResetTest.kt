package com.jinhuan.forhappy

import com.jinhuan.forhappy.core.chat.ChatSessionController
import com.jinhuan.forhappy.core.model.ChatGroup
import com.jinhuan.forhappy.core.model.ChatMessage
import com.jinhuan.forhappy.core.model.ChatMessagesResponse
import com.jinhuan.forhappy.core.model.ChatScrollPolicy
import com.jinhuan.forhappy.core.model.DmThread
import com.jinhuan.forhappy.core.network.api.SessionExpiredEvent
import com.jinhuan.forhappy.core.network.api.SessionExpiryBus
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionExpiryResetTest {
    @Test
    fun sessionExpiryBus_emitsSingleDebouncedEventForAuthenticated401() =
        runBlocking {
            var fakeNow = 10_000L
            val bus = SessionExpiryBus(cooldownMs = 3_000L, clockMs = { fakeNow })

            val collected = async(start = CoroutineStart.UNDISPATCHED) { bus.events.first() }
            assertTrue(bus.onHttpResponse("https://52dmeme.com/api/chat/groups/1/messages", 401))
            val event: SessionExpiredEvent = collected.await()
            assertEquals("/api/chat/groups/1/messages", event.path)
            assertEquals(10_000L, event.timestampMs)

            // Concurrent 401 within cooldown window is suppressed
            fakeNow = 11_500L
            assertFalse(bus.onHttpResponse("https://52dmeme.com/api/notifs", 401))
            assertFalse(bus.onHttpResponse("https://cc.52dmeme.com/api/memes/1/react", 401))

            // After cooldown expires, a new 401 emits again
            fakeNow = 13_001L
            val collected2 = async(start = CoroutineStart.UNDISPATCHED) { bus.events.first() }
            assertTrue(bus.onHttpResponse("https://52dmeme.com/api/memes", 401))
            assertEquals("/api/memes", collected2.await().path)
        }

    @Test
    fun sessionExpiryBus_excludesAuthGuestProbesNon401AndOtherHosts() {
        val bus = SessionExpiryBus(cooldownMs = 3_000L, clockMs = { 10_000L })

        // Non-401 status codes never emit
        assertFalse(bus.onHttpResponse("https://52dmeme.com/api/notifs", 200))
        assertFalse(bus.onHttpResponse("https://52dmeme.com/api/notifs", 403))
        assertFalse(bus.onHttpResponse("https://52dmeme.com/api/notifs", 500))

        // Non-52dmeme hosts never emit
        assertFalse(bus.onHttpResponse("https://api.github.com/repos/DracaeneSunbringer/ForHappy/releases/latest", 401))
        assertFalse(bus.onHttpResponse("https://example.com/api/notifs", 401))

        // Excluded auth / guest probe endpoints never emit
        assertFalse(bus.onHttpResponse("https://52dmeme.com/api/auth/password-login", 401))
        assertFalse(bus.onHttpResponse("https://52dmeme.com/api/auth/logout", 401))
        assertFalse(bus.onHttpResponse("https://52dmeme.com/api/auth/config", 401))
        assertFalse(bus.onHttpResponse("https://52dmeme.com/api/me", 401))
        assertFalse(bus.onHttpResponse("https://52dmeme.com/api/site-visit", 401))
        assertFalse(bus.onHttpResponse("https://52dmeme.com/api/notices", 401))
    }

    @Test
    fun chatSessionController_resetSessionClearsCachesAndPreservesLocalPreferences() =
        runBlocking {
            val sampleGroups =
                listOf(
                    ChatGroup(id = 1L, name = "大厅", joined = true, unread = 3),
                    ChatGroup(id = 2L, name = "私密组", joined = true, unread = 2),
                )
            val sampleDms =
                listOf(
                    DmThread(id = 99L, peerId = 42L, peerName = "Alice", unread = 1),
                )
            val sampleMessages =
                listOf(
                    ChatMessage(id = 101L, groupId = 1L, body = "Secret account message", createdAt = 1_700_000_000L),
                )

            val controller =
                ChatSessionController(
                    db = null,
                    fetchGroupsFn = { sampleGroups },
                    fetchMessagesFn = { _, _, _, _ ->
                        ChatMessagesResponse(
                            items = sampleMessages,
                            more = true,
                            now = 1_700_000_001.0,
                        )
                    },
                    sendMessageFn = { _, _, _, _ -> Result.success(null) },
                    markReadFn = { _, _ -> true },
                    toggleReactionFn = { _, _ -> true },
                    editMessageFn = { _, _ -> true },
                    deleteMessageFn = { _ -> true },
                    fetchDmThreadsFn = { sampleDms },
                )

            // Configure device-local preferences
            controller.setScrollPolicy(ChatScrollPolicy.AUTO_FOLLOW)
            controller.setCleanDecoMode(true)
            controller.setDmEnabled(false)
            controller.setSwipeSwitchGroups(true)

            // Populate user-scoped state
            controller.refreshGroups()
            controller.refreshDmThreads()
            controller.pollOnce(1L)
            controller.setReplyTarget(sampleMessages.first())

            val populated = controller.uiState.value
            assertEquals(2, populated.groups.size)
            assertEquals(1, populated.dmThreads.size)
            assertEquals(1, populated.messages.size)
            assertEquals(101L, populated.replyTarget?.id)

            // Trigger session reset (logout / 401 expiry)
            controller.resetSession()

            val cleared = controller.uiState.value
            assertTrue(cleared.groups.isEmpty())
            assertTrue(cleared.dmThreads.isEmpty())
            assertTrue(cleared.messages.isEmpty())
            assertFalse(cleared.isPollingActive)
            assertFalse(cleared.hasMoreOlder)
            assertFalse(cleared.hasLoadedDmThreads)
            assertNull(cleared.replyTarget)
            assertNull(cleared.editTarget)
            assertEquals(0, cleared.totalUnreadCount)

            // Device-local preferences must remain intact
            assertEquals(ChatScrollPolicy.AUTO_FOLLOW, cleared.scrollPolicy)
            assertTrue(cleared.cleanDecoMode)
            assertFalse(cleared.dmEnabled)
            assertTrue(cleared.swipeSwitchGroups)
        }
}
