package com.jinhuan.forhappy

import com.jinhuan.forhappy.core.network.scheduler.RequestSchedulerInterceptor
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.*
import org.junit.Test

class NetworkRetryPolicyTest {
    @Test fun ambiguousIoCannotReplayMutations() {
        for (method in listOf("POST", "PUT", "PATCH", "DELETE")) {
            val request = Request.Builder().url("https://52dmeme.com/api/chat/groups/1/messages")
                .method(method, "{}".toRequestBody()).build()
            assertFalse(method, RequestSchedulerInterceptor.canFallbackAfterIo(request))
        }
    }
    @Test fun readOnlyRequestsCanStillFallBack() {
        for (method in listOf("GET", "HEAD", "OPTIONS")) {
            assertTrue(method, RequestSchedulerInterceptor.canFallbackAfterIo(
                Request.Builder().url("https://52dmeme.com/").method(method, null).build(),
            ))
        }
    }
}
