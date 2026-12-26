package com.enzonic.home.focus

import com.enzonic.home.model.AppKey
import java.time.ZonedDateTime

private const val MINUTE = 60_000L

/**
 * Everything that stands between the user and [key], in the order Home asks.
 *
 * [exempt] are packages that are never paused or limited. Null while they are still being looked up,
 * and then only locks apply. [usedToday] is null when it is not known.
 */
fun gateReasons(config: FocusConfig, key: AppKey, now: ZonedDateTime, usedToday: Long?, exempt: Set<String>?): List<GateReason> =
    buildList {
        if (config.locked.covers(key)) add(GateReason.LOCKED)
        if (exempt == null || key.pkg in exempt) return@buildList
        val active = activeMode(config, now)
        if (active != null && !active.mode.allowed.covers(key)) add(GateReason.FOCUS)
        if (limitReached(config, key, now.toLocalDate().toString(), usedToday)) add(GateReason.LIMIT)
    }

private fun limitReached(config: FocusConfig, key: AppKey, day: String, used: Long?): Boolean {
    val limit = config.limitFor(key) ?: return false
    if (used == null) return false
    val pass = config.passFor(key, day)
    if (pass?.ignored == true) return false
    return used >= maxOf(limit.minutes * MINUTE, pass?.allowed ?: 0)
}

private fun FocusConfig.passFor(key: AppKey, day: String) =
    passes.firstOrNull { it.pkg == key.pkg && it.user == key.user && it.day == day }

/** Passes from earlier days are dropped on the way. */
private fun FocusConfig.withPass(pass: LimitPass) = copy(
    passes = passes.filter { it.day == pass.day && !(it.pkg == pass.pkg && it.user == pass.user) } + pass,
)

/** Five more minutes of use from where it is now, however far past the limit that is. */
fun fiveMore(config: FocusConfig, key: AppKey, used: Long, day: String) =
    config.withPass(LimitPass(key.pkg, key.user, day, allowed = used + 5 * MINUTE))

fun ignoreToday(config: FocusConfig, key: AppKey, day: String) =
    config.withPass(LimitPass(key.pkg, key.user, day, ignored = true))
