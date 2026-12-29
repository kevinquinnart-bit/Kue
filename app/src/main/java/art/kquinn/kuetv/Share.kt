// v2026.12.29.2
package art.kquinn.kuetv

import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.File
import java.net.InetAddress
import java.net.URI
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import okhttp3.Request

/**
 * Sharing what is on, and recordings. On a phone it goes to the phone's own share list, for a message or anywhere else;
 * a TV has nobody to send to, so it shows a code that a phone's camera opens.
 *
 * A recording kept by the cloud recorder is shared by a link of its own, which the recorder makes: it plays that one
 * recording in any browser and ends after a week. The address KueTV itself plays it from is never shared, as the
 * recorder's key is in it. A programme or film is shared by its own page on the web.
 */
object Share {
    /** What the TV is showing a code for. */
    class Code(val title: String, val line: String, val link: String)

    var code by mutableStateOf<Code?>(null)

    private val main = Handler(Looper.getMainLooper())
    private val http by lazy { Provider.http.newBuilder().callTimeout(6, TimeUnit.SECONDS).build() }

    private fun say(context: Context, text: String) = main.post { kueToast(context, text) }

    /** Shares [link], with what it is over it. */
    fun send(context: Context, title: String, line: String, link: String) {
        if (isTv(context)) {
            code = Code(title, line, link)
            return
        }
        val text = listOf(title, line, link).filter { it.isNotBlank() }.joinToString("\n")
        val send =
            Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, title)
                .putExtra(Intent.EXTRA_TEXT, text)
        choose(context, send, title)
    }

    private fun choose(context: Context, send: Intent, title: String) {
        val list =
            Intent.createChooser(send, title)
                .putExtra(
                    Intent.EXTRA_EXCLUDE_COMPONENTS,
                    arrayOf(ComponentName(context, PlayOnTv::class.java)),
                )
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(list) }.isFailure) kueToast(context, "Nothing here to share with.")
    }

    /** Asks the recorder for the recording's link, and shares it. */
    fun recording(context: Context, id: String, title: String, line: String) {
        thread(isDaemon = true, name = "share") {
            val got = runCatching { CloudRecorder.share(context, id) }.getOrNull()
            val link = got?.link
            if (link == null) {
                Report.note("Share", "no link: " + got?.why)
                say(context, got?.why ?: "The recorder didn't answer. Try again.")
                return@thread
            }
            val until = SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date(got.untilMs))
            val works = if (onlyAtHome(link)) "Works on the home Wi-Fi only, until $until" else "Works until $until"
            main.post {
                send(context, title, listOf(line, works).filter { it.isNotBlank() }.joinToString("\n"), link)
                CloudRecorder.shareChanged()
            }
            val secure = link.startsWith("https://")
            Report.note(
                "Share",
                "a recording's link made, " +
                    if (secure) "secure" else "not secure: " + CloudRecorder.whyNotSecure(context),
            )
        }
    }

    fun stop(context: Context, id: String, title: String) {
        thread(isDaemon = true, name = "share") {
            val ended = runCatching { CloudRecorder.unshare(context, id) }.getOrDefault(false)
            say(context, if (ended) "No longer shared: $title" else "The recorder didn't answer. Try again.")
            main.post { CloudRecorder.shareChanged() }
        }
    }

    /** A recording on this phone: the video itself, as it has no link. */
    fun file(context: Context, file: File, title: String) {
        val uri = runCatching { FileProvider.getUriForFile(context, context.packageName + ".files", file) }.getOrNull()
        if (uri == null) {
            kueToast(context, "Couldn't share that recording.")
            return
        }
        val send =
            Intent(Intent.ACTION_SEND)
                .setType("video/mp2t")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(title, uri)
        choose(context, send, title)
    }

    /** A programme: what it is, when it is on, and its page in the channel's own player. */
    fun programme(context: Context, channel: String, title: String, startMs: Long) {
        val at = SimpleDateFormat("EEE d MMM HH:mm", Locale.getDefault()).format(Date(startMs))
        thread(isDaemon = true, name = "share") {
            val link = programmePage(channel, title)
            main.post { send(context, title, "$channel · $at", link) }
        }
    }

    /** A film or series: its page on IMDb when its number is known. */
    fun title(context: Context, name: String, year: Int, imdb: String?, series: Boolean) {
        val bare = StreamingSearch.bareTitle(name)
        send(context, bare, if (year > 0) year.toString() else "", titlePage(bare, year, imdb, series))
    }

    internal fun titlePage(name: String, year: Int, imdb: String?, series: Boolean): String =
        if (imdb != null && Regex("tt\\d+").matches(imdb)) "https://www.imdb.com/title/$imdb/"
        else search(name + (if (year > 0) " $year" else "") + if (series) " series" else " film")

    /** Its page where anybody can open it, or a search for it. Asks the web: off the screen's thread. */
    internal fun programmePage(channel: String, title: String): String {
        val page =
            when (CatchUpApps.appFor(channel)?.title) {
                "BBC iPlayer" -> "https://www.bbc.co.uk/iplayer/search?q=" + encoded(title)
                "ITVX" -> runCatching { CatchUpApps.programmeLink(channel, title) }.getOrNull()?.first
                "Channel 4" -> ("https://www.channel4.com/programmes/" + CatchUpApps.slug(title)).takeIf { isThere(it) }
                "RTÉ Player" ->
                    RteCatchUp.list
                        .firstOrNull { CatchUpApps.plain(it.title) == CatchUpApps.plain(title) }
                        ?.let { "https://www.rte.ie/player/" + RteCatchUp.link(it).substringAfter("/androidTv/") }
                else -> null
            }
        return page ?: search("$title $channel")
    }

    private fun search(words: String) = "https://www.google.com/search?q=" + encoded(words)

    private fun encoded(words: String): String = URLEncoder.encode(words.trim(), "UTF-8")

    /** False only when the website says there is no such page. */
    private fun isThere(page: String): Boolean = runCatching {
        http.newCall(Request.Builder().url(page).head().build()).execute().use { it.code !in listOf(404, 410) }
    }
        .getOrDefault(true)

    /** Whether a link goes to a recorder on the home network, which can't be reached from anywhere else. */
    internal fun onlyAtHome(link: String): Boolean {
        val host = runCatching { URI(link).host }.getOrNull() ?: return false
        if (!Regex("[\\d.]+").matches(host)) return host.endsWith(".local") || '.' !in host
        val address = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return false
        return address.isSiteLocalAddress || address.isLoopbackAddress
    }

    /** [link] as a code, a point for each of its squares and none around it. */
    internal fun squares(link: String): BitMatrix =
        QRCodeWriter()
            .encode(
                link,
                BarcodeFormat.QR_CODE,
                0,
                0,
                mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 0),
            )
}

