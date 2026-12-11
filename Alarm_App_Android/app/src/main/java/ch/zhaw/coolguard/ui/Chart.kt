package ch.zhaw.coolguard.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ch.zhaw.coolguard.data.Measurement
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Kleinster Zeitausschnitt beim Zoomen. */
private const val MIN_SPAN_MS = 5 * 60_000L

/** Mögliche Abstände der Zeitachse: Minuten, Stunden, Tage. */
private val TIME_STEPS = listOf(1L, 2, 5, 10, 15, 30).map { it * 60_000L } +
    listOf(1L, 2, 3, 6, 12).map { it * 3_600_000L } +
    listOf(1L, 2).map { it * 86_400_000L }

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

/** Werte zwischen [from] und [to] (nach Zeit sortiert), dazu je ein Wert davor und danach, damit die Linie bis zum Rand geht. */
private fun slice(data: List<Measurement>, from: Long, to: Long): List<Measurement> {
    val a = data.binarySearchBy(from) { it.ts }.let { if (it < 0) -it - 1 else it }
    val b = data.binarySearchBy(to) { it.ts }.let { if (it < 0) -it - 1 else it + 1 }
    val start = (a - 1).coerceAtLeast(0)
    return data.subList(start, (b + 1).coerceIn(start, data.size))
}

/**
 * Diagramm: innen als Linie, aussen gepunktet (grau), Grenzwert gestrichelt.
 * Ohne Zoom: Y-Achse 0 bis 30 °C wie im Design, erweitert sich bei Werten darunter oder darüber.
 * Mit Zoom ([onWindow] gesetzt): zwei Finger zoomen die Zeit, ein Finger verschiebt, Doppeltippen zeigt alles.
 * Die Temperaturachse passt sich dann den sichtbaren Werten an.
 *
 * @param window sichtbarer Ausschnitt, null = ganzer Zeitraum [from] bis [to]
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
    window: Pair<Long, Long>? = null,
    onWindow: ((Pair<Long, Long>?) -> Unit)? = null,
) {
    val (vFrom, vTo) = window ?: (from to to)
    val zoom = onWindow != null
    val pts = remember(data, vFrom, vTo, zoom) { downsample(if (zoom) slice(data, vFrom, vTo) else data, if (zoom) 400 else 240) }
    val (lo, hi, yStep) = yRange(pts, soll, fit = zoom)
    val paint = remember { Paint().also { it.isAntiAlias = true; it.color = C.Muted.toArgb() } }

    val current by rememberUpdatedState(vFrom to vTo)
    val report by rememberUpdatedState(onWindow)
    val gestures = if (!zoom) Modifier else Modifier
        .pointerInput(from, to) {
            val left = 30.dp.toPx()
            detectTransformGestures { centroid, pan, factor, _ ->
                val (f, t) = current
                val w = (size.width - left).coerceAtLeast(1f)
                val full = (to - from).toDouble()
                val span = (t - f).toDouble()
                val newSpan = (span / factor).coerceAtMost(full).coerceAtLeast(min(MIN_SPAN_MS.toDouble(), full))
                val frac = ((centroid.x - left) / w).coerceIn(0f, 1f)
                val start = (f + frac * span - frac * newSpan - pan.x / w * newSpan).coerceIn(from.toDouble(), to - newSpan)
                report?.invoke(if (newSpan >= full) null else start.toLong() to (start + newSpan).toLong())
            }
        }
        .pointerInput(Unit) { detectTapGestures(onDoubleTap = { report?.invoke(null) }) }

    Canvas(modifier.then(gestures)) {
        val left = if (showAxis) 30.dp.toPx() else 0f
        val top = 4.dp.toPx()
        val bottom = if (showAxis) size.height - 20.dp.toPx() else size.height
        fun x(ts: Long) = left + (size.width - left) * ((ts - vFrom).toFloat() / (vTo - vFrom).coerceAtLeast(1))
        fun y(v: Double) = (bottom - (bottom - top) * ((v - lo) / (hi - lo))).toFloat()

        if (showAxis) {
            paint.textSize = 11.sp.toPx()
            var g = lo
            while (g <= hi + 0.01) {
                drawLine(C.Track, Offset(left, y(g)), Offset(size.width, y(g)), strokeWidth = 1.dp.toPx())
                label(fmtAxis(g), 0f, y(g) + 4.dp.toPx(), paint, Paint.Align.LEFT)
                g += yStep
            }
            timeAxis(vFrom, vTo, left, top, bottom, paint, ::x)
        }
        clipRect(left, 0f, size.width, size.height) {
            drawLine(
                C.Alarm.copy(alpha = 0.75f), Offset(left, y(soll)), Offset(size.width, y(soll)),
                strokeWidth = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())),
            )
            line(pts.mapNotNull { m -> m.aussen?.let { Offset(x(m.ts), y(it)) } }, C.Muted, 2.dp.toPx(),
                PathEffect.dashPathEffect(floatArrayOf(0.5f, 6.dp.toPx())))
            line(pts.mapNotNull { m -> m.innen?.let { Offset(x(m.ts), y(it)) } }, color, 2.5.dp.toPx(), null)
        }
    }
}

/**
 * Temperaturbereich und Linienabstand: fest ab 0 bis 30 °C (Linien alle 10 °C),
 * oder (fit) eng um die sichtbaren Werte inkl. Grenzwert (höchstens etwa 6 Linien).
 */
