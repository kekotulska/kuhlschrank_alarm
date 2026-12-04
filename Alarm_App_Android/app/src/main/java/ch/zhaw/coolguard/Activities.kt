package ch.zhaw.coolguard

import android.app.Application
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ch.zhaw.coolguard.alarm.Forward
import ch.zhaw.coolguard.alarm.Notifications
import ch.zhaw.coolguard.data.Hub
import ch.zhaw.coolguard.service.MonitorService
import ch.zhaw.coolguard.ui.AddDeviceScreen
import ch.zhaw.coolguard.ui.AlarmScreen
import ch.zhaw.coolguard.ui.AppViewModel
import ch.zhaw.coolguard.ui.CoolGuardTheme
import ch.zhaw.coolguard.ui.DeviceScreen
import ch.zhaw.coolguard.ui.EditDeviceScreen
import ch.zhaw.coolguard.ui.HomeScreen
import ch.zhaw.coolguard.ui.PermState
import ch.zhaw.coolguard.ui.Screen
import ch.zhaw.coolguard.ui.SettingsScreen
import ch.zhaw.coolguard.ui.permState

class CoolGuardApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifications.ensureChannels(this)
        Hub.get(this)
    }
}

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()
    private var perms by mutableStateOf<PermState?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        perms = permState(this)
        handleIntent(intent)
        setContent {
            CoolGuardTheme {
                val screen = vm.stack.lastOrNull() ?: Screen.Home
                BackHandler(enabled = vm.stack.size > 1) { vm.back() }
                when (screen) {
                    Screen.Home -> HomeScreen(vm, perms ?: permState(this)) { perms = permState(this) }
                    Screen.Add -> AddDeviceScreen(vm)
                    is Screen.Edit -> EditDeviceScreen(vm, screen.key)
                    is Screen.Dev -> DeviceScreen(vm, screen.key, screen.tab)
                    Screen.Settings -> SettingsScreen(vm)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent?.getStringExtra(Notifications.EXTRA_DEVICE_KEY)?.let { vm.openDevice(it) }
    }

    override fun onStart() {
        super.onStart()
        // Während die App offen ist, läuft die Überwachung immer
        if (vm.devices.value.isNotEmpty()) MonitorService.start(this)
    }

    override fun onResume() {
        super.onResume()
        perms = permState(this)
        Notifications.ensureChannels(this)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !vm.settings.value.backgroundService) MonitorService.stop(this)
    }
}

/** Vollbild-Wecker, erscheint auch über dem Sperrbildschirm. */
class AlarmActivity : ComponentActivity() {
    private var deviceKey by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        deviceKey = intent.getStringExtra(Notifications.EXTRA_DEVICE_KEY)
        val hub = Hub.get(this)
        setContent {
            CoolGuardTheme {
                AlarmScreen(
                    hub = hub,
                    deviceKey = deviceKey,
                    onAcknowledge = { k -> acknowledge(k) },
                    onWhatsApp = { k ->
                        val s = hub.settings.settings.value
                        forward(k, Forward.whatsapp(this, Forward.text(this, s, hub.devices.get(k)?.name.orEmpty()), s.whatsappNumber))
                    },
                    onCall = { k -> forward(k, Forward.dial(hub.settings.settings.value.callNumber)) },
                    onOpenApp = { k ->
                        startActivity(
                            Intent(this, MainActivity::class.java)
                                .putExtra(Notifications.EXTRA_DEVICE_KEY, k)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        )
                        finish()
                    },
                )
            }
        }
    }

    private fun acknowledge(key: String) {
        Hub.get(this).acknowledge(key)
        MonitorService.send(this, MonitorService.ACTION_ACK, key)
    }

    /** Alarm bestätigen, dann WhatsApp oder Telefon öffnen. Ist das Handy gesperrt, fragt Android zuerst nach dem Entsperren. */
    private fun forward(key: String, intent: Intent) {
        acknowledge(key)
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard?.isKeyguardLocked == true) {
            keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = startExternal(intent)
            })
        } else {
            startExternal(intent)
        }
    }

    private fun startExternal(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.forward_no_app, Toast.LENGTH_LONG).show()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        deviceKey = intent.getStringExtra(Notifications.EXTRA_DEVICE_KEY)
    }
}
