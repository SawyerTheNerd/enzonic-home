package com.enzonic.home.account

import com.enzonic.home.model.AppKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.io.IOException

private const val KIND = "home-screen"
private const val KEY = "phone"
private const val PATH = "v1/sync/$KIND/$KEY"
private const val PULL_MS = 15 * 60_000L

private const val TOO_LARGE = "This layout is too large to sync."

private const val FULL = "Couldn't save the layout on this phone. Free up some space and try again."

const val UNAVAILABLE = "Layout sync isn't available yet. Your account still works."

/** The layout can't be written on this phone. */
class PhoneFull : IOException("The layout can't be written")

/**
 * This phone's layout. [swap] applies [next] only if nothing changed since [expected] was read. It and [flush] throw
 * [PhoneFull] when the layout can't be written, so that a full phone never passes for one that has it.
 */
class LocalHome(
    val read: () -> SyncDoc,
    val hidden: () -> Set<AppKey>,
    val swap: (expected: SyncDoc, next: SyncDoc) -> Boolean,
    val flush: () -> Unit,
)

/** Both sides have a layout and only the person can say which one stays. */
data class Question(val doc: SyncDoc, val revision: Long, val sha: String, val device: String, val savedAt: String?)

data class SyncView(val question: Question? = null, val message: String? = null, val busy: Boolean = false)

