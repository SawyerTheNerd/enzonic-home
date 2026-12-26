package com.enzonic.home.ui.home

import androidx.compose.ui.geometry.Offset
import com.enzonic.home.model.Gesture
import org.junit.Assert.assertEquals
import org.junit.Test

class TwoFingersTest {
    private val start = TwoFingers(Offset(300f, 1000f), Offset(700f, 1000f))
    private fun ends(ax: Int, ay: Int, bx: Int, by: Int) =
        TwoFingers(Offset(ax.toFloat(), ay.toFloat()), Offset(bx.toFloat(), by.toFloat())).since(start, 150f)

    @Test fun `each gesture is told apart`() {
        assertEquals(null, ends(310, 990, 690, 1010))
        assertEquals(Gesture.TWO_UP, ends(300, 800, 700, 790))
        assertEquals(Gesture.TWO_DOWN, ends(310, 1200, 690, 1200))
        assertEquals(Gesture.PINCH_IN, ends(400, 1000, 600, 1000))
        assertEquals(Gesture.PINCH_OUT, ends(200, 1000, 800, 1000))
        // Screen y points down, so the right finger going down is clockwise.
        assertEquals(Gesture.TWIST_RIGHT, ends(330, 860, 670, 1140))
        assertEquals(Gesture.TWIST_LEFT, ends(330, 1140, 670, 860))
    }

    @Test fun `a twist whose fingers draw together is not a pinch`() {
        // Straight across instead of along a circle: at first 34 degrees round and 130 px closer.
        fun at(ax: Float, ay: Float, bx: Float, by: Float) = TwoFingers(Offset(ax, ay), Offset(bx, by)).since(start, 100f)
        assertEquals(null, at(388f, 925f, 612f, 1075f))
        assertEquals(Gesture.TWIST_RIGHT, at(400f, 910f, 600f, 1090f))
        // A pinch that turns a little stays a pinch.
        assertEquals(Gesture.PINCH_IN, at(420f, 985f, 580f, 1015f))
    }

    @Test fun `a turn past the half circle is still a small turn`() {
        val a = TwoFingers(Offset(700f, 1001f), Offset(300f, 1000f))
        assertEquals(null, TwoFingers(Offset(700f, 999f), Offset(300f, 1000f)).since(a, 150f))
    }
}
