package ch.zhaw.coolguard.ui

import android.graphics.Paint
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ch.zhaw.coolguard.R
import ch.zhaw.coolguard.alarm.AlarmEngine.Status
import ch.zhaw.coolguard.data.Connection
import ch.zhaw.coolguard.data.Limits
import ch.zhaw.coolguard.data.Measurement
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

// --- Schrift --------------------------------------------------------------------

fun body(size: TextUnit = 14.sp, color: Color = C.Text, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Inter, fontSize = size, color = color, fontWeight = weight)

fun num(size: TextUnit, color: Color = C.Text, weight: FontWeight = FontWeight.SemiBold) =
    TextStyle(fontFamily = SpaceGrotesk, fontSize = size, color = color, fontWeight = weight, letterSpacing = (-0.02).sp)

// --- Zustandsfarben ---------------------------------------------------------------

data class StatusLook(val color: Color, val text: Color, @param:StringRes val label: Int, val pillBg: Color, val pillBorder: Color, val value: Color)

fun look(status: Status): StatusLook = when (status) {
    Status.OK -> StatusLook(C.Ok, C.OkLight, R.string.status_ok, C.Ok.copy(alpha = 0.12f), C.Ok.copy(alpha = 0.4f), C.Text)
    Status.WARN -> StatusLook(C.Warn, C.Warn, R.string.status_warn, C.Warn.copy(alpha = 0.12f), C.Warn.copy(alpha = 0.45f), C.Text)
    Status.TOO_WARM -> StatusLook(C.Warn, C.Warn, R.string.status_too_warm, C.Warn.copy(alpha = 0.14f), C.Warn.copy(alpha = 0.5f), C.Warn)
    Status.ALARM -> StatusLook(C.Alarm, C.AlarmText, R.string.status_alarm, C.Alarm.copy(alpha = 0.12f), C.Alarm.copy(alpha = 0.45f), C.AlarmText)
    Status.OFFLINE -> StatusLook(C.Offline, C.OfflineText, R.string.status_offline, C.Muted.copy(alpha = 0.10f), C.Muted.copy(alpha = 0.35f), C.Muted)
    Status.UNKNOWN -> StatusLook(C.Offline, C.OfflineText, R.string.status_waiting, C.Muted.copy(alpha = 0.10f), C.Muted.copy(alpha = 0.35f), C.Muted)
}

/** Fehlertext der akenza-Verbindung, mit dem Zusatz von akenza (falls vorhanden). */
@Composable
fun connectionErrorText(e: Connection.Error): String {
    val base = stringResource(e.textRes)
    val detail = e.detail ?: return base
    return stringResource(R.string.err_with_detail, base, detail)
}

// --- Logo -------------------------------------------------------------------------

private val LOGO_C = PathParser().parsePathString("M46.14 17.86A20 20 0 1 0 46.14 46.14").toPath()
private val LOGO_G = PathParser().parsePathString("M39.07 24.93A10 10 0 1 0 42 32H32").toPath()

@Composable
fun Logo(size: Dp = 32.dp, withBackground: Boolean = true) {
    val description = stringResource(R.string.cd_logo)
    Canvas(Modifier.size(size).semantics { contentDescription = description }) {
        val f = this.size.width / 64f
        if (withBackground) {
            drawRoundRect(C.AccentBg, cornerRadius = CornerRadius(16 * f, 16 * f))
        }
        scale(f, f, pivot = Offset.Zero) {
            drawPath(LOGO_C, C.Ok, style = Stroke(width = 6f, cap = StrokeCap.Round))
            drawPath(LOGO_G, C.Text, style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
fun Wordmark(size: TextUnit = 20.sp) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = C.Ok)) { append("Cool") }
            withStyle(SpanStyle(color = C.Text)) { append("Guard") }
        },
        style = num(size, weight = FontWeight.SemiBold),
    )
}

// --- Bausteine --------------------------------------------------------------------

