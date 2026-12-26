package com.enzonic.home.widgets

import kotlinx.serialization.Serializable

/** A widget id held while Android asks whether another app's widget may be added. [at] is when it was reserved. */
@Serializable
data class ReservedWidget(val widgetId: Int, val at: Long)

/** How long an unanswered question keeps its id, so that one nobody comes back to doesn't hold it forever. */
private const val WAIT_MS = 24 * 60 * 60 * 1000L

/** The ones that may still be answered. A time in the future means the clock moved, and counts as old. */
fun stillWaiting(reserved: List<ReservedWidget>, now: Long): List<ReservedWidget> =
    reserved.filter { now - it.at in 0..WAIT_MS }