/** On a TV: the code for what is being shared, over whatever is on. */
@Composable
internal fun ShareCode() {
    val shown = Share.code ?: return
    val first = remember { FocusRequester() }
    Dialog(onDismissRequest = { Share.code = null }) {
        Grab {
            LaunchedEffect(Unit) {
                withFrameNanos {}
                runCatching { first.requestFocus() }
            }
            ShareCard(shown, first) { Share.code = null }
        }
    }
}

@Composable
internal fun ShareCard(shown: Share.Code, first: FocusRequester, onClose: () -> Unit) {
    val squares = remember(shown) { Share.squares(shown.link) }
    Column(
        Modifier.width(360.dp).background(Page, RoundedCornerShape(16.dp)).padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            shown.title,
            color = Ink,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        // White around the squares, as a camera needs it to find them.
        Canvas(
            Modifier.background(Color.White, RoundedCornerShape(12.dp)).padding(16.dp).size(190.dp).semantics {
                contentDescription = "Code to scan"
            }
        ) {
            val one = size.width / squares.width
            for (y in 0 until squares.height) for (x in 0 until squares.width) if (squares.get(x, y))
                // A hair over, so that no lines show between them.
                drawRect(Color.Black, Offset(x * one, y * one), Size(one + 0.5f, one + 0.5f))
        }
        Text("Point a phone's camera at this", color = Ink, fontSize = 18.sp, textAlign = TextAlign.Center)
        if (shown.line.isNotBlank()) Text(shown.line, color = AccentInk, fontSize = 14.sp, textAlign = TextAlign.Center)
        FocusRow(
            "Close",
            onClose,
            Modifier.focusRequester(first),
            look = Look.OTHER,
            textSize = 18.sp,
            padV = 8.dp,
        )
    }
}
