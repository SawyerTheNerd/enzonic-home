package com.enzonic.home.ui.notifications

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.enzonic.home.apps.PackageKey
import com.enzonic.home.model.AppKey
import com.enzonic.home.notifications.MediaRules
import com.enzonic.home.notifications.MediaState
import com.enzonic.home.ui.GlyphButton
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.home.HomeState
import kotlinx.coroutines.delay

/**
 * The key to gate and open [pkg] with. A locked activity comes first, so an app with two icons
 * can't be reached around its lock.
 */
internal fun HomeState.appKey(pkg: PackageKey): AppKey =
    graph.focus.config.value.locked.firstOrNull { it.pkg == pkg.pkg && it.user == pkg.user }
        ?: graph.apps.apps.value?.firstOrNull { it.key.pkg == pkg.pkg && it.key.user == pkg.user }?.key
        ?: AppKey(pkg.pkg, "", pkg.user)

internal val MediaState.heading: String
    get() = when {
        masked -> appName
        title.isNotEmpty() -> title
        else -> appName
    }

internal val MediaState.subheading: String
    get() = when {
        masked -> "Content hidden"
        artist.isNotEmpty() -> artist
        title.isNotEmpty() -> appName
        else -> ""
    }

@Composable
internal fun Artwork(art: Bitmap?, size: Dp, modifier: Modifier = Modifier) {
    val shape = modifier.size(size).clip(MaterialTheme.shapes.small)
    if (art != null) {
        val image = remember(art) { art.asImageBitmap() }
        Image(image, null, shape, contentScale = ContentScale.Crop)
    } else {
        Box(shape.background(LocalContentColor.current.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
            Icon(Glyphs.Play, null, Modifier.size(20.dp))
        }
    }
}

/** Previous, play or pause, next. Only what the player supports can be pressed. */
@Composable
internal fun Transport(media: MediaState, skip: Boolean = true) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        fun act(block: android.media.session.MediaController.TransportControls.() -> Unit) {
            runCatching { media.controls?.block() }
        }
        if (skip) GlyphButton(Glyphs.Previous, "Previous", { act { skipToPrevious() } }, enabled = media.canPrevious)
        GlyphButton(
            if (media.playing) Glyphs.Pause else Glyphs.Play,
            if (media.playing) "Pause" else "Play",
            { act { if (media.playing) pause() else play() } },
            enabled = media.canToggle,
        )
        if (skip) GlyphButton(Glyphs.Next, "Next", { act { skipToNext() } }, enabled = media.canNext)
    }
}

/** Where the track is now, moving once a second while it plays and Home can be seen. */
@Composable
internal fun rememberPosition(media: MediaState): Long {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(SystemClock.elapsedRealtime(), media.playing, media.updatedAt, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            do {
                value = SystemClock.elapsedRealtime()
                delay(1000)
            } while (media.playing)
        }
    }
    return MediaRules.position(media.position, media.updatedAt, media.speed, now, media.duration, media.playing)
}
