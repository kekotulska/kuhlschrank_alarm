package ch.zhaw.coolguard.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import ch.zhaw.coolguard.R

/** Farben aus dem Claude-Design-Canvas «CoolGuard Design». */
object C {
    val Bg = Color(0xFF0E1116)
    val Surface = Color(0xFF161B22)
    val SurfaceDim = Color(0xFF12161C)
    val Border = Color(0xFF2A3340)
    val Track = Color(0xFF232B36)
    val Text = Color(0xFFE6EDF3)
    val Muted = Color(0xFF9AA7B4)
    val OutValue = Color(0xFFC9D3DC)

    val Ok = Color(0xFF38BDF8)
    val OkLight = Color(0xFF7DD3FC)
    val AccentBg = Color(0xFF0C3B52)
    val Ink = Color(0xFF04131C)

    val Warn = Color(0xFFF2B33D)

    val Alarm = Color(0xFFFF6B5B)
    val AlarmLight = Color(0xFFFF8A7D)
    val AlarmText = Color(0xFFFFB4AA)
    val AlarmMuted = Color(0xFFE6C9C5)
    val AlarmBg = Color(0xFF2A1411)
    val AlarmBorder = Color(0xFF7A2E26)
    val AlarmInk = Color(0xFF1A0B0A)
    val AlarmScreen = Color(0xFF170B0A)
    val AlarmRing = Color(0xFF3A1714)

    val Offline = Color(0xFF5B6875)
    val OfflineText = Color(0xFFB4BEC8)
}

private fun vf(res: Int, w: Int) =
    Font(res, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))

/** Space Grotesk für Zahlen und Titel, Inter für Text (beide SIL Open Font License). */
val SpaceGrotesk = FontFamily(vf(R.font.space_grotesk, 500), vf(R.font.space_grotesk, 600), vf(R.font.space_grotesk, 700))
val Inter = FontFamily(vf(R.font.inter, 400), vf(R.font.inter, 500), vf(R.font.inter, 600))

@Composable
fun CoolGuardTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.Ok,
            onPrimary = C.Ink,
            background = C.Bg,
            onBackground = C.Text,
            surface = C.Surface,
            onSurface = C.Text,
            surfaceVariant = C.Surface,
            onSurfaceVariant = C.Muted,
            outline = C.Border,
            error = C.Alarm,
        ),
        content = content,
    )
}
