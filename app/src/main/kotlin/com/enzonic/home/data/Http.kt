package com.enzonic.home.data

import com.enzonic.home.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit

/** One connection pool for the whole app. Names the app and nothing about the person or the phone. */
fun newHttpClient(): OkHttpClient = OkHttpClient.Builder()
    .callTimeout(25, TimeUnit.SECONDS)
    .addInterceptor { chain ->
        chain.proceed(chain.request().newBuilder().header("User-Agent", "com.enzonic.home/${BuildConfig.VERSION_NAME}").build())
    }
    .build()

/** Runs [request] off the main thread and hands the open response to [read]. Throws [IOException] when offline. */
suspend fun <T> OkHttpClient.fetch(request: Request, read: (Response) -> T): T =
    runInterruptible(Dispatchers.IO) {
        try {
            newCall(request).execute().use(read)
        } catch (e: SecurityException) {
            // Some phones refuse an app the network this way. It reads as being offline.
            throw IOException(e)
        }
    }

/** The body as text, or an [IOException] when it is larger than [limit] bytes. */
fun Response.text(limit: Long = 2_000_000): String {
    val source = body.source()
    if (source.request(limit + 1)) throw IOException("Response too large")
    val bytes = source.buffer.readByteArray()
    return String(bytes, textCharset(body.contentType()?.charset(), bytes))
}

private val xmlEncoding = Regex("""^<\?xml[^>]*?\sencoding\s*=\s*["']([A-Za-z0-9._:-]+)["']""")

/** A byte order mark, then what the server said, then what an XML document says of itself, then UTF-8. */
fun textCharset(header: Charset?, body: ByteArray): Charset {
    fun startsWith(vararg mark: Int) = body.size >= mark.size && mark.indices.all { body[it] == mark[it].toByte() }
    if (startsWith(0xEF, 0xBB, 0xBF)) return Charsets.UTF_8
    if (startsWith(0xFE, 0xFF)) return Charsets.UTF_16BE
    if (startsWith(0xFF, 0xFE)) return Charsets.UTF_16LE
    if (header != null) return header
    val start = String(body, 0, minOf(body.size, 200), Charsets.ISO_8859_1)
    val named = xmlEncoding.find(start)?.groupValues?.get(1) ?: return Charsets.UTF_8
    // A prolog that reads as single bytes can't truly be UTF-16 or UTF-32.
    if (named.startsWith("UTF-", ignoreCase = true)) return Charsets.UTF_8
    return runCatching { Charset.forName(named) }.getOrDefault(Charsets.UTF_8)
}
