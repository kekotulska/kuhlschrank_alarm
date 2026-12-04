package ch.zhaw.coolguard.alarm

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import androidx.core.net.toUri
import ch.zhaw.coolguard.R

/**
 * Eigene Wecktöne der App (res/raw, synthetisch erzeugt mit tools/wecktoene_erzeugen.py).
 * [strong] = deutlich (sonst dezent).
 */
enum class AppTone(
    @param:RawRes val raw: Int,
    @param:StringRes val title: Int,
    @param:StringRes val description: Int,
    val strong: Boolean,
) {
    SIRENE(R.raw.alarm_sirene, R.string.tone_sirene, R.string.tone_sirene_sub, true),
    WARNPIEP(R.raw.alarm_warnpiep, R.string.tone_warnpiep, R.string.tone_warnpiep_sub, true),
    GLOCKE(R.raw.alarm_glocke, R.string.tone_glocke, R.string.tone_glocke_sub, false),
    MELODIE(R.raw.alarm_melodie, R.string.tone_melodie, R.string.tone_melodie_sub, false),
}

/** Gewählter Weckton. Gespeichert als Text: "default", "app:SIRENE" oder "phone:<uri>". */
sealed interface ToneChoice {
    /** Standard-Weckton des Handys. */
    data object PhoneDefault : ToneChoice

    data class App(val tone: AppTone) : ToneChoice

    /** Ein bestimmter Ton des Handys (aus der Tonauswahl von Android). */
    data class Phone(val uri: Uri) : ToneChoice

    fun encode(): String = when (this) {
        PhoneDefault -> "default"
        is App -> PREFIX_APP + tone.name
        is Phone -> PREFIX_PHONE + uri
    }

    companion object {
        private const val PREFIX_APP = "app:"
        private const val PREFIX_PHONE = "phone:"

        /** Liest robust: Unbekanntes oder Defektes ergibt den Standard-Weckton. */
        fun decode(text: String?): ToneChoice = when {
            text == null -> PhoneDefault
            text.startsWith(PREFIX_APP) ->
                AppTone.entries.firstOrNull { it.name == text.removePrefix(PREFIX_APP) }?.let { App(it) } ?: PhoneDefault
            text.startsWith(PREFIX_PHONE) ->
                text.removePrefix(PREFIX_PHONE).takeIf { it.isNotBlank() }?.let { Phone(it.toUri()) } ?: PhoneDefault
            else -> PhoneDefault
        }
    }
}

/** Abspielbare Adresse des Tons, oder null für den Standard-Weckton des Handys. */
fun ToneChoice.uri(ctx: Context): Uri? = when (this) {
    ToneChoice.PhoneDefault -> null
    is ToneChoice.App -> Uri.Builder()
        .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
        .authority(ctx.packageName)
        .appendPath(tone.raw.toString())
        .build()
    is ToneChoice.Phone -> uri
}
