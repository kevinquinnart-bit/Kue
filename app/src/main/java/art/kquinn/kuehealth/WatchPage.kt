// v2026.12.24
package art.kquinn.kuehealth

// Reading a watch without its own app, as a test beside the watch's own face.

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch

object WatchPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        BackHandler(onBack = onBack)
        // Turning it on: Nearby devices first, then Health Connect, then the first reading.
        var turning by remember { mutableStateOf(false) }
        val read: (String?) -> Unit = { pick ->
            scope.launch {
                if (WatchKeep.on) {
                    if (WatchKeep.sync(context, quiet = false, pick = pick)) Health.refresh(context)
                } else WatchLink.go(context, pick = pick)
            }
        }
        val now = { read(null) }
        val write =
            rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
                turning = false
                scope.launch {
                    if (WatchKeep.mayWrite(context)) {
                        WatchKeep.choose(context, true)
                        now()
                    } else Health.told = "KueHealth needs every one of those to keep your watch's readings."
                }
            }
        val turnOn: () -> Unit = {
            scope.launch {
                if (Health.available(context) != HealthConnectClient.SDK_AVAILABLE)
                    Health.told = "This needs Health Connect."
                else if (WatchKeep.mayWrite(context)) {
                    turning = false
                    WatchKeep.choose(context, true)
                    now()
                } else write.launch(WatchKeep.wanted)
            }
        }
        val ask =
            rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                if (!WatchLink.allowed(context)) {
                    turning = false
                    Health.told = "KueHealth needs Nearby devices to read your watch."
                } else if (turning) turnOn() else now()
            }
        val start = { if (WatchLink.allowed(context)) now() else ask.launch(WatchLink.permissions) }
        Column(Modifier.fillMaxSize()) {
            Title("Your watch", onBack)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                KueSettings.Toggle(
                    "Read my watch by itself",
                    "About every 15 minutes, without its own app.",
                    WatchKeep.on,
                    K.look,
                ) { yes ->
                    if (!yes) WatchKeep.choose(context, false)
                    else if (WatchLink.allowed(context)) turnOn()
                    else {
                        turning = true
                        ask.launch(WatchLink.permissions)
                    }
                }
                if (WatchKeep.on && WatchKeep.last > 0)
                    Words(
                        "Last read " +
                            Sums.since(Instant.ofEpochMilli(WatchKeep.last), Instant.now(), ZoneId.systemDefault()),
                        13,
                        K.Soft,
                    )
                Spacer(Modifier.height(16.dp))
                val r = WatchLink.read
                if (WatchLink.doing.isNotEmpty())
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Figures.Calling()
                        Words(WatchLink.doing, 17, bold = true, modifier = Modifier.padding(top = 8.dp), centre = true)
                        Words("Keep the watch close.", 13, K.Soft, centre = true)
                    }
                else {
                    if (r != null) Found(r)
                    if (WatchLink.near.isNotEmpty()) {
                        Words("Which is yours?", 17, bold = true)
                        for (n in WatchLink.near) Fields.OpenRow(HealthIcons.WATCH, n.name) { read(n.address) }
                    }
                    if (WatchLink.problem.isNotEmpty()) {
                        Words(WatchLink.problem, 15, bold = true)
                        Words(
                            "Its own app may share with Health Connect instead: look for that in the app's settings. KueHealth then shows it all the same.",
                            13,
                            K.Soft,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        Button("Open Health Connect", icon = KueSettings.Icons.OPEN) { Health.openSettings(context) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        if (r == null) "Read my watch" else "Read it again",
                        main = true,
                        icon = HealthIcons.WATCH,
                        onClick = start,
                    )
                    if (r != null)
                        Button("Use another watch") {
                            WatchKeep.forget(context)
                            WatchLink.clear()
                        }
                    if (!BuildConfig.STORE && (r != null || WatchLink.problem.isNotEmpty()))
                        Button("Copy problem report") {
                            context
                                .getSystemService(ClipboardManager::class.java)
                                ?.setPrimaryClip(ClipData.newPlainText("Watch report", WatchLink.log()))
                            Health.told = "Copied, with today's readings. Paste it where you want to send it."
                        }
                }
                // Whatever else reaches KueHealth, from any make of watch, through its own app.
                val others =
                    Health.reading
                        ?.let { it.stepsFrom + it.sleepFrom + it.heartFrom }
                        .orEmpty()
                        .filter {
                            it != Consensus.PHONE &&
                                !Consensus.isPhone(it) &&
                                it != Consensus.PHONE_PLAY &&
                                it != context.packageName
                        }
                        .map { Health.appName(context, it) }
                        .distinct()
                if (others.isNotEmpty())
                    Words(
                        "Also sharing: " + others.joinToString(),
                        13,
                        K.Soft,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    /** Each figure beside its picture, two to a line; anything the watch didn't say is left out. */
    @Composable
    internal fun Found(r: WatchRead) {
        val zone = ZoneId.systemDefault()
        val time = { s: Long -> "%02d:%02d".format(s / 3600, s / 60 % 60) }
        Words(r.name, 20, bold = true)
        val tiles = ArrayList<@Composable () -> Unit>()
        (r.now?.steps ?: r.total?.steps)?.let { n ->
            val far =
                listOfNotNull(
                        (r.now?.metres ?: r.total?.metres)?.let { Sums.distance(it.toDouble()) },
                        r.total?.kcal?.let { "$it kcal" },
                    )
                    .joinToString("\n")
            tiles += {
                Tile(
                    {
                        Figures.Ring(
                            n.toFloat() / Health.stepGoal,
                            if (n >= Health.stepGoal) K.Accent else K.KueBlue,
                            HealthIcons.STEPS,
                            SIDE,
                        )
                    },
                    Sums.count(Motion.counted(n)),
                    "steps",
                    far,
                )
            }
        }
        val beat = r.heart?.list?.lastOrNull()
        (r.now?.bpm ?: beat?.value)?.let { n ->
            tiles += {
                Tile(
                    { Figures.Heart(n, SIDE) },
                    Motion.counted(n.toLong()).toString(),
                    "bpm",
                    if (r.now?.bpm == null && beat != null) "at " + time(beat.second) else "",
                )
            }
        }
        r.oxygen?.list?.lastOrNull()?.let { o ->
            tiles += {
                Tile(
                    { Figures.Drop(o.value, size = SIDE) },
                    o.value.toString() + "%",
                    "blood oxygen",
                    "at " + time(o.second),
                )
            }
        }
        if (WatchKeep.on)
            Health.reading
                ?.nights
                ?.firstOrNull { it.date == LocalDate.now(zone) }
                ?.let { n ->
                    tiles += {
                        Tile(
                            { Figures.Moon(n.asleep.toFloat() / Health.sleepGoal, size = SIDE) },
                            Sums.hours(n.asleep),
                            "asleep",
                            "",
                        )
                    }
                }
        r.battery?.let { b ->
            tiles += {
                Tile(
                    { Figures.Ring(b / 100f, if (b <= 20) Shades.Heart else Shades.Phone, HealthIcons.WATCH, SIDE) },
                    "$b%",
                    "watch battery",
                    "",
                )
            }
        }
        for (two in tiles.chunked(2)) Row(
            Modifier.fillMaxWidth().padding(top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            for (t in two) Box(Modifier.weight(1f)) { t() }
            if (two.size == 1) Spacer(Modifier.weight(1f))
        }
    }

    private val SIDE = 60.dp

    @Composable
    private fun Tile(figure: @Composable () -> Unit, value: String, name: String, more: String) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(SIDE), contentAlignment = Alignment.Center) { figure() }
            Column(Modifier.padding(start = 10.dp)) {
                Words(value, 20, bold = true)
                Words(name, 12, K.Soft)
                if (more.isNotEmpty()) Words(more, 12, K.Soft)
            }
        }
    }
}