@Composable
fun Card(
    modifier: Modifier = Modifier,
    bg: Color = C.Surface,
    border: Color = C.Border,
    radius: Dp = 16.dp,
    padding: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(radius))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(radius))
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
fun Pill(text: String, look: StatusLook, dot: Boolean = true) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(look.pillBg)
            .border(1.dp, look.pillBorder, CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (dot) Box(Modifier.size(8.dp).clip(CircleShape).background(look.color))
        Text(text, style = body(13.sp, look.text, FontWeight.SemiBold))
    }
}

@Composable
fun TopBar(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = if (onBack != null) 4.dp else 20.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon(Ic.Back, contentDescription = stringResource(R.string.cd_back), tint = C.Text) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = num(24.sp))
            if (subtitle != null) Text(subtitle, style = body(13.sp, C.Muted))
        }
        trailing()
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = C.Ok, ink: Color = C.Ink, icon: ImageVector? = null, height: Dp = 48.dp) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(height),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = ink, disabledContainerColor = C.Track, disabledContentColor = C.Muted),
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = body(15.sp, Color.Unspecified, FontWeight.SemiBold))
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, color: Color = C.Text, border: Color = C.Border, icon: ImageVector? = null, height: Dp = 48.dp) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(height),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, border),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color, disabledContentColor = C.Muted),
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = body(15.sp, Color.Unspecified, FontWeight.SemiBold))
    }
}

@Composable
fun ToggleRow(title: String, info: String?, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) }.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = body(15.sp, if (enabled) C.Text else C.Muted, FontWeight.Medium), modifier = Modifier.weight(1f, fill = false))
            if (info != null) Info(info)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedTrackColor = C.Ok, checkedThumbColor = C.Ink, checkedBorderColor = C.Ok,
                uncheckedTrackColor = Color(0xFF1F2630), uncheckedThumbColor = C.Muted, uncheckedBorderColor = C.Offline,
            ),
        )
    }
}

@Composable
fun SectionTitle(text: String, info: String? = null) {
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = body(13.sp, C.Muted, FontWeight.Medium))
        if (info != null) Info(info)
    }
}

/** (i)-Symbol: Der Erklärtext erscheint erst auf Antippen, in einem kleinen Dialog. */
@Composable
fun Info(text: String) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = Modifier.size(36.dp)) {
        Icon(Ic.Info, contentDescription = stringResource(R.string.cd_info), tint = C.Muted, modifier = Modifier.size(18.dp))
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            containerColor = C.Surface,
            text = { Text(text, style = body(15.sp)) },
            confirmButton = {
                TextButton(onClick = { open = false }) { Text(stringResource(R.string.action_ok), style = body(14.sp, C.Ok, FontWeight.SemiBold)) }
            },
        )
    }
}

@Composable
fun Stepper(value: Double, onChange: (Double) -> Unit, min: Double = Limits.SOLL_MIN, max: Double = Limits.SOLL_MAX) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        StepButton(Ic.Minus, stringResource(R.string.cd_limit_down), enabled = value > min) { onChange(Limits.clampSoll(value - Limits.SOLL_STEP)) }
        Text(stringResource(R.string.value_celsius, fmt(value)), style = num(32.sp), modifier = Modifier.width(132.dp), textAlign = TextAlign.Center)
        StepButton(Ic.Plus, stringResource(R.string.cd_limit_up), enabled = value < max) { onChange(Limits.clampSoll(value + Limits.SOLL_STEP)) }
    }
}

@Composable
private fun StepButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(48.dp).clip(CircleShape).background(if (enabled) C.AccentBg else C.Track),
    ) { Icon(icon, contentDescription = label, tint = if (enabled) C.Ok else C.Muted) }
}

@Composable
fun OutsideRow(aussen: Double?, size: TextUnit = 16.sp) {
    if (aussen == null) return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Ic.SunCloud, null, tint = C.Muted, modifier = Modifier.size(18.dp))
        Text(stringResource(R.string.label_outside), style = body(14.sp, C.Muted))
        Text(stringResource(R.string.value_celsius, fmt(aussen)), style = num(size, C.OutValue))
    }
}

// --- Bogen-Anzeige (−10 bis 30 °C) -----------------------------------------------

