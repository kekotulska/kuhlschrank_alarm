package ch.zhaw.coolguard.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ch.zhaw.coolguard.R
import ch.zhaw.coolguard.data.Hub

/**
 * Vollbild-Wecker nach dem Artboard «Vollbild-Alarm (Wecker)» im Canvas:
 * Gerät, Ist gross, Soll und Differenz fett, Aussen klein, «Alarm bestätigen» gross,
 * darunter WhatsApp und Anrufen (beides bestätigt den Alarm). Schliessen mit der Zurück-Geste.
 */
@Composable
fun AlarmScreen(
    hub: Hub,
    deviceKey: String?,
    onAcknowledge: (String) -> Unit,
    onWhatsApp: (String) -> Unit,
    onCall: (String) -> Unit,
    onOpenApp: (String?) -> Unit,
) {
    val devices by hub.devices.devices.collectAsState()
    val alarms by hub.alarms.collectAsState()
    val settings by hub.settings.settings.collectAsState()
    // Gerät aus der Meldung, sonst das erste mit aktivem Alarm
    val key = deviceKey?.takeIf { k -> devices.any { it.key == k } } ?: devices.firstOrNull { alarms[it.key]?.active == true }?.key
    val device = devices.firstOrNull { it.key == key }
    val a = key?.let { alarms[it] }
    var done by remember { mutableStateOf<String?>(null) }

    val active = a?.active == true
    val ringing = a?.ringing == true
    val innen = a?.last?.innen
    val soll = a?.soll ?: device?.soll ?: 8.0
    // Texte für die Knöpfe vorab holen (in onClick darf kein stringResource stehen)
    val ackedText = stringResource(R.string.alarm_acked)
    val state = when {
        done != null -> done
        !active -> stringResource(R.string.alarm_over)
        a?.acknowledged == true -> ackedText
        else -> null
    }

    Box(Modifier.fillMaxSize().background(C.AlarmScreen)) {
        if (ringing) EdgeGlow()
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Logo(28.dp)
                Spacer(Modifier.width(8.dp))
                Wordmark(17.sp)
                Spacer(Modifier.weight(1f))
                a?.since?.let {
                    Row(
                        Modifier.clip(CircleShape).background(C.AlarmBg).border(1.dp, C.AlarmBorder, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Ic.Clock, null, tint = C.AlarmText, modifier = Modifier.size(14.dp))
                        Text(stringResource(R.string.since_time, timeOfDay(it)), style = body(13.sp, C.AlarmText, FontWeight.SemiBold))
                    }
                }
            }

            Column(
                Modifier.weight(1f).fillMaxWidth().semantics { liveRegion = LiveRegionMode.Assertive },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
            ) {
                if (ringing) PulsingAlarmIcon() else AlarmIcon()
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(if (active) R.string.alarm_heading else R.string.alarm_all_clear),
                        style = body(13.sp, if (active) C.Alarm else C.Ok, FontWeight.SemiBold).copy(letterSpacing = 1.sp),
                    )
                    Text(device?.name ?: stringResource(R.string.alarm_unknown_device), style = num(38.sp, Color.White, FontWeight.Bold), textAlign = TextAlign.Center)
                    Text(stringResource(R.string.alarm_cooler_id, device?.deviceId ?: "–"), style = body(14.sp, C.AlarmMuted))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.label_actual), style = body(13.sp, C.AlarmMuted, FontWeight.Medium))
                    Row(verticalAlignment = Alignment.Top) {
                        Text(innen?.let { fmt(it) } ?: "–", style = num(104.sp, C.AlarmText, FontWeight.Bold).copy(lineHeight = 104.sp, letterSpacing = (-0.04).sp))
                        Text(" °C", style = num(28.sp, C.AlarmMuted), modifier = Modifier.padding(top = 10.dp))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Card(Modifier.weight(1f), bg = C.AlarmBg, border = C.AlarmBorder, padding = 16.dp) {
                        Text(stringResource(R.string.label_soll), style = body(13.sp, C.AlarmMuted, FontWeight.Medium))
                        Text(stringResource(R.string.value_celsius, fmt(soll)), style = num(32.sp, Color.White, FontWeight.Bold))
                    }
                    Card(Modifier.weight(1f), bg = C.Alarm.copy(alpha = 0.14f), border = C.Alarm.copy(alpha = 0.55f), padding = 16.dp) {
                        Text(stringResource(R.string.label_diff), style = body(13.sp, C.AlarmMuted, FontWeight.Medium))
                        Text(stringResource(R.string.value_celsius, innen?.let { fmtDiff(it - soll) } ?: "–"), style = num(32.sp, C.AlarmLight, FontWeight.Bold))
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutsideRow(a?.last?.aussen)
                    val src = when {
                        a == null -> null
                        a.byApp && a.byWio -> R.string.src_both
                        a.byWio -> R.string.src_wio
                        a.byApp -> R.string.src_app
                        else -> null
                    }
                    src?.let { Text(stringResource(it), style = body(12.sp, C.Muted)) }
                }
            }

            if (state == null && key != null) {
                PrimaryButton(stringResource(R.string.action_ack), { onAcknowledge(key); done = ackedText },
                    Modifier.fillMaxWidth(), color = C.Alarm, ink = C.AlarmInk, height = 64.dp)
            } else {
                Text(
                    state ?: stringResource(R.string.alarm_none),
                    style = body(15.sp),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.Surface)
                        .border(1.dp, C.Border, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
                )
            }
            // Weiterleiten, solange der Alarm läuft (auch nach dem Bestätigen)
            if (active && key != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SecondaryButton(stringResource(R.string.action_whatsapp), { onWhatsApp(key); done = ackedText },
                        Modifier.weight(1f), color = C.AlarmText, border = C.AlarmBorder, icon = Ic.Message, height = 52.dp)
                    SecondaryButton(stringResource(R.string.action_call), { onCall(key); done = ackedText },
                        Modifier.weight(1f), color = C.AlarmText, border = C.AlarmBorder, icon = Ic.Phone, height = 52.dp)
                }
            }
            if (state != null) {
                PrimaryButton(stringResource(R.string.action_to_app), { onOpenApp(key) }, Modifier.fillMaxWidth(), color = C.AccentBg, ink = C.Text, height = 52.dp)
            }
            if (settings.ringInSilent && settings.soundAndVibration) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Ic.Bell, null, tint = C.Muted, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.alarm_rings_silent), style = body(12.sp, C.Muted))
                }
            }
        }
    }
}

