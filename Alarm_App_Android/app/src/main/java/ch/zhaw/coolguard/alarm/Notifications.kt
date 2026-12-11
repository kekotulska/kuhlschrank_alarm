package ch.zhaw.coolguard.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import androidx.core.app.NotificationCompat
import ch.zhaw.coolguard.AlarmActivity
import ch.zhaw.coolguard.MainActivity
import ch.zhaw.coolguard.R
import ch.zhaw.coolguard.data.Device
import ch.zhaw.coolguard.service.MonitorService
import ch.zhaw.coolguard.ui.fmt
import ch.zhaw.coolguard.ui.fmtDiff
import ch.zhaw.coolguard.ui.timeOfDay

/** Benachrichtigungskanäle und alle Meldungen der App. */
object Notifications {
    const val CH_MONITOR = "monitor"
    private const val CH_ALARM = "alarm"
    private const val CH_ALARM_DND = "alarm_dnd"
    const val CH_INFO = "info"

    const val ID_ONGOING = 1
    const val ID_ALARM = 2
    private const val ID_CLEAR = 100
    private const val ID_OFFLINE = 1000

    const val EXTRA_DEVICE_KEY = "device_key"

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_MONITOR, ctx.getString(R.string.ch_monitor), NotificationManager.IMPORTANCE_LOW).apply {
                description = ctx.getString(R.string.ch_monitor_desc)
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_INFO, ctx.getString(R.string.ch_info), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = ctx.getString(R.string.ch_info_desc)
            }
        )
        // Alarm-Kanal: Ton und Vibration spielt die App selbst (AlarmPlayer), darum hier ohne Ton.
        nm.createNotificationChannel(alarmChannel(ctx, CH_ALARM, bypassDnd = false))
        // Hat CoolGuard Zugriff auf "Bitte nicht stören", darf ein zweiter Kanal diesen Modus durchbrechen.
        // Kanaleinstellungen lassen sich nachträglich nicht ändern, darum ein eigener Kanal.
        if (nm.isNotificationPolicyAccessGranted && nm.getNotificationChannel(CH_ALARM_DND) == null) {
            nm.createNotificationChannel(alarmChannel(ctx, CH_ALARM_DND, bypassDnd = true))
        }
    }

    private fun alarmChannel(ctx: Context, id: String, bypassDnd: Boolean) =
        NotificationChannel(id, ctx.getString(R.string.ch_alarm), NotificationManager.IMPORTANCE_HIGH).apply {
            description = ctx.getString(R.string.ch_alarm_desc)
            setSound(null, null)
            enableVibration(false)
            enableLights(true)
            lightColor = Color.RED
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(bypassDnd)
        }

    private fun alarmChannelId(ctx: Context): String {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val dnd = nm.getNotificationChannel(CH_ALARM_DND)
        return if (dnd != null && dnd.canBypassDnd()) CH_ALARM_DND else CH_ALARM
    }

    fun ongoing(ctx: Context, title: String, text: String): Notification =
        NotificationCompat.Builder(ctx, CH_MONITOR)
            .setSmallIcon(R.drawable.ic_stat_coolguard)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp(ctx, null, 10))
            .addAction(0, ctx.getString(R.string.action_stop), serviceAction(ctx, MonitorService.ACTION_STOP, null, 11))
            .build()

    /** Öffnet den Vollbild-Wecker für ein Gerät. */
    fun alarmScreen(ctx: Context, key: String): Intent =
        Intent(ctx, AlarmActivity::class.java)
            .putExtra(EXTRA_DEVICE_KEY, key)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)

    /**
     * Meldung zum Wecker mit «Alarm bestätigen».
     * popup = true: Alarm-Kanal mit Full-Screen-Intent (öffnet bei gesperrtem oder dunklem Handy den Vollbild-Wecker).
     * popup = false: Der Wecker ist schon direkt offen, die Meldung liegt nur still in der Leiste (kein Banner oben).
     */
    fun alarm(ctx: Context, device: Device, innen: Double?, soll: Double, since: Long?, popup: Boolean): Notification {
        val fullScreen = PendingIntent.getActivity(
            ctx, 20, alarmScreen(ctx, device.key),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = if (innen != null) ctx.getString(R.string.n_alarm_title, fmt(innen)) else ctx.getString(R.string.ch_alarm)
        val text = listOfNotNull(
            device.name,
            ctx.getString(R.string.n_soll, fmt(soll)),
            innen?.let { ctx.getString(R.string.value_celsius, fmtDiff(it - soll)) },
            since?.let { ctx.getString(R.string.n_since, timeOfDay(it)) },
        ).joinToString(" · ")
        return NotificationCompat.Builder(ctx, if (popup) alarmChannelId(ctx) else CH_MONITOR)
            .setSmallIcon(R.drawable.ic_stat_coolguard)
            .setColor(0xFFFF6B5B.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(if (popup) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .apply { if (popup) setFullScreenIntent(fullScreen, true) else setSilent(true) }
            .setContentIntent(fullScreen)
            .addAction(0, ctx.getString(R.string.action_ack), serviceAction(ctx, MonitorService.ACTION_ACK, device.key, 21))
            .build()
    }

    fun showClear(ctx: Context, device: Device, innen: Double?) {
        val n = NotificationCompat.Builder(ctx, CH_INFO)
            .setSmallIcon(R.drawable.ic_stat_coolguard)
            .setContentTitle(ctx.getString(R.string.n_clear_title, innen?.let { fmt(it) } ?: "–"))
            .setContentText(ctx.getString(R.string.n_clear_text, device.name, timeOfDay(System.currentTimeMillis())))
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx, device.key, 30))
            .build()
        notify(ctx, ID_CLEAR + (device.key.hashCode() and 0xFF), n)
    }

    fun showOffline(ctx: Context, device: Device, minutes: Int) {
        val n = NotificationCompat.Builder(ctx, CH_INFO)
            .setSmallIcon(R.drawable.ic_stat_coolguard)
            .setContentTitle(ctx.getString(R.string.n_offline_title, device.name))
            .setContentText(ctx.getString(R.string.n_offline_text, minutes))
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx, device.key, 40))
            .build()
        notify(ctx, ID_OFFLINE + (device.key.hashCode() and 0xFF), n)
    }

    fun cancelOffline(ctx: Context, device: Device) {
        ctx.getSystemService(NotificationManager::class.java).cancel(ID_OFFLINE + (device.key.hashCode() and 0xFF))
    }

    fun notify(ctx: Context, id: Int, n: Notification) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.areNotificationsEnabled()) nm.notify(id, n)
    }

    fun cancel(ctx: Context, id: Int) {
        ctx.getSystemService(NotificationManager::class.java).cancel(id)
    }

    fun openApp(ctx: Context, deviceKey: String?, requestCode: Int): PendingIntent =
        PendingIntent.getActivity(
            ctx, requestCode,
            Intent(ctx, MainActivity::class.java)
                .putExtra(EXTRA_DEVICE_KEY, deviceKey)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun serviceAction(ctx: Context, action: String, key: String?, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            ctx, requestCode + (key?.hashCode()?.and(0xFFF) ?: 0) * 100,
            Intent(ctx, MonitorService::class.java).setAction(action).putExtra(EXTRA_DEVICE_KEY, key),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}
