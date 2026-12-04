package ch.zhaw.coolguard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import ch.zhaw.coolguard.R
import ch.zhaw.coolguard.data.Connection

/** Einstellungen der App (ohne Gerät), erreichbar über das Symbol auf Home. */
@Composable
fun SettingsScreen(vm: AppViewModel) {
    Column(
        Modifier.fillMaxSize().background(C.Bg).windowInsetsPadding(WindowInsets.safeDrawing).imePadding()
            .verticalScroll(rememberScrollState())
    ) {
        TopBar(stringResource(R.string.title_settings), stringResource(R.string.settings_subtitle_all), onBack = { vm.back() })
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SettingsSections(vm)
        }
    }
}

/** Gemeinsame Abschnitte (auch im Reiter "Einstellungen" eines Geräts). */
@Composable
fun SettingsSections(vm: AppViewModel) {
    val s by vm.settings.collectAsState()
    val ctx = LocalContext.current
    var perms by remember { mutableStateOf(permState(ctx)) }
    LifecycleResumeEffect(Unit) {
        perms = permState(ctx)
        onPauseOrDispose { }
    }

    // --- Benachrichtigungen
    SectionTitle(stringResource(R.string.sec_notifications))
    Card(Modifier.fillMaxWidth()) {
        ToggleRow(stringResource(R.string.set_alarm), stringResource(R.string.set_alarm_sub), s.alarmEnabled, { v -> vm.updateSettings { it.copy(alarmEnabled = v) } })
        ToggleRow(stringResource(R.string.set_sound), stringResource(R.string.set_sound_sub), s.soundAndVibration, { v -> vm.updateSettings { it.copy(soundAndVibration = v) } }, enabled = s.alarmEnabled)
        ToggleRow(stringResource(R.string.set_clear), stringResource(R.string.set_clear_sub), s.notifyClear, { v -> vm.updateSettings { it.copy(notifyClear = v) } })
        if (!perms.notifications) {
            Hint(stringResource(R.string.set_notif_off), C.Warn, Ic.Warning)
            SecondaryButton(stringResource(R.string.set_open_notif), { openNotificationSettings(ctx) }, Modifier.fillMaxWidth())
        }
        if (!perms.fullScreen) {
            Hint(stringResource(R.string.set_fs_off), C.Warn, Ic.Warning)
            SecondaryButton(stringResource(R.string.set_allow_fs), { openFullScreenSettings(ctx) }, Modifier.fillMaxWidth())
        }
        if (!perms.overlay) {
            Hint(stringResource(R.string.set_overlay_off), C.Warn, Ic.Warning)
            SecondaryButton(stringResource(R.string.set_allow_overlay), { openOverlaySettings(ctx) }, Modifier.fillMaxWidth())
        }
    }

    // --- Wecker
    SectionTitle(stringResource(R.string.sec_alarm_clock))
    Card(Modifier.fillMaxWidth()) {
        ToggleRow(stringResource(R.string.set_silent), stringResource(R.string.set_silent_sub),
            s.ringInSilent, { v -> vm.updateSettings { it.copy(ringInSilent = v) } }, enabled = s.alarmEnabled && s.soundAndVibration)
        ToggleRow(stringResource(R.string.set_max), stringResource(R.string.set_max_sub),
            s.maxVolume, { v -> vm.updateSettings { it.copy(maxVolume = v) } }, enabled = s.alarmEnabled && s.soundAndVibration)
        ToneSetting(vm, s, enabled = s.alarmEnabled && s.soundAndVibration)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.set_alarm_after), style = body(15.sp, C.Text, FontWeight.Medium))
            Info(stringResource(R.string.set_alarm_after_sub))
        }
        Choice(
            listOf(
                0 to stringResource(R.string.delay_now),
                30 to stringResource(R.string.delay_30),
                60 to stringResource(R.string.delay_60),
                120 to stringResource(R.string.delay_120),
            ),
            s.alarmDelaySec,
        ) { v -> vm.updateSettings { it.copy(alarmDelaySec = v) } }
    }

    // --- Alarm weiterleiten
    SectionTitle(stringResource(R.string.sec_forward), stringResource(R.string.forward_info))
    Card(Modifier.fillMaxWidth()) { ForwardSettings(vm, s) }

    // --- Bitte nicht stören
    SectionTitle(stringResource(R.string.sec_dnd), stringResource(R.string.dnd_text) + "\n\n" + stringResource(R.string.dnd_where))
    Card(Modifier.fillMaxWidth()) {
        if (perms.dndAccess) {
            Hint(stringResource(R.string.dnd_ok), C.Ok, Ic.Check)
        } else {
            PrimaryButton(stringResource(R.string.dnd_allow), { openDndAccess(ctx) }, Modifier.fillMaxWidth())
        }
        SecondaryButton(stringResource(if (perms.dndAccess) R.string.dnd_check else R.string.dnd_open), { openDndSettings(ctx) }, Modifier.fillMaxWidth())
    }

    // --- Verbindung
    SectionTitle(stringResource(R.string.sec_connection), stringResource(R.string.conn_hint))
    ConnectionCard(vm)

    // --- Hintergrund
    SectionTitle(stringResource(R.string.sec_background))
    Card(Modifier.fillMaxWidth()) {
        ToggleRow(stringResource(R.string.set_background), stringResource(R.string.set_background_sub), s.backgroundService,
            { v -> vm.updateSettings { it.copy(backgroundService = v) } })
        if (!perms.battery) {
            Hint(stringResource(R.string.set_battery_hint), C.Warn, Ic.Warning)
            SecondaryButton(stringResource(R.string.set_open_battery), { openBatterySettings(ctx) }, Modifier.fillMaxWidth())
        } else {
            Hint(stringResource(R.string.set_battery_ok), C.Ok, Ic.Check)
        }
    }

    Text(stringResource(R.string.about), style = body(12.sp, C.Offline), modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun Choice(options: List<Pair<Int, String>>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.Bg).border(1.dp, C.Border, RoundedCornerShape(12.dp)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { (v, label) ->
            val on = v == selected
            Box(
                Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(9.dp)).background(if (on) C.AccentBg else Color.Transparent).clickable { onSelect(v) },
                contentAlignment = Alignment.Center,
            ) { Text(label, style = body(14.sp, if (on) C.Text else C.Muted, FontWeight.SemiBold)) }
        }
    }
}

