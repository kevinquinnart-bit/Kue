// v2026.12.25
package android.telephony

import android.app.PendingIntent
import kue.base.toE164

object PhoneNumberUtils {
    /** A number with its country in front, as "+44…"; null when it isn't one. */
    fun formatNumberToE164(number: String, country: String): String? = toE164(number, country)
}

/** An iPhone sends a text only from its own page, with the person's own tap. */
class SmsManager {
    fun divideMessage(words: String): ArrayList<String> = arrayListOf(words)

    fun sendMultipartTextMessage(
        to: String,
        from: String?,
        parts: ArrayList<String>,
        sent: ArrayList<PendingIntent>?,
        got: ArrayList<PendingIntent>?,
    ) = throw UnsupportedOperationException("an iPhone sends texts from its own page")

    companion object {
        fun getDefault(): SmsManager = SmsManager()
    }
}
