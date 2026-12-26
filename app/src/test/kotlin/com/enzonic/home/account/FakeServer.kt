package com.enzonic.home.account

import com.enzonic.home.data.HomeJson
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okio.ByteString.Companion.encodeUtf8
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

/** The account routes and one sync item, answering the way the Launcher API does. */
class FakeServer : AutoCloseable {
    val log = CopyOnWriteArrayList<RecordedRequest>()

    @Volatile var saved: String? = null
    @Volatile var revision = 0L
    @Volatile var kindKnown = true
    /** The statuses that carry the checksum header. A proxy may drop it. */
    @Volatile var shaOn = setOf(200, 304)
    /** Set to answer every sync request for the item with this instead. */
    @Volatile var itemError: Pair<Int, String>? = null
    @Volatile var access = "access-1"
    @Volatile var refreshCount = 0
    @Volatile var sendRefreshToken = true
    /** Set to answer every refresh with this instead. */
    @Volatile var refreshError: Pair<Int, String>? = null
    /** Set to answer every request made with a token with this instead. */
    @Volatile var apiError: Pair<Int, String>? = null
    /** Set to refuse every PUT with this. */
    @Volatile var refusePut: Pair<Int, String>? = null
    /** Runs once, just before the next PUT is looked at: another phone saving first. */
    @Volatile var beforePut: (() -> Unit)? = null

    /** The next PUT is saved, but its answer never reaches the phone. */
    @Volatile var loseAnswer = false

    private val server = MockWebServer()

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                log += request
                return answer(request)
            }
        }
        server.start()
    }

    val url get() = server.url("/").toString()

    fun paths(method: String) = log.filter { it.method == method }.map { it.url.encodedPath }
    fun count(path: String) = log.count { it.url.encodedPath == path }
    fun writes() = log.filter { it.method == "PUT" || it.method == "DELETE" }

    fun save(body: String) {
        saved = body
        revision++
    }

    /** Deleted and saved again by another phone: revisions start over, as on the real server. */
    fun recreate(body: String) {
        revision = 0
        save(body)
    }

    override fun close() = server.close()

    private fun reply(code: Int, body: String = "", vararg headers: Pair<String, String>): MockResponse {
        val builder = MockResponse.Builder().code(code)
        headers.forEach { builder.addHeader(it.first, it.second) }
        if (code != 204 && code != 304) builder.body(body)
        return builder.build()
    }

    private fun error(code: Int, name: String, message: String = "no") = reply(code, """{"error":{"code":"$name","message":"$message"}}""")

    private fun tokens(): MockResponse {
        val refresh = if (sendRefreshToken) ""","refresh_token":"refresh-${refreshCount + 1}"""" else ""
        return reply(200, """{"access_token":"$access"$refresh,"expires_in":3600,"token_type":"Bearer"}""")
    }

    private fun answer(request: RecordedRequest): MockResponse {
        val path = request.url.encodedPath
        when (path) {
            "/v1/auth/config" -> return reply(
                200,
                """{"authorize_url":"${url}oauth/authorize","client_id":"client","scopes":["profile","email","offline_access"],
                "redirect_uri":"http://127.0.0.1:53682/callback","redirect_uris":["http://127.0.0.1:53682/callback","enzonic://oauth/callback"]}""",
            )
            "/v1/auth/token" -> return tokens()
            "/v1/auth/revoke" -> return reply(204)
            "/v1/auth/refresh" -> {
                refreshError?.let { return error(it.first, it.second) }
                Thread.sleep(50)
                synchronized(this) {
                    refreshCount++
                    access = "access-${refreshCount + 1}"
                    return tokens()
                }
            }
        }
        if (request.headers["Authorization"] != "Bearer $access") return error(401, "invalid_token")
        apiError?.let { return error(it.first, it.second) }
        if (path == "/v1/me") return reply(200, """{"user_id":"user_1","email":"a@example.test","name":"Ada","avatar_url":null}""")
        if (path == "/v1/sync") {
            val items = if (saved == null) "" else
                """{"kind":"home-screen","key":"phone","revision":$revision,"device":"Android phone","updated_at":"2026-12-01T10:00:00Z"}"""
            return reply(200, """{"items":[$items]}""")
        }
        itemError?.let { return error(it.first, it.second) }
        if (!kindKnown) return error(400, "validation_failed", "Invalid kind: expected one of instance, settings")
        if (request.method == "PUT") beforePut?.also { beforePut = null }?.invoke()
        if (request.method == "PUT") refusePut?.let { return error(it.first, it.second) }
        val etag = "ETag" to "\"$revision\""
        val body = saved
        val sha = "X-Content-SHA256" to body?.encodeUtf8()?.sha256()?.hex().orEmpty()
        val match = request.headers["If-Match"]
        return when (request.method) {
            "GET" -> when {
                body == null -> error(404, "sync_item_not_found")
                request.headers["If-None-Match"] == etag.second -> reply(304, "", *listOfNotNull(etag, sha.takeIf { 304 in shaOn }).toTypedArray())
                else -> reply(200, body, *listOfNotNull(etag, sha.takeIf { 200 in shaOn }, "X-Sync-Device" to "Android phone").toTypedArray())
            }
            "PUT" -> {
                val create = request.headers["If-None-Match"] == "*"
                if (create != (body == null) || (!create && match != etag.second)) {
                    reply(412, """{"error":{"code":"sync_conflict","message":"no"},"current":null}""")
                } else {
                    save(request.body!!.utf8())
                    if (loseAnswer) error(504, "gateway_timeout").also { loseAnswer = false } else reply(if (create) 201 else 200, """{"revision":$revision,"sha256":"${saved!!.encodeUtf8().sha256().hex()}"}""", "ETag" to "\"$revision\"")
                }
            }
            "DELETE" -> if (match != etag.second) error(412, "sync_conflict") else {
                saved = null
                reply(204)
            }
            else -> error(405, "no")
        }
    }
}

/** Reversible and obviously not the Keystore. */
fun fakeSealer() = Sealer({ "sealed:" + it.reversed() }, { require(it.startsWith("sealed:")); it.removePrefix("sealed:").reversed() })

fun tempAccountFile(): File = File.createTempFile("account", ".json").apply { delete(); deleteOnExit() }

/** A signed-in phone against [server], with a clock the test moves. */
class Rig(val server: FakeServer, var time: Long = 1_000_000L, val path: File = tempAccountFile()) {
    val file = AccountFile(path)
    val api = AccountApi(OkHttpClient(), server.url)
    val session = Session(api, file, fakeSealer(), "0.1.0") { time }

    fun signIn(tokens: Tokens = Tokens("access-1", "refresh-1", time + 3_600_000, userId = "user_1")) {
        file.update {
            it.copy(deviceId = "device-id-0123456789", session = fakeSealer().seal(HomeJson.encodeToString(Tokens.serializer(), tokens)))
        }
    }
}
