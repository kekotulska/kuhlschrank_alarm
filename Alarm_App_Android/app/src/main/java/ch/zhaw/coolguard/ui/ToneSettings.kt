package ch.zhaw.coolguard.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.IntentCompat
import ch.zhaw.coolguard.R
import ch.zhaw.coolguard.alarm.AppTone
import ch.zhaw.coolguard.alarm.ToneChoice
import ch.zhaw.coolguard.alarm.uri
import ch.zhaw.coolguard.data.AppSettings

/**
 * Probehören eines Wecktons. Spielt einmal über den Wecker-Kanal (Wecker-Lautstärke).
 * [playing] ist ein Compose-Zustand, damit Knopf und Symbol sich anpassen.
 */
private class TonePreview(context: Context) {
    private val ctx = context.applicationContext
    private var player: MediaPlayer? = null
    var playing by mutableStateOf<ToneChoice?>(null)
        private set

    fun toggle(choice: ToneChoice) {
        if (playing == choice) stop() else play(choice)
    }

    private fun play(choice: ToneChoice) {
        stop()
        val uri = choice.uri(ctx)
            ?: RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: return
        val p = MediaPlayer()
        try {
            p.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            p.setDataSource(ctx, uri)
            p.setOnCompletionListener { stop() }
            p.prepare()
            p.start()
            player = p
            playing = choice
        } catch (e: Exception) {
            Log.w(TAG, "Probehören nicht möglich: $uri", e)
            p.release()
        }
    }

    fun stop() {
        player?.let {
            try { it.stop() } catch (_: Exception) { }
            it.release()
        }
        player = null
        playing = null
    }

    private companion object {
        const val TAG = "TonePreview"
    }
}

/** Anzeigename des gewählten Tons. */
@Composable
private fun toneName(choice: ToneChoice, s: AppSettings): String = when (choice) {
    ToneChoice.PhoneDefault -> stringResource(R.string.tone_phone_default)
    is ToneChoice.App -> stringResource(choice.tone.title)
    is ToneChoice.Phone -> s.alarmToneTitle.ifBlank { stringResource(R.string.tone_phone_unnamed) }
}

/** Zeile «Weckton» in den Einstellungen; öffnet die Auswahl. */
@Composable
fun ToneSetting(vm: AppViewModel, s: AppSettings, enabled: Boolean) {
    var open by remember { mutableStateOf(false) }
    val choice = ToneChoice.decode(s.alarmTone)
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button) { open = true }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.tone_label), style = body(15.sp, if (enabled) C.Text else C.Muted, FontWeight.Medium))
            Text(toneName(choice, s), style = body(13.sp, C.Muted))
        }
        Text(stringResource(R.string.tone_change), style = body(14.sp, if (enabled) C.Ok else C.Muted, FontWeight.SemiBold))
    }
    if (open) ToneDialog(vm, s, onClose = { open = false })
}

@Composable
private fun ToneDialog(vm: AppViewModel, s: AppSettings, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val preview = remember { TonePreview(ctx) }
    DisposableEffect(Unit) { onDispose { preview.stop() } }
    val selected = ToneChoice.decode(s.alarmTone)
    val pickerTitle = stringResource(R.string.tone_dialog_title)

    // Tonauswahl von Android (alle Wecktöne des Handys)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val uri = result.data?.let { IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java) }
            ?: return@rememberLauncherForActivityResult
        if (uri == Settings.System.DEFAULT_ALARM_ALERT_URI) {
            vm.setTone(ToneChoice.PhoneDefault, "")
        } else {
            val title = try {
                RingtoneManager.getRingtone(ctx, uri)?.getTitle(ctx).orEmpty()
            } catch (_: Exception) {
                ""
            }
            vm.setTone(ToneChoice.Phone(uri), title)
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        containerColor = C.Surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.tone_dialog_title), style = num(20.sp))
                Info(stringResource(R.string.tone_hint))
            }
        },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                ToneGroup(stringResource(R.string.tone_group_strong))
                AppTone.entries.filter { it.strong }.forEach { t ->
                    ToneRow(stringResource(t.title), stringResource(t.description), ToneChoice.App(t), selected, preview) { vm.setTone(it, "") }
                }
                ToneGroup(stringResource(R.string.tone_group_soft))
                AppTone.entries.filter { !it.strong }.forEach { t ->
                    ToneRow(stringResource(t.title), stringResource(t.description), ToneChoice.App(t), selected, preview) { vm.setTone(it, "") }
                }
                ToneGroup(stringResource(R.string.tone_group_phone))
                ToneRow(stringResource(R.string.tone_phone_default), null, ToneChoice.PhoneDefault, selected, preview) { vm.setTone(it, "") }
                if (selected is ToneChoice.Phone) {
                    ToneRow(toneName(selected, s), null, selected, selected, preview) { }
                }
                Text(
                    stringResource(R.string.tone_phone_other),
                    style = body(14.sp, C.Ok, FontWeight.SemiBold),
                    modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) {
                        preview.stop()
                        picker.launch(
                            Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, pickerTitle)
                                .putExtra(
                                    RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                                    (selected as? ToneChoice.Phone)?.uri ?: Settings.System.DEFAULT_ALARM_ALERT_URI,
                                )
                        )
                    }.padding(vertical = 12.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onClose) { Text(stringResource(R.string.action_done), style = body(14.sp, C.Ok, FontWeight.SemiBold)) }
        },
    )
}

@Composable
private fun ToneGroup(title: String) {
    Text(title, style = body(13.sp, C.Muted, FontWeight.Medium), modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
}

@Composable
private fun ToneRow(
    title: String,
    sub: String?,
    choice: ToneChoice,
    selected: ToneChoice,
    preview: TonePreview,
    onSelect: (ToneChoice) -> Unit,
) {
    val isPlaying = preview.playing == choice
    Row(
        Modifier.fillMaxWidth().selectable(selected = choice == selected, role = Role.RadioButton) { onSelect(choice) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = choice == selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(selectedColor = C.Ok, unselectedColor = C.Muted),
        )
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, style = body(15.sp, C.Text, FontWeight.Medium))
            if (sub != null) Text(sub, style = body(12.sp, C.Muted))
        }
        IconButton(onClick = { preview.toggle(choice) }) {
            Icon(
                if (isPlaying) Ic.Stop else Ic.Play,
                contentDescription = stringResource(if (isPlaying) R.string.tone_stop else R.string.tone_preview),
                tint = if (isPlaying) C.Ok else C.Text,
            )
        }
    }
}
