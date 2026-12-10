package com.jinhuan.forhappy

import android.app.Application
import com.jinhuan.forhappy.core.chat.ChatSessionController
import com.jinhuan.forhappy.core.db.ForHappyDatabase
import com.jinhuan.forhappy.core.network.api.ForHappyApiClient
import com.jinhuan.forhappy.core.network.cookie.PersistentCookieJar
import com.jinhuan.forhappy.core.network.rust.RustNetManager
import com.jinhuan.forhappy.core.seen.SeenTracker
import com.jinhuan.forhappy.core.update.AppUpdateController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Application root container owning the SQLite store, CookieJar, Rust ECH+H2+EdgePin engine,
 * unified API client, update controller, and chat session poller.
 */
class ForHappyApp : Application() {
    lateinit var db: ForHappyDatabase
        private set
    lateinit var cookieJar: PersistentCookieJar
        private set
    lateinit var rustNetManager: RustNetManager
        private set
    lateinit var apiClient: ForHappyApiClient
        private set
    private lateinit var _chatControllers: MutableStateFlow<ChatSessionController>
    val chatControllers: StateFlow<ChatSessionController> get() = _chatControllers.asStateFlow()
    private var chatAccountId: Long? = null
    lateinit var updateController: AppUpdateController
        private set
    lateinit var seenTracker: SeenTracker
        private set

    override fun onCreate() {
        super.onCreate()
        db = ForHappyDatabase(this)
        cookieJar = PersistentCookieJar(db)
        rustNetManager = RustNetManager(this, db).also { it.start() }
        updateController = AppUpdateController(this, db)
        apiClient = ForHappyApiClient(
            context = this,
            db = db,
            rustNetManager = rustNetManager,
            cookieJar = cookieJar,
        )
        seenTracker = SeenTracker.forDatabase(
            db = db,
            sendVisitsFn = { visits, uid -> apiClient.recordMemeVisits(visits, uid) },
        ).also { tracker ->
            apiClient.loadCachedMeBlocking()?.let { cachedMe ->
                tracker.bindUserBlocking(cachedMe.id)
            }
        }
        chatAccountId = apiClient.loadCachedMeBlocking()?.id
        _chatControllers = MutableStateFlow(createChatController(chatAccountId))
        apiClient.onAccountChanged = ::bindChatAccount
    }

    @Synchronized
    private fun bindChatAccount(accountId: Long?) {
        if (chatAccountId == accountId) return
        _chatControllers.value.close()
        chatAccountId = accountId
        _chatControllers.value = createChatController(accountId)
    }

    private fun createChatController(accountId: Long?): ChatSessionController =
        ChatSessionController(
            // Never attribute the old, unscoped chat cache to a newly logged-in account.
            // Keep it intact; all new message caches, drafts and cursors are account-owned.
            db = ForHappyDatabase(this, ForHappyDatabase.chatDatabaseName(accountId)),
            settingsDb = db,
            fetchGroupsFn = { apiClient.fetchChatGroups() },
            fetchMessagesFn = { gid, afterId, sinceSec, beforeId ->
                apiClient.fetchChatMessages(gid, afterId, sinceSec, beforeId)
            },
            sendMessageFn = { gid, body, replyToId, retry ->
                apiClient.sendChatMessage(gid, body, replyToId, retry)
            },
            markReadFn = { gid, lastId -> apiClient.markChatRead(gid, lastId) },
            toggleReactionFn = { msgId, emoji -> apiClient.toggleChatReaction(msgId, emoji) },
            editMessageFn = { msgId, body -> apiClient.editChatMessage(msgId, body) },
            deleteMessageFn = { msgId -> apiClient.deleteChatMessage(msgId) },
            postBoostFn = { msgId, text -> apiClient.postChatBoost(msgId, text) },
            postReactionMsgFn = { msgId, emoji -> apiClient.postChatReaction(msgId, emoji) },
            fetchDmThreadsFn = { apiClient.fetchDmThreads() },
            fetchGroupsEnvelopeFn = { apiClient.fetchChatGroupsEnvelope() },
        )

    override fun onTerminate() {
        rustNetManager.stop()
        super.onTerminate()
    }
}
