package com.enzonic.home.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.kxml2.io.KXmlParser
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader

class IconsTest {
    private fun parser(xml: String): XmlPullParser = KXmlParser().apply { setInput(StringReader(xml)) }

    @Test
    fun componentNamesAreReadWithTheirShorthand() {
        assertEquals("a.b/a.b.Main", componentKey("ComponentInfo{a.b/a.b.Main}"))
        assertEquals("a.b/a.b.Main", componentKey("ComponentInfo{a.b/.Main}"))
        assertNull(componentKey("ComponentInfo{a.b}"))
        assertNull(componentKey("ComponentInfo{/x}"))
        assertNull(componentKey(":CALENDAR"))
        assertNull(componentKey(null))
    }

    @Test
    fun appFilterGivesIconsCalendarsAndDressing() {
        val filter = parseAppFilter(
            parser(
                """
                <resources>
                  <iconback img1="back_a" img2="back_b"/>
                  <iconmask img1="mask"/>
                  <iconupon img1="upon"/>
                  <scale factor="0.8"/>
                  <item component="ComponentInfo{a.b/.Main}" drawable="one"/>
                  <item component="ComponentInfo{a.b/.Main}" drawable="second_is_ignored"/>
                  <item component=":BROWSER" drawable="browser"/>
                  <item component="ComponentInfo{c.d/c.d.Other}"/>
                  <calendar component="ComponentInfo{cal/cal.Main}" prefix="cal_"/>
                </resources>
                """,
            ),
        )
        assertEquals(mapOf("a.b/a.b.Main" to "one"), filter.icons)
        assertEquals(mapOf("cal/cal.Main" to "cal_"), filter.calendars)
        assertEquals(listOf("back_a", "back_b"), filter.backs)
        assertEquals(listOf("mask"), filter.masks)
        assertEquals(listOf("upon"), filter.upons)
        assertEquals(0.8f, filter.scale)
        assertEquals(true, filter.dresses)
    }

    @Test
    fun aBadScaleIsIgnored() {
        assertEquals(1f, parseAppFilter(parser("<resources><scale factor=\"big\"/></resources>")).scale)
        assertEquals(1f, parseAppFilter(parser("<resources><scale factor=\"-1\"/></resources>")).scale)
        assertEquals(false, parseAppFilter(parser("<resources/>")).dresses)
    }

    @Test
    fun aBrokenFileKeepsWhatCameBeforeTheMistake() {
        val xml = "<resources><item component=\"ComponentInfo{a/a.M}\" drawable=\"one\"/><item component=\"Co"
        assertEquals(mapOf("a/a.M" to "one"), parseAppFilter(parser(xml)).icons)
    }

    @Test
    fun drawableListIsGroupedByCategory() {
        val xml = """
            <resources>
              <item drawable="loose"/>
              <category title="Google"/>
              <item drawable="mail"/><item drawable="mail"/><item drawable="maps"/>
              <category title="Empty"/>
            </resources>
        """
        assertEquals(
            listOf(PackSection("", listOf("loose")), PackSection("Google", listOf("mail", "maps"))),
            parseDrawableList(parser(xml)),
        )
    }

    @Test
    fun searchMatchesEveryWordOnce() {
        val sections = listOf(PackSection("A", listOf("google_mail", "maps")), PackSection("B", listOf("google_mail", "mail_old")))
        assertEquals(sections, searchDrawables(sections, "  "))
        assertEquals(listOf(PackSection("", listOf("google_mail"))), searchDrawables(sections, "Mail goo"))
        assertEquals(emptyList<PackSection>(), searchDrawables(sections, "zzz"))
    }

    @Test
    fun dominantColourPrefersTheHueOverGreyAndClearPixels() {
        val red = 0xFFFF0000.toInt()
        val white = 0xFFFFFFFF.toInt()
        val clear = 0x0000FF00
        assertEquals(red, dominantColour(intArrayOf(white, white, white, red, clear, clear)))
        assertEquals(white, dominantColour(intArrayOf(white, white, clear)))
        assertNull(dominantColour(intArrayOf(clear, clear)))
    }

    @Test
    fun aPictureIsShrunkToItsShorterSideAndCutSquare() {
        assertEquals(PictureCut(341, 256, 42, 0, 256), pictureCut(4000, 3000, 256))
        assertEquals(PictureCut(64, 48, 8, 0, 48), pictureCut(64, 48, 256))
    }

    @Test
    fun aLongThinPictureIsCutToItsMiddle() {
        assertEquals(PictureCut(100, 100000, 0, 49950, 100), pictureCut(100, 100000, 256))
        assertEquals(PictureCut(256000, 256, 127872, 0, 256), pictureCut(10_000_000, 10_000, 256))
    }

    @Test
    fun aStyleWithNothingLeftIsDroppedAndItsPictureFreed() {
        val (named, none) = OwnStyles().change("a") { it.copy(name = "Mine") }
        assertNull(none)
        val (pictured, _) = named.change("a") { it.withPicture("1.png") }
        val (replaced, unused) = pictured.change("a") { it.withPackIcon("pack", "mail") }
        assertEquals("1.png", unused)
        assertEquals(OwnStyle(name = "Mine", pack = "pack", drawable = "mail"), replaced.entries["a"])
        val (reset, _) = replaced.change("a") { OwnStyle() }
        assertEquals(emptyMap<String, OwnStyle>(), reset.entries)
    }

    @Test
    fun aPictureStillInUseIsKept() {
        val both = OwnStyles(mapOf("a" to OwnStyle(picture = "1.png"), "b" to OwnStyle(picture = "1.png")))
        assertNull(both.change("a", OwnStyle::withoutIcon).second)
    }
}
