// v2026.12.24
package art.kquinn.kuephone

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Whether this entry is on [day]: every day it runs over, an all-day one read in UTC as Android keeps it. */
fun Feed.Found.on(day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Boolean {
    val z = if (allDay) ZoneOffset.UTC else zone
    fun date(t: Long) = Instant.ofEpochMilli(t).atZone(z).toLocalDate()
    val first = date(begin)
    val last = if (end > begin) date(end - 1) else first
    return day in first..last
}

/**
 * The diary as the week ahead: seven days across, today in yellow, and under each a yellow dot for something at a time
 * or a blue bar for something all day. A tap on a day shows what is on.
 */
object Week {
    private val DAY = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK)

    /** The strip in [wide] by [tall] dp: as many days as have room, up to seven, as big as fits. */
    @Composable
    fun Strip(events: List<Feed.Found>, context: Context, wide: Float, tall: Float) {
        val allowed = Feed.calendarAllowed(context)
        val font = LocalDensity.current.fontScale
        val days = (wide / 38f).toInt().coerceIn(3, 7)
        val number = minOf(wide / days * 0.44f, tall / 3.5f).coerceIn(12f, 40f)
        val name = (number * 0.68f).coerceIn(10f, 22f)
        val mark = number * 0.34f
        val today = LocalDate.now()
        Row(Modifier.fillMaxWidth()) {
            for (n in 0 until days) {
                val day = today.plusDays(n.toLong())
                val list = events.filter { it.on(day) }
                val says =
                    day.format(DAY) + ", " + if (list.isEmpty()) "nothing on" else list.joinToString { it.title.trim() }
                val open = { if (allowed) Nav.sheet = Sheet.DiaryDay(day.toString()) else Host.askCalendar() }
                Column(
                    Modifier.weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button, onClick = open)
                        .clearAndSetSemantics {
                            contentDescription = says
                            role = Role.Button
                            onClick(null) {
                                open()
                                true
                            }
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.UK).take(3),
                        color = if (n == 0) K.Accent else K.Soft,
                        fontSize = (name / font).sp,
                        lineHeight = (name * 1.35f / font).sp,
                        fontFamily = K.Poppins,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Box(
                        Modifier.size((number * 1.7f).dp)
                            .then(if (n == 0) Modifier.clip(CircleShape).background(K.Accent) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            day.dayOfMonth.toString(),
                            color = if (n == 0) K.Dark else K.Ink,
                            fontSize = (number / font).sp,
                            lineHeight = (number * 1.2f / font).sp,
                            fontFamily = K.Poppins,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    Spacer(Modifier.height((mark * 0.5f).dp))
                    Row(
                        Modifier.height(mark.dp),
                        horizontalArrangement = Arrangement.spacedBy((mark * 0.4f).dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (list.any { it.allDay })
                            Box(
                                Modifier.size((mark * 2.4f).dp, (mark * 0.65f).dp)
                                    .clip(CircleShape)
                                    .background(K.KueBlue)
                            )
                        repeat(list.count { !it.allDay }.coerceAtMost(if (list.any { it.allDay }) 2 else 3)) {
                            Box(Modifier.size(mark.dp).clip(CircleShape).background(K.Accent))
                        }
                    }
                }
            }
        }
    }

    /** What is on [date], tapped in the strip: each opens its own entry, the foot opens the diary at that day. */
    @Composable
    fun DaySheet(date: String) {
        val context = LocalContext.current
        val day = LocalDate.parse(date)
        val all by
            produceState<List<Feed.Found>?>(null, date, Feed.calendarChanges, Nav.resumes) {
                value = withContext(Dispatchers.IO) { Feed.nextEvents(context, 60, days = 7) }
            }
        Sheets.Frame(day.format(DAY), { Sheets.Emblem(KueSettings.Icons.CALENDAR) }) {
            val list = (all ?: return@Frame).filter { it.on(day) }.sortedBy { if (it.allDay) 0L else it.begin }
            Column(Modifier.fillMaxWidth()) {
                if (list.isEmpty()) Words("Nothing on", 15, K.Soft, modifier = Modifier.padding(vertical = 10.dp))
                for (e in list) Row(
                    Modifier.fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button, onClickLabel = "Open") {
                            Nav.sheet = null
                            DiaryOpen.openEvent(context, e.id, e.begin)
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(84.dp)) {
                        Words(
                            if (e.allDay) "All day" else Clocks.at(Date(e.begin)),
                            15,
                            if (e.allDay) K.KueBlue else K.Accent,
                            bold = true,
                        )
                    }
                    Words(e.title.trim(), 15, if (e.over) K.Soft else K.Ink, modifier = Modifier.weight(1f))
                }
                Button("Open diary", icon = KueSettings.Icons.CALENDAR) {
                    Nav.sheet = null
                    DiaryOpen.openDay(
                        context,
                        day.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                    )
                }
            }
        }
    }
}