/**
 * Dezenter roter Schimmer von allen Rändern, pulsierend, nur solange es klingelt.
 * Der Wert wird nur beim Zeichnen gelesen: kein Neuaufbau der Oberfläche pro Bild.
 */
@Composable
private fun EdgeGlow() {
    val t = rememberInfiniteTransition(label = "schimmer")
    val a = t.animateFloat(0.04f, 0.20f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "a")
    Canvas(Modifier.fillMaxSize()) {
        val w = size.minDimension * 0.16f
        val glow = C.Alarm.copy(alpha = a.value)
        val clear = Color.Transparent
        drawRect(Brush.horizontalGradient(listOf(glow, clear), endX = w), size = Size(w, size.height))
        drawRect(Brush.horizontalGradient(listOf(clear, glow), startX = size.width - w, endX = size.width), Offset(size.width - w, 0f), Size(w, size.height))
        drawRect(Brush.verticalGradient(listOf(glow, clear), endY = w), size = Size(size.width, w))
        drawRect(Brush.verticalGradient(listOf(clear, glow), startY = size.height - w, endY = size.height), Offset(0f, size.height - w), Size(size.width, w))
    }
}

/** Pulsierender Ring. Die Animation läuft nur, solange es klingelt (sonst [AlarmIcon] ohne Animation). */
@Composable
private fun PulsingAlarmIcon() {
    val t = rememberInfiniteTransition(label = "puls")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearOutSlowInEasing), RepeatMode.Restart), label = "p")
    Box(Modifier.size(88.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(88.dp).scale(1f + 0.55f * p).graphicsLayer { alpha = 0.55f * (1f - p) }
                .clip(CircleShape).border(3.dp, C.Alarm, CircleShape)
        )
        AlarmIcon()
    }
}

@Composable
private fun AlarmIcon() {
    Box(Modifier.size(88.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(88.dp).clip(CircleShape).background(C.AlarmRing).border(2.dp, C.Alarm, CircleShape))
        Icon(Ic.AlarmClock, null, tint = C.Alarm, modifier = Modifier.size(40.dp))
    }
}
