// v2026.12.30
package art.kquinn.kuephone

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentProviderOperation
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.Settings
import android.provider.SimPhonebookContract
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuephone.KueSettings.field
import art.kquinn.kuephone.KueSettings.row
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The SIM cards: what each one is, its number (put right by hand when the SIM has it wrong), and the contacts kept on
 * it, to add, change, delete or copy to the phone. The rest of a SIM (its serial and secret numbers, its PIN) Android
 * keeps from every app but its own.
 */
object Sim {
    const val KEY = "fn_sim"
    const val ICON = "M7 3h7.5l4 4V21H5.5V4.5A1.5 1.5 0 0 1 7 3zM8.5 11h7v7h-7zM12 11v7M8.5 14.5h7"

    /**
     * One SIM: [facts] as they are shown, and the phone number the SIM [gives], if it does. [sub] is Android's number
     * for it.
     */
    data class Card(
        val sub: Int,
        val slot: Int,
        val name: String,
        val facts: List<Pair<String, String>>,
        val gives: String? = null,
    )

    /**
     * One contact on a SIM; [record] is its place there (0 when it was read the older way, which finds it by name and
     * number).
     */
    data class Entry(val sub: Int, val record: Int, val name: String, val number: String)

    /**
     * The contacts on one SIM, how many it can hold and how long a name can be there (0 when it doesn't say); null
     * [entries] when they can't be read. [older]: read the way phones before Android 12 do it, and so changed that way.
     */
    data class Book(val entries: List<Entry>?, val most: Int = 0, val longest: Int = 0, val older: Boolean = false)

