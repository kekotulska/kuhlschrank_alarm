package ch.zhaw.coolguard.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Strich-Symbole wie im Design (Lucide-Stil, 24er-Raster, Strichbreite 2).
 * Die Farbe setzt Icon(tint = …).
 */
object Ic {
    private fun icon(name: String, vararg paths: String): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        for (p in paths) {
            b.addPath(
                pathData = PathParser().parsePathString(p).toNodes(),
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        return b.build()
    }

    private fun circle(cx: Float, cy: Float, r: Float) =
        "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"

    val Back = icon("back", "m15 18-6-6 6-6")
    val Plus = icon("plus", "M5 12h14", "M12 5v14")
    val Minus = icon("minus", "M5 12h14")
    val Sliders = icon(
        "sliders", "M4 6h10", circle(16f, 6f, 2f), "M18 6h2", "M4 12h2", circle(8f, 12f, 2f),
        "M10 12h10", "M4 18h12", circle(18f, 18f, 2f)
    )
    val Thermometer = icon("thermo", "M14 4v10.54a4 4 0 1 1-4 0V4a2 2 0 0 1 4 0Z")
    val Chart = icon("chart", "M3 3v18h18", "m7 15 4-4 3 3 5-6")
    val SunCloud = icon(
        "suncloud", "M12 2v2", "m4.93 4.93 1.41 1.41", "M20 12h2", "m19.07 4.93-1.41 1.41",
        "M15.947 12.65a4 4 0 0 0-5.925-4.128", "M13 22H7a5 5 0 1 1 4.9-6H13a3 3 0 0 1 0 6Z"
    )
    val AlarmClock = icon(
        "alarmclock", circle(12f, 13f, 8f), "M12 9v4l2 2", "M5 3 2 6", "m22 6-3-3",
        "M6.38 18.7 4 21", "M17.64 18.67 20 21"
    )
    val Warning = icon(
        "warning", "M10.3 3.9 1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0Z",
        "M12 9v4", "M12 17h.01"
    )
    val ArrowUp = icon("up", "M12 19V5", "m5 12 7-7 7 7")
    val Clock = icon("clock", circle(12f, 12f, 9f), "M12 7v5l3 2")
    val Bell = icon(
        "bell", "M10.268 21a2 2 0 0 0 3.464 0",
        "M3.262 15.326A1 1 0 0 0 4 17h16a1 1 0 0 0 .74-1.673C19.41 13.956 18 12.499 18 8A6 6 0 0 0 6 8c0 4.499-1.411 5.956-2.738 7.326"
    )
    val Trash = icon("trash", "M3 6h18", "M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6", "M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2")
    val Download = icon("download", "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4", "m7 10 5 5 5-5", "M12 15V3")
    val Refresh = icon("refresh", "M21 12a9 9 0 1 1-3-6.7L21 8", "M21 3v5h-5")
    val Check = icon("check", "M20 6 9 17l-5-5")
    val Play = icon("play", "M6 3l14 9-14 9V3z")
    val Stop = icon("stop", "M6 6h12v12H6z")
    val Edit = icon("edit", "M12 20h9", "M16.5 3.5a2.12 2.12 0 0 1 3 3L7 19l-4 1 1-4Z")
    val Info = icon("info", circle(12f, 12f, 10f), "M12 16v-4", "M12 8h.01")
    val Phone = icon(
        "phone",
        "M22 16.92v3a2 2 0 0 1-2.18 2 19.79 19.79 0 0 1-8.63-3.07 19.5 19.5 0 0 1-6-6 19.79 19.79 0 0 1-3.07-8.67A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72 12.84 12.84 0 0 0 .7 2.81 2 2 0 0 1-.45 2.11L8.09 9.91a16 16 0 0 0 6 6l1.27-1.27a2 2 0 0 1 2.11-.45 12.84 12.84 0 0 0 2.81.7A2 2 0 0 1 22 16.92z",
    )
    val Message = icon("message", "M7.9 20A9 9 0 1 0 4 16.1L2 22Z")
    val Maximize = icon("maximize", "M15 3h6v6", "M9 21H3v-6", "M21 3l-7 7", "M3 21l7-7")
    val Close = icon("close", "M18 6 6 18", "m6 6 12 12")
    val Search = icon("search", circle(11f, 11f, 7f), "m21 21-4.3-4.3")
}
