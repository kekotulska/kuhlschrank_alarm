package ch.zhaw.coolguard.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.zhaw.coolguard.R
import ch.zhaw.coolguard.alarm.AlarmEngine
import ch.zhaw.coolguard.alarm.AlarmEngine.Status
import ch.zhaw.coolguard.data.Device
import ch.zhaw.coolguard.data.Limits
import ch.zhaw.coolguard.data.Measurement
import ch.zhaw.coolguard.net.userText
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun DeviceScreen(vm: AppViewModel, key: String, tab: Tab) {
    val device = vm.devices.collectAsState().value.firstOrNull { it.key == key }
    if (device == null) {
        LaunchedEffect(Unit) { vm.home() }
        return
    }
    val alarm = vm.alarms.collectAsState().value[key]
    Column(Modifier.fillMaxSize().background(C.Bg)) {
        Box(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
            when (tab) {
                Tab.LIVE -> LiveTab(vm, device, alarm)
                Tab.VERLAUF -> HistoryTab(vm, device, alarm)
                Tab.EINSTELLUNGEN -> DeviceSettingsTab(vm, device, alarm)
            }
        }
        BottomNav(tab) { vm.replace(Screen.Dev(key, it)) }
    }
}

@Composable
private fun DeviceHeader(vm: AppViewModel, device: Device, alarm: AlarmEngine.DeviceAlarm?, subtitle: String) {
    TopBar(device.name, "${device.deviceId} · $subtitle", onBack = { vm.home() }) {
        val online = alarm != null && alarm.status != Status.OFFLINE && alarm.status != Status.UNKNOWN
        Pill(stringResource(if (online) R.string.status_online else R.string.status_offline), look(if (online) Status.OK else Status.OFFLINE))
    }
}

// --- Live ------------------------------------------------------------------------

