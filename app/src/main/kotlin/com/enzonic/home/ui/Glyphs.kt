package com.enzonic.home.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** Home's own line icons: 24-unit grid, 2-unit round strokes. */
object Glyphs {
    val Search = glyph("search", "M11 4a7 7 0 1 0 0 14a7 7 0 0 0 0-14M20 20l-4-4")
    val Close = glyph("close", "M6 6l12 12M18 6L6 18")
    val Back = glyph("back", "M19 12H5M12 5l-7 7l7 7")
    val Chevron = glyph("chevron", "M9 6l6 6l-6 6")
    val Down = glyph("down", "M6 9l6 6l6-6")
    val Plus = glyph("plus", "M12 5v14M5 12h14")
    val Minus = glyph("minus", "M5 12h14")
    val Check = glyph("check", "M5 12.5l4.5 4.5L19 7.5")
    val Info = glyph("info", "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18M12 11v5M12 8v.01")
    val Trash = glyph("trash", "M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13M10 11v5M14 11v5")
    val Edit = glyph("edit", "M4 20h4L19 9l-4-4L4 16zM13 7l4 4")
    val Resize = glyph("resize", "M14 4h6v6M20 4l-7 7M10 20H4v-6M4 20l7-7")
    val Hide = glyph("hide", "M4 4l16 16M10 6.3A9 9 0 0 1 12 6c5 0 8.5 4 9.5 6a15 15 0 0 1-3 3.8M6.5 7.6A14 14 0 0 0 2.5 12c1 2 4.5 6 9.5 6a9 9 0 0 0 4-.9M10 10a3 3 0 0 0 4 4")
    val Show = glyph("show", "M2.5 12c1-2 4.500-6 9.500-6s8.500 4 9.500 6c-1 2-4.500 6-9.500 6s-8.500-4-9.500-6M12 9a3 3 0 1 0 0 6a3 3 0 0 0 0-6")
    val Lock = glyph("lock", "M6 11h12v9H6zM8 11V8a4 4 0 0 1 8 0v3")
    val Unlock = glyph("unlock", "M6 11h12v9H6zM8 11V8a4 4 0 0 1 7.500-2")
    val Settings = glyph("settings", "M4 7h9M17 7h3M4 17h3M11 17h9M15 5a2 2 0 1 0 0 4a2 2 0 0 0 0-4M9 15a2 2 0 1 0 0 4a2 2 0 0 0 0-4")
    val Widgets = glyph("widgets", "M4 4h7v7H4zM13 4h7v4h-7zM13 11h7v9h-7zM4 14h7v6H4z")
    val Wallpaper = glyph("wallpaper", "M4 5h16v14H4zM4 16l5-5l4 4l2-2l5 4M15 8.500v.01")
    val Palette = glyph("palette", "M12 3a9 9 0 0 0 0 18c1.500 0 2-1 1.500-2.200c-.600-1.500.300-2.800 2-2.800H18a3 3 0 0 0 3-3c0-5.500-4-10-9-10M7.500 12v.01M9.500 8v.01M14.500 8v.01")
    val Bell = glyph("bell", "M6 10a6 6 0 0 1 12 0c0 5 2 6 2 7H4c0-1 2-2 2-7M10 20h4")
    val Moon = glyph("moon", "M20 14A8.500 8.500 0 0 1 10 4a8.500 8.500 0 1 0 10 10")
    val Timer = glyph("timer", "M12 6a8 8 0 1 0 0 16a8 8 0 0 0 0-16M12 10v4M9 2h6")
    val Clock = glyph("clock", "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18M12 7v5l3 2")
    val Calendar = glyph("calendar", "M4 6h16v14H4zM4 10h16M8 3v4M16 3v4")
    val Tasks = glyph("tasks", "M4 6l1.500 1.500L8 5M4 13l1.500 1.500L8 12M4 20l1.500 1.500L8 19M12 6h8M12 13h8M12 20h8")
    val Note = glyph("note", "M5 4h14v11l-5 5H5zM19 15h-5v5M8 8h8M8 12h5")
    val News = glyph("news", "M4 5h13v14H6a2 2 0 0 1-2-2zM17 9h3v8a2 2 0 0 1-2 2M7 9h7M7 13h7M7 16h4")
    val Pin = glyph("pin", "M12 21s-7-6.500-7-11.500a7 7 0 0 1 14 0C19 14.500 12 21 12 21M12 7a2.500 2.500 0 1 0 0 5a2.500 2.500 0 0 0 0-5")
    val Person = glyph("person", "M12 4a4 4 0 1 0 0 8a4 4 0 0 0 0-8M4 21c0-4 3.500-6 8-6s8 2 8 6")
    val Phone = glyph("phone", "M5 4h4l2 5l-2.500 1.500a11 11 0 0 0 5 5L15 13l5 2v4a2 2 0 0 1-2 2A15 15 0 0 1 3 6a2 2 0 0 1 2-2")
    val Message = glyph("message", "M4 5h16v11H9l-5 4z")
    val Globe = glyph("globe", "M12 3a9 9 0 1 0 0 18a9 9 0 0 0 0-18M3 12h18M12 3c3 3 3.500 6 3.500 9s-.500 6-3.500 9c-3-3-3.500-6-3.500-9s.500-6 3.500-9")
    val Calculator = glyph("calculator", "M6 3h12v18H6zM9 7h6M9 12v.01M12 12v.01M15 12v.01M9 16v.01M12 16v.01M15 16v.01")
    val Cloud = glyph("cloud", "M7 18a4 4 0 0 1-.500-8A6 6 0 0 1 18 11a3.500 3.500 0 0 1 0 7z")
    val Sun = glyph("sun", "M12 8a4 4 0 1 0 0 8a4 4 0 0 0 0-8M12 2v2M12 20v2M2 12h2M20 12h2M5 5l1.400 1.400M17.600 17.600L19 19M19 5l-1.400 1.400M6.400 17.600L5 19")
    val Rain = glyph("rain", "M7 15a4 4 0 0 1-.500-8A6 6 0 0 1 18 8a3.500 3.500 0 0 1 0 7M9 18l-1 3M13 17l-1 3M17 18l-1 3")
    val Snow = glyph("snow", "M7 15a4 4 0 0 1-.500-8A6 6 0 0 1 18 8a3.500 3.500 0 0 1 0 7M8 19v.01M12 18v.01M12 21.500v.01M16 19v.01")
    val Storm = glyph("storm", "M7 15a4 4 0 0 1-.500-8A6 6 0 0 1 18 8a3.500 3.500 0 0 1 0 7M13 11l-3 5h4l-3 5")
    val Fog = glyph("fog", "M7 12a4 4 0 0 1 0-6.500A6 6 0 0 1 18 7a3 3 0 0 1 1.500 5M4 16h16M6 20h12")
    val Wind = glyph("wind", "M3 9h11a3 3 0 1 0-3-3M3 13h15a3 3 0 1 1-3 3M3 17h7")
    val Battery = glyph("battery", "M3 8h15v8H3zM21 11v2M6 11v2")
    val Charge = glyph("charge", "M13 3L6 13h5l-1 8l7-10h-5z")
    val Play = glyph("play", "M8 5l11 7l-11 7z", filled = true)
    val Pause = glyph("pause", "M7 5h3.500v14H7zM13.500 5H17v14h-3.500z", filled = true)
    val Next = glyph("next", "M6 5l9 7l-9 7zM17 5h2v14h-2z", filled = true)
    val Previous = glyph("previous", "M18 5l-9 7l9 7zM5 5h2v14H5z", filled = true)
    val More = glyph("more", "M12 5v.01M12 12v.01M12 19v.01")
    val Refresh = glyph("refresh", "M20 11a8 8 0 1 0-.700 5M20 5v6h-6")
    val Share = glyph("share", "M12 15V3M8 7l4-4l4 4M5 12v8h14v-8")
    val Download = glyph("download", "M12 4v11M7 10.500l5 5l5-5M5 20h14")
    val Work = glyph("work", "M4 8h16v11H4zM9 8V5h6v3M4 13h16")
    val Apps = glyph("apps", "M6 6v.01M12 6v.01M18 6v.01M6 12v.01M12 12v.01M18 12v.01M6 18v.01M12 18v.01M18 18v.01", 3f)
    val Home = glyph("home", "M4 11l8-7l8 7v9H4zM10 20v-6h4v6")
    val Flag = glyph("flag", "M6 21V4h12l-3 4.500l3 4.500H6")
    val Up = glyph("up", "M12 19V5M6 11l6-6l6 6")
    val Gesture = glyph("gesture", "M9 12V5.500a1.500 1.500 0 0 1 3 0V11l5 1.200a2 2 0 0 1 1.500 2.200L17.500 20H10l-4-5.500a1.500 1.500 0 0 1 2.200-2z")
    val Forward = glyph("forward", "M5 12h14M12 5l7 7l-7 7")
    val Pages = glyph("pages", "M8 4h12v13H8zM4 8v12h12")
    val Dock = glyph("dock", "M4 4h16v16H4zM4 15h16")
    val Recents = glyph("recents", "M7 4h10v16H7zM3 7v10M21 7v10")
    val Assistant = glyph("assistant", "M12 3a3 3 0 0 0-3 3v5a3 3 0 0 0 6 0V6a3 3 0 0 0-3-3M6 11a6 6 0 0 0 12 0M12 17v4")
    val Torch = glyph("torch", "M8 3h8v4l-2 3v11h-4V10L8 7zM12 13v2")
    val Link = glyph("link", "M10 14a4 4 0 0 0 6 0l3-3a4 4 0 0 0-6-6l-1 1M14 10a4 4 0 0 0-6 0l-3 3a4 4 0 0 0 6 6l1-1")

    private fun glyph(name: String, d: String, width: Float = 2f, filled: Boolean = false): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
            pathData = PathParser().parsePathString(d).toNodes(),
            fill = if (filled) SolidColor(Color.Black) else null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = if (filled) 1.5f else width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ).build()
}
