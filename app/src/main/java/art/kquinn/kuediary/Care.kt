// v2026.12.27
package art.kquinn.kuediary

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.util.Locale

/**
 * Somebody to talk to, for when a page isn't enough. Nothing written is sent anywhere: the words are only read here.
 */
object Care {
    /** A line to ring, for the country the phone is set to; the rest of the world has [ELSEWHERE]. */
    class Line(val name: String, val number: String)

    fun line(country: String = Locale.getDefault().country): Line? =
        when (country.uppercase(Locale.ROOT)) {
            "GB",
            "IE" -> Line("Samaritans", "116 123")
            "US",
            "CA" -> Line("Crisis Lifeline", "988")
            "AU" -> Line("Lifeline", "13 11 14")
            "NZ" -> Line("Need to talk?", "1737")
            else -> null
        }

    /** The number for somebody in danger now. */
    fun emergency(country: String = Locale.getDefault().country): String =
        when (country.uppercase(Locale.ROOT)) {
            "GB",
            "IE" -> "999"
            "US",
            "CA" -> "911"
            "AU" -> "000"
            "NZ" -> "111"
            else -> "112"
        }

    /** Free helplines in every country, by country. */
    const val ELSEWHERE = "https://findahelpline.com"

    private val SIGNS =
        listOf(
            "kill myself",
            "killing myself",
            "end my life",
            "ending my life",
            "take my own life",
            "taking my own life",
            "end it all",
            "suicid",
            "want to die",
            "wish i was dead",
            "wish i were dead",
            "wish i wasn't here",
            "better off without me",
            "better off dead",
            "don't want to be here any",
            "don't want to live",
            "no reason to live",
            "hurt myself",
            "hurting myself",
            "harm myself",
            "harming myself",
            "self harm",
            "self-harm",
        )

    /** Whether [text] says somebody may be in danger. */
    fun near(text: String): Boolean {
        val plain = text.lowercase(Locale.ROOT).replace('\u2019', '\'').replace(Regex("\\s+"), " ")
        return SIGNS.any { it in plain }
    }

    /** Opens the phone with the number ready; nothing is rung until Call is pressed. */
    fun ring(context: Context, line: Line) =
        open(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + line.number.filter { it.isDigit() }))) {
            "This device can't ring. The number is " + line.number
        }

    fun more(context: Context) =
        open(context, Intent(Intent.ACTION_VIEW, Uri.parse(ELSEWHERE))) { "Helplines are at findahelpline.com" }

    private fun open(context: Context, intent: Intent, otherwise: () -> String) {
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { Diary.told = otherwise() }
    }
}
