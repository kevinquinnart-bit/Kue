// v2026.12.25
package android.telephony

import android.app.PendingIntent

object PhoneNumberUtils {
    /** What stands in front of a number from each country. */
    private val codes =
        mapOf(
            "GB" to "44",
            "IE" to "353",
            "US" to "1",
            "CA" to "1",
            "FR" to "33",
            "DE" to "49",
            "ES" to "34",
            "IT" to "39",
            "PT" to "351",
            "NL" to "31",
            "BE" to "32",
            "CH" to "41",
            "AT" to "43",
            "SE" to "46",
            "NO" to "47",
            "DK" to "45",
            "FI" to "358",
            "PL" to "48",
            "GR" to "30",
            "AU" to "61",
            "NZ" to "64",
            "IN" to "91",
            "ZA" to "27",
            "BR" to "55",
            "MX" to "52",
            "TR" to "90",
            "RO" to "40",
            "CZ" to "420",
        )

    /** A number with its country in front, as "+44…"; null when it isn't one. */
    fun formatNumberToE164(number: String, country: String): String? {
        val plain = number.filter { it.isDigit() || it == '+' }
        val digits = plain.filter { it.isDigit() }
        if (digits.length < 7) return null
        if (plain.startsWith("+")) return "+$digits"
        if (plain.startsWith("00")) return "+" + digits.drop(2)
        val code = codes[country.uppercase()] ?: return null
        // Italy keeps its 0; North America has none.
        return "+$code" + if (code == "39") digits else digits.removePrefix("0")
    }

    /** Written with its gaps where a British number has them; any other as it came. */
    fun formatNumber(number: String, country: String): String? {
        val plain = number.filter { it.isDigit() || it == '+' }
        val home =
            when {
                plain.startsWith("+44") -> "0" + plain.drop(3)
                plain.startsWith("0") && !plain.startsWith("00") && country.equals("GB", true) -> plain
                else -> return number
            }
        if (home.length !in 10..11) return number
        val split = if (home.startsWith("02")) 3 else if (home[2] == '1' || home[3] == '1') 4 else 5
        val rest = home.drop(split)
        val shown = home.take(split) + " " + if (rest.length > 6) rest.dropLast(4) + " " + rest.takeLast(4) else rest
        return if (plain.startsWith("+")) "+44 " + shown.drop(1) else shown
    }

    /** The end of a number, which is the same however it is written. */
    fun toCallerIDMinMatch(number: String): String = number.filter { it.isDigit() }.takeLast(7).reversed()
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
    ) {
        throw UnsupportedOperationException("an iPhone sends texts from its own page")
    }

    companion object {
        fun getDefault(): SmsManager = SmsManager()
    }
}
