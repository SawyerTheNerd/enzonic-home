package com.enzonic.home.account

import com.enzonic.home.data.HomeJson
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException

internal const val PENDING_MS = 10 * 60_000L
private const val EARLY_MS = 60_000L

/** There is no session any more; asking again needs a new sign-in. */
class SignedOut : IOException("Signed out")

sealed interface SignIn {
    /** Not the answer to a sign-in we are waiting for. */
    data object Ignored : SignIn
    data object Done : SignIn
    data class Failed(val message: String) : SignIn
}

/** Sign-in, the tokens and every request made with them. Call off the main thread. */
class Session(
    private val api: AccountApi,
    private val file: AccountFile,
    private val sealer: Sealer,
    private val appVersion: String,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val refreshing = Mutex()

    /** Null when signed out, also when the key that sealed the session is gone (a restored phone). */
    fun tokens(data: AccountData = file.read()): Tokens? = data.session?.let {
        runCatching { HomeJson.decodeFromString(Tokens.serializer(), sealer.open(it)) }.getOrNull()
    }

    private fun seal(tokens: Tokens): String = try {
        sealer.seal(HomeJson.encodeToString(Tokens.serializer(), tokens))
    } catch (e: Exception) {
        // The Keystore fails in its own ways; callers already cope with an IOException.
        throw IOException("Could not seal the sign-in", e)
    }

    /** The page to open in the browser. Remembers the sign-in first, so it survives Home being closed meanwhile. */
    suspend fun begin(): String {
        val reply = api.call("GET", "v1/auth/config")
        val config = reply.json.takeIf { reply.ok } ?: throw IOException("No sign-in settings")
        val allowed = (config["redirect_uris"] as? JsonArray).orEmpty().map { (it as? JsonPrimitive)?.content }
        val client = config.string("client_id")
        val page = config.string("authorize_url")
        if (REDIRECT_URI !in allowed || client == null || page == null) throw IOException("Sign-in settings are incomplete")
        val scopes = (config["scopes"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }

        val pending = Pending(randomToken(), randomToken(), now())
        file.update { it.copy(pending = pending, deviceId = it.deviceId.ifEmpty { randomToken(24) }, signedOutRemotely = false) }
        return secureUrl(page).newBuilder()
            .addQueryParameter("response_type", "code")
            .addQueryParameter("client_id", client)
            .addQueryParameter("redirect_uri", REDIRECT_URI)
            .addQueryParameter("scope", scopes.joinToString(" "))
            .addQueryParameter("state", pending.state)
            .addQueryParameter("code_challenge", pkceChallenge(pending.verifier))
            .addQueryParameter("code_challenge_method", "S256")
            .build().toString()
    }

    suspend fun complete(uri: String): SignIn {
        val redirect = parseRedirect(uri) ?: return SignIn.Ignored
        var taken: Pending? = null
        file.update {
            taken = it.pending?.takeIf { p -> p.state == redirect.state }
            if (taken == null) it else it.copy(pending = null)
        }
        val pending = taken ?: return SignIn.Ignored
        if (now() - pending.createdAt !in 0..PENDING_MS) return SignIn.Failed("Sign-in took too long. Try again.")
        if (redirect.error == "access_denied") return SignIn.Failed("Sign-in was cancelled.")
        val code = redirect.code
        if (redirect.error != null || code == null) return SignIn.Failed("Sign-in didn't work. Try again.")

        val reply = try {
            api.call(
                "POST", "v1/auth/token",
                body = buildJsonObject {
                    put("code", code)
                    put("code_verifier", pending.verifier)
                    put("redirect_uri", REDIRECT_URI)
                    put("device", device())
                }.toString(),
            )
        } catch (e: IOException) {
            return SignIn.Failed("Couldn't reach Enzonic. Check your connection and sign in again.")
        }
        val json = reply.json.takeIf { reply.ok }
        val access = json?.string("access_token")
        val refresh = json?.string("refresh_token")
        if (access == null || refresh == null) return SignIn.Failed("Sign-in didn't work. Try again.")
        val sealed = runCatching { seal(Tokens(access, refresh, expiry(json))) }.getOrNull()
            ?: return SignIn.Failed("This phone couldn't save the sign-in. Restart it and try again.")
        file.update { it.copy(session = sealed, sync = SyncState(), previous = null, epoch = it.epoch + 1, signedOutRemotely = false) }
        runCatching { loadProfile() }
        return SignIn.Done
    }

    /** Name and email, asked once. */
    suspend fun loadProfile() {
        val known = tokens() ?: return
        if (known.userId.isNotEmpty()) return
        val reply = authed("GET", "v1/me")
        val me = reply.json.takeIf { reply.ok } ?: return
        refreshing.withLock {
            val before = file.read()
            val current = tokens(before) ?: return
            val sealed = seal(
                current.copy(userId = me.string("user_id").orEmpty(), email = me.string("email").orEmpty(), name = me.string("name").orEmpty()),
            )
            file.update { if (it.session == before.session) it.copy(session = sealed) else it }
        }
    }

    /** A request as the signed-in person. After a 401 the token is renewed and the request sent once more. */
    suspend fun authed(method: String, path: String, body: String? = null, headers: Map<String, String> = emptyMap()): Reply {
        var token = accessToken(refused = null)
        var reply = api.call(method, path, body, headers, token)
        if (reply.status == 401 && reply.code != "device_signed_out") {
            token = accessToken(refused = token)
            reply = api.call(method, path, body, headers, token)
        }
        if (reply.status == 401 && reply.code == "device_signed_out") {
            end(file.read().session)
            throw SignedOut()
        }
        return reply
    }

    /** Clears this phone first; telling the server is best effort. */
    suspend fun signOut() {
        val old = tokens()
        file.update { AccountData(deviceId = it.deviceId, epoch = it.epoch + 1) }
        if (old != null) revoke(old.refresh)
    }

    private suspend fun revoke(token: String) {
        try {
            api.call("POST", "v1/auth/revoke", body = buildJsonObject { put("token", token) }.toString())
        } catch (e: IOException) {
            // The phone is signed out either way.
        }
    }

    /** One renewal at a time: the server rotates the refresh token, so two would sign the phone out. */
    private suspend fun accessToken(refused: String?): String = refreshing.withLock {
        val data = file.read()
        val current = tokens(data) ?: throw SignedOut()
        val usable = if (refused == null) current.expiresAt - now() > EARLY_MS else current.access != refused
        if (usable) current.access else refresh(data.session, current)
    }

    /** Not cancellable: once the server has rotated the token, the new one has to reach the disk. */
    private suspend fun refresh(sealed: String?, current: Tokens): String = withContext(NonCancellable) {
        val reply = api.call(
            "POST", "v1/auth/refresh",
            body = buildJsonObject {
                put("refresh_token", current.refresh)
                put("device", device())
            }.toString(),
        )
        val json = reply.json.takeIf { reply.ok }
        val access = json?.string("access_token")
        if (access == null) {
            if (reply.code == "device_signed_out" || reply.code == "invalid_grant") {
                end(sealed)
                throw SignedOut()
            }
            throw IOException("Could not renew the sign-in (${reply.status})")
        }
        val next = current.copy(access = access, refresh = json.string("refresh_token") ?: current.refresh, expiresAt = expiry(json))
        val nextSealed = seal(next)
        var kept = false
        file.update {
            kept = it.session == sealed
            if (kept) it.copy(session = nextSealed) else it
        }
        if (!kept) {
            revoke(next.refresh)
            throw SignedOut()
        }
        access
    }

    /** The server ended this session, unless a newer one has replaced it meanwhile. */
    private fun end(sealed: String?) {
        file.update {
            if (it.session != sealed) it else AccountData(deviceId = it.deviceId, epoch = it.epoch + 1, signedOutRemotely = true)
        }
    }

    private fun expiry(json: JsonObject) = now() + (json.string("expires_in")?.toLongOrNull() ?: 300L) * 1000

    /** Never the person's own name for the phone. */
    private fun device(): JsonElement = buildJsonObject {
        put("id", file.read().deviceId)
        put("name", DEVICE_NAME)
        put("platform", "other")
        put("app_version", appVersion)
    }
}

const val DEVICE_NAME = "Android phone"