/** Keeps the layout on this phone and the one on the account in step, without ever overwriting one unasked. */
class LayoutSync(
    private val session: Session,
    private val file: AccountFile,
    private val home: LocalHome,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val lock = Mutex()
    private val current = MutableStateFlow(SyncView())
    val view: StateFlow<SyncView> = current.asStateFlow()

    /** The checksum of the copy in this answer, worked out here when a proxy dropped the header. */
    private val Reply.copySha get() = sha ?: body.sha256Hex()

    private var attempted: Long? = null
    /** After a refusal, an unsent edit no longer makes every return to Home ask again. */
    private var quietUntil = 0L

    suspend fun enable() {
        file.update { it.copy(sync = it.sync.switched(on = true), epoch = it.epoch + 1) }
        current.value = SyncView()
        run(manual = true)
    }

    fun disable() {
        file.update { it.copy(sync = it.sync.switched(on = false), epoch = it.epoch + 1) }
        current.value = SyncView()
    }

    /** Forgets what was on screen, after signing out. */
    fun reset() {
        current.value = SyncView()
        attempted = null
        quietUntil = 0L
    }

    suspend fun syncNow() {
        file.update { it.copy(sync = it.sync.copy(unsupported = false)) }
        run(manual = true)
    }

    /** After an edit. Does nothing when the layout is what was last synced, such as right after a pull. */
    suspend fun onLocalChange() {
        if (dirty()) run(manual = false)
    }

    /** When Home comes to the front: at most every 15 minutes, or at once while an edit still has to be sent. */
    suspend fun onForeground() {
        val last = attempted
        val unsent = current.value.question == null && now() >= quietUntil && dirty()
        if (last == null || now() - last >= PULL_MS || unsent) run(manual = false)
    }

    private fun dirty(): Boolean {
        val sync = file.read().sync
        return sync.enabled && !sync.unsupported && local().hash() != sync.hash
    }

    private fun local(raw: SyncDoc = home.read()) = syncDoc(raw.layout, raw.appearance, home.hidden())

    private suspend fun run(manual: Boolean) = lock.withLock {
        val data = file.read()
        if (!data.sync.enabled || data.sync.unsupported || data.session == null) return@withLock
        attempted = now()
        attempt(manual, "Couldn't reach Enzonic. Check your connection and try again.") {
            // A "false" means the other side moved while we looked: look again.
            var tries = 0
            while (tries++ < 3 && !step(data.epoch)) Unit
        }
    }

    /** Offline is silent unless the person asked. */
    private suspend fun attempt(manual: Boolean, failed: String, work: suspend () -> Unit) {
        current.update { it.copy(busy = true, message = if (manual) null else it.message) }
        try {
            work()
        } catch (e: SignedOut) {
            current.value = SyncView()
        } catch (e: PhoneFull) {
            if (manual) say(FULL)
        } catch (e: IOException) {
            if (manual) say(failed)
        } finally {
            current.update { it.copy(busy = false) }
        }
    }

    private suspend fun step(epoch: Long): Boolean {
        val base = file.read().sync
        val reply = look(base.revision, base.sha)
        val raw = home.read()
        val mine = local(raw)
        return when {
            reply.status == 304 && base.revision != null -> unchanged(epoch, base.revision, base.sha, base, mine)
            reply.status == 200 -> pulled(epoch, reply, base, raw, mine)
            reply.status == 404 && reply.code == "sync_item_not_found" ->
                if (base.revision == null) put(epoch, null, mine) else true.also { gone(epoch) }
            else -> true.also { fail(epoch, reply) }
        }
    }

    /** The saved copy, or a 304 when it is still the one with this [revision] and [sha]. */
    private suspend fun look(revision: Long?, sha: String?): Reply {
        if (revision == null || sha == null) return session.authed("GET", PATH)
        val reply = session.authed("GET", PATH, headers = mapOf("If-None-Match" to "\"$revision\""))
        if (reply.status != 304 || reply.sha == sha) return reply
        // Another copy with the same number, or an answer that lost its checksum on the way: the full copy tells.
        val full = session.authed("GET", PATH)
        return if (full.status == 200 && full.revision == revision && full.copySha == sha) reply else full
    }

    /** The saved copy is still the one last agreed on, so only this phone may have changed. */
    private suspend fun unchanged(epoch: Long, revision: Long, sha: String?, base: SyncState, mine: SyncDoc): Boolean {
        if (mine.hash() != base.hash) return put(epoch, revision, mine)
        agreed(epoch, revision, sha, mine.hash())
        return true
    }

    private suspend fun pulled(epoch: Long, reply: Reply, base: SyncState, raw: SyncDoc, mine: SyncDoc): Boolean {
        val revision = reply.revision ?: return true.also { say("Enzonic sent an answer Home can't read. Try again later.") }
        val sha = reply.copySha
        // Saved from here, but the answer got lost. For a layout from this phone, checksum and hash are the same.
        if (sha == base.sent) return false.also { agreed(epoch, revision, sha, hash = sha) }
        val saved = when (val parsed = fromPayload(reply.body)) {
            Parsed.Newer -> return true.also { refuse("Update Home to use this layout") }
            Parsed.Invalid -> return true.also {
                refuse("The saved layout can't be read. Delete the saved copy, then turn sync on again.")
            }
            is Parsed.Ok -> parsed.doc
        }
        val theirs = local(saved)
        // The copy as this phone would hold it, with its own widgets: that is what was agreed on after a pull.
        val held = saved.copy(layout = keepWidgets(saved.layout, raw.layout))
        val whole = syncDoc(held.layout, held.appearance).hash()
        val shown = local(held).hash()
        // Without a checksum, as 0.3.0 left it, the layouts tell, also with an app that has been hidden since.
        val same = if (base.sha != null) sha == base.sha else
            base.hash == saved.hash() || base.hash == whole || (base.hash == shown && base.revision == revision)
        return when {
            base.revision != null && same -> unchanged(epoch, revision, sha, base, mine)
            // The same, but for an app hidden while sync was off: its name has to leave the copy.
            shown == mine.hash() && base.revision == null && sha == base.sha && whole != shown -> put(epoch, revision, mine)
            shown == mine.hash() -> true.also {
                // It may be on screen from an attempt that couldn't be saved.
                home.flush()
                agreed(epoch, revision, sha, mine.hash())
            }
            mine.hash() == base.hash -> apply(epoch, revision, sha, raw, theirs)
            else -> true.also {
                val question = Question(theirs, revision, sha, reply.device.orEmpty(), savedAt())
                if (file.read().epoch == epoch) current.update { it.copy(question = question, message = null) }
            }
        }
    }

    private fun apply(epoch: Long, revision: Long, sha: String, raw: SyncDoc, theirs: SyncDoc): Boolean {
        if (file.read().epoch != epoch) return true
        val shown = theirs.copy(layout = withoutHidden(theirs.layout, home.hidden()))
        val next = mergeBack(shown.copy(layout = keepWidgets(shown.layout, raw.layout)), raw, home.hidden())
        // Kept on disk before the change, so Undo is there even if Home stops half way.
        val earlier = file.read().previous
        if (next != raw) file.update { if (it.epoch == epoch) it.copy(previous = raw) else it }
        if (!home.swap(raw, next)) {
            file.update { if (it.epoch == epoch) it.copy(previous = earlier) else it }
            return false
        }
        // What this phone would send now, so that giving its own things back never counts as an edit.
        agreed(epoch, revision, sha, local(next).hash())
        return true
    }

    private suspend fun put(epoch: Long, revision: Long?, doc: SyncDoc): Boolean {
        val body = doc.encode()
        if (body.toByteArray().size > MAX_PAYLOAD_BYTES) return true.also { refuse(TOO_LARGE) }
        if (!doc.isSane()) return true.also { refuse("This layout can't be synced. Move overlapping items and try again.") }
        if (file.read().epoch != epoch) return true
        // An edit that is gone after a restart must not count as sent: the older layout on disk would then replace it.
        home.flush()
        val sha = body.sha256Hex()
        file.update { if (it.epoch == epoch) it.copy(sync = it.sync.copy(sent = sha)) else it }
        val precondition = if (revision == null) "If-None-Match" to "*" else "If-Match" to "\"$revision\""
        val reply = session.authed("PUT", PATH, body, mapOf(precondition, "X-Sync-Device" to DEVICE_NAME))
        if (reply.status == 412) return false
        val saved = reply.revision ?: reply.json?.string("revision")?.toLongOrNull()
        if (reply.ok && saved != null) return true.also { agreed(epoch, saved, sha, hash = sha) }
        // A clear no: nothing was saved, so a copy with this checksum is not from here.
        if (reply.status in 400..499) file.update { if (it.epoch == epoch) it.copy(sync = it.sync.copy(sent = null)) else it }
        fail(epoch, reply)
        return true
    }

    /** Only the listing says when the copy was saved. */
    private suspend fun savedAt(): String? = try {
        val items = session.authed("GET", "v1/sync").json?.get("items") as? JsonArray
        items.orEmpty().filterIsInstance<JsonObject>()
            .firstOrNull { it.string("kind") == KIND && it.string("key") == KEY }?.string("updated_at")
    } catch (e: SignedOut) {
        throw e
    } catch (e: IOException) {
        null
    }

    private fun agreed(epoch: Long, revision: Long, sha: String?, hash: String) {
        file.update {
            if (it.epoch != epoch) it else
                it.copy(sync = it.sync.copy(revision = revision, hash = hash, sha = sha, sent = null, lastSyncedAt = now()))
        }
        quietUntil = 0L
        current.update { it.copy(question = null, message = null) }
    }

    /** Deleted from another phone. Saving it again would undo that, so sync goes off and says so. */
    private fun gone(epoch: Long) = off(epoch, "The saved copy was deleted. Turn sync on to save this layout again.")

    private fun off(epoch: Long, message: String) {
        if (file.read().epoch != epoch) return
        file.update { it.copy(sync = SyncState(), epoch = it.epoch + 1) }
        current.value = SyncView(message = message)
    }

    private fun fail(epoch: Long, reply: Reply) {
        if (unknownKind(reply)) {
            file.update { if (it.epoch != epoch) it else it.copy(sync = it.sync.copy(unsupported = true)) }
            current.value = SyncView()
            return
        }
        val message = when (reply.code) {
            "sync_quota_exceeded", "sync_too_many_items" -> "Your Enzonic cloud storage is full. Delete something from it and try again."
            "payload_too_large" -> TOO_LARGE
            "invalid_item" -> "Enzonic couldn't accept this layout. Update Home and try again."
            // A proxy may refuse a large body with a page of its own, so the status counts too.
            else -> if (reply.status == 413) TOO_LARGE else "Enzonic couldn't sync just now. Try again later."
        }
        if (reply.status in 400..499) refuse(message) else say(message)
    }

    /** Trying again at once would end the same way. */
    private fun refuse(message: String) {
        quietUntil = now() + PULL_MS
        say(message)
    }

    /**
     * A server from before this kind existed. It shares its code with other bad requests, so the message counts too.
     * A 404 that isn't about a missing item means there is no such place to sync to.
     */
    private fun unknownKind(reply: Reply) =
        (reply.status == 400 && reply.code == "validation_failed" && reply.message.orEmpty().startsWith("Invalid kind")) ||
            // Only before the first sync: one stray 404 must not stop sync for someone it already works for.
            (reply.status == 404 && reply.code != "sync_item_not_found" && file.read().sync.revision == null)

    private fun say(message: String) = current.update { it.copy(message = message, question = null) }

    suspend fun useSaved() = lock.withLock {
        val question = current.value.question ?: return@withLock
        val epoch = file.read().epoch
        current.update { it.copy(question = null) }
        // A change made while applying: try once more with the layout as it is now.
        attempt(true, FULL) {
            repeat(2) { if (apply(epoch, question.revision, question.sha, home.read(), question.doc)) return@attempt }
        }
    }

    suspend fun keepPhone() {
        var moved = false
        lock.withLock {
            val question = current.value.question ?: return@withLock
            val epoch = file.read().epoch
            current.update { it.copy(question = null) }
            attempt(true, "Couldn't reach Enzonic. Check your connection and try again.") {
                val same = look(question.revision, question.sha).status == 304
                moved = !same || !put(epoch, question.revision, local())
            }
        }
        // Saved again elsewhere since we asked: ask again rather than overwrite.
        if (moved) run(manual = true)
    }

    suspend fun deleteSaved() = lock.withLock {
        val epoch = file.read().epoch
        val failed = "Couldn't delete the saved copy. Check your connection and try again."
        attempt(true, failed) {
            repeat(3) {
                val found = session.authed("GET", PATH)
                if (found.status == 404 && found.code == "sync_item_not_found") return@attempt off(epoch, "There is no saved copy. Sync is off.")
                if (found.status != 200) return@attempt fail(epoch, found)
                val reply = session.authed("DELETE", PATH, headers = mapOf("If-Match" to "\"${found.revision}\""))
                if (reply.ok || reply.code == "sync_item_not_found") return@attempt off(epoch, "The saved copy was deleted. Sync is off.")
                if (reply.status != 412) return@attempt fail(epoch, reply)
            }
            say(failed)
        }
    }

    /** Puts back the layout from before the account's was applied. With sync on, that is then saved like any edit. */
    suspend fun undo() = lock.withLock {
        val previous = file.read().previous ?: return@withLock
        val shown = previous.copy(layout = withoutHidden(previous.layout, home.hidden()))
        attempt(true, FULL) {
            if (home.swap(home.read(), shown)) file.update { it.copy(previous = null) }
        }
    }
}