    private fun has(context: Context, p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    // What a number and a name may be

    /** [typed] as a SIM can keep it: digits, * and #, and one + at the front; null when there is no number in it. */
    fun number(typed: String): String? {
        val t = typed.trim()
        val d = t.filter { it.isDigit() || it == '*' || it == '#' }
        return if (d.isEmpty()) null else (if (t.startsWith("+")) "+" else "") + d
    }

    /** [typed] as a person's own number: its digits, and one + at the front; null when it can't be one. */
    fun own(typed: String): String? {
        val d = typed.filter { it.isDigit() }
        return if (d.length !in 7..15) null else (if (typed.trim().startsWith("+")) "+" else "") + d
    }

    // The number, put right by hand. Kept on this phone only: another phone counts its SIMs its own way.

    private fun prefs(context: Context) = context.getSharedPreferences("sim", Context.MODE_PRIVATE)

    /** The number typed in for SIM [sub], or null when the SIM's own is used. */
    fun typed(context: Context, sub: Int): String? = prefs(context).getString("number:$sub", null)

    /** [number] shown for SIM [sub] from now on; null goes back to the SIM's own. */
    fun type(context: Context, sub: Int, number: String?) =
        prefs(context)
            .edit()
            .apply { if (number == null) remove("number:$sub") else putString("number:$sub", number) }
            .apply()

    // Reading

    fun network(type: Int): String =
        when (type) {
            TelephonyManager.NETWORK_TYPE_NR -> "5G"
            TelephonyManager.NETWORK_TYPE_LTE,
            19 -> "4G"
            TelephonyManager.NETWORK_TYPE_UMTS,
            TelephonyManager.NETWORK_TYPE_HSDPA,
            TelephonyManager.NETWORK_TYPE_HSUPA,
            TelephonyManager.NETWORK_TYPE_HSPA,
            TelephonyManager.NETWORK_TYPE_HSPAP,
            TelephonyManager.NETWORK_TYPE_TD_SCDMA -> "3G"
            TelephonyManager.NETWORK_TYPE_EDGE,
            TelephonyManager.NETWORK_TYPE_GPRS,
            TelephonyManager.NETWORK_TYPE_GSM -> "2G"
            TelephonyManager.NETWORK_TYPE_IWLAN -> "Wi-Fi calling"
            else -> ""
        }

    fun state(s: Int): String =
        when (s) {
            TelephonyManager.SIM_STATE_ABSENT -> "No SIM"
            TelephonyManager.SIM_STATE_PIN_REQUIRED -> "Needs its PIN"
            TelephonyManager.SIM_STATE_PUK_REQUIRED -> "Locked: needs its PUK"
            TelephonyManager.SIM_STATE_NETWORK_LOCKED -> "Locked to a network"
            TelephonyManager.SIM_STATE_READY -> "Working"
            TelephonyManager.SIM_STATE_NOT_READY -> "Not ready"
            TelephonyManager.SIM_STATE_PERM_DISABLED -> "Blocked for good"
            TelephonyManager.SIM_STATE_CARD_IO_ERROR -> "Can't be read"
            TelephonyManager.SIM_STATE_CARD_RESTRICTED -> "Restricted"
            else -> "Not known"
        }

    private fun country(iso: String): String =
        if (iso.isBlank()) "" else Locale("", iso.uppercase(Locale.UK)).getDisplayCountry(Locale.UK)

    /** The SIMs in the phone. With no yes for the phone's own details, the one it uses, and less about it. */
    @SuppressLint("MissingPermission", "HardwareIds")
    fun cards(context: Context): List<Card> = runCatching {
        val base = context.getSystemService(TelephonyManager::class.java) ?: return emptyList()
        val known = has(context, Manifest.permission.READ_PHONE_STATE)
        val sm = context.getSystemService(SubscriptionManager::class.java)
        val subs = if (known) runCatching { sm.activeSubscriptionInfoList }.getOrNull().orEmpty() else emptyList()
        fun facts(tm: TelephonyManager, eSim: Boolean?): List<Pair<String, String>> = buildList {
            add("SIM" to state(tm.simState))
            if (eSim != null) add("Kind" to if (eSim) "eSIM" else "Card")
            tm.simOperatorName?.takeIf { it.isNotBlank() }?.let { add("Provider" to it) }
            tm.networkOperatorName?.takeIf { it.isNotBlank() }?.let { add("Network now" to it) }
            add("In roaming" to if (tm.isNetworkRoaming) "Yes" else "No")
            country(tm.networkCountryIso.orEmpty()).takeIf { it.isNotEmpty() }?.let { add("Country now" to it) }
            if (known)
                runCatching { network(tm.dataNetworkType) }
                    .getOrDefault("")
                    .takeIf { it.isNotEmpty() }
                    ?.let { add("Signal kind" to it) }
            if (Build.VERSION.SDK_INT >= 28)
                runCatching { tm.signalStrength?.level }.getOrNull()?.let { add("Signal" to "$it of 4") }
        }
        if (subs.isEmpty())
            return if (base.simState == TelephonyManager.SIM_STATE_ABSENT) emptyList()
            else
                listOf(
                    Card(
                        SubscriptionManager.getDefaultSubscriptionId(),
                        0,
                        base.simOperatorName.orEmpty().ifEmpty { "SIM" },
                        facts(base, null),
                    )
                )
        subs.map { s ->
            val number = runCatching {
                if (Build.VERSION.SDK_INT >= 33 && has(context, Manifest.permission.READ_PHONE_NUMBERS))
                    sm.getPhoneNumber(s.subscriptionId)
                else @Suppress("DEPRECATION") s.number
            }
                .getOrNull()
            Card(
                s.subscriptionId,
                s.simSlotIndex,
                s.displayName?.toString().orEmpty().ifEmpty { "SIM " + (s.simSlotIndex + 1) },
                facts(
                    base.createForSubscriptionId(s.subscriptionId),
                    if (Build.VERSION.SDK_INT >= 28) s.isEmbedded else null,
                ),
                number?.takeIf { it.isNotBlank() },
            )
        }
    }
        .onFailure { Report.note("sim: " + it.message) }
        .getOrDefault(emptyList())

    private fun old(sub: Int): Uri = Uri.parse(if (sub >= 0) "content://icc/adn/subId/$sub" else "content://icc/adn")

    /**
     * The contacts on SIM [sub]. Off the main thread. Android 12's way looks only for the plain list of an older SIM
     * and turns the rest away; the way before it also reads the phone book a newer SIM has, so it is asked next.
     */
    fun book(context: Context, sub: Int): Book {
        if (!Contacts.allowed(context)) return Book(null)
        if (Build.VERSION.SDK_INT >= 31)
            runCatching { newer(context, sub) }
                .onFailure { Report.note("sim contacts: $it") }
                .getOrNull()
                ?.let { return it }
        return runCatching { older(context, sub) }
            .onFailure { Report.note("sim contacts, the older way: $it") }
            .getOrDefault(Book(null, older = true))
    }

    @RequiresApi(31)
    private fun newer(context: Context, sub: Int): Book? {
        val r = context.contentResolver
        var most = 0
        var longest = 0
        r.query(
                SimPhonebookContract.ElementaryFiles.getItemUri(sub, SimPhonebookContract.ElementaryFiles.EF_ADN),
                arrayOf(
                    SimPhonebookContract.ElementaryFiles.MAX_RECORDS,
                    SimPhonebookContract.ElementaryFiles.NAME_MAX_LENGTH,
                ),
                null,
                null,
            )
            ?.use { c ->
                if (c.moveToFirst()) {
                    most = c.getInt(0)
                    longest = c.getInt(1)
                }
            }
        val list =
            r.query(
                    SimPhonebookContract.SimRecords.getContentUri(sub, SimPhonebookContract.ElementaryFiles.EF_ADN),
                    arrayOf(
                        SimPhonebookContract.SimRecords.RECORD_NUMBER,
                        SimPhonebookContract.SimRecords.NAME,
                        SimPhonebookContract.SimRecords.PHONE_NUMBER,
                    ),
                    null,
                    null,
                )
                ?.use { c ->
                    buildList {
                        while (c.moveToNext()) add(
                            Entry(sub, c.getInt(0), c.getString(1).orEmpty(), c.getString(2).orEmpty())
                        )
                    }
                }
        return list?.let { l -> Book(l.sortedBy { it.name.lowercase(Locale.UK) }, most, longest) }
    }

    private fun older(context: Context, sub: Int): Book {
        val list =
            context.contentResolver.query(old(sub), null, null, null, null)?.use { c ->
                val n = c.getColumnIndex("name")
                val p = c.getColumnIndex("number")
                buildList {
                    while (c.moveToNext()) {
                        val name = if (n >= 0) c.getString(n).orEmpty() else ""
                        val number = if (p >= 0) c.getString(p).orEmpty() else ""
                        if (name.isNotBlank() || number.isNotBlank()) add(Entry(sub, 0, name, number))
                    }
                }
            }
        return Book(list?.sortedBy { it.name.lowercase(Locale.UK) }, older = true)
    }

    // Changing

    /**
     * Keeps [name] and [number] on the SIM: a new one, or in place of [was], the way its [book] was read. What went
     * wrong, or null when it is kept. Off the main thread.
     */
    fun keep(context: Context, sub: Int, was: Entry?, name: String, number: String, book: Book): String? =
        try {
            val r = context.contentResolver
            val longest = book.longest
            if (Build.VERSION.SDK_INT >= 31 && !book.older) {
                // How long the name is as the SIM writes it; a phone that can't say goes by its letters.
                val long = runCatching {
                    SimPhonebookContract.SimRecords.getEncodedNameLength(r, name)
                }
                    .onFailure { Report.note("sim name: " + it) }
                    .getOrDefault(name.length)
                if (longest > 0 && long > longest) "That name is too long for this SIM. It takes $longest letters."
                else {
                    val v =
                        ContentValues().apply {
                            put(SimPhonebookContract.SimRecords.NAME, name)
                            put(SimPhonebookContract.SimRecords.PHONE_NUMBER, number)
                        }
                    val ok =
                        if (was == null)
                            r.insert(
                                SimPhonebookContract.SimRecords.getContentUri(
                                    sub,
                                    SimPhonebookContract.ElementaryFiles.EF_ADN,
                                ),
                                v,
                            ) != null
                        else
                            r.update(
                                SimPhonebookContract.SimRecords.getItemUri(
                                    sub,
                                    SimPhonebookContract.ElementaryFiles.EF_ADN,
                                    was.record,
                                ),
                                v,
                                null,
                                null,
                            ) > 0
                    if (ok) null else "The SIM didn't take it."
                }
            } else {
                val ok =
                    if (was == null)
                        r.insert(
                            old(sub),
                            ContentValues().apply {
                                put("tag", name)
                                put("number", number)
                            },
                        ) != null
                    else
                        r.update(
                            old(sub),
                            ContentValues().apply {
                                put("tag", was.name)
                                put("number", was.number)
                                put("newTag", name)
                                put("newNumber", number)
                            },
                            null,
                            null,
                        ) > 0
                if (ok) null else "The SIM didn't take it."
            }
        } catch (e: IllegalStateException) {
            Report.note("sim: " + e.message)
            "The SIM is full."
        } catch (e: Exception) {
            Report.note("sim: " + e)
            "This SIM can't be changed from here."
        }

    fun delete(context: Context, e: Entry): Boolean = runCatching {
        val r = context.contentResolver
        if (Build.VERSION.SDK_INT >= 31 && e.record > 0)
            r.delete(
                SimPhonebookContract.SimRecords.getItemUri(
                    e.sub,
                    SimPhonebookContract.ElementaryFiles.EF_ADN,
                    e.record,
                ),
                null,
                null,
            ) > 0
        // Not SQL: Android only takes the outer quotes off, so one inside a name (O'Neill) is left as it is.
        else r.delete(old(e.sub), "tag='" + e.name + "' AND number='" + e.number + "'", null) > 0
    }
        .onFailure { Report.note("sim delete: " + it.message) }
        .getOrDefault(false)

    /**
     * Those of [entries] not in the phone's contacts yet, put there; how many were, or -1 when it couldn't. The SIM
     * keeps its own.
     */
    fun copy(context: Context, entries: List<Entry>): Int = runCatching {
        val new = entries.filter { e -> e.number.isNotBlank() && !known(context, e.number) }
        for (e in new) context.contentResolver.applyBatch(
            ContactsContract.AUTHORITY,
            arrayListOf(
                ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                    .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                    .build(),
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
                    )
                    .withValue(
                        ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME,
                        e.name.ifBlank { e.number },
                    )
                    .build(),
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, e.number)
                    .withValue(
                        ContactsContract.CommonDataKinds.Phone.TYPE,
                        ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE,
                    )
                    .build(),
            ),
        )
        new.size
    }
        .onFailure { Report.note("sim copy: " + it.message) }
        .getOrDefault(-1)

    private fun known(context: Context, number: String): Boolean =
        context.contentResolver
            .query(
                Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
                arrayOf(ContactsContract.PhoneLookup._ID),
                null,
                null,
                null,
            )
            ?.use { it.count > 0 } ?: false

    // The screen

    @Composable
    fun Show() {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val look = K.look
        // Read again after each change.
        var turn by remember { mutableIntStateOf(0) }
        val cards by
            produceState<List<Card>?>(null, Nav.resumes) { value = withContext(Dispatchers.IO) { cards(context) } }
        val books by
            produceState<Map<Int, Book>?>(null, cards, turn, Nav.resumes) {
                value = cards?.let { l ->
                    withContext(Dispatchers.IO) { l.associate { it.sub to book(context, it.sub) } }
                }
            }
        // The one being changed (or a new one on that SIM), and whether deleting it has been asked about.
        var open by remember { mutableStateOf<Pair<Int, Entry?>?>(null) }
        var sure by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        // The SIM whose number is being put right.
        var numbering by remember { mutableStateOf<Card?>(null) }
        val write = remember(Nav.resumes) { has(context, Manifest.permission.WRITE_CONTACTS) }
        fun work(what: suspend () -> Unit) {
            if (!busy)
                scope.launch {
                    busy = true
                    try {
                        what()
                    } finally {
                        busy = false
                    }
                }
        }

        val whose = numbering
        if (whose != null) {
            Numbering(whose) { numbering = null }
            return
        }
        val now = open
        if (now != null) {
            val was = now.second
            var name by remember(now) { mutableStateOf(was?.name.orEmpty()) }
            var number by remember(now) { mutableStateOf(was?.number.orEmpty()) }
            var wrong by remember(now) { mutableStateOf<String?>(null) }
            val book = books?.get(now.first) ?: Book(null)
            Sheets.Frame(if (was == null) "New SIM contact" else "SIM contact", { Sheets.Emblem(ICON) }) {
                Field("Name", name, false) {
                    name = it
                    wrong = null
                }
                Field("Number", number, true) {
                    number = it
                    wrong = null
                }
                wrong?.let { Words(it, 15, K.Bad) }
                if (busy) Working("Writing to the SIM")
                else if (sure && was != null) {
                    Words(
                        "Delete " + was.name.ifBlank { was.number } + " from the SIM? This can't be undone.",
                        15,
                        K.Ink,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        Button("Delete", main = true, icon = KueSettings.Icons.BIN) {
                            work {
                                val ok = withContext(Dispatchers.IO) { delete(context, was) }
                                if (ok) {
                                    Ui.say(was.name.ifBlank { was.number } + " deleted from the SIM")
                                    sure = false
                                    open = null
                                    turn++
                                } else wrong = "The SIM didn't delete it."
                            }
                        }
                        Button("Keep it") { sure = false }
                    }
                } else
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        Button("Back") { open = null }
                        if (was != null) Button("Delete", icon = KueSettings.Icons.BIN) { sure = true }
                        Button("Save", main = true, icon = KueSettings.Icons.TICK) {
                            val n = number(number)
                            if (n == null) wrong = "Put a number in."
                            else
                                work {
                                    val bad =
                                        withContext(Dispatchers.IO) {
                                            keep(context, now.first, was, name.trim(), n, book)
                                        }
                                    if (bad == null) {
                                        Ui.say("Saved on the SIM")
                                        open = null
                                        turn++
                                    } else wrong = bad
                                }
                        }
                    }
            }
            return
        }
        Sheets.Frame("SIM card", { Sheets.Emblem(ICON) }) {
            val list = cards
            if (list == null) {
                Working("Reading the SIM")
                return@Frame
            }
            if (list.isEmpty()) Words("No SIM in this phone.", 15, K.Ink)
            if (!has(context, Manifest.permission.READ_PHONE_STATE))
                Sheets.LinkRow(
                    "Allow: Phone, for the number and both SIMs",
                    picture = { KueSettings.Icon(KueSettings.Icons.PRIVACY, 24.dp, K.KueBlue) },
                ) {
                    Host.askAll(listOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_PHONE_NUMBERS))
                }
            if (!Contacts.allowed(context) || !write)
                Sheets.LinkRow(
                    "Allow: Contacts, to see and change them",
                    picture = { KueSettings.Icon(PhoneIcons.CONTACT, 24.dp, K.KueBlue) },
                ) {
                    Host.askAll(listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS))
                }
            for (c in list) {
                KueSettings.GroupLabel(
                    c.name + if (list.size > 1) " · SIM " + (c.slot + 1) else "",
                    look,
                    Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
                for ((k, v) in c.facts) KueSettings.Fact(k, v, look)
                val mine = typed(context, c.sub)
                if (mine != null || has(context, Manifest.permission.READ_PHONE_STATE))
                    Change("Number", mine ?: c.gives ?: "Not kept on this SIM") { numbering = c }
                val b = books?.get(c.sub)
                val all = b?.entries
                if (b == null) {
                    Working("Reading its contacts")
                    continue
                }
                if (all == null) {
                    if (Contacts.allowed(context)) KueSettings.Fact("Contacts on it", "Can't be read here", look)
                    continue
                }
                KueSettings.Fact(
                    "Contacts on it",
                    if (all.isEmpty() && b.older) "None found"
                    else all.size.toString() + if (b.most > 0) " of " + b.most else "",
                    look,
                )
                for (e in all) Row(
                    Modifier.row().fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(12.dp)).clickable(
                        role = Role.Button,
                        onClickLabel = "Change " + e.name,
                    ) {
                        if (write) {
                            sure = false
                            open = c.sub to e
                        } else Ui.say("Allow contacts to change them")
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Words(e.name.ifBlank { "No name" }, 15, K.Ink)
                        Words(e.number, 13, K.Soft)
                    }
                    KueSettings.Icon(KueSettings.Icons.EDIT, 18.dp, K.Soft)
                }
                if (write) {
                    Sheets.LinkRow(
                        "Add one to the SIM",
                        picture = { KueSettings.Icon(KueSettings.Icons.PLUS, 24.dp, K.Accent) },
                    ) {
                        sure = false
                        open = c.sub to null
                    }
                    if (all.isNotEmpty())
                        Sheets.LinkRow(
                            if (busy) "Copying" else "Copy them all to the phone",
                            picture = { KueSettings.Icon(KueSettings.Icons.BACKUP, 24.dp, K.Accent) },
                        ) {
                            work {
                                val n = withContext(Dispatchers.IO) { copy(context, all) }
                                Ui.say(
                                    if (n < 0) "They couldn't be copied"
                                    else if (n == 0) "They are all in the phone already" else "$n copied to the phone"
                                )
                            }
                        }
                }
            }
            Sheets.LinkRow(
                "Phone's SIM settings",
                picture = { KueSettings.Icon(KueSettings.Icons.OPEN, 24.dp, K.Accent) },
            ) {
                for (a in
                    listOf(
                        "android.settings.MANAGE_ALL_SIM_PROFILES_SETTINGS",
                        Settings.ACTION_WIRELESS_SETTINGS,
                        Settings.ACTION_SETTINGS,
                    )) if (
                    runCatching { context.startActivity(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
                )
                    break
            }
        }
    }

    /** A line of information that a tap changes: its name, its value and a pencil. */
    @Composable
    private fun Change(label: String, value: String, onTap: () -> Unit) {
        Row(
            Modifier.row()
                .fillMaxWidth()
                .heightIn(min = 46.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = "Change it", onClick = onTap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Words(label, 15, K.Ink, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Words(value, 13, K.Soft)
            Spacer(Modifier.width(10.dp))
            KueSettings.Icon(KueSettings.Icons.EDIT, 18.dp, K.Soft)
        }
    }

    /** The number of [card], typed in or put back to the SIM's own. */
    @Composable
    private fun Numbering(card: Card, onDone: () -> Unit) {
        val context = LocalContext.current
        val mine = remember(card) { typed(context, card.sub) }
        var number by remember(card) { mutableStateOf(mine ?: card.gives.orEmpty()) }
        var wrong by remember(card) { mutableStateOf<String?>(null) }
        fun done(n: String?, said: String) {
            type(context, card.sub, n)
            Ui.say(said)
            onDone()
        }
        Sheets.Frame("SIM number", { Sheets.Emblem(ICON) }) {
            Field("Number", number, true) {
                number = it
                wrong = null
            }
            wrong?.let { Words(it, 15, K.Bad) }
            Words("In KuePhone only, not with your network.", 13, K.Soft)
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Button("Back") { onDone() }
                if (mine != null)
                    if (card.gives != null) Button("Use the SIM's") { done(null, "Back to the SIM's number") }
                    else Button("Delete", icon = KueSettings.Icons.BIN) { done(null, "Number deleted") }
                Button("Save", main = true, icon = KueSettings.Icons.TICK) {
                    val n = own(number)
                    if (n == null) wrong = "That isn't a full phone number."
                    else done(n.takeIf { it != card.gives }, "Number saved")
                }
            }
        }
    }

    @Composable
    private fun Field(label: String, value: String, digits: Boolean, onType: (String) -> Unit) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Words(label, 13, K.Soft)
            Box(Modifier.field(K.look), contentAlignment = Alignment.CenterStart) {
                KueUpdate.Typing(value)
                BasicTextField(
                    value,
                    onType,
                    singleLine = true,
                    textStyle = TextStyle(color = K.Ink, fontSize = 17.sp, fontFamily = K.Poppins),
                    cursorBrush = SolidColor(K.Accent),
                    keyboardOptions =
                        if (digits) KeyboardOptions(keyboardType = KeyboardType.Phone)
                        else KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