@Composable
fun Gauge(value: Double?, soll: Double, status: Status, modifier: Modifier = Modifier) {
    val l = look(status)
    Canvas(modifier) {
        val stroke = size.width * 14f / 240f
        val inset = size.width * 24f / 240f
        val arcSize = Size(size.width - 2 * inset, size.height - 2 * inset)
        val tl = Offset(inset, inset)
        val start = 135f
        val sweep = 270f
        fun angle(v: Double): Float {
            val f = ((v - Limits.SCALE_MIN) / (Limits.SCALE_MAX - Limits.SCALE_MIN)).coerceIn(0.0, 1.0)
            return (f * sweep).toFloat()
        }
        drawArc(C.Track, start, sweep, false, tl, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        val aWarn = angle(soll - Limits.WARN_ABSTAND)
        val aSoll = angle(soll)
        drawArc(C.Warn.copy(alpha = 0.35f), start + aWarn, aSoll - aWarn, false, tl, arcSize, style = Stroke(stroke))
        drawArc(C.Alarm.copy(alpha = 0.35f), start + aSoll, sweep - aSoll, false, tl, arcSize, style = Stroke(stroke))
        if (value != null) {
            drawArc(l.color, start, angle(value).coerceAtLeast(0.5f), false, tl, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        // Grenzwert-Strich
        val rad = Math.toRadians((start + aSoll).toDouble())
        val r = arcSize.width / 2
        val c = Offset(size.width / 2, size.height / 2)
        val p1 = c + Offset((r - stroke * 0.8f) * cos(rad).toFloat(), (r - stroke * 0.8f) * sin(rad).toFloat())
        val p2 = c + Offset((r + stroke * 0.9f) * cos(rad).toFloat(), (r + stroke * 0.9f) * sin(rad).toFloat())
        drawLine(C.Text, p1, p2, strokeWidth = stroke * 0.22f, cap = StrokeCap.Round)
    }
}

// --- Liniendiagramm ---------------------------------------------------------------

/** Mittelt eine lange Messreihe auf höchstens [points] Punkte (für schnelle Diagramme). */
fun downsample(list: List<Measurement>, points: Int = 240): List<Measurement> {
    if (list.size <= points) return list
    val bucket = list.size.toDouble() / points
    return (0 until points).mapNotNull { i ->
        val part = list.subList((i * bucket).toInt(), ((i + 1) * bucket).toInt().coerceAtMost(list.size))
        if (part.isEmpty()) null
        else Measurement(
            ts = part[part.size / 2].ts,
            innen = part.mapNotNull { it.innen }.takeIf { it.isNotEmpty() }?.average(),
            aussen = part.mapNotNull { it.aussen }.takeIf { it.isNotEmpty() }?.average(),
            grenzwert = part.last().grenzwert,
            alarm = part.any { it.alarm == true },
        )
    }
}

/**
 * Diagramm: innen als Linie, aussen gepunktet (grau), Grenzwert gestrichelt.
 * Y-Achse 0 bis 30 °C wie im Design, erweitert sich bei Werten darunter oder darüber.
 */
@Composable
fun TempChart(
    data: List<Measurement>,
    soll: Double,
    from: Long,
    to: Long,
    modifier: Modifier = Modifier,
    color: Color = C.Ok,
    showAxis: Boolean = true,
) {
    val pts = downsample(data)
    val values = pts.flatMap { listOfNotNull(it.innen, it.aussen) } + soll
    val lo = minOf(0.0, (values.minOrNull() ?: 0.0) - 1).let { floor(it / 5) * 5 }
    val hi = maxOf(30.0, (values.maxOrNull() ?: 30.0) + 1).let { ceil(it / 5) * 5 }
    Canvas(modifier) {
        val left = if (showAxis) 30.dp.toPx() else 0f
        val bottom = if (showAxis) size.height - 4.dp.toPx() else size.height
        val top = 4.dp.toPx()
        fun x(ts: Long) = left + (size.width - left) * ((ts - from).toFloat() / (to - from).coerceAtLeast(1))
        fun y(v: Double) = (bottom - (bottom - top) * ((v - lo) / (hi - lo))).toFloat()

        if (showAxis) {
            var g = lo
            while (g <= hi + 0.01) {
                drawLine(C.Track, Offset(left, y(g)), Offset(size.width, y(g)), strokeWidth = 1.dp.toPx())
                drawLabel(fmtAxis(g), Offset(0f, y(g)))
                g += if (hi - lo > 40) 20 else 10
            }
        }
        drawLine(
            C.Alarm.copy(alpha = 0.75f), Offset(left, y(soll)), Offset(size.width, y(soll)),
            strokeWidth = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())),
        )
        line(pts.mapNotNull { m -> m.aussen?.let { Offset(x(m.ts), y(it)) } }, C.Muted, 2.dp.toPx(),
            PathEffect.dashPathEffect(floatArrayOf(0.5f, 6.dp.toPx())))
        line(pts.mapNotNull { m -> m.innen?.let { Offset(x(m.ts), y(it)) } }, color, 2.5.dp.toPx(), null)
    }
}

private fun fmtAxis(v: Double) = if (v < 0) "−${(-v).toInt()}" else v.toInt().toString()

private fun DrawScope.line(points: List<Offset>, color: Color, width: Float, effect: PathEffect?) {
    if (points.size < 2) return
    val p = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
    }
    drawPath(p, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect))
}

