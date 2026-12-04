package ch.zhaw.coolguard.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.zhaw.coolguard.R
import ch.zhaw.coolguard.alarm.AlarmEngine
import ch.zhaw.coolguard.alarm.AlarmEngine.Status
import ch.zhaw.coolguard.data.Connection
import ch.zhaw.coolguard.data.Device
import ch.zhaw.coolguard.data.Measurement
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(vm: AppViewModel, perms: PermState, onPermsChanged: () -> Unit) {
    val devices by vm.devices.collectAsState()
    val alarms by vm.alarms.collectAsState()
    val now by vm.now.collectAsStateWithLifecycle()
    val conn by vm.connection.collectAsState()
    val message by vm.message.collectAsState()
    var editing by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Device?>(null) }
    val ctx = LocalContext.current

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onPermsChanged() }

    val alarmCount = devices.count { alarms[it.key]?.active == true }
    val online = devices.count { val s = alarms[it.key]?.status; s != null && s != Status.OFFLINE && s != Status.UNKNOWN }

    Box(Modifier.fillMaxSize().background(C.Bg)) {
        LazyColumn(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Logo(36.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Wordmark(22.sp)
                        val deviceCount = if (devices.size == 1) stringResource(R.string.home_devices_one)
                        else stringResource(R.string.home_devices_many, devices.size)
                        val countText = when {
                            devices.isEmpty() -> stringResource(R.string.home_no_device)
                            alarmCount > 0 -> stringResource(R.string.home_count_alarm, deviceCount, alarmCount)
                            else -> stringResource(R.string.home_count_ok, deviceCount)
                        }
                        Text(countText, style = body(13.sp, C.Muted))
                    }
                    if (devices.isNotEmpty()) {
                        TextButton(onClick = { editing = !editing }) {
                            Text(stringResource(if (editing) R.string.action_done else R.string.action_edit), style = body(14.sp, C.Ok, FontWeight.SemiBold))
                        }
                    }
                    IconButton(onClick = { vm.go(Screen.Settings) }) {
                        Icon(Ic.Sliders, contentDescription = stringResource(R.string.title_settings), tint = C.Text)
                    }
                }
            }

            // Alarm-Hinweis
            devices.filter { alarms[it.key]?.active == true }.forEach { d ->
                item(key = "alarm-${d.key}") {
                    val a = alarms[d.key]!!
                    AlarmBanner(d, a) { vm.go(Screen.Dev(d.key)) }
                }
            }

            if (!perms.allEssential) {
                item {
                    PermissionCard(perms,
                        onNotifications = {
                            if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            else openNotificationSettings(ctx)
                        },
                        onFullScreen = { openFullScreenSettings(ctx) },
                        onOverlay = { openOverlaySettings(ctx) },
                        onBattery = { openBatterySettings(ctx) },
                    )
                }
            }

            item {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.home_devices_title), style = num(18.sp), modifier = Modifier.weight(1f))
                    if (devices.isNotEmpty()) Text(stringResource(R.string.home_online, online, devices.size), style = body(13.sp, C.Muted))
                }
            }

            if (devices.isEmpty()) {
                item {
                    Card(Modifier.fillMaxWidth(), padding = 20.dp) {
                        Text(stringResource(R.string.home_empty), style = body(15.sp, C.Muted))
                    }
                }
            }

            items(devices, key = { it.key }) { d ->
                DeviceCard(vm, d, alarms[d.key], now, editing, onOpen = { vm.go(Screen.Dev(d.key)) }, onRemove = { confirm = d })
            }

            item {
                PrimaryButton(stringResource(R.string.action_add_device), onClick = { vm.resetLookup(); vm.go(Screen.Add) }, modifier = Modifier.fillMaxWidth(), icon = Ic.Plus)
            }

            item {
                val connText = when (val c = conn) {
                    Connection.Connected -> stringResource(R.string.home_conn_connected)
                    Connection.Connecting -> stringResource(R.string.home_conn_connecting)
                    Connection.NoDevices, Connection.Off -> stringResource(R.string.home_conn_idle)
                    is Connection.Error -> stringResource(R.string.home_conn_error, connectionErrorText(c))
                }
                Text(connText, style = body(12.sp, if (conn is Connection.Error) C.Warn else C.Muted), modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
            }
        }

        // Rückgängig nach dem Entfernen
        if (message != null) {
            LaunchedEffect(message) {
                delay(6000)
                vm.forgetRemoved()
                vm.showMessage(null)
            }
            Row(
                Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp)
                    .fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.Surface)
                    .border(1.dp, C.Border, RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(message ?: "", style = body(14.sp), modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.undoRemove() }) { Text(stringResource(R.string.action_undo), style = body(14.sp, C.Ok, FontWeight.SemiBold)) }
            }
        }
    }

    confirm?.let { d ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            containerColor = C.Surface,
            title = { Text(stringResource(R.string.remove_title, d.name), style = num(20.sp)) },
            text = { Text(stringResource(R.string.remove_text), style = body(14.sp, C.Muted)) },
            confirmButton = {
                TextButton(onClick = { vm.removeDevice(d.key); confirm = null; if (vm.devices.value.isEmpty()) editing = false }) {
                    Text(stringResource(R.string.action_remove), style = body(14.sp, C.Alarm, FontWeight.SemiBold))
                }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.action_cancel), style = body(14.sp, C.Text)) } },
        )
    }
}

