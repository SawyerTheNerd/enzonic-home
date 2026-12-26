package com.enzonic.home.account

import com.enzonic.home.data.HomeJson
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionTest {
    private val server = FakeServer()
    private val rig = Rig(server)

    @After fun close() = server.close()

    private fun body(path: String): JsonObject =
        HomeJson.parseToJsonElement(server.log.last { it.url.encodedPath == path }.body!!.utf8()).jsonObject

    @Test fun challengeMatchesRfc7636() {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", pkceChallenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }

    @Test fun httpIsOnlyForThisMachine() {
        assertThrows(IllegalArgumentException::class.java) { secureUrl("http://example.test/") }
        secureUrl("https://example.test/")
        secureUrl("http://localhost:1/")
    }

    @Test fun signsInWithPkceAndANamelessDevice() = runBlocking {
        val url = rig.session.begin().toHttpUrl()
        val pending = rig.file.read().pending!!
        assertEquals("enzonic://oauth/callback", url.queryParameter("redirect_uri"))
        assertEquals("S256", url.queryParameter("code_challenge_method"))
        assertEquals(pkceChallenge(pending.verifier), url.queryParameter("code_challenge"))
        assertEquals("profile email offline_access", url.queryParameter("scope"))
        assertEquals(43, pending.verifier.length)

        // A new process reads the pending sign-in from disk.
        val later = Session(rig.api, AccountFile(rig.path), fakeSealer(), "0.1.0") { rig.time + 60_000 }
        assertEquals(SignIn.Done, later.complete("enzonic://oauth/callback?code=abc&state=${pending.state}"))

        val sent = body("/v1/auth/token")
        assertEquals(pending.verifier, sent.string("code_verifier"))
        val device = sent["device"]!!.jsonObject
        assertEquals(setOf("id", "name", "platform", "app_version"), device.keys)
        assertEquals("Android phone", device.string("name"))
        assertEquals("other", device.string("platform"))
        assertTrue(device.string("id")!!.matches(Regex("[A-Za-z0-9_-]{16,64}")))
        val saved = AccountFile(rig.path)
        assertEquals("a@example.test", later.tokens(saved.read())!!.email)
        assertNull(saved.read().pending)
        assertTrue("tokens are not in the clear", "access-1" !in rig.path.readText())
        assertEquals("single use", SignIn.Ignored, later.complete("enzonic://oauth/callback?code=abc&state=${pending.state}"))
    }

    @Test fun otherStateIsIgnoredAndKeepsThePendingSignIn() = runBlocking {
        rig.session.begin()
        for (uri in listOf(
            "enzonic://oauth/callback?code=abc&state=wrong",
            "enzonic://oauth/callback?error=access_denied",
            "enzonic://oauth/other?code=abc",
            "not a uri %%",
        )) {
            assertEquals(uri, SignIn.Ignored, rig.session.complete(uri))
        }
        assertNotNull(rig.file.read().pending)
        assertEquals(0, server.count("/v1/auth/token"))
    }

    @Test fun expiredPendingSignInFails() = runBlocking {
        rig.session.begin()
        val state = rig.file.read().pending!!.state
        rig.time += 10 * 60_000 + 1
        assertTrue(rig.session.complete("enzonic://oauth/callback?code=abc&state=$state") is SignIn.Failed)
        assertEquals(0, server.count("/v1/auth/token"))
        assertNull(rig.file.read().pending)
    }

    @Test fun cancelledSignInSaysSo() = runBlocking {
        rig.session.begin()
        val state = rig.file.read().pending!!.state
        val result = rig.session.complete("enzonic://oauth/callback?error=access_denied&state=$state")
        assertEquals(SignIn.Failed("Sign-in was cancelled."), result)
    }

    @Test fun lostKeyMeansSignedOut() {
        rig.signIn()
        rig.file.update { it.copy(session = "from another phone") }
        assertNull(rig.session.tokens())
    }

    @Test fun refreshesOnlyWhenNearExpiry() = runBlocking {
        rig.signIn()
        rig.session.authed("GET", "v1/me")
        assertEquals(0, server.refreshCount)
        rig.time += 3_600_000 - 30_000
        assertEquals(200, rig.session.authed("GET", "v1/me").status)
        assertEquals(1, server.refreshCount)
        assertEquals("refresh-2", rig.session.tokens(AccountFile(rig.path).read())!!.refresh)
    }

    @Test fun manyCallersRefreshOnce() = runBlocking {
        rig.signIn(Tokens("access-1", "refresh-1", expiresAt = 0, userId = "user_1"))
        val replies = (1..8).map { async { rig.session.authed("GET", "v1/me") } }.awaitAll()
        assertTrue(replies.all { it.status == 200 })
        assertEquals(1, server.refreshCount)
    }

    @Test fun a401RefreshesAndRetriesOnce() = runBlocking {
        rig.signIn()
        server.access = "rotated"
        assertEquals(200, rig.session.authed("GET", "v1/me").status)
        assertEquals(2, server.count("/v1/me"))
        assertEquals(1, server.count("/v1/auth/refresh"))

        server.apiError = 401 to "invalid_token"
        assertEquals(401, rig.session.authed("GET", "v1/me").status)
        assertEquals(4, server.count("/v1/me"))
    }

    @Test fun keepsTheOldRefreshTokenWhenNoneIsSent() = runBlocking {
        rig.signIn(Tokens("access-1", "refresh-1", expiresAt = 0))
        server.sendRefreshToken = false
        rig.session.authed("GET", "v1/me")
        assertEquals("refresh-1", rig.session.tokens()!!.refresh)
    }

    @Test fun deviceSignedOutEndsTheSession() = runBlocking {
        rig.signIn(Tokens("access-1", "refresh-1", expiresAt = 0))
        server.refreshError = 401 to "device_signed_out"
        assertThrows(SignedOut::class.java) { runBlocking { rig.session.authed("GET", "v1/me") } }
        assertNull(rig.file.read().session)
        assertTrue(rig.file.read().signedOutRemotely)
        assertEquals("device-id-0123456789", rig.file.read().deviceId)
    }

    @Test fun unavailableSignInChecksKeepTheSession() = runBlocking {
        rig.signIn(Tokens("access-1", "refresh-1", expiresAt = 0))
        server.refreshError = 503 to "auth_unavailable"
        val failure = runCatching { rig.session.authed("GET", "v1/me") }.exceptionOrNull()
        assertTrue(failure is java.io.IOException && failure !is SignedOut)
        assertEquals("refresh-1", rig.session.tokens()!!.refresh)
    }

    @Test fun signOutClearsEvenOffline() = runBlocking {
        rig.signIn()
        rig.file.update { it.copy(sync = SyncState(enabled = true, revision = 3, hash = "x")) }
        server.close()
        rig.session.signOut()
        assertNull(rig.file.read().session)
        assertEquals(SyncState(), rig.file.read().sync)
    }
}
