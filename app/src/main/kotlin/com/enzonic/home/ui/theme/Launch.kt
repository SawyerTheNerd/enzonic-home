package com.enzonic.home.ui.theme

import android.app.ActivityOptions
import android.graphics.Rect
import android.os.Bundle
import android.view.View
import com.enzonic.home.model.LaunchEffect
import com.enzonic.home.model.Motion

/** The effect to open apps with: none when Home's movements are turned off. */
val Motion.opening get() = if (speed == 0f) LaunchEffect.NONE else launch

/**
 * The options that make an app open with [effect], or null to leave it to the phone. [bounds] is what was touched, in window
 * pixels (Compose's `boundsInWindow`), and [view] any view of that window. Android times these itself.
 */
fun launchOptions(effect: LaunchEffect, view: View, bounds: Rect?): Bundle? {
    val at = IntArray(2).also(view::getLocationInWindow)
    return when (effect) {
        LaunchEffect.PHONE -> null
        LaunchEffect.REVEAL -> bounds?.let {
            ActivityOptions.makeClipRevealAnimation(view, it.left - at[0], it.top - at[1], it.width(), it.height())
        }
        // A thin strip along the bottom edge, so the app grows upwards from it.
        LaunchEffect.RISE -> ActivityOptions.makeScaleUpAnimation(view, 0, (view.height - 1).coerceAtLeast(0), view.width, 1)
        LaunchEffect.FADE -> ActivityOptions.makeCustomAnimation(view.context, android.R.anim.fade_in, android.R.anim.fade_out)
        LaunchEffect.NONE -> ActivityOptions.makeCustomAnimation(view.context, 0, 0)
    }?.toBundle()
}
