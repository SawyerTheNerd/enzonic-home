package com.enzonic.home.ui

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.tanh

/**
 * The shape of the alphabet at the edge. Letters rest in equal slots; while a finger is down they swing away from the
 * edge, grow and make room for each other around it. The finger is always read against the resting slots, so the letter
 * under it never jumps because the letters moved.
 */
class AlphabetBend(val count: Int, val top: Float, val pitch: Float) {
    val height: Float get() = pitch * count

    fun rest(index: Int): Float = top + pitch * (index + 0.5f)

    fun indexAt(y: Float): Int = floor((y - top) / pitch).toInt().coerceIn(0, (count - 1).coerceAtLeast(0))

    /** How much a letter takes part, 1 under the finger and fading over a few letters. */
    fun pull(index: Int, finger: Float): Float {
        val u = (rest(index) - finger) / (pitch * REACH)
        return exp(-u * u)
    }

    /** Where a letter is drawn along the edge. */
    fun y(index: Int, finger: Float, amount: Float): Float {
        val at = rest(index)
        return at + amount * pitch * SPREAD * tanh((at - finger) / (pitch * SPREAD_REACH))
    }

    /** How far a letter stands out from the edge, as a part of the deepest bend. */
    fun out(index: Int, finger: Float, amount: Float): Float = amount * pull(index, finger)

    fun scale(index: Int, finger: Float, amount: Float): Float = 1f + amount * (GROW - 1f) * pull(index, finger)

    /** Only every nth letter is written when the slots are too small to read; every slot can still be touched. */
    fun labelStride(smallest: Float): Int = ceil(smallest / pitch).toInt().coerceAtLeast(1)

    fun isWritten(index: Int, smallest: Float, finger: Float, amount: Float): Boolean =
        index % labelStride(smallest) == 0 || (amount > 0.5f && abs(rest(index) - finger) <= pitch / 2)

    companion object {
        const val GROW = 1.9f
        private const val REACH = 2.6f
        private const val SPREAD = 1.1f
        private const val SPREAD_REACH = 1.5f

        /** The part of the height the alphabet takes. */
        const val SHARE = 0.6f

        /** Sized so the whole alphabet fits in [SHARE] of [height], and sits low where the thumb is. */
        fun fit(count: Int, height: Float, maxPitch: Float): AlphabetBend {
            val pitch = (height * SHARE / count.coerceAtLeast(1)).coerceAtMost(maxPitch).coerceAtLeast(1f)
            return AlphabetBend(count, (height - pitch * count) * 0.65f, pitch)
        }
    }
}
