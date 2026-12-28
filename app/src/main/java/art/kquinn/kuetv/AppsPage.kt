// v2026.12.26.3
package art.kquinn.kuetv

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import art.kquinn.kuetv.TrText as Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// TV apps

/**
 * TV apps: the free UK and Irish players. Each row says whether the app is on this TV. OK opens it if it is, or the
 * TV's app store on a search for it if not. Back in the other app returns here.
 */
@Composable
internal fun Pane.TvAppsPane() {
    val context = LocalContext.current
    // Looked at again each time KueTV comes back to the front, so an app just installed shows as installed.
    val found by
        produceState<List<TvAppsOnDevice.Found?>?>(null, Resumes.count) {
            value = withContext(Dispatchers.IO) { TvAppsOnDevice.find(context.applicationContext) }
        }
    Column(fill()) {
        val here = remember(Weather.country) { TvAppList.countryOf(AerialLists.country(context)) }
        Heading("Apps")
        val onPhone = LocalPhone.current
        val showAll = remember(Choices.changes) { Choices.appsAll(context) }
        // ▼ into the apps is to the first of them, or the one the remote was last on.
        val tiles = remember { FocusRequester() }
        Box(Modifier.onArrow(Key.DirectionDown) { showAll && tiles.take() }) {
            ChoiceRow("Show", listOf("TV apps", "All apps"), if (showAll) 1 else 0) {
                Choices.appsAll(context, it == 1)
            }
        }
        if (showAll) {
            AllApps(onPhone, tiles)
            return@Column
        }
        val apps = found
        if (apps == null) {
            Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = AccentInk)
            }
            return@Column
        }
        // Installed first, then nearest country first. Where this device is: its rough location (as for the weather),
        // else where it was last found, else its country setting.
        val phone = LocalPhone.current
        val aToZ = remember(Choices.changes) { Choices.appsAToZ(context) }
        val order =
            remember(apps, here, phone, aToZ) { TvAppList.order(here, { apps.getOrNull(it) != null }, phone, aToZ) }
        Box(Modifier.onArrow(Key.DirectionDown) { tiles.take() }) {
            ChoiceRow("Sort", listOf("Nearest", "A to Z"), if (aToZ) 1 else 0) { Choices.appsAToZ(context, it == 1) }
        }
        val grid = rememberLazyGridState()
        val steps = rememberGridSteps(grid, 6, order.size)
        LazyVerticalGrid(
            GridCells.Fixed(if (phone) 3 else 6),
            Modifier.fillMaxSize().focusRequester(tiles).steps(steps).focusRestorer(),
            state = grid,
            contentPadding = PaddingValues(8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(order.size, key = { TvAppList.all[order[it]].title }) { at ->
                val i = order[at]
                val app = TvAppList.all[i]
                val installed = apps.getOrNull(i)
                TvAppTile(
                    title = app.title,
                    line =
                        (if (installed != null) "Installed" else "Not installed") +
                            if (app.country == here) "" else " · " + app.country,
                    icon = installed?.icon,
                    modifier = steps.spot(at, app.title),
                    onClick = {
                        val opened =
                            if (installed != null) TvAppsOnDevice.open(context, installed.packageName)
                            else {
                                HomeGuard.pause()
                                TvAppsOnDevice.openStore(context, app)
                            }
                        if (!opened) kueToast(context, "Couldn't open the app or the app store.")
                    },
                )
            }
        }
    }
}

/**
 * Every app on this device, A to Z, each opening with a press. A box to find one by name on a phone, which has many.
 */
@Composable
private fun AllApps(phone: Boolean, tiles: FocusRequester) {
    val context = LocalContext.current
    val all by
        produceState<List<DeviceApps.App>?>(null, Resumes.count) {
            value = withContext(Dispatchers.IO) { DeviceApps.list(context.applicationContext, square = true) }
        }
    val apps = all
    if (apps == null) {
        Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = AccentInk)
        }
        return
    }
    var typed by remember { mutableStateOf("") }
    if (phone) Field("Find an app", typed) { typed = it }
    val shown = remember(apps, typed) { DeviceApps.matching(apps, typed) }
    if (shown.isEmpty()) Note("Nothing found.")
    val grid = rememberLazyGridState()
    val steps = rememberGridSteps(grid, 6, shown.size)
    LazyVerticalGrid(
        GridCells.Fixed(if (phone) 3 else 6),
        Modifier.fillMaxSize().focusRequester(tiles).steps(steps).focusRestorer(),
        state = grid,
        contentPadding = PaddingValues(8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(shown.size, key = { shown[it].packageName }) { at ->
            val a = shown[at]
            TvAppTile(
                title = a.name,
                line = "",
                icon = a.picture,
                modifier = steps.spot(at, a.packageName),
                onClick = {
                    // Amazon's own apps can pass through Amazon's home screen as they open: it is let be for a moment.
                    val opened =
                        if (a.packageName.startsWith("com.amazon.")) Launcher.openLeavingHome(context, a.packageName)
                        else TvAppsOnDevice.open(context, a.packageName)
                    if (!opened) kueToast(context, "Couldn't open " + a.name + ".")
                },
            )
        }
    }
}

/**
 * An app as a tile: its picture, its name and whether it is here. One not installed is dimmer, its first letter on a
 * colour.
 */
@Composable
private fun TvAppTile(
    title: String,
    line: String,
    icon: Bitmap?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .fillMaxWidth()
            .heightIn(min = 132.dp * LocalTextScale.current.coerceAtLeast(1f))
            .clip(shape)
            .focusRing(focused, shape)
            .background(
                if (focused) Brush.linearGradient(listOf(Accent, Accent))
                else Brush.verticalGradient(listOf(Looks.nowCell.copy(alpha = 0.75f), Panel))
            )
            .then(if (focused) Modifier else Modifier.border(1.dp, Soft.copy(alpha = 0.22f), shape))
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Box(
            Modifier.size(54.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(LocalTone.current.fill, alpha = if (icon != null || focused) 1f else 0.55f),
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) {
                val picture = remember(icon) { icon.asImageBitmap() }
                Image(bitmap = picture, contentDescription = null, modifier = Modifier.fillMaxSize())
            } else
                Text(
                    title.take(1).uppercase(),
                    color = LocalTone.current.sign,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                )
        }
        Text(
            title,
            color = if (focused) Color.Black else Ink,
            fontSize = 14.sp,
            lineHeight = 1.25.em,
            fontWeight = FontWeight.Bold,
            maxLines = if (line.isEmpty()) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        if (line.isNotEmpty())
            Text(
                line,
                color = if (focused) Color.Black else Soft,
                fontSize = 12.sp,
                lineHeight = 1.25.em,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
    }
}
