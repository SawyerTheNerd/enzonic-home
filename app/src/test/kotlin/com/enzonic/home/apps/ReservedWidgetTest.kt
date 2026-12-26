package com.enzonic.home.apps

import com.enzonic.home.widgets.ReservedWidget
import com.enzonic.home.widgets.stillWaiting
import org.junit.Test
import org.junit.Assert.assertEquals

class ReservedWidgetTest {
    @Test
    fun oldAndFutureReservationsStopWaiting() {
        val day = 24 * 60 * 60 * 1000L
        val now = 10 * day
        val reserved = listOf(
            ReservedWidget(1, now),
            ReservedWidget(2, now - day),
            ReservedWidget(3, now - day - 1),
            ReservedWidget(4, now + 1),
        )
        assertEquals(listOf(1, 2), stillWaiting(reserved, now).map { it.widgetId })
    }
}
