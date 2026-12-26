package com.enzonic.home.ui.notifications

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.notifications.MediaRules
import com.enzonic.home.notifications.MediaState
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.feed.PanelNote
import com.enzonic.home.ui.home.HomeState
import com.enzonic.home.ui.rememberNotificationAccess

/** The player panel for a home page or the feed. Text takes its colour from around it, card or wallpaper. */
@Composable
fun MediaPanel(state: HomeState, modifier: Modifier) {
    val access = rememberNotificationAccess()
    val media by state.graph.notifications.media.collectAsStateWithLifecycle()
    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        val now = media
        when {
            // Beside the button a narrow panel has no room left for the sentence, so it goes above it.
            !access.granted && maxWidth < 220.dp ->
                PanelNote("Allow notification access to control music here", Modifier.fillMaxWidth(), "Allow", access.ask)
            !access.granted -> Line(
                // One grid row at large text has room for only a few words.
                if (constraints.hasBoundedHeight && maxHeight < 60.dp * LocalDensity.current.fontScale) "Music controls"
                else "Allow notification access to control music here",
            ) {
                TextButton(access.ask, colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)) {
                    Text("Allow")
                }
            }
            now == null -> Line("Nothing playing")
            else -> {
                val scale = LocalDensity.current.fontScale
                val bounded = constraints.hasBoundedHeight
                val roomy = maxWidth >= 280.dp
                // Where only one of them fits, a cover is worth more than the buttons to skip. Once a player has shown a
                // cover its place stays, or a track without one would move the buttons under the finger.
                val covers = remember(now.pkg) { booleanArrayOf(false) }
                if (now.art != null) covers[0] = true
                Player(
                    state, now,
                    art = when {
                        roomy -> if (bounded && maxHeight >= 120.dp) 64.dp else 48.dp
                        covers[0] && maxWidth >= 176.dp -> 48.dp
                        else -> null
                    },
                    skip = roomy || (!covers[0] && maxWidth >= 220.dp),
                    second = !bounded || maxHeight >= 40.dp * scale,
                    progress = bounded && maxHeight >= 104.dp,
                )
            }
        }
    }
}

@Composable
private fun Line(text: String, action: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(Glyphs.Play, null, Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        action()
    }
}

@Composable
private fun Player(state: HomeState, media: MediaState, art: Dp?, skip: Boolean, second: Boolean, progress: Boolean) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "Open ${media.appName}") {
                    state.open(state.appKey(media.pkg))
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (art != null) Artwork(media.art, art, Modifier.padding(end = 12.dp))
                Column(Modifier.weight(1f)) {
                    Text(media.heading, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (second && media.subheading.isNotEmpty()) {
                        Text(
                            media.subheading,
                            style = MaterialTheme.typography.bodySmall,
                            color = LocalContentColor.current.copy(alpha = 0.75f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Transport(media, skip)
        }
        if (progress) {
            MediaRules.fraction(rememberPosition(media), media.duration)?.let { at ->
                LinearProgressIndicator({ at }, Modifier.fillMaxWidth().padding(top = 8.dp), color = LocalContentColor.current)
            }
        }
    }
}
