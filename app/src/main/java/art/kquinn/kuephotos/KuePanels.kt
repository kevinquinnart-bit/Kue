// v2026.12.24
package art.kquinn.kuephotos

import android.content.Context
import android.provider.MediaStore
import java.time.LocalDate
import java.time.ZoneId

/**
 * What KuePhotos shows on KuePhone's home screen (see [KuePanelProvider]): "On this day", how many photos and videos
 * were taken on today's date in each earlier year. A tap opens KuePhotos, where On this day is at the top.
 */
object KuePanels {
    fun list(context: Context): List<Pair<String, String>> = listOf("today" to "On this day")

    fun rows(context: Context, id: String): List<PanelRow> {
        if (id != "today") return emptyList()
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        // Each earlier year's same day, asked of Android's photo list directly (cheap; no need for the whole library).
        val years =
            (1..25).mapNotNull { back ->
                val day =
                    runCatching { today.minusYears(back.toLong()) }
                        .getOrNull()
                        ?.takeIf { it.dayOfMonth == today.dayOfMonth } ?: return@mapNotNull null
                val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
                val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val n = count(context, from, to)
                if (n > 0) back to n else null
            }
        if (years.isEmpty()) return listOf(PanelRow("line", "Nothing from this day in earlier years", "", "open:"))
        return years.take(4).map { (back, n) ->
            PanelRow(
                "line",
                (today.year - back).toString() + if (back == 1) ", a year ago" else ", $back years ago",
                n.toString() + if (n == 1) " photo" else " photos",
                "open:",
            )
        }
    }

    /** How many photos and videos were taken between [from] and [to] (milliseconds). */
    private fun count(context: Context, from: Long, to: Long): Int = runCatching {
        val uri = MediaStore.Files.getContentUri("external")
        val where =
            "(" +
                MediaStore.Files.FileColumns.MEDIA_TYPE +
                "=? OR " +
                MediaStore.Files.FileColumns.MEDIA_TYPE +
                "=?) AND " +
                MediaStore.MediaColumns.DATE_TAKEN +
                ">=? AND " +
                MediaStore.MediaColumns.DATE_TAKEN +
                "<?"
        val args =
            arrayOf(
                MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
                MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
                from.toString(),
                to.toString(),
            )
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns._ID), where, args, null)?.use { it.count }
            ?: 0
    }
        .getOrDefault(0)

    fun act(context: Context, action: String): String? = null
}
