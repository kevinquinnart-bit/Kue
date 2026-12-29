// v2026.12.29
package art.kquinn.kuephone

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.format.TextStyle
import java.util.Locale

/**
 * One health reading's last seven days, from a tap on it in the Kue card. Shown only when KueHealth isn't on this
 * phone; when it is, the tap opens the reading's own page there instead ([Health.show]). Today's number, a bar for each
 * day, the week's average, where steps came from, and the way to KueHealth for the full picture.
 */
object HealthSheet {
    /** Still reading, as opposed to read and not allowed (null). */
    private val LOADING = emptyList<Health.Day>()

    @Composable
    fun Show(key: String) {
        val context = LocalContext.current
        val k = Health.kind(key) ?: return
        val week by
            produceState<List<Health.Day>?>(LOADING, key, Nav.resumes) {
                value = Health.week(context, key, if (key == "steps") Steps.today(context) else null)
            }
        val from by produceState<List<String>?>(null, key) { if (key == "steps") value = Health.sources(context) }
        val emblem: @Composable () -> Unit = {
            if (key == "steps") Sheets.Emblem { WeatherPics.Footprints(24.dp, K.Accent) } else Sheets.Emblem(k.icon)
        }
        Sheets.Frame(k.name, emblem) {
            val w = week
            when {
                w === LOADING -> Words("Reading Health Connect", 13, K.Soft)
                w == null -> {
                    Words("KuePhone can't read " + k.name.lowercase(Locale.UK) + " yet.", 15)
                    Button("Allow", main = true) { Host.askSteps() }
                }
                else -> Week(k, w, from)
            }
            Spacer(Modifier.height(4.dp))
            val get = KueSettings.apps.firstOrNull { it.pkg == Health.KUEHEALTH }
            if (get != null && !Health.kueHealthOn(context))
                Button("Get KueHealth for the full picture", main = true) {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(get.download)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            Button("Open Health Connect") { Steps.open(context) }
        }
    }

    @Composable
    private fun Week(k: Health.Kind, w: List<Health.Day>, from: List<String>?) {
        val today = w.last()
        // Today's number, large, beside its icon.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(k.colour.copy(alpha = 0.28f)),
                contentAlignment = Alignment.Center,
            ) {
                if (k.key == "steps") WeatherPics.Footprints(28.dp, k.colour)
                else KueSettings.Icon(k.icon, 26.dp, k.colour, 2.2f, filled = k.filled)
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Row(verticalAlignment = Alignment.Bottom) {
                    Words(today.value?.let { Health.words(k.key, it) } ?: "-", 32, bold = true)
                    if (k.key in UNITS) {
                        Spacer(Modifier.width(6.dp))
                        Words(k.unit, 15, K.Soft, modifier = Modifier.padding(bottom = 6.dp))
                    }
                }
                Words(
                    when (k.key) {
                        "sleep" -> "Last night"
                        "heart" -> "Today's average"
                        "oxygen" -> "Today's average"
                        "steps" ->
                            if ((today.value ?: 0.0) >= Phone.stepGoal) "Today. Goal reached"
                            else "Today. Goal " + "%,d".format(Locale.UK, Phone.stepGoal)
                        else -> "Today"
                    },
                    13,
                    K.Soft,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Bars(k, w)
        val had = w.mapNotNull { it.value }
        Words(
            if (had.isEmpty()) "Nothing shared this week"
            else "Average this week " + Health.words(k.key, had.average()) + (if (k.key in UNITS) " " + k.unit else ""),
            13,
            K.Soft,
        )
        if (k.key == "steps" && !from.isNullOrEmpty()) Words("From " + from.joinToString(", "), 13, K.Soft)
    }

    /**
     * A bar for each day, the tallest full height; today's bright, the others softer. Its value over it, its day under.
     */
    @Composable
    private fun Bars(k: Health.Kind, w: List<Health.Day>) {
        val top = w.maxOfOrNull { it.value ?: 0.0 }?.takeIf { it > 0 } ?: 1.0
        Row(
            Modifier.fillMaxWidth().height(150.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            w.forEachIndexed { i, d ->
                val last = i == w.lastIndex
                Column(
                    Modifier.weight(1f).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Words(d.value?.let { short(k.key, it) } ?: "", 12, if (last) K.Ink else K.Soft, centre = true)
                    Spacer(Modifier.height(2.dp))
                    val part = ((d.value ?: 0.0) / top).toFloat().coerceIn(0f, 1f)
                    Box(
                        Modifier.fillMaxWidth()
                            .height((96f * part).coerceAtLeast(if (d.value != null) 4f else 2f).dp)
                            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                            .background(
                                if (d.value == null) K.Raised else k.colour.copy(alpha = if (last) 1f else 0.5f)
                            )
                    )
                    Spacer(Modifier.height(4.dp))
                    Words(
                        if (last) "Today" else d.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.UK),
                        12,
                        if (last) K.Ink else K.Soft,
                        bold = last,
                        centre = true,
                    )
                }
            }
        }
    }

    /** Readings whose unit is worth saying beside the number. */
    private val UNITS = setOf("steps", "distance", "calories", "heart")

    /** A day's value short enough to sit over its bar: "8.4k", "3.1", "7h05". */
    private fun short(key: String, v: Double): String =
        when (key) {
            "steps" -> if (v >= 1000) String.format(Locale.UK, "%.1fk", v / 1000) else Math.round(v).toString()
            "distance" -> String.format(Locale.UK, "%.1f", v)
            "sleep" -> Math.round(v).let { (it / 60).toString() + "h" + (it % 60).toString().padStart(2, '0') }
            else -> Health.words(key, v)
        }
}
