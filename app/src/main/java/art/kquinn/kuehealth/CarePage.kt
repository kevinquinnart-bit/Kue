// v2026.12.24
package art.kquinn.kuehealth

// GP, prescriptions and private cover in one place, each a tap to call or open.

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

/** Leaving KueHealth for a web page, the phone's dialler, or the clipboard. */
object Out {
    /** Opens the service's own app when it is on the phone and answers for that page, else the browser. */
    fun web(context: Context, address: String) {
        if (
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(address)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
                .isFailure
        )
            Health.told = "Couldn't open a browser."
    }

    /** Puts the number in the dialler; the person presses call. */
    fun call(context: Context, number: String) {
        if (
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
                .isFailure
        )
            Health.told = "This phone can't make calls."
    }

    /** Copied without its words showing in Android's own preview. */
    fun copy(context: Context, label: String, text: String) {
        val clip = ClipData.newPlainText(label, text)
        clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
        Health.told = "$label copied."
    }
}

object CarePage {
    private const val FIND = "https://www.nhs.uk/nhs-services/online-services/find-nhs-number"

    fun icon(kind: String) =
        when (kind) {
            "Pharmacy" -> HealthIcons.PILL
            "Private cover" -> HealthIcons.CARD
            "GP",
            "Hospital" -> HealthIcons.CARE
            else -> HealthIcons.BODY
        }

