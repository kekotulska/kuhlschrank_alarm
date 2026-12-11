package ch.zhaw.coolguard.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ch.zhaw.coolguard.R
import ch.zhaw.coolguard.data.Device
import ch.zhaw.coolguard.net.MqttConfig
import ch.zhaw.coolguard.net.Topics
import kotlinx.coroutines.flow.drop

@Composable
fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    hint: String? = null,
    enabled: Boolean = true,
    capitalize: Boolean = false,
    password: Boolean = false,
    number: Boolean = false,
    error: String? = null,
    multiLine: Boolean = false,
) {
    val colors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = C.Ok, unfocusedBorderColor = C.Border, disabledBorderColor = C.Border,
        errorBorderColor = C.Alarm,
        focusedContainerColor = C.Surface, unfocusedContainerColor = C.Surface, disabledContainerColor = C.SurfaceDim,
        errorContainerColor = C.Surface,
        cursorColor = C.Ok, focusedTextColor = C.Text, unfocusedTextColor = C.Text, disabledTextColor = C.Muted,
        errorTextColor = C.Text,
    )
    val placeholder: (@Composable () -> Unit)? = hint?.let { { Text(it, style = body(16.sp, C.Offline)) } }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = body(13.sp, C.Muted, FontWeight.Medium))
        if (password) {
            // Passwortfeld von Material 3: verdeckt die Eingabe, kein Kopieren. Hält den Text selbst (TextFieldState)
            // und meldet jede Änderung an onChange.
            val state = rememberTextFieldState(value)
            val latest by rememberUpdatedState(onChange)
            LaunchedEffect(state) { snapshotFlow { state.text.toString() }.drop(1).collect { latest(it) } }
            OutlinedSecureTextField(
                state = state,
                enabled = enabled,
                isError = error != null,
                textStyle = body(16.sp),
                placeholder = placeholder,
                shape = RoundedCornerShape(12.dp),
                colors = colors,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            OutlinedTextField(
                value = value,
                onValueChange = onChange,
                enabled = enabled,
                singleLine = !multiLine,
                minLines = if (multiLine) 3 else 1,
                isError = error != null,
                textStyle = body(16.sp),
                placeholder = placeholder,
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(
                    capitalization = if (capitalize || multiLine) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
                    autoCorrectEnabled = multiLine,
                    keyboardType = if (number) KeyboardType.Number else KeyboardType.Text,
                    imeAction = if (multiLine) ImeAction.Default else ImeAction.Next,
                ),
                colors = colors,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (error != null) Text(error, style = body(12.sp, C.Alarm))
    }
}

/** Eingaben für die MQTT-Zugangsdaten (gleich in «hinzufügen» und «bearbeiten»). */
private class MqttInput(device: Device?) {
    var host by mutableStateOf(device?.host ?: Device.DEFAULT_HOST)
    var port by mutableStateOf((device?.port ?: Device.DEFAULT_PORT_TLS).toString())
    var tls by mutableStateOf(device?.tls ?: true)
    var username by mutableStateOf(device?.username.orEmpty())
    var password by mutableStateOf("")
    var topic by mutableStateOf(device?.uplinkTopic.orEmpty())

    val portNumber: Int? get() = port.trim().toIntOrNull()?.takeIf { it in 1..65535 }
    val topicOk: Boolean get() = Topics.isValidUplink(topic)

    /** Ohne Passwort-Prüfung (beim Bearbeiten darf es leer bleiben). */
    val completeExceptPassword: Boolean get() = host.isNotBlank() && portNumber != null && username.isNotBlank() && topicOk

    fun config(passwordToUse: String): MqttConfig? {
        val p = portNumber ?: return null
        return MqttConfig(host.trim(), p, tls, username.trim(), passwordToUse, topic.trim())
    }

    /** Beim Umschalten von TLS den passenden Standard-Port setzen, wenn noch der andere Standard drin steht. */
    fun switchTls(on: Boolean) {
        tls = on
        if (on && port.trim() == Device.DEFAULT_PORT_PLAIN.toString()) port = Device.DEFAULT_PORT_TLS.toString()
        if (!on && port.trim() == Device.DEFAULT_PORT_TLS.toString()) port = Device.DEFAULT_PORT_PLAIN.toString()
    }
}

/** Felder für die MQTT-Zugangsdaten. [onChanged] wird bei jeder Änderung aufgerufen. */
@Composable
private fun MqttFields(input: MqttInput, passwordHint: String?, onChanged: () -> Unit) {
    Field(
        stringResource(R.string.field_uplink_topic), input.topic, { input.topic = it.trim(); onChanged() },
        hint = stringResource(R.string.field_uplink_topic_hint),
        error = if (input.topic.isNotBlank() && !input.topicOk) stringResource(R.string.field_uplink_topic_error) else null,
    )
    Field(stringResource(R.string.field_username), input.username, { input.username = it.trim(); onChanged() })
    Field(stringResource(R.string.field_password), input.password, { input.password = it; onChanged() }, hint = passwordHint, password = true)
    SectionTitle(stringResource(R.string.section_broker))
    Field(stringResource(R.string.field_broker), input.host, { input.host = it.trim(); onChanged() }, hint = Device.DEFAULT_HOST)
    Field(
        stringResource(R.string.field_port), input.port, { input.port = it.filter { c -> c.isDigit() }.take(5); onChanged() },
        number = true,
        error = if (input.port.isNotBlank() && input.portNumber == null) stringResource(R.string.field_port_error) else null,
    )
    ToggleRow(stringResource(R.string.field_tls), stringResource(R.string.field_tls_sub), input.tls, { input.switchTls(it); onChanged() })
    if (!input.tls) Hint(stringResource(R.string.tls_off_warning), C.Warn, Ic.Warning)
}

@Composable
fun AddDeviceScreen(vm: AppViewModel) {
    val lookup by vm.lookup.collectAsState()
    var name by remember { mutableStateOf("") }
    val input = remember { MqttInput(null) }
    val complete = input.completeExceptPassword && input.password.isNotEmpty()

    Column(
        Modifier.fillMaxSize().background(C.Bg).windowInsetsPadding(WindowInsets.safeDrawing).imePadding()
            .verticalScroll(rememberScrollState())
    ) {
        TopBar(stringResource(R.string.action_add_device), stringResource(R.string.add_subtitle), onBack = { vm.back() }) {
            Info(stringResource(R.string.add_hint) + "\n\n" + stringResource(R.string.add_soll_hint))
        }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Field(stringResource(R.string.field_name), name, { name = it }, hint = stringResource(R.string.field_name_hint), capitalize = true)
            MqttFields(input, passwordHint = null, onChanged = { vm.resetLookup() })

            SecondaryButton(
                stringResource(R.string.add_check),
                onClick = { input.config(input.password)?.let { vm.lookup(it) } },
                enabled = complete && lookup != Lookup.Busy,
                modifier = Modifier.fillMaxWidth(), icon = Ic.Search,
            )

            when (val l = lookup) {
                Lookup.Idle -> Unit
                Lookup.Busy -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = C.Ok, strokeWidth = 2.dp)
                    Text(stringResource(R.string.add_searching), style = body(14.sp, C.Muted))
                }
                is Lookup.Found -> Card(Modifier.fillMaxWidth(), bg = C.Ok.copy(alpha = 0.08f), border = C.Ok.copy(alpha = 0.4f)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Ic.Check, null, tint = C.Ok, modifier = Modifier.size(20.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            val m = l.last
                            Text(
                                stringResource(R.string.add_found_sending, Topics.deviceId(l.config.uplinkTopic)),
                                style = body(14.sp, C.OkLight, FontWeight.SemiBold),
                            )
                            Text(
                                stringResource(
                                    R.string.add_found_values,
                                    m.innen?.let { fmt(it) } ?: "–",
                                    m.aussen?.let { fmt(it) } ?: "–",
                                    m.grenzwert?.let { fmt(it) } ?: "–",
                                ),
                                style = body(13.sp, C.Muted),
                            )
                        }
                    }
                }
                is Lookup.NoData -> Card(Modifier.fillMaxWidth(), border = C.Warn.copy(alpha = 0.5f)) {
                    Text(stringResource(R.string.add_no_data_title), style = body(14.sp, C.Warn, FontWeight.SemiBold))
                    Text(stringResource(R.string.add_no_data_text), style = body(13.sp, C.Muted))
                }
                is Lookup.Failed -> Hint(l.message, C.Alarm, Ic.Warning)
            }

            val checked: MqttConfig? = when (val l = lookup) {
                is Lookup.Found -> l.config
                is Lookup.NoData -> l.config
                else -> null
            }
            PrimaryButton(
                stringResource(R.string.action_add),
                onClick = {
                    if (checked != null) {
                        vm.addDevice(name, checked, (lookup as? Lookup.Found)?.last)
                        vm.back()
                    }
                },
                enabled = checked != null,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun EditDeviceScreen(vm: AppViewModel, key: String) {
    val device = vm.devices.collectAsState().value.firstOrNull { it.key == key }
    if (device == null) {
        LaunchedEffect(Unit) { vm.back() }
        return
    }
    var name by remember { mutableStateOf(device.name) }
    val input = remember(key) { MqttInput(device) }
    val hasPassword = remember(key) { vm.hasPassword(key) }
    val ready = input.completeExceptPassword && (hasPassword || input.password.isNotEmpty())

    Column(
        Modifier.fillMaxSize().background(C.Bg).windowInsetsPadding(WindowInsets.safeDrawing).imePadding()
            .verticalScroll(rememberScrollState())
    ) {
        TopBar(stringResource(R.string.action_edit_device), device.deviceId, onBack = { vm.back() }) {
            Info(stringResource(R.string.add_hint))
        }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Field(stringResource(R.string.field_name), name, { name = it }, capitalize = true)
            MqttFields(
                input,
                passwordHint = stringResource(if (hasPassword) R.string.field_password_keep else R.string.field_password_missing),
                onChanged = {},
            )
            PrimaryButton(
                stringResource(R.string.action_save),
                onClick = {
                    val port = input.portNumber ?: return@PrimaryButton
                    vm.updateDevice(
                        device.copy(
                            name = name.trim().ifBlank { device.name },
                            host = input.host.trim(),
                            port = port,
                            tls = input.tls,
                            username = input.username.trim(),
                            uplinkTopic = input.topic.trim(),
                        ),
                        input.password,
                    )
                    vm.back()
                },
                enabled = ready,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
