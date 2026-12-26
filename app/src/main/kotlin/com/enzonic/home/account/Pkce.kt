package com.enzonic.home.account

import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

const val REDIRECT_URI = "enzonic://oauth/callback"

/** URL-safe random text; [bytes] of 32 gives the 43 characters PKCE asks for. */
fun randomToken(bytes: Int = 32): String = base64Url(ByteArray(bytes).also(SecureRandom()::nextBytes))

fun sha256(text: String): ByteArray = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())

fun pkceChallenge(verifier: String): String = base64Url(sha256(verifier))

private fun base64Url(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

/** What came back from the browser. Nothing in it is trusted until [state] matches the sign-in we started. */
class Redirect(val state: String?, val code: String?, val error: String?)

/** Null when [uri] isn't our callback. Any app can send one, so nothing here may throw. */
fun parseRedirect(uri: String): Redirect? = try {
    val parsed = URI(uri)
    if (parsed.scheme != "enzonic" || parsed.host != "oauth" || parsed.path != "/callback") {
        null
    } else {
        val query = parsed.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }.associate {
            URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
        }
        Redirect(query["state"], query["code"]?.ifEmpty { null }, query["error"]?.ifEmpty { null })
    }
} catch (e: Exception) {
    null
}
