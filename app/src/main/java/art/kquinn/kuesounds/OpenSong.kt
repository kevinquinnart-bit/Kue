// v2026.12.24
package art.kquinn.kuesounds

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Open song in: one tap takes a song to YouTube, YouTube Music, Spotify, Apple Music or Apple Music Classical. Each
 * opens in its app when it is on the phone, otherwise its website. YouTube goes straight to the artist's own video; the
 * others open a search for the song. KueSounds pauses first.
 */
object OpenSong {
    enum class Place(val label: String, val pkg: String) {
        YOUTUBE("YouTube", "com.google.android.youtube"),
        YOUTUBE_MUSIC("YouTube Music", "com.google.android.apps.youtube.music"),
        SPOTIFY("Spotify", SpotifyLink.SPOTIFY_APP),
        APPLE_MUSIC("Apple Music", "com.apple.android.music"),
        // Apple's own app for classical music.
        APPLE_CLASSICAL("Apple Music Classical", "com.apple.android.music.classical"),
    }

    // Drawn for Kue, not the services' own logos.
    private const val ROUND_PLAY = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM10 8.5l5.5 3.5-5.5 3.5z"
    private const val STAFF = "M3 7h18M3 11h18M3 15h18M15 5v11.5M15 16.5a2.3 2.3 0 1 1-2.3-2.3 2.3 2.3 0 0 1 2.3 2.3z"

    private fun icon(p: Place) =
        when (p) {
            Place.YOUTUBE -> KueSettings.Icons.VIDEO
            Place.YOUTUBE_MUSIC -> ROUND_PLAY
            Place.SPOTIFY -> KueSettings.Icons.MUSIC
            Place.APPLE_MUSIC -> KueSettings.Icons.DISC
            Place.APPLE_CLASSICAL -> STAFF
        }

    /** Opens an app at its start, or its page in the Play Store when it isn't on the phone. */
    private fun openApp(context: Context, pkg: String) {
        val start = context.packageManager.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (start != null && runCatching { context.startActivity(start) }.isSuccess) return
        go(context, "market://details?id=$pkg", null, "https://play.google.com/store/apps/details?id=$pkg")
    }

    /** Opens [url] in [pkg]'s app, or the website when the app isn't on the phone. */
    private fun go(context: Context, url: String, pkg: String?, web: String = url) {
        val app =
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply {
                if (pkg != null) setPackage(pkg)
            }
        runCatching { context.startActivity(app) }
            .onFailure {
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(web)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
    }

    /** The places, a line each, for a group called "Open Song In". */
    @Composable
    fun Choices(artist: String, title: String) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var finding by remember { mutableStateOf(false) }
        val words =
            listOf(artist.takeIf { it != Library.UNKNOWN_ARTIST }.orEmpty(), title)
                .filter { it.isNotBlank() }
                .joinToString(" ")
        val q = URLEncoder.encode(words, "UTF-8")
        val open = { p: Place ->
            Playing.pause()
            when (p) {
                Place.YOUTUBE ->
                    if (!finding) {
                        finding = true
                        scope.launch {
                            val found =
                                withContext(Dispatchers.IO) {
                                    runCatching { YouTube.find(artist, title) }.getOrDefault(emptyList())
                                }
                            finding = false
                            val id = found.firstOrNull()?.id
                            if (id != null) {
                                Scanner.note(
                                    "YouTube: " +
                                        title +
                                        " → " +
                                        found.first().title +
                                        " (" +
                                        found.first().channel +
                                        "), opened in the YouTube app"
                                )
                                go(context, "https://www.youtube.com/watch?v=$id", p.pkg)
                            } else go(context, "https://www.youtube.com/results?search_query=$q", p.pkg)
                        }
                    }
                Place.YOUTUBE_MUSIC -> go(context, "https://music.youtube.com/search?q=$q", p.pkg)
                Place.SPOTIFY -> SpotifyLink.openSearch(context, words)
                Place.APPLE_MUSIC -> go(context, "https://music.apple.com/gb/search?term=$q", p.pkg)
                // Apple's classical app takes no song links from other apps: it opens at its start, to search there.
                Place.APPLE_CLASSICAL -> openApp(context, p.pkg)
            }
            Unit
        }
        // One under the other, as every group's lines: two to a row broke the longer names.
        for (p in Place.entries) Grouped.Line(
            p.label,
            icon(p),
            below = if (p == Place.YOUTUBE && finding) "Finding it…" else null,
        ) {
            open(p)
        }
    }
}
