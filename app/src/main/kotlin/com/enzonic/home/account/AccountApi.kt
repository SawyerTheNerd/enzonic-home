package com.enzonic.home.account

import com.enzonic.home.data.HomeJson
import com.enzonic.home.data.fetch
import com.enzonic.home.data.text
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

const val ENZONIC_API = "https://launcher-api.enzonic.com"

/** An answer of any status. The error fields are those of `{error:{code,message}}`. */
class Reply(
    val status: Int,
    val body: String,
    val etag: String? = null,
    val device: String? = null,
    /** The checksum of a sync item. */
    val sha: String? = null,
) {
    val ok get() = status in 200..299

    val json: JsonObject? by lazy { runCatching { HomeJson.parseToJsonElement(body) as? JsonObject }.getOrNull() }

    private val error get() = json?.get("error") as? JsonObject
    val code: String? get() = error?.string("code")
    val message: String? get() = error?.string("message")

    /** The revision inside `"<n>"`. */
    val revision: Long? get() = etag?.removePrefix("W/")?.trim('"')?.toLongOrNull()
}

fun JsonObject.string(name: String): String? = (get(name) as? JsonPrimitive)?.contentOrNull

/** Tokens and layouts only travel over https. Plain http is for a mock server on this machine. */
fun secureUrl(url: String): HttpUrl {
    val parsed = url.toHttpUrl()
    require(parsed.isHttps || parsed.host == "localhost" || parsed.host == "127.0.0.1") { "Not an https address" }
    return parsed
}

class AccountApi(private val http: OkHttpClient, baseUrl: String = ENZONIC_API) {
    private val base = secureUrl(baseUrl)

    /** Throws [IOException] when the server can't be reached. */
    suspend fun call(
        method: String,
        path: String,
        body: String? = null,
        headers: Map<String, String> = emptyMap(),
        bearer: String? = null,
    ): Reply {
        val request = Request.Builder().url(base.newBuilder().addPathSegments(path).build())
        headers.forEach { (name, value) -> request.header(name, value) }
        if (bearer != null) request.header("Authorization", "Bearer $bearer")
        request.method(method, body?.toByteArray()?.toRequestBody("application/json".toMediaType()))
        return http.fetch(request.build()) {
            Reply(it.code, it.text(1_000_000), it.header("ETag"), it.header("X-Sync-Device"), it.header("X-Content-SHA256"))
        }
    }
}
