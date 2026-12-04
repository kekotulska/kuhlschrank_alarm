package ch.zhaw.coolguard.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import ch.zhaw.coolguard.R
import ch.zhaw.coolguard.alarm.Forward
import ch.zhaw.coolguard.data.AppSettings

/** Abschnitt «Alarm weiterleiten»: Nachricht, WhatsApp-Kontakt und Anruf-Kontakt. */
@Composable
fun ForwardSettings(vm: AppViewModel, s: AppSettings) {
    val default = stringResource(R.string.forward_text_default)
    var text by remember { mutableStateOf(s.forwardText.ifBlank { default }) }
    Field(
        stringResource(R.string.forward_text_label), text,
        { v ->
            text = v
            vm.updateSettings { it.copy(forwardText = if (v == default) "" else v) }
        },
        multiLine = true,
    )
    ContactRow(
        stringResource(R.string.forward_whatsapp_label), s.whatsappName, s.whatsappNumber, stringResource(R.string.forward_whatsapp_none),
        onPicked = { name, number -> vm.updateSettings { it.copy(whatsappName = name, whatsappNumber = number) } },
    )
    ContactRow(
        stringResource(R.string.forward_call_label), s.callName, s.callNumber, stringResource(R.string.forward_call_none),
        onPicked = { name, number -> vm.updateSettings { it.copy(callName = name, callNumber = number) } },
    )
}

/** Kontakt-Zeile: Antippen öffnet die Kontakte, der Papierkorb entfernt den Kontakt (leere Werte). */
@Composable
private fun ContactRow(label: String, name: String, number: String, none: String, onPicked: (String, String) -> Unit) {
    val ctx = LocalContext.current
    val failed = stringResource(R.string.forward_pick_failed)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        if (result.resultCode != Activity.RESULT_OK || uri == null) return@rememberLauncherForActivityResult
        val picked = Forward.readPicked(ctx, uri)
        if (picked == null) Toast.makeText(ctx, failed, Toast.LENGTH_LONG).show() else onPicked(picked.first, picked.second)
    }
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) {
            try {
                picker.launch(Forward.pickIntent())
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(ctx, R.string.forward_no_app, Toast.LENGTH_LONG).show()
            }
        }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = body(15.sp, C.Text, FontWeight.Medium))
            Text(if (number.isEmpty()) none else stringResource(R.string.forward_contact, name, number), style = body(13.sp, C.Muted))
        }
        if (number.isNotEmpty()) {
            IconButton(onClick = { onPicked("", "") }, modifier = Modifier.size(36.dp)) {
                Icon(Ic.Trash, contentDescription = stringResource(R.string.cd_remove_contact), tint = C.Muted, modifier = Modifier.size(18.dp))
            }
        }
        Text(stringResource(R.string.action_choose), style = body(14.sp, C.Ok, FontWeight.SemiBold))
    }
}