private val AXIS_LABEL = Color(0xFF9AA7B4)

private fun DrawScope.drawLabel(text: String, at: Offset) {
    drawContext.canvas.nativeCanvas.drawText(
        text, at.x, at.y + 4.dp.toPx(),
        Paint().apply {
            color = AXIS_LABEL.toArgb()
            textSize = 11.sp.toPx()
            isAntiAlias = true
        }
    )
}

/** Kleine Verlaufslinie für die Gerätekarten auf Home. */
@Composable
fun Sparkline(data: List<Measurement>, color: Color, modifier: Modifier = Modifier) {
    val vals = downsample(data, 40).mapNotNull { m -> m.innen?.let { m.ts to it } }
    Canvas(modifier) {
        if (vals.size < 2) return@Canvas
        val lo = vals.minOf { it.second } - 0.3
        val hi = vals.maxOf { it.second } + 0.3
        val t0 = vals.first().first
        val t1 = vals.last().first
        val pts = vals.map { (t, v) ->
            Offset(size.width * ((t - t0).toFloat() / (t1 - t0).coerceAtLeast(1)), (size.height - size.height * ((v - lo) / (hi - lo))).toFloat())
        }
        line(pts, color, 2.dp.toPx(), null)
    }
}

// --- Untere Navigation ------------------------------------------------------------

enum class Tab(@param:StringRes val label: Int) { LIVE(R.string.tab_live), VERLAUF(R.string.tab_history), EINSTELLUNGEN(R.string.title_settings) }

@Composable
fun BottomNav(current: Tab, onSelect: (Tab) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(C.Surface)
            .border(BorderStroke(1.dp, C.Border))
            .navigationBarsPadding()
            .height(80.dp)
    ) {
        Tab.entries.forEach { tab ->
            val on = tab == current
            Column(
                Modifier.weight(1f).height(80.dp).clickable { onSelect(tab) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier.width(64.dp).height(32.dp).clip(RoundedCornerShape(16.dp)).background(if (on) C.AccentBg else Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) {
                    val icon = when (tab) { Tab.LIVE -> Ic.Thermometer; Tab.VERLAUF -> Ic.Chart; Tab.EINSTELLUNGEN -> Ic.Sliders }
                    Icon(icon, null, tint = if (on) C.Ok else C.Muted, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.height(4.dp))
                Text(stringResource(tab.label), style = body(12.sp, if (on) C.Text else C.Muted, if (on) FontWeight.SemiBold else FontWeight.Medium))
            }
        }
    }
}

@Composable
fun Hint(text: String, color: Color = C.Muted, icon: ImageVector? = null) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        if (icon != null) Icon(icon, null, tint = color, modifier = Modifier.size(16.dp).padding(top = 2.dp))
        Text(text, style = body(13.sp, color))
    }
}
