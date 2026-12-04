package ch.zhaw.coolguard.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat

/** Was der App noch fehlt, damit der Wecker sicher kommt. */
data class PermState(
    val notifications: Boolean,
    val fullScreen: Boolean,
    val battery: Boolean,
    val dndAccess: Boolean,
    /** «Über anderen Apps anzeigen»: Wecker im Vollbild, auch wenn das Handy gerade benutzt wird. */
    val overlay: Boolean,
) {
    val allEssential get() = notifications && fullScreen && battery && overlay
}

fun permState(ctx: Context): PermState {
    val nm = ctx.getSystemService(NotificationManager::class.java)
    val notif = if (Build.VERSION.SDK_INT >= 33)
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    else nm.areNotificationsEnabled()
    val fsi = if (Build.VERSION.SDK_INT >= 34) nm.canUseFullScreenIntent() else true
    val pm = ctx.getSystemService(PowerManager::class.java)
    return PermState(
        notifications = notif && nm.areNotificationsEnabled(),
        fullScreen = fsi,
        battery = pm.isIgnoringBatteryOptimizations(ctx.packageName),
        dndAccess = nm.isNotificationPolicyAccessGranted,
        overlay = Settings.canDrawOverlays(ctx),
    )
}

private fun Context.tryStart(vararg intents: Intent) {
    for (i in intents) {
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: Exception) {
        }
    }
}

fun openNotificationSettings(ctx: Context) = ctx.tryStart(
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName),
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")),
)

fun openFullScreenSettings(ctx: Context) {
    if (Build.VERSION.SDK_INT >= 34) {
        ctx.tryStart(
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${ctx.packageName}")),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")),
        )
    }
}

fun openOverlaySettings(ctx: Context) = ctx.tryStart(
    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")),
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")),
)

/** Akku-Optimierung für CoolGuard ausschalten (App wird nicht über Play verteilt, darum erlaubt). */
@SuppressLint("BatteryLife")
fun openBatterySettings(ctx: Context) = ctx.tryStart(
    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")),
    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
)

fun openDndAccess(ctx: Context) = ctx.tryStart(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))

/** Einstellungen von "Bitte nicht stören", um CoolGuard als Ausnahme zuzulassen. */
fun openDndSettings(ctx: Context) = ctx.tryStart(
    Intent("android.settings.ZEN_MODE_PRIORITY_SETTINGS"),
    Intent("android.settings.ZEN_MODE_SETTINGS"),
    Intent(Settings.ACTION_SOUND_SETTINGS),
)