@Composable
private fun LiveTab(vm: AppViewModel, device: Device, alarm: AlarmEngine.DeviceAlarm?) {
    val now by vm.now.collectAsStateWithLifecycle()
    val version by vm.sampleVersion.collectAsState()
    val settings by vm.settings.collectAsState()
    val hour by produceState(emptyList<Measurement>(), device.key, version) {
        value = vm.history(device.key, System.currentTimeMillis() - 3_600_000L)
    }
    val today by produceState(emptyList<Measurement>(), device.key, version / 30) {
        value = vm.history(device.key, startOfToday())
    }
    val status = alarm?.status ?: Status.UNKNOWN
    val l = look(status)
    val m = alarm?.last
    val soll = alarm?.soll ?: device.soll

    Column(Modifier.verticalScroll(rememberScrollState())) {
        DeviceHeader(vm, device, alarm, stringResource(R.string.live_subtitle))
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (alarm?.active == true) AlarmCard(vm, device, alarm, m?.innen, soll)

            // Anzeige
            Card(Modifier.fillMaxWidth(), radius = 20.dp, padding = 16.dp) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val gaugeDescription = stringResource(
                        R.string.gauge_cd,
                        m?.innen?.let { fmt(it) } ?: stringResource(R.string.gauge_no_value),
                        fmt(soll),
                    )
                    Box(Modifier.size(240.dp), contentAlignment = Alignment.Center) {
                        Gauge(m?.innen, soll, status, Modifier.size(240.dp).semantics { contentDescription = gaugeDescription })
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(stringResource(R.string.live_current), style = body(13.sp, C.Muted))
                            Row(verticalAlignment = Alignment.Top) {
                                Text(m?.innen?.let { fmt(it) } ?: "–", style = num(64.sp, l.value).copy(lineHeight = 64.sp))
                                Text(" °C", style = num(22.sp, C.Muted, FontWeight.Medium), modifier = Modifier.padding(top = 6.dp))
                            }
                            Text(if (m != null) stringResource(R.string.live_updated, ago(m.ts, now)) else stringResource(R.string.live_waiting), style = body(12.sp, C.Muted))
                        }
                        Text("−10", style = body(12.sp, C.Muted), modifier = Modifier.align(Alignment.BottomStart).padding(start = 40.dp, bottom = 18.dp))
                        Text("30 °C", style = body(12.sp, C.Muted), modifier = Modifier.align(Alignment.BottomEnd).padding(end = 34.dp, bottom = 18.dp))
                    }
                    val chip = when (status) {
                        Status.OK -> stringResource(R.string.chip_ok)
                        Status.WARN -> stringResource(R.string.chip_warn)
                        Status.TOO_WARM -> {
                            val left = alarm?.tooWarmSince?.let { settings.alarmDelaySec * 1000L - (now - it) } ?: 0L
                            if (left > 0) stringResource(R.string.chip_too_warm_in, duration(left)) else stringResource(R.string.status_too_warm)
                        }
                        Status.ALARM -> stringResource(R.string.chip_alarm, fmt(((m?.innen ?: soll) - soll).coerceAtLeast(0.0)))
                        Status.OFFLINE -> alarm?.lastSeen?.let { stringResource(R.string.chip_offline, age(it, now)) }
                            ?: stringResource(R.string.age_none)
                        Status.UNKNOWN -> stringResource(R.string.chip_unknown)
                    }
                    Row(
                        Modifier.clip(CircleShape).background(l.pillBg).border(1.dp, l.pillBorder, CircleShape).padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (status == Status.ALARM) Icon(Ic.ArrowUp, null, tint = l.text, modifier = Modifier.size(16.dp))
                        Text(chip, style = body(14.sp, l.text, FontWeight.SemiBold))
                    }
                    OutsideRow(m?.aussen)
                }
            }

            // Grenzwert und Tageswerte
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Card(Modifier.weight(1f).clickable { vm.replace(Screen.Dev(device.key, Tab.EINSTELLUNGEN)) }) {
                    Text(stringResource(R.string.label_limit), style = body(13.sp, C.Muted, FontWeight.Medium))
                    Text(stringResource(R.string.value_celsius, fmt(soll)), style = num(24.sp))
                    val pending = device.sollPending
                    Text(
                        if (pending != null) stringResource(R.string.sent_value, fmt(pending))
                        else stringResource(R.string.warn_from, fmt(soll - Limits.WARN_ABSTAND)),
                        style = body(12.sp, if (pending != null) C.Warn else C.Muted),
                    )
                }
                Card(Modifier.weight(1f)) {
                    Text(stringResource(R.string.live_today), style = body(13.sp, C.Muted, FontWeight.Medium))
                    val vals = today.mapNotNull { it.innen }
                    Text(stringResource(R.string.min_value, vals.minOrNull()?.let { fmt(it) } ?: "–"), style = num(16.sp))
                    Text(stringResource(R.string.max_value, vals.maxOrNull()?.let { fmt(it) } ?: "–"), style = num(16.sp))
                }
            }

            // Letzte 60 Minuten
            Card(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.live_last_60), style = body(13.sp, C.Muted, FontWeight.Medium), modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.live_show_history), style = body(13.sp, C.Ok, FontWeight.SemiBold),
                        modifier = Modifier.clickable { vm.replace(Screen.Dev(device.key, Tab.VERLAUF)) }.padding(vertical = 4.dp))
                }
                val t = now
                if (hour.size < 2) Text(stringResource(R.string.live_too_few), style = body(13.sp, C.Muted))
                else TempChart(hour, soll, t - 3_600_000L, t, Modifier.fillMaxWidth().height(80.dp), color = if (status == Status.ALARM) C.Alarm else C.Ok, showAxis = false)
                Legend(soll)
            }
        }
    }
}

@Composable
private fun Legend(soll: Double) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        LegendItem(C.Ok, stringResource(R.string.legend_inside), dashed = false)
        LegendItem(C.Muted, stringResource(R.string.label_outside), dashed = true)
        LegendItem(C.Alarm, stringResource(R.string.legend_limit, fmt(soll)), dashed = true)
    }
}

@Composable
private fun LegendItem(color: Color, label: String, dashed: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (dashed) Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { repeat(3) { Box(Modifier.width(3.dp).height(2.dp).background(color)) } }
        else Box(Modifier.width(16.dp).height(2.dp).background(color))
        Text(label, style = body(12.sp, C.Muted))
    }
}

