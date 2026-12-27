package com.enzonic.home.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperCropTest {
    private val screen = 1080 to 2400
    private fun fit(width: Int, height: Int) = PhotoFit(width, height, screen.first, screen.second)

    private fun assertArea(left: Float, top: Float, width: Float, height: Float, area: PhotoArea) {
        assertEquals("left", left, area.left, 0.5f)
        assertEquals("top", top, area.top, 0.5f)
        assertEquals("width", width, area.width, 0.5f)
        assertEquals("height", height, area.height, 0.5f)
    }

    @Test fun aPhotoOfTheScreensShapeIsShownWhole() {
        assertArea(0f, 0f, 1080f, 2400f, fit(1080, 2400).area(PhotoCut()))
        assertArea(0f, 0f, 540f, 1200f, fit(540, 1200).area(PhotoCut()))
    }

    @Test fun aWidePhotoIsCutAtTheSidesAndATallOneAboveAndBelow() {
        assertArea(1325f, 0f, 1350f, 3000f, fit(4000, 3000).area(PhotoCut()))
        assertArea(0f, 1300f, 1080f, 2400f, fit(1080, 5000).area(PhotoCut()))
    }

    @Test fun thePartShownAlwaysHasTheScreensShapeAndStaysInside() {
        for ((w, h) in listOf(4000 to 3000, 3000 to 4000, 12000 to 900, 40 to 30, 1 to 1, 700 to 9000)) {
            val fit = fit(w, h)
            for (zoom in listOf(0.1f, 1f, 1.7f, MOST_ZOOM, 90f)) for (x in listOf(-3f, 0f, 0.5f, 1f, 4f)) for (y in listOf(-3f, 0.2f, 1f)) {
                val area = fit.area(PhotoCut(x, y, zoom))
                val name = "$w x $h at $x, $y, $zoom"
                assertEquals(name, 1080f / 2400f, area.width / area.height, 0.001f)
                assertTrue(name, area.left >= 0 && area.top >= 0)
                assertTrue(name, area.right <= w + 0.01f && area.bottom <= h + 0.01f)
            }
        }
    }

    @Test fun draggingMovesThePhotoWithTheFinger() {
        val fit = fit(4000, 3000)
        // Half a screen to the right shows what was half a screen further left.
        assertArea(650f, 0f, 1350f, 3000f, fit.area(fit.change(PhotoCut(), byX = 0.5f)))
        assertArea(2000f, 0f, 1350f, 3000f, fit.area(fit.change(PhotoCut(), byX = -0.5f)))
    }

    @Test fun anEdgeHoldsAndTheWayBackStartsAtOnce() {
        val fit = fit(4000, 3000)
        val edge = fit.change(PhotoCut(), byX = 30f)
        assertEquals(0f, fit.area(edge).left, 0.5f)
        assertEquals(135f, fit.area(fit.change(edge, byX = -0.1f)).left, 0.5f)
        // Nothing to move towards, up or down.
        assertEquals(PhotoCut().y, fit.change(PhotoCut(), byY = 0.4f).y, 0.001f)
    }

    @Test fun zoomingKeepsWhatIsUnderTheFingers() {
        val fit = fit(4000, 3000)
        val before = fit.area(PhotoCut())
        val after = fit.area(fit.change(PhotoCut(), zoomBy = 2f, atX = 0.25f, atY = 0.8f))
        assertEquals(before.left + 0.25f * before.width, after.left + 0.25f * after.width, 0.5f)
        assertEquals(before.top + 0.8f * before.height, after.top + 0.8f * after.height, 0.5f)
        assertEquals(before.width / 2, after.width, 0.5f)
    }

    @Test fun zoomStaysWithinItsLimits() {
        val fit = fit(3000, 4000)
        assertEquals(MOST_ZOOM, fit.change(PhotoCut(), zoomBy = 50f).zoom, 0f)
        assertEquals(1f, fit.change(PhotoCut(zoom = 2f), zoomBy = 0.01f).zoom, 0f)
        // Zooming out at a corner pulls the photo back over the bare edge.
        val corner = fit.change(PhotoCut(0f, 0f, 3f), zoomBy = 0.01f, atX = 1f, atY = 1f)
        assertTrue(fit.area(corner).let { it.left >= 0 && it.right <= 3000.01f && it.bottom <= 4000.01f })
    }

    @Test fun aPhotoIsOpenedNoLargerThanItIsOrThanItHasToBe() {
        assertEquals(800 to 600, photoSize(800, 600, 1080, 2400))
        assertEquals(1 to 1, photoSize(1, 1, 1080, 2400))
        // Twice the screen, for a photo of the screen's shape.
        val (w, h) = photoSize(4320, 9600, 1080, 2400)
        assertEquals(2160.0, w.toDouble(), 1.0)
        assertEquals(4800.0, h.toDouble(), 1.0)
    }

    @Test fun aHugePhotoStaysUnderWhatAndroidDraws() {
        for ((w, h) in listOf(60000 to 40000, 16000 to 12000, 65000 to 900, 900 to 65000, 50000 to 1)) {
            val (width, height) = photoSize(w, h, 1440, 3200)
            assertTrue("$w x $h", width >= 1 && height >= 1 && width <= w && height <= h)
            assertTrue("$w x $h", width.toLong() * height * 8 <= 100L * 1024 * 1024)
        }
    }
}
