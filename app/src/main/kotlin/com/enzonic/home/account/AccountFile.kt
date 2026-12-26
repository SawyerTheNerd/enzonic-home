package com.enzonic.home.account

import com.enzonic.home.data.HomeJson
import kotlinx.serialization.Serializable
import java.io.File
import java.io.IOException

/** Encrypts and decrypts the session. A function pair, so JVM tests can stand in for the Android Keystore. */
class Sealer(val seal: (String) -> String, val open: (String) -> String)

/** A sign-in that is out in the browser. */
@Serializable
data class Pending(val state: String, val verifier: String, val createdAt: Long)

/** Only ever written sealed. */
@Serializable
data class Tokens(
    val access: String,
    val refresh: String,
    val expiresAt: Long,
    val userId: String = "",
    val email: String = "",
    val name: String = "",
)

/** [revision] and [hash] describe the last layout this phone and the account agreed on. */
@Serializable
data class SyncState(
    val enabled: Boolean = false,
    val revision: Long? = null,
    val hash: String? = null,
    /** The server's checksum of that layout. Revisions start over after a delete, so they alone don't tell two copies apart. Kept while sync is off. */
    val sha: String? = null,
    /** The checksum of a layout whose answer hasn't come, so that this phone knows its own copy when it finds it. */
    val sent: String? = null,
    val lastSyncedAt: Long? = null,
    /** The server doesn't keep layouts yet. No retries until the person asks. */
    val unsupported: Boolean = false,
) {
    /**
     * What stays known when the switch moves. The checksum tells later that the copy is still this phone's own, so that an
     * app hidden meanwhile can leave it. A copy that differs from what this phone would send holds something another phone
     * added, and is no longer this phone's to change. Without a hash nothing was agreed on since the last
     * switch, so the answer from then still holds.
     */
    fun switched(on: Boolean) = SyncState(enabled = on, sha = sha.takeIf { hash == null || it == hash })
}

@Serializable
data class AccountData(
    val deviceId: String = "",
    val pending: Pending? = null,
    val session: String? = null,
    val sync: SyncState = SyncState(),
    /** The layout from before the last one applied from the account, for Undo. */
    val previous: SyncDoc? = null,
    /** Goes up on sign-in, sign-out and the sync switch, so work started before can't write its result. */
    val epoch: Long = 0,
    val signedOutRemotely: Boolean = false,
)

/**
 * `account.json`. Not a [com.enzonic.home.data.Store]: a rotated refresh token and a pending sign-in must be on
 * disk before the next step, and a failed write must be heard. Call off the main thread.
 */
class AccountFile(private val file: File) {
    @Volatile
    var onChange: (AccountData) -> Unit = {}

    private var cached: AccountData? = null

    @Synchronized
    fun read(): AccountData = cached ?: load().also { cached = it }

    fun update(change: (AccountData) -> AccountData): AccountData {
        val next = synchronized(this) {
            val before = read()
            val after = change(before)
            if (after != before) {
                // Memory first: the server has already rotated a new token, even when the disk refuses it.
                cached = after
                write(after)
            }
            after
        }
        onChange(next)
        return next
    }

    private fun load(): AccountData = try {
        if (file.exists()) HomeJson.decodeFromString(AccountData.serializer(), file.readText()) else AccountData()
    } catch (e: Exception) {
        AccountData()
    }

    private fun write(data: AccountData) {
        file.parentFile?.mkdirs()
        val temp = File(file.path + ".tmp")
        temp.outputStream().use {
            it.write(HomeJson.encodeToString(AccountData.serializer(), data).toByteArray())
            it.fd.sync()
        }
        // Windows, where the tests also run, won't rename onto an existing file.
        if (!temp.renameTo(file) && !(file.delete() && temp.renameTo(file))) throw IOException("Could not save the account")
    }
}
