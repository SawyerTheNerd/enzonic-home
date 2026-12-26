package com.enzonic.home.settings

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.enzonic.home.graph
import com.enzonic.home.model.LaunchEffect
import com.enzonic.home.model.Motion
import com.enzonic.home.ui.ActionRow
import com.enzonic.home.ui.ChoiceRow
import com.enzonic.home.ui.Edge
import com.enzonic.home.ui.Glyphs
import com.enzonic.home.ui.SectionTitle
import com.enzonic.home.ui.SliderRow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun MotionSettings(host: SettingsActivity) {
    val graph = host.graph
    val appearance by graph.appearance.state.collectAsStateWithLifecycle()
    val motion = appearance.motion
    fun edit(change: (Motion) -> Motion) = graph.appearance.update { it.copy(motion = change(it.motion)) }

    if (!ValueAnimator.areAnimatorsEnabled()) {
        Text(
            "Animations are turned off on this phone, so Home doesn't move whatever is chosen here.",
            Modifier.padding(horizontal = Edge, vertical = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    SliderRow(
        "Time movements take", motion.speed, 0f..2f, steps = 7,
        name = { if (it == 0f) "No movement" else "${(it * 100).roundToInt()}%" },
    ) { speed -> edit { it.copy(speed = (speed * 4).roundToInt() / 4f) } }
    SpeedTryOut(motion.speed)

    SectionTitle("Opening apps")
    if (motion.speed == 0f) {
        Text(
            "Apps open without an effect while movement is off.",
            Modifier.padding(horizontal = Edge, vertical = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
        return
    }
    val note = when (motion.launch) {
        LaunchEffect.PHONE -> "The phone decides how apps open"
        else -> "Android times this effect itself"
    }
    ChoiceRow("Effect", LaunchEffect.entries, motion.launch, { it.title }, note) { e -> edit { it.copy(launch = e) } }
    if (motion.launch != LaunchEffect.PHONE) TryOut(motion.launch)
}

/** A panel coming up the way Home's own panels do, at the chosen speed. */
@Composable
private fun SpeedTryOut(speed: Float) {
    val shown = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    ActionRow("Try the speed", icon = Glyphs.Play) {
        scope.launch {
            shown.snapTo(0f)
            if (speed == 0f) shown.snapTo(1f) else shown.animateTo(1f, tween((350 * speed).roundToInt()))
        }
    }
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.padding(horizontal = Edge, vertical = 8.dp).fillMaxWidth().height(96.dp)
            .clip(RoundedCornerShape(16.dp)).background(colors.surfaceContainer).clearAndSetSemantics {},
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { translationY = (1f - shown.value) * size.height }
            .padding(12.dp).clip(RoundedCornerShape(12.dp)).background(colors.primaryContainer))
    }
}

/** A drawing of the effect. No app is opened. */
@Composable
private fun TryOut(effect: LaunchEffect) {
    val shown = remember(effect) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    ActionRow("Try it", icon = Glyphs.Play) {
        scope.launch {
            shown.snapTo(0f)
            if (effect == LaunchEffect.NONE) shown.snapTo(1f) else shown.animateTo(1f, tween(350))
            kotlinx.coroutines.delay(700)
            shown.snapTo(0f)
        }
    }
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.padding(horizontal = Edge, vertical = 8.dp).fillMaxWidth().height(220.dp).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.width(120.dp).height(220.dp).clip(RoundedCornerShape(16.dp)).background(colors.surfaceContainer)) {
            Box(Modifier.padding(16.dp).size(28.dp).clip(RoundedCornerShape(8.dp)).background(colors.primary).align(Alignment.BottomStart))
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val at = shown.value
                    alpha = if (at == 0f) 0f else if (effect == LaunchEffect.FADE) at else 1f
                    when (effect) {
                        LaunchEffect.REVEAL -> {
                            // Grows out of the square in the corner.
                            transformOrigin = TransformOrigin(0.25f, 0.87f)
                            scaleX = 0.23f + 0.77f * at
                            scaleY = 0.13f + 0.87f * at
                        }
                        LaunchEffect.RISE -> translationY = (1f - at) * size.height
                        else -> Unit
                    }
                }.background(colors.primaryContainer),
            )
        }
    }
}
