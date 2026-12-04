package ch.zhaw.coolguard.alarm

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import ch.zhaw.coolguard.R
import ch.zhaw.coolguard.data.AppSettings
import java.util.Locale

/**
 * Alarm weiterleiten: WhatsApp-Nachricht vorbereiten oder die Telefon-App öffnen.
 * Beides braucht keine Berechtigung: WhatsApp über den offiziellen Link wa.me,
 * Telefon über ACTION_DIAL (die Person tippt selbst auf «Anrufen»).
 */
object Forward {
    private const val NAME = "{Name}"

    /** Fertige Nachricht für ein Gerät. */
    fun text(ctx: Context, s: AppSettings, deviceName: String): String =
        s.forwardText.ifBlank { ctx.getString(R.string.forward_text_default) }.replace(NAME, deviceName)

    /** Mit Nummer: Chat mit diesem Kontakt. Ohne: WhatsApp fragt, an wen. */
    fun whatsapp(ctx: Context, text: String, number: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${waNumber(ctx, number)}?text=${Uri.encode(text)}"))

    /** Telefon-App mit der Nummer (oder leer). */
    fun dial(number: String): Intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))

    /** Auswahl einer Telefonnummer aus den Kontakten. Liefert nur diesen Eintrag, ohne Leserecht auf alle Kontakte. */
    fun pickIntent(): Intent = Intent(Intent.ACTION_PICK, Phone.CONTENT_URI)

    /** Name und Nummer des gewählten Eintrags, oder null. */
    fun readPicked(ctx: Context, uri: Uri): Pair<String, String>? = try {
        ctx.contentResolver.query(uri, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use null
            val number = c.getString(1)?.trim().orEmpty()
            if (number.isEmpty()) null else (c.getString(0)?.trim().orEmpty().ifEmpty { number } to number)
        }
    } catch (_: Exception) {
        null
    }

    /** wa.me verlangt die Nummer international, nur Ziffern (z.B. 41791234567). */
    private fun waNumber(ctx: Context, number: String): String {
        if (number.isBlank()) return ""
        val country = ctx.getSystemService(TelephonyManager::class.java)?.simCountryIso?.takeIf { it.isNotBlank() }
            ?: Locale.getDefault().country.takeIf { it.isNotBlank() }
            ?: "CH"
        val e164 = PhoneNumberUtils.formatNumberToE164(number, country.uppercase(Locale.ROOT))
        return (e164 ?: number).filter { it.isDigit() }.removePrefix("00")
    }
}
