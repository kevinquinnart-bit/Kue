// v2026.12.24
package art.kquinn.kuetv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/** For the automatic checks only: the Categories screen as a TV shows it. */
@Composable
internal fun CategoriesForChecks(library: Library) {
    CategoriesScreen(library, onDone = {})
}

/** For the automatic checks only: the VPN page as a TV shows it. */
@Composable
internal fun VpnForChecks() {
    VpnScreen(onDone = {})
}

/** For the automatic checks only: Live TV as a TV shows it, with the lists given. */
@Composable
internal fun LiveTvForChecks(library: Library, favourites: Favourites) {
    val state = remember { BrowseState().apply { section = Section.LIVE } }
    MainScreen(library, state, favourites, { _, _, _, _ -> }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
}

/** For the automatic checks only: any part of KueTV, by its name, and a page of Settings. */
@Composable
internal fun PartForChecks(
    library: Library,
    favourites: Favourites,
    part: String,
    page: String? = null,
    phone: Boolean = false,
    category: String? = null,
) {
    val state = remember {
        BrowseState().apply {
            section = Section.entries.first { it.label == part }
            settingsPage = page
            if (part == "Search") query = page.orEmpty()
            if (category != null) liveCategory = category
        }
    }
    MaterialTheme(
        colorScheme = if (Looks.light) lightColorScheme(primary = Accent) else darkColorScheme(primary = Accent),
        typography = KueType,
    ) {
        CompositionLocalProvider(LocalPhone provides phone) {
            Box(Modifier.fillMaxSize().background(Looks.backdrop)) {
                MainScreen(library, state, favourites, { _, _, _, _ -> }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
            }
        }
    }
}

/** For the automatic checks only: Home as a TV shows it. */
@Composable
internal fun HomeForChecks(library: Library, favourites: Favourites) {
    val state = remember { BrowseState().apply { section = Section.HOME } }
    MainScreen(library, state, favourites, { _, _, _, _ -> }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
}

/** For the automatic checks only: Films as a TV shows it. [onPlay] is told each time something is played. */
@Composable
internal fun FilmsForChecks(library: Library, favourites: Favourites, onPlay: () -> Unit) {
    val state = remember { BrowseState().apply { section = Section.FILMS } }
    MainScreen(library, state, favourites, { _, _, _, _ -> onPlay() }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
}

/** For the automatic checks only: the TV Guide as a TV shows it. */
@Composable
internal fun GuideForChecks(library: Library, favourites: Favourites) {
    val state = remember { BrowseState().apply { section = Section.GUIDE } }
    MainScreen(library, state, favourites, { _, _, _, _ -> }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
}

/** For the automatic checks only: the My add-ons page as a TV shows it. */
@Composable
internal fun AddOnsForChecks() {
    AddOnsScreen(onDone = {})
}
