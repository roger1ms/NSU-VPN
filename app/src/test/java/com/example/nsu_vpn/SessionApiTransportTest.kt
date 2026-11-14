package com.example.nsu_vpn

import com.example.nsu_vpn.data.remote.ApiException
import com.example.nsu_vpn.data.remote.ApiTransport
import com.example.nsu_vpn.data.remote.SessionApiTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionApiTransportTest {
    private class FakeTransport(val respond: suspend (String) -> String) : ApiTransport {
        var receivedPath = ""
        var receivedMethod = ""
        var receivedToken = ""
        var usedVpn = false

        override suspend fun request(
            path: String, method: String, body: JSONObject?, token: String, throughVpn: Boolean
        ): String {
            receivedPath = path
            receivedMethod = method
            receivedToken = token
            usedVpn = throughVpn
            return respond(token)
        }
    }

    @Test
    fun heartbeatKeepsItsSessionAndTunnelRoute() = runBlocking {
        val delegate = FakeTransport { "ok" }
        val transport = SessionApiTransport(delegate) { error("Successful request must not invalidate a session") }

        assertEquals("ok", transport.request("/heartbeat", "POST", token = "phone-token", throughVpn = true))
        assertEquals("/heartbeat", delegate.receivedPath)
        assertEquals("POST", delegate.receivedMethod)
        assertEquals("phone-token", delegate.receivedToken)
        assertTrue(delegate.usedVpn)
    }

    @Test
    fun lateUnauthorizedResponseReportsOldRequestToken() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val releaseResponse = CompletableDeferred<Unit>()
        val rejectedTokens = mutableListOf<String>()
        val failure = ApiException(401, "Expired")
        var currentToken = "old-token"
        val delegate = FakeTransport {
            started.complete(Unit)
            releaseResponse.await()
            throw failure
        }
        val transport = SessionApiTransport(delegate) { rejected ->
            rejectedTokens += rejected
            if (currentToken == rejected) currentToken = ""
        }
        val request = async { runCatching { transport.request("/networks", token = currentToken) } }
        started.await()
        currentToken = "new-account-token"
        releaseResponse.complete(Unit)

        assertSame(failure, request.await().exceptionOrNull())
        assertEquals(listOf("old-token"), rejectedTokens)
        assertEquals("new-account-token", currentToken)
    }

    @Test
    fun badPasswordDoesNotInvalidateExistingSession() = runBlocking {
        val rejectedTokens = mutableListOf<String>()
        val failure = ApiException(401, "Incorrect password")
        val transport = SessionApiTransport(FakeTransport { throw failure }) { rejectedTokens += it }

        assertSame(failure, runCatching { transport.request("/login", "POST") }.exceptionOrNull())
        assertTrue(rejectedTokens.isEmpty())
    }

    @Test
    fun forbiddenOperationKeepsSession() = runBlocking {
        val rejectedTokens = mutableListOf<String>()
        val failure = ApiException(403, "Only owner can delete")
        val transport = SessionApiTransport(FakeTransport { throw failure }) { rejectedTokens += it }

        assertSame(failure, runCatching { transport.request("/networks/1", "DELETE", token = "member-token") }.exceptionOrNull())
        assertTrue(rejectedTokens.isEmpty())
    }

    @Test
    fun cancellationIsPropagatedWithoutInvalidation() = runBlocking {
        val rejectedTokens = mutableListOf<String>()
        val cancellation = CancellationException("Screen closed")
        val transport = SessionApiTransport(FakeTransport { throw cancellation }) { rejectedTokens += it }

        assertSame(cancellation, runCatching { transport.request("/networks", token = "token") }.exceptionOrNull())
        assertTrue(rejectedTokens.isEmpty())
    }
}
