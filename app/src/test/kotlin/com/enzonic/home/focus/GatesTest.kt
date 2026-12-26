package com.enzonic.home.focus

import com.enzonic.home.data.HomeJson
import com.enzonic.home.model.AppKey
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class GatesTest {
    private val now = LocalDateTime.parse("2026-12-21T10:00").atZone(ZoneId.of("UTC"))
    private val app = AppKey("a", "a.Main")
    private val exempt = setOf("home", "dialer")
    private val minute = 60_000L
    private val all = FocusConfig(
        locked = setOf(app),
        modes = listOf(FocusMode("m", "M")),
        on = ManualOn("m"),
        limits = listOf(AppLimit(app, 45)),
    )

    private fun reasons(config: FocusConfig, key: AppKey = app, used: Long? = 45 * minute, exempt: Set<String>? = this.exempt) =
        gateReasons(config, key, now, used, exempt)

    @Test fun lockedThenFocusThenLimit() {
        assertEquals(listOf(GateReason.LOCKED, GateReason.FOCUS, GateReason.LIMIT), reasons(all))
    }

    @Test fun renamedOrUnnamedActivityIsStillTheSameApp() {
        assertEquals(reasons(all), reasons(all, AppKey("a", "")))
        assertEquals(listOf(GateReason.FOCUS), reasons(all, AppKey("a", "a.Main", 10), used = null))
    }

    @Test fun allowedAndExemptAppsAreNotPaused() {
        val allowed = all.copy(locked = emptySet(), limits = emptyList(), modes = listOf(FocusMode("m", "M", allowed = setOf(app))))
        assertEquals(emptyList<GateReason>(), reasons(allowed, AppKey("a", "other")))
        val dialer = AppKey("dialer", "D")
        val config = all.copy(locked = setOf(dialer), limits = listOf(AppLimit(dialer, 1)))
        assertEquals(listOf(GateReason.LOCKED), reasons(config, dialer))
    }

    @Test fun onlyLocksApplyUntilExemptAppsAreKnown() {
        assertEquals(listOf(GateReason.LOCKED), reasons(all, exempt = null))
    }

    @Test fun limitIsReachedAtTheMinute() {
        val config = FocusConfig(limits = listOf(AppLimit(app, 45)))
        assertEquals(emptyList<GateReason>(), reasons(config, used = 45 * minute - 1))
        assertEquals(listOf(GateReason.LIMIT), reasons(config, used = 45 * minute))
        assertEquals(emptyList<GateReason>(), reasons(config, used = null))
    }

    @Test fun fiveMoreCountsFromWhatWasUsedAndOnlyToday() {
        val config = FocusConfig(limits = listOf(AppLimit(app, 45)))
        val more = fiveMore(config, app, 60 * minute, "2026-12-21")
        assertEquals(emptyList<GateReason>(), reasons(more, used = 64 * minute))
        assertEquals(listOf(GateReason.LIMIT), reasons(more, used = 65 * minute))
        val stale = fiveMore(config, app, 60 * minute, "2026-12-20")
        assertEquals(listOf(GateReason.LIMIT), reasons(stale, used = 60 * minute))
        assertEquals(emptyList<GateReason>(), reasons(ignoreToday(more, app, "2026-12-21"), used = 500 * minute))
    }

    @Test fun oldFileWithOnlyHiddenAndLockedStillLoads() {
        val old = """{"hidden":[{"pkg":"h","cls":"H"}],"locked":[{"pkg":"a","cls":"a.Main","user":0}]}"""
        val config = HomeJson.decodeFromString(FocusConfig.serializer(), old)
        assertEquals(setOf(AppKey("h", "H")), config.hidden)
        assertEquals(setOf(app), config.locked)
        assertEquals(PresetModes, config.modes)
    }

    @Test fun savedConfigComesBackTheSame() {
        val config = all.copy(modes = emptyList(), offUntil = mapOf("m" to 5L), passes = listOf(LimitPass("a", 0, "2026-12-21", 1)))
        val text = HomeJson.encodeToString(FocusConfig.serializer(), config)
        assertEquals(config, HomeJson.decodeFromString(FocusConfig.serializer(), text))
    }
}
