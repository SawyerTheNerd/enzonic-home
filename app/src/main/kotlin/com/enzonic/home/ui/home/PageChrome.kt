package com.enzonic.home.ui.home

import android.animation.ValueAnimator
import android.app.WallpaperManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.enzonic.home.ui.theme.LocalLook

/** Home's own "no motion" or Android's "remove animations". */
@Composable
fun motionOff(): Boolean = LocalLook.current.choice.motion.speed == 0f || !ValueAnimator.areAnimatorsEnabled()

/** Slides the wallpaper along with the pages. When [on] is false it rests in the middle. */
@Composable
fun WallpaperScroll(pager: PagerState, slots: PageSlots, on: Boolean) {
    val view = LocalView.current
    // Sent again when Home comes back to the front, because another app may have moved the wallpaper.
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(pager, slots, on, focused) {
        val wallpaper = WallpaperManager.getInstance(view.context)
        snapshotFlow { if (on) slots.wallpaperX(pager.currentPage + pager.currentPageOffsetFraction) else 0.5f }.collect { x ->
            val token = view.windowToken ?: return@collect
            runCatching {
                wallpaper.setWallpaperOffsetSteps(1f / (slots.pages - 1).coerceAtLeast(1), 1f)
                wallpaper.setWallpaperOffsets(token, x, 0.5f)
            }
        }
    }
}

/** Hides the status bar while [hide]; a swipe from the top still shows it for a moment. */
@Composable
fun HiddenStatusBar(state: HomeState, hide: Boolean) {
    val view = LocalView.current
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(hide, focused) {
        val bars = WindowCompat.getInsetsController(state.activity.window, view)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hide) bars.hide(WindowInsetsCompat.Type.statusBars()) else bars.show(WindowInsetsCompat.Type.statusBars())
    }
}

/** Soft shade behind the top and bottom of Home, for wallpapers that swallow text there. */
@Composable
fun EdgeShadows(top: Boolean, bottom: Boolean) {
    if (!top && !bottom) return
    // Dark behind light text and light behind dark text.
    val shade = if (LocalLook.current.onBackdrop.luminance() > 0.5f) Color.Black else Color.White
    val strong = shade.copy(alpha = 0.5f)
    Box(Modifier.fillMaxSize()) {
        if (top) Box(Modifier.fillMaxWidth().height(140.dp).background(Brush.verticalGradient(listOf(strong, Color.Transparent))))
        if (bottom) {
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(180.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, strong))),
            )
        }
    }
}
