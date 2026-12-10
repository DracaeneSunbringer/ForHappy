package com.jinhuan.forhappy.core.chat

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.withContext

/** Every request belongs to the account that started it, including callers from Compose. */
internal class ChatSessionScope {
    private val lifetime = SupervisorJob()
    val scope = CoroutineScope(lifetime + Dispatchers.IO)

    suspend fun <T> run(block: suspend () -> T): T {
        scope.ensureActive()
        val request = scope.async { block() }
        return try {
            request.await()
        } finally {
            // Cancellation by either the screen or the account also cancels nested requests.
            withContext(NonCancellable) { request.cancelAndJoin() }
        }
    }

    fun close(onFinished: () -> Unit = {}) {
        lifetime.invokeOnCompletion { onFinished() }
        scope.cancel("Chat account session ended")
    }
}