private fun yRange(pts: List<Measurement>, soll: Double, fit: Boolean): Triple<Double, Double, Double> {
    val values = pts.flatMap { listOfNotNull(it.innen, it.aussen) } + soll
    val vMin = values.min()
    val vMax = values.max()
    if (!fit) {
        val lo = floor(min(0.0, vMin - 1) / 5) * 5
        val hi = ceil(max(30.0, vMax + 1) / 5) * 5
        return Triple(lo, hi, if (hi - lo > 40) 20.0 else 10.0)
    }
    val step = listOf(1.0, 2.0, 5.0, 10.0, 20.0).firstOrNull { (vMax - vMin + 1) / it <= 6 } ?: 50.0
    return Triple(floor((vMin - 0.5) / step) * step, ceil((vMax + 0.5) / step) * step, step)
}

/** Zeitachse unten: runde Zeiten (z.B. 14:00, 14:30), Mitternacht als Tag (z.B. «Mo. 8.12.»), feine senkrechte Linien. */
private fun DrawScope.timeAxis(vFrom: Long, vTo: Long, left: Float, top: Float, bottom: Float, paint: Paint, x: (Long) -> Float) {
    val maxLabels = ((size.width - left) / 64.dp.toPx()).toInt().coerceAtLeast(2)
    val step = TIME_STEPS.firstOrNull { (vTo - vFrom) / it <= maxLabels } ?: TIME_STEPS.last()
    val day = startOfDay(vFrom)
    var t = day + ceil((vFrom - day).toDouble() / step).toLong() * step
    while (t <= vTo) {
        val px = x(t)
        drawLine(C.Track.copy(alpha = 0.6f), Offset(px, top), Offset(px, bottom), strokeWidth = 1.dp.toPx())
        val text = axisTime(t)
        val half = paint.measureText(text) / 2
        label(text, px.coerceIn(left + half, max(left + half, size.width - half)), size.height - 4.dp.toPx(), paint, Paint.Align.CENTER)
        t += step
    }
}

private fun fmtAxis(v: Double) = if (v < 0) "−${(-v).toInt()}" else v.toInt().toString()

private fun DrawScope.label(text: String, x: Float, y: Float, paint: Paint, align: Paint.Align) {
    paint.textAlign = align
    drawContext.canvas.nativeCanvas.drawText(text, x, y, paint)
}

private fun DrawScope.line(points: List<Offset>, color: Color, width: Float, effect: PathEffect?) {
    if (points.size < 2) return
    val p = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
    }
    drawPath(p, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect))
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
