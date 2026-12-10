package com.jinhuan.forhappy

import com.jinhuan.forhappy.core.network.awaitUse
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Timeout
import org.junit.Assert.*
import org.junit.Test

class NetworkCancellationTest {
    private class DeferredCall : Call {
        val queued = CompletableDeferred<Callback>()
        var cancelled = false
        override fun request() = Request.Builder().url("https://52dmeme.com/api/me").build()
        override fun enqueue(responseCallback: Callback) { queued.complete(responseCallback) }
        override fun cancel() { cancelled = true }
        override fun isCanceled() = cancelled
        override fun isExecuted() = queued.isCompleted
        override fun timeout() = Timeout.NONE
        override fun clone(): Call = DeferredCall()
        override fun execute(): Response = error("Not a blocking call")
    }

    @Test fun accountCancellationCancelsWireCallAndIgnoresLateBody() = runBlocking {
        withTimeout(5000) {
            val call = DeferredCall()
            var parsed = false
            val job = launch { call.awaitUse { parsed = true; it.body?.string() } }
            val callback = call.queued.await()
            job.cancelAndJoin()
            callback.onResponse(call, Response.Builder().request(call.request())
                .protocol(Protocol.HTTP_1_1).code(200).message("OK").body("old account".toResponseBody()).build())
            assertTrue(call.cancelled)
            assertFalse(parsed)
        }
    }
}
