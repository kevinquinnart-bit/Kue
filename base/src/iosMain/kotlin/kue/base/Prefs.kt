// v2026.12.25
package kue.base

import android.content.SharedPreferences
import java.io.File
import java.util.concurrent.Executors

/** An app's own settings: names and values, held in memory and written to a small file of their own. */
internal class Prefs private constructor(private val file: File) : SharedPreferences {
    private val held = LinkedHashMap<String, Any>()
    private val told = ArrayList<SharedPreferences.OnSharedPreferenceChangeListener>()
    private var changed = 0L
    private var written = 0L

    init {
        val from = if (file.exists()) file else File(file.path + ".new")
        if (from.exists())
            for (line in housed(from.readText()).split('\n')) {
                val p = line.split('\t')
                if (p.size != 3) continue
                val key = plain(p[1])
                val v = p[2]
                when (p[0]) {
                    "s" -> held[key] = plain(v)
                    "i" -> held[key] = v.toInt()
                    "l" -> held[key] = v.toLong()
                    "f" -> held[key] = Float.fromBits(v.toInt())
                    "b" -> held[key] = v == "1"
                    "t" -> held[key] = if (v.isEmpty()) emptySet<String>() else v.split(' ').map { plain(it) }.toSet()
                }
            }
    }

    private fun safe(text: String): String {
        if (text.none { it == '\\' || it == '\n' || it == '\t' || it == ' ' || it == '\r' })
            return text.ifEmpty { "\\e" }
        val out = StringBuilder()
        for (c in text) when (c) {
            '\\' -> out.append("\\\\")
            '\n' -> out.append("\\n")
            '\t' -> out.append("\\t")
            '\r' -> out.append("\\r")
            ' ' -> out.append("\\s")
            else -> out.append(c)
        }
        return out.toString()
    }

    private fun plain(text: String): String {
        if ('\\' !in text) return text
        val out = StringBuilder()
        var i = 0
        while (i < text.length) {
            val c = text[i++]
            if (c != '\\' || i >= text.length) out.append(c)
            else
                when (text[i++]) {
                    'n' -> out.append('\n')
                    't' -> out.append('\t')
                    'r' -> out.append('\r')
                    's' -> out.append(' ')
                    'e' -> {}
                    else -> out.append('\\')
                }
        }
        return out.toString()
    }

    private fun text(): String {
        val out = StringBuilder()
        for ((k, v) in held) {
            val (kind, value) =
                when (v) {
                    is String -> "s" to safe(v)
                    is Int -> "i" to v.toString()
                    is Long -> "l" to v.toString()
                    is Float -> "f" to v.toRawBits().toString()
                    is Boolean -> "b" to if (v) "1" else "0"
                    else -> "t" to (v as Set<*>).joinToString(" ") { safe(it as String) }
                }
            out.append(kind).append('\t').append(safe(k)).append('\t').append(value).append('\n')
        }
        return out.toString()
    }

    /** Writes a whole new file and then puts it in the old one's place, so a cut-off never leaves half of one. */
    private fun write() {
        val (now, body) = synchronized(this) { changed to if (written == changed) null else text() }
        if (body == null) return
        file.parentFile?.mkdirs()
        val fresh = File(file.path + ".new")
        fresh.writeText(body)
        fresh.renameTo(file)
        synchronized(this) { written = maxOf(written, now) }
    }

    private inline fun <reified T> get(key: String): T? = synchronized(this) { held[key] } as? T

    override fun getString(key: String, other: String?): String? = get<String>(key) ?: other

    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String, other: Set<String>?): Set<String>? =
        (synchronized(this) { held[key] } as? Set<String>)?.toSet() ?: other

    override fun getInt(key: String, other: Int): Int = get<Int>(key) ?: other

    override fun getLong(key: String, other: Long): Long = get<Long>(key) ?: other

    override fun getFloat(key: String, other: Float): Float = get<Float>(key) ?: other

    override fun getBoolean(key: String, other: Boolean): Boolean = get<Boolean>(key) ?: other

    override fun contains(key: String): Boolean = synchronized(this) { key in held }

    override val all: Map<String, *>
        get() = synchronized(this) { held.toMap() }

    override fun edit(): SharedPreferences.Editor = Edit()

    override fun registerOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener
    ) {
        told += listener
    }

    override fun unregisterOnSharedPreferenceChangeListener(
        listener: SharedPreferences.OnSharedPreferenceChangeListener
    ) {
        told -= listener
    }

    private inner class Edit : SharedPreferences.Editor {
        private val puts = LinkedHashMap<String, Any?>()
        private var empty = false

        private fun put(key: String, value: Any?): Edit = apply { puts[key] = value }

        override fun putString(key: String, value: String?) = put(key, value)

        override fun putStringSet(key: String, value: Set<String>?) = put(key, value?.toSet())

        override fun putInt(key: String, value: Int) = put(key, value)

        override fun putLong(key: String, value: Long) = put(key, value)

        override fun putFloat(key: String, value: Float) = put(key, value)

        override fun putBoolean(key: String, value: Boolean) = put(key, value)

        override fun remove(key: String) = put(key, null)

        override fun clear() = apply { empty = true }

        private fun take(): Set<String> =
            synchronized(this@Prefs) {
                val seen = HashSet<String>()
                if (empty) {
                    seen += held.keys
                    held.clear()
                }
                for ((k, v) in puts) {
                    val was = if (v == null) held.remove(k) else held.put(k, v)
                    if (was != v) seen += k
                }
                if (seen.isNotEmpty()) changed++
                seen
            }

        private fun tell(keys: Set<String>) {
            if (told.isNotEmpty() && keys.isNotEmpty())
                Phone.onMain { for (l in told.toList()) keys.forEach { l.onSharedPreferenceChanged(this@Prefs, it) } }
        }

        override fun apply() {
            val keys = take()
            if (keys.isNotEmpty()) line.execute { runCatching { write() } }
            tell(keys)
        }

        override fun commit(): Boolean {
            val keys = take()
            val ok = runCatching { write() }.isSuccess
            tell(keys)
            return ok
        }
    }

    companion object {
        private val line = Executors.newSingleThreadExecutor()
        private val all = HashMap<String, Prefs>()

        private fun at(name: String) = File(Phone.app.dataDir, "shared_prefs/$name.txt")

        fun of(name: String): Prefs = synchronized(all) { all.getOrPut(name) { Prefs(at(name)) } }

        fun drop(name: String): Boolean =
            synchronized(all) {
                all.remove(name)
                at(name).delete()
            }

        /** Everything not yet written goes now, before the phone puts the app to sleep. */
        fun flush() = synchronized(all) { all.values.toList() }.forEach { runCatching { it.write() } }
    }
}
