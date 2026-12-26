package com.enzonic.home.notifications

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.graphics.drawable.toBitmap
import com.enzonic.home.apps.PackageKey
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

/** What is playing, or was last. [position] was measured at [updatedAt], in time since boot. */
data class MediaState(
    val pkg: PackageKey,
    val appName: String,
    val title: String,
    val artist: String,
    val art: Bitmap?,
    val playing: Boolean,
    val position: Long,
    val updatedAt: Long,
    val speed: Float,
    val duration: Long,
    val canPrevious: Boolean,
    val canToggle: Boolean,
    val canNext: Boolean,
    val canSeek: Boolean,
    /** The player is a locked app, so what it plays is not shown. */
    val masked: Boolean,
    val controls: MediaController.TransportControls?,
)

object MediaRules {
    /** The session that is playing, else the one Android ranks first, which is the most recent. */
    fun <T> pick(sessions: List<T>, playing: (T) -> Boolean): T? = sessions.firstOrNull(playing) ?: sessions.firstOrNull()

    fun position(position: Long, updatedAt: Long, speed: Float, now: Long, duration: Long, playing: Boolean): Long {
        val moved = if (playing && updatedAt > 0) ((now - updatedAt) * speed).toLong() else 0
        val at = (position + moved).coerceAtLeast(0)
        return if (duration > 0) at.coerceAtMost(duration) else at
    }

    /** Null when the length is unknown, such as a live stream. */
    fun fraction(position: Long, duration: Long): Float? =
        if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else null
}

/** The phone's media sessions, again each time one of them changes. Listens only while collected. */
internal fun mediaSessions(context: Context, onMetadata: (MediaController) -> Unit): Flow<List<MediaController>> = callbackFlow {
    val manager = context.getSystemService(MediaSessionManager::class.java)
    val component = ComponentName(context, NotificationListener::class.java)
    // Everything below runs on the main thread, so the list needs no lock.
    val main = Handler(Looper.getMainLooper())
    var watched = emptyList<MediaController>()
    val callbacks = mutableListOf<Pair<MediaController, MediaController.Callback>>()
    fun unwatch() {
        callbacks.forEach { (c, callback) -> runCatching { c.unregisterCallback(callback) } }
        callbacks.clear()
    }
    fun watch(list: List<MediaController>) {
        unwatch()
        watched = list
        list.forEach { c ->
            val callback = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) {
                    trySend(watched)
                }

                override fun onMetadataChanged(metadata: MediaMetadata?) {
                    // The cover can arrive after the title, at the same size.
                    onMetadata(c)
                    trySend(watched)
                }

                override fun onSessionDestroyed() {
                    // A dead session must not stand in front of one that is still there.
                    watched = watched.filterNot { it === c }
                    trySend(watched)
                }
            }
            runCatching {
                c.registerCallback(callback, main)
                callbacks.add(c to callback)
            }
        }
        trySend(list)
    }
    val changed = MediaSessionManager.OnActiveSessionsChangedListener { watch(it.orEmpty()) }
    main.post {
        runCatching {
            manager.addOnActiveSessionsChangedListener(changed, component, main)
            watch(manager.getActiveSessions(component))
        }.onFailure {
            Log.w("Media", "Could not read media sessions", it)
            trySend(emptyList())
        }
    }
    awaitClose {
        main.post {
            runCatching { manager.removeOnActiveSessionsChangedListener(changed) }
            unwatch()
        }
    }
}.conflate()

private const val ART_PX = 256

/** The picture on a notification. Each read makes a new [icon] of it, so what tells two apart is when it was posted. */
internal class Picture(val icon: Icon, private val key: String, private val posted: Long) {
    override fun equals(other: Any?) = other is Picture && other.key == key && other.posted == posted
    override fun hashCode() = 31 * key.hashCode() + posted.hashCode()
}

/** Turns a session into [MediaState]. Keeps the last artwork so it is only scaled when the track changes. */
internal class MediaReader(private val context: Context) {
    private var artOf: String? = null
    private var art: Bitmap? = null
    private var coverOf: Picture? = null
    private var cover: Bitmap? = null

    /** A player sent new metadata, so scale its artwork again. */
    @Volatile
    var stale = false

    /** [picture] is the one on the player's notification, for the players that put the cover only there. */
    fun read(controller: MediaController, pkg: PackageKey, appName: String, masked: Boolean, picture: Picture?): MediaState? = runCatching {
        val data = controller.metadata
        val playback = controller.playbackState
        if (data == null && playback == null) return null
        fun text(vararg keys: String) =
            keys.firstNotNullOfOrNull { data?.getText(it)?.toString()?.takeIf(String::isNotBlank) }.orEmpty()
        val title = text(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        val artist = text(
            MediaMetadata.METADATA_KEY_ARTIST,
            MediaMetadata.METADATA_KEY_ALBUM_ARTIST,
            MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE,
        )
        val actions = playback?.actions ?: 0
        fun can(action: Long) = actions and action != 0L
        MediaState(
            pkg = pkg,
            appName = appName,
            title = if (masked) "" else title,
            artist = if (masked) "" else artist,
            // A broken cover costs the picture, not the whole player.
            art = if (masked) null else {
                runCatching { data?.let { artwork(it, "$pkg|$title|$artist") } }.getOrNull()
                    ?: runCatching { picture?.let(::drawn) }.getOrNull()
            },
            playing = playback?.state == PlaybackState.STATE_PLAYING,
            position = playback?.position ?: 0,
            updatedAt = playback?.lastPositionUpdateTime ?: 0,
            speed = playback?.playbackSpeed ?: 0f,
            duration = data?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0,
            canPrevious = can(PlaybackState.ACTION_SKIP_TO_PREVIOUS),
            canToggle = can(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE),
            canNext = can(PlaybackState.ACTION_SKIP_TO_NEXT),
            canSeek = can(PlaybackState.ACTION_SEEK_TO),
            masked = masked,
            controls = controller.transportControls,
        )
    }.getOrNull()

    private fun artwork(data: MediaMetadata, track: String): Bitmap? {
        val source = data.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: data.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: data.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        if (source == null) return null
        val id = "$track|${data.getText(MediaMetadata.METADATA_KEY_ALBUM)}|${source.width}x${source.height}"
        if (stale || id != artOf) {
            stale = false
            art = small(source)
            artOf = id
        }
        return art
    }

    private fun drawn(picture: Picture): Bitmap? {
        if (picture != coverOf) {
            coverOf = picture
            cover = null
            cover = picture.icon.loadDrawable(context)?.takeIf { it.intrinsicWidth > 0 && it.intrinsicHeight > 0 }?.let { small(it.toBitmap()) }
        }
        return cover
    }

    private fun small(source: Bitmap): Bitmap {
        val scale = ART_PX.toFloat() / maxOf(source.width, source.height)
        return if (scale >= 1) source else Bitmap.createScaledBitmap(
            source,
            (source.width * scale).toInt().coerceAtLeast(1),
            (source.height * scale).toInt().coerceAtLeast(1),
            true,
        )
    }
}
