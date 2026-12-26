package com.enzonic.home.ui

import android.content.res.Configuration
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.enzonic.home.ui.theme.Ink
import com.enzonic.home.ui.theme.LocalLook

/**
 * Reports a long press on anything, including content that handles its own touches, such as Android widgets.
 * It only watches; whoever reacts has to take over the rest of the gesture.
 */
@Composable
fun Modifier.onHold(action: () -> Unit): Modifier {
    val current by rememberUpdatedState(action)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val released = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                var waiting = true
                while (waiting) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                    waiting = change != null && change.pressed &&
                        (change.position - down.position).getDistance() <= viewConfiguration.touchSlop
                }
                true
            }
            if (released == null) current()
        }
    }
}

/** Where every page, list and sheet starts its text. */
val Edge = 24.dp

/** Stops taps from reaching what is behind, and closes on a tap outside. */
@Composable
fun Scrim(onDismiss: () -> Unit, modifier: Modifier = Modifier, color: Color = Ink.copy(alpha = 0.55f)) {
    val dismiss by rememberUpdatedState(onDismiss)
    Box(modifier.fillMaxSize().background(color).pointerInput(Unit) { detectTapGestures { dismiss() } })
}

/** A panel that rises from the bottom over the home pages. */
@Composable
fun BottomPanel(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Scrim(onDismiss)
        Surface(
            Modifier.widthIn(max = 600.dp).fillMaxWidth().pointerInput(Unit) { detectTapGestures { } },
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding().padding(vertical = 16.dp),
                content = content,
            )
        }
    }
}

/** A tappable line: icon, title, optional detail and something at the end. */
@Composable
fun ActionRow(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    detail: String? = null,
    tint: Color = LocalContentColor.current,
    enabled: Boolean = true,
    horizontal: Dp = Edge,
    trailing: @Composable RowScope.() -> Unit = {},
    onClick: (() -> Unit)?,
) {
    Row(
        modifier.landing(title).fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 52.dp).padding(horizontal = horizontal, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(22.dp), tint = tint)
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = tint)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        trailing()
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier.landing(text, section = true).fillMaxWidth().padding(start = Edge, end = 12.dp, top = 24.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        action()
    }
}

/** The top of a full-screen page: back button and actions, with the title large below where there is room for it. */
@Composable
fun PageHeader(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    val tall = LocalConfiguration.current.screenHeightDp >= 560
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            GlyphButton(Glyphs.Back, "Back", onBack)
            if (tall) Spacer(Modifier.weight(1f)) else PageTitle(title, Modifier.weight(1f).padding(horizontal = 8.dp), large = false)
            actions()
        }
        if (tall) PageTitle(title, Modifier.padding(start = Edge, end = Edge, top = 20.dp, bottom = 12.dp), large = true)
    }
}

@Composable
private fun PageTitle(text: String, modifier: Modifier, large: Boolean) = Text(
    text,
    modifier.semantics { heading() },
    style = if (large) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleLarge,
    maxLines = if (large) 2 else 1,
    overflow = TextOverflow.Ellipsis,
)

@Composable
fun GlyphButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    IconButton(onClick, modifier, enabled = enabled) { Icon(icon, label, Modifier.size(22.dp)) }
}

/** Shown when a feature has nothing to show, or needs a permission first. */
@Composable
fun EmptyNote(text: String, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 16.dp)) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            // Also shown straight on the wallpaper, where the surface colours can't be read.
            color = LocalContentColor.current.copy(alpha = 0.8f),
        )
        Spacer(Modifier.height(12.dp))
        action()
    }
}

/** Takes taps without the ripple, for content drawn straight on the wallpaper. */
@Composable
fun Modifier.quietClick(label: String? = null, onClick: () -> Unit): Modifier =
    clickable(interactionSource = null, indication = null, onClickLabel = label, onClick = onClick)

@Composable
fun FullPage(content: @Composable BoxScope.() -> Unit) {
    DialogBarIcons()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Box(Modifier.fillMaxSize(), content = content) }
}

/** A dialog is a window of its own and would keep white bar icons on a light page. Does nothing outside a dialog. */
@Composable
fun DialogBarIcons(status: Boolean = true, statusDark: Boolean = !LocalLook.current.dark) {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    val dark = LocalLook.current.dark
    SideEffect {
        WindowCompat.getInsetsController(window, window.decorView).run {
            if (status) isAppearanceLightStatusBars = statusDark
            isAppearanceLightNavigationBars = !dark
        }
    }
}

/** Dark or light status and navigation bar icons, whatever the phone's own theme is. */
@Composable
fun BarIcons(dark: Boolean, navigation: Boolean = dark) {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window, dark, navigation) {
        fun paint() {
            WindowCompat.getInsetsController(window, window.decorView).run {
                isAppearanceLightStatusBars = dark
                isAppearanceLightNavigationBars = navigation
            }
        }
        // `enableEdgeToEdge` leaves a hidden view behind that puts the phone's own light or dark back whenever Android
        // hands out the configuration again. This one comes after it, so what the page needs is said last.
        val decor = window.decorView as? ViewGroup
        val last = object : View(window.context) {
            override fun onConfigurationChanged(newConfig: Configuration) {
                super.onConfigurationChanged(newConfig)
                paint()
            }
        }
        last.visibility = View.GONE
        decor?.addView(last)
        paint()
        // Posted, because taking a view out while Android is detaching the window crashes.
        onDispose { decor?.post { decor.removeView(last) } }
    }
}