@Composable
private fun AlarmCard(vm: AppViewModel, device: Device, a: AlarmEngine.DeviceAlarm, innen: Double?, soll: Double) {
    Card(Modifier.fillMaxWidth(), bg = C.AlarmBg, border = C.AlarmBorder) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Ic.Warning, null, tint = C.Alarm, modifier = Modifier.size(24.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.alarm_card_title), style = body(16.sp, C.AlarmText, FontWeight.SemiBold))
                val value = innen?.let { fmt(it) } ?: "–"
                val since = a.since
                Text(
                    if (since != null) stringResource(R.string.alarm_card_text_since, value, fmt(soll), timeOfDay(since))
                    else stringResource(R.string.alarm_card_text, value, fmt(soll)),
                    style = body(14.sp, C.AlarmMuted),
                )
                val src = when {
                    a.byApp && a.byWio -> R.string.src_both
                    a.byWio -> R.string.src_wio
                    else -> R.string.src_app
                }
                Text(stringResource(src), style = body(12.sp, C.AlarmMuted))
            }
        }
        when {
            a.acknowledged -> Text(stringResource(R.string.alarm_card_acked), style = body(14.sp, C.AlarmMuted))
            else -> PrimaryButton(stringResource(R.string.action_ack), { vm.acknowledge(device.key) }, Modifier.fillMaxWidth(), color = C.Alarm, ink = C.AlarmInk, height = 44.dp)
        }
    }
}

// --- Verlauf ---------------------------------------------------------------------

private enum class Range(@param:StringRes val label: Int, val ms: Long) {
    H1(R.string.range_1h, 3_600_000L),
    H24(R.string.range_24h, 86_400_000L),
    D7(R.string.range_7d, 7 * 86_400_000L),
}

@Composable
private fun HistoryTab(vm: AppViewModel, device: Device, alarm: AlarmEngine.DeviceAlarm?) {
    var range by rememberSaveable { mutableStateOf(Range.H24) }
    var maximized by rememberSaveable { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    val version by vm.sampleVersion.collectAsState()
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val now = remember(range, reload, version / 6) { System.currentTimeMillis() }
    val from = now - range.ms
    val data by produceState(emptyList<Measurement>(), device.key, range, reload, version / 6) {
        value = vm.history(device.key, System.currentTimeMillis() - range.ms)
    }
    val soll = alarm?.soll ?: device.soll

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            try {
                vm.exportCsv(uri, device, data)
                Toast.makeText(ctx, ctx.getString(R.string.csv_saved, count(data.size)), Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(ctx, ctx.getString(R.string.csv_failed, e.userText(ctx)), Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(Modifier.verticalScroll(rememberScrollState())) {
        TopBar(stringResource(R.string.tab_history), stringResource(R.string.history_subtitle, device.name), onBack = { vm.home() })
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // 1 h / 24 h / 7 Tage
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.Surface).border(1.dp, C.Border, RoundedCornerShape(12.dp)).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Range.entries.forEach { r ->
                    val on = r == range
                    Box(
                        Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(9.dp)).background(if (on) C.AccentBg else Color.Transparent).clickable { range = r },
                        contentAlignment = Alignment.Center,
                    ) { Text(stringResource(r.label), style = body(14.sp, if (on) C.Text else C.Muted, FontWeight.SemiBold)) }
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.history_temp_in_c), style = body(13.sp, C.Muted, FontWeight.Medium), modifier = Modifier.weight(1f))
                    if (data.size >= 2) {
                        IconButton({ maximized = true }, Modifier.size(36.dp)) {
                            Icon(Ic.Maximize, stringResource(R.string.cd_maximize), tint = C.Muted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                if (data.size < 2) {
                    Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.history_empty), style = body(14.sp, C.Muted))
                    }
                } else {
                    TempChart(data, soll, from, now, Modifier.fillMaxWidth().height(200.dp).clickable { maximized = true })
                }
                Legend(soll)
            }

            val vals = data.mapNotNull { it.innen }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Stat(stringResource(R.string.stat_min), vals.minOrNull(), Modifier.weight(1f))
                Stat(stringResource(R.string.stat_avg), vals.takeIf { it.isNotEmpty() }?.average(), Modifier.weight(1f))
                Stat(stringResource(R.string.stat_max), vals.maxOrNull(), Modifier.weight(1f))
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.history_count, count(data.size)), style = body(13.sp, C.Muted))
                Info(stringResource(R.string.history_local_hint))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(stringResource(R.string.history_reload), { reload++ }, Modifier.weight(1f), icon = Ic.Refresh)
                PrimaryButton(stringResource(R.string.history_export), {
                    exporter.launch("coolguard_${device.deviceId}_${range.name.lowercase()}.csv")
                }, Modifier.weight(1f), enabled = data.isNotEmpty(), icon = Ic.Download)
            }
        }
    }
    if (maximized && data.size >= 2) {
        ChartFullscreen(data, soll, from, now, stringResource(R.string.chart_title, device.name, stringResource(range.label))) { maximized = false }
    }
}

/**
 * Diagramm im Vollbild, hoch oder quer, je nachdem wie das Handy gehalten wird.
 * Zwei Finger zoomen die Zeit, ein Finger verschiebt, Doppeltippen oder «Alles zeigen» setzt zurück.
 */