@Composable
private fun ConnectionCard(vm: AppViewModel) {
    val conn by vm.connection.collectAsState()
    val devices by vm.devices.collectAsState()

    Card(Modifier.fillMaxWidth()) {
        InfoRow(stringResource(R.string.info_service), stringResource(R.string.info_service_mqtt))
        devices.map { it.host }.distinct().forEach { host -> InfoRow(stringResource(R.string.field_broker), host) }
        InfoRow(
            stringResource(R.string.info_status),
            when (val c = conn) {
                Connection.Connected -> stringResource(R.string.conn_connected)
                Connection.Connecting -> stringResource(R.string.conn_connecting)
                Connection.NoDevices -> stringResource(R.string.conn_no_devices)
                Connection.Off -> stringResource(R.string.conn_off)
                is Connection.Error -> connectionErrorText(c)
            },
            if (conn == Connection.Connected) C.OkLight else if (conn is Connection.Error) C.Alarm else C.Text,
        )
        SecondaryButton(stringResource(R.string.action_reconnect), { vm.reconnect() }, Modifier.fillMaxWidth(), enabled = devices.isNotEmpty(), icon = Ic.Refresh)
    }
}

@Composable
private fun InfoRow(label: String, value: String, color: Color = C.Text) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = body(14.sp, C.Muted))
        Text(value, style = body(14.sp, color, FontWeight.Medium), textAlign = TextAlign.End, modifier = Modifier.padding(start = 12.dp))
    }
}
