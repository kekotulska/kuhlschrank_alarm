package ch.zhaw.coolguard.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ch.zhaw.coolguard.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** Eine Nachkommastelle mit Punkt, z.B. "4.2" oder "−1.5" (echtes Minuszeichen wie im Design). */
fun fmt(v: Double): String {
    val r = Math.round(v * 10) / 10.0
    val s = String.format(Locale.ROOT, "%.1f", abs(r))
    return if (r < 0) "−$s" else s
}

/** Differenz mit Vorzeichen, z.B. "+1.3" oder "−0.4". */
fun fmtDiff(v: Double): String {
    val r = Math.round(v * 10) / 10.0
    return (if (r >= 0) "+" else "−") + String.format(Locale.ROOT, "%.1f", abs(r))
}

private val HM = DateTimeFormatter.ofPattern("HH:mm")

fun timeOfDay(ts: Long): String = HM.format(Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()))

private val DAY = DateTimeFormatter.ofPattern("EEE d.M.")

/** Mitternacht (Ortszeit) des Tages von [ts]. */
fun startOfDay(ts: Long): Long {
    val zone = ZoneId.systemDefault()
    return Instant.ofEpochMilli(ts).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
}

/** Zeitachse: Mitternacht als Tag (z.B. "Mo. 8.12."), sonst Uhrzeit (z.B. "14:30"). */
fun axisTime(ts: Long): String {
    val t = Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault())
    return if (t.hour == 0 && t.minute == 0) DAY.format(t) else HM.format(t)
}

/** Alter ohne "vor", z.B. "3 s", "5 Min.", "2 h", "3 Tagen" (passt nach "vor" und nach "seit"). */
@Composable
fun age(ts: Long, now: Long): String {
    val s = ((now - ts) / 1000).coerceAtLeast(0)
    return when {
        s < 60 -> stringResource(R.string.age_seconds, s.toInt())
        s < 3600 -> stringResource(R.string.age_minutes, (s / 60).toInt())
        s < 86_400 -> stringResource(R.string.age_hours, (s / 3600).toInt())
        s < 2 * 86_400 -> stringResource(R.string.age_day_one)
        else -> stringResource(R.string.age_days, (s / 86_400).toInt())
    }
}

/** "vor 3 s", "vor 5 Min.", "vor 2 h", "vor 3 Tagen". */
@Composable
fun ago(ts: Long?, now: Long): String =
    if (ts == null) stringResource(R.string.age_none) else stringResource(R.string.age_ago, age(ts, now))

/** Dauer, z.B. "45 s", "3 Min.", "1 h 20 Min.". */
@Composable
fun duration(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return when {
        s < 60 -> stringResource(R.string.age_seconds, s.toInt())
        s < 3600 -> stringResource(R.string.age_minutes, (s / 60).toInt())
        else -> stringResource(R.string.duration_hours_minutes, (s / 3600).toInt(), ((s % 3600) / 60).toInt())
    }
}

/** Tausender mit Apostroph (Schweizer Schreibweise), z.B. 1'440. */
fun count(n: Int): String = String.format(Locale.ROOT, "%,d", n).replace(',', '\'')

fun startOfToday(): Long = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