    @Composable
    fun Show(onGo: (Screen) -> Unit, onBack: () -> Unit) {
        val context = LocalContext.current
        val k = Mine.kept
        val land = Care.land(k.land, Units.country)
        Column(Modifier.fillMaxSize()) {
            Title("Your care", onBack)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                Care.numberName(land)?.let { Number(it, k.health, land?.code != "GB-SCT" && land?.code != "GB-NIR") }

                Fields.Head("Yours", first = true)
                for (c in k.care.sortedWith(compareBy({ Care.KINDS.indexOf(it.kind) }, { it.name }))) Fields.OpenRow(
                    icon(c.kind),
                    c.name,
                    c.kind,
                ) {
                    onGo(Screen.Carer(c.id))
                }
                Button("Add a GP, pharmacy or private cover", icon = KueSettings.Icons.PLUS) { onGo(Screen.Carer("")) }

                if (land != null) {
                    Fields.Head("Official pages, " + land.name)
                    for (l in land.links) Fields.OpenRow(
                        if (l.repeats) HealthIcons.PILL else KueSettings.Icons.OPEN,
                        l.name,
                        l.what,
                    ) {
                        Out.web(context, l.web)
                    }
                }
                Spacer(Modifier.height(10.dp))
                var open by rememberSaveable { mutableStateOf(false) }
                val names = Care.lands.map { it.name } + "Another country"
                KueSettings.FanOut(
                    "Country",
                    names,
                    Care.lands.indexOf(land).let { if (it < 0) names.lastIndex else it },
                    open,
                    K.look,
                    { open = it },
                ) { i ->
                    Mine.change { it.copy(land = Care.lands.getOrNull(i)?.code ?: Care.NONE) }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    /** The NHS number: shown large to read out, or a field to type it in. */
    @Composable
    private fun Number(name: String, kept: String, find: Boolean) {
        val context = LocalContext.current
        var typing by rememberSaveable { mutableStateOf(false) }
        var typed by rememberSaveable { mutableStateOf("") }
        var said by rememberSaveable { mutableStateOf("") }
        Fields.Head(name)
        if (kept.isNotEmpty() && !typing) {
            Words(Care.spaced(kept), 24, bold = true)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button("Copy", icon = KueSettings.Icons.DOCUMENT) { Out.copy(context, name, kept) }
                Button("Change", icon = KueSettings.Icons.EDIT) {
                    typed = Care.spaced(kept)
                    typing = true
                }
            }
        } else if (!typing) Button("Add your $name", icon = KueSettings.Icons.PLUS) { typing = true }
        else {
            Fields.Field("10 digits", typed, "", true) { typed = it.take(14) }
            if (said.isNotEmpty()) Words(said, 15, Fields.Wrong, modifier = Modifier.padding(top = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button("Save", main = true, icon = KueSettings.Icons.TICK) {
                    val n = if (typed.isBlank()) "" else Care.number(typed.trim())
                    said = if (n == null) "That isn't right. Check each digit." else ""
                    if (n != null) {
                        Mine.change { it.copy(health = n) }
                        typing = false
                        typed = ""
                        Health.told = if (n.isEmpty()) "Removed." else "Saved."
                    }
                }
                Button("Not now") {
                    typing = false
                    typed = ""
                    said = ""
                }
            }
            if (find) Button("Find my number", icon = KueSettings.Icons.OPEN) { Out.web(context, FIND) }
        }
    }
}

/** One contact; a new one when [id] is blank. */
object CarerPage {
    @Composable
    fun Show(id: String, onBack: () -> Unit) {
        val context = LocalContext.current
        val old = Mine.kept.care.firstOrNull { it.id == id }
        var kind by rememberSaveable { mutableStateOf(old?.kind ?: "GP") }
        var name by rememberSaveable { mutableStateOf(old?.name ?: "") }
        var phone by rememberSaveable { mutableStateOf(old?.phone ?: "") }
        var web by rememberSaveable { mutableStateOf(old?.web ?: "") }
        var number by rememberSaveable { mutableStateOf(old?.number ?: "") }
        var said by rememberSaveable { mutableStateOf("") }
        val cover = Care.land(Mine.kept.land, Units.country)?.cover.orEmpty()
        Form(old?.name ?: "Add to your care", onBack) {
            if (old != null && (old.phone + old.web + old.number).isNotEmpty())
                Column {
                    if (old.phone.isNotEmpty())
                        Button("Call " + old.phone, main = true, icon = HealthIcons.PHONE) {
                            Out.call(context, old.phone)
                        }
                    if (old.web.isNotEmpty())
                        Button("Open the website", main = true, icon = KueSettings.Icons.OPEN) {
                            Out.web(context, old.web)
                        }
                    if (old.number.isNotEmpty())
                        Button("Copy " + old.number, icon = KueSettings.Icons.DOCUMENT) {
                            Out.copy(context, "Number", old.number)
                        }
                }
            Fields.Chips(Care.KINDS, kind) { kind = it }
            if (kind == "Private cover" && old == null && cover.isNotEmpty())
                Fields.Chips(cover.map { it.first }, name) { n ->
                    name = n
                    web = cover.first { it.first == n }.second
                }
            Fields.Field("Name", name, if (kind == "GP") "The surgery" else "") { name = it.take(80) }
            Fields.Field("Phone", phone, keys = KeyboardType.Phone) {
                phone = it.take(24)
            }
            Fields.Field("Website", web, keys = KeyboardType.Uri) { web = it.take(300) }
            if (kind != "GP" && kind != "Pharmacy" || number.isNotEmpty())
                Fields.Field(if (kind == "Private cover") "Membership number" else "Your number there", number) {
                    number = it.take(40)
                }
            if (said.isNotEmpty()) Words(said, 15, Fields.Wrong)
            Button("Save", main = true, icon = KueSettings.Icons.TICK) {
                val p = Care.phone(phone)
                val w = Care.web(web)
                said =
                    if (name.isBlank()) "Give it a name."
                    else if (p == null) "That isn't a phone number."
                    else if (w == null) "That isn't a web address." else ""
                if (p != null && w != null && said.isEmpty()) {
                    val c = Carer(old?.id ?: Mine.newId(), kind, name.trim(), p, w, number.trim())
                    Mine.change { k -> k.copy(care = k.care.filterNot { it.id == c.id } + c) }
                    Health.told = "Saved."
                    onBack()
                }
            }
            if (old != null)
                Fields.Remove(old.name) {
                    Mine.change { k -> k.copy(care = k.care.filterNot { it.id == old.id }) }
                    Health.told = "Removed."
                    onBack()
                }
        }
    }
}
