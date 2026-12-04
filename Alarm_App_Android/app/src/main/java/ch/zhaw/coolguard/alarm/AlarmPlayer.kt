package ch.zhaw.coolguard.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log

/**
 * Weckton und Vibration in Schleife.
 *
 * Der Ton läuft über den Alarm-Kanal (USAGE_ALARM). Der Lautlos-Modus schaltet standardmässig
 * nur Klingelton, Benachrichtigungen und Systemtöne stumm, darum klingelt der Wecker trotzdem.
 * Massgebend ist die Wecker-Lautstärke des Handys.
 */
class AlarmPlayer(context: Context) {
    private val ctx = context.applicationContext
    private val audio = ctx.getSystemService(AudioManager::class.java)
    private var player: MediaPlayer? = null
    private var tone: ToneGenerator? = null
    private var vibrator: Vibrator? = null
    private var savedVolume: Int? = null
    private var focus: AudioFocusRequest? = null

    var isActive = false
        private set

    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    /**
     * @param sound         Ton abspielen (sonst nur Vibration)
     * @param ignoreSilent  auch bei Lautlos/Vibrieren klingeln
     * @param maxVolume     Wecker-Lautstärke während des Alarms auf Maximum
     * @param tone          gewählter Ton (null = Standard-Weckton des Handys)
     */
    @Synchronized
    fun start(sound: Boolean, ignoreSilent: Boolean, maxVolume: Boolean, tone: Uri?) {
        if (isActive) return
        isActive = true
        startVibration()
        if (!sound) return
        if (!ignoreSilent && audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return

        adjustVolume(ignoreSilent, maxVolume)
        requestFocus()
        if (!startPlayer(tone)) startTone()
    }

    @Synchronized
    fun stop() {
        if (!isActive) return
        isActive = false
        try { player?.stop() } catch (_: Exception) { }
        player?.release()
        player = null
        tone?.stopTone()
        tone?.release()
        tone = null
        vibrator?.cancel()
        vibrator = null
        focus?.let { audio.abandonAudioFocusRequest(it) }
        focus = null
        savedVolume?.let {
            try { audio.setStreamVolume(AudioManager.STREAM_ALARM, it, 0) } catch (_: Exception) { }
        }
        savedVolume = null
    }

    private fun adjustVolume(ignoreSilent: Boolean, maxVolume: Boolean) {
        try {
            val current = audio.getStreamVolume(AudioManager.STREAM_ALARM)
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val target = when {
                maxVolume -> max
                ignoreSilent && current == 0 -> (max * 0.6).toInt().coerceAtLeast(1)   // Wecker-Lautstärke steht auf 0
                else -> current
            }
            if (target != current) {
                savedVolume = current
                audio.setStreamVolume(AudioManager.STREAM_ALARM, target, 0)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Lautstärke nicht änderbar", e)
        }
    }

    private fun requestFocus() {
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attrs)
            .build()
        audio.requestAudioFocus(req)
        focus = req
    }

    /** Gewählter Ton; geht er nicht (z.B. gelöscht), der Standard-Weckton des Handys. */
    private fun startPlayer(tone: Uri?): Boolean {
        val candidates: List<Uri?> = listOf(
            tone,
            RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
        )
        for (uri in candidates.filterNotNull().distinct()) {
            try {
                val p = MediaPlayer()
                p.setAudioAttributes(attrs)
                p.setDataSource(ctx, uri)
                p.isLooping = true
                p.prepare()
                p.start()
                player = p
                return true
            } catch (e: Exception) {
                Log.w(TAG, "Ton $uri nicht abspielbar", e)
            }
        }
        return false
    }

    private fun startTone() {
        try {
            tone = ToneGenerator(AudioManager.STREAM_ALARM, 100).also {
                it.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Kein Ersatzton möglich", e)
        }
    }

    private fun startVibration() {
        val v = if (Build.VERSION.SDK_INT >= 31) {
            ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Vibrator::class.java)
        } ?: return
        if (!v.hasVibrator()) return
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 700, 500), 0)
        if (Build.VERSION.SDK_INT >= 33) {
            v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(effect, attrs)
        }
        vibrator = v
    }

    private companion object {
        const val TAG = "AlarmPlayer"
    }
}