@Composable
private fun AlarmBanner(d: Device, a: AlarmEngine.DeviceAlarm, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick), bg = C.AlarmBg, border = C.AlarmBorder) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Ic.Warning, null, tint = C.Alarm, modifier = Modifier.size(24.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val innen = a.last?.innen
                Text(stringResource(R.string.banner_title, d.name, innen?.let { fmt(it) } ?: "–"), style = body(16.sp, C.AlarmText, FontWeight.SemiBold))
                val text = when {
                    a.acknowledged -> stringResource(R.string.banner_text_ack, fmt(a.soll))
                    else -> stringResource(R.string.banner_text, fmt(a.soll))
                }
                Text(text, style = body(14.sp, C.AlarmMuted))
            }
        }
    }
}

@Composable
private fun DeviceCard(
    vm: AppViewModel,
    d: Device,
    a: AlarmEngine.DeviceAlarm?,
    now: Long,
    editing: Boolean,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
) {
    val status = a?.status ?: Status.UNKNOWN
    val l = look(status)
    val version by vm.sampleVersion.collectAsState()
    val spark by produceState(emptyList<Measurement>(), d.key, version / 6) {
        value = vm.history(d.key, System.currentTimeMillis() - 3_600_000L)
    }
    val offline = status == Status.OFFLINE || status == Status.UNKNOWN
    Card(
        Modifier.fillMaxWidth().clickable(enabled = !editing, onClick = onOpen),
        bg = if (status == Status.OFFLINE) C.SurfaceDim else C.Surface,
        border = if (status == Status.ALARM) C.AlarmBorder else C.Border,
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(d.name, style = num(18.sp))
                val agoText = if (status == Status.OFFLINE) stringResource(R.string.card_last_seen, ago(a?.lastSeen, now))
                else ago(a?.last?.ts ?: a?.lastSeen, now)
                Text("${d.deviceId} · $agoText", style = body(13.sp, C.Muted))
            }
            Pill(stringResource(l.label), l)
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(a?.last?.innen?.let { fmt(it) } ?: "–", style = num(36.sp, l.value))
                    Text(" °C", style = num(16.sp, C.Muted), modifier = Modifier.padding(top = 6.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.label_outside), style = body(13.sp, C.Muted))
                    val outside = a?.last?.aussen
                    Text(
                        when {
                            outside != null -> stringResource(R.string.value_celsius, fmt(outside))
                            offline -> stringResource(R.string.card_no_data)
                            else -> "–"
                        },
                        style = body(13.sp, C.OutValue, FontWeight.SemiBold))
                }
            }
            when {
                editing -> SecondaryButton(stringResource(R.string.action_remove), onRemove, color = C.Alarm, border = C.AlarmBorder, icon = Ic.Trash, height = 44.dp)
                offline -> Text(stringResource(R.string.card_no_connection), style = body(13.sp, C.Muted))
                else -> Sparkline(spark, l.color, Modifier.width(120.dp).height(40.dp))
            }
        }
    }
}

@Composable
private fun PermissionCard(p: PermState, onNotifications: () -> Unit, onFullScreen: () -> Unit, onOverlay: () -> Unit, onBattery: () -> Unit) {
    Card(Modifier.fillMaxWidth(), border = C.Warn.copy(alpha = 0.5f)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Ic.Bell, null, tint = C.Warn)
            Text(stringResource(R.string.perm_title), style = body(15.sp, C.Text, FontWeight.SemiBold))
        }
        if (!p.notifications) PermRow(R.string.perm_notif_title, R.string.perm_notif_text, R.string.action_allow, onNotifications)
        if (!p.fullScreen) PermRow(R.string.perm_fs_title, R.string.perm_fs_text, R.string.action_open, onFullScreen)
        if (!p.overlay) PermRow(R.string.perm_overlay_title, R.string.perm_overlay_text, R.string.action_open, onOverlay)
        if (!p.battery) PermRow(R.string.perm_battery_title, R.string.perm_battery_text, R.string.action_open, onBattery)
    }
}

@Composable
private fun PermRow(@StringRes title: Int, @StringRes sub: Int, @StringRes action: Int, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(title), style = body(14.sp, C.Text, FontWeight.Medium), modifier = Modifier.weight(1f, fill = false))
            Info(stringResource(sub))
        }
        PrimaryButton(stringResource(action), onClick, height = 40.dp)
    }
}