@Composable
private fun ChartFullscreen(data: List<Measurement>, soll: Double, from: Long, to: Long, title: String, onClose: () -> Unit) {
    var winFrom by rememberSaveable { mutableLongStateOf(-1L) }
    var winTo by rememberSaveable { mutableLongStateOf(-1L) }
    // Neue Werte verschieben from/to: Ausschnitt im Zeitraum halten
    val window = if (winFrom < 0) null else {
        val span = winTo - winFrom
        if (span >= to - from) null else winFrom.coerceIn(from, to - span).let { it to it + span }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(C.Bg).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = body(14.sp, C.Text, FontWeight.Medium), modifier = Modifier.weight(1f))
                if (window != null) {
                    TextButton({ winFrom = -1L; winTo = -1L }) {
                        Text(stringResource(R.string.chart_show_all), style = body(14.sp, C.Ok, FontWeight.SemiBold))
                    }
                }
                Info(stringResource(R.string.chart_zoom_info))
                IconButton(onClose) { Icon(Ic.Close, stringResource(R.string.cd_close), tint = C.Muted) }
            }
            TempChart(
                data, soll, from, to, Modifier.weight(1f).fillMaxWidth(),
                window = window,
                onWindow = { w ->
                    winFrom = w?.first ?: -1L
                    winTo = w?.second ?: -1L
                },
            )
            Legend(soll)
        }
    }
}

@Composable
private fun Stat(label: String, v: Double?, modifier: Modifier) {
    Card(modifier, padding = 12.dp) {
        Text(label, style = body(12.sp, C.Muted))
        Text(stringResource(R.string.value_celsius, v?.let { fmt(it) } ?: "–"), style = num(18.sp))
    }
}

// --- Einstellungen pro Gerät ---------------------------------------------------------

@Composable
private fun DeviceSettingsTab(vm: AppViewModel, device: Device, alarm: AlarmEngine.DeviceAlarm?) {
    val now by vm.now.collectAsStateWithLifecycle()
    val send = vm.sollSend.collectAsState().value[device.key]
    val wioSoll = alarm?.soll ?: device.soll
    var draft by remember(device.key) { mutableDoubleStateOf(device.sollPending ?: wioSoll) }
    LaunchedEffect(wioSoll) { if (device.sollPending == null) draft = wioSoll }

    Column(Modifier.verticalScroll(rememberScrollState())) {
        TopBar(stringResource(R.string.title_settings), stringResource(R.string.device_settings_subtitle), onBack = { vm.home() })
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Card(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.label_limit), style = body(16.sp, C.Text, FontWeight.SemiBold))
                    Info(stringResource(R.string.limit_text))
                }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Stepper(draft, { draft = it }) }
                Text(stringResource(R.string.warn_from, fmt(draft - Limits.WARN_ABSTAND)), style = body(13.sp, C.Warn), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                PrimaryButton(
                    stringResource(if (send == SollSend.Sending) R.string.limit_sending else R.string.limit_send),
                    { vm.sendSoll(device.key, draft) },
                    Modifier.fillMaxWidth(),
                    enabled = send != SollSend.Sending && abs(draft - wioSoll) > 0.01 || device.sollPending != null && send !is SollSend.Sending,
                )
                // Stand des Abgleichs mit dem Wio
                val pending = device.sollPending
                when {
                    send is SollSend.Failed -> Hint(stringResource(R.string.limit_not_sent, send.message), C.Alarm, Ic.Warning)
                    pending != null && now - device.sollPendingSince < Limits.SOLL_CONFIRM_TIMEOUT_MS ->
                        Hint(stringResource(R.string.limit_waiting, fmt(pending)), C.Warn, Ic.Clock)
                    pending != null -> {
                        Hint(stringResource(R.string.limit_no_confirm), C.Alarm, Ic.Warning)
                        SecondaryButton(stringResource(R.string.action_discard), { vm.discardPending(device.key); draft = wioSoll }, Modifier.fillMaxWidth())
                    }
                    else -> Hint(stringResource(R.string.limit_wio_reports, fmt(wioSoll)), C.Muted, Ic.Check)
                }
            }
            SecondaryButton(stringResource(R.string.action_edit_device), { vm.go(Screen.Edit(device.key)) }, Modifier.fillMaxWidth(), icon = Ic.Edit)
            SettingsSections(vm)
        }
    }
}
